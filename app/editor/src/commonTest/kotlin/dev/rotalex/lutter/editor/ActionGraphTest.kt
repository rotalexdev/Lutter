package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The graph's two answers — which rows, under which address — without a window.
 *
 * The canvas is deliberately not asserted here: what can be wrong is the walk and the address
 * arithmetic, and both are lists. The host tests in `:desktopApp` and `:androidApp` prove the rows
 * are drawn and a click selects one; this proves the addresses they carry.
 */
class ActionGraphTest {

    @Test
    fun `a handler flattens depth first with its analysis addresses`() {
        val graph = actionGraph(event, conditional())

        assertEquals(listOf("step0", "step0.then.step0", "step0.else.step0"), graph.nodes.map { it.address })
        assertEquals(listOf(0, 1, 1), graph.nodes.map { it.depth })
        assertEquals(
            listOf(listOf("step0"), listOf("step0", "then", "step0"), listOf("step0", "else", "step0")),
            graph.nodes.map { it.path },
        )
    }

    @Test
    fun `a step carries its action, its arguments and its branches in document order`() {
        val graph = actionGraph(event, conditional())
        val first = graph.nodes.first()

        assertEquals(ActionId("flow.if"), first.action)
        assertEquals(listOf(BranchName("then"), BranchName("else")), first.branches)
        assertEquals(PropertyValue.Const(Value.Int32(1)), first.args[PropertyKey("cond")])
    }

    @Test
    fun `every sequence offers one slot per position, including append`() {
        val graph = actionGraph(event, conditional())

        assertEquals(
            listOf("step0", "step0.then.step0", "step0.then.step1", "step0.else.step0", "step0.else.step1", "step1"),
            graph.slots.map { it.address },
        )
        val nested = graph.slots.first { it.address == "step0.then.step1" }
        assertEquals("step0.then", nested.parent)
        assertEquals(1, nested.index)
        assertNull(graph.slots.first { it.address == "step0" }.parent)
    }

    @Test
    fun `a slot names the address the step inserted there will own`() {
        val slot = actionGraph(event, conditional()).slot("step0.then.step1")!!

        val after = actionGraph(event, appendToBranch(conditional(), "then", navBack()))

        assertTrue(after.nodes.any { it.address == slot.address })
        assertEquals(ActionId("nav.back"), after.node(slot.address)?.action)
    }

    @Test
    fun `selection resolves and clears when its step is gone`() {
        val graph = actionGraph(event, conditional(), selection = "step0.then.step0")

        assertEquals(ActionId("nav.back"), graph.selected()?.action)
        assertNull(graph.withSelection("step0.else.step9").selected())
    }

    @Test
    fun `selection survives an edit that does not move it`() {
        val selected = "step0.then.step0"

        val after = actionGraph(event, appendToBranch(conditional(), "else", navBack()), selected)

        assertEquals(selected, after.selection)
        assertEquals(ActionId("nav.back"), after.selected()?.action)
    }

    @Test
    fun `an empty handler is one slot and no rows`() {
        val graph = actionGraph(event, ActionSequence(emptyList()))

        assertTrue(graph.nodes.isEmpty())
        assertEquals(listOf("step0"), graph.slots.map { it.address })
        assertNull(actionGraph(event, ActionSequence(emptyList()), selection = "step0").selected())
    }
}

private val event = EventKey("onClick")

private fun step(action: String, branches: Map<BranchName, ActionSequence> = emptyMap()): ActionStep = ActionStep(
    action = ActionId(action),
    args = if (action == "flow.if") mapOf(PropertyKey("cond") to PropertyValue.Const(Value.Int32(1))) else emptyMap(),
    branches = branches,
)

private fun conditional(): ActionSequence = ActionSequence(
    listOf(
        step(
            "flow.if",
            branches = mapOf(
                BranchName("then") to ActionSequence(listOf(step("nav.back"))),
                BranchName("else") to ActionSequence(listOf(step("ui.showSnackbar"))),
            ),
        ),
    ),
)

private fun navBack(): ActionStep = step("nav.back")

private fun appendToBranch(sequence: ActionSequence, branch: String, step: ActionStep): ActionSequence =
    ActionSequence(
        sequence.steps.map { outer ->
            outer.copy(branches = outer.branches.mapValues { (name, nested) ->
                if (name.value == branch) ActionSequence(nested.steps + step) else nested
            })
        },
    )

class ActionRowsTest {

    @Test
    fun `a sequence reads slot, step, slot, step, slot`() {
        val graph = actionGraph(event, ActionSequence(listOf(step("nav.back"), step("nav.back"))))

        assertEquals(
            listOf(
                "slot:step0", "step:step0",
                "slot:step1", "step:step1",
                "slot:step2",
            ),
            graph.rows().map { row ->
                when (row) {
                    is ActionRow.Slot -> "slot:${row.slot.address}"
                    is ActionRow.Step -> "step:${row.node.address}"
                    is ActionRow.Branch -> "branch:${row.name.value}"
                }
            },
        )
    }

    @Test
    fun `a branch heading comes before the steps it owns and only once`() {
        val graph = actionGraph(event, conditional())

        assertEquals(
            listOf(
                "slot:step0",
                "step:step0",
                "branch:then", "slot:step0.then.step0", "step:step0.then.step0", "slot:step0.then.step1",
                "branch:else", "slot:step0.else.step0", "step:step0.else.step0", "slot:step0.else.step1",
                "slot:step1",
            ),
            graph.rows().map { row ->
                when (row) {
                    is ActionRow.Slot -> "slot:${row.slot.address}"
                    is ActionRow.Step -> "step:${row.node.address}"
                    is ActionRow.Branch -> "branch:${row.name.value}"
                }
            },
        )
    }

    @Test
    fun `an empty handler is one insertion point at the top`() {
        val rows = actionGraph(event, ActionSequence(emptyList())).rows()

        assertEquals(1, rows.size)
        assertEquals(0, (rows.single() as ActionRow.Slot).depth)
    }

    @Test
    fun `a branch's rows are one indent deeper than the step that owns them`() {
        val rows = actionGraph(event, conditional()).rows()

        assertEquals(0, (rows.first() as ActionRow.Slot).depth)
        assertEquals(1, rows.filterIsInstance<ActionRow.Branch>().first().depth)
        assertEquals(1, rows.filterIsInstance<ActionRow.Slot>().first { it.slot.parent != null }.depth)
    }

    @Test
    fun `the wrap branch prefers then and falls back to the first declared branch`() {
        val choice = ActionChoice(ActionId("flow.if"), "If", listOf(BranchName("then"), BranchName("else")))

        assertEquals(BranchName("then"), choice.wrapBranch)
        val onlyElse = ActionChoice(ActionId("nav.back"), "Back", listOf(BranchName("else")))
        assertEquals(BranchName("else"), onlyElse.wrapBranch)
        assertNull(ActionChoice(ActionId("nav.back"), "Back", emptyList()).wrapBranch)
    }
}
