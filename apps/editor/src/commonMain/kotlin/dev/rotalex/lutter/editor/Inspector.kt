package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.ModifierPolicy
import dev.rotalex.lutter.schema.component.PropertyRule
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.ScopeId
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec

/**
 * One editable row of the inspector: a declared property, and what the document currently says
 * about it.
 *
 * The row carries both halves because they are the two things a field draws — the spec says
 * how to edit, the value says what is there — and a UI that fetched them separately would have
 * to keep them in step across every revision.
 */
public class PropertyRow(
    /** The property's key: what a commit names. */
    public val key: PropertyKey,
    /** The declared type, which decides the control when the hint does not. */
    public val type: TypeRef,
    /** Whether the document must carry it. A required row cannot be cleared. */
    public val required: Boolean,
    /** The spec's own help text, empty when it says nothing. */
    public val doc: String,
    /**
     * The field's initial text: the current value in canonical form, or the spec's default when
     * the document does not carry the property, or empty when there is neither.
     *
     * Empty is a real state and not a missing one: it is what an unset, undefaulted property
     * looks like, and [PropertyText.apply] refuses to turn it into a value.
     */
    public val text: String,
    /** Whether the current value is an expression rather than a literal (drives the hint chip). */
    public val isExpression: Boolean,
    /** The spec's editor affordance. One variant today; column grows with the editor. */
    public val editor: EditorHints,
    /** The resource kind a reference value must name, or `null` for an ordinary property. */
    public val resourceKind: ResourceKind? = null,
    /** The declared resources a reference can point at, in declaration order. */
    public val resourceOptions: List<ResourceOption> = emptyList(),
    /** The id the current value references, or `null` when it is not a resource reference. */
    public val selectedResourceId: String? = null,
    /** The resolved hint: the declared hint, or the one derived from the type
     * when the declared hint is [EditorHints.None]. */
    public val hint: EditorHints = EditorHints.None,
    /** The value state the document currently holds for this key. */
    public val state: PropertyRowState = PropertyRowState.AbsentNoDefault,
    /** Whether a computed expression may bind here. */
    public val bindable: Boolean = true,
    /** Human-readable declared type, e.g. `Color`, `Dp?`, `Enum<ContentScale>`. */
    public val typeLabel: String = "",
    /** Enum entries for a Choice control, from the schema's type registry. */
    public val enumOptions: List<EnumOption> = emptyList(),
    /** Icon options for an IconPicker control. */
    public val iconOptions: List<IconOption> = emptyList(),
    /** Token options for a TokenPicker control, each carrying its source label. */
    public val tokenOptions: List<TokenOption> = emptyList(),
    /** The spec default, or null when the spec declares none. */
    public val defaultValue: Value? = null,
    /** Mutually exclusive siblings currently present on the node, named by key. */
    public val presentConflicts: List<PropertyKey> = emptyList(),
)

/**
 * What the document currently holds for one property key.
 *
 * Absent-with-default and absent-without-default are spelled apart because the engine reads
 * a default the user never wrote; explicit null is its own state again, distinct from both.
 */
public sealed interface PropertyRowState {
    /** Absent, but the spec carries a default the control can show ghosted. */
    public data class AbsentDefault(
        public val value: Value,
    ) : PropertyRowState

    /** Absent and defaultless: nothing is set, and a nullable adds a Set affordance. */
    public data object AbsentNoDefault : PropertyRowState

    /** Present and null; only meaningful under a nullable type. */
    public data object ExplicitNull : PropertyRowState

    /** A literal value is written. */
    public data class Literal(
        public val value: Value,
    ) : PropertyRowState

    /** A computed expression is written; [expressionText] is its canonical spelling. */
    public data class Computed(
        public val expressionText: String,
    ) : PropertyRowState

    /** A resource reference is written; [id] is the declaration it names. */
    public data class ResourceRef(
        public val id: ResourceId,
    ) : PropertyRowState
}

/** One enum entry a Choice control offers: the name the document writes, and its label. */
public class EnumOption(
    /** The entry name, as documents write it. */
    public val name: String,
    /** The label the control shows; the entry name today. */
    public val label: String,
)

/** One icon an IconPicker control offers: its set and its name inside that set. */
public class IconOption(
    /** The registered set the icon resolves through. */
    public val set: String,
    /** The icon's name inside [set], as documents write it. */
    public val name: String,
)

