package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.ActionChoice
import dev.rotalex.lutter.editor.ActionGraph
import dev.rotalex.lutter.editor.ActionRow
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.actionChoices
import dev.rotalex.lutter.editor.actionGraph
import dev.rotalex.lutter.editor.rows
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId

/**
 * The selected node's handlers, one step per row, with a `+` wherever a step may go.
 *
 * ### Why rows and not a node-and-wire graph
 *
 * A handler is an ordered sequence with named branches, and the interpreter runs it in that order.
 * A free graph would draw edges the interpreter does not have and would need an execution model
 * invented to justify them — so the picture is the sequence: rows top to bottom, a branch's rows
 * indented under the step that owns them, and a `+` in every gap (PLAN §32 18.7's "not in scope").
 *
 * ### Where the arithmetic lives
 *
 * `ActionGraph` flattens and addresses, `ActionGraph.rows()` orders, and this composable only draws
 * and dispatches. Every edit is one of the engine's four step commands, dispatched through
 * [EditorSession.dispatch] like every other edit, so the undo entry, the patch and the refusal
 * message are the ones the rest of the editor already produces — the pane adds no mutation path.
 *
 * ### Why the event is picked here and not in the inspector
 *
 * A node declares which events it has (`ComponentSpec.events`), and the document may already bind
 * some of them. The chips are the union: what the component offers, plus any handler the document
 * carries for an event the schema does not list, so a document that binds `onLongClick` is still
 * editable rather than hidden.
 */
@Composable
internal fun ActionPane(
    session: EditorSession,
    selected: NodeId?,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.colorScheme
    // The document is a `StateFlow`, not a Compose state: reading `session.document` would give the
    // pane a value it never re-reads after a command, so the row it just inserted would not appear
    // until something else recomposed the frame. Subscribing here is what makes the pane show the
    // document it edited — the same subscription the canvas and the code pane make.
    val state by session.controller.state.collectAsState()
    val document: UiDocument = state.document
    val node: Node? = selected?.let { document.nodes[it] }
    if (node == null) {
        Text(
            text = "Select a node to give it actions.",
            color = theme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.background(theme.surface).padding(12.dp),
        )
        return
    }

    val declared: List<EventKey> = session.schema.components[node.type]?.events?.map { it.key }.orEmpty()
    val events: List<EventKey> = (node.events.keys + declared).distinct()
    if (events.isEmpty()) {
        Text(
            text = "${node.type.value} declares no events.",
            color = theme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.background(theme.surface).padding(12.dp),
        )
        return
    }

    var chosen by remember(node.id) { mutableStateOf<EventKey?>(null) }
    val event: EventKey = chosen?.takeIf { it in events } ?: events.first()
    // The selection is an address, not an index, so it survives an edit above it and clears when
    // the step it names is removed — `withSelection` decides both, and the pane only holds the
    // address it last clicked.
    var picked by remember(node.id, event) { mutableStateOf<String?>(null) }
    val graph: ActionGraph = remember(node.id, event, document) {
        actionGraph(event, node.events[event] ?: ActionSequence(emptyList()))
    }.withSelection(picked)
    val choices: List<ActionChoice> = remember(session.schema) { actionChoices(session.schema) }
    var failure by remember(node.id, event) { mutableStateOf<String?>(null) }

    Column(
        modifier
            .background(theme.surface)
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Actions", style = MaterialTheme.typography.titleMedium)
        Text(node.type.value, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            events.forEach { candidate ->
                FilterChip(
                    selected = candidate == event,
                    onClick = { chosen = candidate },
                    label = { Text(candidate.value) },
                    modifier = Modifier.testTag("action-event:${candidate.value}"),
                )
            }
        }

        graph.rows().forEach { row ->
            when (row) {
                is ActionRow.Branch -> Text(
                    text = row.name.value,
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(start = (12 * row.depth).dp, top = 4.dp),
                )

                is ActionRow.Slot -> SlotRow(
                    slot = row,
                    choices = choices,
                    onInsert = { choice ->
                        dispatch(
                            session,
                            Command.InsertStep(node.id, event, row.slot.path, row.slot.index, ActionStep(choice.id)),
                            "Insert ${choice.title}",
                        ) { failure = it }
                    },
                )

                is ActionRow.Step -> StepRow(
                    row = row,
                    graph = graph,
                    choices = choices,
                    selected = graph.selection == row.node.address,
                    onSelect = { picked = if (picked == row.node.address) null else row.node.address },
                    onMove = { target ->
                        dispatch(
                            session,
                            Command.MoveStep(node.id, event, row.node.path, target.split('.')),
                            "Move step",
                        ) { failure = it }
                    },
                    onRemove = {
                        dispatch(session, Command.RemoveStep(node.id, event, row.node.path), "Remove step") {
                            failure = it
                        }
                    },
                    onWrap = { choice ->
                        val branch = choice.wrapBranch ?: return@StepRow
                        dispatch(
                            session,
                            Command.WrapInBranch(node.id, event, row.node.path, 1, choice.id, branch),
                            "Wrap in ${choice.title}",
                        ) { failure = it }
                    },
                )
            }
        }

        failure?.let { message ->
            Text(
                text = message,
                color = theme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("action-error").padding(top = 8.dp),
            )
        }
    }
}

