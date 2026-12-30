package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.codegen.TracedFile
import dev.rotalex.lutter.editor.CodeBaseline
import dev.rotalex.lutter.editor.CodeDiff
import dev.rotalex.lutter.editor.CodeMirror
import dev.rotalex.lutter.editor.CodeView
import dev.rotalex.lutter.editor.DiffLine
import dev.rotalex.lutter.editor.EditorClipboard
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.FileDiff
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.codeMirror
import dev.rotalex.lutter.editor.diffCode
import dev.rotalex.lutter.editor.generatedCode
import dev.rotalex.lutter.editor.nodeAtOffset
import dev.rotalex.lutter.editor.pageRange
import dev.rotalex.lutter.editor.ui.theme.LutterSpacing
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.ui.DropdownField

/**
 * The Kotlin the selection produces, beside the selection: read-only, and tappable back.
 *
 * ### Both directions, one trace
 *
 * Editor to code: the selected node's lines are tinted and scrolled into view. Code to
 * editor: tapping a line resolves its character offset through the text layout and asks the
 * trace which node owns that character — never a search over the generated text — then
 * selects it, which also activates its page. A line no span covers selects nothing and says
 * so; the previous selection is kept, and the notice names why.
 *
 * ### File modes
 *
 * Following the selection is the default. Browsing a chosen file does not move the selection,
 * and the next editor selection returns the pane to that node's file; the header names the
 * current mode. Diff mode compares against the baseline captured when this surface first
 * opened for the session, with an explicit reset in the overflow.
 *
 * ### Why it reads the preview, not the document
 *
 * The lines come from [PreviewState], the same resolved document the canvas draws. Generating
 * from the session's raw document would answer for a document that analysis has refused.
 */