/** One token a TokenPicker control offers, with the source that declared it. */
public class TokenOption(
    /** The token name, as documents write it. */
    public val name: String,
    /** Where it was declared: `Theme`, `Custom` or `Material`. */
    public val source: String,
)

/** One resource a reference property can point at: its id and its label. */
public class ResourceOption(
    /** The id references use. */
    public val id: ResourceId,
    /** A label, so a person can tell two resources apart in a list. */
    public val name: String,
)

/** One modifier on the node, and the rows its arguments edit through. */
public class ModifierRow(
    /** The modifier type, as the node's chain names it. */
    public val type: ModifierType,
    /** The label a pane shows. Falls back to the type's spelling when the spec is silent or gone. */
    public val displayName: String,
    /** The declared arguments, in the spec's declaration order; empty when no spec describes it. */
    public val args: List<PropertyRow>,
    /** Position in the node's modifier chain; reorder and duplicate are index-addressed edits. */
    public val index: Int = 0,
    /** The spec's description, empty when it says nothing or the type is not in the schema. */
    public val description: String = "",
    /** Whether the installed schema describes this type; an unknown entry's args ride as expressions. */
    public val known: Boolean = true,
)

/**
 * One modifier the catalog can offer for the selected node, with its legality already decided.
 *
 * Availability is a model fact computed here, not a composable's improvisation: the policy of
 * the node's component, the scopes its ancestors actually provide, and the align scope rule
 * all read document structure the pane does not otherwise receive. An unavailable entry is
 * still an entry — discoverable with its reason beats hidden — and [args] carries the seeded
 * rows the add form edits before anything is written.
 */
public class ModifierCatalogEntry(
    /** The modifier type, as documents write it. */
    public val type: ModifierType,
    /** The label a catalog row shows. */
    public val displayName: String,
    /** The spec's description, empty when it says nothing. */
    public val description: String,
    /** The group heading: the type prefix before the first `.`. */
    public val group: String,
    /** The parameter names, in declaration order; the search reads them too. */
    public val paramNames: List<String>,
    /** `no arguments`, or `width: Dp, height: Dp`-shaped text a person scans before picking. */
    public val paramSummary: String,
    /** Whether this node, here, may take this modifier. */
    public val available: Boolean,
    /** Why not, in the pane's words; null exactly when [available]. */
    public val unavailableReason: String?,
    /** How many entries of this type the chain already holds; present entries stay addable. */
    public val inChain: Int,
    /** Seeded form rows for the add form, in declaration order; empty for a no-argument modifier. */
    public val args: List<PropertyRow>,
)

/** The inspector's answer for one node: its identity and its property rows. */
public class InspectorModel(
    /** The node these rows describe. */
    public val node: NodeId,
    /** Its component type. */
    public val type: ComponentType,
    /** The label a header shows. Falls back to the type's spelling when the spec is silent. */
    public val displayName: String,
    /** The spec's description, empty when it says nothing. */
    public val description: String,
    /** The declared properties, in the spec's declaration order. */
    public val properties: List<PropertyRow>,
    /** The node's modifiers, in chain order, with the rows their arguments edit through. */
    public val modifiers: List<ModifierRow>,
    /** Every registered modifier offered for this node, grouped and legality-checked. */
    public val modifierCatalog: List<ModifierCatalogEntry> = emptyList(),
    /** Whether the node's component accepts modifiers at all; false only under a None policy. */
    public val acceptsModifiers: Boolean = true,
)

/**
 * The property panel's model, from a document, a schema and a node id ("Property panel →
 * `ComponentSpec.properties`, `PropertySpec.editor` hints, `TypeRegistry`").
 *
 * ### Why a node the schema does not know is null, not an error
 *
 * A document can outlive the schema that authored it: a remove plugin leaves nodes whose spec
 * is gone, and analysis reports that as a diagnostic rather than refusing to open the file. An
 * inspector that threw would make such a document unopenable in the editor; one that showed an
 * empty panel would claim the component has no properties. Null says "nothing to edit here",
 * which is the truth, and the canvas is where the diagnostic is already visible.
 */
