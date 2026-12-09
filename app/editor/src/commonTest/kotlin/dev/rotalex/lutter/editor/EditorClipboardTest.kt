package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.SlotName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Phase 27 S1: copy, cut and paste through the platform-shaped clipboard, exercised through
 * the session and the command registry — the pipeline a key press actually takes — rather
 * than through document fixtures alone.
 */
class EditorClipboardTest {

    private fun labelText(session: EditorSession, id: NodeId): String? =
        (session.document.nodes[id]?.props?.get(TEXT) as? dev.rotalex.lutter.model.expr.PropertyValue.Const)
            ?.value?.let { (it as? dev.rotalex.lutter.model.value.Value.Str)?.v }

    @Test
    fun `copy then paste duplicates the subtree with fresh ids`() {
        val session = session()
        val clipboard = MemoryEditorClipboard()

        session.selectNodes(setOf(LEAF))
        assertTrue(session.copySelection(clipboard), "a selected node copies")
        val result = session.paste(clipboard)

        assertTrue(result is CommandResult.Ok, "paste landed: $result")
        val pasted = (session.selection.value as EditorSelection.Node).id
        assertNotEquals(LEAF, pasted, "the copy carries a fresh id")
        assertEquals("Hello", labelText(session, pasted))
        assertEquals(
            listOf(LEAF, pasted),
            session.document.nodes[ROOT]?.slots?.get(CHILDREN),
            "the paste lands after the copied node, in its slot",
        )
    }

    @Test
    fun `a subtree crosses between two sessions through one clipboard`() {
        val source = session()
        val target = session()
        val clipboard = MemoryEditorClipboard()

        source.selectNodes(setOf(LEAF))
        assertTrue(source.copySelection(clipboard))
        val result = target.paste(clipboard)

        assertTrue(result is CommandResult.Ok, "paste landed in the other session: $result")
        val pasted = (target.selection.value as EditorSelection.Node).id
        assertNotEquals(LEAF, pasted)
        assertEquals("Hello", labelText(target, pasted))
        // The source document is untouched by a paste into another session.
        assertEquals(listOf(LEAF), source.document.nodes[ROOT]?.slots?.get(CHILDREN))
        assertEquals(
            listOf(LEAF, pasted).sortedBy { it.value },
            target.document.nodes[ROOT]?.slots?.get(CHILDREN)?.sortedBy { it.value },
        )
    }

    @Test
    fun `cut copies and removes as one step, paste restores it elsewhere`() {
        val session = session()
        val clipboard = MemoryEditorClipboard()

        session.selectNodes(setOf(LEAF))
        val cut = session.cutSelection(clipboard)
        assertTrue(cut is CommandResult.Ok, "cut landed: $cut")
        assertEquals(emptyList<NodeId>(), session.document.nodes[ROOT]?.slots?.get(CHILDREN))
        assertTrue(EditorClipboardPayload.decode(clipboard.readText()) != null, "cut left a payload")

        val pasted = session.paste(clipboard)
        assertTrue(pasted is CommandResult.Ok, "paste after cut landed: $pasted")
        val restored = (session.selection.value as EditorSelection.Node).id
        assertEquals("Hello", labelText(session, restored))
    }

    @Test
    fun `foreign clipboard text pastes as a refusal, not a guess`() {
        val session = session()
        val clipboard = MemoryEditorClipboard()
        clipboard.writeText("https://example.com/some copied link")

        val result = session.paste(clipboard)

        assertTrue(result is CommandResult.Rejected, "foreign text is refused: $result")
        assertEquals(
            dev.rotalex.lutter.editing.command.EditCodes.EmptySubtree,
            (result as CommandResult.Rejected).reasons.single().code,
        )
        assertEquals(listOf(LEAF), session.document.nodes[ROOT]?.slots?.get(CHILDREN))
    }

    @Test
    fun `copy with nothing selected writes nothing`() {
        val session = session()
        val clipboard = MemoryEditorClipboard()
        clipboard.writeText("previous contents")

        assertFalse(session.copySelection(clipboard))
        assertEquals("previous contents", clipboard.readText())
    }

    @Test
    fun `the registry copies and pastes through the session`() {
        val session = session()
        val clipboard = MemoryEditorClipboard()
        val state = EditorCommandState(session, clipboard = clipboard)

        assertTrue(!CommandRegistry.enabled("edit.copy", state), "copy needs a selection")
        assertTrue(!CommandRegistry.enabled("edit.paste", state), "paste needs a payload")

        session.selectNodes(setOf(LEAF))
        assertTrue(CommandRegistry.enabled("edit.copy", state))
        assertTrue(CommandRegistry.run("edit.copy", state))

        val afterCopy = EditorCommandState(session, clipboard = clipboard)
        assertTrue(CommandRegistry.enabled("edit.paste", afterCopy))
        assertTrue(CommandRegistry.run("edit.paste", afterCopy))

        val pasted = (session.selection.value as EditorSelection.Node).id
        assertNotEquals(LEAF, pasted)
        assertEquals("Hello", labelText(session, pasted))
    }

    @Test
    fun `payload round-trips a subtree and refuses unclosed rows`() {
        val session = session()
        val leaf: Node = checkNotNull(session.document.nodes[LEAF])

        val decoded = EditorClipboardPayload.decode(
            EditorClipboardPayload.encode(dev.rotalex.lutter.editing.template.NodeTemplate(listOf(leaf))),
        )
        assertEquals(listOf(leaf), decoded?.nodes)

        val dangling = leaf.copy(slots = mapOf(SlotName("children") to listOf(NodeId("n_ghost"))))
        val refused = EditorClipboardPayload.decode(
            EditorClipboardPayload.encode(dev.rotalex.lutter.editing.template.NodeTemplate(listOf(dangling))),
        )
        assertEquals(null, refused, "rows naming nodes outside the payload do not decode")
    }
}
