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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The resources wiring as a Kotest spec, mirroring `ScaffoldResourcesTest`
 * assertion for assertion.
 *
 * Fourth file of the T2 migration inside `:core:scaffold`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScaffoldResourcesKotestTest :
    FunSpec({

        val spec: ProjectSpec =
            ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

        val resourcesPackage: String = "com.example.sample.resources"

        val wired: ProjectSpec =
            spec.copy(resources = ComposeResourceStrategy(resourcesPackage))

        fun generate(
            spec: ProjectSpec = wired,
            resources: Map<ResourceId, ResourceDecl> = emptyMap(),
            assets: List<ScaffoldAsset> = emptyList(),
        ): GeneratedFiles = ScaffoldGenerator.generate(spec, GeneratedFiles(emptyList()), resources, null, assets)

        fun paths(spec: ProjectSpec = wired): List<String> = generate(spec).files.map { it.path }

        fun content(
            path: String,
            spec: ProjectSpec = wired,
        ): String = generate(spec).files.single { it.path == path }.content

        fun text(value: String): ResourceSource = ResourceSource.Text(value)

        fun decl(
            id: String,
            name: String,
            kind: ResourceKind = ResourceKind.String,
            variants: List<ResourceVariant>,
        ): Pair<ResourceId, ResourceDecl> = ResourceId(id) to ResourceDecl(ResourceId(id), name, kind, variants)

        fun variant(
            source: ResourceSource,
            vararg qualifiers: Qualifier,
        ): ResourceVariant = ResourceVariant(qualifiers.toSet(), source)

        fun stringsXml(
            resources: Map<ResourceId, ResourceDecl>,
            assets: List<ScaffoldAsset> = emptyList(),
        ): String =
            generate(resources = resources, assets = assets)
                .files
                .single { it.path == STRINGS_XML }
                .content

        test("a resources strategy wires the plugin and the artifact") {
            val shared =
                content("shared/build.gradle.kts")

            ("compose {" in shared) shouldBe true
            ("packageOfResClass = \"$resourcesPackage\"" in shared) shouldBe true
            ("implementation(compose.components.resources)" in shared) shouldBe true
            (STRINGS_XML in paths()) shouldBe true
        }

        test("the default project wires no resources") {
            val shared =
                content("shared/build.gradle.kts", spec)

            ("packageOfResClass" in shared) shouldBe false
            ("components.resources" in shared) shouldBe false
            paths(spec).any { it.startsWith("shared/src/commonMain/composeResources") } shouldBe false
        }

        test("a wired project with no declarations writes an empty values file") {
            val xml =
                stringsXml(emptyMap())

            xml.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>") shouldBe true
            ("<resources>" in xml) shouldBe true
            ("</resources>" in xml) shouldBe true
            ("<string" in xml) shouldBe false
        }

        test("a text string lands in the values file") {
            val xml =
                stringsXml(mapOf(decl("r_greeting", "greeting", variants = listOf(variant(text("Hello"))))))

            ("<string name=\"greeting\">Hello</string>" in xml) shouldBe true
        }

        test("xml metacharacters are escaped and android's extra escapes are not") {
            val xml =
                stringsXml(
                    mapOf(
                        decl(
                            "r_label",
                            "label",
                            variants = listOf(variant(text("Tom & Jerry <3 @home ?why"))),
                        ),
                    ),
                )

            ("Tom &amp; Jerry &lt;3 @home ?why" in xml) shouldBe true
        }

        test("only the unqualified variant reaches the base file") {
            val xml =
                stringsXml(
                    mapOf(
                        decl(
                            "r_greeting",
                            "greeting",
                            variants =
                                listOf(
                                    variant(text("Hola"), Qualifier.Locale("es")),
                                    variant(text("Hello")),
                                ),
                        ),
                    ),
                )

            (">Hello</string>" in xml) shouldBe true
            ("Hola" in xml) shouldBe false
        }

        test("a locale variant lands in its own values file") {
            val resources =
                mapOf(
                    decl(
                        "r_greeting",
                        "greeting",
                        variants =
                            listOf(
                                variant(text("Hello")),
                                variant(text("Hola"), Qualifier.Locale("es")),
                                variant(text("Hola MX"), Qualifier.Locale("es-MX")),
                            ),
                    ),
                )

            val spanish: String =
                generate(resources = resources)
                    .files
                    .single { it.path.endsWith("values-es/strings.xml") }
                    .content
            (">Hola</string>" in spanish) shouldBe true
            val mexican: String =
                generate(resources = resources)
                    .files
                    .single { it.path.endsWith("values-es-rMX/strings.xml") }
                    .content
            (">Hola MX</string>" in mexican) shouldBe true
        }

        test("a plural declaration writes quantities in the base and locale files") {
            val resources =
                mapOf(
                    decl(
                        "r_items",
                        "items",
                        kind = ResourceKind.Plural,
                        variants =
                            listOf(
                                ResourceVariant(
                                    emptySet(),
                                    text(""),
                                    plurals =
                                        mapOf(
                                            PluralCategory.One to "1 item",
                                            PluralCategory.Other to "%1\$d items",
                                        ),
                                ),
                                ResourceVariant(
                                    setOf(Qualifier.Locale("ar")),
                                    text(""),
                                    plurals =
                                        mapOf(
                                            PluralCategory.Zero to "ar-zero",
                                            PluralCategory.Other to "ar-other",
                                        ),
                                ),
                            ),
                    ),
                )

            val base: String =
                stringsXml(resources)
            ("<plurals name=\"items\">" in base) shouldBe true
            ("<item quantity=\"one\">1 item</item>" in base) shouldBe true
            ("<item quantity=\"other\">%1\$d items</item>" in base) shouldBe true
            val arabic: String =
                generate(resources = resources)
                    .files
                    .single { it.path.endsWith("values-ar/strings.xml") }
                    .content
            ("<item quantity=\"zero\">ar-zero</item>" in arabic) shouldBe true
        }

        test("a string with no unqualified variant is refused") {
            val resources =
                mapOf(
                    decl(
                        "r_greeting",
                        "greeting",
                        variants = listOf(variant(text("Hola"), Qualifier.Locale("es"))),
                    ),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> { generate(resources = resources) }

            ("r_greeting" in refusal.message.orEmpty()) shouldBe true
            ("unqualified" in refusal.message.orEmpty()) shouldBe true
        }

        test("a string whose unqualified variant is not text is refused") {
            val resources =
                mapOf(
                    decl(
                        "r_greeting",
                        "greeting",
                        variants = listOf(variant(ResourceSource.Bundled("hello.txt"))),
                    ),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> { generate(resources = resources) }

            ("r_greeting" in refusal.message.orEmpty()) shouldBe true
            ("not text" in refusal.message.orEmpty()) shouldBe true
        }

        test("two string resources with one name are refused") {
            val resources =
                mapOf(
                    decl("r_one", "greeting", variants = listOf(variant(text("Hello")))),
                    decl("r_two", "greeting", variants = listOf(variant(text("Hi")))),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> { generate(resources = resources) }

            ("greeting" in refusal.message.orEmpty()) shouldBe true
        }

        test("a non-string resource is not written to the string file") {
            val resources =
                mapOf(
                    decl(
                        "r_hero",
                        "hero",
                        kind = ResourceKind.Image,
                        variants = listOf(variant(ResourceSource.Bundled("hero.png"))),
                    ),
                )

            val xml =
                stringsXml(
                    resources,
                    assets =
                        listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "png", byteArrayOf(1))),
                )

            ("<string" in xml) shouldBe false
            ("hero" in xml) shouldBe false
        }

        test("entries are sorted by name") {
            val resources =
                mapOf(
                    decl("r_b", "zebra", variants = listOf(variant(text("Z")))),
                    decl("r_a", "apple", variants = listOf(variant(text("A")))),
                )

            val xml =
                stringsXml(resources)

            (xml.indexOf("apple") < xml.indexOf("zebra")) shouldBe true
        }

        test("emitting a resource project twice is byte-identical") {
            val resources =
                mapOf(decl("r_greeting", "greeting", variants = listOf(variant(text("Hello")))))

            generate(resources = resources) shouldBe generate(resources = resources)
        }
    })

const val STRINGS_XML: String = "shared/src/commonMain/composeResources/values/strings.xml"