public object Inspector {
    /** The rows for [node], or null when the document or the schema cannot describe it. */
    public fun of(
        document: UiDocument,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        node: NodeId,
    ): InspectorModel? {
        val row = document.nodes[node] ?: return null
        val spec = schema.components[row.type] ?: return null
        return InspectorModel(
            node = node,
            type = spec.type,
            displayName = spec.metadata.displayName.ifBlank { spec.type.value },
            description = spec.metadata.description,
            properties =
                spec.properties.map { property ->
                    val conflicts =
                        spec.rules
                            .filterIsInstance<PropertyRule.MutuallyExclusive>()
                            .filter { property.key in it.keys }
                            .flatMap { it.keys - property.key }
                            .filter { it in row.props }
                    propertyRow(
                        property,
                        row.props[property.key],
                        document,
                        schema,
                        spec.type,
                        row.props,
                        node,
                        conflicts,
                    )
                },
            modifiers =
                row.modifiers.mapIndexed { index, entry ->
                    val modifierSpec: ModifierSpec? = schema.modifiers[entry.type]
                    ModifierRow(
                        type = entry.type,
                        displayName =
                            modifierSpec?.metadata?.displayName?.ifBlank { entry.type.value }
                                ?: entry.type.value,
                        args =
                            if (modifierSpec == null) {
                                entry.args.map { (key, value) -> unknownArgRow(key, value) }
                            } else {
                                modifierSpec.params.map { param ->
                                    propertyRow(
                                        param,
                                        entry.args[param.key],
                                        document,
                                        schema,
                                        spec.type,
                                        entry.args,
                                        node,
                                    )
                                }
                            },
                        index = index,
                        description = modifierSpec?.metadata?.description.orEmpty(),
                        known = modifierSpec != null,
                    )
                },
            modifierCatalog =
                catalogEntries(
                    document = document,
                    schema = schema,
                    component = spec,
                    node = node,
                    chain = row.modifiers,
                    provided = providedScopes(document, schema, node),
                ),
            acceptsModifiers = spec.modifiers != ModifierPolicy.None,
        )
    }

