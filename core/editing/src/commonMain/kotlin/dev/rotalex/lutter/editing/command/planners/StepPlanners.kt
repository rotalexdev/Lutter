package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec

/** Inserts one step at one insertion point, creating the handler when it is the top level. */
internal fun <A : Any, F : Any, T : Any> planInsertStep(
    command: Command.InsertStep,
    document: UiDocument,
    schema: SchemaView<ComponentSpec, ModifierSpec, A, F, T>,
): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    if (actionSpec(schema, command.step.action) == null) {
        reasons.add(
            EditCodes.UnknownAction,
            command.node,
            "action '${command.step.action}' is not declared by the schema",
            mapOf("action" to command.step.action.value),
        )
        return reasons.result(emptyList())
    }

    val old: ActionSequence? = node.events[command.event]
    if (old == null && command.into.isNotEmpty()) {
        reasons.add(
            EditCodes.UnknownHandler,
            command.node,
            "node '${command.node}' has no '${command.event}' handler to insert into",
            mapOf("event" to command.event.value),
        )
        return reasons.result(emptyList())
    }

    val next = (old ?: ActionSequence(emptyList())).insertStep(command.into, command.index, command.step)
    if (next == null) {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no sequence '${command.into.joinToString(".")}' in the '${command.event}' handler",
            mapOf("path" to command.into.joinToString(".")),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/** Removes one step and the branches it owns. */
internal fun planRemoveStep(command: Command.RemoveStep, document: UiDocument): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    val old: ActionSequence = node.events[command.event]
        ?: return noHandler(reasons, command.node, command.event)

    val next = old.removeStep(command.at)
    if (next == null) {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no step '${command.at.joinToString(".")}' in the '${command.event}' handler",
            mapOf("path" to command.at.joinToString(".")),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/** Moves one step to another insertion point, keeping its arguments and its branches. */
internal fun planMoveStep(command: Command.MoveStep, document: UiDocument): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    val old: ActionSequence = node.events[command.event]
        ?: return noHandler(reasons, command.node, command.event)

    if (old.stepAt(command.from) == null) {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no step '${command.from.joinToString(".")}' to move",
            mapOf("path" to command.from.joinToString(".")),
        )
        return reasons.result(emptyList())
    }
    if (command.to.size > command.from.size && command.to.take(command.from.size) == command.from) {
        reasons.add(
            EditCodes.Cycle,
            command.node,
            "step '${command.from.joinToString(".")}' cannot move into its own branch",
            mapOf("path" to command.from.joinToString(".")),
        )
        return reasons.result(emptyList())
    }

    val next = old.moveStep(command.from, command.to)
    if (next == null) {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no insertion point '${command.to.joinToString(".")}' to move to",
            mapOf("path" to command.to.joinToString(".")),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/** Wraps a run of consecutive steps in one branch of a new step. */
internal fun <A : Any, F : Any, T : Any> planWrapInBranch(
    command: Command.WrapInBranch,
    document: UiDocument,
    schema: SchemaView<ComponentSpec, ModifierSpec, A, F, T>,
): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    val old: ActionSequence = node.events[command.event]
        ?: return noHandler(reasons, command.node, command.event)
    val spec = actionSpec(schema, command.action)
    if (spec == null) {
        reasons.add(
            EditCodes.UnknownAction,
            command.node,
            "action '${command.action}' is not declared by the schema",
            mapOf("action" to command.action.value),
        )
        return reasons.result(emptyList())
    }
    if (spec.branches.none { it.name == command.branch }) {
        reasons.add(
            EditCodes.UndeclaredBranch,
            command.node,
            "action '${command.action}' has no branch '${command.branch.value}'",
            mapOf("action" to command.action.value, "branch" to command.branch.value),
        )
        return reasons.result(emptyList())
    }

    val wrapper = ActionStep(action = command.action)
    val next = old.wrapInBranch(command.from, command.count, command.branch, wrapper)
    if (next == null) {
        reasons.add(
            EditCodes.IndexOutOfRange,
            command.node,
            "no run of ${command.count} steps at '${command.from.joinToString(".")}'",
            mapOf("path" to command.from.joinToString("."), "count" to command.count.toString()),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/** Adds one empty branch to the step at the command's path, when the step's action declares it. */
internal fun <A : Any, F : Any, T : Any> planAddBranch(
    command: Command.AddBranch,
    document: UiDocument,
    schema: SchemaView<ComponentSpec, ModifierSpec, A, F, T>,
): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    val old: ActionSequence = node.events[command.event]
        ?: return noHandler(reasons, command.node, command.event)
    val step = old.stepAt(command.step)
    if (step == null) {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no step at '${command.step.joinToString(".")}'",
            mapOf("path" to command.step.joinToString(".")),
        )
        return reasons.result(emptyList())
    }
    val spec = actionSpec(schema, step.action)
    if (spec == null) {
        reasons.add(
            EditCodes.UnknownAction,
            command.node,
            "action '${step.action}' is not declared by the schema",
            mapOf("action" to step.action.value),
        )
        return reasons.result(emptyList())
    }
    if (spec.branches.none { it.name == command.branch }) {
        reasons.add(
            EditCodes.UndeclaredBranch,
            command.node,
            "action '${step.action}' has no branch '${command.branch.value}'",
            mapOf("action" to step.action.value, "branch" to command.branch.value),
        )
        return reasons.result(emptyList())
    }
    if (command.branch in step.branches) {
        reasons.add(
            EditCodes.BranchExists,
            command.node,
            "the step at '${command.step.joinToString(".")}' already has a branch '${command.branch.value}'",
            mapOf("path" to command.step.joinToString("."), "branch" to command.branch.value),
        )
        return reasons.result(emptyList())
    }

    val next = old.addBranch(command.step, command.branch) ?: run {
        reasons.add(
            EditCodes.StepPath,
            command.node,
            "no step at '${command.step.joinToString(".")}'",
            mapOf("path" to command.step.joinToString(".")),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/**
 * Writes, replaces or clears one argument of one step.
 *
 * The key is checked against the action's declaration because that is the only thing a command
 * can know without analysing the value: a document carrying an argument no spec declares is
 * refused by pass 6 as well, but planning it would mean the editor could produce it by a click,
 * and the editor's job is to make the invalid states unreachable where it can. What the value
 * *is* — a literal, a reference, a positional list — is left to `ActionPass`, which is where the
 * shape rules live and where a plugin action gets them for free.
 */
internal fun <A : Any, F : Any, T : Any> planSetStepArg(
    command: Command.SetStepArg,
    document: UiDocument,
    schema: SchemaView<ComponentSpec, ModifierSpec, A, F, T>,
): CommandResult {
    val reasons = Rejections()
    val node: Node = document.nodes[command.node] ?: return unknownNode(reasons, command.node, command.event)
    val old: ActionSequence = node.events[command.event]
        ?: return noHandler(reasons, command.node, command.event)
    val step: ActionStep = old.stepAt(command.at)
        ?: return stepPath(reasons, command)
    val spec: ActionSpec = actionSpec(schema, step.action)
        ?: return unknownAction(reasons, command, step.action)

    if (!declaresArg(spec, command.key)) {
        reasons.add(
            EditCodes.UnknownArgument,
            command.node,
            "action '${step.action}' declares no argument '${command.key.value}'",
            mapOf("action" to step.action.value, "property" to command.key.value),
        )
        return reasons.result(emptyList())
    }

    val next = old.setStepArg(command.at, command.key, command.value) ?: return stepPath(reasons, command)
    return reasons.result(listOf(PatchOp.SetHandler(command.node, command.event, old, next)))
}

/** Whether [spec] declares [key], as a typed parameter or as an argument rule. */
private fun declaresArg(spec: ActionSpec, key: PropertyKey): Boolean =
    spec.params.any { it.key == key } || spec.argRules.any { it.key == key }

/** A step edit whose path names nothing in the handler. */
private fun stepPath(reasons: Rejections, command: Command.SetStepArg): CommandResult {
    reasons.add(
        EditCodes.StepPath,
        command.node,
        "no step '${command.at.joinToString(".")}' in the '${command.event}' handler",
        mapOf("path" to command.at.joinToString(".")),
    )
    return reasons.result(emptyList())
}

/** A step whose action the schema does not declare — only reachable from a hand-written document. */
private fun unknownAction(
    reasons: Rejections,
    command: Command.SetStepArg,
    action: ActionId,
): CommandResult {
    reasons.add(
        EditCodes.UnknownAction,
        command.node,
        "action '$action' is not declared by the schema",
        mapOf("action" to action.value),
    )
    return reasons.result(emptyList())
}

/**
 * The spec the registry holds for [action], or `null` when nothing describes it.
 *
 * The cast matches `ActionPass`'s own: the schema's action slot is generic (`A`) so that a stub
 * binding can fill it, and a step nothing describes is an unknown action either way.
 */
private fun actionSpec(
    schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
    action: ActionId,
): ActionSpec? = schema.actions[action] as? ActionSpec

/** The one refusal every step planner shares: the node the command named is not in the table. */
private fun unknownNode(reasons: Rejections, node: NodeId, event: EventKey): CommandResult {
    reasons.add(
        EditCodes.UnknownNode,
        node,
        "no node '$node' to edit the '$event' handler on",
    )
    return reasons.result(emptyList())
}

/** A step edit on a handler the node does not have. */
private fun noHandler(reasons: Rejections, node: NodeId, event: EventKey): CommandResult {
    reasons.add(
        EditCodes.UnknownHandler,
        node,
        "node '$node' has no '$event' handler",
        mapOf("event" to event.value),
    )
    return reasons.result(emptyList())
}
