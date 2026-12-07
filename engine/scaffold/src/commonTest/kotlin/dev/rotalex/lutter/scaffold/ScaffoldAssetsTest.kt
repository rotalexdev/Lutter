package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The scaffold half of Phase 20 images: supplied payloads land in `composeResources/drawable`,
 * per variant, and a variant with no payload is refused instead of silently skipped.
 */
class ScaffoldAssetsTest {

    private val spec: ProjectSpec = ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

    private fun decl(vararg variants: ResourceVariant): ResourceDecl = ResourceDecl(
        id = ResourceId("r_hero"),
        name = "hero",
        kind = ResourceKind.Image,
        variants = variants.toList(),
    )

    private fun bundled(path: String): ResourceVariant =
        ResourceVariant(emptySet(), ResourceSource.Bundled(path))

    private fun generate(
        resources: Map<ResourceId, ResourceDecl>,
        assets: List<ScaffoldAsset> = emptyList(),
    ) = ScaffoldGenerator.generate(
        spec = spec,
        resources = resources,
        assets = assets,
    )

    @Test
    fun `an image asset lands in the drawable directory with its bytes`() {
        val bytes = byteArrayOf(1, 2, 3)
        val files = generate(
            resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.png"))),
            assets = listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "png", bytes)),
        )

        val file = files.files.single { it.path == DRAWABLE }
        assertContentEquals(bytes, checkNotNull(file.bytes))
        assertEquals("", file.content)
    }

    @Test
    fun `a density variant lands in its bucket directory`() {
        val variants = listOf(ResourceVariant(setOf(Qualifier.Density(320)), ResourceSource.Bundled("hero.png")))
        val files = generate(
            resources = mapOf(ResourceId("r_hero") to decl(*variants.toTypedArray())),
            assets = listOf(
                ScaffoldAsset(ResourceId("r_hero"), setOf(Qualifier.Density(320)), "png", byteArrayOf(9)),
            ),
        )

        assertTrue(DENSITY_DRAWABLE in files.files.map { it.path }, "got ${files.files.map { it.path }}")
    }

    @Test
    fun `an image variant with no asset is refused by name`() {
        val refusal = assertFailsWith<IllegalArgumentException> {
            generate(resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.png"))))
        }

        assertTrue(refusal.message.orEmpty().contains("r_hero"), refusal.message.orEmpty())
    }

    @Test
    fun `an unsupported drawable extension is refused by name`() {
        val refusal = assertFailsWith<IllegalArgumentException> {
            generate(
                resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.svg"))),
                assets = listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "svg", byteArrayOf(1))),
            )
        }

        assertTrue(refusal.message.orEmpty().contains("svg"), refusal.message.orEmpty())
    }

    @Test
    fun `without image declarations no drawable is written`() {
        val files = generate(resources = emptyMap())

        assertFalse(files.files.any { it.path.contains("drawable") }, "got ${files.files.map { it.path }}")
    }

    @Test
    fun `a font asset lands in the font directory`() {
        val font = ResourceDecl(
            id = ResourceId("r_body"),
            name = "body",
            kind = ResourceKind.Font,
            variants = listOf(bundled("font/body.ttf")),
        )
        val bytes = byteArrayOf(7, 7, 7)
        val files = generate(
            resources = mapOf(ResourceId("r_body") to font),
            assets = listOf(ScaffoldAsset(ResourceId("r_body"), emptySet(), "ttf", bytes)),
        )

        val file = files.files.single { it.path == FONT }
        assertContentEquals(bytes, checkNotNull(file.bytes))
    }

    @Test
    fun `a qualified font variant is refused by name`() {
        val font = ResourceDecl(
            id = ResourceId("r_body"),
            name = "body",
            kind = ResourceKind.Font,
            variants = listOf(
                ResourceVariant(setOf(Qualifier.Locale("es")), ResourceSource.Bundled("font/body.ttf")),
            ),
        )

        val refusal = assertFailsWith<IllegalArgumentException> {
            generate(
                resources = mapOf(ResourceId("r_body") to font),
                assets = listOf(
                    ScaffoldAsset(ResourceId("r_body"), setOf(Qualifier.Locale("es")), "ttf", byteArrayOf(1)),
                ),
            )
        }

        assertTrue(refusal.message.orEmpty().contains("r_body"), refusal.message.orEmpty())
    }

    @Test
    fun `an embedded asset sniffs its drawable type from its bytes`() {
        val decl = ResourceDecl(
            id = ResourceId("r_hero"),
            name = "hero",
            kind = ResourceKind.Image,
            variants = listOf(
                ResourceVariant(emptySet(), ResourceSource.Embedded("0".repeat(64), "AAAA")),
            ),
        )
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val files = generate(
            resources = mapOf(ResourceId("r_hero") to decl),
            assets = listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "", png)),
        )

        val file = files.files.single { it.path == DRAWABLE }
        assertContentEquals(png, checkNotNull(file.bytes))
    }

    @Test
    fun `unrecognised embedded asset bytes are refused by name`() {
        val decl = ResourceDecl(
            id = ResourceId("r_hero"),
            name = "hero",
            kind = ResourceKind.Image,
            variants = listOf(
                ResourceVariant(emptySet(), ResourceSource.Embedded("0".repeat(64), "AAAA")),
            ),
        )

        val refusal = assertFailsWith<IllegalArgumentException> {
            generate(
                resources = mapOf(ResourceId("r_hero") to decl),
                assets = listOf(ScaffoldAsset(ResourceId("r_hero"), emptySet(), "", byteArrayOf(1, 2, 3))),
            )
        }

        assertTrue(refusal.message.orEmpty().contains("r_hero"), refusal.message.orEmpty())
    }

    private companion object {
        const val DRAWABLE: String =
            "shared/src/commonMain/composeResources/drawable/hero.png"
        const val DENSITY_DRAWABLE: String =
            "shared/src/commonMain/composeResources/drawable-xhdpi/hero.png"
        const val FONT: String =
            "shared/src/commonMain/composeResources/font/body.ttf"
    }
}