    /**
     * The catalog rows matching [query]: a case-insensitive substring over display name, type,
     * description, the parameter summary and the parameter names. A blank query matches all.
     */
    public fun filterCatalog(
        entries: List<ModifierCatalogEntry>,
        query: String,
    ): List<ModifierCatalogEntry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return entries
        return entries.filter { entry ->
            entry.displayName.lowercase().contains(needle) ||
                entry.type.value
                    .lowercase()
                    .contains(needle) ||
                entry.description.lowercase().contains(needle) ||
                entry.paramSummary.lowercase().contains(needle) ||
                entry.paramNames.any { it.lowercase().contains(needle) }
        }
    }

    /**
     * The scopes the node's ancestors actually open for it: the `provides` of every slot on
     * the path from the page root (or a component body's root) down to the node's parent.
     * The node itself is not consulted — a row inside a Row is offered RowScope members, the
     * row that is the Row is not.
     */
    private fun providedScopes(
        document: UiDocument,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        node: NodeId,
    ): Set<ScopeId> {
        val parents = mutableMapOf<NodeId, Pair<NodeId, SlotName>>()
        for (id in document.nodes.ids()) {
            val owner = document.nodes[id] ?: continue
            for ((slot, children) in owner.slots) {
                children.forEach { parents[it] = id to slot }
            }
        }
        val scopes = mutableSetOf<ScopeId>()
        val seen = mutableSetOf(node)
        var cursor = node
        while (true) {
            val (parentId, slot) = parents[cursor] ?: break
            if (!seen.add(parentId)) break
            val parentSpec = document.nodes[parentId]?.let { schema.components[it.type] }
            val slotSpec = parentSpec?.slots?.firstOrNull { it.name == slot }
            scopes += slotSpec?.provides.orEmpty()
            cursor = parentId
        }
        return scopes
    }

    private fun catalogEntries(
        document: UiDocument,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        component: ComponentSpec,
        node: NodeId,
        chain: List<dev.rotalex.lutter.model.doc.ModifierEntry>,
        provided: Set<ScopeId>,
    ): List<ModifierCatalogEntry> {
        val policy = component.modifiers
        val policyReason =
            when (policy) {
                ModifierPolicy.All -> {
                    null
                }

                ModifierPolicy.None -> {
                    "Not allowed on ${component.metadata.displayName.ifBlank { component.type.value }}"
                }

                is ModifierPolicy.Only -> {
                    null
                }

                is ModifierPolicy.Except -> {
                    null
                }
            }
        return schema.modifiers
            .all()
            .map { spec: ModifierSpec ->
                val type = spec.type
                val reason =
                    policyReason ?: when (policy) {
                        is ModifierPolicy.Only -> {
                            if (type in policy.types) {
                                null
                            } else {
                                "Not allowed on ${component.metadata.displayName.ifBlank { component.type.value }}"
                            }
                        }

                        is ModifierPolicy.Except -> {
                            if (type in policy.types) {
                                "Not allowed on ${component.metadata.displayName.ifBlank { component.type.value }}"
                            } else {
                                null
                            }
                        }

                        else -> {
                            null
                        }
                    } ?: spec.requiresScope
                        .sortedBy { scopeLabel(it) }
                        .firstOrNull { it !in provided }
                        ?.let { "Needs a ${scopeLabel(it)} parent" }
                        ?: alignReason(type.value, spec, provided)
                ModifierCatalogEntry(
                    type = type,
                    displayName = spec.metadata.displayName.ifBlank { type.value },
                    description = spec.metadata.description,
                    group = type.value.substringBefore('.'),
                    paramNames = spec.params.map { it.key.value },
                    paramSummary =
                        if (spec.params.isEmpty()) {
                            "no arguments"
                        } else {
                            spec.params.joinToString(", ") { "${it.key.value}: ${typeLabel(it.type)}" }
                        },
                    available = reason == null,
                    unavailableReason = reason,
                    inChain = chain.count { it.type == type },
                    args =
                        spec.params.map { param ->
                            val seeded = param.default ?: seedFor(type.value, param, document, schema)
                            propertyRow(
                                param,
                                seeded?.let { PropertyValue.Const(it) },
                                document,
                                schema,
                                component.type,
                                emptyMap(),
                                node,
                            )
                        },
                )
            }.sortedWith(
                compareBy<ModifierCatalogEntry> { groupRank(it.group) }
                    .thenBy { it.group }
                    .thenBy { it.displayName.lowercase() }
                    .thenBy { it.type.value },
            )
    }

    private fun groupRank(group: String): Int =
        when (group) {
            "layout" -> 0
            "decoration" -> 1
            "interaction" -> 2
            else -> 3
        }

    private fun scopeLabel(scope: ScopeId): String =
        scope.value
            .removePrefix("compose.")
            .removeSuffix("Scope")
            .ifBlank { scope.value }

    private fun alignReason(
        type: String,
        spec: ModifierSpec,
        provided: Set<ScopeId>,
    ): String? {
        if (type != "layout.align") return null
        if (spec.emit.scopeEntries.keys
                .any { it in provided }
        ) {
            return null
        }
        return "Needs a Row, Column, Box or BoxWithConstraints parent"
    }

    /**
     * The value an add form starts a parameter from when the spec declares no default: the
     * shapes a first tap should mean (offset 0, size 100, border 1 on black), then a plain
     * inhabitant of the declared type. Null only when the type has no honest inhabitant to
     * offer, which the form then leaves for the person to fill.
     */
    private fun seedFor(
        modifierType: String,
        param: PropertySpec<*>,
        document: UiDocument,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
    ): Value? {
        val key = param.key.value
        val named: Value? =
            when {
                modifierType == "layout.size" && (key == "width" || key == "height") -> {
                    Value.Dp(100f)
                }

                modifierType == "layout.width" && key == "width" -> {
                    Value.Dp(100f)
                }

                modifierType == "layout.height" && key == "height" -> {
                    Value.Dp(100f)
                }

                modifierType == "layout.offset" && (key == "x" || key == "y") -> {
                    Value.Dp(0f)
                }

                modifierType == "layout.padding" -> {
                    Value.Dp(8f)
                }

                modifierType == "layout.align" && key == "alignment" -> {
                    Value.Enum("Center")
                }

                modifierType == "decoration.border" && key == "width" -> {
                    Value.Dp(1f)
                }

                modifierType == "decoration.border" && key == "color" -> {
                    Value.Color(ColorArgb.parse("#FF000000"))
                }

                modifierType == "decoration.background" && key == "color" -> {
                    Value.Color(ColorArgb.parse("#FF000000"))
                }

                modifierType == "decoration.alpha" && key == "alpha" -> {
                    Value.Float32(1f)
                }

                modifierType == "decoration.clip" && key == "shape" -> {
                    Value.Enum("Rectangle")
                }

                else -> {
                    null
                }
            }
        if (named != null) return named
        val inner = (param.type as? TypeRef.Nullable)?.inner ?: param.type
        return when (inner) {
            is TypeRef.Bool -> {
                Value.Bool(true)
            }

            is TypeRef.Color -> {
                Value.Color(ColorArgb.parse("#FF000000"))
            }

            is TypeRef.Dp -> {
                Value.Dp(if (key == "x" || key == "y") 0f else 100f)
            }

            is TypeRef.Sp -> {
                Value.Sp(14f)
            }

            is TypeRef.Int32 -> {
                Value.Int32(1)
            }

            is TypeRef.Int64 -> {
                Value.Int64(1L)
            }

            is TypeRef.Float32 -> {
                Value.Float32(1f)
            }

            is TypeRef.Float64 -> {
                Value.Float64(1.0)
            }

            is TypeRef.Enum -> {
                val entries =
                    (schema.types[inner.id] as? EnumTypeSpec)?.entries?.map { it.name }.orEmpty()
                val pick = if ("Center" in entries) "Center" else entries.firstOrNull()
                pick?.let { Value.Enum(it) }
            }

            is TypeRef.Token -> {
                tokenOptionsFor(document, inner)
                    .firstOrNull()
                    ?.let { Value.Token(inner.kind, it.name) }
            }

            is TypeRef.ListOf -> {
                Value.ListOf(emptyList())
            }

            else -> {
                null
            }
        }
    }

    /**
     * The row an argument of an uncatalogued modifier edits through: its stored value spelled
     * as an expression, which is the only honest editor for a parameter whose spec is gone.
     * The value is never rewritten by rendering; committing the expression is the person's
     * explicit act, through the index-addressed chain write.
     */
    private fun unknownArgRow(
        key: PropertyKey,
        value: PropertyValue,
    ): PropertyRow {
        val current = value
        val state =
            when (current) {
                is PropertyValue.Computed -> {
                    PropertyRowState.Computed(spell(current))
                }

                is PropertyValue.Const -> {
                    when (val v = current.value) {
                        is Value.Null -> {
                            PropertyRowState.ExplicitNull
                        }

                        is Value.Ref -> {
                            if (v.kind == RefKind.Resource) {
                                PropertyRowState.ResourceRef(ResourceId(v.id))
                            } else {
                                PropertyRowState.Literal(v)
                            }
                        }

                        else -> {
                            PropertyRowState.Literal(v)
                        }
                    }
                }
            }
        return PropertyRow(
            key = key,
            type = typeOfValue((current as? PropertyValue.Const)?.value),
            required = false,
            doc = "",
            text = spell(current),
            isExpression = current is PropertyValue.Computed,
            editor = EditorHints.Expression,
            hint = EditorHints.Expression,
            state = state,
            typeLabel = typeLabel(typeOfValue((current as? PropertyValue.Const)?.value)),
        )
    }

    private fun typeOfValue(value: Value?): TypeRef =
        when (value) {
            is Value.Str -> TypeRef.Str
            is Value.Bool -> TypeRef.Bool
            is Value.Int32 -> TypeRef.Int32
            is Value.Int64 -> TypeRef.Int64
            is Value.Float32 -> TypeRef.Float32
            is Value.Float64 -> TypeRef.Float64
            is Value.Dp -> TypeRef.Dp
            is Value.Sp -> TypeRef.Sp
            is Value.Color -> TypeRef.Color
            is Value.Token -> TypeRef.Token(value.kind)
            is Value.ListOf -> TypeRef.ListOf(TypeRef.Str)
            else -> TypeRef.Dimension
        }

    private fun propertyRow(
        spec: PropertySpec<*>,
        current: PropertyValue?,
        document: UiDocument,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        componentType: ComponentType,
        nodeProps: Map<PropertyKey, PropertyValue>,
        nodeId: NodeId,
        presentConflicts: List<PropertyKey> = emptyList(),
    ): PropertyRow =
        PropertyRow(
            key = spec.key,
            type = spec.type,
            required = spec.required,
            doc = spec.doc,
            text = spell(current ?: spec.default?.let { PropertyValue.Const(it) }),
            isExpression = current is PropertyValue.Computed,
            editor = spec.editor,
            resourceKind = spec.resourceKind,
            resourceOptions =
                spec.resourceKind
                    ?.let { kind ->
                        document.resources.values
                            .filter { it.kind == kind }
                            .map { ResourceOption(it.id, it.name) }
                    }.orEmpty(),
            selectedResourceId =
                ((current as? PropertyValue.Const)?.value as? Value.Ref)
                    ?.takeIf { it.kind == RefKind.Resource }
                    ?.id,
            hint =
                resolveHint(spec).let { resolved ->
                    val inner = (spec.type as? TypeRef.Nullable)?.inner ?: spec.type
                    val choiceOnStr =
                        resolved is EditorHints.Choice &&
                            inner is TypeRef.Str &&
                            !(
                                (componentType == ComponentType("m3.Icon") && spec.key.value == "set") ||
                                    (componentType == ComponentType("core.SlotOutlet") && spec.key.value == "slot")
                            )
                    if (choiceOnStr) EditorHints.Expression else resolved
                },
            state = valueState(spec, current),
            bindable = spec.bindable,
            typeLabel = typeLabel(spec.type),
            defaultValue = spec.default,
            presentConflicts = presentConflicts,
            enumOptions = enumOptionsFor(spec, schema, document, componentType, nodeId),
            iconOptions = iconOptionsFor(spec, schema, nodeProps),
            tokenOptions = tokenOptionsFor(document, spec.type),
        )

    private fun valueState(
        spec: PropertySpec<*>,
        current: PropertyValue?,
    ): PropertyRowState =
        when (current) {
            null -> {
                spec.default?.let { PropertyRowState.AbsentDefault(it) } ?: PropertyRowState.AbsentNoDefault
            }

            is PropertyValue.Computed -> {
                PropertyRowState.Computed(spell(current))
            }

            is PropertyValue.Const -> {
                when (val value = current.value) {
                    is Value.Null -> {
                        PropertyRowState.ExplicitNull
                    }

                    is Value.Ref -> {
                        if (value.kind == RefKind.Resource) {
                            PropertyRowState.ResourceRef(ResourceId(value.id))
                        } else {
                            PropertyRowState.Literal(value)
                        }
                    }

                    else -> {
                        PropertyRowState.Literal(value)
                    }
                }
            }
        }

    private fun enumOptionsFor(
        spec: PropertySpec<*>,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        document: UiDocument,
        componentType: ComponentType,
        nodeId: NodeId,
    ): List<EnumOption> {
        val inner = (spec.type as? TypeRef.Nullable)?.inner ?: spec.type
        return when {
            inner is TypeRef.Enum -> {
                (schema.types[inner.id] as? EnumTypeSpec)
                    ?.entries
                    ?.map { EnumOption(it.name, it.name) }
                    .orEmpty()
            }

            componentType == ComponentType("m3.Icon") && spec.key == PropertyKey("set") -> {
                schema.icons.all().map { EnumOption(it.name, it.name) }
            }

            componentType == ComponentType("core.SlotOutlet") && spec.key == PropertyKey("slot") -> {
                enclosingSlotNames(document, nodeId).map { EnumOption(it, it) }
            }

            else -> {
                emptyList()
            }
        }
    }

    private fun enclosingSlotNames(
        document: UiDocument,
        nodeId: NodeId,
    ): List<String> {
        for (decl in document.components.values) {
            val seen = mutableSetOf<NodeId>()
            val stack = mutableListOf(decl.root)
            while (stack.isNotEmpty()) {
                val current = stack.removeAt(stack.lastIndex)
                if (current == nodeId) return decl.slots.map { it.name.value }
                if (!seen.add(current)) continue
                val node = document.nodes[current] ?: continue
                for (children in node.slots.values) stack.addAll(children)
            }
        }
        return emptyList()
    }

    private fun iconOptionsFor(
        spec: PropertySpec<*>,
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        nodeProps: Map<PropertyKey, PropertyValue>,
    ): List<IconOption> {
        if (resolveHint(spec) !is EditorHints.IconPicker) return emptyList()
        val inner = (spec.type as? TypeRef.Nullable)?.inner ?: spec.type
        val sibling = nodeProps[PropertyKey("set")]
        val siblingName = ((sibling as? PropertyValue.Const)?.value as? Value.Str)?.v
        val setName =
            when (inner) {
                is TypeRef.Icon -> inner.set ?: singleIconSet(schema)
                else -> siblingName ?: singleIconSet(schema)
            } ?: return emptyList()
        return schema.icons[setName]
            ?.icons
            ?.keys
            ?.map { IconOption(setName, it) }
            .orEmpty()
    }

    private fun singleIconSet(schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>): String? =
        schema.icons
            .all()
            .singleOrNull()
            ?.name

    private fun tokenOptionsFor(
        document: UiDocument,
        type: TypeRef,
    ): List<TokenOption> {
        val tokenType = ((type as? TypeRef.Nullable)?.inner ?: type) as? TypeRef.Token ?: return emptyList()
        val kind = tokenType.kind
        val theme =
            document.theme?.let { document.themes[it] }
                ?: if (document.themes.size == 1) document.themes.values.single() else null
        if (theme != null) {
            val roleNames =
                when (kind) {
                    TokenKind.Color -> theme.colors.keys.map { it.value }
                    TokenKind.Typography -> theme.typography.keys.map { it.value }
                    TokenKind.Shape -> theme.shapes.keys.map { it.value }
                    TokenKind.Dimension -> theme.dimensions.keys.map { it.value }
                }
            return roleNames.map { TokenOption(it, "Theme") } +
                theme.custom.keys.map { TokenOption(it.value, "Custom") }
        }
        return when (kind) {
            TokenKind.Color -> MATERIAL_COLOR_ROLES.map { TokenOption("md.color.$it", "Material") }
            TokenKind.Typography -> MATERIAL_TEXT_ROLES.map { TokenOption("md.typography.$it", "Material") }
            TokenKind.Shape -> MATERIAL_SHAPE_ROLES.map { TokenOption("md.shape.$it", "Material") }
            TokenKind.Dimension -> emptyList()
        }
    }

    /**
     * The row's initial text, or empty when the text view cannot spell the value.
     *
     * `ExprPrinter` refuses the value kinds the expression grammar has no literal for — a
     * colour, an icon, a token. That refusal is right for the *grammar*, but this panel is a
     * view of whatever the document holds, including a value a future spec defaults to or a
     * person wrote into the JSON, and a view that threw would take the editor down with it. An
     * empty field is the honest fallback: nothing here can be edited as text, and typing a new
     * value replaces the stored one.
     */
    private fun spell(value: PropertyValue?): String {
        if (value == null) return ""
        return try {
            PropertyText.of(value)
        } catch (_: IllegalArgumentException) {
            ""
        }
    }
}

