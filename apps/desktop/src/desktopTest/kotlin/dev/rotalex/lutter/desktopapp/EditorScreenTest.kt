
package dev.rotalex.lutter.desktopapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * What the window shows and what its panes do, asserted on a headless runner.
 *
 * The window itself cannot be asserted, so this drives [EditorShell] over the same document
 * `main` opens: a host that compiles and renders nothing would pass a build and prove nothing.
 * The runner's surface is wider than [dev.rotalex.lutter.editor.ui.EditorShell]'s compact
 * breakpoint, so what is under test here is the three-pane arrangement — the phone's one-pane
 * one is `AndroidEditorScreenTest`'s, in the module that can boot an Android window.
 */
@OptIn(ExperimentalTestApi::class)
class EditorScreenTest {
    private val schema = BuiltinEngine.schema()

    @Test
    fun `the three panes are on screen and the canvas renders the document`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("palette").fetchSemanticsNode()
            onNodeWithTag("canvas").fetchSemanticsNode()
            onNodeWithTag("inspector").fetchSemanticsNode()

            // The layers tree also shows the document's "Lutter" label; the title is the one up top.
            assertTrue(
                onAllNodesWithText("Lutter").fetchSemanticsNodes().any {
                    it.boundsInRoot.top < 200f
                },
                "the top bar title is on screen",
            )
        }

    @Test
    fun `the window class switch previews the compact arrangement without resizing`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("palette").fetchSemanticsNode()
            onAllNodesWithTag("palette-open").assertCountEquals(0)

            onNodeWithTag("more-options").performClick()
            onNodeWithTag("window-class-compact").performClick()
            waitForIdle()

            onAllNodesWithTag("palette").assertCountEquals(0)
            onNodeWithTag("palette-open").fetchSemanticsNode()

            onNodeWithTag("more-options").performClick()
            onNodeWithTag("window-class-expanded").performClick()
            waitForIdle()

            onNodeWithTag("palette").fetchSemanticsNode()
            onAllNodesWithTag("palette-open").assertCountEquals(0)
        }

    @Test
    fun `the medium arrangement keeps the inspector beside the canvas`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("more-options").performClick()
            onNodeWithTag("window-class-medium").performClick()
            waitForIdle()

            onNodeWithTag("canvas").fetchSemanticsNode()
            onNodeWithTag("inspector").fetchSemanticsNode()
            onAllNodesWithTag("palette").assertCountEquals(0)
            onNodeWithTag("palette-open").fetchSemanticsNode()
        }

    @Test
    fun `a palette click inserts through the session`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            val before = session.document.nodes.size
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("palette-list").performScrollToNode(hasTestTag("palette:m3.Text"))
            onNodeWithTag("palette:m3.Text").performClick()
            waitForIdle()

            assertEquals(before + 1, session.document.nodes.size)
        }

    @Test
    fun `the app bar's undo takes the insert back`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            val before = session.document.nodes.size
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("palette-list").performScrollToNode(hasTestTag("palette:m3.Text"))
            onNodeWithTag("palette:m3.Text").performClick()
            waitForIdle()
            assertEquals(before + 1, session.document.nodes.size)

            onNodeWithContentDescription("Undo").performClick()
            waitForIdle()

            assertEquals(before, session.document.nodes.size)
        }

    @Test
    fun `the inspector applies an edited text to the selected node`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            val document: UiDocument = session.document
            val node: NodeId =
                document.nodes.ids().first {
                    document.nodes
                        .require(it)
                        .type.value == "m3.Text"
                }
            val text = PropertyKey("text")
            val original = document.nodes.require(node).props[text]
            session.select(EditorSelection.Node(node))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }

            onNodeWithTag("inspector-control:text").performTextClearance()
            onNodeWithTag("inspector-control:text").performTextInput("Edited")

            onNodeWithTag("inspector-control:text").performImeAction()
            waitForIdle()

            val edited =
                session.document.nodes
                    .require(node)
                    .props[text]
            assertNotEquals(original, edited)
            assertEquals(PropertyValue.Const(Value.Str("Edited")), edited)

            assertTrue(preview.state.value is PreviewState.Rendered)
        }

    @Test
    fun `the arrow keys nudge the selected node`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            val document: UiDocument = session.document
            val node: NodeId =
                document.nodes.ids().first {
                    document.nodes
                        .require(it)
                        .type.value == "m3.Text"
                }
            session.select(EditorSelection.Node(node))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()

            val placed =
                session.document.nodes
                    .require(node)
                    .modifiers
                    .firstOrNull { it.type.value == "layout.offset" }
            assertTrue(placed != null, "the canvas did not take the arrow key")
        }

    @Test
    fun `the command palette runs what its shortcut would have run`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            val document: UiDocument = session.document
            val node: NodeId =
                document.nodes.ids().first {
                    document.nodes
                        .require(it)
                        .type.value == "m3.Text"
                }
            session.select(EditorSelection.Node(node))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNode(isFocused()).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.K)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            onNodeWithTag("command-palette").fetchSemanticsNode()

            onNodeWithTag("command-palette-query").performTextInput("nudge right")
            waitForIdle()
            onNodeWithTag("command-palette:nudge.right").performClick()
            waitForIdle()

            val placed =
                session.document.nodes
                    .require(node)
                    .modifiers
                    .firstOrNull { it.type.value == "layout.offset" }
            assertTrue(placed != null, "the palette did not run the command")
            onAllNodesWithTag("command-palette").assertCountEquals(0)
        }

    @Test
    fun `the bar opens the palette and it explains a command that cannot run`() =
        runComposeUiTest {
            val session = session()
            val preview = preview(session)
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("commands-open").performClick()
            waitForIdle()
            onNodeWithTag("command-palette").fetchSemanticsNode()

            onNodeWithTag("command-palette-reason:edit.undo", useUnmergedTree = true)
                .fetchSemanticsNode()
        }

    @Test
    fun `the code pane shows the file that emits the selected node and follows the selection`() =
        runComposeUiTest {
            val session = session(longDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_t1")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("code-toggle").performClick()
            waitForIdle()
            onNodeWithTag("code-pane").fetchSemanticsNode()
            onAllNodesWithTag("inspector").assertCountEquals(0)

            onNode(
                hasText("\"Item 1\"", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
                useUnmergedTree = true,
            ).assertIsDisplayed()

            session.select(EditorSelection.Node(NodeId("n_t60")))
            waitForIdle()
            onNode(
                hasText("\"Item 60\"", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
                useUnmergedTree = true,
            ).assertIsDisplayed()

            onAllNodesWithTag("code-line:1", useUnmergedTree = true).assertCountEquals(0)
        }

    @Test
    fun `the code pane re-anchors on the selection after the window narrows`() =
        runComposeUiTest {
            val session = session(longDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_t60")))
            val width = mutableStateOf(1024.dp)
            setContent {
                LutterTheme {
                    Box(Modifier.width(width.value)) {
                        EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null)
                    }
                }
            }
            waitForIdle()

            onNodeWithTag("code-toggle").performClick()
            waitForIdle()
            onNode(
                hasText("\"Item 60\"", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
                useUnmergedTree = true,
            ).assertIsDisplayed()

            runOnIdle { width.value = 700.dp }
            waitForIdle()

            onNode(
                hasText("\"Item 60\"", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
                useUnmergedTree = true,
            ).assertIsDisplayed()
        }

    /**
     * A page of sixty texts: long enough that a node near its end is off screen in the pane.
     *
     * The ids are explicit so the test names a node rather than assuming the order a generator
     * mints them in, and the texts are quoted in the assertion because the canvas draws them
     * unquoted — the pane's own literal is what the matcher must not confuse with the preview.
     */

    @Test
    fun `the actions pane inserts a step into the selected node's handler`() =
        runComposeUiTest {
            val session = session(actionsDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_go")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("actions-toggle").performClick()
            waitForIdle()
            onNodeWithTag("actions-pane-column").fetchSemanticsNode()
            onAllNodesWithTag("inspector").assertCountEquals(0)

            onNodeWithTag("action-slot:step0").performClick()
            waitForIdle()
            onNodeWithTag("action-choice:nav.back").performClick()
            waitForIdle()

            val handler =
                session.document.nodes[NodeId("n_go")]!!
                    .events
                    .getValue(EventKey("onClick"))
            assertEquals(
                "nav.back",
                handler.steps
                    .single()
                    .action.value,
            )

            val refusals = onAllNodesWithTag("action-error", useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(refusals.isEmpty(), "the pane refused the insert: $refusals")
            onNodeWithTag("action-step:step0").fetchSemanticsNode()
            onNodeWithTag("action-slot:step1").fetchSemanticsNode()
        }

    @Test
    fun `the actions pane wraps a step in a branch and removes it again`() =
        runComposeUiTest {
            val session = session(actionsDocument(bound = true))
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_go")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("actions-toggle").performClick()
            waitForIdle()
            onNodeWithTag("action-step:step0").fetchSemanticsNode()

            onNodeWithTag("action-wrap:step0").performClick()
            waitForIdle()
            onNodeWithTag("action-slot:step0.then.step0").fetchSemanticsNode()

            onAllNodesWithTag("action-slot:step0.else.step0").assertCountEquals(0)

            onNodeWithTag("action-remove:step0.then.step0").performClick()
            waitForIdle()
            onNodeWithTag("action-slot:step0.then.step0").fetchSemanticsNode()
            val wrapped =
                session.document.nodes[NodeId("n_go")]!!
                    .events
                    .getValue(EventKey("onClick"))
            val branch =
                wrapped.steps
                    .single()
                    .branches
                    .getValue(BranchName("then"))
            assertTrue(branch.steps.isEmpty())
        }

    /**
     * The argument editor, against a step whose action takes both of its arguments as rules.
     *
     * `state.set` is the case that makes the three controls distinct: `target` is a state
     * reference and cannot be typed, `value` is a value typed by that reference's declaration,
     * and neither is a `params` entry — so a pane that only read `params` would show nothing at
     * all for the one action every stateful handler needs.
     */
    @Test
    fun `the actions pane writes a step's arguments from the page's own declarations`() =
        runComposeUiTest {
            val session = session(argumentDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_go")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("actions-toggle").performClick()
            waitForIdle()

            onNodeWithTag("action-step-select:step0").performClick()
            waitForIdle()

            onNodeWithTag("action-arg:step0:target").performClick()
            waitForIdle()
            onNodeWithTag("action-arg:step0:target:state:s_count").performClick()
            waitForIdle()

            onNodeWithTag("action-arg:step0:value").performTextInput("3")
            onNodeWithTag("action-arg:step0:value").performImeAction()
            waitForIdle()

            val step =
                session.document.nodes[NodeId("n_go")]!!
                    .events
                    .getValue(EventKey("onClick"))
                    .steps
                    .single()
            assertEquals(
                PropertyValue.Computed(Expr.Ref(RefTarget.State(StateId("s_count")))),
                step.args[PropertyKey("target")],
            )
            assertEquals(PropertyValue.Const(Value.Int32(3)), step.args[PropertyKey("value")])
            val refusals = onAllNodesWithTag("action-error", useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(refusals.isEmpty(), "the pane refused the argument edit: $refusals")
        }

    /**
     * The state panel, from an empty page to a declaration the canvas could now read.
     *
     * Three edits in one test because they are one surface and one undo entry each: the panel is
     * the only place a declaration is made, the opening value is edited by the inspector's own
     * literal editor (so it commits on focus loss or the keyboard's done, not on a button), and
     * removing the declaration is one command. A fixture that started with a declaration would
     * hide the case that matters most — a page with no state at all is the state every new
     * document is in.
     */
    @Test
    fun `the state pane declares state and rewrites its opening value`() =
        runComposeUiTest {
            val session = session(stateDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_root")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("states-toggle").performClick()
            waitForIdle()
            onNodeWithTag("state-new-name").performTextInput("count")
            onNodeWithTag("state-new-initial").performTextInput("3")
            onNodeWithTag("state-add").performClick()
            waitForIdle()

            val declared =
                session.document.pages
                    .getValue(PageId("p_home"))
                    .state
                    .single()
            assertEquals("count", declared.name)
            assertEquals(Value.Int32(3), declared.initial)

            onNodeWithTag("state-initial:${declared.id}").performTextClearance()
            onNodeWithTag("state-initial:${declared.id}").performTextInput("7")
            onNodeWithTag("state-initial:${declared.id}").performImeAction()
            waitForIdle()

            assertEquals(
                Value.Int32(7),
                session.document.pages
                    .getValue(PageId("p_home"))
                    .state
                    .single()
                    .initial,
            )

            onNodeWithTag("state-remove:${declared.id}").performClick()
            waitForIdle()
            assertTrue(
                session.document.pages
                    .getValue(PageId("p_home"))
                    .state
                    .isEmpty(),
            )
        }

    /**
     * A step analysis refuses, drawn under the row it names.
     *
     * The fixture's `flow.if` declares neither the `cond` its spec requires nor the `then` branch,
     * so pass 6 reports two findings at the first step's own path, the document does not resolve,
     * and the pane draws them where the address says. The sibling branch is asserted absent
     * because a position-only bug would paint every row.
     */
    @Test
    fun `a pass-6 finding is drawn on the step its path names`() =
        runComposeUiTest {
            val session = session(findingDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_go")))

            val resolved = preview.refresh()
            assertTrue(resolved is PreviewState.Refused, "the fixture must not resolve: $resolved")

            val named =
                resolved.diagnostics
                    .filter { it.location.nodeId == NodeId("n_go") }
            assertTrue(
                named.any { it.location.path == listOf("step0") },
                "refusal must name the step: $named",
            )
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("actions-toggle").performClick()
            waitForIdle()
            onNodeWithTag("action-step:step0").fetchSemanticsNode()

            val finding = onNodeWithTag("action-step-finding:step0").fetchSemanticsNode()
            val shown =
                finding.config
                    .getOrNull(SemanticsProperties.Text)
                    .orEmpty()
                    .map { it.text }
            assertTrue(shown.any { it.isNotBlank() }, "the finding line must carry the analysis message")
            onNodeWithTag("action-step-finding:step0.then.step0").assertDoesNotExist()
        }

    /**
     * S4's acceptance on the wide arrangement: a conditional handler is built by clicking, and the
     * code pane shows the Kotlin the document now emits.
     *
     * The order is the one the panes force rather than a convenient one. A branch the document
     * does not have has no rows, so an arm cannot be filled directly: the step is written first and
     * then wrapped into the arm it will live in. The condition is the step's own argument, typed
     * into the field the spec declares, and the `else` arm stays absent because the wrap names one
     * arm and the emitter answers a missing alternative with an empty one.
     *
     * The assertion is the *generated file*, read through the pane a person reads, because that is
     * what the phase promises: the graph produces what a hand-written sequence would. The headless
     * half of the same claim — the authored document generates the same files as the written
     * sequence — is `HandlerAcceptanceTest` in `:apps:editor`.
     */
    @Test
    fun `a conditional handler built in the pane generates its Kotlin`() =
        runComposeUiTest {
            val session = session(actionsDocument())
            val preview = preview(session)
            session.select(EditorSelection.Node(NodeId("n_go")))
            setContent {
                LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
            }
            waitForIdle()

            onNodeWithTag("actions-toggle").performClick()
            waitForIdle()
            onNodeWithTag("action-slot:step0").performClick()
            waitForIdle()
            onNodeWithTag("action-choice:nav.back").performClick()
            waitForIdle()
            onNodeWithTag("action-wrap:step0").performClick()
            waitForIdle()
            onNodeWithTag("action-step-select:step0").performClick()
            waitForIdle()
            onNodeWithTag("action-arg:step0:cond").performTextInput("true")
            onNodeWithTag("action-arg:step0:cond").performImeAction()
            waitForIdle()

            val wrapper =
                session.document.nodes
                    .require(NodeId("n_go"))
                    .events
                    .getValue(EventKey("onClick"))
                    .steps
                    .single()
            assertEquals(ActionId("flow.if"), wrapper.action)
            assertEquals(PropertyValue.Const(Value.Bool(true)), wrapper.args.getValue(PropertyKey("cond")))
            assertEquals(
                listOf("nav.back"),
                wrapper.branches
                    .getValue(BranchName("then"))
                    .steps
                    .map { it.action.value },
            )
            val refusals = onAllNodesWithTag("action-error", useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue(refusals.isEmpty(), "the pane refused an edit: $refusals")

            onNodeWithTag("code-toggle").performClick()
            waitForIdle()
            val inCodePane = hasAnyAncestor(hasTestTag("code-pane"))
            val ifText = hasText("if (true)", substring = true)
            onNode(ifText and inCodePane, useUnmergedTree = true).assertExists()

            val backText = hasText("navigator.back()", substring = true)
            onNode(backText and inCodePane, useUnmergedTree = true).assertExists()
        }

    /**
     * A button whose `onClick` writes one page state, and the state it writes.
     *
     * The step starts with no arguments at all, which is the state an insert leaves it in: the
     * test fills them through the pane rather than reading values it wrote itself.
     */
    private fun argumentDocument(): UiDocument =
        buildDocument("Arguments") {
            page(
                name = "Home",
                route = "home",
                id = PageId("p_home"),
                state =
                    listOf(
                        StateDecl(
                            id = StateId("s_count"),
                            name = "count",
                            type = TypeRef.Int32,
                            initial = Value.Int32(0),
                        ),
                    ),
            ) {
                node("core.Column", id = NodeId("n_root")) {
                    val button =
                        node("m3.Button", id = NodeId("n_go")) {
                            event("onClick", ActionSequence(listOf(ActionStep(ActionId("state.set")))))
                            val label =
                                node("m3.Text", id = NodeId("n_label")) {
                                    prop("text", Value.Str("Go"))
                                }
                            slot("content", listOf(label))
                        }
                    slot("children", listOf(button))
                }
            }
        }

    /** A handler pass 6 refuses: `flow.if` with neither its argument nor its required branch. */
    private fun findingDocument(): UiDocument =
        buildDocument("Finding") {
            page(name = "Home", route = "home", id = PageId("p_home")) {
                node("core.Column", id = NodeId("n_root")) {
                    val button =
                        node("m3.Button", id = NodeId("n_go")) {
                            event("onClick", ActionSequence(listOf(ActionStep(ActionId("flow.if")))))
                            val label =
                                node("m3.Text", id = NodeId("n_label")) {
                                    prop("text", Value.Str("Go"))
                                }
                            slot("content", listOf(label))
                        }
                    slot("children", listOf(button))
                }
            }
        }

    /** A page with no state at all, which is what a new document looks like. */
    private fun stateDocument(): UiDocument =
        buildDocument("State") {
            page(name = "Home", route = "home", id = PageId("p_home")) {
                node("core.Column", id = NodeId("n_root")) {
                    val label =
                        node("m3.Text", id = NodeId("n_label")) {
                            prop("text", Value.Str("Hello"))
                        }
                    slot("children", listOf(label))
                }
            }
        }

    private fun longDocument(): UiDocument =
        buildDocument("Long") {
            page(name = "Home", route = "home", id = PageId("p_home")) {
                node("core.Column", id = NodeId("n_root")) {
                    val texts =
                        (1..TEXTS).map { index ->
                            node("m3.Text", id = NodeId("n_t$index")) {
                                prop("text", Value.Str("Item $index"))
                            }
                        }
                    slot("children", texts)
                }
            }
        }

    /**
     * A button whose `onClick` is either unbound or one `nav.back` step.
     *
     * `nav.back` because it takes no arguments and no branches: the pane's insertion and its row
     * are what this test is about, and an action that the analysis would refuse for a missing
     * argument would put a finding in the frame that the pane did not cause.
     */
    private fun actionsDocument(bound: Boolean = false): UiDocument =
        buildDocument("Actions") {
            page(name = "Home", route = "home", id = PageId("p_home")) {
                node("core.Column", id = NodeId("n_root")) {
                    val button =
                        node("m3.Button", id = NodeId("n_go")) {
                            if (bound) {
                                event("onClick", ActionSequence(listOf(ActionStep(ActionId("nav.back")))))
                            }
                            val label =
                                node("m3.Text", id = NodeId("n_label")) {
                                    prop("text", Value.Str("Go"))
                                }
                            slot("content", listOf(label))
                        }
                    slot("children", listOf(button))
                }
            }
        }

    private fun session(): EditorSession = EditorSession.open(readDocument(DEFAULT_DOCUMENT), schema)

    private fun session(document: UiDocument): EditorSession = EditorSession.open(document, schema)

    private fun preview(session: EditorSession): EditorPreview =
        EditorPreview(session, analyze = { BuiltinEngine.analyze(schema, it) })

    private companion object {
        /** Enough texts that the last one's call is well below the pane's fold. */
        const val TEXTS: Int = 60
    }
}
