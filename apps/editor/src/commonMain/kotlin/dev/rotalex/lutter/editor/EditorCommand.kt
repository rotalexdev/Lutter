package dev.rotalex.lutter.editor

import androidx.compose.ui.input.key.Key
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.SlotName

/**
 * Everything a command is allowed to read before it runs.
 *
 * The session and the boxes the runtime measured, and nothing else: a command that read a
 * composable's state could only be proven in a window, and the registry's whole point is that the
 * palette, the keymap and the tests see one object with one answer (D41). [pxToDp] is here because
 * align and distribute move measured boxes, which are screen pixels, into a document that is
 * written in dp — the conversion is a fact about the frame, not about the command.
 */
internal class EditorCommandState(
    val session: EditorSession,
    val boxes: Map<NodeId, CanvasBox> = emptyMap(),
    val pxToDp: Float = 1f,
    /**
     * Where copy, cut and paste move subtrees through. Injected rather than read from a
     * composable inside the registry, because a command that reached for `LocalClipboard`
     * itself could only be proven in a window; the shell supplies the platform clipboard and
     * tests supply [MemoryEditorClipboard], and both answer the same two questions.
     */
    val clipboard: EditorClipboard = MemoryEditorClipboard(),
    /**
     * Opens the find field. Injected by the shell for the same reason [clipboard] is: whether
     * the field is showing is chrome state, and a command that read a composable could only be
     * proven in a window.
     */
    val onFind: () -> Unit = {},
    /**
     * Opens a parameterized command's dialog. Injected by the shell for the same reason
     * [onFind] is: whether a dialog is showing is chrome state, and a command that composed
     * its own dialog could only be proven in a window.
     *
     * This is the whole parameterized mechanism. A registry entry whose edit needs a
     * parameter the press cannot carry — which wrapper, what label, which name — answers
     * the press by asking for its dialog here instead of dispatching; the shell hosts the
     * dialog, holds its draft state, and dispatches exactly one command when the person
     * confirms (and none when they cancel). The registry stays the single enumeration:
     * the palette row, the shortcut, the overflow menu and the compact selection actions
     * all call the same `run`, so all four surfaces open the same dialog for the same
     * selection. A test injects a capturing callback, runs the command, and proves the
     * dialog was requested with the document untouched — no window needed.
     */
    val onStructuralDialog: (StructuralDialogKind) -> Unit = {},
) {
    /** The document as the session holds it. */
    val document: UiDocument get() = session.document

    /** What is pointed at, as the session holds it. */
    val selection: EditorSelection get() = session.selection.value

    /** The nodes a multi-node command acts on: the whole set, or the one node. */
    val targets: Set<NodeId>
        get() =
            when (val current = selection) {
                is EditorSelection.Node -> setOf(current.id)
                is EditorSelection.Nodes -> current.ids
                else -> emptySet()
            }

    /** The one node a single-node command acts on, which is the inspector's subject too. */
    val primary: NodeId?
        get() =
            when (val current = selection) {
                is EditorSelection.Node -> current.id
                is EditorSelection.Nodes -> current.primary
                else -> null
            }

    /** Whether there is a step to take back. */
    val canUndo: Boolean get() = session.controller.state.value.canUndo

    /** Whether there is a step to take forward. */
    val canRedo: Boolean get() = session.controller.state.value.canRedo

    /** The measured boxes of [ids] that the frame has reported, in screen pixels. */
    fun boxesOf(ids: Collection<NodeId>): Map<NodeId, CanvasBox> =
        ids.mapNotNull { id -> boxes[id]?.let { id to it } }.toMap()
}

/**
 * One thing the editor can do, as a value (D41).
 *
 * The registry is the single place a capability exists: the keymap looks a press up in it, the
 * palette lists and runs it, the top bar asks it whether it is available, and the self-test walks
 * it. A capability that lived in a `when` over key events would have one surface — the keyboard,
 * if you already knew the combination — and no test could enumerate it.
 *
 * **[run] answers whether it acted**, not what it changed: both callers already hold the session and
 * observe the document through it, and the one thing they need back is whether to consume the key.
 * **[enabled] and [reason] are the pair that keeps a command visible when it cannot run**, because a
 * greyed entry with a sentence teaches the state that would enable it while a missing entry teaches
 * nothing.
 *
 * **A command may be parameterized.** When its edit needs an answer a key press cannot
 * carry, [run] opens the shell-hosted dialog through
 * [EditorCommandState.onStructuralDialog] and the shell dispatches the one command on
 * confirm — the entry, its shortcut and its palette presence stay exactly as they are for
 * an immediate command, which is what lets one registry serve both shapes.
 */
internal class EditorCommand(
    val id: String,
    val title: String,
    val shortcuts: List<Shortcut>,
    val run: (EditorCommandState) -> Boolean,
    val enabled: (EditorCommandState) -> Boolean = { true },
    val reason: (EditorCommandState) -> String = { "This command cannot run right now." },
) {
    /** The press that runs this command, or null when the press belongs to no command. */
    fun matches(
        key: Key,
        shift: Boolean = false,
        alt: Boolean = false,
        ctrl: Boolean = false,
        meta: Boolean = false,
    ): Boolean = shortcuts.any { it.matches(key, shift, alt, ctrl, meta) }

    /** How the palette lists it: the title, then the first shortcut it is bound to. */
    val caption: String get() = "$title — ${shortcuts.first().label}"
}

/** Which parameterized structural dialog a command asked the shell to host. */
internal enum class StructuralDialogKind {
    /** Choose the wrapper type and slot, then wrap the primary node. */
    Wrap,

    /** Edit the primary node's label; an empty draft clears it. */
    Rename,

    /** Name the component the primary node's subtree is extracted into. */
    Extract,

    /** Author the document's component declarations; no node is its subject. */
    Components,

    /** Author the document's theme declarations and token maps; no node is its subject. */
    Themes,
}

/**
 * One wrapper the wrap dialog may offer for a node, with the planner's word on it.
 *
 * [reason] is null exactly when wrapping in this wrapper's [slot] plans clean; otherwise it
 * is the first refusal's message, shown beside the disabled option. The dialog never
 * re-derives this: the session asked the planner once per pair.
 */
internal data class StructuralWrapOption(
    val wrapper: ComponentType,
    val slot: SlotName,
    val reason: String?,
)
