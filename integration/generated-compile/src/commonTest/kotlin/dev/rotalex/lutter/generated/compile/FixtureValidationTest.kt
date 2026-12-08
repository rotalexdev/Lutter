package dev.rotalex.lutter.generated.compile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The fixtures the suite compares are valid documents, or the comparison proves nothing. */
class FixtureValidationTest {

    @Test
    fun `every fixture validates with no diagnostics`() {
        val schema = ConformanceHarness.schema()

        for (id in FixtureDocuments.ids) {
            val result = ConformanceHarness.analyze(schema, id)

            assertTrue(result.diagnostics.isEmpty(), "fixture '$id': ${result.diagnostics}")
            assertNotNull(result.resolved, "fixture '$id' resolved nothing")
        }
    }

    /**
     * The fixture set itself, spelled out.
     *
     * A list rather than a count, because the list is the claim: each entry names a document that
     * exists for a reason — a layout half, a state half, an expression corpus, Phase 8's component
     * with a param and a slot, and its two theme-token documents. Adding a fixture without a
     * reason for it is the drift this catches, and so is dropping one.
     *
     * The two theme fixtures are a pair and not one: `theme_tokens` is the only document that can
     * hold a token the theme declares *and* a token it shadows, and `material_token` is the only
     * one that can hold a token Material answers for. §14.2's rule — a selected theme is the whole
     * vocabulary — means no single document reaches both, and between them they are the whole of
     * §14.2's resolution table.
     */
    @Test
    fun `the suite covers every wave one layout document plus one state one component and one corpus`() {
        assertEquals(
            listOf(
                "a11y_props",
                "border_text",
                "bottom_sheet_basic",
                "box_align",
                "box_background",
                "box_offset",
                "box_width_height",
                "box_with_constraints_basic",
                "breakpoint_adapt",
                "breakpoint_nav",
                "card_align",
                "column_color",
                "column_min_height",
                "column_padding",
                "column_text",
                "component_param_slot",
                "demo_desktop_showcase",
                "dialog_basic",
                "divider_height",
                "expression_corpus",
                "flow_basic",
                "font_text",
                "icon_basic",
                "icon_resource",
                "image_basic",
                "image_embedded",
                "lazy_list",
                "locale_strings",
                "material_token",
                "navigation_bar_basic",
                "navigation_drawer_basic",
                "navigation_rail_basic",
                "nested_depth3",
                "plural_items",
                "progress_indicator",
                "record_binding",
                "row_align",
                "row_padding",
                "row_weight",
                "scaffold_basic",
                "selection_basic",
                "slider_basic",
                "slot_outlet",
                "spacer_flex",
                "spacer_size",
                "surface_basic",
                "text_alpha",
                "text_field_state",
                "text_multi_fixed",
                "text_state_ref",
                "text_string_resource",
                "theme_dark",
                "theme_tokens",
            ),
            FixtureDocuments.ids,
        )
    }
}
