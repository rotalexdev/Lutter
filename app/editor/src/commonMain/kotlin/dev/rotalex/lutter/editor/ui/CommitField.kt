package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * A text field with a local draft, committed when it loses focus or the keyboard says done.
 *
 * The draft is the field's, the document is the truth. [LaunchedEffect] adopts a value something
 * else wrote — an undo, a different step's edit, a declaration the panel rewrote — but never
 * while the author is typing, because adopting mid-keystroke would delete what they wrote.
 *
 * Shared by the two panels that edit a document value as text: the argument editor, where the
 * text is one step's argument, and the state panel, where it is a declaration's opening value.
 * Duplicating it would be two copies of the commit rule that a host test cannot tell apart
 * until they disagree — and the rule is not obvious: `sent` exists so an unchanged draft never
 * produces a command, which is what keeps the undo stack free of no-op edits.
 */
@Composable
internal fun CommitField(
    tag: String,
    label: String,
    initial: String,
    modifier: Modifier = Modifier,
    onCommit: (String) -> Unit,
) {
    val focus = remember(tag) { mutableStateOf(false) }
    var text by remember(tag) { mutableStateOf(initial) }
    var sent by remember(tag) { mutableStateOf(initial) }

    LaunchedEffect(tag, initial) {
        if (!focus.value) {
            text = initial
            sent = initial
        }
    }

    fun commit() {
        if (!isNewEdit(sent, text)) return
        onCommit(text)
        sent = text
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = modifier
                .onFocusChanged {
                    focus.value = it.isFocused
                    if (!it.isFocused) commit()
                }
                .testTag(tag),
        )
    }
}
