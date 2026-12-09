package dev.rotalex.lutter.editor

import dev.rotalex.lutter.analysis.AnalysisResult
import dev.rotalex.lutter.model.doc.UiDocument
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Phase 27 T2 at the model layer: several documents open at once, each with its own
 * controller, history and save state, and the shell's active tab is one holder entry —
 * so an edit (or an undo) in one document cannot reach another's history or bytes.
 */
class EditorTabsTest {

    private fun tab(
        storage: MapStorage,
        location: String,
        document: UiDocument = editorDocument(),
    ): EditorTab = runBlocking {
        val opened = EditorWorkspace.open(
            documentLocation = location,
            recordLocation = "$location.session.json",
            seed = document,
            storage = storage,
        )
        val tabSession = EditorSession.open(
            document = opened.document,
            schema = editorSchema(),
            record = opened.record ?: EditorSessionRecord(documentLocation = location),
        )
        EditorTab(
            location = location,
            workspace = opened.workspace,
            session = tabSession,
            preview = EditorPreview(tabSession, analyze = { AnalysisResult(emptyList(), null) }),
            saver = WorkspaceSaver(opened.workspace) { "t" },
            notice = opened.notice,
        )
    }

    @Test
    fun `undo in one document leaves the other document's history and bytes untouched`() = runBlocking {
        val storage = MapStorage()
        val first = tab(storage, "one.json")
        val second = tab(storage, "two.json")
        val tabs = EditorTabs(first)
        tabs.open(second)

        val secondBefore = second.session.document
        assertFalse(second.session.controller.state.value.canUndo, "second starts with no history")

        // Edit and undo in the first document only.
        first.session.selectNodes(setOf(LEAF))
        val removed = first.session.remove(setOf(LEAF))
        assertTrue(removed is dev.rotalex.lutter.editing.command.CommandResult.Ok, "removal landed: $removed")
        assertTrue(first.session.controller.state.value.canUndo)
        assertTrue(first.session.undo())

        // The second document still holds its original tree, has nothing to undo, and
        // no bytes were written anywhere: saving is the saver's explicit job.
        assertEquals(secondBefore, second.session.document)
        assertFalse(second.session.controller.state.value.canUndo)
        assertTrue(storage.read("one.json").isNotEmpty(), "the first workspace seeded its file")
        assertTrue(storage.read("two.json").isNotEmpty(), "the second workspace seeded its file")
        assertEquals(secondBefore, second.workspace.let { openedDoc(storage, "two.json") })
    }

    @Test
    fun `opening the same location twice activates the existing tab`() = runBlocking {
        val storage = MapStorage()
        val first = tab(storage, "one.json")
        val tabs = EditorTabs(first)

        val again = tabs.open(tab(storage, "one.json"))

        assertSame(first, again, "the duplicate open returns the live tab, not a second history")
        assertEquals(1, tabs.tabs.value.size)
        assertEquals(first, tabs.active.value)
    }

    @Test
    fun `closing the active tab activates its neighbour and the last tab refuses`() = runBlocking {
        val storage = MapStorage()
        val tabs = EditorTabs(tab(storage, "one.json"))
        tabs.open(tab(storage, "two.json"))
        tabs.open(tab(storage, "three.json"))
        assertEquals("three.json", tabs.active.value.location)

        assertTrue(tabs.close("two.json"))
        assertEquals("three.json", tabs.active.value.location, "closing an inactive tab keeps the active one")
        assertTrue(tabs.close("three.json"))
        assertEquals("one.json", tabs.active.value.location, "closing the active tab activates its neighbour")
        assertFalse(tabs.close("one.json"), "the last open document cannot close")
        assertFalse(tabs.close("absent.json"), "closing a tab that is not open refuses")
    }

    private fun openedDoc(storage: MapStorage, location: String): UiDocument = runBlocking {
        dev.rotalex.lutter.serialization.JsonDocumentCodec.decode(storage.read(location)).document
    }
}
