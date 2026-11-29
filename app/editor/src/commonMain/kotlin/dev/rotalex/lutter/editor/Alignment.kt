package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.ids.NodeId

/** Which axis an alignment acts on: [Horizontal] moves nodes along x, [Vertical] along y. */
internal enum class AlignAxis { Horizontal, Vertical }

/**
 * Which edge of the selection's own bounding box the nodes line up on.
 *
 * The bounding box and not the primary node, because a group aligned to one of its members moves
 * every other member and leaves that one where the drag put it — which is a different edit from
 * the one the label promises. The box is what a person sees around the selection.
 */
internal enum class AlignEdge { Start, Center, End }

/** Which axis a distribution spreads along; the axis is also the direction of the gaps. */
internal enum class SpreadAxis { Horizontal, Vertical }

/**
 * Align and distribute, as deltas over measured boxes.
 *
 * Both answer the same question — "how far does each node have to move?" — and neither touches a
 * document: the boxes come from the runtime's measure pass, the deltas are in the boxes' own
 * units (screen pixels on the canvas), and the caller converts them to dp and commits them
 * through `EditorSession.moveEach`, which is one transaction (D40). Keeping the arithmetic here
 * is what lets a headless test prove equal gaps without a window (D37).
 *
 * **Two nodes align, three distribute.** Aligning two boxes is a real edit; distributing two
 * would mean choosing which one moves, and there is no rule that makes that choice a measurement
 * rather than a preference, so [spread] answers nothing for fewer than three.
 */
internal object Alignment {

    /** Per-node deltas that line [ids] up on [edge] of their own bounding box. */
    fun deltas(
        ids: List<NodeId>,
        boxes: Map<NodeId, CanvasBox>,
        axis: AlignAxis,
        edge: AlignEdge,
    ): Map<NodeId, Pair<Float, Float>> {
        val present: List<Pair<NodeId, CanvasBox>> =
            ids.distinct().mapNotNull { id -> boxes[id]?.let { id to it } }
        if (present.size < 2) return emptyMap()
        val target: Float = when (edge) {
            AlignEdge.Start -> present.minOf { (_, box) -> startOf(box, axis) }
            AlignEdge.Center -> present.minOf { (_, box) -> startOf(box, axis) } / 2f +
                present.maxOf { (_, box) -> endOf(box, axis) } / 2f
            AlignEdge.End -> present.maxOf { (_, box) -> endOf(box, axis) }
        }
        return buildMap {
            for ((id, box) in present) {
                val current: Float = when (edge) {
                    AlignEdge.Start -> startOf(box, axis)
                    AlignEdge.Center -> centerOf(box, axis)
                    AlignEdge.End -> endOf(box, axis)
                }
                val distance: Float = target - current
                if (distance != 0f) put(id, deltaOf(distance, axis))
            }
        }
    }

    /**
     * Per-node deltas that leave equal gaps between [ids] along [axis].
     *
     * The first and the last keep their place, so the selection's extent is what the edit
     * preserves and the nodes between them are what moves. Equal *gaps*, not equal centres: a
     * wide node and a narrow one with the same gap read as evenly spaced, while equal centres
     * would bunch the narrow ones.
     */
    fun spread(
        ids: List<NodeId>,
        boxes: Map<NodeId, CanvasBox>,
        axis: SpreadAxis,
    ): Map<NodeId, Pair<Float, Float>> {
        val ordered: List<Pair<NodeId, CanvasBox>> = ids.distinct()
            .mapNotNull { id -> boxes[id]?.let { id to it } }
            .sortedBy { (_, box) -> startOf(box, axis) }
        if (ordered.size < 3) return emptyMap()
        val first: CanvasBox = ordered.first().second
        val last: CanvasBox = ordered.last().second
        val span: Float = endOf(last, axis) - startOf(first, axis)
        val sizes: Float = ordered.sumOf { (_, box) -> sizeOf(box, axis).toDouble() }.toFloat()
        val gap: Float = (span - sizes) / (ordered.size - 1)
        var cursor: Float = startOf(first, axis)
        return buildMap {
            for ((index, entry) in ordered.withIndex()) {
                val (id, box) = entry
                val distance: Float = cursor - startOf(box, axis)
                if (index != 0 && index != ordered.lastIndex && distance != 0f) {
                    put(id, deltaOf(distance, axis))
                }
                cursor += sizeOf(box, axis) + gap
            }
        }
    }

    private fun startOf(box: CanvasBox, axis: AlignAxis): Float =
        if (axis == AlignAxis.Horizontal) box.left else box.top

    private fun startOf(box: CanvasBox, axis: SpreadAxis): Float =
        if (axis == SpreadAxis.Horizontal) box.left else box.top

    private fun endOf(box: CanvasBox, axis: AlignAxis): Float =
        if (axis == AlignAxis.Horizontal) box.right else box.bottom

    private fun endOf(box: CanvasBox, axis: SpreadAxis): Float =
        if (axis == SpreadAxis.Horizontal) box.right else box.bottom

    private fun centerOf(box: CanvasBox, axis: AlignAxis): Float =
        if (axis == AlignAxis.Horizontal) box.centerX else box.centerY

    private fun sizeOf(box: CanvasBox, axis: SpreadAxis): Float =
        if (axis == SpreadAxis.Horizontal) box.width else box.height

    private fun deltaOf(distance: Float, axis: AlignAxis): Pair<Float, Float> =
        if (axis == AlignAxis.Horizontal) distance to 0f else 0f to distance

    private fun deltaOf(distance: Float, axis: SpreadAxis): Pair<Float, Float> =
        if (axis == SpreadAxis.Horizontal) distance to 0f else 0f to distance
}
