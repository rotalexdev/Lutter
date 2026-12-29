package dev.rotalex.lutter.editor

import androidx.compose.ui.input.key.Key
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.index.DocumentIndex

/**
 * Every command the editor can run, in one list (D41).
 *
 * This is the editor's vocabulary: the keymap is a lookup, the palette is a filter, the top bar
 * asks [EditorCommand.enabled], and `CommandRegistryTest` walks the same list to fail a command
 * that has no title, no shortcut or no palette entry. Nothing else may bind a key — a capability
 * added anywhere else would be one the palette cannot show and the test cannot see.
 *
 * **The order is the palette's default order**, and it is deliberate: undo and redo first, then the
 * edits a person reaches for with a selection, then the canvas's own navigation. A list sorted by
 * id would put `align.bottom` above `Undo`, which is the wrong first guess for anyone scanning it.
 *
 * **The palette's own shortcut is not here.** Opening the palette is chrome, not an edit: it exists
 * before there is a document to edit and it must work with nothing selected, so it stays with the
 * shell that owns the overlay.
 */
internal object CommandRegistry {
    /** The command with [id], or null when no command claims it. */
    fun byId(id: String): EditorCommand? = all.firstOrNull { it.id == id }

    /** The command bound to exactly this press, or null when the press belongs to no command. */
    fun binding(
        key: Key,
        shift: Boolean = false,
        alt: Boolean = false,
        ctrl: Boolean = false,
        meta: Boolean = false,
    ): EditorCommand? = all.firstOrNull { it.matches(key, shift, alt, ctrl, meta) }

    /**
     * The commands a palette query matches, best first.
     *
     * A substring match beats a subsequence one, and among equals the shorter title wins: "nudge" as
     * a subsequence matches `Align right edges` too, and a person typing `nudge` means the nudges.
     * An empty query answers [all], which is what makes the registry itself the palette's default
     * list rather than a second hand-maintained one.
     */
    fun search(query: String): List<EditorCommand> {
        val wanted: String = query.trim()
        if (wanted.isEmpty()) return all
        return all
            .mapNotNull { command -> score(command.title, wanted)?.let { command to it } }
            .sortedWith(compareBy({ it.second }, { it.first.title }))
            .map { (command, _) -> command }
    }

    private fun score(
        title: String,
        query: String,
    ): Int? {
        val haystack: String = title.lowercase()
        val needle: String = query.lowercase()
        val substring: Int = haystack.indexOf(needle)
        if (substring >= 0) return substring
        var at: Int = 0
        for (character in needle) {
            val found: Int = haystack.indexOf(character, at)
            if (found < 0) return null
            at = found + 1
        }
        return 100 + title.length
    }

    private val findInDocument: EditorCommand =
        EditorCommand(
            id = "edit.find",
            title = "Find in document",
            shortcuts = listOf(Shortcut(Key.F, ctrl = true), Shortcut(Key.F, meta = true)),
            run = { state ->
                state.onFind()
                true
            },
        )

    private val undo: EditorCommand =
        EditorCommand(
            id = "edit.undo",
            title = "Undo",
            shortcuts = listOf(Shortcut(Key.Z, ctrl = true), Shortcut(Key.Z, meta = true)),
            enabled = { it.canUndo },
            reason = { "There is nothing to undo." },
            run = { state -> state.session.undo() },
        )

    private val redo: EditorCommand =
        EditorCommand(
            id = "edit.redo",
            title = "Redo",
            shortcuts =
                listOf(
                    Shortcut(Key.Z, shift = true, ctrl = true),
                    Shortcut(Key.Z, shift = true, meta = true),
                ),
            enabled = { it.canRedo },
            reason = { "There is nothing to redo." },
            run = { state -> state.session.redo() },
        )

    private val copySelection: EditorCommand =
        EditorCommand(
            id = "edit.copy",
            title = "Copy selection",
            shortcuts = listOf(Shortcut(Key.C, ctrl = true), Shortcut(Key.C, meta = true)),
            enabled = { it.targets.isNotEmpty() },
            reason = { "Select a node to copy." },
            run = { state -> state.session.copySelection(state.clipboard) },
        )

    private val cutSelection: EditorCommand =
        EditorCommand(
            id = "edit.cut",
            title = "Cut selection",
            shortcuts = listOf(Shortcut(Key.X, ctrl = true), Shortcut(Key.X, meta = true)),
            enabled = { it.targets.isNotEmpty() },
            reason = { "Select a node to cut." },
            run = { state -> state.session.cutSelection(state.clipboard) is CommandResult.Ok },
        )

