package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Embedded payloads through [DocumentResources]: verified bytes answer, anything else misses. */
class DocumentResourcesEmbeddedTest {

    private val resources = DocumentResources(
        mapOf(
            ResourceId("r_greeting") to decl(
                ResourceKind.String,
                ResourceSource.Embedded(HELLO_HASH, "aGVsbG8="),
            ),
            ResourceId("r_license") to decl(
                ResourceKind.File,
                ResourceSource.Embedded(HELLO_HASH, "aGVsbG8="),
            ),
            ResourceId("r_corrupt_string") to decl(
                ResourceKind.String,
                ResourceSource.Embedded(ZERO_HASH, "aGVsbG8="),
            ),
            ResourceId("r_corrupt_file") to decl(
                ResourceKind.File,
                ResourceSource.Embedded(ZERO_HASH, "aGVsbG8="),
            ),
            ResourceId("r_empty") to decl(
                ResourceKind.String,
                ResourceSource.Embedded(HELLO_HASH, ""),
            ),
            ResourceId("r_garbage") to decl(
                ResourceKind.String,
                ResourceSource.Embedded(HELLO_HASH, "!!!not-base64!!!"),
            ),
        ),
    )

    @Test
    fun `a verified embedded string answers with no root at all`() {
        assertEquals("hello", resources.stringOrNull(ResourceId("r_greeting"), "en"))
    }

    @Test
    fun `a verified embedded file answers with its bytes`() {
        assertEquals(
            LoadedResource.File("hello".encodeToByteArray()),
            resources.loadOrMissing(ResourceId("r_license")),
        )
    }

    @Test
    fun `a corrupted hash is a miss in both halves`() {
        assertNull(resources.stringOrNull(ResourceId("r_corrupt_string"), "en"))
        assertEquals(LoadedResource.Missing, resources.loadOrMissing(ResourceId("r_corrupt_file")))
    }

    @Test
    fun `an empty or undecodable payload is a miss`() {
        assertNull(resources.stringOrNull(ResourceId("r_empty"), "en"))
        assertNull(resources.stringOrNull(ResourceId("r_garbage"), "en"))
    }

    private fun decl(kind: ResourceKind, source: ResourceSource): ResourceDecl = ResourceDecl(
        id = ResourceId("unused"),
        name = "unused",
        kind = kind,
        variants = listOf(ResourceVariant(emptySet(), source)),
    )

    private companion object {
        /** SHA-256 of `hello`, lowercase hex. */
        const val HELLO_HASH: String =
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"
        const val ZERO_HASH: String =
            "0000000000000000000000000000000000000000000000000000000000000000"
    }
}
