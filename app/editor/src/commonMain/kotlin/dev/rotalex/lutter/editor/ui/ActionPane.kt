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
import androidx.compose.material3.LocalContentColor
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
import dev.rotalex.lutter.editor.ActionNode
import dev.rotalex.lutter.editor.ActionRow
import dev.rotalex.lutter.editor.ArgField
import dev.rotalex.lutter.editor.ArgKind
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PropertyText
import dev.rotalex.lutter.editor.PropertyWrite
import dev.rotalex.lutter.editor.actionChoices
import dev.rotalex.lutter.editor.actionGraph
import dev.rotalex.lutter.editor.argFields
import dev.rotalex.lutter.editor.findings
import dev.rotalex.lutter.editor.stateNamed
import dev.rotalex.lutter.editor.calleeName
import dev.rotalex.lutter.editor.literalValue
import dev.rotalex.lutter.editor.positionalItems
import dev.rotalex.lutter.editor.positionalValue
import dev.rotalex.lutter.editor.rows
import dev.rotalex.lutter.editor.stateReference
import dev.rotalex.lutter.editor.valueText
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.index.NodeOwner
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.action.ActionSpec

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
    preview: EditorPreview,
    selected: NodeId?,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.colorScheme
    // The document is a `StateFlow`, not a Compose state: reading `session.document` would give the
    // pane a value it never re-reads after a command, so the row it just inserted would not appear
    // until something else recomposed the frame. Subscribing here is what makes the pane show the
    // document it edited — the same subscription the canvas and the code pane make.
    val state by session.controller.state.collectAsState()
    // Collected here rather than by the shell, for the reason `CanvasArea` collects it here: a
    // preview state changes on every keystroke, and only this pane can see the change.
    val previewState by preview.state.collectAsState()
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
    // A finding carries an analysis path, which *is* an address here — so the step a pass-6
    // finding names is the one it draws on, with no second scheme to keep in step (T6).
    val findings: Map<String, List<Diagnostic>> = graph.findings(previewState.findings(), node.id)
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
                    findings = findings[row.node.address].orEmpty(),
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

        graph.selected()?.let { step ->
            // `session.schema` binds the actions registry to `ActionSpec`, so the lookup is
            // already the spec: no cast, and no second null test to warn about.
            session.schema.actions[step.action]?.let { spec ->
                ArgumentSection(
                    session = session,
                    document = document,
                    node = node,
                    event = event,
                    step = step,
                    spec = spec,
                    states = statesInScope(document, node.id),
                    onFailure = { failure = it },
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

/**
 * The selected step's arguments, one field per argument its action declares.
 *
 * ### Driven by the spec, never by a list of known actions
 *
 * `argFields` reads `ActionSpec.params` and `ActionSpec.argRules`, so a plugin action registered in
 * the schema gets its fields with no editor change — which is the test the registry-driven case in
 * `ActionArgumentsTest` asserts. What the spec cannot say is *which* declaration types a value, so
 * this composable supplies the document: the states in scope for the picker, the declaration a
 * `TargetValue` is typed by, and the callee signature a positional list is filled from.
 *
 * ### Why the fields commit on focus loss
 *
 * The same rule the inspector's property fields follow: an argument is an expression, and parsing
 * on every keystroke would report half of one as a refusal. A commit that changes nothing is
 * skipped, so leaving a field alone writes no undo entry.
 */
@Composable
private fun ArgumentSection(
    session: EditorSession,
    document: UiDocument,
    node: Node,
    event: EventKey,
    step: ActionNode,
    spec: ActionSpec,
    states: List<StateDecl>,
    onFailure: (String) -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    val fields: List<ArgField> = remember(spec, step.args) { argFields(spec, step.args) }
    Text(
        text = "Arguments",
        style = MaterialTheme.typography.labelLarge,
        color = theme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (fields.isEmpty()) {
        Text(
            text = "${spec.metadata.displayName} takes no arguments.",
            style = MaterialTheme.typography.bodySmall,
            color = theme.onSurfaceVariant,
        )
        return
    }

    fields.forEach { field ->
        val address = step.address
        val tag = "action-arg:$address:${field.key.value}"
        when (field.kind) {
            ArgKind.Literal -> LiteralArg(
                tag = tag,
                label = field.label(),
                value = field.value,
                clearable = !field.required && field.value != null,
                onClear = {
                    dispatch(session, Command.SetStepArg(node.id, event, step.path, field.key, null), "Clear argument") {
                        onFailure(it)
                    }
                },
                onCommit = { text -> commit(session, node.id, event, step.path, field.key, text, onFailure) },
            )

            ArgKind.State -> StateArg(
                tag = tag,
                label = field.label(),
                states = states,
                current = stateNamed(field.value),
                onPick = { id ->
                    dispatch(
                        session,
                        Command.SetStepArg(node.id, event, step.path, field.key, stateReference(id)),
                        "Set ${field.key.value}",
                    ) { onFailure(it) }
                },
            )

            ArgKind.Positional -> PositionalArgs(
                session = session,
                node = node,
                event = event,
                step = step,
                field = field,
                callee = field.callee?.let { calleeName(step.args, it) },
                document = document,
                onFailure = onFailure,
            )
        }
    }
}

/** A field's label: its key, and a star when the step is invalid without it. */
private fun ArgField.label(): String = key.value + if (required) " *" else ""

/** One literal argument: a text field, and a clear button when the argument is optional. */
@Composable
private fun LiteralArg(
    tag: String,
    label: String,
    value: PropertyValue?,
    clearable: Boolean,
    onClear: () -> Unit,
    onCommit: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        CommitField(
            tag = tag,
            label = label,
            initial = value?.let { PropertyText.of(it) }.orEmpty(),
            modifier = Modifier.weight(1f),
            onCommit = onCommit,
        )
        if (clearable) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp).testTag("$tag:clear")) {
                Icon(Icons.Filled.Close, contentDescription = "Clear $label", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/**
 * One argument that names a state: a picker, because a state reference is not text.
 *
 * The value written is `Computed(Expr.Ref(RefTarget.State(id)))` — a reference, never the state's
 * value, which is the difference `ArgShape.StateRef`'s KDoc is about. Writing the reference by hand
 * would be legal and unreadable, so the picker is the only way this pane offers.
 */
@Composable
private fun StateArg(
    tag: String,
    label: String,
    states: List<StateDecl>,
    current: StateId?,
    onPick: (StateId) -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    var open by remember(tag) { mutableStateOf(false) }
    val chosen = states.firstOrNull { it.id == current }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.weight(1f).testTag(tag),
        ) {
            Text(
                text = "$label: ${chosen?.name ?: "choose a state"}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (chosen == null) theme.error else theme.onSurface,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (states.isEmpty()) {
                DropdownMenuItem(text = { Text("This page declares no state") }, onClick = { open = false })
            }
            states.forEach { state ->
                DropdownMenuItem(
                    text = { Text(state.name) },
                    onClick = {
                        open = false
                        onPick(state.id)
                    },
                    modifier = Modifier.testTag("$tag:state:${state.id.value}"),
                )
            }
        }
    }
}

/**
 * A positional argument: one field per parameter of the callee the step names.
 *
 * The signature is the document's, not the schema's: `host.call` names a `HostFunctionDecl`, and
 * its parameter list is what types each position. A callee the document does not declare gets no
 * fields — the analysis reports the dangling name, and inventing positions here would type them
 * against a declaration that does not exist.
 */
@Composable
private fun PositionalArgs(
    session: EditorSession,
    node: Node,
    event: EventKey,
    step: ActionNode,
    field: ArgField,
    callee: String?,
    document: UiDocument,
    onFailure: (String) -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    val declaration = callee?.let { name -> document.hostFunctions.firstOrNull { it.name == name } }
    if (declaration == null) {
        Text(
            text = "${field.key.value}: ${callee?.let { "'$it' is not declared by this document" } ?: "no callee named"}",
            style = MaterialTheme.typography.bodySmall,
            color = theme.error,
        )
        return
    }
    // An absent argument is an empty list — the state an insert leaves it in — while a list
    // written as an expression has items only at run time, so the pane shows neither fields nor
    // an invitation to rewrite it.
    val items: List<Value>? = if (field.value == null) emptyList() else positionalItems(field.value)
    if (items == null) {
        Text(
            text = "${field.key.value} is written as an expression; clear it to fill its arguments one by one.",
            style = MaterialTheme.typography.bodySmall,
            color = theme.onSurfaceVariant,
        )
        return
    }

    declaration.params.forEachIndexed { index, param ->
        CommitField(
            tag = "action-arg:${step.address}:${field.key.value}:$index",
            label = "${field.key.value}.${param.name.value}",
            initial = items.getOrNull(index)?.let { valueText(it) }.orEmpty(),
            modifier = Modifier.fillMaxWidth(),
            onCommit = { text ->
                val written = literalValue(text)
                if (written == null) {
                    onFailure("'${param.name.value}' takes a literal value")
                } else if (items.size < index) {
                    onFailure("fill '${declaration.params[index - 1].name.value}' before '${param.name.value}'")
                } else {
                    // The list is written up to the position just filled and no further: an item
                    // past the end of what was filled would have to be invented, and the analysis
                    // reports the arity until the remaining fields are filled in order.
                    val next = (0..index).map { position ->
                        if (position == index) written else items[position]
                    }
                    dispatch(
                        session,
                        Command.SetStepArg(node.id, event, step.path, field.key, positionalValue(next)),
                        "Set ${field.key.value}",
                    ) { onFailure(it) }
                }
            },
        )
    }
}

/** Parses one argument's text and dispatches the write, reporting a refusal as a message. */
private fun commit(
    session: EditorSession,
    node: NodeId,
    event: EventKey,
    at: List<String>,
    key: PropertyKey,
    text: String,
    onFailure: (String) -> Unit,
) {
    when (val write = session.setStepArg(node, event, at, key, text)) {
        is PropertyWrite.Unparseable -> onFailure(write.message)
        is PropertyWrite.Refused -> onFailure(write.reasons.joinToString("; ") { it.message })
        is PropertyWrite.Applied -> Unit
    }
}

/** The states a step in [node] may name: its page's own, then the app's. */
private fun statesInScope(document: UiDocument, node: NodeId): List<StateDecl> {
    val owner = DocumentIndex(document).ownerOf(node)
    val local: List<StateDecl> = when (owner) {
        is NodeOwner.Page -> document.pages[owner.id]?.state.orEmpty()
        is NodeOwner.Component -> document.components[owner.id]?.state.orEmpty()
        null -> emptyList()
    }
    return local + document.appState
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
    findings: List<Diagnostic>,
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
    // The wrap gesture is the conditional's: flow.await also carries branches, but wrapping
    // a step into its then arm would bury the step past the call it was meant to await.
    val wrapChoice: ActionChoice? = choices.firstOrNull { it.id.value == "flow.if" }
        ?: choices.firstOrNull { it.wrapBranch != null }

    val failed = findings.any { it.severity == Severity.Error }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) theme.secondaryContainer else theme.surface),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(start = (12 * row.node.depth).dp)
                .testTag("action-step:${row.node.address}"),
        ) {
            // The label is the selection target as well as the name: at a phone's width the row is
            // crowded by its four buttons, and a tap meant for the step landed on one of them.
            Text(
                text = row.node.action.value,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    failed -> theme.error
                    findings.isNotEmpty() -> theme.tertiary
                    else -> LocalContentColor.current
                },
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onSelect)
                    .testTag("action-step-select:${row.node.address}"),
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
        // One line per step, not one per finding: two messages on the same step are one sentence a
        // reader can act on, and a test that looks for the step finds exactly one node.
        if (findings.isNotEmpty()) {
            Text(
                text = findings.joinToString("; ") { it.message },
                color = if (failed) theme.error else theme.tertiary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(start = (12 * row.node.depth + 12).dp, bottom = 4.dp)
                    .testTag("action-step-finding:${row.node.address}"),
            )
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
