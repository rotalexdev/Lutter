package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The conditional handler as a Kotest spec, mirroring
 * `ConditionalHandlerTest` assertion for assertion: `flow.if`
 * chooses one arm and runs it, and nothing else runs one.
 *
 * Twelfth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ConditionalHandlerKotestTest :
    FunSpec({

        val condKey: PropertyKey = PropertyKey("cond")
        val thenBranch: BranchName = BranchName("then")
        val elseBranch: BranchName = BranchName("else")
        val flagId: StateId = StateId("s_flag")

        fun literal(value: Value): PropertyValue = PropertyValue.Const(value)

        fun computed(expr: Expr): PropertyValue = PropertyValue.Computed(expr)

        fun conditional(
            holds: Boolean,
            cond: PropertyValue = literal(Value.Bool(holds)),
        ): ActionStep =
            step("flow.if").copy(
                args = mapOf(condKey to cond),
                branches =
                    mapOf(
                        thenBranch to sequenceOfSteps(step("test.then")),
                        elseBranch to sequenceOfSteps(step("test.else")),
                    ),
            )

        fun executorWithArms(ran: MutableList<String>): ActionExecutor =
            engineExecutor(
                ActionId("test.then") to Recording(ran, "then"),
                ActionId("test.else") to Recording(ran, "else"),
            )

        test("a true condition runs the then arm") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)

            drive { executor.run(sequenceOfSteps(conditional(true)), FakeActionEnv()) }

            ran shouldBe listOf("then")
        }

        test("a false condition runs the else arm") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)

            drive { executor.run(sequenceOfSteps(conditional(false)), FakeActionEnv()) }

            ran shouldBe listOf("else")
        }

        test("a condition read from state decides the arm") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val store =
                MapStateStore(mapOf(flagId to Value.Bool(false)))
            val step =
                conditional(true, computed(Expr.Ref(RefTarget.State(flagId))))

            drive {
                executor.run(sequenceOfSteps(step), FakeActionEnv(state = store, scope = MapEvalScope(store)))
            }

            ran shouldBe listOf("else")
        }

        test("a false condition with no else arm reports the step as done") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val step =
                conditional(false).copy(branches = mapOf(thenBranch to sequenceOfSteps(step("test.then"))))

            val outcome =
                drive { executor.run(sequenceOfSteps(step), FakeActionEnv()) }.single()

            outcome shouldBe ActionOutcome.Done
        }

        test("a true condition with no then arm fails the run") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val step =
                conditional(true).copy(branches = mapOf(elseBranch to sequenceOfSteps(step("test.else"))))

            val outcome =
                drive { executor.run(sequenceOfSteps(step), FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a condition that is not a boolean fails the run") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)

            val outcome =
                drive {
                    executor.run(sequenceOfSteps(conditional(true, literal(Value.Int32(1)))), FakeActionEnv())
                }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a condition whose expression refuses fails the run") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val refused =
                computed(Expr.Call(FunctionId("test.missing"), emptyList()))

            val outcome =
                drive {
                    executor.run(sequenceOfSteps(conditional(true, refused)), FakeActionEnv())
                }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a step with no condition fails the run") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)

            val outcome =
                drive { executor.run(sequenceOfSteps(step("flow.if")), FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for an unusable condition names the action") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val step =
                conditional(true, literal(Value.Int32(1)))

            val outcome =
                drive { executor.run(sequenceOfSteps(step), FakeActionEnv()) }.single() as ActionOutcome.Failed

            ("flow.if" in outcome.diagnostic.message) shouldBe true
        }

        test("a failure inside the taken arm stops the steps after it") {
            val ran =
                mutableListOf<String>()
            val executor =
                engineExecutor(
                    ActionId("test.one") to Refusing(ran, "one", "one refused"),
                    ActionId("test.two") to Recording(ran, "two"),
                    ActionId("test.after") to Recording(ran, "after"),
                )
            val step =
                conditional(true).copy(
                    branches = mapOf(thenBranch to sequenceOfSteps(step("test.one"), step("test.two"))),
                )

            drive { executor.run(sequenceOfSteps(step, step("test.after")), FakeActionEnv()) }

            ran shouldBe listOf("one")
        }

        test("the arm not taken runs nothing") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)

            drive { executor.run(sequenceOfSteps(conditional(true)), FakeActionEnv()) }

            ran shouldBe listOf("then")
        }

        test("a nested conditional runs the arm its own condition takes") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorWithArms(ran)
            val inner =
                conditional(false)
            val outer =
                conditional(true).copy(branches = mapOf(thenBranch to sequenceOfSteps(inner)))

            drive { executor.run(sequenceOfSteps(outer), FakeActionEnv()) }

            ran shouldBe listOf("else")
        }
    })
