package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/**
 * The scaffold image assets as a Kotest spec, mirroring
 * `ScaffoldAssetsTest` assertion for assertion.
 *
 * Third file of the T2 migration inside `:core:scaffold`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScaffoldAssetsKotestTest :
    FunSpec({

        val spec: ProjectSpec =
            ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

        fun decl(vararg variants: ResourceVariant): ResourceDecl =
            ResourceDecl(
                id = ResourceId("r_hero"),
                name = "hero",
                kind = ResourceKind.Image,
                variants = variants.toList(),
            )

        fun bundled(path: String): ResourceVariant = ResourceVariant(emptySet(), ResourceSource.Bundled(path))

        fun generate(
            resources: Map<ResourceId, ResourceDecl>,
            assets: List<ScaffoldAsset> = emptyList(),
        ) = ScaffoldGenerator.generate(
            spec = spec,
            resources = resources,
            assets = assets,
        )

        test("an image asset lands in the drawable directory with its bytes") {
            val bytes =
                byteArrayOf(1, 2, 3)
            val files =
                generate(
                    resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.png"))),
                    assets =
                        listOf(
                            ScaffoldAsset(ResourceId("r_hero"), emptySet(), "png", bytes),
                        ),
                )

            val file = files.files.single { it.path == DRAWABLE }
            file.bytes shouldBe bytes
            file.content shouldBe ""
        }

        test("a density variant lands in its bucket directory") {
            val variants =
                listOf(
                    ResourceVariant(setOf(Qualifier.Density(320)), ResourceSource.Bundled("hero.png")),
                )
            val files =
                generate(
                    resources = mapOf(ResourceId("r_hero") to decl(*variants.toTypedArray())),
                    assets =
                        listOf(
                            ScaffoldAsset(
                                ResourceId("r_hero"),
                                setOf(Qualifier.Density(320)),
                                "png",
                                byteArrayOf(9),
                            ),
                        ),
                )

            files.files.map { it.path } shouldContain DENSITY_DRAWABLE
        }

        test("an image variant with no asset is refused by name") {
            val refusal =
                shouldThrow<IllegalArgumentException> {
                    generate(resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.png"))))
                }

            ("r_hero" in refusal.message.orEmpty()) shouldBe true
        }

        test("an unsupported drawable extension is refused by name") {
            val refusal =
                shouldThrow<IllegalArgumentException> {
                    generate(
                        resources = mapOf(ResourceId("r_hero") to decl(bundled("hero.svg"))),
                        assets =
                            listOf(
                                ScaffoldAsset(ResourceId("r_hero"), emptySet(), "svg", byteArrayOf(1)),
                            ),
                    )
                }

            ("svg" in refusal.message.orEmpty()) shouldBe true
        }

        test("without image declarations no drawable is written") {
            val files =
                generate(resources = emptyMap())

            files.files.any { it.path.contains("drawable") } shouldBe false
        }

        test("a font asset lands in the font directory") {
            val font =
                ResourceDecl(
                    id = ResourceId("r_body"),
                    name = "body",
                    kind = ResourceKind.Font,
                    variants = listOf(bundled("font/body.ttf")),
                )
            val bytes =
                byteArrayOf(7, 7, 7)
            val files =
                generate(
                    resources = mapOf(ResourceId("r_body") to font),
                    assets =
                        listOf(
                            ScaffoldAsset(ResourceId("r_body"), emptySet(), "ttf", bytes),
                        ),
                )

            val file = files.files.single { it.path == FONT }
            file.bytes shouldBe bytes
        }

        test("a qualified font variant is refused by name") {
            val font =
                ResourceDecl(
                    id = ResourceId("r_body"),
                    name = "body",
                    kind = ResourceKind.Font,
                    variants =
                        listOf(
                            ResourceVariant(
                                setOf(Qualifier.Locale("es")),
                                ResourceSource.Bundled("font/body.ttf"),
                            ),
                        ),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> {
                    generate(
                        resources = mapOf(ResourceId("r_body") to font),
                        assets =
                            listOf(
                                ScaffoldAsset(
                                    ResourceId("r_body"),
                                    setOf(Qualifier.Locale("es")),
                                    "ttf",
                                    byteArrayOf(1),
                                ),
                            ),
                    )
                }

            ("r_body" in refusal.message.orEmpty()) shouldBe true
        }

        test("an embedded asset sniffs its drawable type from its bytes") {
            val decl =
                ResourceDecl(
                    id = ResourceId("r_hero"),
                    name = "hero",
                    kind = ResourceKind.Image,
                    variants =
                        listOf(
                            ResourceVariant(
                                emptySet(),
                                ResourceSource.Embedded("0".repeat(64), "AAAA"),
                            ),
                        ),
                )
            val png =
                byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
            val files =
                generate(
                    resources = mapOf(ResourceId("r_hero") to decl),
                    assets =
                        listOf(
                            ScaffoldAsset(ResourceId("r_hero"), emptySet(), "", png),
                        ),
                )

            val file = files.files.single { it.path == DRAWABLE }
            file.bytes shouldBe png
        }

        test("unrecognised embedded asset bytes are refused by name") {
            val decl =
                ResourceDecl(
                    id = ResourceId("r_hero"),
                    name = "hero",
                    kind = ResourceKind.Image,
                    variants =
                        listOf(
                            ResourceVariant(
                                emptySet(),
                                ResourceSource.Embedded("0".repeat(64), "AAAA"),
                            ),
                        ),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> {
                    generate(
                        resources = mapOf(ResourceId("r_hero") to decl),
                        assets =
                            listOf(
                                ScaffoldAsset(ResourceId("r_hero"), emptySet(), "", byteArrayOf(1, 2, 3)),
                            ),
                    )
                }

            ("r_hero" in refusal.message.orEmpty()) shouldBe true
        }
    })

const val DRAWABLE: String =
    "shared/src/commonMain/composeResources/drawable/hero.png"
const val DENSITY_DRAWABLE: String =
    "shared/src/commonMain/composeResources/drawable-xhdpi/hero.png"
const val FONT: String =
    "shared/src/commonMain/composeResources/font/body.ttf"
