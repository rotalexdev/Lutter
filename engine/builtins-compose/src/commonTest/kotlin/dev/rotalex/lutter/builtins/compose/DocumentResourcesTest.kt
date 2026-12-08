package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The one rule T1 adds: a document's `Text` string answers `stringFor`, and everything else is
 * a miss rather than a guess.
 *
 * The cases are the arms of the rule, not a list of examples: the variant that answers, the
 * fallback, the wrong kind, the absent id, the source this provider cannot read, and a
 * qualifier the environment does not carry. A test that only asked for the happy path would
 * pass with a provider that ignored selection entirely.
 */
class DocumentResourcesTest {

    private val resources = DocumentResources(
        mapOf(
            ResourceId("r_greeting") to string(
                ResourceId("r_greeting"),
                ResourceVariant(emptySet(), ResourceSource.Text("Hello")),
                ResourceVariant(setOf(Qualifier.Locale("es")), ResourceSource.Text("Hola")),
            ),
            ResourceId("r_bundled") to string(
                ResourceId("r_bundled"),
                ResourceVariant(emptySet(), ResourceSource.Bundled("strings/title.txt")),
            ),
            ResourceId("r_dense") to string(
                ResourceId("r_dense"),
                ResourceVariant(setOf(Qualifier.Density(480)), ResourceSource.Text("Dense")),
            ),
            ResourceId("r_logo") to ResourceDecl(
                id = ResourceId("r_logo"),
                name = "Logo",
                kind = ResourceKind.Image,
                variants = listOf(ResourceVariant(emptySet(), ResourceSource.Text("not a string"))),
            ),
            ResourceId("r_items") to ResourceDecl(
                id = ResourceId("r_items"),
                name = "items",
                kind = ResourceKind.Plural,
                variants = listOf(
                    ResourceVariant(
                        emptySet(),
                        ResourceSource.Text(""),
                        plurals = mapOf(
                            PluralCategory.One to "1 item",
                            PluralCategory.Other to "many items",
                        ),
                    ),
                    ResourceVariant(
                        setOf(Qualifier.Locale("ar")),
                        ResourceSource.Text(""),
                        plurals = mapOf(
                            PluralCategory.Zero to "ar-zero",
                            PluralCategory.One to "ar-one",
                            PluralCategory.Two to "ar-two",
                            PluralCategory.Few to "ar-few",
                            PluralCategory.Many to "ar-many",
                            PluralCategory.Other to "ar-other",
                        ),
                    ),
                    ResourceVariant(
                        setOf(Qualifier.Locale("ru")),
                        ResourceSource.Text(""),
                        plurals = mapOf(
                            PluralCategory.One to "ru-one",
                            PluralCategory.Few to "ru-few",
                            PluralCategory.Many to "ru-many",
                            PluralCategory.Other to "ru-other",
                        ),
                    ),
                ),
            ),
            ResourceId("r_home_icon") to ResourceDecl(
                id = ResourceId("r_home_icon"),
                name = "home_icon",
                kind = ResourceKind.Icon,
                variants = listOf(ResourceVariant(emptySet(), ResourceSource.Text("material/home"))),
            ),
        ),
    )

    @Test
    fun `the locale variant answers its locale and the unqualified one answers the rest`() {
        assertEquals("Hola", resources.stringOrNull(ResourceId("r_greeting"), "es"))
        assertEquals("Hello", resources.stringOrNull(ResourceId("r_greeting"), "en"))
    }

    @Test
    fun `a regional locale ladders to its language, then to the default`() {
        assertEquals("Hola", resources.stringOrNull(ResourceId("r_greeting"), "es-MX"))
        assertEquals("Hello", resources.stringOrNull(ResourceId("r_greeting"), "fr"))
    }

