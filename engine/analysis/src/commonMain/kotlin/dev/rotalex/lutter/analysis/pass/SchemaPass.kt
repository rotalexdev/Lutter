package dev.rotalex.lutter.analysis.pass

import dev.rotalex.lutter.analysis.diagnostic.DiagnosticCodes
import dev.rotalex.lutter.analysis.scope.ScopeAnalysis
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.BreakpointRow
import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.A11yPropertyKeys
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.component.Cardinality
import dev.rotalex.lutter.schema.component.ChildFilter
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.ModifierPolicy
import dev.rotalex.lutter.schema.component.PropertyRule
import dev.rotalex.lutter.schema.component.ScopeId
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.kind.ValueKinds
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec

/**
 * Pass 3: every node against its spec — props, rules, slots, modifiers and their scopes.
 *
 * Computed values only fail when the property refuses bindings; typing them is pass 5.
 *
 * [visit] narrows the node walk to the dirty closure. One thing deliberately escapes it: the
 * §14.2 shadowing report is a claim about what the whole document writes, so [explicit] is still
 * built from every node when the walk is narrowed — a cheap read of each node's property names,
 * with no per-node validation. The full path keeps collecting it inside the validating walk.
 */
internal class SchemaPass(
    private val schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
    private val scopesOf: ((NodeId) -> Set<ScopeId>)? = null,
    private val visit: ((NodeId) -> Boolean)? = null,
) : AnalysisPass {

    /** States a host call binds (D47), for this run; recomputed at its head. */
    private var asyncBoundStates: Set<StateId> = emptySet()
    override val name: String = "schema"
    override val blocking: Boolean = false

    override fun run(document: UiDocument): List<Diagnostic> {
        asyncBoundStates = asyncBoundStatesOf(document)
        val diags = mutableListOf<Diagnostic>()
        // A caller inside the incremental path hands over its own lookup (one node at a time);
        // with none, the full map is built once and every ask answers from it, as before.
        val scopes: (NodeId) -> Set<ScopeId> = scopesOf ?: run {
            val full = ScopeAnalysis.computeScopes(document, { schema.components[it] })
            val lookup: (NodeId) -> Set<ScopeId> = { id -> full[id] ?: emptySet() }
            lookup
        }
        // §14.2's shadowing report needs to know what the document writes explicitly, so the
        // node walk collects one key set per component type while it validates. When the walk is
        // narrowed to the dirty closure, the key set is collected up front from every node
        // instead: a node whose type the schema does not register can only add keys for a type
        // the shadowing report never consults, so reading `props.keys` without a spec lookup is
        // not a loss of answer.
        val explicit: LinkedHashMap<ComponentType, MutableSet<PropertyKey>> = LinkedHashMap()
        if (visit != null) {
            for (id in document.nodes.ids()) {
                val node = document.nodes[id] ?: continue
                explicit.getOrPut(node.type) { LinkedHashSet() }.addAll(node.props.keys)
            }
        }
        for (id in document.nodes.ids()) {
            if (visit != null && !visit(id)) continue
            val node = document.nodes[id] ?: continue
            val spec = schema.components[node.type]
            if (spec == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ComponentUnknown, DiagnosticLocation(nodeId = id),
                    "Unknown component type '${node.type}' (node '$id')",
                    mapOf("type" to node.type.value, "node" to id.value),
                )
                continue
            }
            if (visit == null) {
                explicit.getOrPut(node.type) { LinkedHashSet() }.addAll(node.props.keys)
            }
            checkProps(document, node, spec, diags)
            checkRules(node, spec, diags)
            checkIcons(document, node, spec, diags)
            checkA11y(document, node, spec, diags)
            checkSlots(document, node, spec, diags)
            checkModifiers(document, node, spec, scopes(id), diags)
        }
        checkThemeDefaults(document, explicit, diags)
        checkResources(document, diags)
        checkBreakpoints(document, diags)
        checkBreakpoints(document, diags)
        // Document-level, so unconditional: a narrowed walk is about nodes, and a plugin
        // requirement is a statement about the document as a whole.
        checkPlugins(document, diags)
        return diags
    }

    /**
     * §27.2: what the document says it was authored against, against what is installed.
     *
     * The document's `meta.plugins` is a claim the host may not be able to honour, and generating
     * against a schema that cannot speak a document's components would produce code that compiles
     * and does the wrong thing. Both failures are errors, not warnings: §27.2 calls this a
     * refusal, and a warning would let `lutter generate` proceed past it.
     *
     * Versions compare by exact string equality — ADR-018 records why no range grammar exists.
     * That makes a mismatch louder than a range check would be: any other spelling is refused,
     * including a newer compatible build. It is the honest reading of a rule nobody has specified
     * further, and widening it later is a decision with a grammar behind it.
     */
    private fun checkPlugins(document: UiDocument, diags: MutableList<Diagnostic>) {
        for (requirement in document.meta.plugins) {
            val installed = schema.contributors.firstOrNull { it.id == requirement.id }
            val location = DiagnosticLocation(path = listOf("meta", "plugins", requirement.id.value))
            if (installed == null) {
                diags += Diagnostic(
                    Severity.Error,
                    DiagnosticCodes.PluginMissing,
                    location,
                    "Document requires plugin '${requirement.id}' '${requirement.version}', " +
                        "which this schema does not provide",
                    mapOf("plugin" to requirement.id.value, "version" to requirement.version),
                )
            } else if (installed.version != requirement.version) {
                diags += Diagnostic(
                    Severity.Error,
                    DiagnosticCodes.PluginVersionMismatch,
                    location,
                    "Document requires plugin '${requirement.id}' '${requirement.version}', " +
                        "but '${installed.version}' is installed",
                    mapOf(
                        "plugin" to requirement.id.value,
                        "required" to requirement.version,
                        "installed" to installed.version,
                    ),
                )
            }
        }
    }

    /**
     * The theme's `componentDefaults` against the schema (§14.2): a default names a component
     * type, a property that type declares and a plain constant of that property's type. Any
     * other spelling is theme configuration the resolver would silently ignore, which is why
     * each one fails visibly here rather than at a node that happens to consult it. A default
     * the document shadows is not broken, only dead — that one is a warning.
     */
    private fun checkThemeDefaults(
        document: UiDocument,
        explicit: Map<ComponentType, Set<PropertyKey>>,
        diags: MutableList<Diagnostic>,
    ) {
        for ((themeId, theme) in document.themes) {
            val location = DiagnosticLocation(path = listOf("themes", themeId.value))
            for ((type, defaults) in theme.componentDefaults) {
                val spec = schema.components[type]
                if (spec == null) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ThemeComponentUnknown, location,
                        "Theme '$themeId' defaults component '${type.value}', which the schema does not register",
                        mapOf("theme" to themeId.value, "type" to type.value),
                    )
                    continue
                }
                for ((key, value) in defaults) {
                    val keyLocation = DiagnosticLocation(
                        path = listOf("themes", themeId.value, type.value, key.value),
                    )
                    if (spec.properties.none { it.key == key }) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.ThemeDefaultUnknown, keyLocation,
                            "Theme '$themeId' defaults '${key.value}', which '${type.value}' does not declare",
                            mapOf("theme" to themeId.value, "type" to type.value, "property" to key.value),
                        )
                        continue
                    }
                    if (value !is PropertyValue.Const) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.ThemeDefaultNotConst, keyLocation,
                            "Theme '$themeId' defaults '${key.value}' with an expression; a default is what the resolver writes when the document wrote nothing, so only a constant can be one",
                            mapOf("theme" to themeId.value, "type" to type.value, "property" to key.value),
                        )
                    } else {
                        val declared = spec.properties.first { it.key == key }
                        if (!acceptsValue(declared.type, value.value)) {
                            diags += Diagnostic(
                                Severity.Error, DiagnosticCodes.ThemeDefaultTypeMismatch, keyLocation,
                                "Theme '$themeId' defaults '${key.value}' with ${labelOf(value.value)} but '${type.value}' declares ${labelOf(declared.type)}",
                                mapOf("theme" to themeId.value, "type" to type.value, "property" to key.value, "expected" to labelOf(declared.type), "found" to labelOf(value.value)),
                            )
                        }
                    }
                    if (explicit[type]?.contains(key) == true) {
                        diags += Diagnostic(
                            Severity.Warning, DiagnosticCodes.PropDefaultShadowed, keyLocation,
                            "Theme '$themeId' defaults '${type.value}.${key.value}', but the document writes it explicitly — the default never reaches a node",
                            mapOf("theme" to themeId.value, "type" to type.value, "property" to key.value),
                        )
                    }
                }
            }
        }
    }

    private fun checkProps(
        document: UiDocument,
        node: Node,
        spec: ComponentSpec,
        diags: MutableList<Diagnostic>,
    ) {
        for ((key, actual) in node.props) {
            val declared = spec.properties.firstOrNull { it.key == key }
            if (declared == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.PropUnknown,
                    DiagnosticLocation(nodeId = node.id, property = key),
                    "Property '${key.value}' is not declared by '${node.type}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "property" to key.value),
                )
                continue
            }
            checkValue(document, node.id, key, declared.type, declared.bindable, declared.resourceKind, actual, null, diags)
        }
        for (declared in spec.properties) {
            if (declared.required && declared.key !in node.props) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.PropRequiredMissing,
                    DiagnosticLocation(nodeId = node.id, property = declared.key),
                    "Property '${declared.key.value}' is required by '${node.type}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "property" to declared.key.value),
                )
            }
        }
    }

    private fun checkValue(
        document: UiDocument,
        nodeId: NodeId,
        key: PropertyKey,
        declared: TypeRef,
        bindable: Boolean,
        resourceKind: ResourceKind?,
        actual: PropertyValue,
        modifierIndex: Int?,
        diags: MutableList<Diagnostic>,
    ) {
        fun location(): DiagnosticLocation =
            DiagnosticLocation(nodeId = nodeId, property = key, modifierIndex = modifierIndex)

        // A modifier argument evaluates synchronously in the applier, with no scope to
        // suspend in — an async-bound state read there would be a settled-value lie (D47).
        if (modifierIndex != null && actual is PropertyValue.Computed) {
            val target = (actual.expr as? Expr.Ref)?.target as? RefTarget.State
            if (target != null && target.id in asyncBoundStates) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.AsyncNonSuspendRead, location(),
                    "Modifier argument reads async-bound state '${target.id}', whose value only " +
                        "settles when a host call completes; appliers evaluate synchronously",
                    mapOf("node" to nodeId.value, "property" to key.value, "state" to target.id.value),
                )
                return
            }
        }
        val const = (actual as? PropertyValue.Const)?.value
        if (const == null) {
            // A computed value on a property that refuses bindings; typing is pass 5.
            if (!bindable) {
                val code = if (modifierIndex == null) DiagnosticCodes.PropNotBindable else DiagnosticCodes.ModifierArgInvalid
                diags += Diagnostic(
                    Severity.Error, code, location(),
                    "Property '${key.value}' does not accept a computed value (node '$nodeId')",
                    mapOf("node" to nodeId.value, "property" to key.value),
                )
            }
            return
        }
        // §10:795's resource row: a spec that declares a resource kind accepts a resource
        // reference where its type says `Str`, and the kind the reference names must match
        // the declaration. Existence is `ReferencePass`'s check — a missing declaration is
        // reported there once, so a kind mismatch is only asked of one that exists.
        if (const is Value.Ref && const.kind == RefKind.Resource && resourceKind != null) {
            val decl = document.resources.keys.firstOrNull { it.value == const.id }
            if (decl != null) {
                val kind = document.resources.getValue(decl).kind
                if (kind != resourceKind) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ResourceKindMismatch, location(),
                        "Property '${key.value}' wants a ${resourceKind.name} resource but '${const.id}' is a ${kind.name} (node '$nodeId')",
                        mapOf("node" to nodeId.value, "property" to key.value, "expected" to resourceKind.name, "found" to kind.name),
                    )
                }
            }
            return
        }
        // A plural value stands where its declaring property says `Str` (D46), the same
        // row a resource reference stands on — with the kind the declaration must carry.
        if (const is Value.Plural && resourceKind != null) {
            val decl = document.resources.keys.firstOrNull { it.value == const.id }
            if (decl != null) {
                val kind = document.resources.getValue(decl).kind
                val stands: Boolean = kind == resourceKind ||
                    (resourceKind == ResourceKind.String && kind == ResourceKind.Plural)
                if (!stands) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ResourceKindMismatch, location(),
                        "Property '${key.value}' wants a ${resourceKind.name} resource but '${const.id}' is a ${kind.name} (node '$nodeId')",
                        mapOf("node" to nodeId.value, "property" to key.value, "expected" to resourceKind.name, "found" to kind.name),
                    )
                }
            }
            return
        }
        if (!acceptsValue(declared, const)) {
            diags += Diagnostic(
                Severity.Error, DiagnosticCodes.PropTypeMismatch, location(),
                "Property '${key.value}' expects ${labelOf(declared)} but found ${labelOf(const)}",
                mapOf("node" to nodeId.value, "property" to key.value, "expected" to labelOf(declared), "found" to labelOf(const)),
            )
            return
        }
        if (declared is TypeRef.Enum && const is Value.Enum) {
            val entries = enumEntries(document, declared.id)
            if (entries == null || const.entry !in entries) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.PropEnumEntryInvalid, location(),
                    "Entry '${const.entry}' is not a member of enum '${declared.id}' (node '$nodeId')",
                    mapOf("node" to nodeId.value, "property" to key.value, "entry" to const.entry),
                )
            }
            return
        }
        if (!isFiniteValue(const)) {
            diags += Diagnostic(
                Severity.Error, DiagnosticCodes.ValueNonFinite, location(),
                "Property '${key.value}' holds a non-finite number (node '$nodeId')",
                mapOf("node" to nodeId.value, "property" to key.value),
            )
        }
    }

    // PLAN §9.1's row: an enum entry is valid when it exists, against the `EnumTypeSpec` the
    // schema registered for the type. Only a `TypeId` the schema declares nothing for falls back
    // to the document's own enum, so a plugin vocabulary is never re-declared per document.
    // The cast is total: an assembly binding a stub in the types slot has no entry here, and the
    // document answers for it rather than the pass throwing.
    private fun enumEntries(document: UiDocument, id: TypeId): List<String>? =
        (schema.types[id] as? EnumTypeSpec)?.entries?.map { it.name }
            ?: document.enums[id]?.entries?.map { it.name }

    // §10:796's validation column: an icon is valid when the (set, name) pair its spec resolves
    // is in the registered set. The declaration this walks is the same `ValueEmit.Icon` the
    // generator resolves, so validation and emission cannot disagree about which pair names an
    // icon. Constant strings only: a computed name is pass 5's business, and unresolvable ones
    // are refused there with the same registry.
    private fun checkIcons(document: UiDocument, node: Node, spec: ComponentSpec, diags: MutableList<Diagnostic>) {
        val binding = spec.codegen as? CodegenBinding.ComposeCall ?: return
        for (param in binding.params) {
            val emit = param.emit as? ValueEmit.Icon ?: continue
            val refId: String? = constRef(node, emit.nameKey)
            if (refId != null) {
                checkIconAlias(document, node, emit, param.param, refId, diags)
                continue
            }
            val setValue: String = constString(node, emit.setKey) ?: continue
            val nameValue: String = constString(node, emit.nameKey) ?: continue
            if (schema.icons[setValue]?.get(nameValue) == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.PropIconUnregistered,
                    DiagnosticLocation(nodeId = node.id, property = emit.setKey),
                    "Icon '" + setValue + "/" + nameValue + "' is not in a registered set (node '" + node.id + "')",
                    mapOf("node" to node.id.value, "property" to param.param),
                )
            }
        }
    }

    /**
     * A `name` reference resolves through its declaration's alias text (`set/name`).
     * A missing declaration is `resource.unknown`'s business; a missing or malformed
     * alias is this pass's, with the same code the constant pair uses.
     */
    private fun checkIconAlias(
        document: UiDocument,
        node: Node,
        emit: ValueEmit.Icon,
        paramName: String,
        refId: String,
        diags: MutableList<Diagnostic>,
    ) {
        val decl = document.resources[ResourceId(refId)] ?: return
        if (decl.kind != ResourceKind.Icon) return
        val alias: String? = decl.variants.firstOrNull { it.qualifiers.isEmpty() }
            ?.let { it.source as? ResourceSource.Text }?.value
        val parts: List<String> = alias?.split('/', limit = 2).orEmpty()
        val setName: String? = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
        val iconName: String? = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (setName == null || iconName == null || schema.icons[setName]?.get(iconName) == null) {
            diags += Diagnostic(
                Severity.Error, DiagnosticCodes.PropIconUnregistered,
                DiagnosticLocation(nodeId = node.id, property = emit.nameKey),
                "Icon resource '" + refId + "' alias '" + (alias ?: "") + "' is not a registered set/name pair (node '" + node.id + "')",
                mapOf("node" to node.id.value, "property" to paramName),
            )
        }
    }

    /**
     * The resource declarations' own shape: a default locale to fall back to (D46), plural
     * forms only on plural declarations and always with `other`, and locale tags a platform
     * could parse. Existence of references is `ReferencePass`'s; this is the declarations.
     */
    private fun checkResources(document: UiDocument, diags: MutableList<Diagnostic>) {
        for (decl in document.resources.values) {
            if (decl.kind == ResourceKind.String || decl.kind == ResourceKind.Plural) {
                val hasDefault: Boolean = decl.variants.any { variant ->
                    variant.qualifiers.none { it is Qualifier.Locale }
                }
                if (!hasDefault) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ResourceDefaultLocaleMissing,
                        DiagnosticLocation(),
                        "Resource '${decl.id}' (${decl.kind.name}) declares no locale-less default variant, " +
                            "so a locale it does not carry has nothing to fall back to",
                        mapOf("resource" to decl.id.value, "kind" to decl.kind.name),
                    )
                }
            }
            for (variant in decl.variants) {
                if (variant.plurals.isNotEmpty() && decl.kind != ResourceKind.Plural) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ResourcePluralsMisplaced,
                        DiagnosticLocation(),
                        "Resource '${decl.id}' is a ${decl.kind.name} but a variant carries plural forms, " +
                            "which only a Plural declaration may",
                        mapOf("resource" to decl.id.value, "kind" to decl.kind.name),
                    )
                }
                if (decl.kind == ResourceKind.Plural &&
                    (variant.plurals.isEmpty() || PluralCategory.Other !in variant.plurals)
                ) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ResourcePluralOtherMissing,
                        DiagnosticLocation(),
                        "Plural resource '${decl.id}' has a variant without an 'other' form, " +
                            "the form every unlisted count falls back to",
                        mapOf("resource" to decl.id.value),
                    )
                }
                for (qualifier in variant.qualifiers) {
                    val tag: String = (qualifier as? Qualifier.Locale)?.tag ?: continue
                    if (LocaleTagPattern.matchEntire(tag) == null) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.ResourceLocaleMalformed,
                            DiagnosticLocation(),
                            "Locale tag '$tag' on resource '${decl.id}' is not a BCP-47-shaped tag",
                            mapOf("resource" to decl.id.value, "tag" to tag),
                        )
                    }
                }
            }
        }
    }

    /** Every state a `host.call` binds (D47), collected from every event sequence. */
    private fun asyncBoundStatesOf(document: UiDocument): Set<StateId> {
        val bound = mutableSetOf<StateId>()
        fun visit(sequence: ActionSequence) {
            for (step in sequence.steps) {
                if (step.action.value == "host.call") {
                    for (key in listOf("result", "status", "error")) {
                        val named = step.args[PropertyKey(key)]
                        val id = ((named as? PropertyValue.Computed)?.expr as? Expr.Ref)
                            ?.let { it.target as? RefTarget.State }?.id
                        if (id != null) bound += id
                    }
                }
                for (nested in step.branches.values) visit(nested)
            }
        }
        for (id in document.nodes.ids()) {
            val node: Node = document.nodes[id] ?: continue
            for (sequence in node.events.values) visit(sequence)
        }
        return bound
    }

    /**
     * The document's breakpoint rows against the schema: rows ascend, selections name
     * declared slots of existing nodes, overrides name constants for declared properties.
     */
    private fun checkBreakpoints(document: UiDocument, diags: MutableList<Diagnostic>) {
        val set: BreakpointSet = document.breakpoints ?: return
        val rows: List<BreakpointRow> = set.rows
        val ascending: Boolean = rows.zipWithNext().all { (a, b) -> a.minWidthDp < b.minWidthDp }
        val classesUnique: Boolean = rows.map { it.breakpointClass }.distinct().size == rows.size
        if (!ascending || !classesUnique) {
            diags += Diagnostic(
                Severity.Error, DiagnosticCodes.BreakpointRowOrder, DiagnosticLocation(),
                "Breakpoint rows must ascend by minimum width with one row per class: " +
                    rows.joinToString(", ") { "${it.breakpointClass.name}@${it.minWidthDp}" },
                mapOf("rows" to rows.joinToString(",") { it.breakpointClass.name }),
            )
        }
        for (row in rows) {
            for ((nodeId, slots) in row.slotSelections) {
                val node: Node? = document.nodes[nodeId]
                if (node == null) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.BreakpointUnknownNode,
                        DiagnosticLocation(nodeId = nodeId),
                        "Breakpoint ${row.breakpointClass.name} selects slots of unknown node '$nodeId'",
                        mapOf("node" to nodeId.value, "class" to row.breakpointClass.name),
                    )
                    continue
                }
                val spec: ComponentSpec? = schema.components[node.type]
                for (slot in slots) {
                    if (spec != null && spec.slots.none { it.name == slot }) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.BreakpointUnknownSlot,
                            DiagnosticLocation(nodeId = nodeId),
                            "Breakpoint ${row.breakpointClass.name} selects slot '${slot.value}' that node '$nodeId' does not declare",
                            mapOf("node" to nodeId.value, "slot" to slot.value, "class" to row.breakpointClass.name),
                        )
                    }
                }
            }
            for ((nodeId, overrides) in row.propertyOverrides) {
                val node: Node? = document.nodes[nodeId]
                if (node == null) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.BreakpointUnknownNode,
                        DiagnosticLocation(nodeId = nodeId),
                        "Breakpoint ${row.breakpointClass.name} overrides properties of unknown node '$nodeId'",
                        mapOf("node" to nodeId.value, "class" to row.breakpointClass.name),
                    )
                    continue
                }
                val spec: ComponentSpec? = schema.components[node.type]
                for ((key, value) in overrides) {
                    if (value !is PropertyValue.Const) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.BreakpointNonConstOverride,
                            DiagnosticLocation(nodeId = nodeId, property = key),
                            "Breakpoint ${row.breakpointClass.name} override of '${key.value}' on node '$nodeId' is not a constant",
                            mapOf("node" to nodeId.value, "property" to key.value, "class" to row.breakpointClass.name),
                        )
                    } else if (spec != null && spec.properties.none { it.key == key }) {
                        diags += Diagnostic(
                            Severity.Error, DiagnosticCodes.BreakpointUnknownProperty,
                            DiagnosticLocation(nodeId = nodeId, property = key),
                            "Breakpoint ${row.breakpointClass.name} overrides property '${key.value}' that node '$nodeId' does not declare",
                            mapOf("node" to nodeId.value, "property" to key.value, "class" to row.breakpointClass.name),
                        )
                    }
                }
            }
        }
    }

    private fun constRef(node: Node, key: PropertyKey): String? {
        val prop = node.props[key] as? PropertyValue.Const ?: return null
        val ref = prop.value as? Value.Ref ?: return null
        return ref.id.takeIf { ref.kind == RefKind.Resource }
    }

    private fun constString(node: Node, key: PropertyKey): String? {
        val prop = node.props[key] as? PropertyValue.Const ?: return null
        return (prop.value as? Value.Str)?.v
    }

    /**
     * The accessibility pair: an authored role that contradicts the role the spec defaults to
     * is an error (the spec's own default is the expected one, so this pass learns no type
     * names), and a labelled-by-nobody control — every child a described image — warns.
     */
    private fun checkA11y(document: UiDocument, node: Node, spec: ComponentSpec, diags: MutableList<Diagnostic>) {
        val roleSpec = spec.properties.firstOrNull { it.key == A11yPropertyKeys.Role }
        val authoredRole: PropertyValue? = node.props[A11yPropertyKeys.Role]
        if (roleSpec != null && authoredRole is PropertyValue.Const) {
            val expected: String? = (roleSpec.default as? Value.Str)?.v
            val actual: String? = (authoredRole.value as? Value.Str)?.v
            if (actual != null && actual != expected) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.A11yRoleMismatch,
                    DiagnosticLocation(nodeId = node.id),
                    "Accessibility role '$actual' contradicts the role '${node.type}' carries" +
                        if (expected != null) " ('$expected')" else " (none)",
                    mapOf("type" to node.type.value, "role" to actual),
                )
            }
        }
        if (spec.properties.none { it.key == A11yPropertyKeys.Label }) return
        if (A11yPropertyKeys.Label in node.props) return
        val children: List<NodeId> = node.slots.values.flatten()
        if (children.isEmpty()) return
        val described: Boolean = children.all { childId ->
            val child: Node? = document.nodes[childId]
            child != null &&
                schema.components[child.type]?.properties?.any { it.key == ContentDescriptionKey } == true
        }
        if (described) {
            diags += Diagnostic(
                Severity.Warning, DiagnosticCodes.A11yLabelMissing,
                DiagnosticLocation(nodeId = node.id),
                "Interactive node '${node.id}' shows only described imagery and declares no accessibility label",
                mapOf("type" to node.type.value, "node" to node.id.value),
            )
        }
    }

    private fun checkRules(node: Node, spec: ComponentSpec, diags: MutableList<Diagnostic>) {
        val present = node.props.keys
        for (rule in spec.rules) {
            if (rule is PropertyRule.MutuallyExclusive) {
                val hit = rule.keys.filter { it in present }.sortedBy { it.value }
                if (hit.size > 1) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ComponentConflictingProperties,
                        DiagnosticLocation(nodeId = node.id, property = hit.first()),
                        "Properties ${hit.map { "'${it.value}'" }} are mutually exclusive (node '${node.id}')",
                        mapOf("node" to node.id.value),
                    )
                }
            } else if (rule is PropertyRule.RequiresOneOf) {
                if (rule.keys.none { it in present }) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ComponentConflictingProperties,
                        DiagnosticLocation(nodeId = node.id, property = rule.keys.sortedBy { it.value }.firstOrNull()),
                        "One of ${rule.keys.sortedBy { it.value }.map { "'${it.value}'" }} is required (node '${node.id}')",
                        mapOf("node" to node.id.value),
                    )
                }
            } else if (rule is PropertyRule.Range) {
                val const = (node.props[rule.key] as? PropertyValue.Const)?.value ?: continue
                val number = numberOf(const) ?: continue
                // Locals, not smart casts: min/max are cross-module public properties.
                val min = rule.min
                val max = rule.max
                if ((min != null && number < min) || (max != null && number > max)) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.PropRange,
                        DiagnosticLocation(nodeId = node.id, property = rule.key),
                        "Property '${rule.key.value}' is outside its range (node '${node.id}')",
                        mapOf("node" to node.id.value, "property" to rule.key.value),
                    )
                }
            } else if (rule is PropertyRule.SlotRequires) {
                if (node.slots[rule.slot]?.isNotEmpty() == true && rule.keys.none { it in present }) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ComponentConflictingProperties,
                        DiagnosticLocation(nodeId = node.id, property = rule.keys.sortedBy { it.value }.firstOrNull()),
                        "Slot '${rule.slot.value}' requires one of ${rule.keys.sortedBy { it.value }.map { "'${it.value}'" }} (node '${node.id}')",
                        mapOf("node" to node.id.value, "slot" to rule.slot.value),
                    )
                }
            }
        }
    }

    private fun checkSlots(
        document: UiDocument,
        node: Node,
        spec: ComponentSpec,
        diags: MutableList<Diagnostic>,
    ) {
        for ((slotName, children) in node.slots) {
            val declared = spec.slots.firstOrNull { it.name == slotName }
            if (declared == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ComponentSlotUnknown,
                    DiagnosticLocation(nodeId = node.id, path = listOf(slotName.value)),
                    "Slot '${slotName.value}' is not declared by '${node.type}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "slot" to slotName.value),
                )
                continue
            }
            val fits = when (declared.cardinality) {
                Cardinality.ExactlyOne -> children.size == 1
                Cardinality.ZeroOrOne -> children.size <= 1
                Cardinality.Many -> true
            }
            if (!fits) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ComponentSlotCardinality,
                    DiagnosticLocation(nodeId = node.id, path = listOf(slotName.value)),
                    "Slot '${slotName.value}' holds ${children.size} children but takes ${declared.cardinality} (node '${node.id}')",
                    mapOf("node" to node.id.value, "slot" to slotName.value, "found" to children.size.toString()),
                )
            }
            val filter = declared.accepts
            for ((index, child) in children.withIndex()) {
                val childNode = document.nodes[child] ?: continue
                if (schema.components[childNode.type] == null) continue
                val allowed = when (filter) {
                    is ChildFilter.Any -> true
                    is ChildFilter.Only -> childNode.type in filter.types
                    is ChildFilter.Except -> childNode.type !in filter.types
                }
                if (!allowed) {
                    diags += Diagnostic(
                        Severity.Error, DiagnosticCodes.ComponentChildNotAllowed,
                        DiagnosticLocation(nodeId = node.id, path = listOf(slotName.value, index.toString())),
                        "Slot '${slotName.value}' does not accept '${childNode.type}' (node '${node.id}')",
                        mapOf("node" to node.id.value, "slot" to slotName.value, "child" to child.value),
                    )
                }
            }
        }
    }

    private fun checkModifiers(
        document: UiDocument,
        node: Node,
        spec: ComponentSpec,
        scopes: Set<ScopeId>,
        diags: MutableList<Diagnostic>,
    ) {
        for ((index, entry) in node.modifiers.withIndex()) {
            val declared = schema.modifiers[entry.type]
            if (declared == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ModifierUnknown,
                    DiagnosticLocation(nodeId = node.id, modifierIndex = index),
                    "Unknown modifier type '${entry.type}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "modifier" to entry.type.value),
                )
                continue
            }
            // The component's own policy first: a modifier it refuses is refused outright,
            // whatever the modifier's arguments or scope — `m3.Dialog` (`ModifierPolicy.None`)
            // has no modifier parameter for codegen to receive one through.
            val allowed = when (val policy = spec.modifiers) {
                ModifierPolicy.All -> true
                ModifierPolicy.None -> false
                is ModifierPolicy.Only -> entry.type in policy.types
                is ModifierPolicy.Except -> entry.type !in policy.types
            }
            if (!allowed) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ModifierNotAllowed,
                    DiagnosticLocation(nodeId = node.id, modifierIndex = index),
                    "Component '${node.type}' does not accept modifier '${entry.type}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "modifier" to entry.type.value, "type" to node.type.value),
                )
                continue
            }
            checkModifierArgs(document, node, entry, declared, index, diags)
            val missing = declared.requiresScope - scopes
            if (missing.isNotEmpty()) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ModifierScopeMissing,
                    DiagnosticLocation(nodeId = node.id, modifierIndex = index),
                    "Modifier '${entry.type}' needs ${missing.joinToString(", ") { "'$it'" }} (node '${node.id}')",
                    mapOf("node" to node.id.value, "modifier" to entry.type.value),
                )
            }
        }
    }

    private fun checkModifierArgs(
        document: UiDocument,
        node: Node,
        entry: ModifierEntry,
        declared: ModifierSpec,
        index: Int,
        diags: MutableList<Diagnostic>,
    ) {
        for ((key, actual) in entry.args) {
            val param = declared.params.firstOrNull { it.key == key }
            if (param == null) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ModifierArgInvalid,
                    DiagnosticLocation(nodeId = node.id, property = key, modifierIndex = index),
                    "Modifier '${entry.type}' has no argument '${key.value}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "modifier" to entry.type.value, "property" to key.value),
                )
                continue
            }
            checkValue(document, node.id, key, param.type, param.bindable, null, actual, index, diags)
        }
        // A required argument the entry does not carry is the modifier's problem, not the value's,
        // so it reports as `arg_invalid` like its other two failures: unknown, or wrongly typed.
        // Nothing downstream survives it — the applier returns the chain untouched and codegen
        // would emit a call Compose rejects for want of an argument.
        for (param in declared.params) {
            if (param.required && param.key !in entry.args) {
                diags += Diagnostic(
                    Severity.Error, DiagnosticCodes.ModifierArgInvalid,
                    DiagnosticLocation(nodeId = node.id, property = param.key, modifierIndex = index),
                    "Modifier '${entry.type}' requires argument '${param.key.value}' (node '${node.id}')",
                    mapOf("node" to node.id.value, "modifier" to entry.type.value, "property" to param.key.value),
                )
            }
        }
    }
}

