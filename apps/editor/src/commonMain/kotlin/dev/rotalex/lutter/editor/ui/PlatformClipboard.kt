package dev.rotalex.lutter.editor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import dev.rotalex.lutter.editor.EditorClipboard

/**
 * The platform clipboard behind [EditorClipboard]: the OS clipboard on every target the
 * editor ships for, reached through Compose's common clipboard manager.
 *
 * This is the one place the session's copy/cut/paste touches the operating system, and it
 * exists in the UI layer for the reason the registry's commands take an `EditorClipboard`
 * rather than reading a composable themselves: a command proven through a window is a
 * command proven nowhere. `remember`ed on the manager so a shell holds one instance for its
 * lifetime, and a second window is a second instance over the same OS clipboard — which is
 * the whole point of carrying subtrees as text.
 *
 * `LocalClipboardManager` is deprecated in favour of the suspending clipboard API; the
 * registry's commands are synchronous by design (a key press answers whether it acted), so
 * the deprecated synchronous surface is the one that fits, suppressed narrowly here rather
 * than re-plumbing command execution around suspension for one call.
 */
@Suppress("DEPRECATION")
@Composable
internal fun rememberEditorClipboard(): EditorClipboard {
    val manager = LocalClipboardManager.current
    return remember(manager) {
        object : EditorClipboard {
            override fun writeText(text: String): Unit {
                manager.setText(AnnotatedString(text))
            }

            override fun readText(): String? = manager.getText()?.text
        }
    }
}
