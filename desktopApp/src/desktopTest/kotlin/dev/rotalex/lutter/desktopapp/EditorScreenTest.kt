package dev.rotalex.lutter.desktopapp

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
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
    fun `the three panes are on screen and the canvas renders the document`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        onNodeWithTag("palette").fetchSemanticsNode()
        onNodeWithTag("canvas").fetchSemanticsNode()
        onNodeWithTag("inspector").fetchSemanticsNode()

        // The canvas is the document: the starter's own heading, which no pane label shares, so
        // finding it proves the JSON was lowered and drawn rather than that a tag exists.
        onNode(hasText("Lutter")).fetchSemanticsNode()
    }

    @Test
    fun `the window class switch previews the compact arrangement without resizing`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        // The desk starts expanded: three panes, and no floating button because the palette is
        // already a column.
        onNodeWithTag("palette").fetchSemanticsNode()
        onAllNodesWithTag("palette-open").assertCountEquals(0)

        onNodeWithTag("more-options").performClick()
        onNodeWithTag("window-class-compact").performClick()
        waitForIdle()

        // Compact is the phone's arrangement reached at a desk's width: the palette column is
        // gone and the button that opens it as a sheet is there instead.
        onAllNodesWithTag("palette").assertCountEquals(0)
        onNodeWithTag("palette-open").fetchSemanticsNode()

        onNodeWithTag("more-options").performClick()
        onNodeWithTag("window-class-expanded").performClick()
        waitForIdle()

        onNodeWithTag("palette").fetchSemanticsNode()
        onAllNodesWithTag("palette-open").assertCountEquals(0)
    }

    @Test
    fun `the medium arrangement keeps the inspector beside the canvas`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        onNodeWithTag("more-options").performClick()
        onNodeWithTag("window-class-medium").performClick()
        waitForIdle()

        // A second pane and not a third: the properties stay beside the node they describe, and
        // the palette is what the button opens.
        onNodeWithTag("canvas").fetchSemanticsNode()
        onNodeWithTag("inspector").fetchSemanticsNode()
        onAllNodesWithTag("palette").assertCountEquals(0)
        onNodeWithTag("palette-open").fetchSemanticsNode()
    }

    @Test
    fun `a palette click inserts through the session`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        val before = session.document.nodes.size
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        onNodeWithTag("palette:m3.Text").performClick()
        waitForIdle()

        assertEquals(before + 1, session.document.nodes.size)
    }

    @Test
    fun `the app bar's undo takes the insert back`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        val before = session.document.nodes.size
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        onNodeWithTag("palette:m3.Text").performClick()
        waitForIdle()
        assertEquals(before + 1, session.document.nodes.size)

        // The button, not the session: a frame that drew an undo that did nothing would pass a
        // session-level test and fail the person.
        onNodeWithContentDescription("Undo").performClick()
        waitForIdle()

        assertEquals(before, session.document.nodes.size)
    }

    @Test
    fun `the inspector applies an edited expression to the selected node`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        val document: UiDocument = session.document
        val node: NodeId = document.nodes.ids().first {
            document.nodes.require(it).type.value == "m3.Text"
        }
        val text = PropertyKey("text")
        val original = document.nodes.require(node).props[text]
        session.select(EditorSelection.Node(node))
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }

        onNodeWithTag("inspector:text").performTextClearance()
        onNodeWithTag("inspector:text").performTextInput("\"Edited\"")
        // The field commits on the keyboard's Done, which is one of the two ways out of it; the
        // other is losing focus, and neither is a per-row button any more.
        onNodeWithTag("inspector:text").performImeAction()
        waitForIdle()

        val edited = session.document.nodes.require(node).props[text]
        assertNotEquals(original, edited)
        assertEquals(PropertyValue.Const(Value.Str("Edited")), edited)
        // The canvas is still the same document, lowered: the edit resolved.
        assertTrue(preview.state.value is PreviewState.Rendered)
    }

    @Test
    fun `the arrow keys nudge the selected node`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        val document: UiDocument = session.document
        val node: NodeId = document.nodes.ids().first {
            document.nodes.require(it).type.value == "m3.Text"
        }
        session.select(EditorSelection.Node(node))
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }
        waitForIdle()

        onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        waitForIdle()

        // The host's half of the keyboard: the arithmetic is proven in `:app:editor`, and what
        // this proves is that the canvas took the key and the document changed.
        val placed = session.document.nodes.require(node).modifiers
            .firstOrNull { it.type.value == "layout.offset" }
        assertTrue(placed != null, "the canvas did not take the arrow key")
    }

    @Test
    fun `the command palette runs what its shortcut would have run`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        val document: UiDocument = session.document
        val node: NodeId = document.nodes.ids().first {
            document.nodes.require(it).type.value == "m3.Text"
        }
        session.select(EditorSelection.Node(node))
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }
        waitForIdle()

        // The modifier key is chrome, not a command: it opens the list over the canvas that holds
        // the focus, which is why the shell watches the press in preview.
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

        // The same document change the arrow key makes, from the same registry entry: a palette
        // that ran a second implementation of the command would drift from the keyboard.
        val placed = session.document.nodes.require(node).modifiers
            .firstOrNull { it.type.value == "layout.offset" }
        assertTrue(placed != null, "the palette did not run the command")
        onAllNodesWithTag("command-palette").assertCountEquals(0)
    }

    @Test
    fun `the bar opens the palette and it explains a command that cannot run`() = runComposeUiTest {
        val session = session()
        val preview = preview(session)
        setContent {
            LutterTheme { EditorShell(session, preview, BuiltinEngine.runtime(schema), save = null) }
        }
        waitForIdle()

        // A phone has no modifier key, so the bar's button is the only way in there — and it is
        // the way in here, which is what makes this test the button's.
        onNodeWithTag("commands-open").performClick()
        waitForIdle()
        onNodeWithTag("command-palette").fetchSemanticsNode()

        // Nothing has happened yet, so undo cannot run; the entry stays listed with its reason,
        // because a list that hid it would teach nothing about the state it waits for.
        // The row is clickable, so its semantics merge and the reason is only in the unmerged
        // tree — the same tree a screen reader walks for the sentence it reads out.
        onNodeWithTag("command-palette-reason:edit.undo", useUnmergedTree = true)
            .fetchSemanticsNode()
    }

    private fun session(): EditorSession =
        EditorSession.open(readDocument(DEFAULT_DOCUMENT), schema)

    private fun preview(session: EditorSession): EditorPreview =
        EditorPreview(session, analyze = { BuiltinEngine.analyze(schema, it) })
}
