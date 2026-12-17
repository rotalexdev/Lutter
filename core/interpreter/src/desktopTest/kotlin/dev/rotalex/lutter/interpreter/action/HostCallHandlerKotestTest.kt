package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.env.HostFunctions
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The host call handler as a Kotest spec, mirroring
 * `HostCallHandlerTest` assertion for assertion: `host.call`
 * reaches the function its name argument spells, with the
 * arguments it carries.
 *
 * Thirteenth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class HostCallHandlerKotestTest :
    FunSpec({

        val nameKey: PropertyKey = PropertyKey("name")
        val argsKey: PropertyKey = PropertyKey("args")

        fun items(vararg values: Value): PropertyValue = PropertyValue.Const(Value.ListOf(values.toList()))

        fun calling(
            name: String,
            args: PropertyValue? = null,
        ): ActionStep {
            val written = mutableMapOf<PropertyKey, PropertyValue>(nameKey to PropertyValue.Const(Value.Str(name)))
            if (args != null) written[argsKey] = args

            return step("host.call").copy(args = written)
        }

        fun envOver(host: AnsweringHost): ActionEnv =
            FakeActionEnv(host = HostFunctions(mapOf("submit" to host.function)))

        suspend fun run(
            step: ActionStep,
            env: ActionEnv,
        ): ActionOutcome = engineExecutor().run(sequenceOfSteps(step), env)

        test("a call reaches the function its name argument spells") {
            val ran =
                mutableListOf<String>()
            val received =
                mutableListOf<List<Value>>()
            val env =
                FakeActionEnv(
                    host =
                        HostFunctions(
                            mapOf(
                                "submit" to AnsweringHost(received, "submit", ran = ran).function,
                                "other" to AnsweringHost(received, "other", ran = ran).function,
                            ),
                        ),
                )

            drive { run(calling("submit"), env) }

            ran shouldBe listOf("submit")
        }

        test("the function receives the arguments in the order the step lists them") {
            val received =
                mutableListOf<List<Value>>()
            val host =
                AnsweringHost(received, "submit")
            val step =
                calling("submit", items(Value.Str("a-1"), Value.Int32(2)))

            drive { run(step, envOver(host)) }

            received shouldBe listOf(listOf(Value.Str("a-1"), Value.Int32(2)))
        }

        test("a step carrying no argument list passes no arguments") {
            val received =
                mutableListOf<List<Value>>()
            val host =
                AnsweringHost(received, "submit")

            drive { run(calling("submit"), envOver(host)) }

            received shouldBe listOf(emptyList<Value>())
        }

        test("a computed argument list is evaluated before it is passed") {
            val received =
                mutableListOf<List<Value>>()
            val host =
                AnsweringHost(received, "submit")
            val computed =
                PropertyValue.Computed(
                    Expr.ListLiteral(listOf(Expr.Const(Value.Str("a-1")), Expr.Const(Value.Int32(2)))),
                )

            drive { run(calling("submit", computed), envOver(host)) }

            received shouldBe listOf(listOf(Value.Str("a-1"), Value.Int32(2)))
        }

        test("a function that returns nothing still reports the step as done") {
            val received =
                mutableListOf<List<Value>>()
            val host =
                AnsweringHost(received, "submit", answer = null)

            val outcome =
                drive { run(calling("submit"), envOver(host)) }.single()

            outcome shouldBe ActionOutcome.Done
        }

        test("a name no host function answers to fails the run") {
            val outcome =
                drive { run(calling("absent"), FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for a name nothing answers to names the action") {
            val outcome =
                drive { run(calling("absent"), FakeActionEnv()) }.single() as ActionOutcome.Failed

            ("host.call" in outcome.diagnostic.message) shouldBe true
        }

        test("the diagnostic for a name nothing answers to names the function") {
            val outcome =
                drive { run(calling("absent"), FakeActionEnv()) }.single() as ActionOutcome.Failed

            ("absent" in outcome.diagnostic.message) shouldBe true
        }

        test("a step with no name argument fails the run") {
            val outcome =
                drive { run(step("host.call"), FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a name that is not a string fails the run") {
            val step =
                calling("submit").copy(args = mapOf(nameKey to PropertyValue.Const(Value.Int32(7))))

            val outcome =
                drive { run(step, FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("an argument list that is not a list fails the run") {
            val step =
                calling("submit", PropertyValue.Const(Value.Int32(2)))

            val outcome =
                drive { run(step, FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a name no expression produces fails the run") {
            val unanswered =
                PropertyValue.Computed(Expr.Call(FunctionId("test.missing"), emptyList()))
            val step =
                calling("submit").copy(args = mapOf(nameKey to unanswered))

            val outcome =
                drive { run(step, FakeActionEnv()) }.single()

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a function that suspends is awaited before the next step") {
            val ran =
                mutableListOf<String>()
            val received =
                mutableListOf<List<Value>>()
            val gate =
                Gate()
            val host =
                AnsweringHost(received, "submit", before = { gate.await() })
            val executor =
                engineExecutor(ActionId("test.after") to Recording(ran, "after"))

            drive { executor.run(sequenceOfSteps(calling("submit"), step("test.after")), envOver(host)) }

            ran shouldBe emptyList()
        }

        test("the steps after a resumed host call run in order") {
            val ran =
                mutableListOf<String>()
            val received =
                mutableListOf<List<Value>>()
            val gate =
                Gate()
            val host =
                AnsweringHost(received, "submit", before = { gate.await() }, ran = ran)
            val executor =
                engineExecutor(ActionId("test.after") to Recording(ran, "after"))

            drive { executor.run(sequenceOfSteps(calling("submit"), step("test.after")), envOver(host)) }
            gate.open()

            ran shouldBe listOf("submit", "after")
        }

        test("a failure after a resumed host call stops the steps after it") {
            val ran =
                mutableListOf<String>()
            val received =
                mutableListOf<List<Value>>()
            val gate =
                Gate()
            val host =
                AnsweringHost(received, "submit", before = { gate.await() }, ran = ran)
            val executor =
                engineExecutor(
                    ActionId("test.one") to Recording(ran, "one"),
                    ActionId("test.two") to Refusing(ran, "two", "two refused"),
                    ActionId("test.three") to Recording(ran, "three"),
                )
            val sequence =
                sequenceOfSteps(
                    calling("submit"),
                    step("test.one"),
                    step("test.two"),
                    step("test.three"),
                )

            drive { executor.run(sequence, envOver(host)) }
            gate.open()

            ran shouldBe listOf("submit", "one", "two")
        }
    })
