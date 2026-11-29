package dev.rotalex.lutter.editor

import androidx.compose.ui.input.key.Key
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The registry's own contract: what a command must have, and that its two surfaces cannot drift.
 *
 * These assertions are the phase's promise made checkable. "Adding a command without a shortcut, a
 * title or a palette entry fails a test" is only true if a test walks the registry and says so, and
 * "the palette and the shortcut do the same thing" is only true if both go through one object —
 * which is what the parity cases below pin, so a future palette that grew its own lambdas fails
 * here instead of shipping a second implementation of every command.
 */
class CommandRegistryTest {

    @Test
    fun `every command has an id, a title, a shortcut and a reason`() {
        val commands: List<EditorCommand> = CommandRegistry.all
        assertTrue(commands.size >= 20, "the registry shrank to ${commands.size} commands")

        for (command in commands) {
            assertTrue(command.id.isNotBlank(), "a command has no id")
            assertTrue(command.title.isNotBlank(), "${command.id} has no title")
            assertTrue(command.shortcuts.isNotEmpty(), "${command.id} has no shortcut")
            assertTrue(command.reason(emptyState()).isNotBlank(), "${command.id} has no reason")
        }
    }

    @Test
    fun `ids are unique`() {
        val ids: List<String> = CommandRegistry.all.map { it.id }

        assertEquals(ids.size, ids.toSet().size, "a duplicate id would make byId ambiguous")
    }

    @Test
    fun `no shortcut is bound twice`() {
        val bound: MutableMap<String, String> = mutableMapOf()
        for (command in CommandRegistry.all) {
            for (shortcut in command.shortcuts) {
                val key: String = shortcut.label
                val previous: String? = bound.put(key, command.id)
                assertNull(previous, "$key is bound to $previous and ${command.id}")
            }
        }
    }

    @Test
    fun `the binding table is exactly the shortcut list`() {
        for (command in CommandRegistry.all) {
            for (shortcut in command.shortcuts) {
                val found: EditorCommand? = CommandRegistry.binding(
                    key = shortcut.key,
                    shift = shortcut.shift,
                    alt = shortcut.alt,
                    ctrl = shortcut.ctrl,
                    meta = shortcut.meta,
                )
                assertEquals(command.id, found?.id, "${shortcut.label} does not reach ${command.id}")
            }
        }
    }

    @Test
    fun `a press with the wrong modifiers belongs to no command`() {
        assertNull(CommandRegistry.binding(Key.A))
        assertNull(CommandRegistry.binding(Key.Z, ctrl = false, meta = false))
        assertNull(CommandRegistry.binding(Key.Z, shift = true, ctrl = false, meta = false))
        // Alt+Shift+Left is distribute-horizontal, so the unbound press has to be a third
        // combination: no command binds a control arrow.
        assertNull(CommandRegistry.binding(Key.DirectionLeft, ctrl = true))
    }

    @Test
    fun `every command is in the palette's default list`() {
        val listed: List<String> = CommandRegistry.search("").map { it.id }

        assertEquals(CommandRegistry.all.map { it.id }, listed)
    }

    @Test
    fun `a substring match outranks a subsequence one`() {
        val nudges: List<EditorCommand> = CommandRegistry.search("nudge")

        assertTrue(nudges.size >= 8, "searching for nudge found ${nudges.size}")
        assertTrue(
            nudges.take(8).all { it.title.contains("Nudge") },
            "the eight nudges did not come first: ${nudges.map { it.title }}",
        )
    }

    @Test
    fun `a query nothing matches answers nothing`() {
        assertTrue(CommandRegistry.search("zzzzz").isEmpty())
    }

    @Test
    fun `undo is disabled on a fresh session and enabled after an edit`() {
        val session = session()

        assertTrue(!CommandRegistry.enabled("edit.undo", EditorCommandState(session)))
        assertTrue(CommandRegistry.byId("edit.undo")!!.reason(EditorCommandState(session)).isNotBlank())

        session.selectNodes(setOf(LEAF))
        CommandRegistry.run("nudge.right", EditorCommandState(session))

        assertTrue(CommandRegistry.enabled("edit.undo", EditorCommandState(session)))
    }