/** The Material colour roles `md.color.*` names address, in `MaterialTheme.colorScheme` order. */
private val MATERIAL_COLOR_ROLES: List<String> =
    listOf(
        "primary",
        "onPrimary",
        "primaryContainer",
        "onPrimaryContainer",
        "inversePrimary",
        "secondary",
        "onSecondary",
        "secondaryContainer",
        "onSecondaryContainer",
        "tertiary",
        "onTertiary",
        "tertiaryContainer",
        "onTertiaryContainer",
        "background",
        "onBackground",
        "surface",
        "onSurface",
        "surfaceVariant",
        "onSurfaceVariant",
        "surfaceTint",
        "inverseSurface",
        "inverseOnSurface",
        "error",
        "onError",
        "errorContainer",
        "onErrorContainer",
        "outline",
        "outlineVariant",
        "scrim",
        "surfaceBright",
        "surfaceContainer",
        "surfaceContainerHigh",
        "surfaceContainerHighest",
        "surfaceContainerLow",
        "surfaceContainerLowest",
        "surfaceDim",
    )

/** The Material typography roles `md.typography.*` names address. */
private val MATERIAL_TEXT_ROLES: List<String> =
    listOf(
        "displayLarge",
        "displayMedium",
        "displaySmall",
        "headlineLarge",
        "headlineMedium",
        "headlineSmall",
        "titleLarge",
        "titleMedium",
        "titleSmall",
        "bodyLarge",
        "bodyMedium",
        "bodySmall",
        "labelLarge",
        "labelMedium",
        "labelSmall",
    )

