package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The half of [DocumentResources] a `Bundled` source turns on: one platform-shaped question,
 * answered by a [BundleRoot], and the same selection rule as the `Text` half.
 *
 * The root is a lambda over a map. That is the point of the seam: a test that needed an
 * `AssetManager` or a real directory would have to re-assert the rule per platform, which is
 * exactly the divergence the common implementation exists to prevent.
 */
class DocumentResourcesBundledTest {

    private val declarations = mapOf(
        ResourceId("r_greeting") to decl(
            ResourceKind.String,
            ResourceVariant(emptySet(), ResourceSource.Bundled("strings/greeting.txt")),
            ResourceVariant(setOf(Qualifier.Locale("es")), ResourceSource.Bundled("strings/greeting.es.txt")),
        ),
        ResourceId("r_license") to decl(
            ResourceKind.File,
            ResourceVariant(emptySet(), ResourceSource.Bundled("legal/LICENSE")),
        ),
        ResourceId("r_logo") to decl(
            ResourceKind.Image,
            ResourceVariant(emptySet(), ResourceSource.Bundled("images/logo.png")),
        ),
        ResourceId("r_absent") to decl(
            ResourceKind.File,
            ResourceVariant(emptySet(), ResourceSource.Bundled("legal/ABSENT")),
        ),
        ResourceId("r_dense_file") to decl(
            ResourceKind.File,
            ResourceVariant(emptySet(), ResourceSource.Bundled("legal/LICENSE")),
            ResourceVariant(setOf(Qualifier.Density(480)), ResourceSource.Bundled("legal/LICENSE.hd")),
        ),
    )

    private val files = mapOf(
        "strings/greeting.txt" to "Hello",
        "strings/greeting.es.txt" to "Hola",
        "legal/LICENSE" to "MIT",
        "legal/LICENSE.hd" to "MIT-HD",
        "images/logo.png" to "PNG",
    )

    private val resources = DocumentResources(declarations, root = { path -> files[path]?.encodeToByteArray() })

    @Test
    fun `a bundled string answers with its file decoded as text`() {
        assertEquals("Hello", resources.stringOrNull(ResourceId("r_greeting"), "fr"))
    }

    @Test
    fun `a locale variant wins over the unqualified file`() {
        assertEquals("Hola", resources.stringOrNull(ResourceId("r_greeting"), "es"))
    }

    @Test
    fun `a file resource answers with its raw bytes`() {
        assertEquals(
            LoadedResource.File("MIT".encodeToByteArray()),
            resources.loadOrMissing(ResourceId("r_license")),
        )
    }

    @Test
    fun `undecodable image bytes are a miss`() {
        assertEquals(LoadedResource.Missing, resources.loadOrMissing(ResourceId("r_logo")))
    }

    @Test
    fun `a path the root does not carry is a miss`() {
        assertEquals(LoadedResource.Missing, resources.loadOrMissing(ResourceId("r_absent")))
        assertNull(resources.stringOrNull(ResourceId("r_absent"), "en"))
    }

    @Test
    fun `a density variant answers load only at its own density`() {
        val dense = DocumentResources(
            declarations,
            root = { path -> files[path]?.encodeToByteArray() },
            environmentQualifiers = setOf(Qualifier.Density(480)),
        )

        assertEquals(
            LoadedResource.File("MIT-HD".encodeToByteArray()),
            dense.loadOrMissing(ResourceId("r_dense_file")),
        )
        assertEquals(
            LoadedResource.File("MIT".encodeToByteArray()),
            dense.loadOrMissing(ResourceId("r_license")),
        )
    }

    @Test
    fun `a document with no root answers no bundled source`() {
        val withoutRoot = DocumentResources(declarations)
        assertNull(withoutRoot.stringOrNull(ResourceId("r_greeting"), "en"))
        assertEquals(LoadedResource.Missing, withoutRoot.loadOrMissing(ResourceId("r_license")))
    }

    @Test
    fun `an unknown id is a miss in both halves`() {
        assertNull(resources.stringOrNull(ResourceId("r_unknown"), "en"))
        assertEquals(LoadedResource.Missing, resources.loadOrMissing(ResourceId("r_unknown")))
    }

    private fun decl(kind: ResourceKind, vararg variants: ResourceVariant): ResourceDecl = ResourceDecl(
        id = ResourceId("unused"),
        name = "unused",
        kind = kind,
        variants = variants.toList(),
    )
}
