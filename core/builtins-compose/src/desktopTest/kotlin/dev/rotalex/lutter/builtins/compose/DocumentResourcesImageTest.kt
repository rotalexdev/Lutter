package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import androidx.compose.ui.text.font.FontFamily
import java.io.File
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
        ResourceId("r_body") to ResourceDecl(
            id = ResourceId("r_body"),
            name = "body",
            kind = ResourceKind.Font,
            variants = listOf(ResourceVariant(emptySet(), ResourceSource.Bundled("font/body.ttf"))),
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

    @Test
    fun `bundled font bytes decode to a family`() {
        val bytes: ByteArray = File(FONT_PATH).readBytes()
        val loaded: LoadedResource =
            DocumentResources(declarations, root = { bytes }).loadOrMissing(ResourceId("r_body"))

        assertTrue(loaded is LoadedResource.Font, "expected a font, got $loaded")
        assertTrue(loaded.family != FontFamily.Default, "expected a decoded family, got the default")
    }

    @Test
    fun `undecodable font bytes are a miss`() {
        val loaded: LoadedResource =
            DocumentResources(declarations, root = { "not a font".encodeToByteArray() })
                .loadOrMissing(ResourceId("r_body"))

        assertEquals(LoadedResource.Missing, loaded)
    }

    @Test
    fun `a verified embedded image decodes to a bitmap with no root`() {
        val decl = ResourceDecl(
            id = ResourceId("r_emblem"),
            name = "emblem",
            kind = ResourceKind.Image,
            variants = listOf(
                ResourceVariant(
                    emptySet(),
                    ResourceSource.Embedded(PNG_1X1.sha256Hex(), Base64.encode(PNG_1X1)),
                ),
            ),
        )
        val loaded: LoadedResource =
            DocumentResources(mapOf(ResourceId("r_emblem") to decl))
                .loadOrMissing(ResourceId("r_emblem"))

        assertTrue(loaded is LoadedResource.Image, "expected an image, got $loaded")
        assertEquals(1, loaded.bitmap.width)
    }

    private companion object {
        const val FONT_PATH: String =
            "../../integration/generated-compile/src/commonMain/composeResources/font/body.ttf"

        /** A 1x1 transparent PNG: the smallest bytes that decode to a real bitmap. */
        val PNG_1X1: ByteArray = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=",
        )
    }
}