/** The Material shape roles `md.shape.*` names address. */
private val MATERIAL_SHAPE_ROLES: List<String> = listOf("extraSmall", "small", "medium", "large", "extraLarge")

/** The declared hint, or the one derived from the type when the declared hint is [EditorHints.None]. */
internal fun resolveHint(spec: PropertySpec<*>): EditorHints =
    if (spec.editor == EditorHints.None) deriveHint(spec.type) else spec.editor

/** The control a property with no declared hint gets, decided by its type alone. */
internal fun deriveHint(type: TypeRef): EditorHints {
    val inner = (type as? TypeRef.Nullable)?.inner ?: type
    return when (inner) {
        is TypeRef.Bool -> EditorHints.Toggle
        is TypeRef.Color -> EditorHints.Color()
        is TypeRef.Enum -> EditorHints.Choice()
        is TypeRef.Int32, is TypeRef.Int64 -> EditorHints.Numeric(step = 1.0)
        is TypeRef.Float32, is TypeRef.Float64 -> EditorHints.Numeric(step = 0.01)
        is TypeRef.Dp -> EditorHints.Numeric(step = 1.0, unit = EditorHints.Numeric.Unit.Dp)
        is TypeRef.Sp -> EditorHints.Numeric(step = 1.0, unit = EditorHints.Numeric.Unit.Sp)
        is TypeRef.Str, is TypeRef.Url -> EditorHints.Text()
        is TypeRef.Token -> EditorHints.TokenPicker
        is TypeRef.Icon -> EditorHints.IconPicker
        is TypeRef.ListOf -> if (inner.element is TypeRef.Str) EditorHints.StringList else EditorHints.Expression
        else -> EditorHints.Expression
    }
}