// Internal rather than private because pass 6 asks the same question of an action argument, and
// two copies of "does this value fit that type" would be two answers the day one of them moved.
internal fun acceptsValue(declared: TypeRef, value: Value): Boolean {
    // Dimension has no inhabitant yet: any value on it fails validation, not lookup.
    if (declared == TypeRef.Dimension) return false
    return ValueKinds.kindFor(declared).accepts(value)
}

// These two are internal for pass 6's messages, so a handler argument that does not fit its
// declaration reads exactly as a property that does not — the same fact, one wording.
internal fun labelOf(type: TypeRef): String = type::class.simpleName ?: "unknown"

internal fun labelOf(value: Value): String = value::class.simpleName ?: "unknown"

/** The prop image-like specs carry their spoken description under. */
private val ContentDescriptionKey: PropertyKey = PropertyKey("contentDescription")

/** A BCP-47-shaped locale tag: a language subtag, then alphanumeric subtags. */
private val LocaleTagPattern: Regex = Regex("[A-Za-z]{2,8}([_-][A-Za-z0-9]{1,8})*")

private fun isFiniteValue(value: Value): Boolean =
    when (value) {
        is Value.Float32 -> value.v.toDouble().isFinite()
        is Value.Float64 -> value.v.isFinite()
        is Value.Dp -> value.v.toDouble().isFinite()
        is Value.Sp -> value.v.toDouble().isFinite()
        else -> true
    }

private fun numberOf(value: Value): Double? =
    when (value) {
        is Value.Int32 -> value.v.toDouble()
        is Value.Int64 -> value.v.toDouble()
        is Value.Float32 -> value.v.toDouble()
        is Value.Float64 -> value.v
        is Value.Dp -> value.v.toDouble()
        is Value.Sp -> value.v.toDouble()
        else -> null
    }
