package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.env.DialogHost
import dev.rotalex.lutter.interpreter.env.HostFunction
import dev.rotalex.lutter.interpreter.env.HostFunctions
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The action environment as a Kotest spec, mirroring
 * `ActionEnvTest` assertion for assertion: each slot on the
 * environment is reachable from a handler, and the state one
 * writes through.
 *
 * Sixth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ActionEnvKotestTest :
    FunSpec({

        val stateId: StateId = StateId("s_count")

        test("a write through the environment is readable through its scope") {
            val env =
                FakeActionEnv()

            env.state.set(stateId, Value.Int32(3))

            env.scope.read(RefTarget.State(stateId)) shouldBe Value.Int32(3)
        }

        test("the environment writes into the store it was given") {
            val store =
                MapStateStore()

            FakeActionEnv(state = store).state.set(stateId, Value.Int32(3))

            store.get(stateId) shouldBe Value.Int32(3)
        }

        test("an environment that registers nothing shows no dialog") {
            FakeActionEnv().dialogs shouldBe DialogHost.None
        }

        test("a handler sees the dialog host the environment was given") {
            val dialogs: DialogHost =
                RecordingDialogs()
            val handler =
                ReadingDialogs()
            val executor =
                executorOf(ActionId("test.read") to handler)

            drive { executor.run(sequenceOfSteps(step("test.read")), FakeActionEnv(dialogs = dialogs)) }

            handler.seen shouldBe dialogs
        }

        test("a host function found by name runs on the arguments it is given") {
            val doubled: HostFunction = { args -> Value.Int32((args.single() as Value.Int32).v * 2) }
            val results =
                mutableListOf<Value?>()
            val handler =
                CallingHost(results)
            val executor =
                executorOf(ActionId("test.call") to handler)
            val env =
                FakeActionEnv(host = HostFunctions(mapOf("double" to doubled)))

            drive { executor.run(sequenceOfSteps(step("test.call")), env) }

            results shouldBe listOf<Value?>(Value.Int32(42))
        }
    })
