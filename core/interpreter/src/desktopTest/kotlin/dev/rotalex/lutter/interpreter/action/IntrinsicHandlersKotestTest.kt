package dev.rotalex.lutter.interpreter.action

import dev.rotalex.lutter.interpreter.EventArgScope
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.interpreter.env.SnackbarHost
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The engine's own handlers as a Kotest spec, mirroring
 * `IntrinsicHandlersTest` assertion for assertion, run through an
 * executor built from the table they ship in.
 *
 * Fifteenth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class IntrinsicHandlersKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val flag: StateId = StateId("s_flag")
        val items: StateId = StateId("s_items")
        val handlers: Map<ActionId, ActionHandler> = IntrinsicHandlers.handlers(Evaluator())

        fun literal(value: Value): PropertyValue = PropertyValue.Const(value)

        fun computed(expr: Expr): PropertyValue = PropertyValue.Computed(expr)

        fun reads(state: StateId = count): PropertyValue = computed(Expr.Ref(RefTarget.State(state)))

        fun envOver(store: MapStateStore): FakeActionEnv = FakeActionEnv(state = store, scope = MapEvalScope(store))

        fun envShowing(snackbars: SnackbarHost): FakeActionEnv = FakeActionEnv(snackbars = snackbars)

        fun valueAction(
            id: String,
            value: PropertyValue?,
            target: PropertyValue,
        ): ActionStep {
            val args = mutableMapOf<PropertyKey, PropertyValue>(PropertyKey("target") to target)
            if (value != null) args[PropertyKey("value")] = value

            return step(id).copy(args = args)
        }

        fun appending(
            value: PropertyValue?,
            target: PropertyValue = reads(items),
        ): ActionStep = valueAction("list.append", value, target)

        fun removing(
            value: PropertyValue?,
            target: PropertyValue = reads(items),
        ): ActionStep = valueAction("list.remove", value, target)

        fun writing(
            value: PropertyValue?,
            target: PropertyValue = reads(),
        ): ActionStep {
            val args = mutableMapOf<PropertyKey, PropertyValue>(PropertyKey("target") to target)
            if (value != null) args[PropertyKey("value")] = value

            return step("state.set").copy(args = args)
        }

        fun toggling(target: PropertyValue = reads(flag)): ActionStep =
            step("state.toggle").copy(args = mapOf(PropertyKey("target") to target))

        fun snackbaring(message: PropertyValue = literal(Value.Str("saved"))): ActionStep =
            step("ui.showSnackbar").copy(args = mapOf(PropertyKey("message") to message))

        fun presenting(id: String): ActionStep =
            step(id).copy(
                args =
                    mapOf(
                        PropertyKey("title") to literal(Value.Str("Save")),
                        PropertyKey("message") to literal(Value.Str("Are you sure")),
                    ),
            )

        fun dialoging(): ActionStep = presenting("ui.showDialog")

        fun sheeting(): ActionStep = presenting("ui.showBottomSheet")

        fun navigatingTo(value: Value): ActionStep =
            step("nav.navigate").copy(
                args = mapOf(PropertyKey("page") to PropertyValue.Const(value)),
            )

        fun navigatingTo(id: String): ActionStep = navigatingTo(Value.Ref(RefKind.Page, id))

        fun ada(): Value =
            Value.Obj(
                TypeId("dm_user"),
                mapOf(PropertyKey("name") to Value.Str("Ada"), PropertyKey("age") to Value.Int32(36)),
            )

        fun outcomeOf(
            step: ActionStep,
            env: ActionEnv,
        ): ActionOutcome = drive { ActionExecutor(handlers).run(sequenceOfSteps(step), env) }.single()

        fun outcomeOf(
            step: ActionStep,
            going: SpecGoingIntrinsic,
        ): ActionOutcome = outcomeOf(step, FakeActionEnv(navigator = going))

        test("a navigation reaches the navigator as the page the step named") {
            val went =
                SpecGoingIntrinsic()

            outcomeOf(navigatingTo("p_profile"), went)

            went.opened shouldBe PageId("p_profile")
        }

        test("a navigation passes no arguments beside the page") {
            val went =
                SpecGoingIntrinsic()

            outcomeOf(navigatingTo("p_profile"), went)

            went.args shouldBe emptyMap<ParamName, Value>()
        }

        test("a page written as a computed literal is the page it wraps") {
            val went =
                SpecGoingIntrinsic()

            outcomeOf(
                step("nav.navigate").copy(
                    args =
                        mapOf(
                            PropertyKey("page") to
                                PropertyValue.Computed(Expr.Const(Value.Ref(RefKind.Page, "p_profile"))),
                        ),
                ),
                went,
            )

            went.opened shouldBe PageId("p_profile")
        }

        test("a page computed by a call fails the run") {
            val computed =
                step("nav.navigate").copy(
                    args =
                        mapOf(
                            PropertyKey("page") to
                                PropertyValue.Computed(Expr.Call(FunctionId("test.page"), emptyList())),
                        ),
                )

            (outcomeOf(computed, SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("a step with no page argument fails the run") {
            (outcomeOf(step("nav.navigate"), SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("an argument that is not a reference fails the run") {
            val outcome =
                outcomeOf(navigatingTo(Value.Str("p_profile")), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a reference that is not a page fails the run") {
            val outcome =
                outcomeOf(navigatingTo(Value.Ref(RefKind.Resource, "r_logo")), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("an id the model refuses fails the run rather than throwing") {
            val outcome =
                outcomeOf(navigatingTo("not a page id"), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for an unusable page names the action") {
            val outcome =
                outcomeOf(step("nav.navigate"), SpecGoingIntrinsic()) as ActionOutcome.Failed

            ("nav.navigate" in outcome.diagnostic.message) shouldBe true
        }

        test("a back asks the navigator to step back") {
            val went =
                SpecGoingIntrinsic()

            outcomeOf(step("nav.back"), went)

            went.backs shouldBe 1
        }

        test("a back the navigator refuses still reports the step as done") {
            outcomeOf(step("nav.back"), SpecGoingIntrinsic()) shouldBe ActionOutcome.Done
        }

        test("a snackbar reaches the host with the message the step named") {
            val host =
                RecordingSnackbars()

            outcomeOf(snackbaring(), envShowing(host))

            host.shown shouldBe listOf("saved")
        }

        test("a snackbar message read from an event arg reaches the host") {
            val host =
                RecordingSnackbars()
            val store =
                MapStateStore()
            val env =
                FakeActionEnv(
                    state = store,
                    scope = EventArgScope(MapEvalScope(store), mapOf("value" to Value.Str("typed"))),
                    snackbars = host,
                )

            outcomeOf(snackbaring(computed(Expr.Ref(RefTarget.EventArg("value")))), env)

            host.shown shouldBe listOf("typed")
        }

        test("a snackbar shown against the host that shows nothing is still done") {
            outcomeOf(snackbaring(), FakeActionEnv()) shouldBe ActionOutcome.Done
        }

        test("two snackbars in one sequence both reach the host") {
            val host =
                RecordingSnackbars()

            drive {
                ActionExecutor(handlers).run(
                    sequenceOfSteps(snackbaring(), snackbaring(literal(Value.Str("again")))),
                    envShowing(host),
                )
            }

            host.shown shouldBe listOf("saved", "again")
        }

        test("a step with no message fails the run") {
            (outcomeOf(step("ui.showSnackbar"), FakeActionEnv()) is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for a snackbar with no message names the action") {
            val outcome =
                outcomeOf(step("ui.showSnackbar"), FakeActionEnv()) as ActionOutcome.Failed

            ("ui.showSnackbar" in outcome.diagnostic.message) shouldBe true
        }

        test("a message that is not a string fails the run") {
            val outcome =
                outcomeOf(snackbaring(literal(Value.Int32(7))), FakeActionEnv())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a host call with no name argument fails the run") {
            (outcomeOf(step("host.call"), SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("a state write puts the value the step named into the store") {
            val store =
                MapStateStore()

            outcomeOf(writing(literal(Value.Int32(7))), envOver(store))

            store.get(count) shouldBe Value.Int32(7)
        }

        test("a state write evaluates a computed value against the environment") {
            val store =
                MapStateStore(mapOf(count to Value.Int32(3)))
            val value =
                computed(
                    Expr.Binary(BinaryOp.Add, Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Int32(1))),
                )

            outcomeOf(writing(value), envOver(store))

            store.get(count) shouldBe Value.Int32(4)
        }

        test("a state write takes its value from an event arg") {
            val store =
                MapStateStore()
            val env =
                FakeActionEnv(
                    state = store,
                    scope = EventArgScope(MapEvalScope(store), mapOf("value" to Value.Str("typed"))),
                )

            outcomeOf(writing(computed(Expr.Ref(RefTarget.EventArg("value")))), env)

            store.get(count) shouldBe Value.Str("typed")
        }

        test("a value the operator rows refuse fails the run") {
            val store =
                MapStateStore(mapOf(count to Value.Int32(3)))
            val refused =
                computed(
                    Expr.Binary(BinaryOp.Add, Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Str("x"))),
                )

            val outcome =
                outcomeOf(writing(refused), envOver(store))

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a target that is not a state reference fails the run") {
            val target =
                literal(Value.Str("s_count"))

            val outcome =
                outcomeOf(writing(literal(Value.Int32(1)), target), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a target computed by a call fails the run") {
            val target =
                computed(Expr.Call(FunctionId("test.target"), emptyList()))

            val outcome =
                outcomeOf(writing(literal(Value.Int32(1)), target), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a target naming a param rather than a state fails the run") {
            val target =
                computed(Expr.Ref(RefTarget.Param(ParamName("count"))))

            val outcome =
                outcomeOf(writing(literal(Value.Int32(1)), target), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for an unusable target names the action") {
            val target =
                literal(Value.Str("s_count"))

            val outcome =
                outcomeOf(writing(literal(Value.Int32(1)), target), SpecGoingIntrinsic()) as ActionOutcome.Failed

            ("state.set" in outcome.diagnostic.message) shouldBe true
        }

        test("a step with no target fails the run") {
            (outcomeOf(step("state.set"), SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("a step with no value fails the run") {
            val target =
                computed(Expr.Ref(RefTarget.State(count)))

            val outcome =
                outcomeOf(writing(null, target), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a toggle negates the Bool the target names") {
            val store =
                MapStateStore(mapOf(flag to Value.Bool(true)))

            outcomeOf(toggling(), envOver(store))

            store.get(flag) shouldBe Value.Bool(false)
        }

        test("a toggle of a false Bool flips it true") {
            val store =
                MapStateStore(mapOf(flag to Value.Bool(false)))

            outcomeOf(toggling(), envOver(store))

            store.get(flag) shouldBe Value.Bool(true)
        }

        test("a toggle of a target that is not a Boolean fails the run") {
            val store =
                MapStateStore(mapOf(flag to Value.Str("yes")))

            val outcome =
                outcomeOf(toggling(), envOver(store))

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for an untoggleable target names the action") {
            val store =
                MapStateStore(mapOf(flag to Value.Str("yes")))

            val outcome =
                outcomeOf(toggling(), envOver(store)) as ActionOutcome.Failed

            ("state.toggle" in outcome.diagnostic.message) shouldBe true
        }

        test("a toggle with no target fails the run") {
            (outcomeOf(step("state.toggle"), SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("an append adds the value at the end of the list") {
            val store =
                MapStateStore(mapOf(items to Value.ListOf(listOf(Value.Int32(1)))))

            outcomeOf(appending(literal(Value.Int32(2))), envOver(store))

            store.get(items) shouldBe Value.ListOf(listOf(Value.Int32(1), Value.Int32(2)))
        }

        test("an append of a record adds the map the runtime holds") {
            val store =
                MapStateStore(mapOf(items to Value.ListOf(emptyList())))

            outcomeOf(appending(literal(ada())), envOver(store))

            store.get(items) shouldBe Value.ListOf(listOf(ada()))
        }

        test("a remove of a record takes the equal map out") {
            val store =
                MapStateStore(mapOf(items to Value.ListOf(listOf(ada(), Value.Str("x")))))

            outcomeOf(removing(literal(ada())), envOver(store))

            store.get(items) shouldBe Value.ListOf(listOf(Value.Str("x")))
        }

        test("an append against a target that is not a list fails the run") {
            val store =
                MapStateStore(mapOf(items to Value.Int32(3)))

            val outcome =
                outcomeOf(appending(literal(Value.Int32(2))), envOver(store))

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("the diagnostic for a non-list append target names the action") {
            val store =
                MapStateStore(mapOf(items to Value.Int32(3)))

            val outcome =
                outcomeOf(appending(literal(Value.Int32(2))), envOver(store)) as ActionOutcome.Failed

            ("list.append" in outcome.diagnostic.message) shouldBe true
        }

        test("an append with no value fails the run") {
            (outcomeOf(appending(null), SpecGoingIntrinsic()) is ActionOutcome.Failed) shouldBe true
        }

        test("a remove takes every occurrence of the value out of the list") {
            val store =
                MapStateStore(
                    mapOf(items to Value.ListOf(listOf(Value.Int32(1), Value.Int32(2), Value.Int32(1)))),
                )

            outcomeOf(removing(literal(Value.Int32(1))), envOver(store))

            store.get(items) shouldBe Value.ListOf(listOf(Value.Int32(2)))
        }

        test("a remove of a value the list does not hold is done") {
            val store =
                MapStateStore(mapOf(items to Value.ListOf(listOf(Value.Int32(1)))))

            outcomeOf(removing(literal(Value.Int32(9))), envOver(store)) shouldBe ActionOutcome.Done
            store.get(items) shouldBe Value.ListOf(listOf(Value.Int32(1)))
        }

        test("a remove against a target that is not a list fails the run") {
            val store =
                MapStateStore(mapOf(items to Value.Str("rows")))

            val outcome =
                outcomeOf(removing(literal(Value.Int32(1))), envOver(store))

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a dialog reaches the host with the title and message the step named") {
            val host =
                RecordingDialogs()

            outcomeOf(dialoging(), FakeActionEnv(dialogs = host))

            host.shown shouldBe listOf("dialog:Save|Are you sure")
        }

        test("a sheet reaches the same host through its sheet member") {
            val host =
                RecordingDialogs()

            outcomeOf(sheeting(), FakeActionEnv(dialogs = host))

            host.shown shouldBe listOf("sheet:Save|Are you sure")
        }

        test("a dialog against the host that shows nothing is still done") {
            outcomeOf(dialoging(), FakeActionEnv()) shouldBe ActionOutcome.Done
        }

        test("a dialog with no title fails the run") {
            val args =
                mapOf(PropertyKey("message") to literal(Value.Str("Are you sure")))

            val outcome =
                outcomeOf(step("ui.showDialog").copy(args = args), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }

        test("a dialog title that is not a string fails the run") {
            val args =
                mapOf(
                    PropertyKey("title") to literal(Value.Int32(7)),
                    PropertyKey("message") to literal(Value.Str("Are you sure")),
                )

            val outcome =
                outcomeOf(step("ui.showDialog").copy(args = args), SpecGoingIntrinsic())

            (outcome is ActionOutcome.Failed) shouldBe true
        }
    })

/** The navigator every case runs against, recording what reached it. */
private class SpecGoingIntrinsic : Navigator {
    var opened: PageId? = null
    var args: Map<ParamName, Value> = emptyMap()
    var backs: Int = 0

    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ) {
        opened = page
        this.args = args
    }

    override fun back(): Boolean {
        backs++
        return false
    }
}
