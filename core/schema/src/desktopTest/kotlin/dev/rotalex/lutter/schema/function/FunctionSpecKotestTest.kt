package dev.rotalex.lutter.schema.function

import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.action.ActionEmit
import dev.rotalex.lutter.schema.action.ActionMetadata
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.action.action
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.modifier.ModifierEmit
import dev.rotalex.lutter.schema.modifier.ModifierMetadata
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.modifier.modifier
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The function surface as a Kotest spec, mirroring `FunctionSpecTest`
 * assertion for assertion.
 *
 * Eighth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class FunctionSpecKotestTest :
    FunSpec({

        val isNotEmptySpec: FunctionSpec =
            FunctionSpec(
                id = FunctionId("list.isNotEmpty"),
                params = listOf(ParamSig("list", TypeSig.ListOf(TypeSig.Element("T")))),
                returns = TypeSig.Exact(TypeRef.Bool),
                kotlin = FunctionEmit("{0}.isNotEmpty()"),
            )

        val getSpec: FunctionSpec =
            FunctionSpec(
                id = FunctionId("list.get"),
                params =
                    listOf(
                        ParamSig("list", TypeSig.ListOf(TypeSig.Element("T"))),
                        ParamSig("index", TypeSig.Exact(TypeRef.Int32)),
                    ),
                returns = TypeSig.Nullable(TypeSig.Element("T")),
                kotlin =
                    FunctionEmit(
                        pattern = "{0}.getOrNull({1})",
                        precedence = FunctionPrecedence.Call,
                    ),
            )

        test("isNotEmpty threads the element variable through a concrete return") {
            isNotEmptySpec.id shouldBe FunctionId("list.isNotEmpty")
            isNotEmptySpec.params.single().type shouldBe TypeSig.ListOf(TypeSig.Element("T"))
            isNotEmptySpec.returns shouldBe TypeSig.Exact(TypeRef.Bool)
            isNotEmptySpec.kotlin.pattern shouldBe "{0}.isNotEmpty()"
        }

        test("a fresh spec is pure emits a call and imports nothing") {
            getSpec.pure shouldBe true
            getSpec.kotlin.precedence shouldBe FunctionPrecedence.Call
            getSpec.kotlin.imports shouldBe emptyList()
            getSpec.returns
                .shouldBeInstanceOf<TypeSig.Nullable>()
                .inner shouldBe TypeSig.Element("T")
        }

        test("every registered spec resolves under its own id") {
            val schema: FunctionSchema<String, String, String, String> =
                Schema.build<String, String, String, FunctionSpec, String> {
                    function(isNotEmptySpec)
                    function(getSpec)
                }

            schema.functions.require(FunctionId("list.isNotEmpty")) shouldBeSameInstanceAs isNotEmptySpec
            schema.functions.require(FunctionId("list.get")) shouldBeSameInstanceAs getSpec
            schema.functions.all().size shouldBe 2
        }

        test("two specs on one key fail naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<String, String, String, FunctionSpec, String> {
                        function(isNotEmptySpec)
                        function(isNotEmptySpec)
                    }
                }

            ("list.isNotEmpty" in failure.message.orEmpty()) shouldBe true
            ("functions" in failure.message.orEmpty()) shouldBe true
        }

        test("an unknown function fails at read time") {
            val schema: FunctionSchema<String, String, String, String> =
                Schema.build<String, String, String, FunctionSpec, String> {
                    function(isNotEmptySpec)
                }

            shouldThrow<NoSuchElementException> {
                schema.functions.require(FunctionId("list.get"))
            }
        }

        test("the three joints compose leaving only the type registry open") {
            val textSpec: ComponentSpec =
                componentSpec(ComponentType("m3.Text"), version = 1) {
                    metadata(displayName = "Text", category = Category.Basic)
                    intrinsic()
                }
            val paddingSpec: ModifierSpec =
                ModifierSpec(
                    type = ModifierType("layout.padding"),
                    metadata = ModifierMetadata("Padding"),
                    params = emptyList(),
                    emit =
                        ModifierEmit(KotlinSymbol("androidx.compose.foundation.layout", "padding")),
                )
            val navigateSpec: ActionSpec =
                ActionSpec(
                    id = ActionId("nav.navigate"),
                    metadata = ActionMetadata("Navigate"),
                    params = emptyList(),
                    emit = ActionEmit.Intrinsic,
                )
            val schema: Schema<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, String> =
                Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, String> {
                    component(textSpec)
                    modifier(paddingSpec)
                    action(navigateSpec)
                    function(isNotEmptySpec)
                }

            schema.components.require(ComponentType("m3.Text")) shouldBeSameInstanceAs textSpec
            schema.modifiers.require(ModifierType("layout.padding")) shouldBeSameInstanceAs paddingSpec
            schema.actions.require(ActionId("nav.navigate")) shouldBeSameInstanceAs navigateSpec
            schema.functions.require(FunctionId("list.isNotEmpty")) shouldBeSameInstanceAs isNotEmptySpec
        }
    })
