package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.patch.Record
import dev.rotalex.lutter.editing.patch.RecordRef
import dev.rotalex.lutter.editing.template.subtreeRows
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.index.NodeOwner
import dev.rotalex.lutter.model.value.Value

/**
 * [Command.PutComponent] and [Command.RemoveComponent]: the validated record commands for
 * component declarations, one `PutRecord` each.
 *
 * ### The refusals, in the order they are asked
 *
 * **The name** (`edit.component_name`, then `edit.component_decl`): the declaration's name
 * is emitted as the composable's name and its id is the `doc.` type tail its instances
 * carry — one string doing both jobs, as [Command.ExtractComponent] settled. A name that
 * is not a Kotlin identifier cannot be emitted; an id disagreeing with the name would
 * synthesize one component under another's name, so both are refused before anything else.
 *
 * **The root** (`edit.unknown_node`, then `edit.component_decl`): the body must start at a
 * row the document holds, and that row must not already belong to a page or to another
 * declaration — a body two owners point at is a subtree one edit away from being lifted
 * out from under the other. Replacing one's own declaration keeps its root, which the
 * owner check names as the same declaration and allows.
 *
 * **Slots and outlets** (`edit.component_decl`, `edit.outlet_name`): slot names do not
 * repeat, and every `core.SlotOutlet` the body draws names a slot the declaration carries
 * — an outlet with a computed name cannot be carried statically, the same refusal
 * extraction gives. A declared slot no outlet draws is allowed: the instance may fill it
 * and the body may grow into it later, and a refusal for a harmless declaration would
 * teach authors to route around the command.
 *
 * **Params** (`edit.component_param`): names do not repeat; the new body reads no param
 * the new declaration does not hold; and against the declaration being replaced, a param
 * an instance binds or the new body reads is neither removed nor retyped, and a param an
 * instance omits is not made required over it. Renaming a param is a removal plus an
 * addition at this level — there is no rename detection — so a bound or read param refuses
 * its rename by name exactly as it refuses its removal, and an unbound one renames freely
 * in the same whole-declaration write. Reordering params touches none of these facts and
 * always plans.
 *
 * **What is deliberately not checked** mirrors [Command.PutState]'s boundary: whether a
 * param's type names a declared enum or data model, and whether the body subtree analyzes
 * clean, are analysis passes' questions. This planner guards the declaration's shape and
 * its references into this document; the passes guard the rest.
 *
 * ### Removal
 *
 * [Command.RemoveComponent] refuses a declaration the document does not hold
 * (`edit.component_unknown`) and one instances still name (`edit.component_in_use`, with
 * the count). The body rows stay in the table unreferenced — undoing the removal is the
 * inverse `PutRecord`, which restores the declaration over the rows it never left.
 */
