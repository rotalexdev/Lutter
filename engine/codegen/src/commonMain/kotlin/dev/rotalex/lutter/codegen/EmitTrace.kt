package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.model.ids.NodeId

/**
 * Where one emitted expression came from: the node whose call it is.
 *
 * Provenance rides on the IR and not on the text, because the text is a rendering and a search
 * over it answers a different question: `Text(` appears in a template literal as readily as in a
 * call, and a node whose title happens to spell another node's name would be found in the wrong
 * place. The printer sees the call and the call knows its node, so the range is a fact of emission
 * rather than an inference after it (D43).
 *
 * A node emitted as something other than a call — a slot outlet, which draws no box of its own —
 * carries no trace, and the coverage test says so instead of inventing a range for it.
 */
public data class EmitTrace(public val nodeId: NodeId)

/**
 * The half-open range `[start, end)` one node's call occupies in a generated file's text.
 *
 * Half-open, not inclusive, so a span's length is `end - start` and two adjacent spans share one
 * boundary without overlapping: a child's call inside its parent's content lambda is a nested span,
 * never a second one over the same characters.
 */
public data class EmitSpan(
    /** The node whose call this range holds. */
    public val nodeId: NodeId,
    /** Inclusive start offset in the file's text. */
    public val start: Int,
    /** Exclusive end offset in the file's text. */
    public val end: Int,
) {

    /** How many characters the call occupies. */
    public val length: Int get() = end - start
}

/**
 * One generated file: its text, and the spans its nodes occupy in it.
 *
 * The file is the unit because a page is one file and a node belongs to exactly one of them: the
 * code pane asks "where is this node emitted" and the answer is a path plus a range, which is what
 * a text pane needs to scroll and what a test needs to point at a character.
 */
public data class TracedFile(
    /** Path under the generated root. */
    public val path: String,
    /** The file's text, markers stripped. */
    public val text: String,
    /** Every node's span in [text], in emission order. */
    public val spans: List<EmitSpan>,
) {

    /** The span of [nodeId], or null when this file does not emit that node. */
    public fun spanOf(nodeId: NodeId): EmitSpan? = spans.lastOrNull { it.nodeId == nodeId }

    /** The innermost span containing [offset] — what the character there belongs to. */
    public fun innermostAt(offset: Int): EmitSpan? =
        spans.filter { offset >= it.start && offset < it.end }.minByOrNull { it.length }

    /** The node whose call owns the character at [offset], if any. */
    public fun nodeAt(offset: Int): NodeId? = innermostAt(offset)?.nodeId

    /** The one-based line [span] starts on, which is what a text pane scrolls to. */
    public fun lineOf(span: EmitSpan): Int {
        var line: Int = 1
        for (index in 0 until minOf(span.start, text.length)) {
            if (text[index] == '\n') line++
        }
        return line
    }
}

/**
 * What a traced generation answers: the same files [KotlinGenerator.generate] returns, plus where
 * each of them puts each node.
 *
 * Two answers rather than one type, so the ordinary path keeps its shape: a caller that wants only
 * source calls `generate` and never pays for the markers.
 */
public data class TracedCodegen(
    /** The ordinary generation result: files and diagnostics. */
    public val result: CodegenResult,
    /** [result]'s files with their per-node spans. */
    public val files: List<TracedFile>,
) {

    /** The file that emits [nodeId], or null when no file does. */
    public fun fileOf(nodeId: NodeId): TracedFile? = files.firstOrNull { it.spanOf(nodeId) != null }
}

// ---------------------------------------------------------------------------------------------
// Markers — how the printer carries a range without being rewritten into a sink.
//
// The printer is a tree of functions that return `String`; a call is rendered into a string and
// concatenated by its parent, so the position a call lands at is only known to the parent. Rather
// than thread an offset through every one of those functions, a traced call wraps itself in three
// private-use characters: the text stays a string, the position is discovered by one scan at the
// end, and nesting falls out of a stack. `print` strips them, so no caller and no golden ever sees
// one — and the formatting rules that measure a line measure its visible length instead.
// ---------------------------------------------------------------------------------------------

/** Opens a traced range; the node id follows up to [TraceSep]. */
internal const val TraceStart: Char = '\uE000'

/** Separates the node id from the text it marks. */
internal const val TraceSep: Char = '\uE001'

/** Closes the innermost open range. */
internal const val TraceEnd: Char = '\uE002'

/** The opening marker for [trace], with its node id inline. */
internal fun traceMarker(trace: EmitTrace): String =
    TraceStart.toString() + trace.nodeId.value + TraceSep

/**
 * [marked] split into its text and its spans, in the order the spans close.
 *
 * The text is what a caller sees: every marker removed, nothing else changed. Spans come out
 * innermost-first within a parent, which is the order a stack closes them in.
 */
internal fun extractSpans(marked: String): Pair<String, List<EmitSpan>> {
    val text: StringBuilder = StringBuilder(marked.length)
    val spans: MutableList<EmitSpan> = mutableListOf()
    val open: MutableList<Pair<NodeId, Int>> = mutableListOf()
    var index: Int = 0
    while (index < marked.length) {
        when (marked[index]) {
            TraceStart -> {
                val separator: Int = marked.indexOf(TraceSep, index + 1)
                check(separator > index) { "A trace marker at $index carries no node id" }
                open += NodeId(marked.substring(index + 1, separator)) to text.length
                index = separator + 1
            }

            TraceEnd -> {
                check(open.isNotEmpty()) { "A trace range closes at $index with nothing open" }
                val (nodeId, start) = open.removeAt(open.lastIndex)
                spans += EmitSpan(nodeId, start, text.length)
                index++
            }

            else -> {
                text.append(marked[index])
                index++
            }
        }
    }
    check(open.isEmpty()) { "A trace range for '${open.last().first}' never closed" }
    return text.toString() to spans
}

/**
 * How many characters [marked] has once its markers are gone.
 *
 * The printer decides between one line and an expanded call by measuring a rendered argument, and
 * a marker is not source: measuring it would push a call over the width and reflow a file whose
 * text nobody changed.
 */
internal fun visibleLength(marked: String): Int {
    var count: Int = 0
    var index: Int = 0
    while (index < marked.length) {
        when (marked[index]) {
            TraceStart -> {
                val separator: Int = marked.indexOf(TraceSep, index + 1)
                if (separator < 0) return count
                index = separator + 1
            }

            TraceEnd -> index++

            else -> {
                count++
                index++
            }
        }
    }
    return count
}
