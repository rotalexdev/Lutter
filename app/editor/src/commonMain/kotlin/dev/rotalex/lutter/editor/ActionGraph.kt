package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec

/**
 * A handler flattened into rows a screen can draw, with an address for each of them.
 *
 * ### Why a value, and not the sequence
 *
 * A sequence nests — a step owns branches and each branch is another sequence — so drawing it means
 * walking it, and walking it while drawing would put the same recursion in the composable, in every
 * planner and in every test that wants to name one step. The walk happens once, here, into a list
 * of [ActionNode]s plus a list of [ActionSlot]s, and the composable is left with a `LazyColumn` over
 * the nodes and a `+` on the slots (D37: the geometry and the traversal are pure Kotlin; the
 * composable only draws them).
 *
 * ### The address
 *
 * An address is the analysis path, joined with `.`: `step0` is the first step of the handler, and
 * `step0.then.step1` is the second step of the `then` branch of that first step. That is not a new
 * scheme — it is `ActionPass.kt:104-105`'s `"step" + position` and `+ branch.value`, the same
 * strings a pass-6 finding carries in `DiagnosticLocation.path`, which is what lets the graph
 * highlight the step a finding names without a mapping table (T6).
 *
 * Because an address is positional, an edit above a step shifts it. That is why the graph also
 * enumerates [ActionSlot]s: a slot knows the address the step inserted *into* it will own, so the
 * editor re-selects after an insert with an answer it already had rather than by guessing.
 *
 * ### The selection
 *
 * [selection] is one address or none, and it is re-resolved on every rebuild: [withSelection] keeps
 * an address that still names a step and clears one that does not, so an undo that removes the
 * selected step leaves the graph selected-nothing rather than selected-a-row-that-is-gone.
 *
 * The branches of one step are kept in the order the document declares them (`then` before `else`
 * for a `flow.if` written that way), because that order is the author's.
 */
internal data class ActionGraph(
    /** The event this handler answers, such as `onClick`. */
    val event: EventKey,

    /** Every step of every branch, depth first, in document order. */
    val nodes: List<ActionNode>,

    /** Every place a step can be inserted, in the same walk order. */
    val slots: List<ActionSlot>,

    /** The address of the selected step, or null when nothing is selected. */
    val selection: String? = null,
) {

    /** The step at [address], or null when no step is there. */
    fun node(address: String): ActionNode? = nodes.firstOrNull { it.address == address }

    /** The step the selection names, or null when nothing is selected or it went away. */
    fun selected(): ActionNode? = selection?.let { node(it) }

    /** The insertion point whose inserted step would own [address], or null. */
    fun slot(address: String): ActionSlot? = slots.firstOrNull { it.address == address }

    /**
     * The same graph with [address] selected — kept when it still names a step, cleared when not.
     *
     * This is the rule that makes a selection survive an edit: [nodes] is rebuilt from the document
     * after every command, and the caller passes the address it held. Nothing here depends on the
     * previous instance, so a graph that skipped a rebuild cannot disagree with the document.
     */
    fun withSelection(address: String?): ActionGraph =
        copy(selection = address?.takeIf { node(it) != null })
}

/**
 * One step as a row: what to invoke, with what, and which branches it owns.
 *
 * [depth] is how many branches deep the step sits — zero at the handler's top level — so the
 * canvas can indent without re-walking the path.
 */
internal data class ActionNode(
    /** The analysis path joined with `.`, such as `step0.then.step1`. */
    val address: String,

    /** The path as the analysis spells it, such as `[step0, then, step1]`. */
    val path: List<String>,

    /** How many branches deep this step sits; zero at the top level. */
    val depth: Int,

    /** The action this step invokes. */
    val action: ActionId,

    /** The arguments as written; the argument editor reads them through the action's spec. */
    val args: Map<PropertyKey, PropertyValue>,

    /** The branch names this step declares, in document order. */
    val branches: List<BranchName>,
)

/**
 * Every finding in [diagnostics] that names a step of this handler, keyed by address.
 *
 * ### Why no mapping table
 *
 * An address is the analysis path joined with `.`, and a pass-6 finding carries the same path in
 * `DiagnosticLocation.path` — so the join *is* the lookup. A finding that names a step exactly
 * (`[step0, then, step1]`) highlights that step; one that names a branch's existence
 * (`[step0, then]`, "the `else` branch is missing") highlights the step that owns the branch, by
 * the longest prefix that is an address. That is the whole rule, and it is why the graph does not
 * need to know what a finding *means* to draw it.
 *
 * [node] and the graph's own [ActionGraph.event] filter the rest: diagnostics are document-wide,
 * and a finding on another node's handler would otherwise land on this one at the same position.
 */
internal fun ActionGraph.findings(
    diagnostics: List<Diagnostic>,
    node: NodeId,
): Map<String, List<Diagnostic>> {
    val found = linkedMapOf<String, MutableList<Diagnostic>>()
    for (diagnostic in diagnostics) {
        val location = diagnostic.location
        if (location.nodeId != node || location.event != event) continue
        val address = addressOf(location.path) ?: continue
        found.getOrPut(address) { mutableListOf() } += diagnostic
    }
    return found
}

/** The deepest node whose analysis path is a prefix of [path], as an address, or null. */
private fun ActionGraph.addressOf(path: List<String>): String? {
    for (length in path.size downTo 1) {
        val candidate = path.subList(0, length).joinToString(".")
        if (nodes.any { it.address == candidate }) return candidate
    }
    return null
}

