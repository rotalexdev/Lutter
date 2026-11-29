package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The keyboard's half of the canvas: nudge, Escape, Enter, Tab and the batch move align uses.
 *
 * Every question here is asked of the session rather than of a composable, which is the point of
 * keeping the canvas's logic out of its view (D37) — a key handler that decided "which parent"
 * inline would only be provable on a host with a keyboard.
 */
class EditorNavigationTest {

    @Test
    fun `an arrow press moves the selection by one dp and shift by eight`() {
        assertEquals(-1f to 0f, Keyboard.delta(Direction.Left))
        assertEquals(1f to 0f, Keyboard.delta(Direction.Right))
        assertEquals(0f to -1f, Keyboard.delta(Direction.Up))
        assertEquals(0f to 1f, Keyboard.delta(Direction.Down))
        assertEquals(-8f to 0f, Keyboard.delta(Direction.Left, coarse = true))
        assertEquals(0f to 8f, Keyboard.delta(Direction.Down, coarse = true))
    }

    @Test
    fun `nudging the selection writes the offset the drag would have written`() {
        val session = session(nested())
        session.selectNodes(setOf(FIRST))

        val (dx, dy) = Keyboard.delta(Direction.Right)
        assertIs<CommandResult.Ok>(session.moveBy(setOf(FIRST), dx, dy))

        assertEquals(1f, offsetX(session, FIRST))
        session.undo()
        assertNull(offsetX(session, FIRST))
    }

    @Test
    fun `escape walks up one parent and clears at the page root`() {
        val session = session(nested())

        session.selectNodes(setOf(DEEP))
        assertTrue(session.selectParent())
        assertEquals(EditorSelection.Node(INNER), session.selection.value)

        assertTrue(session.selectParent())
        assertEquals(EditorSelection.Node(ROOT), session.selection.value)

        assertTrue(session.selectParent())
        assertEquals(EditorSelection.None, session.selection.value)
    }

    @Test
    fun `escape with nothing selected answers nothing`() {
        val session = session(nested())

        assertFalse(session.selectParent())
    }

    @Test
    fun `enter drills into the first child in slot order`() {
        val session = session(nested())

        session.selectNodes(setOf(ROOT))
        assertTrue(session.drillIn())

        // The first child, whatever it is: drilling in is one step down the tree, not a search
        // for the next container.
        assertEquals(EditorSelection.Node(FIRST), session.selection.value)
    }

    @Test
    fun `enter on a leaf answers nothing so it stays available`() {
        val session = session(nested())

        session.selectNodes(setOf(LAST))
        assertFalse(session.drillIn())
        assertEquals(EditorSelection.Node(LAST), session.selection.value)
    }

    @Test
    fun `tab walks the siblings and wraps`() {
        val session = session(nested())

        session.selectNodes(setOf(FIRST))
        assertTrue(session.selectSibling(forward = true))
        assertEquals(EditorSelection.Node(INNER), session.selection.value)

        assertTrue(session.selectSibling(forward = true))
        assertEquals(EditorSelection.Node(LAST), session.selection.value)

        assertTrue(session.selectSibling(forward = true))
        assertEquals(EditorSelection.Node(FIRST), session.selection.value)

        assertTrue(session.selectSibling(forward = false))
        assertEquals(EditorSelection.Node(LAST), session.selection.value)
    }

    @Test
    fun `tab on an only child answers nothing`() {
        val session = session(nested())

        session.selectNodes(setOf(DEEP))
        assertFalse(session.selectSibling(forward = true))
    }

    @Test
    fun `a batch move gives every node its own delta in one undo step`() {
        val session = session(nested())

        assertIs<CommandResult.Ok>(
            session.moveEach(mapOf(FIRST to (10f to 0f), LAST to (0f to 20f))),
        )

        assertEquals(10f, offsetX(session, FIRST))
        assertEquals(20f, offsetY(session, LAST))

        session.undo()

        assertNull(offsetX(session, FIRST))
        assertNull(offsetY(session, LAST))
    }

    @Test
    fun `aligning a pair through the session lands both on the same edge`() {
        val session = session(nested())
        val boxes = mapOf(
            FIRST to CanvasBox(0f, 0f, 40f, 20f),
            LAST to CanvasBox(100f, 0f, 140f, 20f),
        )

        val deltas = Alignment.deltas(listOf(FIRST, LAST), boxes, AlignAxis.Horizontal, AlignEdge.Start)
        assertIs<CommandResult.Ok>(session.moveEach(deltas))

        // The node already on the edge needs no offset, so the align writes none for it.
        assertNull(offsetX(session, FIRST))
        assertEquals(-100f, offsetX(session, LAST))
        session.undo()
        assertNull(offsetX(session, LAST))
    }

    private fun offsetX(session: EditorSession, id: NodeId): Float? =
        session.document.nodes[id]?.modifiers
            ?.firstOrNull { it.type == Placement.offset }
            ?.args
            ?.get(Placement.x)
            ?.let { (it as? PropertyValue.Const)?.value as? Value.Dp }
            ?.v

    private fun offsetY(session: EditorSession, id: NodeId): Float? =
        session.document.nodes[id]?.modifiers
            ?.firstOrNull { it.type == Placement.offset }
            ?.args
            ?.get(Placement.y)
            ?.let { (it as? PropertyValue.Const)?.value as? Value.Dp }
            ?.v

    /**
     * A root panel with three children, one of which is itself a panel holding a label.
     *
     * Three children and a nested container, because that is the smallest document in which Tab
     * has somewhere to walk, Escape has somewhere to climb and Enter has something to drill into.
     */
    private fun nested(): UiDocument {
        val table: NodeTable = NodeTable.EMPTY
            .with(Node(id = ROOT, type = PANEL, slots = mapOf(CHILDREN to listOf(FIRST, INNER, LAST))))
            .with(Node(id = FIRST, type = LABEL, props = mapOf(TEXT to HELLO)))
            .with(Node(id = INNER, type = PANEL, slots = mapOf(CHILDREN to listOf(DEEP))))
            .with(Node(id = DEEP, type = LABEL, props = mapOf(TEXT to HELLO)))
            .with(Node(id = LAST, type = LABEL, props = mapOf(TEXT to HELLO)))
        return UiDocument(
            meta = DocumentMeta("Navigation"),
            app = AppSpec("com.example.navigation", HOME),
            pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
            components = emptyMap(),
            nodes = table,
        )
    }

    private companion object {
        val FIRST: NodeId = NodeId("n_first")
        val INNER: NodeId = NodeId("n_inner")
        val DEEP: NodeId = NodeId("n_deep")
        val LAST: NodeId = NodeId("n_last")
    }
}
