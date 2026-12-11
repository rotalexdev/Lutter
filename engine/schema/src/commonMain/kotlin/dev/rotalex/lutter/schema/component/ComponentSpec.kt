package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuilder
import dev.rotalex.lutter.schema.SchemaView

/**
 * A component's static contract: identity, editor metadata, typed surface and codegen.
 *
 * PLAN §7.1 field for field. A plain class, as the plan spells it: specs are filed by key
 * and never compared structurally, so data-class equality would promise what nothing uses.
 */
public class ComponentSpec(
    /** The component type this spec is filed under (`m3.Text`, `core.Column`, …). */
    public val type: ComponentType,
    /** Contract version; documents record the one they were authored against. */
    public val version: Int,
    /** Editor-facing display facts; validation and codegen never read it. */
    public val metadata: ComponentMetadata,
    /** Where the component ships; default everywhere. */
    public val availability: Set<PlatformTag> = PlatformTag.ALL,
    /** The typed surface, in declaration order. */
    public val properties: List<PropertySpec<*>>,
    /** The child areas, in declaration order. */
    public val slots: List<SlotSpec>,
    /** The events a node of this type can handle. */
    public val events: List<EventSpec>,
    /** Which modifiers this component accepts; default all. */
    public val modifiers: ModifierPolicy = ModifierPolicy.All,
    /** Declarative cross-property checks over this component's properties. */
    public val rules: List<PropertyRule> = emptyList(),
    /** How this component becomes Kotlin (or refuses, by name). */
    public val codegen: CodegenBinding,
    /** Compiled-in, or synthesized from a document declaration. */
    public val origin: SpecOrigin = SpecOrigin.Static,
)

/**
 * Editor-facing facts about a component: naming, grouping, search and introduction version.
 *
 * Display data only; validation and codegen never read it.
 */
public data class ComponentMetadata(
    /** What the palette shows. */
    public val displayName: String,
    /** Which palette section lists it. */
    public val category: Category,
    /** One line of help text for the palette/inspector. */
    public val description: String = "",
    /** Search aliases beyond [displayName]. */
    public val keywords: List<String> = emptyList(),
    /** Optional glyph name; the editor may ignore it. */
    public val icon: String? = null,
    /** Schema version this component arrived in. */
    public val since: Int = 1,
)

/**
 * Editor grouping for a component. Three buckets cover the MVP waves; later waves widen it.
 */
public enum class Category {
    Basic,
    Layout,
    Input,
}

/**
 * Where a component ships. A set, because most components ship everywhere.
 */
public enum class PlatformTag {
    Android,
    Ios,
    Desktop,
    Web;

    public companion object {
        /** Every platform: the default, so a portable component says nothing. */
        public val ALL: Set<PlatformTag> = enumValues<PlatformTag>().toSet()
    }
}

/**
 * Where a spec came from: compiled in, or synthesized from a document declaration.
 *
 * The second arm is S4's overlay; it is declared here so the field's type is complete now.
 */
public sealed interface SpecOrigin {
    public data object Static : SpecOrigin
    public data class Document(public val id: ComponentDeclId) : SpecOrigin
}

/**
 * Which modifiers a component accepts. Mirrors [ChildFilter]: layout takes all, leaf takes none.
 */
public sealed interface ModifierPolicy {
    public data object All : ModifierPolicy
    public data object None : ModifierPolicy
    public data class Only(public val types: Set<ModifierType>) : ModifierPolicy
    public data class Except(public val types: Set<ModifierType>) : ModifierPolicy
}

/**
 * The S1 joint, bound: S1 left [Schema] generic over five value types because these specs
 * did not exist yet. The component registry is now `Registry<ComponentType, ComponentSpec>`.
 */
public typealias ComponentSchemaView<M, A, F, T> =
    SchemaView<ComponentSpec, M, A, F, T>

/** A [Schema] whose component registry holds [ComponentSpec]. The other four units bind later. */
public typealias ComponentSchema<M, A, F, T> =
    Schema<ComponentSpec, M, A, F, T>

/**
 * Registers an already-built spec under its own type. An overload, not a member: S1's
 * generic mechanics stay untouched and its stub-typed tests keep compiling.
 */
public fun <M : Any, A : Any, F : Any, T : Any> SchemaBuilder<ComponentSpec, M, A, F, T>.component(
    spec: ComponentSpec,
): Unit = component(spec.type, spec)