/**
 * A place a step can be inserted, and the address the inserted step will own.
 *
 * A sequence of `n` steps has `n + 1` slots, so "append" is a slot rather than a special case. The
 * slot at the end of the `then` branch of `step0` is `parent = step0.then`, `index = 2`, and its
 * `address` — `step0.then.step2` — is what the caller selects once the insert succeeds.
 */
internal data class ActionSlot(
    /** The address the step inserted here will own. */
    val address: String,

    /** The sequence's own path, such as `[step0, then]`; empty at the handler's top level. */
    val path: List<String>,

    /** The address of the step whose branch holds this slot, or null at the top level. */
    val parent: String?,

    /** The index in [parent]'s branch (or the handler) the inserted step takes. */
    val index: Int,
)

/** Flattens [sequence] into the rows and slots of a handler for [event]. */
internal fun actionGraph(
    event: EventKey,
    sequence: ActionSequence,
    selection: String? = null,
): ActionGraph {
    val nodes = mutableListOf<ActionNode>()
    val slots = mutableListOf<ActionSlot>()
    walk(sequence, emptyList(), 0, nodes, slots)
    return ActionGraph(event, nodes, slots).withSelection(selection)
}

/**
 * One sequence, then each step's branches in document order.
 *
 * The walk is pre-order: a step's row comes before its branches' rows, which is the reading order
 * of the handler (`if … then … else …`) and the order a `LazyColumn` needs to render it as written.
 */
private fun walk(
    sequence: ActionSequence,
    path: List<String>,
    depth: Int,
    nodes: MutableList<ActionNode>,
    slots: MutableList<ActionSlot>,
) {
    val parent = path.joinToString(".").takeIf { it.isNotEmpty() }
    for ((position, step) in sequence.steps.withIndex()) {
        val stepPath = path + "step$position"
        val address = stepPath.joinToString(".")
        slots += ActionSlot(address, path, parent, position)
        val branches = step.branches.keys.toList()
        nodes += ActionNode(address, stepPath, depth, step.action, step.args, branches)
        for (branch in branches) {
            val nested = step.branches[branch] ?: continue
            walk(nested, stepPath + branch.value, depth + 1, nodes, slots)
        }
    }
    slots += ActionSlot((path + "step${sequence.steps.size}").joinToString("."), path, parent, sequence.steps.size)
}

/**
 * One line of the canvas: a step, a branch heading, or a place to insert.
 *
 * The pane draws this list and nothing else — no recursion, no index arithmetic, no lookups by
 * address — because the order is the part that can be wrong, and [ActionGraph.rows] is where it is
 * decided and tested. A branch heading is its own row so the canvas can say `then` before the steps
 * it owns without a second indent rule.
 */
internal sealed interface ActionRow {

    /** A step, with everything the row draws and every command it offers. */
    data class Step(val node: ActionNode) : ActionRow

    /** One place a step can be inserted; [depth] is the sequence's own indent. */
    data class Slot(val slot: ActionSlot, val depth: Int) : ActionRow

    /** A branch heading above the steps it owns. */
    data class Branch(val name: BranchName, val parent: String, val depth: Int) : ActionRow
}

/**
 * The canvas rows in reading order: each sequence's slots and steps, with a branch's rows under
 * the step that owns them.
 *
 * Slots are interleaved by index, so the `+` between two steps sits between their rows and the
 * `+` after the last step closes the sequence. A sequence with no steps is one slot.
 */
internal fun ActionGraph.rows(): List<ActionRow> {
    val out = mutableListOf<ActionRow>()
    fun emit(parent: String?, depth: Int) {
        for (slot in slots.filter { it.parent == parent }.sortedBy { it.index }) {
            // Every slot is drawn, including the one a step already occupies: the `+` between two
            // steps is the insertion point at that index, and a sequence of `n` steps has `n + 1`
            // of them. Skipping the occupied ones would leave the pane with append-only.
            out += ActionRow.Slot(slot, depth)
            val step = node(slot.address) ?: continue
            out += ActionRow.Step(step)
            for (branch in step.branches) {
                out += ActionRow.Branch(branch, step.address, depth + 1)
                emit(step.address + "." + branch.value, depth + 1)
            }
        }
    }
    emit(null, 0)
    return out
}

/** One action the picker offers: what it is called, and which branches it accepts. */
internal data class ActionChoice(
    val id: ActionId,
    val title: String,
    val branches: List<BranchName>,
) {

    /**
     * The branch a wrap should land in: `then` when the action names it, its first branch
     * otherwise, and none for an action with no branches — which cannot wrap anything.
     */
    val wrapBranch: BranchName?
        get() = branches.firstOrNull { it.value == "then" } ?: branches.firstOrNull()
}

/**
 * Every action the installed schema declares, by id.
 *
 * By id rather than by registration order so the picker reads the same on every run and in every
 * test; the registry's own order is the order the schema builder happened to call `action`, which
 * is a fact about the wiring rather than about the actions.
 */
internal fun <F : Any, T : Any> actionChoices(
    schema: SchemaView<ComponentSpec, ModifierSpec, ActionSpec, F, T>,
): List<ActionChoice> = schema.actions.all()
    .sortedBy { it.id.value }
    .map { spec ->
        ActionChoice(
            id = spec.id,
            title = spec.metadata.displayName,
            branches = spec.branches.map { it.name },
        )
    }
