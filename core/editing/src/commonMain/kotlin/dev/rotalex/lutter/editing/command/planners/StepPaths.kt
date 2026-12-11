package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey

/**
 * The sequence [path] names, or `null` when the branch chain does not exist.
 *
 * [path] must be a *sequence* path: an even number of segments, each pair naming a step and one of
 * its branches. An odd path is a step address and belongs to [stepAt].
 */
internal fun ActionSequence.sequenceAt(path: List<String>): ActionSequence? {
    if (path.size % 2 != 0) return null
    var sequence: ActionSequence = this
    var at = 0
    while (at < path.size) {
        val position = stepPosition(path[at]) ?: return null
        val step = sequence.steps.getOrNull(position) ?: return null
        val branch = BranchName(path[at + 1])
        sequence = step.branches[branch] ?: return null
        at += 2
    }
    return sequence
}

/** The step [path] names, or `null` when the address does not resolve. */
internal fun ActionSequence.stepAt(path: List<String>): ActionStep? {
    if (path.isEmpty() || path.size % 2 == 0) return null
    val position = stepPosition(path.last()) ?: return null
    return sequenceAt(path.dropLast(1))?.steps?.getOrNull(position)
}

/**
 * This sequence with [step] inserted at [index] of the sequence [path] names.
 *
 * `index == size` appends, and an index outside `0..size` is refused. The rebuild is along the
 * branch chain only, so every sibling keeps its identity and a step's address is unchanged unless
 * it sits at or after [index] of the same sequence.
 */
internal fun ActionSequence.insertStep(
    path: List<String>,
    index: Int,
    step: ActionStep,
): ActionSequence? = rewrite(path) { sequence ->
    if (index !in 0..sequence.steps.size) return@rewrite null
    val steps = sequence.steps.toMutableList()
    steps.add(index, step)
    ActionSequence(steps)
}

/** This sequence with the step at [path] removed, and the branches it owned with it. */
internal fun ActionSequence.removeStep(path: List<String>): ActionSequence? {
    val position = stepPosition(path.lastOrNull() ?: return null) ?: return null
    return rewrite(path.dropLast(1)) { sequence ->
        if (position !in sequence.steps.indices) return@rewrite null
        ActionSequence(sequence.steps.filterIndexed { index, _ -> index != position })
    }
}

/**
 * This sequence with the step at [from] moved so that it owns [to].
 *
 * **[to] is the address the step ends up at, not a gap**, which is the whole of the arithmetic
 * here: a caller that wants a step in a particular place says which place, and does not have to
 * know that removing it first shifted the list. The graph translates a drop onto a slot into that
 * address, because it already holds every index the translation needs.
 *
 * `to` may name the position just past the last step (`stepN` for `N` steps) only when the move
 * leaves the sequence — a step cannot own an address no step can hold, and appending *within* a
 * sequence is the last step's own address.
 *
 * A [to] inside the moved step's own subtree is refused as `null`; the planner turns that into
 * [dev.rotalex.lutter.editing.command.EditCodes.Cycle] rather than into a mysterious miss.
 */
internal fun ActionSequence.moveStep(from: List<String>, to: List<String>): ActionSequence? {
    val moved = stepAt(from) ?: return null
    if (to.size > from.size && to.take(from.size) == from) return null
    val fromPosition = stepPosition(from.lastOrNull() ?: return null) ?: return null
    val target = stepPosition(to.lastOrNull() ?: return null) ?: return null
    val parent = to.dropLast(1)
    if (parent == from.dropLast(1) && target == fromPosition) return this
    val next = removeStep(from) ?: return null
    val size = next.sequenceAt(parent)?.steps?.size ?: return null
    if (target > size) return null
    return next.insertStep(parent, target, moved)
}

/**
 * This sequence with one argument of the step at [path] written, or removed when [value] is null.
 *
 * The step keeps everything else it holds — its branches, its other arguments — because the
 * rewrite is a `copy` of that one step rather than a rebuild of the list. `null` removes the key
 * instead of writing a null value: an absent argument and a cleared one are the same document.
 */
internal fun ActionSequence.setStepArg(
    path: List<String>,
    key: PropertyKey,
    value: PropertyValue?,
): ActionSequence? {
    val position = stepPosition(path.lastOrNull() ?: return null) ?: return null
    return rewrite(path.dropLast(1)) { sequence ->
        val step = sequence.steps.getOrNull(position) ?: return@rewrite null
        val args = if (value == null) step.args - key else step.args + (key to value)
        ActionSequence(
            sequence.steps.mapIndexed { index, row ->
                if (index == position) row.copy(args = args) else row
            },
        )
    }
}

/**
 * This sequence with [count] steps from [from] wrapped in one step of [wrapper].
 *
 * The wrapper is the caller's step; this only fills its branch with the run, so the planner can
 * keep the choice of action and branch name in the command where a person made it.
 */
internal fun ActionSequence.wrapInBranch(
    from: List<String>,
    count: Int,
    branch: BranchName,
    wrapper: ActionStep,
): ActionSequence? {
    val start = stepPosition(from.lastOrNull() ?: return null) ?: return null
    return rewrite(from.dropLast(1)) { sequence ->
        if (count < 1 || start < 0 || start + count > sequence.steps.size) return@rewrite null
        val run = sequence.steps.subList(start, start + count).toList()
        val replaced = wrapper.copy(branches = wrapper.branches + (branch to ActionSequence(run)))
        ActionSequence(
            sequence.steps.take(start) + replaced + sequence.steps.drop(start + count),
        )
    }
}

/**
 * This sequence with one branch added, empty, to the step at [path].
 *
 * Refused (`null`) when the step is not there or already holds a branch of that name: adding
 * over an existing arm would silently empty it.
 */
internal fun ActionSequence.addBranch(path: List<String>, branch: BranchName): ActionSequence? {
    val position = stepPosition(path.lastOrNull() ?: return null) ?: return null
    return rewrite(path.dropLast(1)) { sequence ->
        val step = sequence.steps.getOrNull(position) ?: return@rewrite null
        if (branch in step.branches) return@rewrite null
        ActionSequence(
            sequence.steps.mapIndexed { index, row ->
                if (index == position) {
                    row.copy(branches = row.branches + (branch to ActionSequence(emptyList())))
                } else {
                    row
                }
            },
        )
    }
}

/**
 * The sequence [path] names, replaced by what [transform] returns; `null` when the path or the
 * transform refuses.
 *
 * One recursive rewrite instead of one per operation, because every step edit is "find the
 * sequence, change its list" — an insert, a remove and a wrap differ only in the list they build,
 * and the walk that reaches their sequence must not be written three times.
 */
private fun ActionSequence.rewrite(
    path: List<String>,
    transform: (ActionSequence) -> ActionSequence?,
): ActionSequence? {
    if (path.isEmpty()) return transform(this)
    if (path.size < 2 || path.size % 2 != 0) return null
    val position = stepPosition(path[0]) ?: return null
    val step = steps.getOrNull(position) ?: return null
    val branch = BranchName(path[1])
    val nested = step.branches[branch] ?: return null
    val updated = nested.rewrite(path.drop(2), transform) ?: return null
    return ActionSequence(
        steps.mapIndexed { index, row ->
            if (index == position) row.copy(branches = row.branches + (branch to updated)) else row
        },
    )
}

/** The position a `stepN` segment names, or `null` when [segment] is not one. */
private fun stepPosition(segment: String): Int? {
    if (!segment.startsWith(STEP)) return null
    val digits = segment.removePrefix(STEP)
    if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return null
    return digits.toIntOrNull()?.takeIf { it >= 0 }
}

private const val STEP = "step"
