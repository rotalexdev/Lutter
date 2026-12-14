package dev.rotalex.lutter.schema.plugin

import dev.rotalex.lutter.model.doc.PluginRequirement
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PluginId
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.SchemaBuilder
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The plugin contribution contract as a Kotest spec, mirroring
 * `SchemaContributionTest` assertion for assertion.
 *
 * Second file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SchemaContributionKotestTest :
    FunSpec({

        val textSpec: ComponentSpec =
            componentSpec(ComponentType("m3.Text"), version = 1) {
                metadata(displayName = "Text", category = Category.Basic)
                intrinsic()
            }

        val descriptor: PluginDescriptor =
            PluginDescriptor(
                id = PluginId("lutter.material3"),
                version = "1.0",
                apiVersion = 1,
            )

        val contributionDescriptor: PluginDescriptor = descriptor

        val contribution: SchemaContribution<ComponentSpec, String, String, String, String> =
            object : SchemaContribution<ComponentSpec, String, String, String, String> {
                override val descriptor: PluginDescriptor = contributionDescriptor

                override fun contribute(builder: SchemaBuilder<ComponentSpec, String, String, String, String>) {
                    builder.component(textSpec)
                }
            }

        test("a descriptor carries identity version api and no deps by default") {
            descriptor.id shouldBe PluginId("lutter.material3")
            descriptor.version shouldBe "1.0"
            descriptor.apiVersion shouldBe 1
            descriptor.dependsOn shouldBe emptyList()
        }

        test("a descriptor carries its dependencies") {
            val plugin =
                PluginDescriptor(
                    id = PluginId("lutter.extended"),
                    version = "2.0",
                    apiVersion = 1,
                    dependsOn = listOf(PluginRequirement(PluginId("lutter.material3"), "1.0")),
                )

            plugin.dependsOn shouldBe
                listOf(PluginRequirement(PluginId("lutter.material3"), "1.0"))
        }

        test("a contribution installs its specs into the builder") {
            val schema: Schema<ComponentSpec, String, String, String, String> =
                Schema.build<ComponentSpec, String, String, String, String> {
                    contribution.contribute(this)
                }

            schema.components.require(ComponentType("m3.Text")) shouldBeSameInstanceAs textSpec
        }

        test("installing twice fails naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<ComponentSpec, String, String, String, String> {
                        contribution.contribute(this)
                        contribution.contribute(this)
                    }
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
            ("components" in failure.message.orEmpty()) shouldBe true
        }
    })