    private val pasteClipboard: EditorCommand =
        EditorCommand(
            id = "edit.paste",
            title = "Paste",
            shortcuts = listOf(Shortcut(Key.V, ctrl = true), Shortcut(Key.V, meta = true)),
            enabled = { EditorClipboardPayload.decode(it.clipboard.readText()) != null },
            reason = { "The clipboard holds no editor subtree to paste." },
            run = { state -> state.session.paste(state.clipboard) is CommandResult.Ok },
        )

    private val deleteSelection: EditorCommand =
        EditorCommand(
            id = "node.delete",
            title = "Delete selection",
            shortcuts = listOf(Shortcut(Key.Delete), Shortcut(Key.Backspace)),
            enabled = { it.targets.isNotEmpty() },
            reason = { "Select a node to delete." },
            run = { state ->
                state.session.remove(state.targets)
                true
            },
        )

    private val duplicateSelection: EditorCommand =
        EditorCommand(
            id = "node.duplicate",
            title = "Duplicate node",
            shortcuts = listOf(Shortcut(Key.D, ctrl = true), Shortcut(Key.D, meta = true)),
            enabled = { it.targets.size == 1 },
            reason = { "Duplicate works on one node at a time." },
            run = { state ->
                state.primary?.let { state.session.duplicate(it) }
                true
            },
        )

    private val wrapSelection: EditorCommand =
        EditorCommand(
            id = "node.wrap",
            title = "Wrap node…",
            shortcuts =
                listOf(
                    Shortcut(Key.W, shift = true, ctrl = true),
                    Shortcut(Key.W, shift = true, meta = true),
                ),
            enabled = { state -> singleParented(state) != null },
            reason = { "Select one node that has a parent to wrap it." },
            run = { state ->
                state.onStructuralDialog(StructuralDialogKind.Wrap)
                true
            },
        )

    private val unwrapSelection: EditorCommand =
        EditorCommand(
            id = "node.unwrap",
            title = "Unwrap node",
            shortcuts =
                listOf(
                    Shortcut(Key.U, alt = true, ctrl = true),
                    Shortcut(Key.U, alt = true, meta = true),
                ),
            enabled = { state -> unwrapPlan(state) is CommandResult.Ok },
            reason = { state -> unwrapReason(state) },
            run = { state ->
                val target: NodeId? = state.primary
                target != null && state.session.unwrap(target) is CommandResult.Ok
            },
        )

    private val renameSelection: EditorCommand =
        EditorCommand(
            id = "node.rename",
            title = "Rename node…",
            shortcuts = listOf(Shortcut(Key.F2)),
            enabled = { it.targets.size == 1 },
            reason = { "Rename works on one selected node." },
            run = { state ->
                state.onStructuralDialog(StructuralDialogKind.Rename)
                true
            },
        )

    private val componentsDialog: EditorCommand =
        EditorCommand(
            id = "document.components",
            title = "Components…",
            shortcuts =
                listOf(
                    Shortcut(Key.C, shift = true, ctrl = true),
                    Shortcut(Key.C, shift = true, meta = true),
                ),
            run = { state ->
                state.onStructuralDialog(StructuralDialogKind.Components)
                true
            },
        )

    private val themesDialog: EditorCommand =
        EditorCommand(
            id = "document.themes",
            title = "Themes and tokens…",
            shortcuts =
                listOf(
                    Shortcut(Key.T, ctrl = true),
                    Shortcut(Key.T, meta = true),
                ),
            run = { state ->
                state.onStructuralDialog(StructuralDialogKind.Themes)
                true
            },
        )

    private val extractSelection: EditorCommand =
        EditorCommand(
            id = "node.extractComponent",
            title = "Extract component…",
            shortcuts =
                listOf(
                    Shortcut(Key.E, shift = true, ctrl = true),
                    Shortcut(Key.E, shift = true, meta = true),
                ),
            enabled = { state -> singleParented(state) != null },
            reason = { "Select one node that has a parent to extract it as a component." },
            run = { state ->
                state.onStructuralDialog(StructuralDialogKind.Extract)
                true
            },
        )

    /** The one selected node when exactly one is selected and it has a parent; else null. */
    private fun singleParented(state: EditorCommandState): NodeId? {
        if (state.targets.size != 1) return null
        val target: NodeId = state.primary ?: return null
        return target.takeIf { DocumentIndex(state.document).parentOf(it) != null }
    }

    /** What the unwrap planner would say about the current selection, or null when there is none. */
    private fun unwrapPlan(state: EditorCommandState): CommandResult? {
        if (state.targets.size != 1) return null
        val target: NodeId = state.primary ?: return null
        return state.session.controller.plan(Command.UnwrapNode(target))
    }

