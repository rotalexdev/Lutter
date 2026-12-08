package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.codegen.ComposeResourceStrategy
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * §32 Phase 19's scaffold half: the resource directory and the Gradle wiring the generated
 * Kotlin imports `Res` from.
 *
 * The claim under test is one agreement, not two facts: the package the strategy names is the
 * package `compose { resources { packageOfResClass } }` generates into, and the entry the
 * generated `Res.string.<name>` reads is the entry this writes. Either half alone compiles
 * nothing, which is why the wiring and the XML are asserted together.
 */
class ScaffoldResourcesTest {

    private val spec: ProjectSpec = ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

    private val resourcesPackage: String = "com.example.sample.resources"

    private val wired: ProjectSpec = spec.copy(resources = ComposeResourceStrategy(resourcesPackage))

    private fun generate(
        spec: ProjectSpec = wired,
        resources: Map<ResourceId, ResourceDecl> = emptyMap(),
        assets: List<ScaffoldAsset> = emptyList(),
    ): GeneratedFiles = ScaffoldGenerator.generate(spec, GeneratedFiles(emptyList()), resources, null, assets)

    private fun paths(spec: ProjectSpec = wired): List<String> =
        generate(spec).files.map { it.path }

    private fun content(path: String, spec: ProjectSpec = wired): String =
        generate(spec).files.single { it.path == path }.content

    private fun text(value: String): ResourceSource = ResourceSource.Text(value)

    private fun decl(
        id: String,
        name: String,
        kind: ResourceKind = ResourceKind.String,
        variants: List<ResourceVariant>,
    ): Pair<ResourceId, ResourceDecl> =
        ResourceId(id) to ResourceDecl(ResourceId(id), name, kind, variants)

    private fun variant(
        source: ResourceSource,
        vararg qualifiers: Qualifier,
    ): ResourceVariant = ResourceVariant(qualifiers.toSet(), source)

    private fun stringsXml(
        resources: Map<ResourceId, ResourceDecl>,
        assets: List<ScaffoldAsset> = emptyList(),
    ): String =
        generate(resources = resources, assets = assets).files
            .single { it.path == STRINGS_XML }
            .content

    /**
     * A strategy names a package, and the project generates `Res` there: the plugin block and
     * the artifact that creates the accessors both have to exist, or the import is unresolved.
     */
    @Test
    fun `a resources strategy wires the plugin and the artifact`() {
        val shared = content("shared/build.gradle.kts")

        assertTrue(shared.contains("compose {"), shared)
        assertTrue(shared.contains("packageOfResClass = \"$resourcesPackage\""), shared)
        assertTrue(shared.contains("implementation(compose.components.resources)"), shared)
        assertTrue(STRINGS_XML in paths(), "a wired project needs its resource directory: ${paths()}")
    }

    /** Nothing is wired without a strategy, which is the default project's whole build file. */
    @Test
    fun `the default project wires no resources`() {
        val shared = content("shared/build.gradle.kts", spec)

        assertFalse(shared.contains("packageOfResClass"), shared)
        assertFalse(shared.contains("components.resources"), shared)
        assertFalse(paths(spec).any { it.startsWith("shared/src/commonMain/composeResources") }, "${paths(spec)}")
    }

    /**
     * A wired project always writes the `values` file, even with nothing to put in it.
     *
     * An absent directory and an empty one differ: compose-resources generates `Res` for a module
     * that has the directory, so a package flag with no document still has to create it or the
     * generated code imports a class nothing declared.
     */
    @Test
    fun `a wired project with no declarations writes an empty values file`() {
        val xml = stringsXml(emptyMap())

        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>"), xml)
        assertTrue(xml.contains("<resources>"), xml)
        assertTrue(xml.contains("</resources>"), xml)
        assertFalse(xml.contains("<string"), xml)
    }

    /** The one end-to-end case: a string declaration becomes the entry its accessor reads. */
    @Test
    fun `a text string lands in the values file`() {
        val xml = stringsXml(mapOf(decl("r_greeting", "greeting", variants = listOf(variant(text("Hello"))))))

        assertTrue(xml.contains("<string name=\"greeting\">Hello</string>"), xml)
    }

    /**
     * XML metacharacters are escaped and nothing else is.
     *
     * compose-resources' own rule: `@` and `?` need no Android-style escaping, so escaping them
     * here would put a backslash in the rendered text.
     */
    @Test
    fun `xml metacharacters are escaped and android's extra escapes are not`() {
        val xml = stringsXml(
            mapOf(decl("r_label", "label", variants = listOf(variant(text("Tom & Jerry <3 @home ?why"))))),
        )

        assertTrue(xml.contains("Tom &amp; Jerry &lt;3 @home ?why"), xml)
    }

    /**
     * The base `values/` file carries the unqualified variant, not the locale-specific one.
     *
     * Locale directories are Phase 23's; writing `Hola` here would make the default environment
     * answer Spanish and give localization two sources.
     */
    @Test
    fun `only the unqualified variant reaches the base file`() {
        val xml = stringsXml(
            mapOf(
                decl(
                    "r_greeting",
                    "greeting",
                    variants = listOf(
                        variant(text("Hola"), Qualifier.Locale("es")),
                        variant(text("Hello")),
                    ),
                ),
            ),
        )

        assertTrue(xml.contains(">Hello</string>"), xml)
        assertFalse(xml.contains("Hola"), xml)
    }

