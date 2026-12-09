package dev.rotalex.lutter.editor

import dev.rotalex.lutter.codegen.EmitSpan
import dev.rotalex.lutter.codegen.TracedFile
import dev.rotalex.lutter.model.ids.NodeId

/**
 * What the code pane shows: one generated file, its lines, and the lines the selection owns.
 *
 * ### Why a value, and not the raw trace
 *
 * The pane's two decisions are "which file" and "which lines", and both are answers about the
 * document rather than about the screen — so they are made here, in a function with no window in
 * it, and the composable is left with a list of strings and one tinted range. A pane that looked
 * the range up while drawing would be untestable without a renderer, and the failure it would hide
 * — highlighting the wrong lines because the arithmetic drifted — is exactly the one the trace
 * exists to prevent (D43).
 *
 * ### Why the lines are pre-split
 *
 * The pane scrolls by line and a `LazyColumn` composes by index, so the split is part of the
 * answer rather than a formatting detail: `lineOf` in the generator counts newlines, and the pane
 * must count them the same way or the scroll lands one line off. Doing it once, here, is what keeps
 * the two counts from disagreeing.
 *
 * [highlight] is zero-based and inclusive because that is what a list index is; the generator's own
 * `lineOf` is one-based because that is what a person reads. Converting once, at the boundary, is
 * cheaper than remembering which of the two a given call returns.
 */
internal data class CodeMirror(
    /** The generated file these lines are, as the generator named it: `screens/HomeScreen.kt`. */
    val path: String,

    /** The file's lines, in order, without the trailing empty line a final newline would add. */
    val lines: List<String>,

    /** The lines the selected node occupies, or null when nothing is selected or nothing traced. */
    val highlight: IntRange?,
) {

    /**
     * Where the pane anchors: the line it scrolls to the top.
     *
     * Two lines above the range when the file has them, so the call is read in context — a
     * highlighted line pinned to the very top edge reads as if the function began there.
     */
    val anchor: Int get() = maxOf(0, (highlight?.first ?: 0) - CONTEXT_LINES)

    private companion object {
        /** How many lines of the enclosing function stay visible above the selection. */
        const val CONTEXT_LINES: Int = 2
    }
}

/**
 * The file that emits [selected], with its lines and the range that node owns.
 *
 * Three answers, in the order they matter:
 *
 * 1. **The file that holds the node.** A page is one file and a node belongs to exactly one of
 *    them, so the search is over the trace and never over the text — the file whose spans name the
 *    node is the file, whatever its path happens to be.
 * 2. **The first file, when the selection names no node.** A node the generator did not trace (a
 *    slot outlet with no box of its own) or no selection at all still leaves something to read: the
 *    trace's first file is the entry point the generator planned first, and showing it beats an
 *    empty pane that looks like a failure.
 * 3. **Null only when nothing was generated.** A refused document has no files, which is a fact the
 *    pane says in words rather than an empty list it draws as a blank.
 */
internal fun codeMirror(traces: List<TracedFile>, selected: NodeId?): CodeMirror? {
    if (traces.isEmpty()) return null
    val chosen: TracedFile = selected
        ?.let { node -> traces.firstOrNull { it.spanOf(node) != null } }
        ?: traces.first()
    val span: EmitSpan? = selected?.let { chosen.spanOf(it) }
    return CodeMirror(
        path = chosen.path,
        lines = linesOf(chosen.text),
        highlight = span?.let { lineRange(chosen.text, it) },
    )
}

/** [text] split into lines, with the final newline not inventing an empty line at the end. */
private fun linesOf(text: String): List<String> = text.removeSuffix("\n").split("\n")

/** The zero-based, inclusive lines [span] covers — a call that wraps covers more than one. */
private fun lineRange(text: String, span: EmitSpan): IntRange {
    val first: Int = lineIndexOf(text, span.start)
    // The last character, not the closing boundary: a half-open range that ends on a newline
    // would otherwise claim the first line of whatever is emitted after it.
    val last: Int = lineIndexOf(text, (span.end - 1).coerceAtLeast(span.start))
    return first..last
}

/** The zero-based line [offset] falls on. */
private fun lineIndexOf(text: String, offset: Int): Int {
    var line: Int = 0
    for (index in 0 until minOf(offset, text.length)) {
        if (text[index] == '\n') line++
    }
    return line
}
