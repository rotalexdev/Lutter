package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.editing.command.ALPHA
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandPlanner
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.command.GAMMA
import dev.rotalex.lutter.editing.command.ON_CLICK
import dev.rotalex.lutter.editing.command.alphaNode
import dev.rotalex.lutter.editing.command.baseRows
import dev.rotalex.lutter.editing.command.freshIds
import dev.rotalex.lutter.editing.command.plannerDocument
import dev.rotalex.lutter.editing.command.plannerSchema
import dev.rotalex.lutter.editing.patch.PatchApplier
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The four step commands against a handler with both arms, and against the empty one.
 *
 * Every case reads the sequence the planner produced off the single `SetHandler` op rather than
 * comparing whole documents, because a `SetHandler` *is* the whole of a step edit's effect: the op
 * carries the handler before and after, and nothing outside `Node.events` is reachable from a step
 * command. [dev.rotalex.lutter.editing.command.CommandLegalityTest] covers the refusals; this
 * covers the edits someone asks for.
 */
class StepPlannersTest {

    @Test
    fun `insert appends and carries the whole step`() {
        val inserted = tagged("flow.if", "inserted", then = sequence(tag("nav.back", "inner")))

        val after = handlerOf(Command.InsertStep(ALPHA, ON_CLICK, emptyList(), 1, inserted))

        assertEquals(listOf(branchy(), inserted), after.steps)
    }

    @Test
    fun `insert at the top of a node with no handler creates it`() {
        val after = handlerOf(Command.InsertStep(GAMMA, ON_CLICK, emptyList(), 0, tag("nav.back", "only")))

        assertEquals(listOf(tag("nav.back", "only")), after.steps)
    }

    @Test
    fun `insert into a branch reaches the nested sequence and leaves its siblings alone`() {
        val after = handlerOf(
            Command.InsertStep(ALPHA, ON_CLICK, listOf("step0", "else"), 1, tag("nav.back", "added")),
        )

        val branchy = after.steps.single()
        assertEquals(tagsIn(branchOf(branchy, "else")), listOf("second", "added"))
        assertEquals(tagsIn(branchOf(branchy, "then")), listOf("first"))
    }

    @Test
    fun `remove takes the branches the step owned with it`() {
        val after = handlerOf(Command.RemoveStep(ALPHA, ON_CLICK, listOf("step0")))

        assertTrue(after.steps.isEmpty())
    }

    @Test
    fun `remove takes one arm out and keeps the other`() {
        val after = handlerOf(Command.RemoveStep(ALPHA, ON_CLICK, listOf("step0", "then", "step0")))

        val branchy = after.steps.single()
        assertEquals(tagsIn(branchOf(branchy, "then")), emptyList())
        assertEquals(tagsIn(branchOf(branchy, "else")), listOf("second"))
    }

    @Test
    fun `move into another branch re-parents and keeps the moved step's own branches`() {
        val after = handlerOf(
            Command.MoveStep(ALPHA, ON_CLICK, listOf("step0", "then", "step0"), listOf("step0", "else", "step1")),
        )

        val branchy = after.steps.single()
        assertEquals(tagsIn(branchOf(branchy, "then")), emptyList())
        assertEquals(tagsIn(branchOf(branchy, "else")), listOf("second", "first"))
    }

    @Test
    fun `a move across the top level keeps the moved step's branches`() {
        val branchy = tagged("flow.if", "branchy", then = sequence(tag("nav.back", "arm")))
        val document = documentWith(sequence(tag("nav.back", "first"), branchy))

        val after = handlerOf(Command.MoveStep(ALPHA, ON_CLICK, listOf("step1"), listOf("step0")), document)

        assertEquals(listOf("branchy", "first"), tagsIn(after))
        assertEquals(tagsIn(branchOf(after.steps.first(), "then")), listOf("arm"))
    }

    @Test
    fun `move within one sequence lands on the address it names`() {
        val document = documentWith(sequence(tag("nav.back", "a"), tag("nav.back", "b"), tag("nav.back", "c")))

        val last = handlerOf(Command.MoveStep(ALPHA, ON_CLICK, listOf("step0"), listOf("step2")), document)

        assertEquals(listOf("b", "c", "a"), tagsIn(last))
    }

