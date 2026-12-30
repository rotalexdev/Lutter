package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.CodeBaseline
import dev.rotalex.lutter.editor.CodeView
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.generatedCode

/**
 * The document as the Kotlin it becomes: read-only, synchronized both ways.
 *
 * ### Why it exists
 *
 * The editor's promise is that a document *is* an app. Until this screen there was no way to see
 * that from inside the editor — you had to run the CLI or read the acceptance test — so the
 * promise was true and invisible, which for a person holding a phone is the same as absent.
 *
 * ### What it is not
 *
 * It is not an editor of the generated code, and it must never become one: the document is the
 * source and the Kotlin is a projection of it. Lines are tappable back to their nodes through
 * the trace, files are browsable through a selector, and copy actions report honestly — but
 * nothing here edits generated text.
 *
 * ### Why the files are generated here and not streamed
 *
 * The generator is a pure function of the document and takes milliseconds on the documents
 * this editor is built for, so it runs once per document change, in `remember`. A document large
 * enough for that to be a dropped frame would be the signal to move it off the composition
 * thread, not a reason to build the machinery first.
 *
 * `FollowPreview` is called here too, not only by the panes: while this screen is shown the
 * panes are out of the composition, and a preview that stopped following would show code for a
 * document the author has already edited.
 *
 * [textScale] is the settings screen's code size, applied to the size *and* the line height so the
 * block keeps its rhythm instead of collapsing into a wall as it grows.
 */
@Composable
public fun CodeScreen(
    session: EditorSession,
    preview: EditorPreview,
    modifier: Modifier = Modifier,
    textScale: Float = 1f,
) {
    val theme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodySmall
    val codeStyle =
        body.copy(
            fontSize = body.fontSize * textScale,
            lineHeight = body.lineHeight * textScale,
        )
    val state: PreviewState by preview.state.collectAsState()
    val selection: EditorSelection by session.selection.collectAsState()
    val baseline = remember(session) { CodeBaseline() }
    val clipboard = rememberEditorClipboard()

    FollowPreview(preview)

    Column(modifier.fillMaxSize().background(theme.surfaceVariant).padding(12.dp)) {
        Text("Generated Kotlin", style = MaterialTheme.typography.titleMedium)
        when (val current = state) {
            PreviewState.Empty -> {
                Text(
                    text = "Nothing resolved yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            is PreviewState.Refused -> {
                Text(
                    text =
                        current.reason
                            ?: current.diagnostics.joinToString("\n") {
                                "${it.code.value}: ${it.message}"
                            },
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            is PreviewState.Rendered -> {
                val packageName: String = current.document.app.packageName
                val view: CodeView =
                    remember(current.resolved, packageName) {
                        generatedCode(session.schema, current.resolved, packageName)
                    }
                Text(
                    text =
                        when {
                            view.failure != null -> "The generator failed · package $packageName"
                            view.isEmpty -> "Nothing was generated · package $packageName"
                            else -> "${view.files.size} files · package $packageName · read-only"
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
                view.failure?.let { reason ->
                    Text(
                        text = "This is a bug in the generator, not in your document: $reason",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.error,
                        modifier = Modifier.padding(bottom = 8.dp).testTag("code-failure"),
                    )
                }
                if (view.diagnostics.isNotEmpty()) {
                    Text(
                        text =
                            view.diagnostics.joinToString("\n") { "${it.code.value}: ${it.message}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.error,
                        modifier = Modifier.padding(bottom = 8.dp).testTag("code-diagnostics"),
                    )
                }
                if (view.isEmpty && view.failure == null) {
                    Text(
                        text =
                            "The generator cannot emit this document: the diagnostic above names " +
                                "the node that asks for something it has no strategy for. Change or " +
                                "remove that node and the code appears here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant,
                        modifier = Modifier.testTag("code-refused"),
                    )
                } else if (!view.isEmpty) {
                    val primary: dev.rotalex.lutter.model.ids.NodeId? =
                        when (val sel = selection) {
                            is EditorSelection.Node -> sel.id
                            is EditorSelection.Nodes -> sel.primary
                            else -> null
                        }
                    CodeSurface(
                        session = session,
                        view = view,
                        selection = selection,
                        selected = primary,
                        style = codeStyle,
                        compact = false,
                        baseline = baseline,
                        clipboard = clipboard,
                        modifier = Modifier.fillMaxSize().testTag("code"),
                    )
                }
            }
        }
    }
}
