package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Which step a finding draws on — the one rule T6 adds, without a window.
 *
 * A pass-6 finding carries `DiagnosticLocation`'s `nodeId`, `event` and `path`, and the graph's
 * address *is* that path joined with `.`, so the mapping is the join and a longest-prefix fallback
 * for a finding that names a branch rather than a step. What can be wrong is the prefix rule and
 * the two filters, and all three are list arithmetic; the host tests prove the line is drawn.
 */
class ActionGraphFindingsTest {

    @Test
    fun `a finding that names a step exactly highlights that step`() {
        val graph = actionGraph(handler, conditional())

        val found = graph.findings(listOf(finding(listOf("step0", "then", "step0"))), handlerNode)

        assertEquals(listOf("step0.then.step0"), found.keys.toList())
    }

    @Test
    fun `a finding that names a branch highlights the step that owns it`() {
        val graph = actionGraph(handler, conditional())

        // "`flow.if` requires branch `else`" is reported at `[step0]`; "the document declares a
        // branch the spec does not" is reported at `[step0, else]`. Neither is a step's address,
        // and both are that step's finding.
        val own = graph.findings(listOf(finding(listOf("step0"))), handlerNode)
        val branch = graph.findings(listOf(finding(listOf("step0", "else"))), handlerNode)

        assertEquals(listOf("step0"), own.keys.toList())
        assertEquals(listOf("step0"), branch.keys.toList())
    }

    @Test
    fun `findings on one step are kept together in analysis order`() {
        val graph = actionGraph(handler, conditional())
        val first = finding(listOf("step0"), message = "requires branch then")
        val second = finding(listOf("step0"), message = "requires argument cond")

        val found = graph.findings(listOf(first, second), handlerNode)

        assertEquals(listOf("requires branch then", "requires argument cond"), found.getValue("step0").map { it.message })
    }

    @Test
    fun `a finding on another node or another event is not this handler's`() {
        val graph = actionGraph(handler, conditional())

        val otherNode = graph.findings(listOf(finding(listOf("step0"), node = NodeId("n_other"))), handlerNode)
        val otherEvent = graph.findings(listOf(finding(listOf("step0"), event = EventKey("onLongClick"))), handlerNode)

        assertTrue(otherNode.isEmpty(), "a sibling node's handler shares the address `step0` and must not")
        assertTrue(otherEvent.isEmpty(), "the same node's other handler shares it too")
    }

    @Test
    fun `a path with no step of this handler is dropped, and one inside a step belongs to it`() {
        val graph = actionGraph(handler, conditional())

        val outside = graph.findings(
            listOf(finding(listOf("step9")), finding(emptyList())),
            handlerNode,
        )
        // `step0.then.step7` names no step — there is no seventh step in the `then` arm — but it
        // is inside `step0`'s subtree, and a finding about a subtree is the owning step's until
        // something deeper names one. Guessing the *first* step would be the failure; the deepest
        // enclosing one is the address the reader is looking at.
        val inside = graph.findings(listOf(finding(listOf("step0", "then", "step7"))), handlerNode)

        assertTrue(outside.isEmpty(), "a finding with no address would otherwise land on the first step by accident")
        assertEquals(listOf("step0"), inside.keys.toList())
    }

    @Test
    fun `an empty handler has nowhere to draw a finding`() {
        val graph = actionGraph(handler, ActionSequence(emptyList()))

        assertTrue(graph.findings(listOf(finding(listOf("step0"))), handlerNode).isEmpty())
    }
}

private val handlerNode = NodeId("n_go")
private val handler = EventKey("onClick")

private fun finding(
    path: List<String>,
    node: NodeId = handlerNode,
    event: EventKey = handler,
    severity: Severity = Severity.Error,
    message: String = "problem at ${path.joinToString(".")}",
): Diagnostic = Diagnostic(
    severity = severity,
    code = DiagnosticCode("test.finding"),
    location = DiagnosticLocation(nodeId = node, event = event, path = path),
    message = message,
)

private fun step(action: String, branches: Map<BranchName, ActionSequence> = emptyMap()): ActionStep = ActionStep(
    action = ActionId(action),
    args = if (action == "flow.if") {
        mapOf(PropertyKey("cond") to PropertyValue.Const(Value.Bool(true)))
    } else {
        emptyMap()
    },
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
