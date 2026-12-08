package dev.rotalex.lutter.builtins.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import dev.rotalex.lutter.interpreter.env.HostFunctions
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * One host call across its whole contract: pending while it runs, the answer
 * in the result state when it lands, the message in the error state when it
 * fails, and cancellation when the page goes away — all on virtual time.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AsyncHostCallTest {

    private val statusId = StateId("s_status")
    private val resultId = StateId("s_result")
    private val errorId = StateId("s_error")
    private val noteId = StateId("s_note")

    private fun stateRef(id: StateId): PropertyValue =
        PropertyValue.Computed(Expr.Ref(RefTarget.State(id)))

    private fun callStep(): ActionStep = ActionStep(
        ActionId("host.call"),
        args = mapOf(
            PropertyKey("name") to PropertyValue.Const(Value.Str("fetch")),
            PropertyKey("result") to stateRef(resultId),
            PropertyKey("status") to stateRef(statusId),
            PropertyKey("error") to stateRef(errorId),
        ),
    )

    private fun screen(
        fetch: suspend (List<Value>) -> Value?,
        scheduler: TestCoroutineScheduler,
        awaitStep: () -> ActionStep = { callStep() },
    ): @Composable () -> Unit {
        val schema = BuiltinEngine.schema()
        val document = buildDocument("Async") {
            hostFunction("fetch", returns = TypeRef.Str, suspend = true)
            page(
                name = "Home",
                route = "home",
                id = PageId("p_home"),
                state = listOf(
                    StateDecl(statusId, "status", TypeRef.Str, initial = Value.Str("idle")),
                    StateDecl(resultId, "result", TypeRef.Str, initial = Value.Str("")),
                    StateDecl(errorId, "error", TypeRef.Str, initial = Value.Str("")),
                    StateDecl(noteId, "note", TypeRef.Str, initial = Value.Str("")),
                ),
            ) {
                node("core.Column") {
                    val fetchButton = node("m3.Button") {
                        val label = node("m3.Text") { prop("text", Value.Str("Fetch")) }
                        slot("content", listOf(label))
                        event(EventKey("onClick"), ActionSequence(listOf(awaitStep())))
                    }
                    val awayButton = node("m3.Button") {
                        val label = node("m3.Text") { prop("text", Value.Str("Away")) }
                        slot("content", listOf(label))
                        event(
                            EventKey("onClick"),
                            ActionSequence(
                                listOf(
                                    ActionStep(
                                        ActionId("nav.navigate"),
                                        args = mapOf(
                                            PropertyKey("page") to PropertyValue.Const(
                                                Value.Ref(RefKind.Page, "p_away"),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        )
                    }
                    val status = node("m3.Text") {
                        computed("text", Expr.Ref(RefTarget.State(statusId)))
                    }
                    val result = node("m3.Text") {
                        computed("text", Expr.Ref(RefTarget.State(resultId)))
                    }
                    val error = node("m3.Text") {
                        computed("text", Expr.Ref(RefTarget.State(errorId)))
                    }
                    val note = node("m3.Text") {
                        computed("text", Expr.Ref(RefTarget.State(noteId)))
                    }
                    slot("children", listOf(fetchButton, awayButton, status, result, error, note))
                }
            }
            page(name = "Away", route = "away", id = PageId("p_away")) {
                node("m3.Text") { prop("text", Value.Str("Away page")) }
            }
        }
        val resolved = BuiltinEngine.resolve(schema, document)
        val runtime = BuiltinEngine.runtime(schema)
        return {
            UiApp(
                runtime,
                resolved,
                RuntimeEnvironment(
                    navigator = BackStackNavigator(document.app.startPage),
                    host = HostFunctions(mapOf("fetch" to fetch)),
                    dispatcher = StandardTestDispatcher(scheduler),
                ),
            )
        }
    }

    @Test
    fun `pending shows while the call runs, then the answer lands`() = runComposeUiTest {
        val scheduler = TestCoroutineScheduler()
        setContent(
            screen(
                fetch = {
                    delay(5_000)
                    Value.Str("done")
                },
                scheduler = scheduler,
            ),
        )

        onNodeWithText("idle").assertExists()
        onNodeWithText("Fetch").performClick()
        scheduler.runCurrent()
        waitForIdle()
        onNodeWithText("pending").assertExists()

        scheduler.advanceTimeBy(5_000)
        scheduler.runCurrent()
        waitForIdle()

        onNodeWithText("done").assertExists()
        onNodeWithText("idle").assertExists()
    }

    @Test
    fun `a failing call lands its message in the error state`() = runComposeUiTest {
        val scheduler = TestCoroutineScheduler()
        setContent(
            screen(
                fetch = { throw RuntimeException("boom") },
                scheduler = scheduler,
            ),
        )

        onNodeWithText("Fetch").performClick()
        scheduler.runCurrent()
        waitForIdle()

        onNodeWithText("boom").assertExists()
        onNodeWithText("error").assertExists()
    }

    @Test
    fun `flow await runs then on success and error on failure`() = runComposeUiTest {
        val scheduler = TestCoroutineScheduler()
        var failing = false
        setContent(
            screen(
                fetch = {
                    if (failing) throw RuntimeException("boom")
                    delay(1_000)
                    Value.Str("done")
                },
                scheduler = scheduler,
                awaitStep = {
                    ActionStep(
                        ActionId("flow.await"),
                        branches = mapOf(
                            BranchName("call") to ActionSequence(
                                listOf(
                                    ActionStep(
                                        ActionId("host.call"),
                                        args = mapOf(
                                            PropertyKey("name") to
                                                PropertyValue.Const(Value.Str("fetch")),
                                            PropertyKey("result") to stateRef(resultId),
                                        ),
                                    ),
                                ),
                            ),
                            BranchName("then") to ActionSequence(
                                listOf(
                                    ActionStep(
                                        ActionId("state.set"),
                                        args = mapOf(
                                            PropertyKey("target") to stateRef(noteId),
                                            PropertyKey("value") to PropertyValue.Const(Value.Str("ok")),
                                        ),
                                    ),
                                ),
                            ),
                            BranchName("error") to ActionSequence(
                                listOf(
                                    ActionStep(
                                        ActionId("state.set"),
                                        args = mapOf(
                                            PropertyKey("target") to stateRef(noteId),
                                            PropertyKey("value") to
                                                PropertyValue.Const(Value.Str("failed")),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    )
                },
            ),
        )

        onNodeWithText("Fetch").performClick()
        scheduler.runCurrent()
        waitForIdle()
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        waitForIdle()
        onNodeWithText("ok").assertExists()
        onNodeWithText("done").assertExists()

        failing = true
        onNodeWithText("Fetch").performClick()
        scheduler.runCurrent()
        waitForIdle()
        onNodeWithText("failed").assertExists()
    }

    @Test
    fun `navigating away cancels the pending call`() = runComposeUiTest {
        val scheduler = TestCoroutineScheduler()
        var cancelled = false
        setContent(
            screen(
                fetch = {
                    try {
                        delay(Long.MAX_VALUE)
                        Value.Str("never")
                    } catch (ce: CancellationException) {
                        cancelled = true
                        throw ce
                    }
                },
                scheduler = scheduler,
            ),
        )

        onNodeWithText("Fetch").performClick()
        scheduler.runCurrent()
        waitForIdle()
        onNodeWithText("pending").assertExists()

        onNodeWithText("Away").performClick()
        scheduler.runCurrent()
        waitForIdle()
        // Disposal cancels the old page's scope during that recomposition; the cancellation
        // itself is delivered on the test scheduler, so drain it after the page has gone.
        scheduler.advanceUntilIdle()
        waitForIdle()

        onNodeWithText("Away page").assertExists()
        assertTrue(cancelled, "the host call was not cancelled when its page left")
    }
}