    @Test
    fun `a move onto its own address changes nothing`() {
        val document = documentWith(sequence(tag("nav.back", "a"), tag("nav.back", "b")))

        val after = handlerOf(Command.MoveStep(ALPHA, ON_CLICK, listOf("step0"), listOf("step0")), document)

        assertEquals(listOf("a", "b"), tagsIn(after))
    }

    @Test
    fun `a move into the moved step's own branch is refused as a cycle`() {
        val refused = rejected(
            Command.MoveStep(ALPHA, ON_CLICK, listOf("step0"), listOf("step0", "then", "step0")),
        )

        assertEquals(EditCodes.Cycle, refused.reasons.single().code)
    }

    @Test
    fun `wrap keeps the run's order inside the new branch`() {
        val document = documentWith(
            sequence(tag("nav.back", "a"), tag("nav.back", "b"), tag("nav.back", "c")),
        )

        val after = handlerOf(
            Command.WrapInBranch(ALPHA, ON_CLICK, listOf("step0"), 2, ActionId("flow.if"), BranchName("then")),
            document,
        )

        assertEquals(ActionId("flow.if"), after.steps.first().action)
        assertEquals(tagsIn(branchOf(after.steps.first(), "then")), listOf("a", "b"))
        assertEquals(tagsIn(ActionSequence(after.steps.drop(1))), listOf("c"))
    }

    @Test
    fun `wrap refuses a run that runs past the end`() {
        val refused = rejected(
            Command.WrapInBranch(ALPHA, ON_CLICK, listOf("step0"), 2, ActionId("flow.if"), BranchName("then")),
        )

        assertEquals(EditCodes.IndexOutOfRange, refused.reasons.single().code)
    }

    @Test
    fun `add branch gives a then-only step its empty else and leaves the arm alone`() {
        val step = tagged("flow.if", "only", then = sequence(tag("nav.back", "first")))
        val document = documentWith(sequence(step))

        val after = handlerOf(Command.AddBranch(ALPHA, ON_CLICK, listOf("step0"), BranchName("else")), document)

        val updated = after.steps.single()
        assertEquals(tagsIn(branchOf(updated, "then")), listOf("first"))
        assertEquals(ActionSequence(emptyList()), branchOf(updated, "else"))

        val patch = planned(Command.AddBranch(ALPHA, ON_CLICK, listOf("step0"), BranchName("else")), document)
        val applied = PatchApplier.apply(dev.rotalex.lutter.editing.patch.Patch(listOf(patch)), document)
        assertEquals(after, applied.nodes[ALPHA]!!.events[ON_CLICK])
        val restored = PatchApplier.apply(
            dev.rotalex.lutter.editing.patch.Patch(listOf(patch)).inverse(),
            applied,
        )
        assertEquals(document, restored)
    }

    @Test
    fun `add branch reaches a step nested inside another branch`() {
        val inner = tagged("flow.if", "inner", then = sequence(tag("nav.back", "deep")))
        val document = documentWith(sequence(tagged("flow.if", "outer", then = sequence(inner))))

        val after = handlerOf(
            Command.AddBranch(ALPHA, ON_CLICK, listOf("step0", "then", "step0"), BranchName("else")),
            document,
        )

        val updatedInner = branchOf(after.steps.single(), "then")!!.steps.single()
        assertEquals(ActionSequence(emptyList()), branchOf(updatedInner, "else"))
        assertEquals(tagsIn(branchOf(updatedInner, "then")), listOf("deep"))
    }

    @Test
    fun `the op carries the handler it replaced, so undo has the old value`() {
        val planned = planned(Command.RemoveStep(ALPHA, ON_CLICK, listOf("step0")))

        assertEquals(conditional(), planned.old)
        assertEquals(ActionSequence(emptyList()), planned.new)
    }