internal fun planPutComponent(
    command: Command.PutComponent,
    document: UiDocument,
    indexOf: (UiDocument) -> DocumentIndex,
): CommandResult {
    val reasons = Rejections()
    val decl = command.declaration

    if (!KOTLIN_IDENTIFIER.matches(decl.name)) {
        reasons.add(
            EditCodes.ComponentName,
            decl.root,
            "'${decl.name}' is not a Kotlin identifier, and a component's name is emitted as one",
        )
        return reasons.result(emptyList())
    }
    if (decl.id.value != decl.name) {
        reasons.add(
            EditCodes.ComponentDeclShape,
            decl.root,
            "the declaration's id '${decl.id.value}' and its name '${decl.name}' disagree: " +
                "the id is the doc. type tail its instances carry and the name is the emitted composable, so they are one string",
        )
        return reasons.result(emptyList())
    }

    if (decl.root !in document.nodes) {
        reasons.add(EditCodes.UnknownNode, decl.root, "no node '${decl.root}' to start component '${decl.name}' at")
        return reasons.result(emptyList())
    }

    when (val owner = indexOf(document).ownerOf(decl.root)) {
        is NodeOwner.Page -> {
            reasons.add(
                EditCodes.ComponentDeclShape,
                decl.root,
                "'${decl.root}' already belongs to page '${owner.id}', so it cannot also start component '${decl.name}'",
            )
            return reasons.result(emptyList())
        }

        is NodeOwner.Component -> {
            if (owner.id != decl.id) {
                reasons.add(
                    EditCodes.ComponentDeclShape,
                    decl.root,
                    "'${decl.root}' already belongs to component '${owner.id}', so it cannot also start component '${decl.name}'",
                )
                return reasons.result(emptyList())
            }
        }

        null -> {
            Unit
        }
    }

    val repeatedParam: ParamName? =
        decl.params.map { it.name }.firstOrNull { name ->
            decl.params.count {
                it.name ==
                    name
            } >
                1
        }
    if (repeatedParam != null) {
        reasons.add(
            EditCodes.ComponentParam,
            decl.root,
            "component '${decl.name}' declares the param '${repeatedParam.value}' twice",
            mapOf("param" to repeatedParam.value),
        )
    }
    val repeatedSlot = decl.slots.map { it.name }.firstOrNull { name -> decl.slots.count { it.name == name } > 1 }
    if (repeatedSlot != null) {
        reasons.add(
            EditCodes.ComponentDeclShape,
            decl.root,
            "component '${decl.name}' declares the slot '${repeatedSlot.value}' twice",
            mapOf("slot" to repeatedSlot.value),
        )
    }
    if (!reasons.isEmpty) return reasons.result(emptyList())

    val rows = subtreeRows(document, decl.root)
    for (row in rows) {
        if (row.type != SLOT_OUTLET) continue
        val value = row.props[SLOT_KEY]
        if (value is PropertyValue.Const && value.value is Value.Str) {
            val outletName = (value.value as Value.Str).v
            if (decl.slots.none { it.name.value == outletName }) {
                reasons.add(
                    EditCodes.ComponentDeclShape,
                    row.id,
                    "'${row.id}' draws the slot '$outletName', which component '${decl.name}' does not declare",
                    mapOf("slot" to outletName),
                )
            }
        } else {
            reasons.add(
                EditCodes.OutletName,
                row.id,
                "'${row.id}' names its slot with a computed string, and a declaration needs the constant",
            )
        }
    }
    if (!reasons.isEmpty) return reasons.result(emptyList())

    val declaredParams: Set<ParamName> = decl.params.map { it.name }.toSet()
    for (read in paramReads(rows)) {
        if (read !in declaredParams) {
            reasons.add(
                EditCodes.ComponentParam,
                decl.root,
                "the body of '${decl.name}' reads the param '${read.value}', which the declaration does not hold",
                mapOf("param" to read.value),
            )
        }
    }

    val replaced = document.components[decl.id]
    if (replaced != null) {
        val instances: List<NodeId> = instanceIds(document, decl.id)
        for (oldParam in replaced.params) {
            val edited = decl.params.firstOrNull { it.name == oldParam.name }
            val removed: Boolean = edited == null
            val retyped: Boolean = edited != null && edited.type != oldParam.type
            if (removed || retyped) {
                val boundBy: List<NodeId> =
                    instances.filter { instanceId ->
                        PropertyKey(oldParam.name.value) in
                            document.nodes.require(instanceId).props
                    }
                if (boundBy.isNotEmpty()) {
                    reasons.add(
                        EditCodes.ComponentParam,
                        decl.root,
                        "the param '${oldParam.name.value}' is bound by ${boundBy.size} instance(s) " +
                            "of '${decl.name}', starting with '${boundBy.first()}': " +
                            "unbind it there before ${if (removed) "removing" else "retyping"} it here",
                        mapOf("param" to oldParam.name.value),
                    )
                }
            }
            if (edited != null && edited.required && !oldParam.required) {
                val omitting: List<NodeId> =
                    instances.filter { instanceId ->
                        PropertyKey(oldParam.name.value) !in
                            document.nodes.require(instanceId).props
                    }
                if (omitting.isNotEmpty()) {
                    reasons.add(
                        EditCodes.ComponentParam,
                        decl.root,
                        "making the param '${oldParam.name.value}' required would break ${omitting.size} instance(s) " +
                            "of '${decl.name}' that omit it, starting with '${omitting.first()}'",
                        mapOf("param" to oldParam.name.value),
                    )
                }
            }
        }
    }
    if (!reasons.isEmpty) return reasons.result(emptyList())

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                RecordRef.Component(decl.id),
                old = replaced?.let { Record.Component(it) },
                new = Record.Component(decl),
            ),
        ),
    )
}

