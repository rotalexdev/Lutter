package dev.rotalex.lutter.analysis.diagnostic

import dev.rotalex.lutter.model.diagnostic.DiagnosticCode

/**
 * The diagnostic codes passes 1, 3, 4, 5 and 6 emit — exactly PLAN §17.3's rows for those passes.
 *
 * Passes 2 and 8 own the rest and do not exist yet; their codes arrive with them rather than as
 * untested constants here.
 */
public object DiagnosticCodes {
    public val StructDuplicateId: DiagnosticCode = DiagnosticCode("struct.duplicate_id")
    public val StructMissingNode: DiagnosticCode = DiagnosticCode("struct.missing_node")
    public val StructCycle: DiagnosticCode = DiagnosticCode("struct.cycle")
    public val StructOrphan: DiagnosticCode = DiagnosticCode("struct.orphan")
    public val StructMultipleParents: DiagnosticCode = DiagnosticCode("struct.multiple_parents")
    public val StructMissingRoot: DiagnosticCode = DiagnosticCode("struct.missing_root")
    public val ComponentUnknown: DiagnosticCode = DiagnosticCode("component.unknown")
    public val ComponentSlotUnknown: DiagnosticCode = DiagnosticCode("component.slot_unknown")
    public val ComponentSlotCardinality: DiagnosticCode = DiagnosticCode("component.slot_cardinality")
    public val ComponentChildNotAllowed: DiagnosticCode = DiagnosticCode("component.child_not_allowed")
    public val ComponentConflictingProperties: DiagnosticCode =
        DiagnosticCode("component.conflicting_properties")
    public val PropUnknown: DiagnosticCode = DiagnosticCode("prop.unknown")
    public val PropRequiredMissing: DiagnosticCode = DiagnosticCode("prop.required_missing")
    public val PropTypeMismatch: DiagnosticCode = DiagnosticCode("prop.type_mismatch")
    public val PropEnumEntryInvalid: DiagnosticCode = DiagnosticCode("prop.enum_entry_invalid")
    public val PropRange: DiagnosticCode = DiagnosticCode("prop.range")
    public val PropNotBindable: DiagnosticCode = DiagnosticCode("prop.not_bindable")
    public val PropIconUnregistered: DiagnosticCode = DiagnosticCode("prop.icon_unregistered")
    public val BreakpointRowOrder: DiagnosticCode = DiagnosticCode("breakpoint.row_order")
    public val BreakpointUnknownNode: DiagnosticCode = DiagnosticCode("breakpoint.unknown_node")
    public val BreakpointUnknownSlot: DiagnosticCode = DiagnosticCode("breakpoint.unknown_slot")
    public val BreakpointUnknownProperty: DiagnosticCode = DiagnosticCode("breakpoint.unknown_property")
    public val BreakpointNonConstOverride: DiagnosticCode = DiagnosticCode("breakpoint.non_const_override")
    public val A11yLabelMissing: DiagnosticCode = DiagnosticCode("a11y.label_missing")
    public val A11yRoleMismatch: DiagnosticCode = DiagnosticCode("a11y.role_mismatch")

    /**
     * A theme default shadowed by an explicit value. A warning, not an error: the document is
     * legal, and what it loses is the theme's default — the kind of thing a person reading the
     * theme wants told, not blocked by.
     */
    public val PropDefaultShadowed: DiagnosticCode = DiagnosticCode("prop.default_shadowed")
    public val ValueNonFinite: DiagnosticCode = DiagnosticCode("value.non_finite")
    public val ModifierUnknown: DiagnosticCode = DiagnosticCode("modifier.unknown")

    /**
     * A modifier the target component's `ModifierPolicy` does not accept. Distinct from
     * `modifier.unknown` (the type is not registered at all) and from `modifier.scope_missing`
     * (the type exists but the slot provides no scope it needs): here the modifier is known and
     * in scope, and the component simply refuses it — up to `ModifierPolicy.None`, which is how
     * a binding without a modifier parameter (`m3.Dialog`) states that fact in its spec rather
     * than in prose.
     */
    public val ModifierNotAllowed: DiagnosticCode = DiagnosticCode("modifier.not_allowed")
    public val ModifierScopeMissing: DiagnosticCode = DiagnosticCode("modifier.scope_missing")
    public val ModifierArgInvalid: DiagnosticCode = DiagnosticCode("modifier.arg_invalid")
    public val RefDangling: DiagnosticCode = DiagnosticCode("ref.dangling")
    public val RefKindMismatch: DiagnosticCode = DiagnosticCode("ref.kind_mismatch")
    public val TokenUnknown: DiagnosticCode = DiagnosticCode("token.unknown")
    public val ResourceUnknown: DiagnosticCode = DiagnosticCode("resource.unknown")
    public val ResourceKindMismatch: DiagnosticCode = DiagnosticCode("resource.kind_mismatch")
    public val ResourceDefaultLocaleMissing: DiagnosticCode = DiagnosticCode("resource.default_locale_missing")
    public val ResourcePluralOtherMissing: DiagnosticCode = DiagnosticCode("resource.plural_other_missing")
    public val ResourcePluralsMisplaced: DiagnosticCode = DiagnosticCode("resource.plurals_misplaced")
    public val ResourceLocaleMalformed: DiagnosticCode = DiagnosticCode("resource.locale_malformed")
    public val AsyncNonSuspendRead: DiagnosticCode = DiagnosticCode("async.non_suspend_read")