    @Test
    fun `an argument is written into the step the path names and the step keeps the rest`() {
        val after = handlerOf(Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), COND, TRUE))

        val step = after.steps.single()
        assertEquals(TRUE, step.args[COND])
        assertEquals(mapOf(TAG to PropertyValue.Const(Value.Str("branchy")), COND to TRUE), step.args)
        assertEquals(listOf("first"), tagsIn(branchOf(step, "then")))
        assertEquals(listOf("second"), tagsIn(branchOf(step, "else")))
    }

    @Test
    fun `a second write replaces the first rather than appending`() {
        val once = handlerOf(Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), COND, TRUE))
        val twice = handlerOf(Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), COND, FALSE), documentWith(once))

        assertEquals(FALSE, twice.steps.single().args[COND])
    }

    @Test
    fun `a null value clears the argument instead of writing one`() {
        val once = handlerOf(Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), COND, TRUE))
        val cleared = handlerOf(Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), COND, null), documentWith(once))

        assertNull(cleared.steps.single().args[COND])
        assertEquals(mapOf(TAG to PropertyValue.Const(Value.Str("branchy"))), cleared.steps.single().args)
    }

    @Test
    fun `an argument declared by a rule is as writable as a typed parameter`() {
        val document = documentWith(sequence(ActionStep(action = ActionId("state.set"))))

        val after = handlerOf(
            Command.SetStepArg(ALPHA, ON_CLICK, listOf("step0"), PropertyKey("value"), PropertyValue.Const(Value.Int32(3))),
            document,
        )

        assertEquals(PropertyValue.Const(Value.Int32(3)), after.steps.single().args[PropertyKey("value")])
    }

    @Test
    fun `a missing handler is no old value at all, not an empty sequence`() {
        val planned = planned(Command.InsertStep(GAMMA, ON_CLICK, emptyList(), 0, tag("nav.back", "only")))

        assertNull(planned.old)
        assertEquals(listOf("only"), tagsIn(planned.new!!))
    }
}

/** The fixture handler's one step: a `flow.if` whose arms hold one tagged step each. */
private fun branchy(): ActionStep = ActionStep(
    action = ActionId("flow.if"),
    args = mapOf(TAG to PropertyValue.Const(Value.Str("branchy"))),
    branches = mapOf(
        BranchName("then") to sequence(tag("nav.back", "first")),
        BranchName("else") to sequence(tag("nav.back", "second")),
    ),
)

private fun conditional(): ActionSequence = sequence(branchy())

private val TAG: PropertyKey = PropertyKey("tag")
private val COND: PropertyKey = PropertyKey("cond")
private val TRUE: PropertyValue = PropertyValue.Const(Value.Bool(true))
private val FALSE: PropertyValue = PropertyValue.Const(Value.Bool(false))

private fun documentWith(handler: ActionSequence): UiDocument = plannerDocument(
    rows = baseRows() - alphaNode() + alphaNode(events = mapOf(ON_CLICK to handler)),
)

private fun sequence(vararg steps: ActionStep): ActionSequence = ActionSequence(steps.toList())

/** A step whose tag makes it distinguishable from its identical siblings. */
private fun tag(action: String, tag: String): ActionStep = ActionStep(
    action = ActionId(action),
    args = mapOf(TAG to PropertyValue.Const(Value.Str(tag))),
)

private fun tagged(
    action: String,
    tag: String,
    then: ActionSequence? = null,
): ActionStep = ActionStep(
    action = ActionId(action),
    args = mapOf(TAG to PropertyValue.Const(Value.Str(tag))),
    branches = if (then == null) emptyMap() else mapOf(BranchName("then") to then),
)

private fun tagsIn(sequence: ActionSequence?): List<String> = sequence?.steps.orEmpty().map { step ->
    ((step.args[TAG] as? PropertyValue.Const)?.value as? Value.Str)?.v ?: step.action.value
}

private fun branchOf(step: ActionStep, name: String): ActionSequence? = step.branches[BranchName(name)]

private fun planned(command: Command, document: UiDocument = documentWith(conditional())): PatchOp.SetHandler {
    val result = CommandPlanner.plan(command, document, plannerSchema(), freshIds())
    assertIs<CommandResult.Ok>(result)
    return assertIs<PatchOp.SetHandler>(result.patch.ops.single())
}

private fun handlerOf(command: Command, document: UiDocument = documentWith(conditional())): ActionSequence =
    planned(command, document).new!!

private fun rejected(command: Command, document: UiDocument = documentWith(conditional())): CommandResult.Rejected {
    val result = CommandPlanner.plan(command, document, plannerSchema(), freshIds())
    return assertIs<CommandResult.Rejected>(result)
}
