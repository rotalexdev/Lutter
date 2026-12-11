package dev.rotalex.lutter.model.dsl

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Phase 29 DSL slice: every builder is a spelling of the constructor it names, so a
 * handler built through the DSL is the handler built by hand — the same claim
 * `ExpressionDslTest` pins per expression shape, here per action shape.
 */
class ActionDslTest {

    @Test
    fun `arguments spell their property values`() {
        assertEquals(
            PropertyKey("route") to PropertyValue.Const(Value.Str("/home")),
            constArg("route", Value.Str("/home")),
        )
        assertEquals(
            PropertyKey("value") to PropertyValue.Computed(stateOf("s_count")),
            computedArg("value", stateOf("s_count")),
        )
    }

    @Test
    fun `a plain step spells its constructor`() {
        assertEquals(
            ActionStep(ActionId("nav.back")),
            stepOf("nav.back"),
        )
        assertEquals(
            ActionStep(
                ActionId("state.set"),
                mapOf(PropertyKey("value") to PropertyValue.Computed(stateOf("s_next"))),
            ),
            stepOf(
                "state.set",
                args = mapOf(computedArg("value", stateOf("s_next"))),
            ),
        )
    }

    @Test
    fun `a branched step spells its constructor`() {
        val thenSteps = sequenceOf(stepOf("ui.showSnackbar"))
        val elseSteps = sequenceOf(stepOf("nav.back"))
        assertEquals(
            ActionStep(
                ActionId("flow.if"),
                mapOf(PropertyKey("cond") to PropertyValue.Computed(stateOf("s_ready"))),
                mapOf(BranchName("then") to thenSteps, BranchName("else") to elseSteps),
            ),
            stepOf(
                "flow.if",
                args = mapOf(computedArg("cond", stateOf("s_ready"))),
                branches = mapOf(armOf("then", thenSteps), armOf("else", elseSteps)),
            ),
        )
    }

    @Test
    fun `sequences and chaining spell their constructors`() {
        val first = stepOf("nav.navigate")
        val second = stepOf("ui.showSnackbar")
        val third = stepOf("nav.back")
        assertEquals(ActionSequence(listOf(first, second)), sequenceOf(first, second))
        assertEquals(ActionSequence(listOf(first, second)), first then second)
        assertEquals(
            ActionSequence(listOf(first, second, third)),
            (first then second) then third,
        )
        assertEquals(ActionSequence(emptyList()), sequenceOf())
    }
}
