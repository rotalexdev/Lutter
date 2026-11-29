package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.ids.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Align and distribute are arithmetic over measured boxes, so they are provable without a
 * window: the boxes below are what the runtime's measure pass would report, and every assertion
 * is about a delta the canvas would convert to dp and commit.
 */
class AlignmentTest {

    @Test
    fun `aligning to the start moves every node to the leftmost edge`() {
        val deltas = Alignment.deltas(listOf(A, B, C), boxes(), AlignAxis.Horizontal, AlignEdge.Start)

        // A is already on the leftmost edge, so it does not move; the others come to it.
        assertTrue(A !in deltas)
        assertEquals(-90f to 0f, deltas[B])
        assertEquals(-290f to 0f, deltas[C])
    }

    @Test
    fun `aligning to the end moves every node to the rightmost edge`() {
        val deltas = Alignment.deltas(listOf(A, B, C), boxes(), AlignAxis.Horizontal, AlignEdge.End)

        assertEquals(270f to 0f, deltas[A])
        assertEquals(180f to 0f, deltas[B])
        assertTrue(C !in deltas)
    }

    @Test
    fun `aligning to the centre puts every centre on the selection's centre`() {
        val deltas = Alignment.deltas(listOf(A, B, C), boxes(), AlignAxis.Horizontal, AlignEdge.Center)

        // The selection spans 10..320, so its centre is 165: A's centre (30) moves by 135.
        assertEquals(135f to 0f, deltas[A])
        assertEquals(45f to 0f, deltas[B])
        assertEquals(-145f to 0f, deltas[C])
    }

    @Test
    fun `vertical alignment moves y and leaves x alone`() {
        val deltas = Alignment.deltas(listOf(A, B, C), boxes(), AlignAxis.Vertical, AlignEdge.Start)

        assertTrue(A !in deltas)
        assertEquals(0f to -20f, deltas[B])
        assertEquals(0f to -60f, deltas[C])
    }

    @Test
    fun `one node has nothing to align with`() {
        assertTrue(Alignment.deltas(listOf(A), boxes(), AlignAxis.Horizontal, AlignEdge.Start).isEmpty())
    }

    @Test
    fun `a node with no measured box is ignored rather than aligned`() {
        val deltas = Alignment.deltas(listOf(A, B, GHOST), boxes(), AlignAxis.Horizontal, AlignEdge.Start)

        assertEquals(-90f to 0f, deltas[B])
        assertTrue(GHOST !in deltas)
    }

    @Test
    fun `distributing leaves equal gaps and the outer nodes where they are`() {
        // 10..50, 100..140, 300..320: 310 of span, 100 of boxes, two gaps of 105 each.
        val deltas = Alignment.spread(listOf(A, B, C), boxes(), SpreadAxis.Horizontal)

        assertTrue(A !in deltas, "the first node keeps its place")
        assertTrue(C !in deltas, "the last node keeps its place")
        assertEquals(55f to 0f, deltas[B])
    }

    @Test
    fun `distributing vertically measures the same rule on y`() {
        val deltas = Alignment.spread(listOf(A, B, C), boxes(), SpreadAxis.Vertical)

        // 0..40, 20..60, 60..100: span 100, boxes 120 — the gap is negative, so B moves down to
        // make the overlap even rather than to make it disappear.
        assertTrue(A !in deltas)
        assertTrue(C !in deltas)
        assertEquals(0f to 10f, deltas[B])
    }

    @Test
    fun `two nodes cannot be distributed`() {
        assertTrue(Alignment.spread(listOf(A, B), boxes(), SpreadAxis.Horizontal).isEmpty())
    }

    private fun boxes(): Map<NodeId, CanvasBox> = mapOf(
        A to CanvasBox(10f, 0f, 50f, 40f),
        B to CanvasBox(100f, 20f, 140f, 60f),
        C to CanvasBox(300f, 60f, 320f, 100f),
    )

    private companion object {
        val A: NodeId = NodeId("n_a")
        val B: NodeId = NodeId("n_b")
        val C: NodeId = NodeId("n_c")
        val GHOST: NodeId = NodeId("n_ghost")
    }
}