    private fun unwrapReason(state: EditorCommandState): String =
        when {
            state.targets.isEmpty() -> {
                "Select a node to unwrap."
            }

            state.targets.size != 1 -> {
                "Unwrap works on one node at a time."
            }

            else -> {
                (unwrapPlan(state) as? CommandResult.Rejected)?.reasons?.firstOrNull()?.message
                    ?: "This node cannot be unwrapped."
            }
        }

    private val nudgeLeft: EditorCommand = nudge("left", "Nudge left", Direction.Left, coarse = false)
    private val nudgeLeftByEight: EditorCommand =
        nudge("left.eight", "Nudge left by 8 dp", Direction.Left, coarse = true)
    private val nudgeRight: EditorCommand = nudge("right", "Nudge right", Direction.Right, coarse = false)
    private val nudgeRightByEight: EditorCommand =
        nudge("right.eight", "Nudge right by 8 dp", Direction.Right, coarse = true)
    private val nudgeUp: EditorCommand = nudge("up", "Nudge up", Direction.Up, coarse = false)
    private val nudgeUpByEight: EditorCommand = nudge("up.eight", "Nudge up by 8 dp", Direction.Up, coarse = true)
    private val nudgeDown: EditorCommand = nudge("down", "Nudge down", Direction.Down, coarse = false)
    private val nudgeDownByEight: EditorCommand =
        nudge("down.eight", "Nudge down by 8 dp", Direction.Down, coarse = true)

    private fun nudge(
        suffix: String,
        title: String,
        direction: Direction,
        coarse: Boolean,
    ): EditorCommand =
        EditorCommand(
            id = "nudge.$suffix",
            title = title,
            shortcuts =
                listOf(
                    Shortcut(
                        key =
                            when (direction) {
                                Direction.Left -> Key.DirectionLeft
                                Direction.Right -> Key.DirectionRight
                                Direction.Up -> Key.DirectionUp
                                Direction.Down -> Key.DirectionDown
                            },
                        shift = coarse,
                    ),
                ),
            enabled = { it.targets.isNotEmpty() },
            reason = { "Select a node to move it." },
            run = { state ->
                val (dx, dy) = Keyboard.delta(direction, coarse = coarse)
                state.session.moveBy(state.targets, dx, dy)
                true
            },
        )

    private val alignLeft: EditorCommand = align("left", "Align left edges", Direction.Left)
    private val alignRight: EditorCommand = align("right", "Align right edges", Direction.Right)
    private val alignTop: EditorCommand = align("top", "Align top edges", Direction.Up)
    private val alignBottom: EditorCommand = align("bottom", "Align bottom edges", Direction.Down)

    private fun align(
        suffix: String,
        title: String,
        direction: Direction,
    ): EditorCommand =
        EditorCommand(
            id = "align.$suffix",
            title = title,
            shortcuts =
                listOf(
                    Shortcut(
                        key =
                            when (direction) {
                                Direction.Left -> Key.DirectionLeft
                                Direction.Right -> Key.DirectionRight
                                Direction.Up -> Key.DirectionUp
                                Direction.Down -> Key.DirectionDown
                            },
                        alt = true,
                    ),
                ),
            enabled = { state -> state.boxesOf(state.targets).size >= 2 },
            reason = { "Select two or more measured nodes to align them." },
            run = { state ->
                val boxes: Map<NodeId, CanvasBox> = state.boxesOf(state.targets)
                val horizontal: Boolean = direction == Direction.Left || direction == Direction.Right
                val edge: AlignEdge =
                    if (direction == Direction.Left || direction == Direction.Up) {
                        AlignEdge.Start
                    } else {
                        AlignEdge.End
                    }
                val deltas: Map<NodeId, Pair<Float, Float>> =
                    Aligner.deltas(
                        ids = boxes.keys.toList(),
                        boxes = boxes,
                        axis = if (horizontal) AlignAxis.Horizontal else AlignAxis.Vertical,
                        edge = edge,
                    )
                state.session.moveEach(deltas.mapValues { (_, delta) -> state.toDp(delta) })
                deltas.isNotEmpty()
            },
        )

    private val distributeHorizontally: EditorCommand =
        distribute("horizontal", "Distribute horizontally", SpreadAxis.Horizontal)
    private val distributeVertically: EditorCommand =
        distribute("vertical", "Distribute vertically", SpreadAxis.Vertical)

