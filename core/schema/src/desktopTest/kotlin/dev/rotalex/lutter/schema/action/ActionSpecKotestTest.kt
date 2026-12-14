package dev.rotalex.lutter.schema.action

import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.prop
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The action surface as a Kotest spec, mirroring `ActionSpecTest` assertion for assertion.
 *
 * Fourth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ActionSpecKotestTest :
    FunSpec({

        val navigateSpec: ActionSpec =
            ActionSpec(
                id = ActionId("nav.navigate"),
                metadata = ActionMetadata("Navigate"),
                params = listOf(prop<String>("route", TypeRef.Str, required = true)),
                emit = ActionEmit.Intrinsic,
            )

        val ifSpec: ActionSpec =
            ActionSpec(
                id = ActionId("flow.if"),
                metadata = ActionMetadata("Branch", description = "Runs then or else"),
                params = listOf(prop<Boolean>("condition", TypeRef.Bool, required = true)),
                branches =
                    listOf(
                        BranchSpec(BranchName("then"), required = true),
                        BranchSpec(BranchName("else")),
                    ),
                emit = ActionEmit.Intrinsic,
            )

        val logSpec: ActionSpec =
            ActionSpec(
                id = ActionId("analytics.log"),
                metadata = ActionMetadata("Log event"),
                params = listOf(prop<String>("name", TypeRef.Str, required = true)),
                emit =
                    ActionEmit.Template(
                        pattern = "analytics.log({name})",
                        imports = listOf(KotlinSymbol("com.example.analytics", "Analytics")),
                    ),
            )

        test("navigate is intrinsic with one required param") {
            navigateSpec.id shouldBe ActionId("nav.navigate")
            navigateSpec.metadata.displayName shouldBe "Navigate"
            navigateSpec.branches shouldBe emptyList()
            navigateSpec.emit.shouldBeInstanceOf<ActionEmit.Intrinsic>()
        }

        test("flow if names both arms and requires only then") {
            ifSpec.branches.size shouldBe 2
            ifSpec.branches[0].name shouldBe BranchName("then")
            ifSpec.branches[0].required shouldBe true
            ifSpec.branches[1].required shouldBe false
            ifSpec.branches[0].doc shouldBe ""
            ifSpec.metadata.description shouldBe "Runs then or else"
        }

        test("a plugin action carries its template and imports") {
            val emit = logSpec.emit.shouldBeInstanceOf<ActionEmit.Template>()

            emit.pattern shouldBe "analytics.log({name})"
            emit.imports shouldBe listOf(KotlinSymbol("com.example.analytics", "Analytics"))
        }

        test("the joint registers the spec under its own id") {
            val schema: ActionSchema<String, String, String, String> =
                Schema.build<String, String, ActionSpec, String, String> {
                    action(navigateSpec)
                    action(ifSpec)
                    action(logSpec)
                }

            schema.actions.require(ActionId("nav.navigate")) shouldBeSameInstanceAs navigateSpec
            schema.actions.require(ActionId("flow.if")) shouldBeSameInstanceAs ifSpec
            schema.actions.require(ActionId("analytics.log")) shouldBeSameInstanceAs logSpec
        }

        test("two specs on one key fail naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<String, String, ActionSpec, String, String> {
                        action(navigateSpec)
                        action(navigateSpec)
                    }
                }

            ("nav.navigate" in failure.message.orEmpty()) shouldBe true
            ("actions" in failure.message.orEmpty()) shouldBe true
        }

        test("an unknown action fails at read time") {
            val schema: ActionSchema<String, String, String, String> =
                Schema.build<String, String, ActionSpec, String, String> {
                    action(navigateSpec)
                }

            shouldThrow<NoSuchElementException> {
                schema.actions.require(ActionId("flow.if"))
            }
        }
    })
