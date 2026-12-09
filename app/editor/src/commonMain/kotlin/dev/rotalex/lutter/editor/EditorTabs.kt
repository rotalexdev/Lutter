package dev.rotalex.lutter.editor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One open document's whole editor-side state: where it lives, what edits it, what renders
 * its preview, what writes it back, and what opening it had to warn about.
 *
 * The split is the phase's point: until now the shell held one of each by construction, so
 * "a second document" had no representation that could even be wrong. Each part is per
 * document because each answers a per-document question — the controller carries this
 * document's history (undo in one tab must not reach into another's), the saver answers
 * "is *this* document on disk", and the notice is *this* open's corrupt-copy warning.
 * Identity is the instance: two tabs never share a session, and [EditorTabs.open] dedupes
 * by [location] so the same file cannot be opened twice into two histories.
 */
public class EditorTab(
    /** Where the document lives, in [dev.rotalex.lutter.serialization.storage.DocumentStorage]'s spelling. */
    public val location: String,

    /** Where this document saves, and where its session record lives. */
    public val workspace: EditorWorkspace,

    /** This document's session: controller, selection and history, inseparable by construction. */
    public val session: EditorSession,

    /** This document's preview, following this document's session. */
    public val preview: EditorPreview,

    /** This document's saver; its [SaveState] is this document's "did that save". */
    public val saver: WorkspaceSaver,

    /** What opening this document had to tell the person, if anything (a kept corrupt copy). */
    public val notice: String? = null,
)

/**
 * The open documents, in tab order, and which one the shell is showing.
 *
 * The shell's single-document parameters remain the fallback: with no tabs holder the
 * editor behaves exactly as it did with one document, so hosts and tests that never open a
 * second document change nothing. With one, the active tab supplies session, preview and
 * save state, and every tab autosaves on its own subscription (see `EditorShell`).
 *
 * Closing the last tab is refused: the editor always has a document open, because its
 * workspace model has exactly one answer to "where does this save" at any moment — zero
 * answers is the one state with no safe write behind it.
 */
public class EditorTabs(initial: EditorTab) {

    private val tabsFlow: MutableStateFlow<List<EditorTab>> = MutableStateFlow(listOf(initial))

    private val activeFlow: MutableStateFlow<EditorTab> = MutableStateFlow(initial)

    /** The open documents, in the order they were opened. */
    public val tabs: StateFlow<List<EditorTab>> = tabsFlow.asStateFlow()

    /** The document the shell is showing and its commands act on. */
    public val active: StateFlow<EditorTab> = activeFlow.asStateFlow()

    /**
     * Opens [tab] and makes it active — or activates the tab already open at its location
     * and returns that one, discarding the duplicate. A location is one document with one
     * history; two tabs onto it would be two undo stacks claiming the same file.
     */
    public fun open(tab: EditorTab): EditorTab {
        val existing: EditorTab? = tabsFlow.value.firstOrNull { it.location == tab.location }
        if (existing != null) {
            activeFlow.value = existing
            return existing
        }
        tabsFlow.value = tabsFlow.value + tab
        activeFlow.value = tab
        return tab
    }

    /** Makes the tab at [location] active. False when no such tab is open. */
    public fun activate(location: String): Boolean {
        val tab: EditorTab = tabsFlow.value.firstOrNull { it.location == location } ?: return false
        activeFlow.value = tab
        return true
    }

    /**
     * Closes the tab at [location]. False when it is the only tab open (see the class note)
     * or no such tab exists. Closing the active tab activates its neighbour at the same
     * index, clamped to the end.
     */
    public fun close(location: String): Boolean {
        val current: List<EditorTab> = tabsFlow.value
        val index: Int = current.indexOfFirst { it.location == location }
        if (index < 0 || current.size == 1) return false
        val remaining: List<EditorTab> = current.filterNot { it.location == location }
        tabsFlow.value = remaining
        if (activeFlow.value.location == location) {
            activeFlow.value = remaining[minOf(index, remaining.size - 1)]
        }
        return true
    }
}