    /** A locale variant lands in its own values directory; the base file never sees it. */
    @Test
    fun `a locale variant lands in its own values file`() {
        val resources = mapOf(
            decl(
                "r_greeting",
                "greeting",
                variants = listOf(
                    variant(text("Hello")),
                    variant(text("Hola"), Qualifier.Locale("es")),
                    variant(text("Hola MX"), Qualifier.Locale("es-MX")),
                ),
            ),
        )

        val spanish: String = generate(resources = resources).files
            .single { it.path.endsWith("values-es/strings.xml") }.content
        assertTrue(spanish.contains(">Hola</string>"), spanish)
        val mexican: String = generate(resources = resources).files
            .single { it.path.endsWith("values-es-rMX/strings.xml") }.content
        assertTrue(mexican.contains(">Hola MX</string>"), mexican)
    }

    /** A plural declaration writes its forms as quantities in every file its locales reach. */
    @Test
    fun `a plural declaration writes quantities in the base and locale files`() {
        val resources = mapOf(
            decl(
                "r_items",
                "items",
                kind = ResourceKind.Plural,
                variants = listOf(
                    ResourceVariant(
                        emptySet(),
                        text(""),
                        plurals = mapOf(
                            PluralCategory.One to "1 item",
                            PluralCategory.Other to "%1\$d items",
                        ),
                    ),
                    ResourceVariant(
                        setOf(Qualifier.Locale("ar")),
                        text(""),
                        plurals = mapOf(
                            PluralCategory.Zero to "ar-zero",
                            PluralCategory.Other to "ar-other",
                        ),
                    ),
                ),
            ),
        )

        val base: String = stringsXml(resources)
        assertTrue(base.contains("<plurals name=\"items\">"), base)
        assertTrue(base.contains("<item quantity=\"one\">1 item</item>"), base)
        assertTrue(base.contains("<item quantity=\"other\">%1\$d items</item>"), base)
        val arabic: String = generate(resources = resources).files
            .single { it.path.endsWith("values-ar/strings.xml") }.content
        assertTrue(arabic.contains("<item quantity=\"zero\">ar-zero</item>"), arabic)
    }

    /**
     * A string with no unqualified text is refused, not written under the wrong locale.
     *
     * The generated code references the accessor either way; a silent skip turns a document
     * shape into a compile error in a project the user never edited.
     */
    @Test
    fun `a string with no unqualified variant is refused`() {
        val resources = mapOf(
            decl("r_greeting", "greeting", variants = listOf(variant(text("Hola"), Qualifier.Locale("es")))),
        )

        val refusal = assertFailsWith<IllegalArgumentException> { generate(resources = resources) }

        assertTrue(refusal.message.orEmpty().contains("r_greeting"), refusal.message.orEmpty())
        assertTrue(refusal.message.orEmpty().contains("unqualified"), refusal.message.orEmpty())
    }

    /** A bundled string is a file, and copying files is not this half's job; the refusal says so. */
    @Test
    fun `a string whose unqualified variant is not text is refused`() {
        val resources = mapOf(
            decl("r_greeting", "greeting", variants = listOf(variant(ResourceSource.Bundled("hello.txt")))),
        )

        val refusal = assertFailsWith<IllegalArgumentException> { generate(resources = resources) }

        assertTrue(refusal.message.orEmpty().contains("r_greeting"), refusal.message.orEmpty())
        assertTrue(refusal.message.orEmpty().contains("not text"), refusal.message.orEmpty())
    }

    /** compose-resources refuses a duplicate name, so the scaffold refuses it before writing one. */
    @Test
    fun `two string resources with one name are refused`() {
        val resources =
            mapOf(
                decl("r_one", "greeting", variants = listOf(variant(text("Hello")))),
                decl("r_two", "greeting", variants = listOf(variant(text("Hi")))),
            )

        val refusal = assertFailsWith<IllegalArgumentException> { generate(resources = resources) }

        assertTrue(refusal.message.orEmpty().contains("greeting"), refusal.message.orEmpty())
    }

    /** An image lands in the drawable directory; the string file ignores it. */
    @Test
    fun `a non-string resource is not written to the string file`() {
        val resources = mapOf(
            decl("r_hero", "hero", kind = ResourceKind.Image, variants = listOf(variant(ResourceSource.Bundled("hero.png")))),
        )

        val xml = stringsXml(
            resources,
            assets = listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "png", byteArrayOf(1))),
        )

        assertFalse(xml.contains("<string"), xml)
        assertFalse(xml.contains("hero"), xml)
    }

    /** Sorted by name, so two runs over one document — and two documents that differ — are stable. */
    @Test
    fun `entries are sorted by name`() {
        val resources =
            mapOf(
                decl("r_b", "zebra", variants = listOf(variant(text("Z")))),
                decl("r_a", "apple", variants = listOf(variant(text("A")))),
            )

        val xml = stringsXml(resources)

        assertTrue(xml.indexOf("apple") < xml.indexOf("zebra"), xml)
    }

    /** §32's determinism obligation holds for the resource half too. */
    @Test
    fun `emitting a resource project twice is byte-identical`() {
        val resources = mapOf(decl("r_greeting", "greeting", variants = listOf(variant(text("Hello")))))

        assertEquals(generate(resources = resources), generate(resources = resources))
    }

    private companion object {
        const val STRINGS_XML: String = "shared/src/commonMain/composeResources/values/strings.xml"
    }
}
