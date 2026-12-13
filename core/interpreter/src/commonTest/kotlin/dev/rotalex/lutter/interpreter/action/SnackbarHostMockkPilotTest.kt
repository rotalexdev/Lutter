package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.EventArgScope
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.env.SnackbarHost
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pilot for the MockK slice of the test-stack plan: the same three snackbar
 * contracts `IntrinsicHandlersTest` pins with `RecordingSnackbars`, restated
 * against a MockK mock capturing into a list. The hand-written fake stays as
 * the control group; this file exists to measure what MockK buys here before
 * any wider adoption. `FakeActionEnv`, the domain seam, is deliberately not
 * mocked.
 */
class SnackbarHostMockkPilotTest {
    private val handlers = IntrinsicHandlers.handlers(Evaluator())

    @Test
    fun `a snackbar reaches the host with the message the step named`() {
        val shown = mutableListOf<String>()
        val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }

        outcomeOf(snackbaring(), FakeActionEnv(snackbars = host))

        assertEquals(listOf("saved"), shown)
    }

    @Test
    fun `a snackbar message read from an event arg reaches the host`() {
        val shown = mutableListOf<String>()
        val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }
        val store = MapStateStore()
        val env =
            FakeActionEnv(
                state = store,
                scope = EventArgScope(MapEvalScope(store), mapOf("value" to Value.Str("typed"))),
                snackbars = host,
            )

        outcomeOf(snackbaring(PropertyValue.Computed(Expr.Ref(RefTarget.EventArg("value")))), env)

        assertEquals(listOf("typed"), shown)
    }

    @Test
    fun `two snackbars in one sequence both reach the host`() {
        val shown = mutableListOf<String>()
        val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }

        drive {
            ActionExecutor(handlers).run(
                sequenceOfSteps(snackbaring(), snackbaring(PropertyValue.Const(Value.Str("again")))),
                FakeActionEnv(snackbars = host),
            )
        }

        assertEquals(listOf("saved", "again"), shown)
    }

    private fun outcomeOf(
        step: ActionStep,
        env: ActionEnv,
    ): ActionOutcome = drive { ActionExecutor(handlers).run(sequenceOfSteps(step), env) }.single()

    private fun snackbaring(message: PropertyValue = PropertyValue.Const(Value.Str("saved"))): ActionStep =
        step("ui.showSnackbar").copy(args = mapOf(PropertyKey("message") to message))
}
