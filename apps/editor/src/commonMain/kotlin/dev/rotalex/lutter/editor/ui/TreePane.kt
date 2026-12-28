package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.policy.DropTarget
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.subtreeOf
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.value.Value

/** One flattened row of the layers tree: a node, its depth, and whether it can collapse. */
internal data class TreeRow(
    val id: NodeId,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
)

/** The label a tree row shows: the authored name, else a text prop, else the type's short name. */
internal fun treeLabel(node: Node): String {
    node.name?.takeIf { it.isNotBlank() }?.let { return it }
    val text: String? =
        ((node.props[PropertyKey("text")] as? PropertyValue.Const)?.value as? Value.Str)?.v
    return text ?: node.type.value.substringAfterLast('.')
}

/**
 * The visible rows of [document]'s current page under [collapsed] and the search [query].
 *
 * The page root is row zero. A search matches on label or type (case-insensitive) and keeps
 * ancestors of matches visible regardless of collapse state; clearing the query restores the
 * collapsed view exactly, because expansion is read from [collapsed] and never rewritten here.
 */
internal fun buildTreeRows(
    document: UiDocument,
    collapsed: Set<NodeId>,
    query: String,
    pageId: dev.rotalex.lutter.model.ids.PageId? = null,
): List<TreeRow> {
    val root: NodeId =
        (pageId?.let { document.pages[it] } ?: document.pages[document.app.startPage])?.root
            ?: return emptyList()
    val needle: String = query.trim().lowercase()
    val searching: Boolean = needle.isNotEmpty()

    fun matches(node: Node): Boolean =
        treeLabel(node).lowercase().contains(needle) ||
            node.type.value
                .lowercase()
                .contains(needle)

    fun subtreeMatches(id: NodeId): Boolean {
        val node: Node = document.nodes[id] ?: return false
        return matches(node) ||
            node.slots.values
                .flatten()
                .any { subtreeMatches(it) }
    }

    val rows = mutableListOf<TreeRow>()

    fun walk(
        id: NodeId,
        depth: Int,
    ) {
        val node: Node = document.nodes[id] ?: return
        if (searching && !subtreeMatches(id)) return
        val children: List<NodeId> = node.slots.values.flatten()
        val expanded: Boolean =
            children.isNotEmpty() && (searching || id !in collapsed)
        rows += TreeRow(id = id, depth = depth, hasChildren = children.isNotEmpty(), expanded = expanded)
        if (expanded) {
            children.forEach { walk(it, depth + 1) }
        }
    }

    walk(root, 0)
    return rows
}

/**
 * A document with [hidden] subtrees removed from the table and from every slot list.
 *
 * This is the canvas render derivation only: the committed document in the session keeps the
 * hidden nodes (they generate identically and stay selectable in the tree), so this copy is
 * what the canvas draws and hit-tests while a node is hidden.
 */
internal fun withoutHidden(
    document: UiDocument,
    hidden: Set<NodeId>,
): UiDocument {
    if (hidden.isEmpty()) return document
    val removed: Set<NodeId> = hidden.flatMap { subtreeOf(document, it) }.toSet()
    if (removed.isEmpty()) return document
    var table = document.nodes
    for (id in document.nodes.ids()) {
        if (id in removed) {
            table = table.without(id)
        } else {
            val node: Node = document.nodes[id] ?: continue
            val keptSlots =
                node.slots.mapValues { (_, children) -> children.filter { it !in removed } }
            if (keptSlots != node.slots) {
                table = table.with(node.copy(slots = keptSlots))
            }
        }
    }
    return document.copy(nodes = table)
}

/** An in-flight tree drag: the node, the boundary it previews at, and the slot that commits. */
private data class TreeDrag(
    val node: NodeId,
    val boundary: Int,
    val target: DropTarget?,
)

/**
 * The layers tree: every node of the current page, over the same document and the same
 * [EditorSelection] the canvas uses — there is no second model and no shadow selection, so
 * selecting here selects on the canvas and the reverse.
 *
 * Lock and hide are editor-session state (see [EditorSession.lockedNodes]): hidden rows stay
 * here and selectable while the canvas does not draw them; locked rows refuse drag, resize
 * and delete with the reason shown under the search field. Diagnostics anchor as a badge on
 * the row they belong to. Reorder and reparent work by long-press drag with the same
 * insertion-line semantics as the canvas, and by keyboard (Alt+arrows) — drag is never the
 * only path.
 */