    /**
     * The theme's `componentDefaults` rows (§14.2), where the pass that owns a theme's shape
     * is the schema: a default names a component type, a property key and a value, and all
     * three are checked against the schema rather than against any node.
     */
    public val ThemeComponentUnknown: DiagnosticCode = DiagnosticCode("theme.component_unknown")
    public val ThemeDefaultUnknown: DiagnosticCode = DiagnosticCode("theme.default_unknown")
    public val ThemeDefaultTypeMismatch: DiagnosticCode = DiagnosticCode("theme.default_type_mismatch")
    public val ThemeDefaultNotConst: DiagnosticCode = DiagnosticCode("theme.default_not_const")

    /**
     * §27.2's load-time rows, emitted by pass 3 because that is the pass holding both the document
     * and the schema: a document records the plugins it was authored against, and analysis is the
     * first layer that knows which plugins the host actually installed. Versions compare by exact
     * string equality (ADR-018). The document-level counterpart of the container's own refusals.
     */
    public val PluginMissing: DiagnosticCode = DiagnosticCode("plugin.missing")
    public val PluginVersionMismatch: DiagnosticCode = DiagnosticCode("plugin.version_mismatch")

    /**
     * The expression rows (§17.3), emitted by pass 5. A fourth member of the same family —
     * `ref.dangling` and `ref.kind_mismatch` — already answers for references outside an
     * expression, so an expression's own failures name the expression instead of borrowing a
     * code that says nothing about where it was found.
     */
    public val ExprUnknownFunction: DiagnosticCode = DiagnosticCode("expr.unknown_function")
    public val ExprTypeMismatch: DiagnosticCode = DiagnosticCode("expr.type_mismatch")
    public val ExprNullableAccess: DiagnosticCode = DiagnosticCode("expr.nullable_access")
    public val ExprUnresolvedRef: DiagnosticCode = DiagnosticCode("expr.unresolved_ref")

    /**
     * The action rows (§17.3), emitted by pass 6. `nav.args_mismatch` sits with them rather than
     * in pass 4's block because §13.1's rule reads a step's arguments, and only pass 6 walks a
     * step: pass 4 reads a node's properties and modifiers and never reaches into a handler.
     */
    public val ActionUnknown: DiagnosticCode = DiagnosticCode("action.unknown")
    public val ActionArgInvalid: DiagnosticCode = DiagnosticCode("action.arg_invalid")

    /**
     * §12.3's write rule, on the declaration a `state.set` names. Not `arg_invalid`: the
     * argument is present and correctly shaped, and what is refused is the state it names.
     */
    public val ActionStateNotWritable: DiagnosticCode = DiagnosticCode("action.state_not_writable")
    public val ActionStateNotList: DiagnosticCode = DiagnosticCode("action.state_not_list")
    public val NavArgsMismatch: DiagnosticCode = DiagnosticCode("nav.args_mismatch")

    /**
     * A document name the generator emits itself. §17.3's naming family, but not pass 2's:
     * pass 2 cannot exist yet, because which names are reserved is a property of the strategies
     * and `:engine:analysis` may not reach `:engine:codegen`. `KotlinGenerator` emits this
     * before the first file, which is §16.7's rule with the pass that would have held it absent.
     */
    public val NameReserved: DiagnosticCode = DiagnosticCode("name.reserved")

    /**
     * The codegen feasibility rows (§17.3). Owned by pass 8, defined here so the
     * generator's result already speaks the catalog before that pass exists.
     */
    public val CodegenNoBinding: DiagnosticCode = DiagnosticCode("codegen.no_binding")
    public val CodegenStrategyUnsupported: DiagnosticCode = DiagnosticCode("codegen.strategy_unsupported")
    public val CodegenNameCollision: DiagnosticCode = DiagnosticCode("codegen.name_collision")

    /**
     * A `TypeRef` the generator cannot spell as Kotlin. Separate from `codegen.no_binding`
     * because the binding was found and read: what is missing is a Kotlin name for a type,
     * which is a fact about the type and not about the component that carries it.
     */
    public val CodegenNoTypeSpelling: DiagnosticCode = DiagnosticCode("codegen.no_type_spelling")

    /**
     * The Phase 26 scale rows (§29), emitted by pass 1 because each is a claim about the whole
     * graph, not about one node's schema fit. Every metric carries a warning band and an error
     * ceiling (PerformanceLimits); only the ceiling fails a document, which is what makes a
     * thousand-child column a red CI job rather than a note on a green one.
     */
    public val PerfLargeColumn: DiagnosticCode = DiagnosticCode("perf.large_column")
    public val PerfDeepNesting: DiagnosticCode = DiagnosticCode("perf.deep_nesting")
    public val PerfNodeBudget: DiagnosticCode = DiagnosticCode("perf.node_budget")
}
