package dev.rotalex.lutter.editor

import androidx.compose.ui.input.key.Key
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The structural operations through the registry and the session: one command, one undo,
 * byte-identical restore — and opening a parameterized command writes nothing.
 *
 * The document is the shared fixture grown one level: a panel root holding a panel holding
 * the leaf, so every operation has a node it is legal on (the middle panel for unwrap, the
 * leaf for wrap and extract) in a schema where `test.Panel` accepts any child in its
 * unbounded `children` slot and `test.Label` declares no slot at all.
 */
class StructuralCommandsTest {
    @Test
    fun `every structural operation is enumerated with a shortcut and a palette entry`() {
        for (id in listOf("node.wrap", "node.unwrap", "node.rename", "node.extractComponent")) {
            assertNotNull(CommandRegistry.byId(id), "$id is missing from the registry")
            assertTrue(
                CommandRegistry.search("").any { it.id == id },
                "$id has no palette entry",
            )
        }
        assertEquals("node.rename", CommandRegistry.binding(Key.F2)?.id)
        assertEquals(
            "node.wrap",
            CommandRegistry.binding(Key.W, shift = true, ctrl = true)?.id,
        )
        assertEquals(
            "node.unwrap",
            CommandRegistry.binding(Key.U, alt = true, ctrl = true)?.id,
        )
        assertEquals(
            "node.extractComponent",
            CommandRegistry.binding(Key.E, shift = true, ctrl = true)?.id,
        )
        for (query in listOf("Wrap", "Unwrap", "Rename", "Extract")) {
            assertTrue(
                CommandRegistry.search(query).isNotEmpty(),
                "searching the palette for '$query' found no structural command",
            )
        }
    }

    @Test
    fun `opening a parameterized command asks for its dialog and writes nothing`() {
        val expected =
            listOf(
                "node.wrap" to StructuralDialogKind.Wrap,
                "node.rename" to StructuralDialogKind.Rename,
                "node.extractComponent" to StructuralDialogKind.Extract,
            )
        for ((id, kind) in expected) {
            val session = session(document = structuralDocument())
            session.selectNodes(setOf(LEAF))
            val before: String = encode(session)
            var requested: StructuralDialogKind? = null

            val acted =
                CommandRegistry.run(
                    id,
                    EditorCommandState(session, onStructuralDialog = { requested = it }),
                )

            assertTrue(acted, "$id did not act")
            assertEquals(kind, requested, "$id opened the wrong dialog")
            assertEquals(before, encode(session), "$id wrote to the document before confirming")
            assertTrue(!session.controller.state.value.canUndo, "$id entered history on open")
        }
    }

    @Test
    fun `all four operations are disabled with a reason when nothing or too much is selected`() {
        val ids = listOf("node.wrap", "node.unwrap", "node.rename", "node.extractComponent")

        val none = session(document = structuralDocument())
        for (id in ids) {
            assertTrue(!CommandRegistry.enabled(id, EditorCommandState(none)), "$id ran with no selection")
            assertTrue(
                CommandRegistry.byId(id)!!.reason(EditorCommandState(none)).isNotBlank(),
                "$id carries no reason without a selection",
            )
        }

        val multi = session(document = structuralDocument())
        multi.selectNodes(setOf(LEAF, MID))
        for (id in ids) {
            assertTrue(
                !CommandRegistry.enabled(id, EditorCommandState(multi)),
                "$id acted silently on a multi-selection",
            )
            assertTrue(
                "one" in CommandRegistry.byId(id)!!.reason(EditorCommandState(multi)),
                "$id's multi-select reason does not declare the one-node rule",
            )
        }
    }

    @Test
    fun `wrap through the session is one undo step back to the same bytes`() {
        val session = session(document = structuralDocument())
        session.selectNodes(setOf(LEAF))
        val before: String = encode(session)

        val result = session.wrap(LEAF, PANEL, CHILDREN)

        assertTrue(result is CommandResult.Ok, "the legal wrap was refused: $result")
        val selectedId: NodeId =
            (session.selection.value as? EditorSelection.Node)?.id ?: error("the wrapper was not selected")
        assertTrue(selectedId != LEAF, "the wrapper was not selected")
        val parent = DocumentIndex(session.document).parentOf(LEAF)
        assertEquals(selectedId, parent?.parentId, "the leaf is not in the wrapper")

        assertTrue(session.undo())
        assertEquals(before, encode(session), "undo did not restore the wrapped document byte-identically")
        assertTrue(!session.undo(), "the wrap took more than one undo step")
    }

    @Test
    fun `wrap options carry the planner verdict per wrapper and slot`() {
        val session = session(document = structuralDocument())

        val leafOptions = session.wrapOptions(LEAF)
        val panel = leafOptions.single { it.wrapper == PANEL && it.slot == CHILDREN }
        assertEquals(null, panel.reason, "wrapping the leaf in the panel must plan clean")

        val rootOptions = session.wrapOptions(ROOT)
        assertTrue(rootOptions.isNotEmpty(), "the root has no wrap options at all")
        assertTrue(
            rootOptions.all { it.reason?.contains("root") == true },
            "every root option must carry the planner's root refusal, got $rootOptions",
        )
    }

