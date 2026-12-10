package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value

/**
 * One typed property of a component. `T` is phantom: renderer access types itself through it.
 *
 * A plain class, as PLAN §7.1 spells it. Bounds live in [PropertyRule], not here: §9.2 puts
 * length and range limits on the spec, and a type says what a value is rather than how much
 * of it one field accepts.
 */
public class PropertySpec<T>(
    /** The property's key, as documents write it. */
    public val key: PropertyKey,
    /** The declared type a value must fit. */
    public val type: TypeRef,
    /** The value analysis fills when the node writes none; null means no default. */
    public val default: Value? = null,
    /** Whether a node of this component must write it. */
    public val required: Boolean = false,
    /** Whether a computed expression may bind here. */
    public val bindable: Boolean = true,
    /** Which editor affordance this property gets. */
    public val editor: EditorHints = EditorHints.None,
    /** One line of help text for the inspector. */
    public val doc: String = "",
    /** When set, a resource reference of this kind is accepted in place of a literal. */
    public val resourceKind: ResourceKind? = null,
)

/**
 * Which editor affordance a property gets. One variant today; the column it answers (§9.2)
 * grows with the editor, not with the engine.
 */
public sealed interface EditorHints {
    public data object None : EditorHints
}

/**
 * Declarative cross-property checks (§17.4): exclusivity, presence, numeric bounds, slot needs.
 *
 * Sets, not varargs: the keys are value classes, which Kotlin forbids as vararg elements.
 */
public sealed interface PropertyRule {
    /** At most one of [keys] may be present (§7.2's spacing-vs-arrangement case). */
    public data class MutuallyExclusive(public val keys: Set<PropertyKey>) : PropertyRule

    /** At least one of [keys] must be present. */
    public data class RequiresOneOf(public val keys: Set<PropertyKey>) : PropertyRule

    /** A numeric bound. Doubles, not values: a bound is author data, not a document literal. */
    public data class Range(
        /** The numeric property being bounded. */
        public val key: PropertyKey,
        /** Inclusive lower bound; null means unbounded below. */
        public val min: Double? = null,
        /** Inclusive upper bound; null means unbounded above. */
        public val max: Double? = null,
    ) : PropertyRule

    /** Filling [slot] requires [keys] to be present. */
    public data class SlotRequires(public val slot: SlotName, public val keys: Set<PropertyKey>) :
        PropertyRule
}
