package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value

/**
 * One typed property of a component. `T` is phantom: renderer access types itself through it.
 *
 * A plain class, as spells it. Bounds live in [PropertyRule], not here: puts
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
 * Which editor affordance a property gets. A hint refines presentation and
 * editor-side constraints only: the declared type decides what values exist,
 * and a hint never adds, removes or reinterprets a value. Entries for a
 * choice live in the schema's type registry, never in the hint, so the two
 * cannot drift apart.
 */
public sealed interface EditorHints {
    /** No declared presentation: the editor derives one from the type. */
    public data object None : EditorHints

    /** Colour swatch + picker. Only valid on `Color` (optionally nullable). */
    public data class Color(
        val allowAlpha: Boolean = true,
    ) : EditorHints

    /** One-of choice; entries come from the schema, never from the hint. */
    public data class Choice(
        val presentation: Presentation = Presentation.Dropdown,
    ) : EditorHints {
        public enum class Presentation { Dropdown, Segmented, AlignmentGrid }
    }

    /** Boolean switch. Only valid on `Bool` (optionally nullable). */
    public data object Toggle : EditorHints

    /**
     * Numeric field + steppers, optionally a slider and label scrub.
     *
     * `min`/`max` are editor range, not engine validation, unless [hardRange]:
     * a soft range only spans the slider, and the field accepts any finite
     * value. With `hardRange`, a commit outside the range is refused in the
     * editor and nothing is dispatched.
     */
    public data class Numeric(
        val min: Double? = null,
        val max: Double? = null,
        val step: Double = 1.0,
        val slider: Boolean = false,
        val unit: Unit = Unit.Plain,
        val hardRange: Boolean = false,
    ) : EditorHints {
        public enum class Unit { Plain, Dp, Sp, Percent }

        init {
            require(step > 0.0) { "Numeric hint step must be positive, was $step" }
            require(min == null || max == null || min < max) { "Numeric hint min must be below max" }
            if (slider) {
                require(min != null && max != null) { "Numeric hint slider needs both bounds" }
                require(min!!.isFinite() && max!!.isFinite()) { "Numeric hint slider bounds must be finite" }
            }
        }
    }

    /** Text entry; resource-backed text adds the literal/resource mode. */
    public data class Text(
        val multiline: Boolean = false,
        val maxLength: Int? = null,
    ) : EditorHints {
        init {
            require(maxLength == null || maxLength > 0) { "Text hint maxLength must be positive" }
        }
    }

    /** Pick a declared resource; only valid when `resourceKind != null`. */
    public data object ResourcePicker : EditorHints

    /** Searchable icon picker over the registered icon sets. */
    public data object IconPicker : EditorHints

    /** Theme-token picker; the kind comes from `TypeRef.Token(kind)`. */
    public data object TokenPicker : EditorHints

    /** Row editor for `ListOf(Str)`: add / edit / remove / reorder rows. */
    public data object StringList : EditorHints

    /** Force the expression editor even though a typed control exists. */
    public data object Expression : EditorHints
}

/**
 * Declarative cross-property checks: exclusivity, presence, numeric bounds, slot needs.
 *
 * Sets, not varargs: the keys are value classes, which Kotlin forbids as vararg elements.
 */
public sealed interface PropertyRule {
    /** At most one of [keys] may be present. */
    public data class MutuallyExclusive(
        public val keys: Set<PropertyKey>,
    ) : PropertyRule

    /** At least one of [keys] must be present. */
    public data class RequiresOneOf(
        public val keys: Set<PropertyKey>,
    ) : PropertyRule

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
    public data class SlotRequires(
        public val slot: SlotName,
        public val keys: Set<PropertyKey>,
    ) : PropertyRule
}
