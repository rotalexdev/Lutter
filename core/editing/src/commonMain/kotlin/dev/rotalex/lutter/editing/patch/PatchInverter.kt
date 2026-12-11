package dev.rotalex.lutter.editing.patch

/**
 * Turns a patch into the patch that undoes it.
 *
 * ### Why this needs no document
 *
 * This is the property names immediately after the `PatchOp` declaration, and it is the
 * reason the op set looks the way it does. Read [PatchOp] op by op: every one of them carries
 * the state it is about to replace.
 *
 * * [PatchOp.SetProp], [PatchOp.SetModifiers], [PatchOp.SetHandler],
 * [PatchOp.SetNodeName], [PatchOp.SetTheme] and [PatchOp.SetComponentVersion] have a field
 * named `old`.
 * * [PatchOp.PutRecord] has one too, and it is a whole declaration.
 * * [PatchOp.MoveNode] has [PatchOp.MoveNode.from], and the two placements are each other's
 * negation.
 * * [PatchOp.RemoveSubtree] has [PatchOp.RemoveSubtree.captured], which is the entire subtree
 * *and* the position it was lifted from — or, for the form [PatchOp.PutNodes] produces, the
 * subtree and the fact that there was no position.
 * * [PatchOp.InsertNodes] and [PatchOp.PutNodes] need no capture, because each is holding the
 * new state and the place it went to, and the two facts about the document it leaves behind
 * — which nodes, where — are exactly what [PatchOp.RemoveSubtree] needs.
 *
 * * [PatchOp.InsertNodes] and [PatchOp.RemoveSubtree] each carry a `slotExisted`, and the two
 * arms below move it across without looking at it. It is the hardest case of the same
 * property, because the document's answer to it is not a value anywhere: `Node.slots` spells
 * an absent key and an empty list identically to every reader, so "was the key there" has to
 * be captured at the moment the op met the document or not at all.
 *
 * So an inverse is a function of the op alone. There is no lookup, no parent index, no
 * "where was this node before", and — the consequence that matters for undo — **no way to
 * compute an inverse against a document that has moved on.** An editor applies a patch, the
 * user keeps working, and twenty edits later the undo button is pressed: by then the document
 * has been through twenty other patches, and an inverter that re-read the current state to
 * find what used to be there would be answering a different question from the one the user
 * asked.
 *
 * The price is that every op holds two versions of the change rather than one, which
 * accepted in exchange for exactness, and that a command has to capture the old state at the
 * moment it plans the edit rather than at the moment it applies it. Both are visible costs and
 * neither is avoidable without giving up the property.
 *
 * ### Reversal is part of the job, not an afterthought
 *
 * [invert] reverses the order as well as the ops. property is stated over a whole
 * patch, and a two-op patch whose ops are individually invertible can still be uninvertible if
 * the second one addresses a position the first has already changed. Which is why the order is
 * reversed here and nowhere else: a caller that inverted each op and kept the order would have
 * produced a `Patch` that compiles, satisfies every per-op round trip, and fails on the only
 * property anybody cares about.
 *
 * ### What this file deliberately does not do
 *
 * It does not validate. An op whose `old` does not match the document is not this file's
 * problem and not this file's evidence — the op is a claim, [PatchApplier] is where a claim is
 * checked against a document, and a check here would either duplicate that one or replace it
 * with a worse version that could not see the document at all.
 */
public object PatchInverter {

    /**
 * [patch] with every op replaced by its inverse, and the ops in reverse order.
 *
 * Total: there is no op for which no inverse can be written, which is the property the
 * closed set was chosen to buy. An op that could not carry its own `old` would have to add
 * a case here that throws, and a `when` that throws is the shape of a design that did not
 * hold.
 */
    public fun invert(patch: Patch): Patch = Patch(patch.ops.asReversed().map { inverseOf(it) })

    /**
 * The op that undoes [op] against the document [op] was applied to.
 *
 * `asReversed` above is a view, and `map` copies it, so the returned list is an ordinary
 * list in the reversed order and holds no reference to the original.
 */
    private fun inverseOf(op: PatchOp): PatchOp = when (op) {

        is PatchOp.InsertNodes -> PatchOp.RemoveSubtree(
            root = op.nodes.first().id,
            captured = RemovedSubtree(op.parent, op.slot, op.index, op.nodes),
            slotExisted = op.slotExisted,
        )

        is PatchOp.PutNodes -> PatchOp.RemoveSubtree(
            root = op.nodes.first().id,
            captured = RemovedSubtree.unplaced(op.nodes),
            slotExisted = true,
        )

        is PatchOp.RemoveSubtree -> {
            val from: Placement? = op.captured.placement
            if (from == null) {
                PatchOp.PutNodes(op.captured.nodes)
            } else {
                PatchOp.InsertNodes(
                    parent = from.parent,
                    slot = from.slot,
                    index = from.index,
                    nodes = op.captured.nodes,
                    slotExisted = op.slotExisted,
                )
            }
        }

        is PatchOp.MoveNode -> PatchOp.MoveNode(op.id, from = op.to, to = op.from)

        is PatchOp.SetProp -> PatchOp.SetProp(op.node, op.key, old = op.new, new = op.old)

        is PatchOp.SetModifiers -> PatchOp.SetModifiers(op.node, old = op.new, new = op.old)

        is PatchOp.SetHandler -> PatchOp.SetHandler(op.node, op.event, old = op.new, new = op.old)

        is PatchOp.SetNodeName -> PatchOp.SetNodeName(op.node, old = op.new, new = op.old)

        is PatchOp.PutRecord -> PatchOp.PutRecord(op.ref, old = op.new, new = op.old)

        is PatchOp.SetTheme -> PatchOp.SetTheme(old = op.new, new = op.old)
        is PatchOp.SetBreakpoints -> PatchOp.SetBreakpoints(old = op.new, new = op.old)

        is PatchOp.SetComponentVersion -> PatchOp.SetComponentVersion(op.component, old = op.new, new = op.old)
    }
}