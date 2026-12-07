package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bundled image bytes through [DocumentResources]: decoded when they decode, a miss otherwise. */
@OptIn(ExperimentalEncodingApi::class)
class DocumentResourcesImageTest {

    private val declarations: Map<ResourceId, ResourceDecl> = mapOf(
        ResourceId("r_logo") to ResourceDecl(
            id = ResourceId("r_logo"),
            name = "logo",
            kind = ResourceKind.Image,
            variants = listOf(ResourceVariant(emptySet(), ResourceSource.Bundled("images/logo.png"))),
        ),
    )

    @Test
    fun `bundled image bytes decode to a bitmap`() {
        val loaded: LoadedResource =
            DocumentResources(declarations, root = { PNG_1X1 })
                .loadOrMissing(ResourceId("r_logo"))

        assertTrue(loaded is LoadedResource.Image, "expected an image, got $loaded")
        assertEquals(1, loaded.bitmap.width)
        assertEquals(1, loaded.bitmap.height)
    }

    @Test
    fun `an image with no root is a miss`() {
        assertEquals(
            LoadedResource.Missing,
            DocumentResources(declarations).loadOrMissing(ResourceId("r_logo")),
        )
    }

    private companion object {
        /** A 1x1 transparent PNG: the smallest bytes that decode to a real bitmap. */
        val PNG_1X1: ByteArray = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=",
        )
    }
}
