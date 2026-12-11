package dev.rotalex.lutter.model.dsl

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value

/**
 * The action-sequence half of the document DSL (Phase 29, task 1): builders over
 * `ActionStep`/`ActionSequence` so a handler reads as the steps it runs instead of
 * nested constructor calls with two maps spelled inline.
 *
 * An action sequence is a declaration — data the document carries, built once and
 * read by every pass — so it takes the DSL side of D42, exactly like the expression
 * builders in `ExpressionDsl.kt`. These functions construct exactly the shapes they
 * name and nothing else: no validation (an unknown action id still decodes, and
 * analysis reports it), no defaults beyond the ones `ActionStep` itself declares.
 * A document built through this DSL is byte-identical to one built by hand, which
 * `ActionDslTest` pins per shape.
 */

/** A literal step argument: `constArg("route", Value.Str("/home"))` inside `stepOf`'s args. */
public fun constArg(key: PropertyKey, value: Value): Pair<PropertyKey, PropertyValue> =
    key to PropertyValue.Const(value)

/** A literal step argument, naming the key as a string. */
public fun constArg(key: String, value: Value): Pair<PropertyKey, PropertyValue> =
    constArg(PropertyKey(key), value)

/** A computed step argument: `computedArg("value", stateOf("s_count") plus constOf(1))`. */
public fun computedArg(key: PropertyKey, expr: Expr): Pair<PropertyKey, PropertyValue> =
    key to PropertyValue.Computed(expr)

/** A computed step argument, naming the key as a string. */
public fun computedArg(key: String, expr: Expr): Pair<PropertyKey, PropertyValue> =
    computedArg(PropertyKey(key), expr)

/**
 * One named sub-sequence for [stepOf]'s branches: `armOf("then", sequenceOf(...))`.
 *
 * Branch names are the action's own vocabulary (`flow.if`'s are `then`/`else`, §11.2),
 * so this helper takes the name as written rather than choosing it.
 */
public fun armOf(name: BranchName, sequence: ActionSequence): Pair<BranchName, ActionSequence> =
    name to sequence

/** One named sub-sequence, naming the arm as a string. */
public fun armOf(name: String, sequence: ActionSequence): Pair<BranchName, ActionSequence> =
    armOf(BranchName(name), sequence)

/** One step: `stepOf("nav.navigate", args = mapOf(constArg("route", Value.Str("/home"))))`. */
public fun stepOf(
    action: ActionId,
    args: Map<PropertyKey, PropertyValue> = emptyMap(),
    branches: Map<BranchName, ActionSequence> = emptyMap(),
): ActionStep = ActionStep(action, args, branches)

/** One step, naming the action as a string. */
public fun stepOf(
    action: String,
    args: Map<PropertyKey, PropertyValue> = emptyMap(),
    branches: Map<BranchName, ActionSequence> = emptyMap(),
): ActionStep = stepOf(ActionId(action), args, branches)

/** A sequence of steps, in execution order: `sequenceOf(stepOf("nav.back"))`. */
public fun sequenceOf(vararg steps: ActionStep): ActionSequence = ActionSequence(steps.toList())

/** `first then second`: a two-step sequence, chainable left to right. */
public infix fun ActionStep.then(step: ActionStep): ActionSequence =
    ActionSequence(listOf(this, step))

/** `sequence then step`: appends one step to a sequence being built. */
public infix fun ActionSequence.then(step: ActionStep): ActionSequence =
    ActionSequence(steps + step)
