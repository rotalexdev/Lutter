package dev.rotalex.lutter.editor

import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.action.ActionEmit
import dev.rotalex.lutter.schema.action.ActionMetadata
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.action.ArgRule
import dev.rotalex.lutter.schema.action.ArgShape
import dev.rotalex.lutter.schema.component.PropertySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The argument editor's model, against a spec and nothing else.
 *
 * The last case is the one that matters most: it walks the *installed* schema rather than a list of
 * known actions, so an action added to `BuiltinEngine` fails here the day it is added if the editor
 * would show it with no fields. That is §32 18.7's "a test that every action in the installed
 * schema can be inserted and has an argument editor", expressed where it can actually fail.
 */
class ActionArgumentsTest {

    @Test
    fun `a typed parameter becomes a literal field carrying the step's value`() {
        val spec = spec(
            params = listOf(
                PropertySpec<Nothing>(key = COND, type = TypeRef.Bool, required = true),
                PropertySpec<Nothing>(key = LABEL, type = TypeRef.Str),
            ),
        )
        val step = ActionStep(spec.id, args = mapOf(LABEL to ALPHA))

        val fields = argFields(spec, step.args)

        assertEquals(listOf(COND, LABEL), fields.map { it.key })
        assertEquals(listOf(ArgKind.Literal, ArgKind.Literal), fields.map { it.kind })
        assertEquals(listOf(true, false), fields.map { it.required })
        assertNull(fields[0].value)
        assertEquals(ALPHA, fields[1].value)
        assertEquals(TypeRef.Bool, fields[0].type)
    }

    @Test
    fun `each rule shape becomes the control that can write it`() {
        val spec = spec(
            rules = listOf(
                ArgRule(TARGET, ArgShape.StateRef, required = true),
                ArgRule(VALUE, ArgShape.TargetValue),
                ArgRule(ELEMENT, ArgShape.ElementValue),
                ArgRule(ARGS, ArgShape.Positional(CALLEE)),
            ),
        )

        val fields = argFields(spec, emptyMap())

        assertEquals(
            listOf(ArgKind.State, ArgKind.Literal, ArgKind.Literal, ArgKind.Positional),
            fields.map { it.kind },
        )
        assertEquals(CALLEE, fields[3].callee)
    }

    @Test
    fun `parameters come before rules and a key declared twice appears once`() {
        val spec = spec(
            params = listOf(PropertySpec<Nothing>(key = VALUE, type = TypeRef.Int32)),
            rules = listOf(ArgRule(TARGET, ArgShape.StateRef), ArgRule(VALUE, ArgShape.TargetValue)),
        )

        val fields = argFields(spec, emptyMap())

        assertEquals(listOf(VALUE, TARGET), fields.map { it.key })
        assertEquals(ArgKind.Literal, fields[0].kind)
        assertEquals(TypeRef.Int32, fields[0].type)
    }

    @Test
    fun `the target state is read the way the analysis reads it`() {
        val spec = spec(rules = listOf(ArgRule(TARGET, ArgShape.StateRef)))
        val args = mapOf(TARGET to stateReference(COUNTER))

        assertEquals(COUNTER, stateTarget(spec, args))
        assertEquals(COUNTER, stateNamed(args[TARGET]))
        assertNull(stateNamed(PropertyValue.Const(ALPHA)))
    }

    @Test
    fun `a positional list round-trips through its item texts`() {
        val items = listOf(Value.Int32(1), Value.Str("two"))

        val value = positionalValue(items)

        assertEquals(items, positionalItems(value))
        assertNull(positionalItems(PropertyValue.Const(ALPHA)))
        assertEquals("1", valueText(items[0]))
        assertEquals(Value.Int32(1), literalValue("1"))
        assertNull(literalValue("count + 1"))
    }

    @Test
    fun `every action the installed schema declares has a field per declared argument`() {
        val schema = BuiltinEngine.schema()
        val actions = schema.actions.all()

        assertTrue(actions.isNotEmpty(), "the installed schema declares no actions at all")
        for (spec in actions) {
            val fields = argFields(spec, ActionStep(spec.id).args)
            val declared = spec.params.map { it.key } + spec.argRules.map { it.key }
            assertEquals(
                declared.distinct(),
                fields.map { it.key },
                "action '${spec.id}' shows ${fields.size} fields for ${declared.size} declared arguments",
            )
        }
    }

    private fun spec(
        params: List<PropertySpec<*>> = emptyList(),
        rules: List<ArgRule> = emptyList(),
    ): ActionSpec = ActionSpec(
        id = ActionId("test.action"),
        metadata = ActionMetadata("Test"),
        params = params,
        argRules = rules,
        emit = ActionEmit.Intrinsic,
    )

    private companion object {
        val COND: PropertyKey = PropertyKey("cond")
        val LABEL: PropertyKey = PropertyKey("label")
        val TARGET: PropertyKey = PropertyKey("target")
        val VALUE: PropertyKey = PropertyKey("value")
        val ELEMENT: PropertyKey = PropertyKey("element")
        val ARGS: PropertyKey = PropertyKey("args")
        val CALLEE: PropertyKey = PropertyKey("name")
        val COUNTER: StateId = StateId("s_counter")
        val ALPHA: PropertyValue = PropertyValue.Const(Value.Str("Alpha"))
    }
}
