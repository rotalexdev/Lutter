package dev.rotalex.lutter.androidapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.LooperMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The narrow arrangement, on a host JVM.
 *
 * Robolectric boots an Android runtime for the unit runner, so this runs on the same `check`
 * task as every other module's tests — no device, no emulator, no second CI job. The frame is
 * the same `EditorShell` `:desktopApp` asserts; what is new here is which arrangement it picks
 * at a phone's width, and the sheets a phone needs because it has no room for a second pane.
 *
 * The runtime is pinned in `src/test/resources/robolectric.properties` (35, as NowInAndroid does):
 * this module targets 37, Robolectric ships up to 36, and 36's `ApplicationSharedMemory` reaches
 * into `FileDescriptor` internals that a JDK 21 runtime refuses without `--add-opens`.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AndroidEditorScreenTest {

    // Phase 26 warning census: the v1 factories are deprecated for the v2 pair, whose
    // `StandardTestDispatcher` changes idle-sync semantics these activity tests lean on.
    // Suppressed narrowly here rather than migrated blind; `RuntimeSemanticsTest` already
    // runs the v2 rule, so the migration path is proven in this repo when it is audited.
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val schema = BuiltinEngine.schema()

    @Test
    fun the_command_palette_opens_from_the_bar_and_fills_the_phone() {
        val session = session()
        val preview = preview(session)
        compose.setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        compose.onNodeWithTag("commands-open").performClick()
        compose.waitForIdle()

        // Full width of a 320dp phone: the panel's own ceiling is 560dp, so the padding is what
        // decides the width here, and a list that overflowed the window would not be reachable.
        compose.onNodeWithTag("command-palette").assertWidthIsEqualTo(320.dp)
        compose.onNodeWithTag("command-palette-query").performTextInput("delete")
        compose.waitForIdle()
        compose.onNodeWithTag("command-palette:node.delete").fetchSemanticsNode()
    }

    @Test
    fun the_canvas_fills_the_window_and_the_panes_arrive_as_sheets() {
        val session = session()
        compose.setContent {
            LutterTheme { EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null) }
        }

        // One pane at a time: the canvas gets the window, and the palette and the inspector are
        // behind the button and the selection's actions rather than stacked above and below it.
        compose.onNodeWithTag("canvas").assertExists()
        compose.onNodeWithTag("palette-open").assertExists()
        compose.onNodeWithTag("palette").assertDoesNotExist()
        compose.onNodeWithTag("inspector").assertDoesNotExist()
        // A line only the document has: a host that composes an empty box fails here.
        compose.onNode(hasText("Continue")).assertExists()
    }

    @Test
    fun the_palette_sheet_inserts_through_the_session() {
        val session = session()
        val before = session.document.nodes.size
        compose.setContent {
            LutterTheme { EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null) }
        }

        compose.onNodeWithTag("palette-open").performClick()
        compose.waitForIdle()

        // The sheet first, then the list inside it: a frame whose button opened nothing fails
        // here, with the sentence the person would have read on screen.
        compose.onNodeWithText("Add component").assertExists()
        // The list is a fixed 360dp, so a row past the fold is not composed
        // until it is scrolled to — the same gesture a user makes, and the reason the tag is
        // asserted after the scroll rather than assumed.
        compose.onNodeWithTag("palette").performScrollToNode(hasTestTag("palette:m3.Text"))
        compose.onNodeWithTag("palette:m3.Text").performClick()
        compose.waitForIdle()

        assertEquals(before + 1, session.document.nodes.size)
    }

    @Test
    fun the_inspector_sheet_applies_an_edited_expression() {
        val session = session()
        val editorPreview = preview(session)
        val node: NodeId = session.document.nodes.ids().first {
            session.document.nodes.require(it).type.value == "m3.Text"
        }
        val text = PropertyKey("text")
        val original = session.document.nodes.require(node).props[text]
        session.select(EditorSelection.Node(node))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }

        // The selection dock is the only way to the inspector at this width, so the click on it
        // is part of what this test asserts: a dock that drew nothing would fail the next line.
        compose.onNodeWithTag("selection-actions").assertExists()
        compose.onNodeWithText("Properties").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("inspector:text").performTextClearance()
        compose.onNodeWithTag("inspector:text").performTextInput("\"Edited\"")
        // The field commits on the keyboard's Done, which is one of the two ways out of it; the
        // other is losing focus, and neither is a per-row button any more.
        compose.onNodeWithTag("inspector:text").performImeAction()
        compose.waitForIdle()

        val edited = session.document.nodes.require(node).props[text]
        assertNotEquals(original, edited)
        assertEquals(PropertyValue.Const(Value.Str("Edited")), edited)
        // The preview the composition follows, not a second one: a fresh `EditorPreview` would be
        // `Empty` and the assertion would prove nothing.
        assertTrue(editorPreview.state.value is PreviewState.Rendered)
    }

    /**
     * Editing a value and then leaving the sheet keeps the edit and the composition.
     *
     * This is the sequence that closed the app on a phone: a field with the keyboard up, and a
     * sheet removed from the composition in the same frame the selection cleared. The assertion
     * is not "the sheet is gone" — that was true of the broken build too — but that the typed
     * text survives the sheet and the canvas is still there to receive the next tap.
     */
    @Test
    fun leaving_the_sheet_commits_the_draft_and_keeps_the_frame() {
        val session = session()
        val editorPreview = preview(session)
        val node = NodeId("n_title")
        val text = PropertyKey("text")
        session.select(EditorSelection.Node(node))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }

        compose.onNodeWithText("Properties").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("inspector:text").performTextClearance()
        compose.onNodeWithTag("inspector:text").performTextInput("\"Outside\"")
        compose.waitForIdle()

        // Nothing pressed Done: the draft is live inside the field when the selection goes away,
        // which is what tapping the page's margin does.
        session.select(EditorSelection.None)
        compose.waitForIdle()

        assertEquals(PropertyValue.Const(Value.Str("Outside")), session.document.nodes.require(node).props[text])
        compose.onNodeWithTag("inspector").assertDoesNotExist()
        // Still one frame, still drawing: the sheet left instead of taking the screen with it.
        compose.onNodeWithTag("canvas").assertExists()
        assertEquals(EditorSelection.None, session.selection.value)
    }

    @Test
    fun the_selection_dock_deletes_the_selected_node() {
        val session = session()
        val node = NodeId("n_title")
        session.select(EditorSelection.Node(node))
        compose.setContent {
            LutterTheme { EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null) }
        }

        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()

        assertNull(session.document.nodes[node])
        // Removal reconciles the selection, so the dock goes with the node it was acting on.
        compose.onNodeWithTag("selection-actions").assertDoesNotExist()
        // And the grips go with the ring they were drawn on.
        compose.onNodeWithTag("canvas-handle-top-left").assertDoesNotExist()
    }

    /**
     * The repository's own fixture, inline.
     *
     * Not read from assets: the point of this test is the arrangement, and a document that
     * arrives through the asset pipeline would make a packaging change look like a layout bug.
     * The document is the same one `fixtures-navigating/button_navigate.json` holds.
     */
    @Test
    fun a_click_on_the_preview_selects_the_node_under_the_finger() {
        val session = session()
        // Start from nothing selected, so the assertion is about the click rather than about what
        // `open` restored.
        session.select(EditorSelection.None)
        compose.setContent {
            LutterTheme { EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null) }
        }

        // The overlay sits above the preview and owns the pointer, so this click selects the text
        // instead of doing nothing to it. Clicking the node's own centre is the honest gesture: a
        // fixed offset would be a statement about the fixture's padding, not about the hit test.
        compose.onNode(hasText("Welcome")).performTouchInput { click(center) }

        compose.waitForIdle()
        assertEquals(EditorSelection.Node(NodeId("n_title")), session.selection.value)
        compose.onNodeWithTag("canvas-selection").assertExists()
        compose.onNodeWithTag("selection-actions").assertExists()
        // A selected node offers the grips a resize starts from, and the ring alone would not.
        compose.onNodeWithTag("canvas-handle-top-left").assertExists()
        compose.onNodeWithTag("canvas-handle-bottom-right").assertExists()
    }

    @Test
    fun a_multi_selection_draws_a_ring_per_node_and_no_grips() {
        val session = session()
        session.selectNodes(linkedSetOf(NodeId("n_title"), NodeId("n_btn")))
        compose.setContent {
            LutterTheme { EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null) }
        }

        compose.waitForIdle()
        // Two nodes, two rings: a selection of two that drew one ring would be lying about what
        // a group move is about to touch.
        assertEquals(2, compose.onAllNodesWithTag("canvas-selection").fetchSemanticsNodes().size)
        // And no grips: eight handles around two boxes have no single size to resize.
        compose.onNodeWithTag("canvas-handle-top-left").assertDoesNotExist()
    }

    @Test
    fun the_code_pane_opens_from_the_bar_and_scrolls_to_the_selection() {
        val session = session(longDocument())
        val editorPreview = preview(session)
        session.select(EditorSelection.Node(NodeId("n_t60")))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }
        compose.waitForIdle()

        // A phone has no second column, so the pane arrives the way the inspector does: a sheet
        // over the canvas, opened by the same bar button a desk sees.
        compose.onNodeWithTag("code-toggle").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("code-pane").assertExists()

        // The selected node is the last of sixty, so this call is only on screen because the pane
        // scrolled to it: a pane that started at the top would fail here.
        compose.onNode(
            hasText("\"Item 60\"", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }


    @Test
    fun the_actions_sheet_opens_from_the_bar_and_edits_the_handler() {
        val session = session(actionsDocument())
        val editorPreview = preview(session)
        session.select(EditorSelection.Node(NodeId("n_go")))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }
        compose.waitForIdle()

        // A phone has no second column either, so the actions arrive the way the inspector and the
        // code do: a sheet over the canvas, opened by the same bar button a desk sees.
        compose.onNodeWithTag("actions-toggle").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("actions-pane").assertExists()
        compose.onNodeWithTag("action-slot:step0").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("action-choice:nav.back").performClick()
        compose.waitForIdle()

        // The sheet stays open after the edit, showing what it did: the step's row and the new
        // trailing insertion point are both in the document the pane reads.
        compose.onNodeWithTag("action-step:step0").assertExists()
        compose.onNodeWithTag("action-slot:step1").assertExists()
        val handler = session.document.nodes[NodeId("n_go")]!!.events.getValue(EventKey("onClick"))
        assertEquals("nav.back", handler.steps.single().action.value)
    }

    /**
     * A selected step's arguments are on the sheet, and they are the document's own.
     *
     * The assertion is the *fields* rather than a write: the desktop case covers the write, and
     * what a phone adds is that the pane's new section is reachable inside the sheet — scrolled to,
     * because the sheet is a fixed-height column and a field past the fold is not composed.
     */
    @Test
    fun the_actions_sheet_shows_a_selected_steps_arguments() {
        val session = session(argumentDocument())
        val editorPreview = preview(session)
        session.select(EditorSelection.Node(NodeId("n_go")))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("actions-toggle").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("action-step-select:step0").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("actions-pane").performScrollToNode(hasTestTag("action-arg:step0:target"))
        compose.onNodeWithTag("action-arg:step0:target").assertExists()
        compose.onNodeWithTag("action-arg:step0:value").assertExists()
    }

    /**
     * The state sheet shows the page's declaration and the form that makes another.
     *
     * Asserted by existence rather than by a write for the desktop case's reason: the write is
     * covered there, and what only a phone can say is that the fourth answer fits a 320dp sheet —
     * the row, its opening-value field and the add form are all inside a fixed-height column, so
     * each is scrolled to before it is asserted.
     */
    @Test
    fun the_state_sheet_shows_the_pages_declaration_and_the_add_form() {
        val session = session(stateDocument())
        val editorPreview = preview(session)
        session.select(EditorSelection.Node(NodeId("n_root")))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("states-toggle").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("states-pane").performScrollToNode(hasTestTag("state-row:s_count"))
        compose.onNodeWithTag("state-row:s_count").assertExists()
        compose.onNodeWithTag("state-initial:s_count").assertExists()
        compose.onNodeWithTag("state-new-name").assertExists()
    }

    /**
     * S4's acceptance on the phone: the same conditional, built in the sheet, generates its Kotlin.
     *
     * The edits are the desktop case's, in the same order — a step, wrapped into the arm it will
     * live in, then its condition typed — because what a phone adds is not a different workflow but
     * that the workflow fits a 320dp sheet. The code sheet is opened afterwards, the way a person
     * checks what they just built, and it shows the generator's own output rather than a summary.
     */
    @Test
    fun the_actions_sheet_builds_a_conditional_that_generates_its_kotlin() {
        val session = session(actionsDocument())
        val editorPreview = preview(session)
        session.select(EditorSelection.Node(NodeId("n_go")))
        compose.setContent {
            LutterTheme { EditorShell(session, editorPreview, BuiltinEngine.runtime(schema), save = null) }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("actions-toggle").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("action-slot:step0").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("action-choice:nav.back").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("action-wrap:step0").performClick()
        compose.waitForIdle()

        // The condition is below the arm's rows inside a fixed-height sheet, so the field is
        // scrolled to before it is typed into.
        compose.onNodeWithTag("action-step-select:step0").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("actions-pane").performScrollToNode(hasTestTag("action-arg:step0:cond"))
        compose.onNodeWithTag("action-arg:step0:cond").performTextInput("true")
        compose.onNodeWithTag("action-arg:step0:cond").performImeAction()
        compose.waitForIdle()

        val wrapper = session.document.nodes.require(NodeId("n_go"))
            .events.getValue(EventKey("onClick")).steps.single()
        assertEquals("flow.if", wrapper.action.value)
        assertEquals(PropertyValue.Const(Value.Bool(true)), wrapper.args.getValue(PropertyKey("cond")))
        assertEquals(
            listOf("nav.back"),
            wrapper.branches.getValue(BranchName("then")).steps.map { it.action.value },
        )

        compose.onNodeWithTag("code-toggle").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("code-pane").assertExists()
        compose.onNode(
            hasText("if (true)", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
            useUnmergedTree = true,
        ).assertExists()
        compose.onNode(
            hasText("navigator.back()", substring = true) and hasAnyAncestor(hasTestTag("code-pane")),
            useUnmergedTree = true,
        ).assertExists()
    }

    /**
     * A button whose `onClick` writes one page state, with the state it writes.
     *
     * `state.set` because its two arguments are rules rather than parameters: a sheet that only
     * read `params` would show nothing for it, and this test would pass over an empty pane.
     */
    /** A page declaring one held `Int32`, which is the row the sheet has to show. */
    private fun stateDocument(): UiDocument = buildDocument("State") {
        page(
            name = "Home",
            route = "home",
            id = PageId("p_home"),
            state = listOf(
                StateDecl(id = StateId("s_count"), name = "count", type = TypeRef.Int32, initial = Value.Int32(0)),
            ),
        ) {
            node("core.Column", id = NodeId("n_root")) {
                val label = node("m3.Text", id = NodeId("n_label")) {
                    prop("text", Value.Str("Hello"))
                }
                slot("children", listOf(label))
            }
        }
    }

    private fun argumentDocument(): UiDocument = buildDocument("Arguments") {
        page(
            name = "Home",
            route = "home",
            id = PageId("p_home"),
            state = listOf(
                StateDecl(id = StateId("s_count"), name = "count", type = TypeRef.Int32, initial = Value.Int32(0)),
            ),
        ) {
            node("core.Column", id = NodeId("n_root")) {
                val button = node("m3.Button", id = NodeId("n_go")) {
                    event("onClick", ActionSequence(listOf(ActionStep(ActionId("state.set")))))
                    val label = node("m3.Text", id = NodeId("n_label")) {
                        prop("text", Value.Str("Go"))
                    }
                    slot("content", listOf(label))
                }
                slot("children", listOf(button))
            }
        }
    }

    /**
     * A button whose `onClick` is unbound, so the sheet's first row is the insertion point.
     *
     * `nav.back` is what the test inserts because it takes no arguments and no branches; an
     * action the analysis would refuse for a missing argument would put a finding in the frame
     * that the pane did not cause.
     */
    private fun actionsDocument(): UiDocument = buildDocument("Actions") {
        page(name = "Home", route = "home", id = PageId("p_home")) {
            node("core.Column", id = NodeId("n_root")) {
                val button = node("m3.Button", id = NodeId("n_go")) {
                    val label = node("m3.Text", id = NodeId("n_label")) {
                        prop("text", Value.Str("Go"))
                    }
                    slot("content", listOf(label))
                }
                slot("children", listOf(button))
            }
        }
    }

    /**
     * A page of sixty texts, so the last one's call sits well below the pane's fold.
     *
     * Explicit ids rather than minted ones: the test names the node it selects instead of relying
     * on the order a generator happens to number them in.
     */
    private fun longDocument(): UiDocument = buildDocument("Long") {
        page(name = "Home", route = "home", id = PageId("p_home")) {
            node("core.Column", id = NodeId("n_root")) {
                val texts = (1..60).map { index ->
                    node("m3.Text", id = NodeId("n_t$index")) {
                        prop("text", Value.Str("Item $index"))
                    }
                }
                slot("children", texts)
            }
        }
    }

    private fun session(): EditorSession {
        val document = JsonDocumentCodec.decode(DOCUMENT.encodeToByteArray()).document
        return EditorSession.open(document, schema)
    }

    private fun session(document: UiDocument): EditorSession =
        EditorSession.open(document, schema)

    private fun preview(session: EditorSession): EditorPreview =
        EditorPreview(session, analyze = { BuiltinEngine.analyze(schema, it) })

    private companion object {
        const val DOCUMENT: String = """
        {
          "format": "lutter.ui-document",
          "formatVersion": 1,
          "schemaVersion": 1,
          "payload": {
            "app": {"packageName": "com.example.conformance", "startPage": "p_home"},
            "components": {},
            "meta": {"name": "ButtonNavigate"},
            "nodes": {
              "n_btn": {
                "id": "n_btn",
                "slots": {"content": ["n_btn_label"]},
                "type": "m3.Button"
              },
              "n_btn_label": {
                "id": "n_btn_label",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Continue"}}},
                "type": "m3.Text"
              },
              "n_profile_text": {
                "id": "n_profile_text",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Profile"}}},
                "type": "m3.Text"
              },
              "n_root": {
                "id": "n_root",
                "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                "slots": {"children": ["n_title", "n_btn"]},
                "type": "core.Column"
              },
              "n_title": {
                "id": "n_title",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Welcome"}}},
                "type": "m3.Text"
              }
            },
            "pages": {
              "p_home": {"id": "p_home", "name": "Home", "root": "n_root", "route": "home"},
              "p_profile": {"id": "p_profile", "name": "Profile", "root": "n_profile_text", "route": "profile"}
            }
          }
        }
        """
    }
}