@Composable
internal fun TreePane(
    session: EditorSession,
    diagnostics: List<Diagnostic>,
    modifier: Modifier = Modifier,
) {
    val documentState by session.controller.state.collectAsState()
    val document: UiDocument = documentState.document
    val selection: EditorSelection by session.selection.collectAsState()
    val locked: Set<NodeId> by session.lockedNodes.collectAsState()
    val hidden: Set<NodeId> by session.hiddenNodes.collectAsState()
    var collapsed: Set<NodeId> by remember { mutableStateOf(emptySet()) }
    var query: String by remember { mutableStateOf("") }
    var editingId: NodeId? by remember { mutableStateOf(null) }
    var editText: String by remember { mutableStateOf("") }
    var refusal: String? by remember { mutableStateOf(null) }
    var dragState: TreeDrag? by remember { mutableStateOf(null) }
    val focusRequester: FocusRequester = remember { FocusRequester() }
    val rowBounds = remember { mutableStateMapOf<NodeId, Rect>() }

    val activePageId: dev.rotalex.lutter.model.ids.PageId? by session.activePage.collectAsState()
    val activePage = activePageId?.let { document.pages[it] }
    var collapsedByPage: Map<dev.rotalex.lutter.model.ids.PageId, Set<NodeId>> by remember {
        mutableStateOf(emptyMap())
    }
    var queryByPage: Map<dev.rotalex.lutter.model.ids.PageId, String> by remember {
        mutableStateOf(emptyMap())
    }
    LaunchedEffect(activePageId) {
        val page = activePageId ?: return@LaunchedEffect
        collapsed = collapsedByPage[page].orEmpty()
        query = queryByPage[page].orEmpty()
    }
    val rows: List<TreeRow> = buildTreeRows(document, collapsed, query, pageId = activePageId)
    val shownRows: List<TreeRow> =
        remember(rows, dragState) {
            val drag = dragState
            if (drag == null) {
                rows
            } else {
                previewTreeRows(rows, drag)
            }
        }
    val warningsByNode: Map<NodeId?, List<Diagnostic>> =
        remember(diagnostics) { diagnostics.groupBy { it.location.nodeId } }
    val selectedIds: Set<NodeId> =
        when (val current = selection) {
            is EditorSelection.Node -> setOf(current.id)
            is EditorSelection.Nodes -> current.ids
            else -> emptySet()
        }
    val primaryId: NodeId? =
        when (val current = selection) {
            is EditorSelection.Node -> current.id
            is EditorSelection.Nodes -> current.primary
            else -> null
        }

    fun refuse(message: String) {
        refusal = message
    }

    fun commitMove(
        node: NodeId,
        target: DropTarget,
    ) {
        when (val result = session.move(node, target)) {
            is CommandResult.Ok -> {
                refusal = null
            }

            is CommandResult.Rejected -> {
                refuse(
                    result.reasons.firstOrNull()?.message
                        ?: "That slot does not accept this node.",
                )
            }
        }
    }

    fun onTreeKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (query.isNotBlank()) return false
        val primary: NodeId = primaryId ?: return false
        val index: DocumentIndex = DocumentIndex(document)
        val parentRef = index.parentOf(primary) ?: return false
        val siblings: List<NodeId> =
            document.nodes[parentRef.parentId]
                ?.slots
                ?.get(parentRef.slot)
                .orEmpty()
        val at: Int = siblings.indexOf(primary)
        if (at < 0) return false
        val alt: Boolean = event.isAltPressed
        return when {
            alt && event.key == Key.DirectionDown && at < siblings.lastIndex -> {
                commitMove(
                    primary,
                    DropTarget(parentRef.parentId, parentRef.slot, at + 1),
                )
                true
            }

            alt && event.key == Key.DirectionUp && at > 0 -> {
                commitMove(
                    primary,
                    DropTarget(parentRef.parentId, parentRef.slot, at - 1),
                )
                true
            }

            alt && event.key == Key.DirectionRight && at > 0 -> {
                val previous: NodeId = siblings[at - 1]
                val into: DropTarget? =
                    session
                        .dropTargets(document.nodes[primary]?.type ?: return false)
                        .firstOrNull { it.parent == previous }
                if (into == null) {
                    refuse("The previous sibling is not a container for this node.")
                    true
                } else {
                    val count: Int =
                        document.nodes[previous]
                            ?.slots
                            ?.get(into.slot)
                            ?.size ?: 0
                    commitMove(primary, into.copy(index = count))
                    true
                }
            }

            alt && event.key == Key.DirectionLeft -> {
                val grand = index.parentOf(parentRef.parentId) ?: return false
                val grandSiblings: List<NodeId> =
                    document.nodes[grand.parentId]
                        ?.slots
                        ?.get(grand.slot)
                        .orEmpty()
                val parentAt: Int = grandSiblings.indexOf(parentRef.parentId)
                if (parentAt < 0) {
                    false
                } else {
                    commitMove(
                        primary,
                        DropTarget(grand.parentId, grand.slot, parentAt + 1),
                    )
                    true
                }
            }

            !alt && event.key == Key.DirectionDown -> {
                val rowsNow: List<TreeRow> = shownRows
                val atRow: Int = rowsNow.indexOfFirst { it.id == primary }
                val next: TreeRow? = rowsNow.getOrNull(atRow + 1)
                if (next == null) {
                    false
                } else {
                    session.select(EditorSelection.Node(next.id))
                    true
                }
            }

            !alt && event.key == Key.DirectionUp -> {
                val rowsNow: List<TreeRow> = shownRows
                val atRow: Int = rowsNow.indexOfFirst { it.id == primary }
                val previous: TreeRow? = rowsNow.getOrNull(atRow - 1)
                if (previous == null) {
                    false
                } else {
                    session.select(EditorSelection.Node(previous.id))
                    true
                }
            }

            else -> {
                false
            }
        }
    }

    Column(
        modifier
            .testTag("tree-pane")
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { onTreeKey(it) },
    ) {
        Text(
            text = activePage?.let { "Page: ${it.name} · ${it.route}" } ?: "No page",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("tree-page"),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { next ->
                query = next
                activePageId?.let { page -> queryByPage = queryByPage + (page to next) }
            },
            label = { Text("Search layers") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("tree-search"),
        )
        refusal?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("tree-refusal"),
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (rows.isEmpty() && query.isNotBlank()) {
                Text(
                    text = "No nodes match “$query”.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
            shownRows.forEachIndexed { position, row ->
                val drag = dragState
                if (drag != null && drag.target != null && drag.boundary == position) {
                    TreeInsertionLine(index = drag.target.index)
                }
                key(row.id) {
                    val node: Node = document.nodes[row.id] ?: return@forEachIndexed
                    val warnings: List<Diagnostic> = warningsByNode[row.id].orEmpty()
                    val isLocked: Boolean = session.isLockedNode(row.id)
                    val isHidden: Boolean = row.id in hidden
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(
                                    if (row.id in selectedIds) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                ).onGloballyPositioned { rowBounds[row.id] = it.boundsInRoot() }
                                .semantics(mergeDescendants = false) {
                                    selected = row.id in selectedIds
                                }.padding(start = (row.depth * 16).dp)
                                .pointerInput(row.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { offset ->
                                            val topLeft: Offset =
                                                rowBounds[row.id]?.topLeft ?: Offset.Zero
                                            if (session.isLockedNode(row.id)) {
                                                refuse("Locked nodes cannot be moved")
                                            } else {
                                                dragState =
                                                    treeDragAt(
                                                        document = document,
                                                        session = session,
                                                        rows = rows,
                                                        bounds = rowBounds,
                                                        node = row.id,
                                                        pointerRootY = topLeft.y + offset.y,
                                                    )
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val topLeft: Offset =
                                                rowBounds[row.id]?.topLeft ?: Offset.Zero
                                            dragState =
                                                treeDragAt(
                                                    document = document,
                                                    session = session,
                                                    rows = rows,
                                                    bounds = rowBounds,
                                                    node = row.id,
                                                    pointerRootY = topLeft.y + change.position.y,
                                                )
                                        },
                                        onDragEnd = {
                                            val drag = dragState
                                            dragState = null
                                            if (drag != null) {
                                                val target = drag.target
                                                if (target == null) {
                                                    refuse("That slot does not accept this node.")
                                                } else {
                                                    commitMove(drag.node, target)
                                                }
                                            }
                                        },
                                        onDragCancel = { dragState = null },
                                    )
                                }.combinedClickable(
                                    onClick = {
                                        session.select(EditorSelection.Node(row.id))
                                        focusRequester.requestFocus()
                                        refusal = null
                                    },
                                    onDoubleClick = {
                                        editingId = row.id
                                        editText = node.name ?: ""
                                    },
                                ).testTag("tree-row:${row.id.value}"),
                    ) {
                        if (row.hasChildren) {
                            IconButton(
                                onClick = {
                                    collapsed =
                                        if (row.id in collapsed) collapsed - row.id else collapsed + row.id
                                    activePageId?.let { page ->
                                        collapsedByPage = collapsedByPage + (page to collapsed)
                                    }
                                },
                                modifier = Modifier.size(48.dp).testTag("tree-expand:${row.id.value}"),
                            ) {
                                Icon(
                                    imageVector =
                                        if (row.expanded) Icons.Filled.ExpandMore else Icons.Filled.ChevronRight,
                                    contentDescription =
                                        if (row.expanded) {
                                            "Collapse ${treeLabel(
                                                node,
                                            )}"
                                        } else {
                                            "Expand ${treeLabel(node)}"
                                        },
                                )
                            }
                        } else {
                            Spacer(Modifier.width(48.dp))
                        }
                        if (editingId == row.id) {
                            OutlinedTextField(
                                value = editText,
                                onValueChange = { editText = it },
                                singleLine = true,
                                modifier =
                                    Modifier.weight(1f).heightIn(min = 48.dp).testTag("tree-rename-field"),
                                keyboardActions =
                                    androidx.compose.foundation.text.KeyboardActions(
                                        onDone = {
                                            val name: String? = editText.trim().ifEmpty { null }
                                            when (
                                                val result = session.renameNode(row.id, name)
                                            ) {
                                                is CommandResult.Ok -> {
                                                    refusal = null
                                                }

                                                is CommandResult.Rejected -> {
                                                    refuse(
                                                        result.reasons.firstOrNull()?.message
                                                            ?: "That name was refused.",
                                                    )
                                                }
                                            }
                                            editingId = null
                                        },
                                    ),
                                keyboardOptions =
                                    androidx.compose.foundation.text.KeyboardOptions(
                                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                                    ),
                            )
                        } else {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = treeLabel(node),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    color =
                                        if (isHidden) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                )
                                Text(
                                    text = node.type.value,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (warnings.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription =
                                    "${warnings.size} warning(s): ${warnings.first().message}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                session.setLocked(row.id, !isLocked)
                                if (!isLocked) refusal = null
                            },
                            modifier = Modifier.size(48.dp).testTag("tree-lock:${row.id.value}"),
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription =
                                    if (isLocked) "Unlock ${treeLabel(node)}" else "Lock ${treeLabel(node)}",
                            )
                        }
                        IconButton(
                            onClick = { session.setHidden(row.id, !isHidden) },
                            modifier = Modifier.size(48.dp).testTag("tree-hide:${row.id.value}"),
                        ) {
                            Icon(
                                imageVector =
                                    if (isHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription =
                                    if (isHidden) "Show ${treeLabel(node)}" else "Hide ${treeLabel(node)}",
                            )
                        }
                        IconButton(
                            onClick = {
                                editingId = row.id
                                editText = node.name ?: ""
                            },
                            modifier = Modifier.size(48.dp).testTag("tree-rename:${row.id.value}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Rename ${treeLabel(node)}",
                            )
                        }
                        IconButton(
                            onClick = {
                                when (val result = session.remove(setOf(row.id))) {
                                    is CommandResult.Ok -> {
                                        refusal = null
                                    }

                                    is CommandResult.Rejected -> {
                                        refuse(
                                            result.reasons.firstOrNull()?.message
                                                ?: "This node cannot be deleted.",
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.size(48.dp).testTag("tree-delete:${row.id.value}"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete ${treeLabel(node)}",
                            )
                        }
                    }
                }
            }
            val tailDrag = dragState
            if (tailDrag != null && tailDrag.target != null && tailDrag.boundary >= shownRows.size) {
                TreeInsertionLine(index = tailDrag.target.index)
            }
        }
    }
}

@Composable
private fun TreeInsertionLine(index: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 3.dp)
            .background(MaterialTheme.colorScheme.primary)
            .semantics(mergeDescendants = true) {
                contentDescription = "insertion-index-$index"
            }.testTag("tree-insertion-line"),
    )
}

