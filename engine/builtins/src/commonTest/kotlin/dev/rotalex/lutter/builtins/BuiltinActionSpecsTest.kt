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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/**
 * §11.4's six MVP actions plus §12:964's wave-two five: the key set, the shapes §11.2 and §13.1
 * spell, and the registrar.
 *
 * **The handler gate is `CoverageTests` in `:engine:builtins-compose`:** it pairs every
 * registered action with the handler `IntrinsicHandlers` builds, the check this file's shape
 * suggested once became real there.
 *
 * Every assertion below is a claim PLAN makes, read back through the registry.
 */
class BuiltinActionSpecsTest {

    private val schema: Schema<String, String, ActionSpec, String, String> =
        Schema.build<String, String, ActionSpec, String, String> { registerBuiltinActions() }

    @Test
    fun `the seed set is the eleven ids the plan names, plus the await action`() {
        assertEquals(
            MVP_IDS,
            schema.actions.all().map { it.id.value },
            "the MVP plus wave-two sets, exactly: a twelfth id or a misspelling fails here",
        )
    }

    @Test
    fun `every action is intrinsic, because no plugin action is in the set`() {
        for (spec in schema.actions.all()) {
            assertIs<ActionEmit.Intrinsic>(spec.emit, "'${spec.id.value}' is not engine-owned")
        }
    }

    @Test
    fun `only the flow actions carry arms`() {
        val branched = schema.actions.all().filter { it.branches.isNotEmpty() }

        assertEquals(listOf(ActionId("flow.await"), ActionId("flow.if")), branched.map { it.id })
    }

    @Test
    fun `flow if names then and else, and requires only then`() {
        val branches = schema.actions.require(ActionId("flow.if")).branches

        assertEquals(listOf(BranchName("then"), BranchName("else")), branches.map { it.name })
        assertEquals(listOf(true, false), branches.map { it.required })
    }

    @Test
    fun `navigate declares the page argument the plan writes`() {
        val params = schema.actions.require(ActionId("nav.navigate")).params

        assertEquals(listOf(PropertyKey("page")), params.map { it.key })
        assertEquals(TypeRef.Ref(RefKind.Page), params.single().type)
        assertEquals(true, params.single().required)
    }

    @Test
    fun `the typed arguments are the condition, the callee, the page and the presentation pair`() {
        val declared = schema.actions.all().flatMap { spec -> spec.params.map { it.key to spec.id } }

        // The page and the condition are the plan's own examples; a callee is a string because the
        // declaration behind it is one and nothing more constrains it, and a message is a string
        // because that is all a type can say about text. The other ids declare none: `nav.back`
        // takes nothing, and the state and list actions' two keys are shapes rather than types,
        // asserted below. Registry order is the keys' string form, so this is sorted by action id.
        assertEquals(
            listOf(
                PropertyKey("cond") to ActionId("flow.if"),
                PropertyKey("name") to ActionId("host.call"),
                PropertyKey("page") to ActionId("nav.navigate"),
                PropertyKey("title") to ActionId("ui.showBottomSheet"),
                PropertyKey("message") to ActionId("ui.showBottomSheet"),
                PropertyKey("title") to ActionId("ui.showDialog"),
                PropertyKey("message") to ActionId("ui.showDialog"),
                PropertyKey("message") to ActionId("ui.showSnackbar"),
            ),
            declared,
        )
    }

    @Test
    fun `the condition is a required boolean`() {
        val cond = schema.actions.require(ActionId("flow.if")).params.single { it.key == PropertyKey("cond") }

        assertEquals(TypeRef.Bool, cond.type)
    }

    @Test
    fun `a host call names its function with a required string`() {
        val name = schema.actions.require(ActionId("host.call")).params.single()

        assertEquals(PropertyKey("name"), name.key)
        assertEquals(TypeRef.Str, name.type)
    }

    @Test
    fun `a snackbar declares the message and nothing else`() {
        val declared = schema.actions.require(ActionId("ui.showSnackbar")).params

        assertEquals(listOf(PropertyKey("message")), declared.map { it.key })
    }

    @Test
    fun `a snackbar's message is a required string`() {
        val message = schema.actions.require(ActionId("ui.showSnackbar")).params.single()

        assertEquals(listOf(TypeRef.Str to true), listOf(message.type to message.required))
    }

    @Test
    fun `state set names its target and value as shapes, both required`() {
        val rules = schema.actions.require(ActionId("state.set")).argRules

        assertEquals(listOf(PropertyKey("target"), PropertyKey("value")), rules.map { it.key })
        assertEquals(listOf(true, true), rules.map { it.required })
        assertEquals(listOf(ArgShape.StateRef, ArgShape.TargetValue), rules.map { it.shape })
    }

    @Test
    fun `a host call's arguments are positional and named by the function they call`() {
        val rules = schema.actions.require(ActionId("host.call")).argRules

        val positional = rules.single { it.shape is ArgShape.Positional }
        assertEquals(PropertyKey("args"), positional.key)
        assertEquals(ArgShape.Positional(PropertyKey("name")), positional.shape)
        // D47's bindings ride beside it, each naming a state the call writes.
        val stateRefs = rules.filter { it.shape == ArgShape.StateRef }.map { it.key }
        assertEquals(
            listOf(PropertyKey("result"), PropertyKey("status"), PropertyKey("error")),
            stateRefs,
        )
    }

    @Test
    fun `the shaped actions are the write and call families, and nothing else`() {
        val shaped = schema.actions.all().filter { it.argRules.isNotEmpty() }

        assertEquals(
            listOf(
                ActionId("host.call"),
                ActionId("list.append"),
                ActionId("list.remove"),
                ActionId("state.set"),
                ActionId("state.toggle"),
            ),
            shaped.map { it.id },
        )
    }

    @Test
    fun `the registrar files each declared spec under its own id`() {
        val declared = NavActions.all + StateActions.all + FlowActions.all +
            HostActions.all + UiActions.all

        assertEquals(MVP_IDS.size, declared.size, "two objects declare one id, or one is undeclared")
        for (spec in declared) {
            assertSame(spec, schema.actions.require(spec.id), "'${spec.id.value}' is not the declared spec")
        }
    }

    private companion object {
        /** §11.4's MVP list plus §12:964's wave-two five, in registry key order. */
        val MVP_IDS: List<String> = listOf(
            "flow.await", "flow.if", "host.call", "list.append", "list.remove", "nav.back", "nav.navigate",
            "state.set", "state.toggle", "ui.showBottomSheet", "ui.showDialog", "ui.showSnackbar",
        )
    }
}
