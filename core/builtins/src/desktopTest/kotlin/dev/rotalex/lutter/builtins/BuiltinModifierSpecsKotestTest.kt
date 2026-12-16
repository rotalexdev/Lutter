package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The builtin modifiers as a Kotest spec, mirroring
 * `BuiltinModifierSpecsTest` assertion for assertion.
 *
 * Fourth file of the T2 migration inside `:core:builtins`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BuiltinModifierSpecsKotestTest :
    FunSpec({

        val specs =
            LayoutModifiers.all + DecorationModifiers.all + InteractionModifiers.all

        test("weight is gated on the row scope and emits one call") {
            WeightModifier.spec.type shouldBe ModifierType("layout.weight")
            WeightModifier.spec.requiresScope shouldBe setOf(LayoutScopes.Row)
            WeightModifier.spec.emit.function shouldBe
                KotlinSymbol("androidx.compose.foundation.layout", "weight")
            WeightModifier.spec.emit.cases shouldBe emptyList()
            WeightModifier.spec.params.map { it.key } shouldBe listOf(PropertyKey("weight"))
            WeightModifier.spec.params
                .single()
                .default shouldBe Value.Float32(1f)
        }

        test("padding picks a call from which arguments are present") {
            PaddingModifier.spec.params.map { it.key } shouldBe
                listOf(PropertyKey("all"), PropertyKey("horizontal"), PropertyKey("vertical"))
            val cases = PaddingModifier.spec.emit.cases
            cases.size shouldBe 4
            cases.map { it.pattern } shouldBe
                listOf(
                    "padding({all})",
                    "padding(horizontal = {horizontal}, vertical = {vertical})",
                    "padding(horizontal = {horizontal})",
                    "padding(vertical = {vertical})",
                )
            cases.first().whenPresent shouldBe setOf(PropertyKey("all"))
            cases[1].whenPresent shouldBe
                setOf(PropertyKey("horizontal"), PropertyKey("vertical"))
        }

        test("the argument-free modifiers carry no params and no cases") {
            val bare: List<ModifierSpec> =
                listOf(
                    FillMaxSizeModifier.spec,
                    FillMaxWidthModifier.spec,
                    FillMaxHeightModifier.spec,
                )
            bare.forEach { spec ->
                spec.params shouldBe emptyList()
                spec.emit.cases shouldBe emptyList()
                spec.requiresScope shouldBe emptySet()
            }
            FillMaxSizeModifier.spec.emit.function.packageName shouldBe
                "androidx.compose.foundation.layout"
        }

        test("clickable emits the propertyless call with its trailing lambda") {
            ClickableModifier.spec.params shouldBe emptyList()
            ClickableModifier.spec.requiresScope shouldBe emptySet()
            val cases = ClickableModifier.spec.emit.cases
            cases.size shouldBe 1
            cases.single().whenPresent shouldBe emptySet()

            cases.single().pattern shouldBe "clickable {{ }}"
            ClickableModifier.spec.emit.function shouldBe
                KotlinSymbol("androidx.compose.foundation", "clickable")
        }

        test("the enum-typed arguments name the enum type they read") {
            AlignModifier.alignment.type shouldBe TypeRef.Enum(AlignmentSpec.Id)
            ClipModifier.shape.type shouldBe TypeRef.Enum(ShapeSpec.Id)
            ClipModifier.spec.emit.function.packageName shouldBe "androidx.compose.ui.draw"
        }

        test("the set is the plan's fifteen, and no type is claimed twice") {
            specs.size shouldBe 15
            specs.map { it.type }.toSet().size shouldBe specs.size
            specs.map { it.type.value }.sorted() shouldBe
                listOf(
                    "decoration.alpha",
                    "decoration.background",
                    "decoration.border",
                    "decoration.clip",
                    "interaction.clickable",
                    "layout.align",
                    "layout.fillMaxHeight",
                    "layout.fillMaxSize",
                    "layout.fillMaxWidth",
                    "layout.height",
                    "layout.offset",
                    "layout.padding",
                    "layout.size",
                    "layout.weight",
                    "layout.width",
                )
        }

        test("a scope has one spelling, shared by the slot that provides it") {
            LayoutScopes.Row.value shouldBe "compose.RowScope"
            LayoutScopes.Column.value shouldBe "compose.ColumnScope"
            LayoutScopes.Box.value shouldBe "compose.BoxScope"
            ColumnSpec.children.provides shouldBe setOf(LayoutScopes.Column)
            RowSpec.children.provides shouldBe setOf(LayoutScopes.Row)
            BoxSpec.children.provides shouldBe setOf(LayoutScopes.Box)
        }

        test("the schema pair wires the modifiers and the enums they read") {
            val schema: Schema<ComponentSpec, ModifierSpec, String, String, TypeSpec> =
                Schema.build<ComponentSpec, ModifierSpec, String, String, TypeSpec> {
                    registerBuiltinModifiers()
                    registerBuiltinEnums()
                }

            specs.forEach { spec ->
                schema.modifiers[spec.type] shouldBeSameInstanceAs spec
            }
            schema.modifiers.all().size shouldBe 15
            schema.types[AlignmentSpec.Id].shouldBeInstanceOf<EnumTypeSpec>()
            schema.types[ShapeSpec.Id].shouldBeInstanceOf<EnumTypeSpec>()
        }

        test("outside the pair nothing resolves") {
            val schema: Schema<ComponentSpec, ModifierSpec, String, String, TypeSpec> =
                Schema.build<ComponentSpec, ModifierSpec, String, String, TypeSpec> {
                    registerBuiltinModifiers()
                }

            schema.modifiers[ModifierType("layout.ghost")] shouldBe null
            schema.types[AlignmentSpec.Id] shouldBe null
        }

        test("the alignment enum is the nine entries with member-qualified symbols") {
            AlignmentSpec.entries.map { it.name } shouldBe
                listOf(
                    "TopLeft",
                    "TopCenter",
                    "TopRight",
                    "CenterLeft",
                    "Center",
                    "CenterRight",
                    "BottomLeft",
                    "BottomCenter",
                    "BottomRight",
                )
            AlignmentSpec.entries[4].kotlin shouldBe
                KotlinSymbol("androidx.compose.ui", "Alignment.Center")
            AlignmentSpec.entries[0].kotlin shouldBe
                KotlinSymbol("androidx.compose.ui", "AbsoluteAlignment.TopLeft")
            AlignmentSpec.spec.id shouldBe AlignmentSpec.Id
        }

        test("the shape enum names the two shapes a clip can carry") {
            ShapeSpec.entries.map { it.name } shouldBe listOf("Rectangle", "Circle")
            ShapeSpec.entries.map { it.kotlin } shouldBe
                listOf(
                    KotlinSymbol("androidx.compose.ui.graphics", "RectangleShape"),
                    KotlinSymbol("androidx.compose.foundation.shape", "CircleShape"),
                )
        }
    })
