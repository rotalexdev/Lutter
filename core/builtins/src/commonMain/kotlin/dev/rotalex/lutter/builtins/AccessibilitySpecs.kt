package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.prop

/**
 * The accessibility properties interactive specs declare beside their own.
 *
 * One object because the four facts are engine-wide: neither backend emits them
 * through the component's composeCall binding, so each spec declaring its own
 * spelling would give four chances to drift. [role] is a factory rather than a
 * shared val because the expected role is the component's own, and its default
 * is how analysis knows what contradicts it.
 */
public object AccessibilitySpecs {
    /** The spoken label; absent, the component's own semantics speak. */
    public val label: PropertySpec<String?> =
        prop(
            "a11yLabel",
            TypeRef.Nullable(TypeRef.Str),
            editor = EditorHints.Text(multiline = true),
            doc = "How accessibility services name this element.",
        )

    /** Hidden from accessibility services entirely when true. */
    public val hidden: PropertySpec<Boolean> =
        prop(
            "a11yHidden",
            TypeRef.Bool,
            default = Value.Bool(false),
            editor = EditorHints.Toggle,
            doc = "Skip this element in accessibility traversal.",
        )

    /** Declared focus position; Compose traversal is requester-based, so this travels as data. */
    public val focusOrder: PropertySpec<Int?> =
        prop(
            "a11yFocusOrder",
            TypeRef.Nullable(TypeRef.Int32),
            editor = EditorHints.Numeric(min = 0.0, step = 1.0, hardRange = true),
            doc = "Declared focus traversal position.",
        )

    /** The role, defaulting to [expected] — the one value analysis does not call a contradiction. */
    public fun role(expected: String?): PropertySpec<String> =
        prop(
            "a11yRole",
            TypeRef.Str,
            default = expected?.let { Value.Str(it) },
            editor = EditorHints.Text(),
            doc = "The accessibility role name, e.g. Button.",
        )
}
