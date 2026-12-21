@file:Suppress("ktlint:standard:property-naming")

package dev.rotalex.lutter.editor

import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.component.ComponentSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Every capability the installed schema advertises has somewhere in the editor to reach it.
 *
 * ### Why this is driven by the registry and not by a list
 *
 * The bug this exists for is the one nobody notices: a component ships, the schema registers it,
 * and the palette never learns about it — so it is in the schema, in the generated code and in the
 * documentation, and nowhere in the app. A hand-written test that names the components it checks
 * cannot catch that, because the component it lutterts is exactly the one nobody added. Reading
 * `BuiltinEngine.schema` instead means the test grows with the product and fails the moment a
 * registry entry has no surface.
 *
 * ### The surfaces as of Phases 50/51
 *
 * The editor reaches the registry through three panes — the palette lists components, the
 * inspector lists properties, and the inspector's Modifiers section (Phase 51) lists the
 * modifier catalog with legality per selected node — plus the actions pane for handlers.
 * Functions still have no pane; their coverage stays with the command/planner tests. The
 * one remaining exemption is `core.SlotOutlet` in the palette (it is placed by the graph
 * surface, not by insertion), recorded where the exemption is declared.
 */
class CapabilityCoverageTest {
    private val schema = BuiltinEngine.schema()

    /**
     * Components the palette deliberately omits, with the reason recorded in `Palette`.
     *
     * Exact, not a subset: a component that gains or loses a surface must change this line, which
     * is the review this test is asking for.
     */
    private val withoutSurface: Set<ComponentType> =
        setOf(
            ComponentType("core.SlotOutlet"),
        )

    /** One declared image, which is what makes `m3.Image` placeable. */
    private val imageResource: ResourceDecl =
        ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())

    @Test
    fun `an image resource makes the image component placeable with its source pointing at it`() {
        val spec = assertNotNull(schema.components[ComponentType("m3.Image")])

        val withResource = templateProps(schema, spec, listOf(imageResource))
        assertNotNull(withResource)
        assertEquals(
            PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
            withResource[PropertyKey("source")],
        )
        assertNull(templateProps(schema, spec), "without a declared image the entry stays out of the palette")
    }

    private fun offered(): Set<ComponentType> =
        Palette.of(schema, listOf(imageResource)).flatMap { section -> section.entries.map { it.type } }.toSet()

    private fun installed(): Set<ComponentType> =
        schema.components
            .all()
            .map { it.type }
            .toSet()

    @Test
    fun `every installed component has a palette entry or a recorded reason`() {
        val unrecorded: Set<ComponentType> = installed() - offered() - withoutSurface

        assertEquals(
            emptySet(),
            unrecorded,
            "components registered in the schema with no palette entry and no recorded reason: $unrecorded",
        )
    }

    @Test
    fun `the components without a surface are still exactly the recorded ones`() {
        assertEquals(
            withoutSurface,
            installed() - offered(),
            "a component gained or lost a palette entry: update the recorded exceptions",
        )
    }

    @Test
    fun `every palette entry's inspector shows every property the spec declares`() {
        val missing: List<String> =
            Palette
                .of(schema, listOf(imageResource))
                .flatMap { section -> section.entries }
                .mapNotNull { entry ->
                    val spec: ComponentSpec =
                        assertNotNull(
                            schema.components[entry.type],
                            "the palette offers ${entry.type}, which the schema does not register",
                        )
                    val model =
                        assertNotNull(
                            Inspector.of(documentWith(entry.type), schema, ROOT),
                            "the inspector cannot describe ${entry.type}",
                        )
                    val declared = spec.properties.map { it.key }
                    val shown = model.properties.map { it.key }
                    if (declared == shown) null else "${entry.type}: declared $declared, shown $shown"
                }

        assertEquals(emptyList(), missing, "properties with no editing surface")
    }

    /**
     * A document holding one node of [type] as the page root.
     *
     * The inspector reads the node and its spec and nothing else, so the smallest document that
     * names the component is enough — and it needs no legal drop target, which is what lets this
     * test ask about every component instead of only the ones the fixture page can host.
     */
    private fun documentWith(type: ComponentType): UiDocument =
        UiDocument(
            meta = DocumentMeta("Coverage"),
            app = AppSpec("com.example.coverage", HOME),
            pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
            components = emptyMap(),
            nodes = NodeTable.EMPTY.with(Node(id = ROOT, type = type)),
        )

    private val ROOT: NodeId = NodeId("n_coverage_root")
}