/** Whether this hint can present values of [type]; a mismatch renders the expression editor. */
internal fun EditorHints.isCompatibleWith(
    type: TypeRef,
    resourceKind: ResourceKind?,
): Boolean {
    val inner = (type as? TypeRef.Nullable)?.inner ?: type
    return when (this) {
        is EditorHints.None, is EditorHints.Expression -> {
            true
        }

        is EditorHints.Color -> {
            inner is TypeRef.Color
        }

        is EditorHints.Toggle -> {
            inner is TypeRef.Bool
        }

        is EditorHints.Choice -> {
            inner is TypeRef.Enum || inner is TypeRef.Str
        }

        is EditorHints.Numeric -> {
            inner is TypeRef.Int32 ||
                inner is TypeRef.Int64 ||
                inner is TypeRef.Float32 ||
                inner is TypeRef.Float64 ||
                inner is TypeRef.Dp ||
                inner is TypeRef.Sp
        }

        is EditorHints.Text -> {
            inner is TypeRef.Str || inner is TypeRef.Url
        }

        is EditorHints.ResourcePicker -> {
            resourceKind != null
        }

        is EditorHints.IconPicker -> {
            inner is TypeRef.Icon ||
                (inner is TypeRef.Str && resourceKind == ResourceKind.Icon)
        }

        is EditorHints.TokenPicker -> {
            inner is TypeRef.Token
        }

        is EditorHints.StringList -> {
            inner is TypeRef.ListOf && inner.element is TypeRef.Str
        }
    }
}

