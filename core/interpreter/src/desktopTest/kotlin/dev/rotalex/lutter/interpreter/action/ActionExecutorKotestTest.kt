package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.RuntimeDiagnostic
import dev.rotalex.lutter.model.ids.ActionId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The action executor as a Kotest spec, mirroring
 * `ActionExecutorTest` assertion for assertion: steps run in the
 * order the document lists them, and the first failure ends the
 * sequence.
 *
 * Eighth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ActionExecutorKotestTest :
    FunSpec({

        fun executorWithASuspendedMiddleStep(
            ran: MutableList<String>,
            gate: Gate,
        ): ActionExecutor =
            executorOf(
                ActionId("test.a") to Recording(ran, "a"),
                ActionId("test.b") to
                    Recording(ran, "b", after = {
                        gate.await()
                        ran += "b done"
                    }),
                ActionId("test.c") to Recording(ran, "c"),
            )

        test("steps run in the order the document lists them") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(
                    ActionId("test.a") to Recording(ran, "a"),
                    ActionId("test.b") to Recording(ran, "b"),
                    ActionId("test.c") to Recording(ran, "c"),
                )

            drive { executor.run(sequenceOfSteps(step("test.a"), step("test.b"), step("test.c")), FakeActionEnv()) }

            ran shouldBe listOf("a", "b", "c")
        }

        test("a step after a suspended step has not started") {
            val ran =
                mutableListOf<String>()
            val gate =
                Gate()
            val executor =
                executorWithASuspendedMiddleStep(ran, gate)

            drive { executor.run(sequenceOfSteps(step("test.a"), step("test.b"), step("test.c")), FakeActionEnv()) }

            ran shouldBe listOf("a", "b")
        }

        test("the steps after a suspended step run once it resumes") {
            val ran =
                mutableListOf<String>()
            val gate =
                Gate()
            val executor =
                executorWithASuspendedMiddleStep(ran, gate)

            drive { executor.run(sequenceOfSteps(step("test.a"), step("test.b"), step("test.c")), FakeActionEnv()) }
            gate.open()

            ran shouldBe listOf("a", "b", "b done", "c")
        }

        test("a sequence that reached its end reports that nothing stopped it") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(ActionId("test.a") to Recording(ran, "a"))

            val outcome =
                drive { executor.run(sequenceOfSteps(step("test.a")), FakeActionEnv()) }.single()

            outcome shouldBe ActionOutcome.Done
        }

        test("a failure stops the steps after it") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(
                    ActionId("test.a") to Recording(ran, "a"),
                    ActionId("test.b") to Refusing(ran, "b", "b refused"),
                    ActionId("test.c") to Recording(ran, "c"),
                )

            drive { executor.run(sequenceOfSteps(step("test.a"), step("test.b"), step("test.c")), FakeActionEnv()) }

            ran shouldBe listOf("a", "b")
        }

        test("a failure carries the diagnostic the handler raised") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(ActionId("test.b") to Refusing(ran, "b", "b refused"))

            val outcome =
                drive { executor.run(sequenceOfSteps(step("test.b")), FakeActionEnv()) }.single()

            outcome shouldBe ActionOutcome.Failed(RuntimeDiagnostic("b refused"))
        }

        test("an action with no registered handler stops the run") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(ActionId("test.a") to Recording(ran, "a"))

            val outcome =
                drive { executor.run(sequenceOfSteps(step("test.a"), step("test.z")), FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for an unhandled action names the action") {
            val executor =
                executorOf()

            val outcome =
                drive { executor.run(sequenceOfSteps(step("test.z")), FakeActionEnv()) }
                    .single() as ActionOutcome.Failed

            ("test.z" in outcome.diagnostic.message) shouldBe true
        }

        test("a step's arms are the action's to run, not the runner's") {
            val ran =
                mutableListOf<String>()
            val executor =
                executorOf(
                    ActionId("test.a") to Recording(ran, "a"),
                    ActionId("test.then") to Recording(ran, "then"),
                    ActionId("test.else") to Recording(ran, "else"),
                )
            val sequence =
                sequenceOfSteps(
                    branching("test.a", arm("then", "test.then"), arm("else", "test.else")),
                )

            drive { executor.run(sequence, FakeActionEnv()) }

            ran shouldBe listOf("a")
        }
    })