@Composable
internal fun CodePane(
    session: EditorSession,
    preview: EditorPreview,
    selected: NodeId?,
    modifier: Modifier = Modifier,
    textScale: Float = 1f,
    compact: Boolean = false,
    clipboard: EditorClipboard? = null,
) {
    val theme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodySmall
    val style: TextStyle =
        body.copy(
            fontSize = body.fontSize * textScale,
            lineHeight = body.lineHeight * textScale,
        )
    val state: PreviewState by preview.state.collectAsState()
    val selection: EditorSelection by session.selection.collectAsState()
    val baseline = remember(session) { CodeBaseline() }

    Column(modifier.fillMaxSize().background(theme.surfaceVariant).padding(LutterSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Generated Kotlin",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
        }
        when (val current = state) {
            PreviewState.Empty -> {
                Text(
                    text = "Nothing resolved yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = LutterSpacing.xs),
                )
            }

            is PreviewState.Refused -> {
                Text(
                    text =
                        current.reason
                            ?: current.diagnostics.joinToString("\n") { "${it.code.value}: ${it.message}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.error,
                    modifier = Modifier.padding(top = LutterSpacing.xs).testTag("code-pane-refused"),
                )
            }

            is PreviewState.Rendered -> {
                val packageName: String = current.document.app.packageName
                val view: CodeView =
                    remember(current.resolved, packageName) {
                        generatedCode(session.schema, current.resolved, packageName)
                    }
                CodeSurface(
                    session = session,
                    view = view,
                    selection = selection,
                    selected = selected,
                    style = style,
                    compact = compact,
                    baseline = baseline,
                    clipboard = clipboard,
                )
            }
        }
    }
}

/** The rendered code surface shared shape: header, mode line, and lines or diff. */
@Composable
internal fun CodeSurface(
    session: EditorSession,
    view: CodeView,
    selection: EditorSelection,
    selected: NodeId?,
    style: TextStyle,
    compact: Boolean,
    baseline: CodeBaseline,
    clipboard: EditorClipboard?,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.colorScheme
    var browsingPath: String? by remember { mutableStateOf(null) }
    var diffMode: Boolean by remember { mutableStateOf(false) }
    var notice: String? by remember { mutableStateOf(null) }
    var copyReport: String? by remember { mutableStateOf(null) }
    var menuOpen: Boolean by remember { mutableStateOf(false) }

    val traces: List<TracedFile> = view.traces
    val mirror: CodeMirror? = remember(view, selection) { codeMirror(traces, selection) }
    val chosenPath: String? =
        browsingPath?.takeIf { path -> traces.any { it.path == path } }
            ?: mirror?.path
            ?: traces.firstOrNull()?.path
    val chosen: TracedFile? = traces.firstOrNull { it.path == chosenPath }
    val following: Boolean = browsingPath == null || browsingPath !in traces.map { it.path }
    val pageRoot: NodeId? =
        (selection as? EditorSelection.Page)?.let { pageId ->
            session.document.pages[pageId.id]?.root
        }

    val currentFiles: Map<String, String> =
        remember(view) {
            view.files.associate { it.path to it.content }
        }
    val baselineFiles: Map<String, String> =
        remember(view, baseline.held) {
            baseline.capture(currentFiles)
        }
    val diff: CodeDiff =
        remember(baselineFiles, currentFiles) {
            diffCode(baselineFiles, currentFiles)
        }

    Column(modifier) {
        Text(
            text =
                when {
                    view.failure != null -> "The generator failed"
                    view.isEmpty -> "The generator emitted no file to read."
                    chosen == null -> "No file to read."
                    else -> "${chosen.path} · read-only · ${if (following) "following selection" else "browsing"}"
                },
            style = MaterialTheme.typography.labelSmall,
            color = theme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = LutterSpacing.xs).testTag("code-pane-path"),
        )
        view.failure?.let { reason ->
            Text(
                text = "This is a bug in the generator, not in your document: $reason",
                style = MaterialTheme.typography.bodySmall,
                color = theme.error,
                modifier = Modifier.padding(bottom = LutterSpacing.xs).testTag("code-failure"),
            )
        }
        if (view.diagnostics.isNotEmpty()) {
            Text(
                text = view.diagnostics.joinToString("\n") { "${it.code.value}: ${it.message}" },
                style = MaterialTheme.typography.bodySmall,
                color = theme.error,
                modifier = Modifier.padding(bottom = LutterSpacing.xs).testTag("code-diagnostics"),
            )
        }
        if (chosen != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DropdownField(
                    value = chosen.path,
                    label = { it },
                    options = traces.map { it.path },
                    onSelect = { path -> browsingPath = path },
                    tag = "code-file",
                    compact = compact,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier =
                            Modifier
                                .heightIn(min = if (compact) 48.dp else 40.dp)
                                .testTag("code-pane-overflow"),
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Code actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (diffMode) "Code" else "Diff") },
                            onClick = {
                                menuOpen = false
                                diffMode = !diffMode
                            },
                            modifier = Modifier.testTag("code-mode-toggle"),
                        )
                        DropdownMenuItem(
                            text = { Text("Reset baseline") },
                            enabled = baseline.held,
                            onClick = {
                                menuOpen = false
                                baseline.reset()
                                baseline.capture(currentFiles)
                            },
                            modifier = Modifier.testTag("code-reset-baseline"),
                        )
                        DropdownMenuItem(
                            text = { Text("Copy file contents") },
                            onClick = {
                                menuOpen = false
                                copyReport =
                                    copyText(clipboard, chosen.text, "Copied file contents")
                            },
                            modifier = Modifier.testTag("code-copy-contents"),
                        )
                        DropdownMenuItem(
                            text = { Text("Copy file path") },
                            onClick = {
                                menuOpen = false
                                copyReport = copyText(clipboard, chosen.path, "Copied file path")
                            },
                            modifier = Modifier.testTag("code-copy-path"),
                        )
                    }
                }
            }
            if (diffMode) {
                Text(
                    text =
                        "Diff against baseline · +${diff.added} −${diff.removed} · " +
                            (if (diff.isEmpty) "no differences" else "${diff.files.size} files"),
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).testTag("code-diff-summary"),
                )
            }
            notice?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).testTag("code-pane-notice"),
                )
            }
            copyReport?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).testTag("code-copy-report"),
                )
            }
            if (diffMode) {
                val fileDiff: FileDiff? = diff.files.firstOrNull { it.path == chosen.path }
                if (fileDiff == null) {
                    Text(
                        text = "No differences in this file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp).testTag("code-diff-clean"),
                    )
                } else {
                    DiffLines(
                        file = fileDiff,
                        traces = traces,
                        current = chosen,
                        style = style,
                        compact = compact,
                        selected = selected,
                        onSelectNode = { node ->
                            if (node != null) {
                                session.select(EditorSelection.Node(node))
                                browsingPath = null
                                notice = null
                            } else {
                                notice = "That removed line no longer exists in the document."
                            }
                        },
                    )
                }
            } else {
                CodeLines(
                    mirror = mirror,
                    file = chosen,
                    pageRoot = pageRoot,
                    style = style,
                    compact = compact,
                    selected = selected,
                    isComponent = { node ->
                        node != null &&
                            dev.rotalex.lutter.model.index
                                .DocumentIndex(session.document)
                                .ownerOf(node) is dev.rotalex.lutter.model.index.NodeOwner.Component
                    },
                    onSelectNode = { node, component ->
                        if (node != null) {
                            session.select(EditorSelection.Node(node))
                            browsingPath = null
                            notice =
                                if (component) {
                                    "Component declaration selected — no canvas page changes."
                                } else {
                                    null
                                }
                        } else {
                            notice = "No node owns this line; selection unchanged."
                        }
                    },
                )
            }
        }
    }
}