    @Test
    fun `plural forms follow the count across the boundary languages`() {
        val items = ResourceId("r_items")
        assertEquals("1 item", resources.pluralOrNull(items, "en", 1))
        assertEquals("many items", resources.pluralOrNull(items, "en", 0))
        assertEquals("many items", resources.pluralOrNull(items, "en", 2))
        assertEquals("many items", resources.pluralOrNull(items, "en", 5))
        assertEquals("ar-zero", resources.pluralOrNull(items, "ar", 0))
        assertEquals("ar-one", resources.pluralOrNull(items, "ar-EG", 1))
        assertEquals("ar-two", resources.pluralOrNull(items, "ar", 2))
        assertEquals("ar-few", resources.pluralOrNull(items, "ar", 5))
        assertEquals("ar-many", resources.pluralOrNull(items, "ar", 11))
        assertEquals("ar-other", resources.pluralOrNull(items, "ar", 100))
        assertEquals("ru-one", resources.pluralOrNull(items, "ru", 21))
        assertEquals("ru-few", resources.pluralOrNull(items, "ru", 3))
        assertEquals("ru-many", resources.pluralOrNull(items, "ru", 5))
    }

    @Test
    fun `an icon resource answers its alias text`() {
        assertEquals("material/home", resources.stringOrNull(ResourceId("r_home_icon"), "en"))
    }

    private fun statusDecl(): ResourceDecl = string(
        ResourceId("r_status"),
        ResourceVariant(emptySet(), ResourceSource.Text("Base")),
        ResourceVariant(setOf(Qualifier.Density(480)), ResourceSource.Text("Dense")),
        ResourceVariant(setOf(Qualifier.Theme("dark")), ResourceSource.Text("Dark")),
    )

    @Test
    fun `a density variant answers only its own density`() {
        val decl: ResourceDecl = statusDecl()
        val dense = DocumentResources(
            mapOf(ResourceId("r_status") to decl),
            environmentQualifiers = setOf(Qualifier.Density(480)),
        )
        assertEquals("Dense", dense.stringOrNull(ResourceId("r_status"), "en"))

        val other = DocumentResources(
            mapOf(ResourceId("r_status") to decl),
            environmentQualifiers = setOf(Qualifier.Density(320)),
        )
        assertEquals("Base", other.stringOrNull(ResourceId("r_status"), "en"))
    }

    @Test
    fun `a theme variant answers only its own theme`() {
        val decl: ResourceDecl = statusDecl()
        val dark = DocumentResources(
            mapOf(ResourceId("r_status") to decl),
            environmentQualifiers = setOf(Qualifier.Theme("dark")),
        )
        assertEquals("Dark", dark.stringOrNull(ResourceId("r_status"), "en"))

        val light = DocumentResources(
            mapOf(ResourceId("r_status") to decl),
            environmentQualifiers = setOf(Qualifier.Theme("light")),
        )
        assertEquals("Base", light.stringOrNull(ResourceId("r_status"), "en"))
    }

    @Test
    fun `construction qualifiers combine with the per-call locale`() {
        val greeting: ResourceDecl = string(
            ResourceId("r_greeting"),
            ResourceVariant(emptySet(), ResourceSource.Text("Hello")),
            ResourceVariant(setOf(Qualifier.Locale("es")), ResourceSource.Text("Hola")),
        )
        val withDensity = DocumentResources(
            mapOf(ResourceId("r_greeting") to greeting),
            environmentQualifiers = setOf(Qualifier.Density(480)),
        )

        assertEquals("Hola", withDensity.stringOrNull(ResourceId("r_greeting"), "es"))
        assertEquals("Hello", withDensity.stringOrNull(ResourceId("r_greeting"), "en"))
    }

    @Test
    fun `a locale the document does not declare falls back to the unqualified variant`() {
        // `fr` is on no rung: exact misses, language misses, and the document's default answers.
        assertEquals("Hello", resources.stringOrNull(ResourceId("r_greeting"), "fr"))
    }

    @Test
    fun `a resource the document does not declare is a miss`() {
        assertNull(resources.stringOrNull(ResourceId("r_missing"), "en"))
    }

    @Test
    fun `a declaration of another kind is not a string`() {
        assertNull(resources.stringOrNull(ResourceId("r_logo"), "en"))
    }

    @Test
    fun `a source this provider cannot read is a miss`() {
        assertNull(resources.stringOrNull(ResourceId("r_bundled"), "en"))
    }

    @Test
    fun `a variant qualified by density does not answer a locale-only environment`() {
        assertNull(resources.stringOrNull(ResourceId("r_dense"), "en"))
    }

    private fun string(id: ResourceId, vararg variants: ResourceVariant): ResourceDecl = ResourceDecl(
        id = id,
        name = id.value,
        kind = ResourceKind.String,
        variants = variants.toList(),
    )
}