/** The declared type as a person reads it: `Color`, `Dp?`, `Enum<ContentScale>`, `List<String>`. */
internal fun typeLabel(type: TypeRef): String =
    when (type) {
        is TypeRef.Bool -> "Bool"
        is TypeRef.Int32 -> "Int32"
        is TypeRef.Int64 -> "Int64"
        is TypeRef.Float32 -> "Float32"
        is TypeRef.Float64 -> "Float64"
        is TypeRef.Str -> "Str"
        is TypeRef.Color -> "Color"
        is TypeRef.Dp -> "Dp"
        is TypeRef.Sp -> "Sp"
        is TypeRef.Url -> "Url"
        is TypeRef.Nullable -> typeLabel(type.inner) + "?"
        is TypeRef.ListOf -> "List<${typeLabel(type.element)}>"
        is TypeRef.MapOf -> "Map<String, ${typeLabel(type.value)}>"
        is TypeRef.Enum -> "Enum<${type.id.value}>"
        is TypeRef.Object -> "Object<${type.id.value}>"
        is TypeRef.Ref -> "Ref<${type.kind.name}>"
        is TypeRef.Token -> "Token<${type.kind.name}>"
        is TypeRef.Icon -> "Icon"
        is TypeRef.Dimension -> "Dimension"
    }
