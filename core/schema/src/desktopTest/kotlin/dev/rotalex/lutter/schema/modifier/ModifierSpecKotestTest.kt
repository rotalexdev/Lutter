package dev.rotalex.lutter.schema.modifier

import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.component.EmitCase
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.ScopeId
import dev.rotalex.lutter.schema.component.prop
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The modifier surface as a Kotest spec, mirroring `ModifierSpecTest`
 * assertion for assertion.
 *
 * Ninth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ModifierSpecKotestTest :
    FunSpec({

        val paddingSpec: ModifierSpec =
            ModifierSpec(
                type = ModifierType("layout.padding"),
                metadata = ModifierMetadata("Padding"),
                params =
                    listOf(
                        prop<Int>("all", TypeRef.Nullable(TypeRef.Dp)),
                        prop<Int>("horizontal", TypeRef.Nullable(TypeRef.Dp)),
                        prop<Int>("vertical", TypeRef.Nullable(TypeRef.Dp)),
                    ),
                emit =
                    ModifierEmit(
                        function = KotlinSymbol("androidx.compose.foundation.layout", "padding"),
                        cases =
                            listOf(
                                EmitCase(setOf(PropertyKey("all")), "padding({all})"),
                                EmitCase(
                                    setOf(PropertyKey("horizontal"), PropertyKey("vertical")),
                                    "padding(horizontal = {horizontal}, vertical = {vertical})",
                                ),
                            ),
                    ),
            )

        val weightSpec: ModifierSpec =
            ModifierSpec(
                type = ModifierType("layout.weight"),
                metadata = ModifierMetadata("Weight", since = 1),
                params = listOf(prop<Float>("weight", TypeRef.Float32, required = true)),
                requiresScope = setOf(ScopeId("compose.RowScope")),
                emit = ModifierEmit(KotlinSymbol("androidx.compose.foundation.layout", "weight")),
            )

        test("padding carries its params and its case split") {
            paddingSpec.type shouldBe ModifierType("layout.padding")
            paddingSpec.metadata.displayName shouldBe "Padding"
            paddingSpec.params.map { it.key } shouldBe
                listOf(PropertyKey("all"), PropertyKey("horizontal"), PropertyKey("vertical"))
            paddingSpec.emit.cases.size shouldBe 2
            paddingSpec.emit.cases[1].whenPresent shouldBe
                setOf(PropertyKey("horizontal"), PropertyKey("vertical"))
        }

        test("a fresh spec requires no scope and documents nothing") {
            paddingSpec.emit.cases
                .first()
                .imports shouldBe emptyList()
            paddingSpec.requiresScope shouldBe emptySet()
            paddingSpec.metadata.description shouldBe ""
            paddingSpec.metadata.since shouldBe 1
        }

        test("weight is gated on the row scope and emits unconditionally") {
            weightSpec.requiresScope shouldBe setOf(ScopeId("compose.RowScope"))
            weightSpec.emit.cases shouldBe emptyList()
            weightSpec.emit.function shouldBe
                KotlinSymbol("androidx.compose.foundation.layout", "weight")
        }

        test("a fresh emit imports its function and names no scope") {
            weightSpec.emit.scopeMember shouldBe false
            weightSpec.emit.scopeEntries shouldBe emptyMap()
        }

        test("a scope member declares the entry each scope reads") {
            val rowScope =
                ScopeId("compose.RowScope")
            val emit =
                ModifierEmit(
                    function = KotlinSymbol("androidx.compose.foundation.layout", "align"),
                    cases = listOf(EmitCase(setOf(PropertyKey("alignment")), "align({alignment})")),
                    scopeMember = true,
                    scopeEntries =
                        mapOf(
                            rowScope to mapOf("BottomRight" to KotlinSymbol("androidx.compose.ui", "Alignment.Bottom")),
                        ),
                )

            emit.scopeMember shouldBe true
            emit.scopeEntries.getValue(rowScope).getValue("BottomRight") shouldBe
                KotlinSymbol("androidx.compose.ui", "Alignment.Bottom")
        }

        test("the joint registers the spec under its own type") {
            val schema: ModifierSchema<String, String, String, String> =
                Schema.build<String, ModifierSpec, String, String, String> {
                    modifier(paddingSpec)
                    modifier(weightSpec)
                }

            schema.modifiers.require(ModifierType("layout.padding")) shouldBeSameInstanceAs paddingSpec
            schema.modifiers.require(ModifierType("layout.weight")) shouldBeSameInstanceAs weightSpec
            schema.modifiers.all() shouldBe listOf(paddingSpec, weightSpec)
        }

        test("two specs on one key fail naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<String, ModifierSpec, String, String, String> {
                        modifier(paddingSpec)
                        modifier(paddingSpec)
                    }
                }

            ("layout.padding" in failure.message.orEmpty()) shouldBe true
            ("modifiers" in failure.message.orEmpty()) shouldBe true
        }

        test("an unknown modifier fails at read time") {
            val schema: ModifierSchema<String, String, String, String> =
                Schema.build<String, ModifierSpec, String, String, String> {
                    modifier(paddingSpec)
                }

            shouldThrow<NoSuchElementException> {
                schema.modifiers.require(ModifierType("layout.weight"))
            }
        }
    })
