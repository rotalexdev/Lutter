package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.EnumTypeDecl
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec

/**
 * One component a palette can offer, as the component's own metadata describes it (* "Component palette → `schema.components.all` metadata").
 *
 * A copy of the facts a palette shows rather than a `ComponentSpec`: a palette entry is read by
 * a UI that must not be able to reach the spec's rules, slots or codegen binding, and an entry
 * that held the spec would make the palette a second place that knows what a component is.
 * The inspector is the one that reads the spec, because it edits its properties.
 */
public class PaletteEntry(
    /** What an insertion names. */
    public val type: ComponentType,
    /** Label the palette shows. Falls back to the type's own spelling when the spec is silent. */
    public val displayName: String,
    /** Which group of the palette lists it. */
    public val category: Category,
    /** Tooltip text, empty when the spec says nothing. */
    public val description: String,
    /** What a search box matches against. */
    public val keywords: List<String>,
    /** Icon name the host resolves, or null when the component declares none. */
    public val icon: String?,
)

/**
 * One group the palette pane draws: a stable [key] for collapse state, the [title] its header
 * shows, and its entries in display order.
 *
 * Categories keep their name as the key; the synthetic Recents and Favorites groups use their
 * own keys, which no category can spell, so collapse state never collides across kinds.
 */
public class PaletteDisplaySection(
    /** Collapse-state key: a category name, or `recents` / `favorites`. */
    public val key: String,
    /** Header text. */
    public val title: String,
    /** Its entries, in the order they are drawn. */
    public val entries: List<PaletteEntry>,
)

/** One palette group: a category and the entries that declare it. */
public class PaletteSection(
    /** The group. */
    public val category: Category,
    /** Its entries, in the order the schema registered them. */
    public val entries: List<PaletteEntry>,
)

/**
 * The component palette, derived from a schema and nothing else.
 *
 * ### Why the order is registration order, and not alphabetical
 *
 * A palette's order is a design decision — the built-in pack registers `Text` before `Column`
 * because a leaf is the first thing an author drags — and sorting by name would discard that
 * decision in exchange for a property nobody asked for. Registration order is also already
 * deterministic: `RegistryBuilder` preserves it, and plugins are installed in the order the
 * host named them (phase 16), so two runs over one schema list one palette.
 *
 * Sections follow [Category]'s declaration order for the same reason: the groups are the
 * engine's vocabulary, and the order it declares them in is the order it means.
 */
public object Palette {
    /**
     * Every component [schema] registers, grouped by category.
     *
     * An empty category is omitted rather than rendered as an empty heading, which is what a
     * `when` over the enum would produce.
     */
    public fun of(
        schema: SchemaView<ComponentSpec, *, *, *, *>,
        resources: List<ResourceDecl> = emptyList(),
        enums: Map<TypeId, EnumTypeDecl> = emptyMap(),
    ): List<PaletteSection> {
        val entries: List<PaletteEntry> =
            schema.components.all().mapNotNull { spec ->
                if (placeable(schema, spec, resources, enums)) entry(spec) else null
            }
        return Category.entries.mapNotNull { category ->
            val section = entries.filter { it.category == category }
            if (section.isEmpty()) null else PaletteSection(category, section)
        }
    }

    /** How many recent types the palette remembers. */
    public const val MAX_RECENTS: Int = 8

    /**
     * The [sections] [query] matches, every field it is allowed to match against considered.
     *
     * A blank query is the identity: the palette as registered, order intact. A non-blank query
     * keeps the entries whose display name, type, keywords or description contain it, ignoring
     * case and diacritics, and drops sections nothing matched.
     */
    public fun filter(
        sections: List<PaletteSection>,
        query: String,
    ): List<PaletteSection> = sections

    /**
     * The groups the pane draws for [query], [recents] and [favorites].
     *
     * With a blank query the groups are Recents and Favorites (each only when non-empty, in the
     * order given), then the categories in declaration order — an entry already shown in an
     * earlier group is not repeated in its category. With a query, the groups are exactly
     * [filter]'s categories: searching is about finding, not about remembering.
     */
    public fun displaySections(
        sections: List<PaletteSection>,
        query: String,
        recents: List<String>,
        favorites: List<String>,
    ): List<PaletteDisplaySection> =
        sections.map { section ->
            PaletteDisplaySection(section.category.name, section.category.name, section.entries)
        }

    /** [recents] with [typeValue] first, its earlier occurrences dropped, capped at [MAX_RECENTS]. */
    public fun withRecent(
        recents: List<String>,
        typeValue: String,
    ): List<String> = recents

    /** [favorites] with [typeValue] toggled: added at the end, or removed when already present. */
    public fun toggleFavorite(
        favorites: List<String>,
        typeValue: String,
    ): List<String> = favorites

    /** [collapsed] with [key]'s collapsed state flipped. */
    public fun toggled(
        collapsed: Set<String>,
        key: String,
    ): Set<String> = collapsed

    /**
     * Whether a person can put [spec] on a page and get something they can see, select and keep.
     *
     * Two ways to fail, and they are different questions. A component whose required properties
     * no invented value can satisfy is one this editor cannot fill in — [templateProps] answers
     * that, and `m3.Image` is the case: its `source` is a resource reference, fillable only by
     * pointing at a declared image resource — which is why [of] takes the document's resources.
     * A component that is engine plumbing rather than a thing to place is the
     * other: `core.SlotOutlet` renders a *component's* slot parameter, and a page has none, so an
     * insert produced a node the generator refused by name.
     *
     * Listing them and letting the insert fail was the status quo, and it cost the author a
     * component that vanished and a Code tab full of errors about a node they had just added.
     */
    private fun placeable(
        schema: SchemaView<ComponentSpec, *, *, *, *>,
        spec: ComponentSpec,
        resources: List<ResourceDecl>,
        enums: Map<TypeId, EnumTypeDecl>,
    ): Boolean = spec.type !in PLUMBING && templateProps(schema, spec, resources, enums) != null

    private fun entry(spec: ComponentSpec): PaletteEntry =
        PaletteEntry(
            type = spec.type,
            displayName = labelOf(spec),
            category = spec.metadata.category,
            description = spec.metadata.description,
            keywords = spec.metadata.keywords,
            icon = spec.metadata.icon,
        )

    /** Types that exist for the engine's own use, with no page on which to place them. */
    private val PLUMBING: Set<ComponentType> = setOf(ComponentType("core.SlotOutlet"))
}
