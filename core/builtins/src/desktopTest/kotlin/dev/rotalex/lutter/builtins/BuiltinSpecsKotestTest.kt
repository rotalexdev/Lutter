package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.builtins.enums.HorizontalArrangementSpec
import dev.rotalex.lutter.builtins.enums.VerticalArrangementSpec
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.Cardinality
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EventArgSpec
import dev.rotalex.lutter.schema.component.EventBinding
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.LambdaTarget
import dev.rotalex.lutter.schema.component.Positional
import dev.rotalex.lutter.schema.component.PropertyRule
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The builtin specs as a Kotest spec, mirroring `BuiltinSpecsTest`
 * assertion for assertion.
 *
 * Fifth and last file of the T2 migration inside `:core:builtins`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BuiltinSpecsKotestTest :
    FunSpec({

        val allSpecs: List<ComponentSpec> =
            listOf(
                ColumnSpec.spec,
                RowSpec.spec,
                BoxSpec.spec,
                SpacerSpec.spec,
                TextSpec.spec,
                ButtonSpec.spec,
                TextFieldSpec.spec,
                CardSpec.spec,
            )

        test("text carries the worked example's shape") {
            TextSpec.spec.type shouldBe ComponentType("m3.Text")
            TextSpec.spec.version shouldBe 1
            TextSpec.spec.metadata.category shouldBe Category.Basic
            TextSpec.spec.properties.map { it.key } shouldBe
                listOf(
                    PropertyKey("text"),
                    PropertyKey("color"),
                    PropertyKey("style"),
                    PropertyKey("fontFamily"),
                )
            TextSpec.text.required shouldBe true
            TextSpec.fontFamily.resourceKind shouldBe ResourceKind.Font

            val call =
                TextSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Text")
            call.params.map { it.param } shouldBe listOf("text", "color", "style", "fontFamily")
            call.params.first().positional shouldBe Positional.WhenSole
        }

        test("column carries spacing xor arrangement, a many slot and cases") {
            ColumnSpec.spec.type shouldBe ComponentType("core.Column")
            ColumnSpec.spec.metadata.category shouldBe Category.Layout
            ColumnSpec.spec.rules.single() shouldBe
                PropertyRule.MutuallyExclusive(setOf(PropertyKey("spacing"), PropertyKey("verticalArrangement")))
            ColumnSpec.children.cardinality shouldBe Cardinality.Many
            ColumnSpec.children.provides shouldBe setOf(LayoutScopes.Column)

            val call =
                ColumnSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            val arrangement =
                call.params.single()
            arrangement.param shouldBe "verticalArrangement"
            arrangement.from shouldBe listOf(PropertyKey("spacing"), PropertyKey("verticalArrangement"))
            val cases =
                arrangement.emit.shouldBeInstanceOf<ValueEmit.Cases>()
            cases.cases.size shouldBe 2
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("both layouts read one arrangement vocabulary") {
            ColumnSpec.ArrangementId shouldBe VerticalArrangementSpec.Id
            RowSpec.ArrangementId shouldBe HorizontalArrangementSpec.Id
            VerticalArrangementSpec.entries.map { it.name } shouldBe listOf("Top", "Center", "Bottom")
            HorizontalArrangementSpec.entries.map { it.name } shouldBe listOf("Start", "Center", "End")

            VerticalArrangementSpec.entries.map { it.kotlin.name } shouldBe
                listOf(
                    "Arrangement.Top",
                    "Arrangement.Center",
                    "Arrangement.Bottom",
                )
            val schema: Schema<ComponentSpec, ModifierSpec, String, String, TypeSpec> =
                Schema.build<ComponentSpec, ModifierSpec, String, String, TypeSpec> {
                    registerBuiltinEnums()
                }

            schema.types[VerticalArrangementSpec.Id].shouldBeInstanceOf<EnumTypeSpec>()
            schema.types[HorizontalArrangementSpec.Id].shouldBeInstanceOf<EnumTypeSpec>()
        }

        test("the schema pair wires every builtin spec") {
            val schema: Schema<ComponentSpec, String, String, String, String> =
                Schema.build<ComponentSpec, String, String, String, String> {
                    registerBuiltinSpecs()
                }

            for (spec in allSpecs) {
                schema.components[spec.type] shouldBeSameInstanceAs spec
            }
        }

        test("row is column across the other axis and provides the scope weight requires") {
            RowSpec.spec.type shouldBe ComponentType("core.Row")
            RowSpec.spec.metadata.category shouldBe Category.Layout
            RowSpec.ArrangementId shouldBe TypeId("HorizontalArrangement")
            RowSpec.spec.rules.single() shouldBe
                PropertyRule.MutuallyExclusive(setOf(PropertyKey("spacing"), PropertyKey("horizontalArrangement")))
            RowSpec.children.cardinality shouldBe Cardinality.Many
            RowSpec.children.provides shouldBe setOf(LayoutScopes.Row)

            val call =
                RowSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.foundation.layout", "Row")
            val arrangement =
                call.params.single()
            arrangement.param shouldBe "horizontalArrangement"
            arrangement.from shouldBe listOf(PropertyKey("spacing"), PropertyKey("horizontalArrangement"))
            arrangement.emit
                .shouldBeInstanceOf<ValueEmit.Cases>()
                .cases.size shouldBe 2
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("box is a scope and a call, with no property of its own") {
            BoxSpec.spec.type shouldBe ComponentType("core.Box")
            BoxSpec.spec.properties.map { it.key } shouldBe emptyList()
            BoxSpec.children.cardinality shouldBe Cardinality.Many
            BoxSpec.children.provides shouldBe setOf(LayoutScopes.Box)

            val call =
                BoxSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.foundation.layout", "Box")
            call.params shouldBe emptyList()
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("surface is a themed container with one content slot") {
            SurfaceSpec.spec.type shouldBe ComponentType("m3.Surface")
            SurfaceSpec.spec.properties.map { it.key } shouldBe
                listOf(
                    PropertyKey("color"),
                    PropertyKey("tonalElevation"),
                    PropertyKey("shadowElevation"),
                )
            SurfaceSpec.content.cardinality shouldBe Cardinality.ExactlyOne
            SurfaceSpec.content.provides shouldBe emptySet()

            val call =
                SurfaceSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Surface")
            call.params.map { it.param } shouldBe listOf("color", "tonalElevation", "shadowElevation")
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("box with constraints is the box shape with the constrained scope") {
            BoxWithConstraintsSpec.spec.type shouldBe ComponentType("core.BoxWithConstraints")
            BoxWithConstraintsSpec.spec.properties.map { it.key } shouldBe emptyList()
            BoxWithConstraintsSpec.content.cardinality shouldBe Cardinality.Many
            BoxWithConstraintsSpec.content.provides shouldBe setOf(LayoutScopes.BoxWithConstraints)

            val call =
                BoxWithConstraintsSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.foundation.layout", "BoxWithConstraints")
            call.params shouldBe emptyList()
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("spacer is its modifier and nothing else") {
            SpacerSpec.spec.type shouldBe ComponentType("core.Spacer")
            SpacerSpec.spec.properties.map { it.key } shouldBe emptyList()
            SpacerSpec.spec.slots shouldBe emptyList()

            val call =
                SpacerSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.foundation.layout", "Spacer")
            call.modifierParam shouldBe "modifier"
            (call.modifierRequired) shouldBe true
            call.params shouldBe emptyList()
            call.slots shouldBe emptyList()
        }

        test("button is one label slot and one press a binding receives") {
            ButtonSpec.spec.type shouldBe ComponentType("m3.Button")
            ButtonSpec.spec.metadata.category shouldBe Category.Basic
            ButtonSpec.spec.properties.map { it.key } shouldBe
                listOf(
                    PropertyKey("a11yLabel"),
                    PropertyKey("a11yRole"),
                    PropertyKey("a11yHidden"),
                    PropertyKey("a11yFocusOrder"),
                )
            ButtonSpec.content.cardinality shouldBe Cardinality.ExactlyOne
            ButtonSpec.content.provides shouldBe setOf(LayoutScopes.Row)
            ButtonSpec.spec.events.map { it.key } shouldBe listOf(EventKey("onClick"))

            val call =
                ButtonSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Button")
            call.params shouldBe emptyList()
            call.events shouldBe listOf(EventBinding(EventKey("onClick"), "onClick"))
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("textfield declares its edit as the event a handler is") {
            TextFieldSpec.spec.type shouldBe ComponentType("m3.TextField")
            TextFieldSpec.spec.metadata.category shouldBe Category.Input
            TextFieldSpec.spec.properties.map { it.key } shouldBe
                listOf(PropertyKey("value")) +
                listOf(
                    PropertyKey("a11yLabel"),
                    PropertyKey("a11yRole"),
                    PropertyKey("a11yHidden"),
                    PropertyKey("a11yFocusOrder"),
                )
            TextFieldSpec.value.required shouldBe true

            val handler =
                TextFieldSpec.spec.events.single()
            handler.key shouldBe EventKey("onValueChange")
            handler.args shouldBe listOf(EventArgSpec("value", TypeRef.Str))

            val call =
                TextFieldSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "TextField")
            call.params.single().param shouldBe "value"

            call.events shouldBe listOf(EventBinding(EventKey("onValueChange"), "onValueChange", listOf("value")))
            call.slots shouldBe emptyList()
        }

        test("card is a surface with a body the column scope aligns") {
            CardSpec.spec.type shouldBe ComponentType("m3.Card")
            CardSpec.spec.metadata.category shouldBe Category.Basic
            CardSpec.spec.properties.map { it.key } shouldBe emptyList()
            CardSpec.content.cardinality shouldBe Cardinality.Many
            CardSpec.content.provides shouldBe setOf(LayoutScopes.Column)

            val call =
                CardSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Card")
            call.params shouldBe emptyList()
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("dialog is a guarded window whose body carries no scope") {
            DialogSpec.spec.type shouldBe ComponentType("m3.Dialog")
            DialogSpec.spec.properties.map { it.key } shouldBe listOf(PropertyKey("visible"))
            DialogSpec.visible.type shouldBe TypeRef.Bool
            DialogSpec.content.cardinality shouldBe Cardinality.Many
            DialogSpec.content.provides shouldBe emptySet()

            val call =
                DialogSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()

            call.function shouldBe KotlinSymbol("androidx.compose.ui.window", "Dialog")

            call.params shouldBe emptyList()
            call.guard shouldBe PropertyKey("visible")
            call.requiresOptIn shouldBe null
            call.events.single().param shouldBe "onDismissRequest"
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("bottom sheet is the guarded window whose body the column scope aligns") {
            BottomSheetSpec.spec.type shouldBe ComponentType("m3.BottomSheet")
            BottomSheetSpec.spec.properties.map { it.key } shouldBe listOf(PropertyKey("visible"))
            BottomSheetSpec.content.cardinality shouldBe Cardinality.Many
            BottomSheetSpec.content.provides shouldBe setOf(LayoutScopes.Column)

            val call =
                BottomSheetSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "ModalBottomSheet")
            call.params shouldBe emptyList()
            call.guard shouldBe PropertyKey("visible")

            call.requiresOptIn shouldBe KotlinSymbol("androidx.compose.material3", "ExperimentalMaterial3Api")
            call.events.single().param shouldBe "onDismissRequest"
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("scaffold frames the screen with three slots and no property") {
            ScaffoldSpec.spec.type shouldBe ComponentType("m3.Scaffold")

            ScaffoldSpec.spec.properties.map { it.key } shouldBe emptyList()

            ScaffoldSpec.topBar.cardinality shouldBe Cardinality.Many
            ScaffoldSpec.topBar.provides shouldBe emptySet()
            ScaffoldSpec.fab.cardinality shouldBe Cardinality.Many
            ScaffoldSpec.fab.provides shouldBe emptySet()
            ScaffoldSpec.content.cardinality shouldBe Cardinality.Many
            ScaffoldSpec.content.provides shouldBe emptySet()

            val call =
                ScaffoldSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "Scaffold")
            call.params shouldBe emptyList()

            call.guard shouldBe null
            call.requiresOptIn shouldBe null

            call.slots.map { it.slot to it.target } shouldBe
                listOf(
                    SlotName("topBar") to LambdaTarget.NamedParam("topBar"),
                    SlotName("fab") to LambdaTarget.NamedParam("floatingActionButton"),
                    SlotName("content") to LambdaTarget.Trailing,
                )
        }

        test("navigation bar is one row of items the row scope aligns") {
            NavigationBarSpec.spec.type shouldBe ComponentType("m3.NavigationBar")

            NavigationBarSpec.spec.metadata.category shouldBe Category.Layout
            NavigationBarSpec.spec.properties.map { it.key } shouldBe emptyList()

            NavigationBarSpec.content.cardinality shouldBe Cardinality.Many
            NavigationBarSpec.content.provides shouldBe setOf(LayoutScopes.Row)

            val call =
                NavigationBarSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "NavigationBar")
            call.params shouldBe emptyList()

            call.guard shouldBe null
            call.requiresOptIn shouldBe null
            call.slots.single().target shouldBe LambdaTarget.Trailing
        }

        test("navigation rail is a columned header and a column of items the column scope aligns") {
            NavigationRailSpec.spec.type shouldBe ComponentType("m3.NavigationRail")
            NavigationRailSpec.spec.metadata.category shouldBe Category.Layout
            NavigationRailSpec.spec.properties.map { it.key } shouldBe emptyList()

            NavigationRailSpec.header.cardinality shouldBe Cardinality.Many
            NavigationRailSpec.header.provides shouldBe setOf(LayoutScopes.Column)
            NavigationRailSpec.content.cardinality shouldBe Cardinality.Many
            NavigationRailSpec.content.provides shouldBe setOf(LayoutScopes.Column)

            val call =
                NavigationRailSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "NavigationRail")
            call.params shouldBe emptyList()

            call.slots.map { it.slot to it.target } shouldBe
                listOf(
                    SlotName("header") to LambdaTarget.NamedParam("header"),
                    SlotName("content") to LambdaTarget.Trailing,
                )
        }

        test("navigation drawer is a bare drawer column and a bare body") {
            NavigationDrawerSpec.spec.type shouldBe ComponentType("m3.NavigationDrawer")
            NavigationDrawerSpec.spec.metadata.category shouldBe Category.Layout
            NavigationDrawerSpec.spec.properties.map { it.key } shouldBe emptyList()

            NavigationDrawerSpec.drawerContent.cardinality shouldBe Cardinality.Many
            NavigationDrawerSpec.drawerContent.provides shouldBe emptySet()
            NavigationDrawerSpec.content.cardinality shouldBe Cardinality.Many
            NavigationDrawerSpec.content.provides shouldBe emptySet()

            val call =
                NavigationDrawerSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()

            call.function shouldBe KotlinSymbol("androidx.compose.material3", "ModalNavigationDrawer")
            call.params shouldBe emptyList()
            call.guard shouldBe null
            call.requiresOptIn shouldBe null

            call.slots.map { it.slot to it.target } shouldBe
                listOf(
                    SlotName("drawerContent") to LambdaTarget.NamedParam("drawerContent"),
                    SlotName("content") to LambdaTarget.Trailing,
                )
        }

        test("navigation item is a required selection a press and two bare slots") {
            NavigationItemSpec.spec.type shouldBe ComponentType("m3.NavigationItem")
            NavigationItemSpec.spec.metadata.category shouldBe Category.Basic
            NavigationItemSpec.spec.properties.map { it.key } shouldBe
                listOf(PropertyKey("selected")) +
                listOf(
                    PropertyKey("a11yLabel"),
                    PropertyKey("a11yRole"),
                    PropertyKey("a11yHidden"),
                    PropertyKey("a11yFocusOrder"),
                )
            NavigationItemSpec.selected.type shouldBe TypeRef.Bool
            NavigationItemSpec.selected.required shouldBe true

            NavigationItemSpec.spec.events.map { it.key } shouldBe listOf(EventKey("onClick"))

            NavigationItemSpec.icon.cardinality shouldBe Cardinality.ExactlyOne
            NavigationItemSpec.icon.provides shouldBe emptySet()
            NavigationItemSpec.label.cardinality shouldBe Cardinality.ZeroOrOne
            NavigationItemSpec.label.provides shouldBe emptySet()

            val call =
                NavigationItemSpec.spec.codegen.shouldBeInstanceOf<CodegenBinding.ComposeCall>()
            call.function shouldBe KotlinSymbol("androidx.compose.material3", "NavigationBarItem")
            call.params.single().param shouldBe "selected"
            call.events shouldBe listOf(EventBinding(EventKey("onClick"), "onClick"))
            call.guard shouldBe null
            call.requiresOptIn shouldBe null

            call.slots.map { it.slot to it.target } shouldBe
                listOf(
                    SlotName("icon") to LambdaTarget.NamedParam("icon"),
                    SlotName("label") to LambdaTarget.NamedParam("label"),
                )
        }
    })