/** Copies [text] through the editor clipboard, reporting the outcome honestly. */
private fun copyText(
    clipboard: EditorClipboard?,
    text: String,
    success: String,
): String =
    if (clipboard == null) {
        "Clipboard unavailable."
    } else {
        clipboard.writeText(text)
        if (clipboard.readText() == text) success else "Copy failed."
    }

/** The file's lines, numbered, tinted by selection, tappable back to their nodes. */
@Composable
private fun CodeLines(
    mirror: CodeMirror?,
    file: TracedFile,
    pageRoot: NodeId?,
    style: TextStyle,
    compact: Boolean,
    selected: NodeId?,
    isComponent: (NodeId?) -> Boolean,
    onSelectNode: (NodeId?, Boolean) -> Unit,
) {
    val lines: List<String> = mirror?.lines ?: file.text.removeSuffix("\n").split("\n")
    val list = rememberLazyListState()
    var size: IntSize by remember { mutableStateOf(IntSize.Zero) }
    val theme = MaterialTheme.colorScheme
    val highlight: IntRange? = mirror?.highlight
    val highlights: List<IntRange> = mirror?.highlights.orEmpty()
    val pageHighlight: IntRange? = remember(file, pageRoot) { pageRoot?.let { pageRange(file, it) } }
    var focusedLine: Int by remember(file.path) { mutableStateOf(highlight?.first ?: 0) }

    LaunchedEffect(mirror, size) {
        val anchorLine: Int = (highlight ?: pageHighlight)?.first ?: return@LaunchedEffect
        list.scrollToItem(maxOf(0, anchorLine - 2))
    }

    val lineStarts: List<Int> =
        remember(file.text) {
            val starts = mutableListOf(0)
            for (index in file.text.indices) {
                if (file.text[index] == '\n') starts += index + 1
            }
            starts
        }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.DirectionDown -> {
                if (focusedLine < lines.lastIndex) focusedLine++
                true
            }

            Key.DirectionUp -> {
                if (focusedLine > 0) focusedLine--
                true
            }

            Key.Enter,
            Key.NumPadEnter,
            Key.Spacebar,
            -> {
                val start = lineStarts.getOrElse(focusedLine) { 0 }
                val node = nodeAtOffset(file, start)
                onSelectNode(node, isComponent(node))
                true
            }

            else -> {
                false
            }
        }
    }

    LazyColumn(
        state = list,
        modifier =
            Modifier
                .fillMaxSize()
                .onSizeChanged { measured -> size = measured }
                .testTag("code-pane")
                .focusRequester(remember { FocusRequester() })
                .onPreviewKeyEvent { onKey(it) },
    ) {
        itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
            val isPrimary: Boolean = index in (highlight ?: IntRange.EMPTY)
            val isSecondary: Boolean =
                !isPrimary && highlights.any { index in it }
            val isPage: Boolean = pageRoot != null && index in (pageHighlight ?: IntRange.EMPTY)
            val backgroundColor: Color =
                when {
                    isPrimary -> theme.primaryContainer
                    isSecondary -> theme.primaryContainer.copy(alpha = 0.45f)
                    isPage -> theme.tertiaryContainer.copy(alpha = 0.6f)
                    else -> Color.Transparent
                }
            var layout: TextLayoutResult? by remember(file.path, index) { mutableStateOf(null) }
            val lineFocus = remember { FocusRequester() }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (compact) 48.dp else 24.dp)
                        .background(backgroundColor)
                        .focusRequester(lineFocus)
                        .onFocusChanged { focus -> if (focus.isFocused) focusedLine = index }
                        .focusable()
                        .pointerInput(file.path, index) {
                            detectTapGestures { tap ->
                                val result = layout
                                val column: Int =
                                    result?.getOffsetForPosition(
                                        androidx.compose.ui.geometry.Offset(
                                            (tap.x - GUTTER_WIDTH.toPx() - LutterSpacing.xs.toPx())
                                                .coerceAtLeast(0f),
                                            tap.y.coerceAtLeast(0f),
                                        ),
                                    ) ?: line.length
                                val start = lineStarts.getOrElse(index) { 0 }
                                val offset = (start + column).coerceIn(0, file.text.length)
                                val node = nodeAtOffset(file, offset)
                                onSelectNode(node, isComponent(node))
                            }
                        }.padding(horizontal = LutterSpacing.xs, vertical = 1.dp)
                        .selectable(selected = isPrimary, onClick = {})
                        .semantics {
                            contentDescription =
                                "Line ${index + 1}" + (if (isPrimary) ", selected" else "")
                        }.testTag("code-line:${index + 1}"),
                horizontalArrangement = Arrangement.spacedBy(LutterSpacing.xs),
            ) {
                Text(
                    text = "${index + 1}",
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color =
                        if (isPrimary) {
                            theme.onPrimaryContainer
                        } else {
                            theme.onSurfaceVariant
                        },
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(GUTTER_WIDTH),
                )
                Text(
                    text = line,
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color =
                        if (isPrimary) {
                            theme.onPrimaryContainer
                        } else {
                            theme.onSurface
                        },
                    onTextLayout = { layout = it },
                )
            }
        }
    }
}

