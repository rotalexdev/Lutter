package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.CodeMirror
import dev.rotalex.lutter.editor.CodeView
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.codeMirror
import dev.rotalex.lutter.editor.generatedCode
import dev.rotalex.lutter.editor.ui.theme.LutterSpacing
import dev.rotalex.lutter.model.ids.NodeId

/**
 * The Kotlin the selected node produces, beside the node: read-only, scrolled to its lines.
 *
 * ### What it is for
 *
 * The editor's promise is that a document *is* an app, and the Code screen made that true but not
 * immediate: it is a destination, so seeing what one node emits costs leaving the canvas. The pane
 * is the same answer at the distance of a glance — select a node, read the call it produces — and it
 * never edits: the document is the source and a two-way mirror would need a parser back into
 * `Node`s, which the plan puts out of scope.
 *
 * ### Why it reads the preview, not the document
 *
 * The lines come from [PreviewState], the same resolved document the canvas draws. Generating from
 * the session's raw document would answer for a document that analysis has refused, and the pane
 * would show code for something no app would ever render. Reading the state here, and not in the
 * shell, keeps every keystroke in the inspector from recomposing the frame around it.
 *
 * ### Why the scroll is an effect keyed on the pane's own size
 *
 * The range follows the selection, which is the obvious half. The other half is the resize: a
 * narrower pane wraps a long line onto more rows, so the line the reader was looking at is no
 * longer where it was. Keying the scroll on the measured size re-anchors the range after any
 * reflow, which is what "the pane follows a resize" has to mean for a wrapped text pane — the
 * alternative, no wrapping, would trade the bug for clipped code.
 */
@Composable
internal fun CodePane(
    session: EditorSession,
    preview: EditorPreview,
    selected: NodeId?,
    modifier: Modifier = Modifier,
    textScale: Float = 1f,
) {
    val theme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodySmall
    val style: TextStyle = body.copy(
        fontSize = body.fontSize * textScale,
        lineHeight = body.lineHeight * textScale,
    )
    val state: PreviewState by preview.state.collectAsState()

    Column(modifier.fillMaxSize().background(theme.surfaceVariant).padding(LutterSpacing.sm)) {
        Text("Generated Kotlin", style = MaterialTheme.typography.titleSmall)
        when (val current = state) {
            PreviewState.Empty -> Text(
                text = "Nothing resolved yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.padding(top = LutterSpacing.xs),
            )

            is PreviewState.Refused -> Text(
                text = current.reason
                    ?: current.diagnostics.joinToString("\n") { "${it.code.value}: ${it.message}" },
                style = MaterialTheme.typography.bodySmall,
                color = theme.error,
                modifier = Modifier.padding(top = LutterSpacing.xs).testTag("code-pane-refused"),
            )

            is PreviewState.Rendered -> {
                val packageName: String = current.document.app.packageName
                val view: CodeView = remember(current.resolved, packageName) {
                    generatedCode(session.schema, current.resolved, packageName)
                }
                val mirror: CodeMirror? = remember(view, selected) {
                    codeMirror(view.traces, selected)
                }
                Text(
                    text = when (mirror) {
                        null -> "The generator emitted no file to read."
                        else -> "${mirror.path} · read-only"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = LutterSpacing.xs)
                        .testTag("code-pane-path"),
                )
                if (mirror != null) CodeLines(mirror = mirror, style = style)
            }
        }
    }
}

/** The file's lines, numbered, with the selection's range tinted and scrolled into view. */
@Composable
private fun CodeLines(mirror: CodeMirror, style: TextStyle) {
    val list = rememberLazyListState()
    var size: IntSize by remember { mutableStateOf(IntSize.Zero) }
    val theme = MaterialTheme.colorScheme

    // Keyed on the mirror and the size: a new selection or a reflow both re-anchor the range, and
    // the scroll is immediate rather than animated so a test's frame sees the final position.
    LaunchedEffect(mirror, size) {
        if (mirror.highlight != null) list.scrollToItem(mirror.anchor)
    }

    LazyColumn(
        state = list,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { measured -> size = measured }
            .testTag("code-pane"),
    ) {
        itemsIndexed(mirror.lines, key = { index, _ -> index }) { index, line ->
            val highlighted: Boolean = mirror.highlight?.contains(index) == true
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (highlighted) theme.primaryContainer else Color.Transparent)
                    .padding(horizontal = LutterSpacing.xs, vertical = 1.dp)
                    .testTag("code-line:${index + 1}"),
                horizontalArrangement = Arrangement.spacedBy(LutterSpacing.xs),
            ) {
                Text(
                    text = "${index + 1}",
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color = if (highlighted) theme.onPrimaryContainer else theme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(GUTTER_WIDTH),
                )
                Text(
                    text = line,
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color = if (highlighted) theme.onPrimaryContainer else theme.onSurface,
                )
            }
        }
    }
}

/** Room for four digits; a five-digit file scrolls its own line number with the code. */
private val GUTTER_WIDTH = 32.dp
