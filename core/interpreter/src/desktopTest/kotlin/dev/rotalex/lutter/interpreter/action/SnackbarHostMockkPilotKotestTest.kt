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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk

/**
 * Snackbar host through MockK as a Kotest spec, mirroring
 * `SnackbarHostMockkPilotTest` assertion for assertion: the same
 * three snackbar contracts the hand-written fake pins, restated
 * against a MockK mock capturing into a list.
 *
 * Seventh file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SnackbarHostMockkPilotKotestTest :
    FunSpec({

        val handlers = IntrinsicHandlers.handlers(Evaluator())

        fun outcomeOf(
            step: ActionStep,
            env: ActionEnv,
        ): ActionOutcome = drive { ActionExecutor(handlers).run(sequenceOfSteps(step), env) }.single()

        fun snackbaring(message: PropertyValue = PropertyValue.Const(Value.Str("saved"))): ActionStep =
            step("ui.showSnackbar").copy(args = mapOf(PropertyKey("message") to message))

        test("a snackbar reaches the host with the message the step named") {
            val shown =
                mutableListOf<String>()
            val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }

            outcomeOf(snackbaring(), FakeActionEnv(snackbars = host))

            shown shouldBe listOf("saved")
        }

        test("a snackbar message read from an event arg reaches the host") {
            val shown =
                mutableListOf<String>()
            val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }
            val store =
                MapStateStore()
            val env =
                FakeActionEnv(
                    state = store,
                    scope = EventArgScope(MapEvalScope(store), mapOf("value" to Value.Str("typed"))),
                    snackbars = host,
                )

            outcomeOf(snackbaring(PropertyValue.Computed(Expr.Ref(RefTarget.EventArg("value")))), env)

            shown shouldBe listOf("typed")
        }

        test("two snackbars in one sequence both reach the host") {
            val shown =
                mutableListOf<String>()
            val host = mockk<SnackbarHost> { every { show(capture(shown)) } returns Unit }

            drive {
                ActionExecutor(handlers).run(
                    sequenceOfSteps(snackbaring(), snackbaring(PropertyValue.Const(Value.Str("again")))),
                    FakeActionEnv(snackbars = host),
                )
            }

            shown shouldBe listOf("saved", "again")
        }
    })
