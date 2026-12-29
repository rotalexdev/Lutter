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
 * The algorithm is deliberately the bounded one: trim the common prefix, then the common
 * suffix of what remains, then report the middle as removals followed by additions. That is
 * linear in the size of both inputs, never quadratic, and exact for the changes an editor
 * makes — one edit inside a large file touches only its middle. A moved block therefore reads
 * as a removal plus an addition of the same lines, which is honest: positionally it did move.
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

/** The diff of one file's lines: common prefix, removed middle, added middle, common suffix. */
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

    val lines: MutableList<DiffLine> = mutableListOf()
    for (index in 0 until prefix) {
        lines += DiffLine(DiffLine.Kind.Context, before[index])
    }
    for (index in prefix until beforeEnd) {
        lines += DiffLine(DiffLine.Kind.Removed, before[index])
    }
    for (index in prefix until afterEnd) {
        lines += DiffLine(DiffLine.Kind.Added, after[index])
    }
    for (index in 0 until suffix) {
        lines += DiffLine(DiffLine.Kind.Context, before[beforeEnd + index])
    }
    return FileDiff(path = path, lines = lines)
}

/** [text] split into lines, with the final newline not inventing an empty line at the end. */
private fun linesOf(text: String): List<String> = text.removeSuffix("\n").split("\n")