    private fun distribute(
        suffix: String,
        title: String,
        axis: SpreadAxis,
    ): EditorCommand =
        EditorCommand(
            id = "distribute.$suffix",
            title = title,
            shortcuts =
                listOf(
                    Shortcut(
                        key = if (axis == SpreadAxis.Horizontal) Key.DirectionLeft else Key.DirectionUp,
                        shift = true,
                        alt = true,
                    ),
                ),
            enabled = { state -> state.boxesOf(state.targets).size >= 3 },
            reason = { "Select three or more measured nodes to distribute them." },
            run = { state ->
                val boxes: Map<NodeId, CanvasBox> = state.boxesOf(state.targets)
                val deltas: Map<NodeId, Pair<Float, Float>> =
                    Aligner.spread(
                        ids = boxes.keys.toList(),
                        boxes = boxes,
                        axis = axis,
                    )
                state.session.moveEach(deltas.mapValues { (_, delta) -> state.toDp(delta) })
                deltas.isNotEmpty()
            },
        )

    private val selectParent: EditorCommand =
        EditorCommand(
            id = "select.parent",
            title = "Select parent",
            shortcuts = listOf(Shortcut(Key.Escape)),
            enabled = { it.primary != null },
            reason = { "Select a node to walk out of it." },
            run = { state -> state.session.selectParent() },
        )

    private val selectFirstChild: EditorCommand =
        EditorCommand(
            id = "select.child",
            title = "Select first child",
            shortcuts = listOf(Shortcut(Key.Enter)),
            enabled = { state -> state.primary?.let { hasChild(state, it) } == true },
            reason = { "The selected node is not a container." },
            run = { state -> state.session.drillIn() },
        )

    private val nextSibling: EditorCommand =
        EditorCommand(
            id = "select.nextSibling",
            title = "Next sibling",
            shortcuts = listOf(Shortcut(Key.Tab)),
            enabled = { state -> siblings(state) >= 2 },
            reason = { "The selected node has no siblings." },
            run = { state -> state.session.selectSibling(forward = true) },
        )

    private val previousSibling: EditorCommand =
        EditorCommand(
            id = "select.previousSibling",
            title = "Previous sibling",
            shortcuts = listOf(Shortcut(Key.Tab, shift = true)),
            enabled = { state -> siblings(state) >= 2 },
            reason = { "The selected node has no siblings." },
            run = { state -> state.session.selectSibling(forward = false) },
        )

    /** Whether [id]'s command could run in [state]; false for an id no command claims. */
    fun enabled(
        id: String,
        state: EditorCommandState,
    ): Boolean = byId(id)?.enabled(state) ?: false

    /** Runs [id] when it is enabled, and answers whether it acted. */
    fun run(
        id: String,
        state: EditorCommandState,
    ): Boolean {
        val command: EditorCommand = byId(id) ?: return false
        if (!command.enabled(state)) return false
        return command.run(state)
    }

    private fun hasChild(
        state: EditorCommandState,
        id: NodeId,
    ): Boolean =
        state.document.nodes[id]
            ?.slots
            ?.values
            ?.any { it.isNotEmpty() } == true

    private fun siblings(state: EditorCommandState): Int {
        val current: NodeId = state.primary ?: return 0
        val parent = DocumentIndex(state.document).parentOf(current) ?: return 0
        return state.document.nodes[parent.parentId]
            ?.slots
            ?.get(parent.slot)
            ?.size ?: 0
    }

    /**
     * The closed set, in the order the palette lists it.
     *
     * Declared last on purpose: an object's properties initialise in declaration order, and this
     * list reads the private commands above it. Declared first it would be a list of nulls.
     */
    val all: List<EditorCommand> =
        listOf(
            undo,
            redo,
            copySelection,
            cutSelection,
            pasteClipboard,
            deleteSelection,
            duplicateSelection,
            wrapSelection,
            unwrapSelection,
            renameSelection,
            extractSelection,
            componentsDialog,
            themesDialog,
            nudgeLeft,
            nudgeLeftByEight,
            nudgeRight,
            nudgeRightByEight,
            nudgeUp,
            nudgeUpByEight,
            nudgeDown,
            nudgeDownByEight,
            alignLeft,
            alignRight,
            alignTop,
            alignBottom,
            distributeHorizontally,
            distributeVertically,
            selectParent,
            selectFirstChild,
            nextSibling,
            previousSibling,
            findInDocument,
        )
}

/** A measured delta in screen pixels, as the dp a document is written in. */
private fun EditorCommandState.toDp(delta: Pair<Float, Float>): Pair<Float, Float> =
    delta.first * pxToDp to delta.second * pxToDp
