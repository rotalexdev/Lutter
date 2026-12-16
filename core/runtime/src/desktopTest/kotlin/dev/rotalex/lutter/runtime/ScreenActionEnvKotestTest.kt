package dev.rotalex.lutter.runtime

import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.RuntimeDiagnostic
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.env.DialogHost
import dev.rotalex.lutter.interpreter.env.HostFunction
import dev.rotalex.lutter.interpreter.env.HostFunctions
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.interpreter.env.SnackbarHost
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * The environment a document's handler runs against as a Kotest spec,
 * mirroring `ScreenActionEnvTest` assertion for assertion, and where
 * a failure it reports ends up.
 *
 * Ninth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScreenActionEnvKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val doubling: HostFunction = { args -> args.single() }

        fun env(
            environment: RuntimeEnvironment = RuntimeEnvironment(SpecGoing()),
            store: MapStateStore = MapStateStore(),
            eventArgs: Map<String, Value> = emptyMap(),
        ): ScreenActionEnv =
            ScreenActionEnv(
                screen = MapEvalScope(store),
                state = store,
                environment = environment,
                eventArgs = eventArgs,
            )

        fun writing(): ActionStep =
            ActionStep(
                action = ActionId("state.set"),
                args =
                    mapOf(
                        PropertyKey("target") to PropertyValue.Computed(Expr.Ref(RefTarget.State(count))),
                        PropertyKey("value") to PropertyValue.Computed(Expr.Ref(RefTarget.EventArg("value"))),
                    ),
            )

        fun runtime(): UiRuntime =
            UiRuntime(
                RendererRegistryBuilder().build(),
                ModifierApplierRegistryBuilder().build(),
                Implementations.None,
                Schema.build<ComponentSpec, ModifierSpec, String, String, String> {},
            )

        fun <T> drive(block: suspend () -> T): MutableList<T> {
            val produced =
                mutableListOf<T>()
            block.startCoroutine(
                object : Continuation<T> {
                    override val context: CoroutineContext = EmptyCoroutineContext

                    override fun resumeWith(result: Result<T>) {
                        produced += result.getOrThrow()
                    }
                },
            )

            return produced
        }

        fun runActions(
            step: ActionStep,
            env: ScreenActionEnv,
            environment: RuntimeEnvironment,
        ) {
            drive { runtime().runActions(ActionSequence(listOf(step)), env, environment) }
        }

        test("the environment's navigator is the one the runtime was given") {
            val going =
                SpecGoing()

            env(RuntimeEnvironment(going)).navigator shouldBe going
        }

        test("the environment's host functions are the ones the runtime was given") {
            val host =
                HostFunctions(mapOf("echo" to doubling))
            val environment =
                RuntimeEnvironment(SpecGoing(), host)

            env(environment).host shouldBe host
        }

        test("an environment shows no dialog, because nothing can raise one yet") {
            env().dialogs shouldBe DialogHost.None
        }

        test("an environment shows no snackbar, because nothing renders one yet") {
            env().snackbars shouldBe SnackbarHost.None
        }

        test("a handler reads the state the store it was given holds") {
            val store =
                MapStateStore(mapOf(count to Value.Int32(3)))

            env(store = store).scope.read(RefTarget.State(count)) shouldBe Value.Int32(3)
        }

        test("an event arg resolves where the environment binds it") {
            val store =
                MapStateStore()
            val env =
                env(store = store, eventArgs = mapOf("value" to Value.Str("typed")))

            env.scope.read(RefTarget.EventArg("value")) shouldBe Value.Str("typed")
        }

        test("a handler writes the state the step named into the store it was given") {
            val store =
                MapStateStore()
            val environment =
                RuntimeEnvironment(SpecGoing())
            val env =
                env(environment, store, mapOf("value" to Value.Str("typed")))

            runActions(writing(), env, environment)

            store.get(count) shouldBe Value.Str("typed")
        }

        test("a failure reaches the diagnostics sink the environment was given") {
            val seen =
                mutableListOf<RuntimeDiagnostic>()
            val environment =
                RuntimeEnvironment(SpecGoing(), diagnostics = { seen += it })

            runActions(ActionStep(ActionId("nav.navigate")), env(environment), environment)

            ("nav.navigate" in seen.single().message) shouldBe true
        }
    })

/** Navigator stub for the action environment spec above. */
private class SpecGoing : Navigator {
    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ): Unit = Unit

    override fun back(): Boolean = false
}
