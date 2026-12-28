package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * The active page as session state: distinct from selection, never document state, reconciled
 * against the document on every edit, undo and restore.
 */
class ActivePageSessionTest {
    private val settingsId: PageId = PageId("p_settings")
    private val settingsRoot: NodeId = NodeId("n_settings_root")
    private val settingsLeaf: NodeId = NodeId("n_settings_leaf")
    private val componentRoot: NodeId = NodeId("n_component_root")

    private fun twoPageDocument(): UiDocument {
        val table: NodeTable =
            NodeTable.EMPTY
                .with(Node(id = ROOT, type = PANEL, slots = mapOf(CHILDREN to listOf(LEAF))))
                .with(Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO)))
                .with(
                    Node(
                        id = settingsRoot,
                        type = PANEL,
                        slots = mapOf(CHILDREN to listOf(settingsLeaf)),
                    ),
                ).with(Node(id = settingsLeaf, type = LABEL, props = mapOf(TEXT to HELLO)))
                .with(Node(id = componentRoot, type = LABEL, props = mapOf(TEXT to HELLO)))
        val document = editorDocument()
        return document.copy(
            app = AppSpec("com.example.editor", HOME),
            pages =
                document.pages +
                    (
                        settingsId to
                            Page(id = settingsId, name = "Settings", route = "/settings", root = settingsRoot)
                    ),
            components =
                mapOf(
                    ComponentDeclId("c_hero") to
                        ComponentDecl(
                            id = ComponentDeclId("c_hero"),
                            name = "Hero",
                            params = listOf(ParamDecl(ParamName("title"), TypeRef.Str)),
                            slots = emptyList(),
                            root = componentRoot,
                        ),
                ),
            nodes = table,
        )
    }

    @Test
    fun `the active page starts at the start page`() {
        val session = session(document = twoPageDocument())

        assertEquals(HOME, session.activePage.value)
        assertEquals(HOME, session.activePageId())
    }

    @Test
    fun `selecting a page chip activates it without touching the document or history`() {
        val session = session(document = twoPageDocument())
        val beforeBytes = JsonDocumentCodec.encode(session.document).toList()
        val beforeRevision = session.controller.state.value.revision

        session.select(EditorSelection.Page(settingsId))

        assertEquals(settingsId, session.activePage.value)
        assertEquals(beforeBytes, JsonDocumentCodec.encode(session.document).toList())
        assertEquals(beforeRevision, session.controller.state.value.revision)
        assertFalse(session.controller.state.value.canUndo, "switching pages adds no undo entry")
        assertFalse(session.undo(), "nothing to undo after a page switch")
    }

    @Test
    fun `selecting a node on another page activates that page`() {
        val session = session(document = twoPageDocument())

        session.select(EditorSelection.Node(settingsLeaf))

        assertEquals(settingsId, session.activePage.value)
        assertEquals(settingsLeaf, (session.selection.value as EditorSelection.Node).id)
    }

    @Test
    fun `selecting a component declaration node does not change the active page`() {
        val session = session(document = twoPageDocument())
        session.select(EditorSelection.Page(settingsId))

        session.select(EditorSelection.Node(componentRoot))

        assertEquals(settingsId, session.activePage.value)
    }

    @Test
    fun `selecting a node keeps its page active`() {
        val session = session(document = twoPageDocument())
        session.select(EditorSelection.Page(settingsId))

        session.select(EditorSelection.Node(settingsLeaf))
        session.select(EditorSelection.None)

        assertEquals(settingsId, session.activePage.value)
    }

    @Test
    fun `selectNodes activates the primary node's page`() {
        val session = session(document = twoPageDocument())
        session.selectNodes(setOf(LEAF, settingsLeaf))

        // The primary is the first present id in the set's iteration order; whichever node
        // that is, the active page is its owner's page.
        val primary = (session.selection.value as EditorSelection.Nodes).primary
        val expected = if (primary == settingsLeaf) settingsId else HOME
        assertEquals(expected, session.activePage.value)
    }

    @Test
    fun `addPage activates the new page`() {
        val session = session(document = twoPageDocument())

        session.addPage("About", "/about")

        val about =
            session.document.pages.values
                .single { it.route == "/about" }
        assertEquals(about.id, session.activePage.value)
    }

    @Test
    fun `a page switch is not undoable and leaves the revision alone`() {
        val session = session(document = twoPageDocument())
        session.select(EditorSelection.Page(settingsId))
        val revisionBefore = session.controller.state.value.revision

        assertFalse(session.undo(), "a page switch enters no history entry")
        assertEquals(revisionBefore, session.controller.state.value.revision)
        assertEquals(settingsId, session.activePage.value)
    }

    @Test
    fun `a stale active page id falls back to the start page then the first page`() {
        val document = twoPageDocument()
        val session = session(document = document)
        session.select(EditorSelection.Page(settingsId))

        // Document replacement is driven by undo/redo and tab switches in the shell; the
        // session-level contract is the fallback resolver itself.
        val resolved =
            session.resolveActivePage(
                document.copy(
                    pages = document.pages - settingsId,
                ),
            )
        assertEquals(HOME, resolved)

        val noStart =
            session.resolveActivePage(
                document.copy(
                    app = AppSpec("com.example.editor", PageId("p_missing")),
                    pages = document.pages - HOME,
                ),
            )
        assertEquals(settingsId, noStart)

        val empty = session.resolveActivePage(document.copy(pages = emptyMap()))
        assertNull(empty)
    }

    @Test
    fun `a restored page selection activates that page`() {
        val document = twoPageDocument()
        val opened =
            EditorSession.open(
                document = document,
                schema = editorSchema(),
                record =
                    EditorSessionRecord(
                        documentLocation = "doc.json",
                        selection = EditorSessionRecord.SelectionRecord.Page(settingsId.value),
                    ),
            )

        assertEquals(settingsId, opened.activePage.value)
        assertEquals(EditorSelection.Page(settingsId), opened.selection.value)
    }

    @Test
    fun `preview locales come from resource qualifiers plus the host and ar`() {
        val document =
            twoPageDocument().copy(
                resources =
                    mapOf(
                        ResourceId("r_greeting") to
                            ResourceDecl(
                                id = ResourceId("r_greeting"),
                                name = "greeting",
                                kind = ResourceKind.String,
                                variants =
                                    listOf(
                                        ResourceVariant(
                                            qualifiers = setOf(Qualifier.Locale("es")),
                                            source = ResourceSource.Text("hola"),
                                        ),
                                        ResourceVariant(
                                            qualifiers = setOf(Qualifier.Locale("fr-CA")),
                                            source = ResourceSource.Text("bonjour"),
                                        ),
                                        ResourceVariant(
                                            qualifiers = setOf(Qualifier.Density(2)),
                                            source = ResourceSource.Text("density only"),
                                        ),
                                    ),
                            ),
                    ),
            )

        assertEquals(
            listOf("en", "es", "fr-CA", "ar"),
            PreviewConfiguration.locales(document, hostLocale = "en"),
        )
    }
}