/** The diff lines for one file, signed and tappable where the current text still owns them. */
@Composable
private fun DiffLines(
    file: FileDiff,
    traces: List<TracedFile>,
    current: TracedFile?,
    style: TextStyle,
    compact: Boolean,
    selected: NodeId?,
    onSelectNode: (NodeId?) -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().testTag("code-diff"),
    ) {
        itemsIndexed(file.lines, key = { index, line -> "$index:${line.kind}:${line.text}" }) { index, line ->
            val sign: String =
                when (line.kind) {
                    DiffLine.Kind.Added -> "+"
                    DiffLine.Kind.Removed -> "−"
                    DiffLine.Kind.Context -> " "
                }
            val bg: Color =
                when (line.kind) {
                    DiffLine.Kind.Added -> theme.primaryContainer.copy(alpha = 0.35f)
                    DiffLine.Kind.Removed -> theme.errorContainer.copy(alpha = 0.5f)
                    DiffLine.Kind.Context -> Color.Transparent
                }
            var layout: TextLayoutResult? by remember(file.path, index) { mutableStateOf(null) }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (compact) 48.dp else 24.dp)
                        .background(bg)
                        .clickable {
                            if (line.kind == DiffLine.Kind.Removed || current == null) {
                                onSelectNode(null)
                            } else {
                                val start = current.text.indexOf(line.text).coerceAtLeast(0)
                                onSelectNode(nodeAtOffset(current, start))
                            }
                        }.padding(horizontal = LutterSpacing.xs, vertical = 1.dp)
                        .testTag("code-diff-line:${index + 1}"),
                horizontalArrangement = Arrangement.spacedBy(LutterSpacing.xs),
            ) {
                Text(
                    text = sign,
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color = theme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(20.dp),
                )
                Text(
                    text = line.text,
                    style = style,
                    fontFamily = FontFamily.Monospace,
                    color = theme.onSurface,
                    onTextLayout = { layout = it },
                )
            }
        }
    }
}

/** Room for four digits; a five-digit file scrolls its own line number with the code. */
private val GUTTER_WIDTH = 32.dp
