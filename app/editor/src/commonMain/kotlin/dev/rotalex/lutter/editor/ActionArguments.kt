package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.action.ArgShape

/**
 * What kind of control one argument needs, which is the whole of what the spec cannot say.
 *
 * `ActionSpec.params` types an argument; `ArgRule` shapes one whose type lives in the document.
 * The three controls the pane can draw are the three shapes that difference produces — a text
 * field, a picker over the states in scope, and one field per position of a callee's signature —
 * so this enum is a UI decision, not a model one, and it lives beside the pane rather than in
 * `engine/schema`.
 */
internal enum class ArgKind {

    /** A text field: the value is written as an expression and parsed back. */
    Literal,

    /** A picker over the states in scope: the argument is a reference, never a value. */
    State,

    /** One field per position of the callee's declaration, combined into a list. */
    Positional,
}

/**
 * One argument a step may carry, in the order the spec declares it.
 *
 * [value] is what the document holds, so a field starts with the document's own text rather than
 * with the spec's default — a default is what an *absent* argument means, and writing it would
 * turn "the document says nothing" into "the document says the default", which is a different
 * document and a spurious undo entry.
 *
 * [type] is the parameter's declared type when the spec typed it, and null otherwise; [callee] is
 * the argument naming the declaration a [ArgKind.Positional] list is typed by. Both are carried
 * rather than looked up twice: the pane needs them per field and the spec is the only place they
 * come from.
 */
internal data class ArgField(
    val key: PropertyKey,
    val kind: ArgKind,
    val required: Boolean,
    val doc: String,
    val value: PropertyValue?,
    val type: TypeRef? = null,
    val callee: PropertyKey? = null,
)

/**
 * The argument editor's model: the fields one step has, from its action's declaration alone.
 *
 * ### Parameters first, then rules
 *
 * A spec declares its arguments in two lists because they answer two different questions, and the
 * pane shows them in one list because a person filling a step does not care which list a field came
 * from. Parameters come first so a typed field — the common case, and the one with a default worth
 * seeing — sits above the shaped ones. A key declared by both lists appears once, as a parameter:
 * the type is the more specific answer, and a spec that declares both is a spec bug the analysis
 * already reports.
 *
 * ### Nothing here knows the document
 *
 * Which states are in scope, what a state's declaration types, and what a callee's signature is
 * are questions about a document and a page, and the pane answers them where it already holds
 * both. Keeping them out is what makes this function testable against a spec alone, and what makes
 * it true for a plugin action the editor has never seen.
 */
internal fun argFields(
    spec: ActionSpec,
    args: Map<PropertyKey, PropertyValue>,
): List<ArgField> {
    val fields = mutableListOf<ArgField>()
    val seen = mutableSetOf<PropertyKey>()
    for (param in spec.params) {
        if (!seen.add(param.key)) continue
        fields += ArgField(
            key = param.key,
            kind = ArgKind.Literal,
            required = param.required,
            doc = param.doc,
            value = args[param.key],
            type = param.type,
        )
    }
    for (rule in spec.argRules) {
        if (!seen.add(rule.key)) continue
        fields += ArgField(
            key = rule.key,
            kind = when (rule.shape) {
                ArgShape.StateRef -> ArgKind.State
                ArgShape.TargetValue, ArgShape.ElementValue -> ArgKind.Literal
                is ArgShape.Positional -> ArgKind.Positional
            },
            required = rule.required,
            doc = rule.doc,
            value = args[rule.key],
            callee = (rule.shape as? ArgShape.Positional)?.callee,
        )
    }
    return fields
}

/**
 * The argument that names the state this step writes, or null when the step names none.
 *
 * It is the first `StateRef` rule that names a state, which is exactly the reading `ActionPass`
 * uses to type a `TargetValue` — the two must agree, or the editor would type a field by one
 * declaration while the analysis checked it against another.
 */
internal fun stateTarget(spec: ActionSpec, args: Map<PropertyKey, PropertyValue>): StateId? {
    for (rule in spec.argRules) {
        if (rule.shape != ArgShape.StateRef) continue
        stateNamed(args[rule.key])?.let { return it }
    }
    return null
}

/** The state [value] names by reference, or null when it names none. */
internal fun stateNamed(value: PropertyValue?): StateId? {
    val expr = (value as? PropertyValue.Computed)?.expr ?: return null
    return ((expr as? Expr.Ref)?.target as? RefTarget.State)?.id
}

/** The argument text a state picker writes: a reference, which is never the state's value. */
internal fun stateReference(id: StateId): PropertyValue =
    PropertyValue.Computed(Expr.Ref(RefTarget.State(id)))

/**
 * The literal items a positional list holds, or null when the argument is not a written list.
 *
 * A computed list is legal and unchecked by the analysis, and the pane does not write one: a
 * positional argument is the one place where the *positions* are the meaning, so a value whose
 * length only exists at run time cannot be filled position by position. The field shows the list's
 * items and leaves anything else alone rather than rewriting it into an empty list.
 */
internal fun positionalItems(value: PropertyValue?): List<Value>? =
    ((value as? PropertyValue.Const)?.value as? Value.ListOf)?.items

/**
 * The name a positional rule's callee argument carries, or null when the step names none.
 *
 * A callee is a document name, so a step whose callee is computed or absent has no signature to
 * type positions by — the analysis reports the first as a dangling reference and leaves the second
 * alone, and the pane does the same: no fields rather than fields it cannot type.
 */
internal fun calleeName(args: Map<PropertyKey, PropertyValue>, callee: PropertyKey): String? =
    ((args[callee] as? PropertyValue.Const)?.value as? Value.Str)?.v

/** One literal as the text a field shows. */
internal fun valueText(value: Value): String = PropertyText.of(PropertyValue.Const(value))

/**
 * The literal [text] spells, or null when it spells none.
 *
 * Null covers both "not an expression" and "an expression that is not a literal", because a
 * positional item is a `Value` in the document: a computed item cannot be written into
 * `Const(ListOf(...))`, and a field that accepted one would silently write something else.
 */
internal fun literalValue(text: String): Value? =
    ((PropertyText.apply(text) as? PropertyEdit.Value)?.value as? PropertyValue.Const)?.value

/** The list a positional argument writes, from the items its fields hold. */
internal fun positionalValue(items: List<Value>): PropertyValue =
    PropertyValue.Const(Value.ListOf(items))
