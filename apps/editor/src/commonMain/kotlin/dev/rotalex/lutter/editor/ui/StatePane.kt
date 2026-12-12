package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.InitialEdit
import dev.rotalex.lutter.editor.PropertyWrite
import dev.rotalex.lutter.editor.StateEditor
import dev.rotalex.lutter.editor.initialEdit
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value

/**
 * The page's state declarations, with the opening value edited by the inspector's own literal
 * editor.
 *
 * ### What the panel is for, and what it is not
 *
 * state is the thing an action reads and writes, so a document whose handlers set a
 * value that nothing declares is a document nobody can run. This panel is where the declaration
 * is made: a name, a type from [StateEditor.types], and an opening value. A *derived* value and
 * an `external` adapter are two more ways a declaration gets its value, and neither is here —
 * both need an expression editor and a host-function picker of their own, which is a work unit
 * this panel does not pretend to be.
 *
 * ### The page is the selection's, and the panel says so
 *
 * Which page is being edited is answered by [StateEditor.page] from the selection, and a
 * fallback heading is shown when nothing is selected — a panel whose heading named one screen
 * while it edited another would be worse than one with no heading at all.
 *
 * ### Every edit is a command
 *
 * Add, change the opening value and remove are [EditorSession.putState] and
 * [EditorSession.removeState], so undo, the patch and the refusal message come from the engine.
 * The only local state is the draft of the add form, which is not document state until the
 * button says it is.
 */
@Composable
internal fun StatePane(
    session: EditorSession,
    selected: NodeId?,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.colorScheme

    val state by session.controller.state.collectAsState()
    val document: UiDocument = state.document
    val page: Page? = StateEditor.page(document, selected)
    if (page == null) {
        Text(
            text = "This document has no pages, so it has nowhere to declare state.",
            color = theme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.background(theme.surface).padding(12.dp),
        )
        return
    }

    val rows = StateEditor.rows(page.state)
    val fromSelection: Boolean = StateEditor.ownsSelection(document, selected, page)
    var name by remember(page.id) { mutableStateOf("") }
    var hostName by remember { mutableStateOf("") }
    var initial by remember(page.id) { mutableStateOf("") }
    var type by remember(page.id) { mutableStateOf<TypeRef>(TypeRef.Int32) }
    var failure by remember(page.id) { mutableStateOf<String?>(null) }

    fun report(write: PropertyWrite) {
        when (write) {
            is PropertyWrite.Applied -> failure = null
            is PropertyWrite.Refused -> failure = write.reasons.joinToString("; ") { it.message }
            is PropertyWrite.Unparseable -> failure = write.message
        }
    }

    fun add() {
        val trimmed: String = name.trim()
        if (trimmed.isEmpty()) {
            failure = "a declaration needs a name"
            return
        }
        val opening: Value? = when (val parsed = initialEdit(initial)) {
            is InitialEdit.Literal -> parsed.value
            InitialEdit.Absent -> null
            is InitialEdit.Unparseable -> {
                failure = parsed.message
                return
            }
        }
        val taken: List<StateId> = page.state.map { it.id } + document.appState.map { it.id }
        val id: StateId = StateEditor.freshId(trimmed, taken)
        report(session.putState(page.id, StateDecl(id = id, name = trimmed, type = type, initial = opening)))
        name = ""
        initial = ""
    }

    Column(
        modifier
            .background(theme.surface)
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("State", style = MaterialTheme.typography.titleMedium)
        Text(
            text = if (fromSelection) page.name else "${page.name} (nothing is selected)",
            style = MaterialTheme.typography.labelSmall,
            color = theme.onSurfaceVariant,
        )

        failure?.let {
            Text(it, color = theme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (rows.isEmpty()) {
            Text(
                text = "No state on this page yet.",
                color = theme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        rows.forEach { row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = row.decl.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("state-row:${row.decl.id}"),
                    )
                    Text(
                        text = row.typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                    )
                    CommitField(
                        tag = "state-initial:${row.decl.id}",
                        label = "opening value",
                        initial = row.initialText,
                        onCommit = { text ->
                            val parsed: InitialEdit = initialEdit(text)
                            when (parsed) {
                                is InitialEdit.Literal ->
                                    report(session.putState(page.id, row.decl.copy(initial = parsed.value)))

                                InitialEdit.Absent ->
                                    report(session.putState(page.id, row.decl.copy(initial = null)))

                                is InitialEdit.Unparseable -> failure = parsed.message
                            }
                        },
                    )
                }
                IconButton(
                    onClick = { report(session.removeState(page.id, row.decl.id)) },
                    modifier = Modifier.testTag("state-remove:${row.decl.id}"),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove ${row.decl.name}")
                }
            }
        }

        Text("New declaration", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("state-new-name"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            StateEditor.types.forEach { candidate ->
                FilterChip(
                    selected = candidate == type,
                    onClick = { type = candidate },
                    label = { Text(candidate.serialTag) },
                    modifier = Modifier.testTag("state-type:${candidate.serialTag}"),
                )
            }
        }
        OutlinedTextField(
            value = initial,
            onValueChange = { initial = it },
            label = { Text("opening value (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("state-new-initial"),
        )
        TextButton(onClick = { add() }, modifier = Modifier.testTag("state-add")) {
            Text("Add")
        }

        Text("Host functions", style = MaterialTheme.typography.titleMedium)
        if (document.hostFunctions.isEmpty()) {
            Text(
                text = "No host functions declared.",
                color = theme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        document.hostFunctions.forEach { decl ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = decl.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("hostfunction-row:${decl.name}"),
                    )
                    Text(
                        text = signatureOf(decl),
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { report(session.removeHostFunction(decl.name)) },
                    modifier = Modifier.testTag("hostfunction-remove:${decl.name}"),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove ${decl.name}")
                }
            }
        }
        Text("New host function", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = hostName,
            onValueChange = { hostName = it },
            label = { Text("name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("hostfunction-new-name"),
        )
        TextButton(
            onClick = {
                val trimmed = hostName.trim()
                if (trimmed.isEmpty()) {
                    failure = "a host function needs a name"
                    return@TextButton
                }
                report(session.declareHostFunction(HostFunctionDecl(trimmed, emptyList(), null)))
                hostName = ""
            },
            modifier = Modifier.testTag("hostfunction-add"),
        ) {
            Text("Add")
        }
    }
}

/** How a declaration reads as one line: its name, its parameters and what it returns. */
private fun signatureOf(decl: HostFunctionDecl): String {
    val params = decl.params.joinToString(", ") { "${it.name.value}: ${it.type.serialTag}" }
    val returns = decl.returns?.let { ": ${it.serialTag}" } ?: ""
    val suspend = if (decl.suspend) " (suspend)" else ""
    return "${decl.name}($params)$returns$suspend"
}
