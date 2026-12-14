package dev.rotalex.lutter.schema

import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.schema.registry.DuplicateKeyException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/**
 * The schema contract as a Kotest spec, mirroring `SchemaTest` assertion for assertion.
 *
 * Third file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SchemaKotestTest :
    FunSpec({

        fun buildStubs(
            block: SchemaBuilder<String, String, String, String, String>.() -> Unit,
        ): Schema<String, String, String, String, String> = Schema.build(block)

        fun componentCount(schema: Schema<String, String, String, String, String>): Int = schema.components.all().size

        test("duplicate component fails naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        component(ComponentType("core.Column"), "first")
                        component(ComponentType("core.Column"), "second")
                    }
                }

            ("core.Column" in failure.message.orEmpty()) shouldBe true
            ("components" in failure.message.orEmpty()) shouldBe true
        }

        test("each registry names itself in duplicate failures") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        modifier(ModifierType("layout.padding"), "first")
                        modifier(ModifierType("layout.padding"), "second")
                    }
                }

            ("layout.padding" in failure.message.orEmpty()) shouldBe true
            ("modifiers" in failure.message.orEmpty()) shouldBe true
        }

        test("duplicate cause stays a duplicate key failure") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    buildStubs {
                        action(ActionId("nav.navigate"), "first")
                        action(ActionId("nav.navigate"), "second")
                    }
                }

            failure.cause.shouldBeInstanceOf<DuplicateKeyException>()
        }

        test("built schema exposes all five registries read-only") {
            val schema =
                buildStubs {
                    component(ComponentType("core.Column"), "column")
                    modifier(ModifierType("layout.padding"), "padding")
                    action(ActionId("nav.navigate"), "navigate")
                    function(FunctionId("list.isNotEmpty"), "isNotEmpty")
                    type(TypeId("Align"), "align")
                }

            componentCount(schema) shouldBe 1
            schema.components.require(ComponentType("core.Column")) shouldBe "column"
            schema.modifiers.require(ModifierType("layout.padding")) shouldBe "padding"
            schema.actions.require(ActionId("nav.navigate")) shouldBe "navigate"
            schema.functions.require(FunctionId("list.isNotEmpty")) shouldBe "isNotEmpty"
            schema.types.require(TypeId("Align")) shouldBe "align"
            schema.components.all() shouldBe listOf("column")
        }

        test("schema sees only what was registered before build") {
            val builder = SchemaBuilder<String, String, String, String, String>()
            builder.component(ComponentType("core.Column"), "column")
            val schema: Schema<String, String, String, String, String> = builder.build()
            builder.component(ComponentType("core.Row"), "row")

            schema.components.all() shouldBe listOf("column")
        }

        test("empty schema has five empty registries") {
            val schema = buildStubs { }

            schema.components.all() shouldBe emptyList()
            schema.modifiers.all() shouldBe emptyList()
            schema.actions.all() shouldBe emptyList()
            schema.functions.all() shouldBe emptyList()
            schema.types.all() shouldBe emptyList()
        }
    })