    @Test
    fun `unwrap through the registry lifts the children in one undo step`() {
        val session = session(document = structuralDocument())
        session.selectNodes(setOf(MID))
        val before: String = encode(session)

        assertTrue(CommandRegistry.run("node.unwrap", EditorCommandState(session)))

        assertTrue(MID !in session.document.nodes, "the unwrapped node still stands")
        assertEquals(ROOT, DocumentIndex(session.document).parentOf(LEAF)?.parentId)
        assertEquals(EditorSelection.Node(LEAF), session.selection.value)

        assertTrue(session.undo())
        assertEquals(before, encode(session), "undo did not restore the unwrapped document byte-identically")
        assertTrue(!session.undo(), "the unwrap took more than one undo step")
    }

    @Test
    fun `unwrap refuses the root and a childless node with the planner reason`() {
        val session = session(document = structuralDocument())
        session.selectNodes(setOf(ROOT))
        assertTrue(!CommandRegistry.enabled("node.unwrap", EditorCommandState(session)))
        assertTrue(
            "root" in CommandRegistry.byId("node.unwrap")!!.reason(EditorCommandState(session)),
            "the root unwrap carried no reason",
        )

        val leafSession = session(document = structuralDocument())
        leafSession.selectNodes(setOf(LEAF))
        assertTrue(!CommandRegistry.enabled("node.unwrap", EditorCommandState(leafSession)))
        assertTrue(
            "no children" in CommandRegistry.byId("node.unwrap")!!.reason(EditorCommandState(leafSession)),
            "the childless unwrap carried no reason",
        )
    }

    @Test
    fun `rename writes once, a same-label rename writes nothing, and empty clears`() {
        val session = session(document = structuralDocument())
        session.selectNodes(setOf(LEAF))
        val before: String = encode(session)

        assertTrue(session.renameNode(LEAF, "Caption") is CommandResult.Ok)
        assertEquals(
            "Caption",
            session.document.nodes
                .require(LEAF)
                .name,
        )

        assertTrue(session.renameNode(LEAF, "Caption") is CommandResult.Ok)
        assertTrue(session.undo(), "the rename left no undo step")
        assertEquals(before, encode(session), "one undo after a no-op rename must reach the original")
        assertTrue(!session.undo(), "the no-op rename entered history")

        assertTrue(session.renameNode(LEAF, "Caption") is CommandResult.Ok)
        assertTrue(session.renameNode(LEAF, null) is CommandResult.Ok)
        assertEquals(
            null,
            session.document.nodes
                .require(LEAF)
                .name,
            "an empty label must clear",
        )
    }

    @Test
    fun `extract declares the component, selects the instance, and undoes in one step`() {
        val session = session(document = structuralDocument())
        session.selectNodes(setOf(LEAF))
        val before: String = encode(session)

        val result = session.extractComponent(LEAF, "Hero")

        assertTrue(result is CommandResult.Ok, "the legal extract was refused: $result")
        val declaration =
            session.document.components[
                dev.rotalex.lutter.model.ids
                    .ComponentDeclId("Hero"),
            ]
        assertNotNull(declaration, "no Hero component was declared")
        assertEquals(LEAF, declaration.root, "the extracted subtree is not the component body")
        assertEquals(emptyList(), declaration.params, "an extracted component starts unparameterized")
        val instanceId: NodeId =
            (session.selection.value as? EditorSelection.Node)?.id ?: error("the instance was not selected")
        assertEquals(
            ComponentType("doc.Hero"),
            session.document.nodes
                .require(instanceId)
                .type,
            "the selection is not the new instance",
        )

        assertTrue(session.undo())
        assertEquals(before, encode(session), "undo did not restore the extracted document byte-identically")
        assertTrue(!session.undo(), "the extract took more than one undo step")
    }

    @Test
    fun `extract refuses a colliding name with zero writes`() {
        val session = session(document = structuralDocument())
        assertTrue(session.extractComponent(LEAF, "Hero") is CommandResult.Ok)
        val before: String = encode(session)

        val refused = session.extractComponent(MID, "Hero")

        assertTrue(refused is CommandResult.Rejected, "the colliding extract was accepted")
        assertEquals(
            "the document already declares a component named 'Hero'",
            refused.reasons.first().message,
        )
        assertEquals(before, encode(session), "the colliding extract changed the document")
    }

    private fun encode(session: EditorSession): String = JsonDocumentCodec.encode(session.document).decodeToString()

    private companion object {
        val MID: NodeId = NodeId("n_mid")

        /** Panel root, panel middle, label leaf: one legal subject per structural operation. */
        fun structuralDocument(): UiDocument {
            val table: NodeTable =
                NodeTable.EMPTY
                    .with(Node(id = ROOT, type = PANEL, slots = mapOf(CHILDREN to listOf(MID))))
                    .with(Node(id = MID, type = PANEL, slots = mapOf(CHILDREN to listOf(LEAF))))
                    .with(Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO)))
            return UiDocument(
                meta = DocumentMeta("StructuralFixture"),
                app = AppSpec("com.example.editor", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components = emptyMap(),
                nodes = table,
            )
        }
    }
}