/**
 * The drag state for a pointer at root-Y [pointerRootY] over [rows] minus the dragged subtree:
 * the boundary (insertion position in that shortened list) and the slot it names, or null
 * when the slot is illegal for the dragged type or inside its own subtree.
 */
private fun treeDragAt(
    document: UiDocument,
    session: EditorSession,
    rows: List<TreeRow>,
    bounds: Map<NodeId, Rect>,
    node: NodeId,
    pointerRootY: Float,
): TreeDrag {
    val draggedAt: Int = rows.indexOfFirst { it.id == node }
    val depth: Int = rows.getOrNull(draggedAt)?.depth ?: 0
    val subtreeIds: Set<NodeId> =
        rows
            .drop(draggedAt)
            .takeWhile { it.depth >= depth }
            .map { it.id }
            .toSet()
    val rest: List<TreeRow> = rows.filter { it.id !in subtreeIds }
    var boundary: Int = rest.size
    for ((index, row) in rest.withIndex()) {
        val box: Rect = bounds[row.id] ?: continue
        if (pointerRootY < box.center.y) {
            boundary = index
            break
        }
    }
    val anchor: TreeRow? = rest.getOrNull(boundary) ?: rest.lastOrNull()
    val parentRef =
        anchor?.let { DocumentIndex(document).parentOf(it.id) }
    val own: Set<NodeId> = subtreeOf(document, node)
    val nodeType = document.nodes[node]?.type
    val target: DropTarget? =
        if (parentRef == null || nodeType == null) {
            null
        } else {
            val legal: DropTarget? =
                session.dropTargets(nodeType).firstOrNull {
                    it.parent == parentRef.parentId && it.slot == parentRef.slot
                }
            if (legal == null || parentRef.parentId in own) {
                null
            } else {
                val realSiblings: List<NodeId> =
                    document.nodes[parentRef.parentId]
                        ?.slots
                        ?.get(parentRef.slot)
                        .orEmpty()
                        .filter { it != node }
                val index: Int =
                    if (boundary < rest.size) {
                        realSiblings.indexOf(rest[boundary].id).coerceAtLeast(0)
                    } else {
                        realSiblings.size
                    }
                legal.copy(index = index.coerceIn(0, realSiblings.size))
            }
        }
    return TreeDrag(node = node, boundary = boundary, target = target)
}

/**
 * [rows] with the dragged subtree lifted out and reinserted at the drag boundary, depths
 * rebased to the target parent in [document] — the preview the drop will commit.
 */
private fun previewTreeRows(
    rows: List<TreeRow>,
    drag: TreeDrag,
): List<TreeRow> {
    val target: DropTarget = drag.target ?: return rows
    val at: Int = rows.indexOfFirst { it.id == drag.node }
    if (at < 0) return rows
    val depth: Int = rows[at].depth
    val subtree: List<TreeRow> = rows.drop(at).takeWhile { it.depth >= depth }
    val rest: List<TreeRow> = rows.filter { row -> subtree.none { it.id == row.id } }
    val parentRow: TreeRow? = rest.firstOrNull { it.id == target.parent }
    val newDepth: Int = (parentRow?.depth ?: -1) + 1
    val shift: Int = newDepth - depth
    val moved: List<TreeRow> =
        subtree.map { it.copy(depth = it.depth + shift) }
    val boundary: Int = drag.boundary.coerceIn(0, rest.size)
    return rest.subList(0, boundary) + moved + rest.subList(boundary, rest.size)
}