    @Test
    fun `a command that needs a selection is disabled without one`() {
        val session = session()

        for (id in listOf("node.delete", "node.duplicate", "nudge.left", "select.parent")) {
            assertTrue(!CommandRegistry.enabled(id, EditorCommandState(session)), "$id ran with nothing selected")
        }

        session.selectNodes(setOf(LEAF))

        for (id in listOf("node.delete", "node.duplicate", "nudge.left", "select.parent")) {
            assertTrue(CommandRegistry.enabled(id, EditorCommandState(session)), "$id stayed disabled with a selection")
        }
    }

    @Test
    fun `align needs two measured nodes and distribute needs three`() {
        val session = session()
        session.selectNodes(setOf(ROOT, LEAF))
        val two = EditorCommandState(
            session = session,
            boxes = mapOf(LEAF to CanvasBox(0f, 0f, 40f, 20f), ROOT to CanvasBox(100f, 0f, 200f, 20f)),
        )

        assertTrue(CommandRegistry.enabled("align.left", two))
        assertTrue(!CommandRegistry.enabled("distribute.horizontal", two))
        assertTrue(CommandRegistry.byId("distribute.horizontal")!!.reason(two).isNotBlank())

        val one = EditorCommandState(session, boxes = mapOf(LEAF to CanvasBox(0f, 0f, 40f, 20f)))
        assertTrue(!CommandRegistry.enabled("align.left", one))
    }

    @Test
    fun `the palette entry and the shortcut produce the identical document`() {
        val byPalette = session()
        val byShortcut = session()
        for (session in listOf(byPalette, byShortcut)) session.selectNodes(setOf(LEAF))

        val entry: EditorCommand = CommandRegistry.search("Nudge right").first()
        assertEquals("Nudge right", entry.title, "the shorter exact title must outrank its longer sibling")
        val bound: EditorCommand = assertNotNull(CommandRegistry.binding(Key.DirectionRight))

        assertEquals(entry.id, bound.id, "the palette lists a different command than the key binds")
        assertTrue(entry.run(EditorCommandState(byPalette)))
        assertTrue(bound.run(EditorCommandState(byShortcut)))

        assertEquals(
            JsonDocumentCodec.encode(byPalette.document).decodeToString(),
            JsonDocumentCodec.encode(byShortcut.document).decodeToString(),
        )
    }

    @Test
    fun `an alignment through the registry matches the arithmetic applied by hand`() {
        val byRegistry = session()
        val byHand = session()
        for (session in listOf(byRegistry, byHand)) session.selectNodes(setOf(ROOT, LEAF))
        val boxes = mapOf(
            LEAF to CanvasBox(0f, 0f, 40f, 20f),
            ROOT to CanvasBox(100f, 0f, 200f, 20f),
        )

        assertTrue(CommandRegistry.run("align.left", EditorCommandState(byRegistry, boxes)))

        byHand.moveEach(
            Aligner.deltas(listOf(LEAF, ROOT), boxes, AlignAxis.Horizontal, AlignEdge.Start),
        )

        assertEquals(
            JsonDocumentCodec.encode(byRegistry.document).decodeToString(),
            JsonDocumentCodec.encode(byHand.document).decodeToString(),
        )
    }

    @Test
    fun `deleting the selection through the registry removes it`() {
        val session = session()
        session.selectNodes(setOf(LEAF))

        assertTrue(CommandRegistry.run("node.delete", EditorCommandState(session)))

        assertTrue(LEAF !in session.document.nodes)
        assertEquals(EditorSelection.None, session.selection.value)
    }

    @Test
    fun `the chrome's ids all exist`() {
        for (id in listOf("edit.undo", "edit.redo", "node.delete", "node.duplicate")) {
            assertNotNull(CommandRegistry.byId(id), "$id is bound in the shell and missing from the registry")
        }
    }

    private fun emptyState(): EditorCommandState = EditorCommandState(session())
}
