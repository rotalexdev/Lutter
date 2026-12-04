package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value

/**
 * A handler as the tests write one: steps in order, each with its arguments and its named arms.
 *
 * ### Why a DSL and not a builder
 *
 * D42 draws the line this file sits on. A document is a *declaration*, so it is built by a DSL
 * with a `@DslMarker` receiver and an immutable result: nothing escapes the block until it closes,
 * so a half-built sequence cannot leak into an assertion, and the receiver scopes what may be
 * written where. A builder with setters would make order and completeness the caller's problem,
 * which is exactly the wrong trade for a graph with nested arms — the case where a fixture that
 * *looks* right names the wrong step and the test fails for a reason the test wrote.
 *
 * ### The shape is the model's
 *
 * `step` is an `ActionStep`, `branch` is an arm of it, and the ids are the document's own, so a
 * fixture reads like the JSON a person would hand-write. That is also what keeps the fixtures
 * honest: an assertion about `step0.then.step0` can be traced to the line that wrote it.
 */
@DslMarker
internal annotation class ActionSequenceDsl

/** One handler, written step by step. */
internal fun sequence(block: SequenceBuilder.() -> Unit): ActionSequence =
    SequenceBuilder().apply(block).build()

/** The steps of the sequence being declared. */
@ActionSequenceDsl
internal class SequenceBuilder internal constructor() {
    private val steps: MutableList<ActionStep> = mutableListOf()

    /** Appends one step; [arms] declares the branches it owns, in the order they are written. */
    fun step(
        action: String,
        args: Map<PropertyKey, PropertyValue> = emptyMap(),
        arms: ArmBuilder.() -> Unit = {},
    ) {
        steps += ActionStep(
            action = ActionId(action),
            args = args,
            branches = ArmBuilder().apply(arms).build(),
        )
    }

    internal fun build(): ActionSequence = ActionSequence(steps.toList())
}

/** The named arms of the step being declared. */
@ActionSequenceDsl
internal class ArmBuilder internal constructor() {
    private val arms: MutableMap<BranchName, ActionSequence> = mutableMapOf()

    /** Declares one arm; its body is a sequence like any other. */
    fun branch(name: String, block: SequenceBuilder.() -> Unit) {
        arms[BranchName(name)] = sequence(block)
    }

    internal fun build(): Map<BranchName, ActionSequence> = arms.toMap()
}

/** The condition `flow.if` takes. */
internal val COND: PropertyKey = PropertyKey("cond")

/**
 * The fixture both graph tests read: an `if` with one step in each arm.
 *
 * `cond` is the `Bool` the spec declares — not an `Int32` that happens to fit the field — because
 * the fixture is also what the argument tests typecheck, and a fixture the analysis would refuse
 * for the wrong reason is a fixture that hides the defect it was written to catch.
 */
internal fun conditional(): ActionSequence = sequence {
    step("flow.if", args = mapOf(COND to PropertyValue.Const(Value.Bool(true)))) {
        branch("then") { step("nav.back") }
        branch("else") { step("ui.showSnackbar") }
    }
}
