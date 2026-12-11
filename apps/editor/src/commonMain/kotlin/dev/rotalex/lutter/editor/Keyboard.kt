package dev.rotalex.lutter.editor

/**
 * Which way a key moves something.
 *
 * A direction rather than a delta so the caller decides how far: the same four values serve a
 * nudge, an align and a distribute, and the arithmetic that turns one into the other lives in
 * [Keyboard.delta] and [Alignment] instead of in a key handler (D37).
 */
internal enum class Direction { Left, Right, Up, Down }

/**
 * The keyboard's contribution to the canvas, as arithmetic.
 *
 * Two steps and no more: an arrow press moves by [StepDp], the smallest distance a document can
 * express in dp, so a person can land a node exactly where they mean without fighting the
 * pointer; shift plus the same arrow moves by [CoarseStepDp], which is the distance a drag would
 * cover in one deliberate gesture. A per-pixel third step would need a zoom-aware decision, and
 * the viewport is the canvas's to own — the keyboard moves the document, not the view.
 *
 * Screen coordinates have y growing downward, so [Direction.Up] is a negative `dy`: the value a
 * caller hands to `EditorSession.moveBy` without a second sign to get wrong.
 */
internal object Keyboard {

    /** One arrow press, in dp. */
    const val StepDp: Float = 1f

    /** Shift plus an arrow press, in dp. */
    const val CoarseStepDp: Float = 8f

    /** The dp delta for [direction], coarse or fine. */
    fun delta(direction: Direction, coarse: Boolean = false): Pair<Float, Float> {
        val step: Float = if (coarse) CoarseStepDp else StepDp
        return when (direction) {
            Direction.Left -> -step to 0f
            Direction.Right -> step to 0f
            Direction.Up -> 0f to -step
            Direction.Down -> 0f to step
        }
    }
}
