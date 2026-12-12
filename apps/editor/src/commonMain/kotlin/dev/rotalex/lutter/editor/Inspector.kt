package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec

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
            properties = spec.properties.map { property ->
                propertyRow(property, row.props[property.key], document.resources.values)
            },
            modifiers = row.modifiers.map { entry ->
                val modifierSpec: ModifierSpec? = schema.modifiers[entry.type]
                ModifierRow(
                    type = entry.type,
                    displayName = modifierSpec?.metadata?.displayName?.ifBlank { entry.type.value }
                        ?: entry.type.value,
                    args = modifierSpec?.params.orEmpty().map { param ->
                        propertyRow(param, entry.args[param.key], document.resources.values)
                    },
                )
            },
        )
    }

    private fun propertyRow(
        spec: PropertySpec<*>,
        current: PropertyValue?,
        resources: Collection<ResourceDecl>,
    ): PropertyRow = PropertyRow(
        key = spec.key,
        type = spec.type,
        required = spec.required,
        doc = spec.doc,
        text = spell(current ?: spec.default?.let { PropertyValue.Const(it) }),
        isExpression = current is PropertyValue.Computed,
        editor = spec.editor,
        resourceKind = spec.resourceKind,
        resourceOptions = spec.resourceKind?.let { kind ->
            resources.filter { it.kind == kind }.map { ResourceOption(it.id, it.name) }
        }.orEmpty(),
        selectedResourceId = ((current as? PropertyValue.Const)?.value as? Value.Ref)
            ?.takeIf { it.kind == RefKind.Resource }
            ?.id,
    )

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
