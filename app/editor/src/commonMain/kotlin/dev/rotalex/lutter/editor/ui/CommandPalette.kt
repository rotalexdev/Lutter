package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.CommandRegistry
import dev.rotalex.lutter.editor.EditorCommand
import dev.rotalex.lutter.editor.EditorCommandState

/**
 * The editor's commands, filtered by a query, run from one list (D41).
 *
 * It is a view and not a second implementation: the rows come from [CommandRegistry], the run is
 * [EditorCommand.run], and the enablement is the same predicate the keymap consults — so a command
 * reached here and the same command reached by its shortcut cannot do different things. A command
 * that cannot run is **listed anyway**, greyed, with the sentence that says what would enable it: a
 * palette that hid it would teach nothing, and the whole point of enumerating the capabilities is
 * that a person can discover the state a capability needs.
 *
 * **Recents are a session's, not a document's.** They live in the shell's state and never enter the
 * document or its history: which command a person reached for last is not a fact about the app they
 * are building.
 *
 * The overlay handles its own keys — arrows to move, Enter to run, Escape to leave — because the
 * field has focus and the canvas's preview handler must not see them.
 */
@Composable
internal fun CommandPalette(
    state: EditorCommandState,
    recents: List<String>,
    onRun: (EditorCommand) -> Unit,
    onDismiss: () -> Unit,
) {
    var query: String by remember { mutableStateOf("") }
    val results: List<EditorCommand> = remember(query, recents) {
        val matched: List<EditorCommand> = CommandRegistry.search(query)
        if (query.isBlank()) {
            val recent: List<EditorCommand> = recents.mapNotNull { id -> CommandRegistry.byId(id) }
            recent + matched.filterNot { it in recent }
        } else {
            matched
        }
    }
    var active: Int by remember(query) { mutableStateOf(0) }
    val field: FocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    fun run(command: EditorCommand) {
        if (!command.enabled(state)) return
        onRun(command)
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.Escape -> {
                onDismiss()
                true
            }

            Key.Enter -> {
                results.getOrNull(active)?.let { run(it) }
                results.isNotEmpty()
            }

            Key.DirectionDown -> {
                if (results.isEmpty()) return false
                active = (active + 1) % results.size
                true
            }

            Key.DirectionUp -> {
                if (results.isEmpty()) return false
                active = (active + results.size - 1) % results.size
                true
            }

            else -> false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("command-palette")
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .onPreviewKeyEvent { event -> onKey(event) },
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(field)
                        .testTag("command-palette-query"),
                    singleLine = true,
                    placeholder = { Text("Type a command") },
                    shape = RoundedCornerShape(10.dp),
                )
                LazyColumn(
                    modifier = Modifier.padding(top = 8.dp).heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(results, key = { it.id }) { command ->
                        CommandRow(
                            command = command,
                            state = state,
                            active = command == results.getOrNull(active),
                            onRun = { run(command) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * One command: its title, its shortcut, and — when it cannot run — why.
 *
 * The shortcut sits on the title's line rather than centred, because a disabled entry's reason
 * wraps to two lines and a centred shortcut would drift into it; the reason takes the full width
 * under the title so a phone at 320dp can read it without a tooltip.
 */
@Composable
private fun CommandRow(
    command: EditorCommand,
    state: EditorCommandState,
    active: Boolean,
    onRun: () -> Unit,
) {
    val enabled: Boolean = command.enabled(state)
    val reason: String? = if (enabled) null else command.reason(state)
    val tint: Color = when {
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        enabled -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("command-palette:${command.id}")
            .background(
                color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled, onClick = onRun)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = command.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
            )
            Text(
                text = command.shortcuts.first().label,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        reason?.let { sentence ->
            Text(
                text = sentence,
                modifier = Modifier.testTag("command-palette-reason:${command.id}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
