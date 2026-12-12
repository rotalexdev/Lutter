package dev.rotalex.lutter.model.expr

/**
 * How deeply an expression may nest before reading or evaluating it is refused.
 *
 * Both walks are recursive — the text parser descends per nesting level and the evaluator
 * per tree level — so an unbounded nesting is a stack overflow in waiting, from a document
 * a person wrote by hand as readily as from a hostile one. The refusal is each walk's own
 * failure channel: the parser throws `IllegalArgumentException`, the evaluator
 * `IllegalStateException`, and neither reaches the stack's own limit first.
 */
public object ExprLimits {

    /** The deepest nesting either walk follows, counted per recursion level of the walk. */
    public const val MAX_DEPTH: Int = 256
}
