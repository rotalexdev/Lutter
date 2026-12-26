package dev.rotalex.lutter.editor

import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.intrinsic
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The palette pro model: search matching, recents, favorites, collapse and the display groups
 * the pane draws — all of it pure, none of it touching a document.
 */
class PaletteProTest {
    private fun sections(): List<PaletteSection> = Palette.of(editorSchema())

    private fun types(sections: List<PaletteSection>): List<dev.rotalex.lutter.model.ids.ComponentType> =
        sections.flatMap { section -> section.entries.map { it.type } }

    @Test
    fun `search matches the display name ignoring case`() {
        assertEquals(listOf(LABEL), types(Palette.filter(sections(), "lab")))
        assertEquals(listOf(LABEL), types(Palette.filter(sections(), "LABEL")))
    }

    @Test
    fun `search matches the type spelling`() {
        assertEquals(listOf(PANEL), types(Palette.filter(sections(), "TEST.PANEL")))
    }

    @Test
    fun `search matches keywords and description`() {
        assertEquals(listOf(LABEL), types(Palette.filter(sections(), "caption")))
        assertEquals(listOf(PANEL), types(Palette.filter(sections(), "vertical")))
    }

    @Test
    fun `search folds diacritics in both directions`() {
        val cafe =
            dev.rotalex.lutter.model.ids
                .ComponentType("test.Cafe")
        val schema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                component(
                    componentSpec(cafe, 1) {
                        metadata(
                            "Café",
                            Category.Basic,
                            description = "Crème brûlée",
                            keywords = listOf("résumé"),
                        )
                        intrinsic()
                    },
                )
            }
        val cafeSections = Palette.of(schema)

        assertEquals(listOf(cafe), types(Palette.filter(cafeSections, "cafe")))
        assertEquals(listOf(cafe), types(Palette.filter(cafeSections, "RESUME")))
        assertEquals(listOf(cafe), types(Palette.filter(cafeSections, "creme")))
    }

    @Test
    fun `an empty or blank query is the identity`() {
        val original = sections()

        assertEquals(types(original), types(Palette.filter(original, "")))
        assertEquals(types(original), types(Palette.filter(original, "   ")))
        assertEquals(
            original.map { it.category },
            Palette.filter(original, "").map { it.category },
        )
    }

    @Test
    fun `a query nothing matches empties every section`() {
        assertTrue(Palette.filter(sections(), "zzzz-nope").isEmpty())
    }

    @Test
    fun `recents are most-recent-first, deduplicated and capped`() {
        assertEquals(listOf("a"), Palette.withRecent(emptyList(), "a"))
        assertEquals(listOf("b", "a"), Palette.withRecent(listOf("a", "b"), "b"))
        assertEquals(listOf("c", "a", "b"), Palette.withRecent(listOf("a", "b"), "c"))

        val folded: List<String> =
            (1..12).fold(emptyList()) { acc, n -> Palette.withRecent(acc, "t$n") }
        assertEquals(Palette.MAX_RECENTS, folded.size)
        assertEquals("t12", folded.first())
        assertEquals(folded.distinct(), folded)
    }

    @Test
    fun `favorites toggle without disturbing the others`() {
        assertEquals(listOf("a"), Palette.toggleFavorite(emptyList(), "a"))
        assertEquals(listOf("a", "b"), Palette.toggleFavorite(listOf("a"), "b"))
        assertEquals(listOf("b"), Palette.toggleFavorite(listOf("a", "b"), "a"))
        assertEquals(emptyList(), Palette.toggleFavorite(listOf("a"), "a"))
    }

    @Test
    fun `collapse state toggles one key at a time`() {
        assertEquals(setOf("Basic"), Palette.toggled(emptySet(), "Basic"))
        assertEquals(setOf("Layout"), Palette.toggled(setOf("Basic", "Layout"), "Basic"))
        assertEquals(
            setOf("Basic", "Layout"),
            Palette.toggled(setOf("Basic"), "Layout"),
        )
    }

    @Test
    fun `display groups lead with recents and favorites and never repeat an entry`() {
        val groups =
            Palette.displaySections(
                sections(),
                query = "",
                recents = listOf(LABEL.value),
                favorites = emptyList(),
            )

        assertEquals(listOf("recents", "Layout"), groups.map { it.key })
        assertEquals(listOf(LABEL), groups.first().entries.map { it.type })
        assertTrue(
            groups.flatMap { it.entries }.none { it.type == LABEL && it.category == Category.Basic },
            "the recent entry is not repeated in its category",
        )
    }

    @Test
    fun `display groups omit empty recents and favorites and unknown types`() {
        val groups =
            Palette.displaySections(
                sections(),
                query = "",
                recents = listOf("test.Nope"),
                favorites = listOf("test.AlsoNope"),
            )

        assertEquals(listOf("Basic", "Layout"), groups.map { it.key })
    }

    @Test
    fun `a search query shows only the filtered categories`() {
        val groups =
            Palette.displaySections(
                sections(),
                query = "cap",
                recents = listOf(PANEL.value),
                favorites = emptyList(),
            )

        assertEquals(listOf("Basic"), groups.map { it.key })
        assertEquals(listOf(LABEL), groups.single().entries.map { it.type })
    }
}
