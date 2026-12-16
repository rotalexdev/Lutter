package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.builtins.actions.FlowActions
import dev.rotalex.lutter.builtins.actions.HostActions
import dev.rotalex.lutter.builtins.actions.NavActions
import dev.rotalex.lutter.builtins.actions.StateActions
import dev.rotalex.lutter.builtins.actions.UiActions
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionEmit
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.action.ArgShape
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The builtin actions as a Kotest spec, mirroring `BuiltinActionSpecsTest`
 * assertion for assertion.
 *
 * Third file of the T2 migration inside `:core:builtins`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BuiltinActionSpecsKotestTest :
    FunSpec({

        val schema: Schema<String, String, ActionSpec, String, String> =
            Schema.build<String, String, ActionSpec, String, String> { registerBuiltinActions() }

        val seedIds: List<String> =
            listOf(
                "flow.await",
                "flow.if",
                "host.call",
                "list.append",
                "list.remove",
                "nav.back",
                "nav.navigate",
                "state.set",
                "state.toggle",
                "ui.showBottomSheet",
                "ui.showDialog",
                "ui.showSnackbar",
            )

        test("the seed set is the eleven ids the plan names, plus the await action") {
            schema.actions.all().map { it.id.value } shouldBe seedIds
        }

        test("every action is intrinsic, because no plugin action is in the set") {
            schema.actions.all().forEach { spec ->
                spec.emit.shouldBeInstanceOf<ActionEmit.Intrinsic>()
            }
        }

        test("only the flow actions carry arms") {
            val branched =
                schema.actions.all().filter { it.branches.isNotEmpty() }

            branched.map { it.id } shouldBe listOf(ActionId("flow.await"), ActionId("flow.if"))
        }

        test("flow if names then and else, and requires only then") {
            val branches =
                schema.actions.require(ActionId("flow.if")).branches

            branches.map { it.name } shouldBe listOf(BranchName("then"), BranchName("else"))
            branches.map { it.required } shouldBe listOf(true, false)
        }

        test("navigate declares the page argument the plan writes") {
            val params =
                schema.actions.require(ActionId("nav.navigate")).params

            params.map { it.key } shouldBe listOf(PropertyKey("page"))
            params.single().type shouldBe TypeRef.Ref(RefKind.Page)
            params.single().required shouldBe true
        }

        test("the typed arguments are the condition, the callee, the page and the presentation pair") {
            val declared =
                schema.actions.all().flatMap { spec -> spec.params.map { it.key to spec.id } }

            declared shouldBe
                listOf(
                    PropertyKey("cond") to ActionId("flow.if"),
                    PropertyKey("name") to ActionId("host.call"),
                    PropertyKey("page") to ActionId("nav.navigate"),
                    PropertyKey("title") to ActionId("ui.showBottomSheet"),
                    PropertyKey("message") to ActionId("ui.showBottomSheet"),
                    PropertyKey("title") to ActionId("ui.showDialog"),
                    PropertyKey("message") to ActionId("ui.showDialog"),
                    PropertyKey("message") to ActionId("ui.showSnackbar"),
                )
        }

        test("the condition is a required boolean") {
            val cond =
                schema.actions
                    .require(ActionId("flow.if"))
                    .params
                    .single { it.key == PropertyKey("cond") }

            cond.type shouldBe TypeRef.Bool
        }

        test("a host call names its function with a required string") {
            val name =
                schema.actions
                    .require(ActionId("host.call"))
                    .params
                    .single()

            name.key shouldBe PropertyKey("name")
            name.type shouldBe TypeRef.Str
        }

        test("a snackbar declares the message and nothing else") {
            val declared =
                schema.actions.require(ActionId("ui.showSnackbar")).params

            declared.map { it.key } shouldBe listOf(PropertyKey("message"))
        }

        test("a snackbar's message is a required string") {
            val message =
                schema.actions
                    .require(ActionId("ui.showSnackbar"))
                    .params
                    .single()

            listOf(message.type to message.required) shouldBe listOf(TypeRef.Str to true)
        }

        test("state set names its target and value as shapes, both required") {
            val rules =
                schema.actions.require(ActionId("state.set")).argRules

            rules.map { it.key } shouldBe listOf(PropertyKey("target"), PropertyKey("value"))
            rules.map { it.required } shouldBe listOf(true, true)
            rules.map { it.shape } shouldBe listOf(ArgShape.StateRef, ArgShape.TargetValue)
        }

        test("a host call's arguments are positional and named by the function they call") {
            val rules =
                schema.actions.require(ActionId("host.call")).argRules

            val positional = rules.single { it.shape is ArgShape.Positional }
            positional.key shouldBe PropertyKey("args")
            positional.shape shouldBe ArgShape.Positional(PropertyKey("name"))

            val stateRefs =
                rules.filter { it.shape == ArgShape.StateRef }.map { it.key }
            stateRefs shouldBe
                listOf(PropertyKey("result"), PropertyKey("status"), PropertyKey("error"))
        }

        test("the shaped actions are the write and call families, and nothing else") {
            val shaped =
                schema.actions.all().filter { it.argRules.isNotEmpty() }

            shaped.map { it.id } shouldBe
                listOf(
                    ActionId("host.call"),
                    ActionId("list.append"),
                    ActionId("list.remove"),
                    ActionId("state.set"),
                    ActionId("state.toggle"),
                )
        }

        test("the registrar files each declared spec under its own id") {
            val declared =
                NavActions.all + StateActions.all + FlowActions.all +
                    HostActions.all + UiActions.all

            declared.size shouldBe seedIds.size
            declared.forEach { spec ->
                schema.actions.require(spec.id) shouldBeSameInstanceAs spec
            }
        }
    })
