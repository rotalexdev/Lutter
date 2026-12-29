package dev.rotalex.lutter.editor

/**
 * One line of a per-file diff: what it is and the text it carries.
 *
 * Removed lines exist only in the baseline, added lines only in the current text, and context
 * lines are the common spine both sides share. The sign is the kind rendered even when colour
 * cannot tell them apart.
 */
internal data class DiffLine(
    /** Whether the line was added, removed, or is common context. */
    val kind: Kind,
    /** The line text, without its newline. */
    val text: String,
) {
    /** How a diff line differs from the baseline. */
    enum class Kind {
        Context,
        Added,
        Removed,
    }
}

/**
 * The difference between two generated outputs, per file, with its totals.
 *
 * A file present on only one side is named as added or removed whole: its lines all carry that
 * kind, so counting never has to guess. [added] and [removed] are the totals the pane header
 * shows; identical inputs produce an empty diff by construction.
 */
internal data class CodeDiff(
    /** Every file that differs, in path order, added and removed files included. */
    val files: List<FileDiff>,
) {
    /** Total added lines across every file. */
    val added: Int get() = files.sumOf { it.added }

    /** Total removed lines across every file. */
    val removed: Int get() = files.sumOf { it.removed }

    /** Whether nothing differs anywhere. */
    val isEmpty: Boolean get() = files.isEmpty()
}

/** One file's diff: its path, whether the file itself is new or gone, and its lines. */
internal data class FileDiff(
    /** The file's path, as the generator named it. */
    val path: String,
    /** Whether the baseline had no such file. */
    val addedFile: Boolean = false,
    /** Whether the current output has no such file. */
    val removedFile: Boolean = false,
    /** The differing lines, context included. */
    val lines: List<DiffLine>,
) {
    /** Added lines in this file. */
    val added: Int get() = lines.count { it.kind == DiffLine.Kind.Added }

    /** Removed lines in this file. */
    val removed: Int get() = lines.count { it.kind == DiffLine.Kind.Removed }
}

/**
 * The diff of [baseline] against [current], both keyed by path.
 *
 * The algorithm trims the common prefix and suffix first — linear, and exact for the single
 * edit an editor usually makes — then runs a longest-common-subsequence pass over what
 * remains. The middle of a 5,000-line file with one changed line is one line, so the
 * quadratic step never sees the file; a wholesale rewrite degrades to the same LCS over the
 * whole middle, bounded by the product of the middle sizes. A moved block reads as one
 * removal plus one addition of the same line.
 */
internal fun diffCode(
    baseline: Map<String, String>,
    current: Map<String, String>,
): CodeDiff {
    val paths: List<String> = (baseline.keys + current.keys).distinct().sorted()
    val files: List<FileDiff> =
        paths.mapNotNull { path ->
            val before: String? = baseline[path]
            val after: String? = current[path]
            when {
                before == null && after != null -> {
                    FileDiff(
                        path = path,
                        addedFile = true,
                        lines = linesOf(after).map { line -> DiffLine(DiffLine.Kind.Added, line) },
                    )
                }

                after == null && before != null -> {
                    FileDiff(
                        path = path,
                        removedFile = true,
                        lines = linesOf(before).map { line -> DiffLine(DiffLine.Kind.Removed, line) },
                    )
                }

                before != null && after != null -> {
                    diffLines(path, linesOf(before), linesOf(after))
                }

                else -> {
                    null
                }
            }
        }
    return CodeDiff(files)
}

/** The diff of one file's lines: trimmed spine, then an LCS pass over the differing middle. */
private fun diffLines(
    path: String,
    before: List<String>,
    after: List<String>,
): FileDiff? {
    var prefix: Int = 0
    while (prefix < before.size && prefix < after.size && before[prefix] == after[prefix]) {
        prefix++
    }
    var suffix: Int = 0
    while (
        suffix < before.size - prefix &&
        suffix < after.size - prefix &&
        before[before.size - 1 - suffix] == after[after.size - 1 - suffix]
    ) {
        suffix++
    }
    val beforeEnd: Int = before.size - suffix
    val afterEnd: Int = after.size - suffix
    if (prefix == before.size && prefix == after.size) return null

    val beforeMiddle: List<String> = before.subList(prefix, beforeEnd)
    val afterMiddle: List<String> = after.subList(prefix, afterEnd)
    val middle: List<DiffLine> = lcsDiff(beforeMiddle, afterMiddle)

    val lines: MutableList<DiffLine> = mutableListOf()
    for (index in 0 until prefix) {
        lines += DiffLine(DiffLine.Kind.Context, before[index])
    }
    lines += middle
    for (index in 0 until suffix) {
        lines += DiffLine(DiffLine.Kind.Context, before[beforeEnd + index])
    }
    return FileDiff(path = path, lines = lines)
}

/**
 * The longest-common-subsequence diff of two middles: shared lines as context in order,
 * the rest as removals and additions around them.
 *
 * Dynamic programming over the middle sizes only. For the editor's usual case — one edit in a
 * large file — the middle after trimming is a handful of lines, so this never approaches the
 * file size squared.
 */
private fun lcsDiff(
    before: List<String>,
    after: List<String>,
): List<DiffLine> {
    if (before.isEmpty()) return after.map { line -> DiffLine(DiffLine.Kind.Added, line) }
    if (after.isEmpty()) return before.map { line -> DiffLine(DiffLine.Kind.Removed, line) }
    val rows: Int = before.size
    val cols: Int = after.size
    val dp: Array<IntArray> = Array(rows + 1) { IntArray(cols + 1) }
    for (row in rows - 1 downTo 0) {
        for (col in cols - 1 downTo 0) {
            dp[row][col] =
                if (before[row] == after[col]) {
                    dp[row + 1][col + 1] + 1
                } else {
                    maxOf(dp[row + 1][col], dp[row][col + 1])
                }
        }
    }
    val result: MutableList<DiffLine> = mutableListOf()
    var row: Int = 0
    var col: Int = 0
    while (row < rows && col < cols) {
        when {
            before[row] == after[col] -> {
                result += DiffLine(DiffLine.Kind.Context, before[row])
                row++
                col++
            }

            dp[row + 1][col] >= dp[row][col + 1] -> {
                result += DiffLine(DiffLine.Kind.Removed, before[row])
                row++
            }

            else -> {
                result += DiffLine(DiffLine.Kind.Added, after[col])
                col++
            }
        }
    }
    while (row < rows) {
        result += DiffLine(DiffLine.Kind.Removed, before[row])
        row++
    }
    while (col < cols) {
        result += DiffLine(DiffLine.Kind.Added, after[col])
        col++
    }
    return result
}

/** [text] split into lines, with the final newline not inventing an empty line at the end. */
private fun linesOf(text: String): List<String> = text.removeSuffix("\n").split("\n")
