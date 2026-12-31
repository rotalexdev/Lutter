package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.StructuralDialogKind
import dev.rotalex.lutter.editor.StructuralWrapOption
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.NodeId

/**
 * The shell's structural dialog host: the dialogs a parameterized registry command opens.
 *
 * The registry decides *that* a dialog opens (see `EditorCommandState.onStructuralDialog`);
 * this host decides what it contains. Confirming dispatches exactly one command through the
 * session and closes on success; a refusal the planner hands back stays open with the
 * planner's own sentence, and cancelling — the dismiss button, the scrim, Escape — writes
 * nothing at all. That symmetry is the undo discipline applied to dialogs: one perceived
 * edit, one command, zero on cancel.
 *
 * Every target is at least 48dp high: these dialogs are the compact surface's structural
 * editing, and a phone thumb gets the same targets the expanded window does.
 *
 * Each dialog's content is a separate composable ([WrapDialogContent] and its siblings) so
 * the golden tests can render the very same content inside a sized host — a 390dp compact
 * box included — instead of capturing the dialog's own popup window, whose size says
 * nothing about the width the content was laid out at.
 */
@Composable
internal fun StructuralDialogHost(
    session: EditorSession,
    kind: StructuralDialogKind,
    node: NodeId?,
    onDismiss: () -> Unit,
    compact: Boolean = false,
) {
    when (kind) {
        StructuralDialogKind.Wrap -> if (node != null) WrapDialog(session, node, onDismiss)
        StructuralDialogKind.Rename -> if (node != null) RenameDialog(session, node, onDismiss)
        StructuralDialogKind.Extract -> if (node != null) ExtractDialog(session, node, onDismiss)
        StructuralDialogKind.Components -> ComponentEditorDialog(session, onDismiss, compact)
        StructuralDialogKind.Themes -> ThemeEditorDialog(session, onDismiss, compact)
    }
}

@Composable
private fun WrapDialog(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        text = { WrapDialogContent(session, node, onDismiss) },
    )
}

/** The wrap dialog's whole content: title, options, refusal, and its buttons. */
@Composable
internal fun WrapDialogContent(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    val options: List<StructuralWrapOption> =
        remember(node, session.document) { session.wrapOptions(node) }
    var selected: Int by remember(options) { mutableStateOf(options.indexOfFirst { it.reason == null }) }
    var refusal: String? by remember { mutableStateOf(null) }

    Column {
        Text(
            text = "Wrap node",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Text(
                text = "Choose a wrapper for the selected node.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            options.forEachIndexed { index, option ->
                val legal: Boolean = option.reason == null
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = legal) { selected = index }
                            .padding(vertical = 4.dp)
                            .testTag("structural-wrap-option:${option.wrapper.value}:${option.slot.value}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected == index,
                        onClick = { if (legal) selected = index },
                        enabled = legal,
                    )
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text(
                            text = "${option.wrapper.value} · ${option.slot.value}",
                            style = MaterialTheme.typography.bodyLarge,
                            color =
                                if (legal) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                        )
                        option.reason?.let { reason ->
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            RefusalText(refusal, "structural-wrap-refusal")
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-wrap-cancel"),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val option: StructuralWrapOption? = options.getOrNull(selected)
                    if (option != null) {
                        when (val result = session.wrap(node, option.wrapper, option.slot)) {
                            is CommandResult.Ok -> onDismiss()
                            is CommandResult.Rejected -> refusal = result.reasons.joinToString("\n") { it.message }
                        }
                    }
                },
                enabled = selected >= 0,
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-wrap-confirm"),
            ) {
                Text("Wrap")
            }
        }
    }
}

@Composable
private fun RenameDialog(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        text = { RenameDialogContent(session, node, onDismiss) },
    )
}

/** The rename dialog's whole content: title, field, refusal, and its buttons. */
@Composable
internal fun RenameDialogContent(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    val current: String? = session.document.nodes[node]?.name
    var draft: String by remember(node) { mutableStateOf(current ?: "") }
    var refusal: String? by remember { mutableStateOf(null) }

    Column {
        Text(
            text = "Rename node",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("structural-rename-field"),
        )
        Text(
            text = "Leave empty to clear the label.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        RefusalText(refusal, "structural-rename-refusal")
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-rename-cancel"),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    when (val result = session.renameNode(node, draft.ifEmpty { null })) {
                        is CommandResult.Ok -> onDismiss()
                        is CommandResult.Rejected -> refusal = result.reasons.joinToString("\n") { it.message }
                    }
                },
                enabled = draft != (current ?: ""),
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-rename-confirm"),
            ) {
                Text("Rename")
            }
        }
    }
}

@Composable
private fun ExtractDialog(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        text = { ExtractDialogContent(session, node, onDismiss) },
    )
}

/** The extract dialog's whole content: title, field, validation, refusal, and its buttons. */
@Composable
internal fun ExtractDialogContent(
    session: EditorSession,
    node: NodeId,
    onDismiss: () -> Unit,
) {
    var name: String by remember(node) { mutableStateOf("") }
    var refusal: String? by remember { mutableStateOf(null) }
    val validation: String? = extractNameProblem(session, name)

    Column {
        Text(
            text = "Extract component",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Component name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("structural-extract-field"),
        )
        Text(
            text = validation ?: "The selected node becomes the component's body.",
            style = MaterialTheme.typography.bodySmall,
            color =
                if (validation == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            modifier = Modifier.padding(top = 8.dp).testTag("structural-extract-validation"),
        )
        RefusalText(refusal, "structural-extract-refusal")
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-extract-cancel"),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    when (val result = session.extractComponent(node, name)) {
                        is CommandResult.Ok -> onDismiss()
                        is CommandResult.Rejected -> refusal = result.reasons.joinToString("\n") { it.message }
                    }
                },
                enabled = name.isNotEmpty() && validation == null,
                modifier = Modifier.heightIn(min = 48.dp).testTag("structural-extract-confirm"),
            ) {
                Text("Extract")
            }
        }
    }
}

/** The refusal [refusal] in error colour, or nothing when the last dispatch has not spoken. */
@Composable
private fun RefusalText(
    refusal: String?,
    tag: String,
) {
    refusal?.let { message ->
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp).testTag(tag),
        )
    }
}

/**
 * Why [name] cannot be extracted yet, or null when it can.
 *
 * The two checks the dialog can answer from the document in front of it — the name must be
 * a Kotlin identifier (a component's name is emitted as one) and must not collide with a
 * declaration the document already holds. Both sentences are the planner's own, so the
 * dialog and a refused dispatch say the same thing; the planner remains the backstop for
 * everything this cannot see (a body inside a component, a dangling iteration item).
 */
private fun extractNameProblem(
    session: EditorSession,
    name: String,
): String? {
    if (name.isEmpty()) return null
    if (!COMPONENT_IDENTIFIER.matches(name)) {
        return "'$name' is not a Kotlin identifier, and a component's name is emitted as one"
    }
    if (ComponentDeclId(name) in session.document.components) {
        return "the document already declares a component named '$name'"
    }
    return null
}

/** The name shape a component declaration requires: the planner's identifier, mirrored. */
private val COMPONENT_IDENTIFIER: Regex = Regex("[A-Za-z][A-Za-z0-9_]*")
