package dev.rotalex.lutter.schema.plugin

import dev.rotalex.lutter.model.doc.PluginRequirement
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PluginId
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.SchemaBuilder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * `install` as a Kotest spec, mirroring `PluginInstallTest` assertion for
 * assertion.
 *
 * Twelfth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class PluginInstallKotestTest :
    FunSpec({

        fun buildStubs(
            block: SchemaBuilder<String, String, String, String, String>.() -> Unit,
        ): Schema<String, String, String, String, String> = Schema.build(block)

        /** A contribution over the stub registries: one component, under the plugin's own key. */
        fun contribution(
            id: String,
            version: String = "1.0.0",
            dependsOn: List<PluginRequirement> = emptyList(),
            component: String = id,
        ): SchemaContribution<String, String, String, String, String> {
            val descriptor =
                PluginDescriptor(
                    id = PluginId(id),
                    version = version,
                    apiVersion = 1,
                    dependsOn = dependsOn,
                )
            return object : SchemaContribution<String, String, String, String, String> {
                override val descriptor: PluginDescriptor = descriptor

                override fun contribute(builder: SchemaBuilder<String, String, String, String, String>) {
                    builder.component(ComponentType(component), id)
                }
            }
        }

        test("an installed contribution reaches the schema and is recorded") {
            val schema =
                buildStubs { install(contribution("lutter.badge")) }

            schema.components.get(ComponentType("lutter.badge")) shouldBe "lutter.badge"
            schema.contributors.map { it.id } shouldBe listOf(PluginId("lutter.badge"))
        }

        test("contributors keep installation order") {
            val schema =
                buildStubs {
                    install(contribution("lutter.second"))
                    install(contribution("lutter.first"))
                }

            schema.contributors.map { it.id } shouldBe
                listOf(PluginId("lutter.second"), PluginId("lutter.first"))
        }

        test("a schema with no plugins has no contributors") {
            val schema =
                buildStubs { component(ComponentType("core.Column"), "stub") }

            schema.contributors shouldBe emptyList()
        }

        test("one id installed twice is refused and the second contributes nothing") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        install(contribution("lutter.badge", version = "1.0.0", component = "lutter.first"))
                        install(contribution("lutter.badge", version = "2.0.0", component = "lutter.second"))
                    }
                }

            ("lutter.badge" in failure.message.orEmpty()) shouldBe true
            ("1.0.0" in failure.message.orEmpty()) shouldBe true
            ("2.0.0" in failure.message.orEmpty()) shouldBe true
        }

        test("a refused duplicate did not register its components") {
            val builder =
                SchemaBuilder<String, String, String, String, String>().apply {
                    install(contribution("lutter.badge", component = "lutter.first"))
                }

            shouldThrow<SchemaBuildException> {
                builder.install(contribution("lutter.badge", component = "lutter.second"))
            }

            val schema =
                builder.build()
            schema.components.get(ComponentType("lutter.first")) shouldBe "lutter.badge"
            schema.components.get(ComponentType("lutter.second")) shouldBe null
            schema.contributors.size shouldBe 1
        }

        test("a missing dependency is refused before contributing") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        install(
                            contribution(
                                "lutter.badge",
                                dependsOn =
                                    listOf(PluginRequirement(PluginId("lutter.core"), "1.0.0")),
                            ),
                        )
                    }
                }

            ("lutter.badge" in failure.message.orEmpty()) shouldBe true
            ("lutter.core" in failure.message.orEmpty()) shouldBe true
            ("not installed" in failure.message.orEmpty()) shouldBe true
        }

        test("a dependency installed first satisfies the requirement") {
            val schema =
                buildStubs {
                    install(contribution("lutter.core"))
                    install(
                        contribution(
                            "lutter.badge",
                            dependsOn = listOf(PluginRequirement(PluginId("lutter.core"), "1.0.0")),
                        ),
                    )
                }

            schema.contributors.map { it.id } shouldBe
                listOf(PluginId("lutter.core"), PluginId("lutter.badge"))
        }

        test("a dependency at another version is refused naming both") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        install(contribution("lutter.core", version = "1.0.0"))
                        install(
                            contribution(
                                "lutter.badge",
                                dependsOn =
                                    listOf(PluginRequirement(PluginId("lutter.core"), "2.0.0")),
                            ),
                        )
                    }
                }

            ("2.0.0" in failure.message.orEmpty()) shouldBe true
            ("1.0.0" in failure.message.orEmpty()) shouldBe true
        }

        test("a contribution that duplicates a key fails as a schema build failure") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        component(ComponentType("lutter.badge"), "already here")
                        install(contribution("lutter.badge"))
                    }
                }

            ("lutter.badge" in failure.message.orEmpty()) shouldBe true
        }
    })
