package dev.rotalex.lutter.builtins.compose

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
        // `es-MX` is not `es`: the match is exact, and the fallback is the document's own.
        assertEquals("Hello", resources.stringOrNull(ResourceId("r_greeting"), "es-MX"))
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
