package dev.rotalex.lutter.model.ids

/**
 * The accessibility property keys every backend reads by name.
 *
 * One home in the model because the schema declares them (builtins), analysis
 * checks them (SchemaPass) and both emitters consume them (codegen, runtime);
 * a key spelled in two modules is a divergence waiting for its first typo.
 */
public object A11yPropertyKeys {
    /** The spoken label: semantics `contentDescription`. */
    public val Label: PropertyKey = PropertyKey("a11yLabel")

    /** The element role name, e.g. `"Button"`; the spec's default is the expected one. */
    public val Role: PropertyKey = PropertyKey("a11yRole")

    /** Whether accessibility services skip this node entirely. */
    public val Hidden: PropertyKey = PropertyKey("a11yHidden")

    /** The declared focus traversal position, carried as a custom semantics property. */
    public val FocusOrder: PropertyKey = PropertyKey("a11yFocusOrder")

    /** All four, for walks that must treat the group as one authorial fact. */
    public val all: Set<PropertyKey> = setOf(Label, Role, Hidden, FocusOrder)
}