/**
 * [Command.RemoveComponent]: the declaration goes, the instances question is asked first.
 *
 * One op — a `PutRecord` whose new side is null — because the body rows are not this
 * command's to take: they stay in the table, unreferenced, exactly where undo expects
 * them when the inverse writes the declaration back.
 */
internal fun planRemoveComponent(
    command: Command.RemoveComponent,
    document: UiDocument,
): CommandResult {
    val reasons = Rejections()
    val decl: ComponentDecl? = document.components[command.id]
    if (decl == null) {
        reasons.add(
            EditCodes.ComponentUnknown,
            null,
            "the document declares no component '${command.id}' to remove",
            mapOf("component" to command.id.value),
        )
        return reasons.result(emptyList())
    }

    val instances: List<NodeId> = instanceIds(document, command.id)
    if (instances.isNotEmpty()) {
        reasons.add(
            EditCodes.ComponentInUse,
            instances.first(),
            "component '${decl.name}' still has ${instances.size} instance(s), starting with '${instances.first()}': " +
                "delete or unwrap them before removing the declaration",
            mapOf("component" to command.id.value, "instances" to instances.size.toString()),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                RecordRef.Component(command.id),
                old = Record.Component(decl),
                new = null,
            ),
        ),
    )
}

/** The instance rows of one declaration: every node whose type is its `doc.<id>` type. */
private fun instanceIds(
    document: UiDocument,
    id: ComponentDeclId,
): List<NodeId> {
    val type = ComponentType("doc.${id.value}")
    return document.nodes
        .ids()
        .filter { document.nodes.require(it).type == type }
        .toList()
}

/** Every param the body rows read, in first-read order. */
private fun paramReads(rows: List<Node>): List<ParamName> {
    val found = mutableListOf<ParamName>()
    for (row in rows) {
        for (value in row.props.values) value.readsParamsInto(found)
        for (modifier in row.modifiers) {
            for (value in modifier.args.values) value.readsParamsInto(found)
        }
    }
    return found.distinct()
}

private fun PropertyValue.readsParamsInto(into: MutableList<ParamName>) {
    when (this) {
        is PropertyValue.Const -> Unit
        is PropertyValue.Computed -> expr.readsParamsInto(into)
    }
}

/**
 * Whether this expression reads a param, appended to [into] in walk order.
 *
 * The walk is exhaustive over [Expr]'s variants with no `else`, the same closed-set
 * argument the extraction planner's item scan makes: a new expression kind cannot
 * silently skip the scan.
 */
private fun Expr.readsParamsInto(into: MutableList<ParamName>) {
    when (this) {
        is Expr.Const -> {
            Unit
        }

        is Expr.Ref -> {
            val refTarget: RefTarget = target
            if (refTarget is RefTarget.Param) into += refTarget.name
        }

        is Expr.Member -> {
            receiver.readsParamsInto(into)
        }

        is Expr.Call -> {
            args.forEach { it.readsParamsInto(into) }
        }

        is Expr.Unary -> {
            operand.readsParamsInto(into)
        }

        is Expr.Binary -> {
            left.readsParamsInto(into)
            right.readsParamsInto(into)
        }

        is Expr.If -> {
            cond.readsParamsInto(into)
            then.readsParamsInto(into)
            otherwise.readsParamsInto(into)
        }

        is Expr.ListLiteral -> {
            items.forEach { it.readsParamsInto(into) }
        }

        is Expr.Template -> {
            parts.forEach { it.readsParamsInto(into) }
        }
    }
}

/** The outlet node's type, and the property that names the slot it draws — extraction's own pair. */
private val SLOT_OUTLET = ComponentType("core.SlotOutlet")
private val SLOT_KEY = PropertyKey("slot")
