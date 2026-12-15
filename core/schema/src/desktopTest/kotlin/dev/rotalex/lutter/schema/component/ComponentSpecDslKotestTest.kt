package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The component DSL surface as a Kotest spec, mirroring
 * `ComponentSpecDslTest` assertion for assertion.
 *
 * Thirteenth and last file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ComponentSpecDslKotestTest :
    FunSpec({

        val text: PropertySpec<String> =
            prop("text", TypeRef.Str, required = true)
        val color: PropertySpec<ColorArgb?> =
            prop("color", TypeRef.Nullable(TypeRef.Color))
        val style: PropertySpec<TokenName?> =
            prop("style", TypeRef.Nullable(TypeRef.Token(TokenKind.Typography)))

        val textSpec: ComponentSpec =
            componentSpec(ComponentType("m3.Text"), version = 1) {
                metadata(displayName = "Text", category = Category.Basic)
                property(text)
                property(color)
                property(style)
                composeCall(KotlinSymbol("androidx.compose.material3", "Text")) {
                    param("text", from = text, positional = Positional.WhenSole)
                    param("color", from = color)
                    param("style", from = style)
                }
            }

        val typeAlign: TypeId =
            TypeId("Align")

        val columnSpec: ComponentSpec =
            componentSpec(ComponentType("core.Column"), version = 1) {
                metadata(displayName = "Column", category = Category.Layout)
                property(prop<Float>("spacing", TypeRef.Nullable(TypeRef.Dp)))
                property(prop<String>("verticalArrangement", TypeRef.Nullable(TypeRef.Enum(typeAlign))))
                rule(PropertyRule.MutuallyExclusive(setOf(PropertyKey("spacing"), PropertyKey("verticalArrangement"))))
                slot("content", Cardinality.Many, provides = setOf(ScopeId("compose.ColumnScope")))
                event("onClick")
                composeCall(KotlinSymbol("androidx.compose.foundation.layout", "Column")) {
                    param(
                        "verticalArrangement",
                        from = listOf(PropertyKey("spacing"), PropertyKey("verticalArrangement")),
                        emit =
                            ValueEmit.Cases(
                                listOf(
                                    EmitCase(
                                        setOf(PropertyKey("spacing")),
                                        "Arrangement.spacedBy({spacing})",
                                    ),
                                    EmitCase(
                                        setOf(PropertyKey("verticalArrangement")),
                                        "{verticalArrangement}",
                                    ),
                                ),
                            ),
                    )
                    slot("content", LambdaTarget.Trailing)
                }
            }

        test("the dsl builds the text shape") {
            textSpec.type shouldBe ComponentType("m3.Text")
            textSpec.version shouldBe 1
            textSpec.metadata.displayName shouldBe "Text"
            textSpec.metadata.category shouldBe Category.Basic
            textSpec.properties.map { it.key } shouldBe listOf(text.key, color.key, style.key)

            val call =
                textSpec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Text")
            call.modifierParam shouldBe "modifier"
            call.params.map { it.param } shouldBe listOf("text", "color", "style")
            call.params.first().positional shouldBe Positional.WhenSole
        }

        test("prop carries its declaration and the quiet defaults") {
            text.key shouldBe PropertyKey("text")
            text.type shouldBe TypeRef.Str
            text.required shouldBe true

            color.default shouldBe null
            color.required shouldBe false
            color.bindable shouldBe true
            color.editor shouldBe EditorHints.None
            color.doc shouldBe ""
        }

        test("a fresh spec says nothing beyond its declaration") {
            textSpec.availability shouldBe PlatformTag.ALL
            textSpec.modifiers shouldBe ModifierPolicy.All
            textSpec.rules shouldBe emptyList()
            textSpec.slots shouldBe emptyList()
            textSpec.events shouldBe emptyList()
            textSpec.origin shouldBe SpecOrigin.Static
        }

        test("the column shape carries rules slots events and cases") {
            columnSpec.rules.size shouldBe 1
            columnSpec.rules.single() shouldBe
                PropertyRule.MutuallyExclusive(
                    setOf(PropertyKey("spacing"), PropertyKey("verticalArrangement")),
                )
            columnSpec.slots.single().cardinality shouldBe Cardinality.Many
            columnSpec.slots.single().provides shouldBe setOf(ScopeId("compose.ColumnScope"))
            columnSpec.events.size shouldBe 1

            val call =
                columnSpec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            val arrangement =
                call.params.single()
            arrangement.from shouldBe
                listOf(PropertyKey("spacing"), PropertyKey("verticalArrangement"))
            arrangement.emit.shouldBeInstanceOf<ValueEmit.Cases>()
            call.slots.size shouldBe 1
        }

        test("the joint registers the spec under its own type") {
            val schema: ComponentSchema<String, String, String, String> =
                Schema.build<ComponentSpec, String, String, String, String> {
                    component(textSpec)
                    component(columnSpec)
                }

            schema.components.require(ComponentType("m3.Text")) shouldBeSameInstanceAs textSpec
            schema.components.require(ComponentType("core.Column")) shouldBeSameInstanceAs columnSpec
            schema.components.all() shouldBe listOf(columnSpec, textSpec)
        }

        test("two specs on one key fail naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<ComponentSpec, String, String, String, String> {
                        component(textSpec)
                        component(textSpec)
                    }
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
            ("components" in failure.message.orEmpty()) shouldBe true
        }

        test("a spec without codegen fails naming it") {
            val failure =
                shouldThrow<IllegalStateException> {
                    componentSpec(ComponentType("m3.Text"), version = 1) {
                        metadata(displayName = "Text", category = Category.Basic)
                        property(text)
                    }
                }

            ("codegen" in failure.message.orEmpty()) shouldBe true
        }

        test("a spec without metadata fails naming it") {
            val failure =
                shouldThrow<IllegalStateException> {
                    componentSpec(ComponentType("m3.Text"), version = 1) {
                        intrinsic()
                    }
                }

            ("metadata" in failure.message.orEmpty()) shouldBe true
        }

        test("a second codegen fails instead of overriding") {
            shouldThrow<IllegalStateException> {
                componentSpec(ComponentType("m3.Text"), version = 1) {
                    metadata(displayName = "Text", category = Category.Basic)
                    intrinsic()
                    intrinsic()
                }
            }
        }

        test("a second metadata block fails instead of overriding") {
            shouldThrow<IllegalStateException> {
                componentSpec(ComponentType("m3.Text"), version = 1) {
                    metadata(displayName = "Text", category = Category.Basic)
                    metadata(displayName = "Text", category = Category.Basic)
                    intrinsic()
                }
            }
        }
    })