/** One insertion point: the `+`, and the picker it opens. */
@Composable
private fun SlotRow(
    slot: ActionRow.Slot,
    choices: List<ActionChoice>,
    onInsert: (ActionChoice) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (12 * slot.depth).dp),
    ) {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.testTag("action-slot:${slot.slot.address}"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add step", modifier = Modifier.size(16.dp))
            Text("Step", style = MaterialTheme.typography.labelMedium)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.title) },
                    onClick = {
                        open = false
                        onInsert(choice)
                    },
                    modifier = Modifier.testTag("action-choice:${choice.id.value}"),
                )
            }
        }
    }
}

/**
 * One step: what it invokes, and the four things a row can do to it.
 *
 * The arrows are the move command with the sibling's address, so "up" and "down" are the same edit
 * as a drag onto the neighbouring gap — and they are disabled at the ends rather than refused,
 * because a button that cannot act should not offer to.
 */
@Composable
private fun StepRow(
    row: ActionRow.Step,
    graph: ActionGraph,
    choices: List<ActionChoice>,
    selected: Boolean,
    onSelect: () -> Unit,
    onMove: (String) -> Unit,
    onRemove: () -> Unit,
    onWrap: (ActionChoice) -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    val slot = graph.slot(row.node.address)
    val up: String? = slot?.takeIf { it.index > 0 }?.let { current ->
        graph.slots.firstOrNull { it.parent == current.parent && it.index == current.index - 1 }?.address
    }
    val down: String? = slot?.let { current ->
        graph.slots.firstOrNull { it.parent == current.parent && it.index == current.index + 1 }?.address
    }?.takeIf { graph.node(it) != null }
    val wrapChoice: ActionChoice? = choices.firstOrNull { it.wrapBranch != null }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) theme.secondaryContainer else theme.surface)
            .clickable(onClick = onSelect)
            .padding(start = (12 * row.node.depth).dp)
            .testTag("action-step:${row.node.address}"),
    ) {
        Text(
            text = row.node.action.value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = { up?.let(onMove) },
            enabled = up != null,
            modifier = Modifier.size(28.dp),
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
        }
        IconButton(
            onClick = { down?.let(onMove) },
            enabled = down != null,
            modifier = Modifier.size(28.dp),
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
        }
        if (wrapChoice != null) {
            TextButton(
                onClick = { onWrap(wrapChoice) },
                modifier = Modifier.testTag("action-wrap:${row.node.address}"),
            ) {
                Text(wrapChoice.title, style = MaterialTheme.typography.labelMedium)
            }
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(28.dp).testTag("action-remove:${row.node.address}"),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Remove step", tint = theme.error)
        }
    }
}

/** Runs one step command and reports a refusal under the rows instead of swallowing it. */
private fun dispatch(
    session: EditorSession,
    command: Command,
    label: String,
    onFailure: (String) -> Unit,
) {
    when (val result = session.dispatch(command, label)) {
        is CommandResult.Ok -> Unit
        is CommandResult.Rejected -> onFailure(result.reasons.joinToString("; ") { it.message })
    }
}
