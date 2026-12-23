package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorSessionTest {
    @Test
    fun `findNodes matches by carried text and by type`() {
        val session = session()

        assertEquals(listOf(LEAF), session.findNodes("hell"))
        assertEquals(listOf(LEAF), session.findNodes("LABEL"))
        assertEquals(emptyList(), session.findNodes("   "))
        assertEquals(emptyList(), session.findNodes("absent"))
    }

    @Test
    fun `findNext walks the matches in id order and wraps`() {
        val session = session()

        assertEquals(LEAF, session.findNext("test."))
        assertEquals(ROOT, session.findNext("test."))
        assertEquals(LEAF, session.findNext("test."))
        assertEquals(EditorSelection.Node(LEAF), session.selection.value)
    }

    @Test
    fun `findNext with no match selects nothing`() {
        val session = session()
        session.select(EditorSelection.Node(LEAF))

        assertNull(session.findNext("absent"))
        assertEquals(EditorSelection.Node(LEAF), session.selection.value)
    }

    @Test
    fun `setPropertyValueClearing clears and sets atomically in one undo step`() {
        val spacing = PropertyKey("spacing")
        val arrangement = PropertyKey("verticalArrangement")
        val session =
            session(
                document =
                    editorDocument(
                        leaf =
                            Node(
                                id = LEAF,
                                type = LABEL,
                                props =
                                    mapOf(
                                        TEXT to HELLO,
                                        spacing to PropertyValue.Const(Value.Dp(4f)),
                                    ),
                            ),
                    ),
                schema = editorSchema(),
            )

        val write =
            session.setPropertyValueClearing(
                LEAF,
                arrangement,
                PropertyValue.Const(Value.Enum("Top")),
                listOf(spacing),
            )

        assertIs<PropertyWrite.Applied>(write)
        assertEquals(
            PropertyValue.Const(Value.Enum("Top")),
            session.document.nodes[LEAF]
                ?.props
                ?.get(arrangement),
        )
        assertNull(
            session.document.nodes[LEAF]
                ?.props
                ?.get(spacing),
        )

        assertTrue(session.undo(), "one undo for the clear-and-set")
        assertEquals(
            PropertyValue.Const(Value.Dp(4f)),
            session.document.nodes[LEAF]
                ?.props
                ?.get(spacing),
        )
        assertNull(
            session.document.nodes[LEAF]
                ?.props
                ?.get(arrangement),
        )
        assertTrue(!session.undo(), "the clear-and-set was exactly one undo step")
    }

    @Test
    fun `setPropertyValueClearing refuses an unknown node and writes nothing`() {
        val spacing = PropertyKey("spacing")
        val arrangement = PropertyKey("verticalArrangement")
        val session =
            session(
                document =
                    editorDocument(
                        leaf =
                            Node(
                                id = LEAF,
                                type = LABEL,
                                props =
                                    mapOf(
                                        TEXT to HELLO,
                                        spacing to PropertyValue.Const(Value.Dp(4f)),
                                    ),
                            ),
                    ),
                schema = editorSchema(),
            )

        val write =
            session.setPropertyValueClearing(
                dev.rotalex.lutter.model.ids
                    .NodeId("n_missing"),
                arrangement,
                PropertyValue.Const(Value.Enum("Top")),
                listOf(spacing),
            )

        assertIs<PropertyWrite.Refused>(write)
        assertEquals(
            PropertyValue.Const(Value.Dp(4f)),
            session.document.nodes[LEAF]
                ?.props
                ?.get(spacing),
        )
        assertNull(
            session.document.nodes[LEAF]
                ?.props
                ?.get(arrangement),
        )
        assertTrue(!session.undo(), "a refused clear-and-set pushes no undo entry")
    }

    @Test
    fun `setResourceProperty writes the reference the picker chose`() {
        val hero = ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())
        val document =
            editorDocument(leaf = Node(id = LEAF, type = IMAGE))
                .copy(resources = mapOf(hero.id to hero))
        val session = session(document = document, schema = editorSchema(withImage = true))

        val write = session.setResourceProperty(LEAF, SOURCE, hero.id)

        assertIs<PropertyWrite.Applied>(write)
        assertEquals(
            PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
            session.document.nodes
                .require(LEAF)
                .props[SOURCE],
        )
    }

    @Test
    fun `setResourceProperty refuses an id no declaration holds`() {
        val session = session()
        val before = session.document

        val write = session.setResourceProperty(LEAF, SOURCE, ResourceId("r_ghost"))

        assertIs<PropertyWrite.Refused>(write)
        assertEquals(before, session.document)
    }

    @Test
    fun `setModifierArg writes one argument and keeps the sibling arguments`() {
        val session = session(schema = editorSchema(withPadding = true))

        val first = session.setModifierArg(LEAF, PADDING, ALL, "8.dp")
        assertIs<PropertyWrite.Applied>(first)
        val second = session.setModifierArg(LEAF, PADDING, HORIZONTAL, "4.dp")
        assertIs<PropertyWrite.Applied>(second)

        val entry =
            session.document.nodes
                .require(LEAF)
                .modifiers
                .single { it.type == PADDING }
        assertEquals(PropertyValue.Const(Value.Dp(8f)), entry.args[ALL])
        assertEquals(PropertyValue.Const(Value.Dp(4f)), entry.args[HORIZONTAL])
    }

    @Test
    fun `setModifierArg on unparseable text writes nothing`() {
        val session = session(schema = editorSchema(withPadding = true))
        val before = session.document

        val result = session.setModifierArg(LEAF, PADDING, ALL, "\"unterminated")

        assertIs<PropertyWrite.Unparseable>(result)
        assertEquals(before, session.document)
    }

    @Test
    fun `removeModifier takes the entry off the chain`() {
        val session = session(schema = editorSchema(withPadding = true))
        session.setModifierArg(LEAF, PADDING, ALL, "8.dp")

        val removed = session.removeModifier(LEAF, PADDING)

        assertIs<PropertyWrite.Applied>(removed)
        assertTrue(
            session.document.nodes
                .require(LEAF)
                .modifiers
                .none { it.type == PADDING },
        )
    }

    @Test
    fun `declareHostFunction adds the declaration and a second write replaces it`() {
        val session = session()

        val added = session.declareHostFunction(HostFunctionDecl("ping", emptyList(), null))
        assertIs<PropertyWrite.Applied>(added)
        assertEquals(listOf("ping"), session.document.hostFunctions.map { it.name })

        val replaced =
            session.declareHostFunction(
                HostFunctionDecl("ping", emptyList(), dev.rotalex.lutter.model.type.TypeRef.Bool),
            )
        assertIs<PropertyWrite.Applied>(replaced)
        assertEquals(1, session.document.hostFunctions.size)
        assertEquals(
            dev.rotalex.lutter.model.type.TypeRef.Bool,
            session.document.hostFunctions
                .single()
                .returns,
        )
    }

    @Test
    fun `declareHostFunction with a bad name is refused and writes nothing`() {
        val session = session()
        val before = session.document

        val refused = session.declareHostFunction(HostFunctionDecl("not an ident", emptyList(), null))

        assertIs<PropertyWrite.Refused>(refused)
        assertEquals(before, session.document)
    }

    @Test
    fun `removeHostFunction takes the declaration out`() {
        val session = session()
        session.declareHostFunction(HostFunctionDecl("ping", emptyList(), null))

        val removed = session.removeHostFunction("ping")

        assertIs<PropertyWrite.Applied>(removed)
        assertTrue(session.document.hostFunctions.isEmpty())
    }

    @Test
    fun `addPage adds the page and its root and selects it`() {
        val session = session()

        val result = session.addPage("Settings", "/settings")

        assertIs<CommandResult.Ok>(result)
        val page =
            session.document.pages.values
                .single { it.route == "/settings" }
        assertEquals("Settings", page.name)
        assertEquals(
            "core.Column",
            session.document.nodes
                .require(page.root)
                .type.value,
        )
        assertEquals(EditorSelection.Page(page.id), session.selection.value)
    }

    @Test
    fun `addPage mints a fresh id when the name is taken`() {
        val session = session()
        session.addPage("Settings", "/settings")

        val result = session.addPage("Settings", "/settings-2")

        assertIs<CommandResult.Ok>(result)
        val ids =
            session.document.pages.keys
                .map { it.value }
                .toSet()
        assertEquals(3, ids.size)
        assertTrue(ids.contains("settings"))
    }

    @Test
    fun `undoing an added page removes it and its root`() {
        val session = session()
        val before = session.document

        session.addPage("Settings", "/settings")
        val undone = session.undo()

        assertTrue(undone)
        assertEquals(before, session.document)
    }

    @Test
    fun `a fresh session has nothing selected and no inspector`() {
        val session = session()

        assertEquals(EditorSelection.None, session.selection.value)
        assertNull(session.inspector())
    }

    @Test
    fun `selecting a node gives the inspector its rows`() {
        val session = session()

        session.select(EditorSelection.Node(LEAF))

        val model = session.inspector()
        assertNotNull(model)
        assertEquals(LEAF, model.node)
    }

    @Test
    fun `setProperty applies the value and keeps the selection`() {
        val session = session()
        session.select(EditorSelection.Node(LEAF))

        val result = session.setProperty(LEAF, TEXT, "\"Goodbye\"")

        assertIs<PropertyWrite.Applied>(result)
        assertEquals(
            PropertyValue.Const(Value.Str("Goodbye")),
            session.document.nodes
                .require(LEAF)
                .props[TEXT],
        )
        assertEquals(EditorSelection.Node(LEAF), session.selection.value)
    }

    @Test
    fun `setProperty on unparseable text writes nothing`() {
        val session = session()
        val before = session.document

        val result = session.setProperty(LEAF, TEXT, "\"unterminated")

        assertIs<PropertyWrite.Unparseable>(result)
        assertEquals(before, session.document)
    }

    @Test
    fun `a command the planner refuses is reported with the engine's reasons`() {
        val session = session()
        val before = session.document

        val result = session.setProperty(ABSENT, TEXT, "\"nowhere\"")

        assertIs<PropertyWrite.Refused>(result)
        assertTrue(result.reasons.isNotEmpty())
        assertEquals(before, session.document)
    }

    @Test
    fun `removing the selected node clears the selection`() {
        val session = session()
        session.select(EditorSelection.Node(LEAF))

        assertIs<CommandResult.Ok>(
            session.dispatch(Command.RemoveNode(LEAF)),
        )

        assertEquals(EditorSelection.None, session.selection.value)
        assertNull(session.inspector())
    }

    @Test
    fun `a refused command keeps a selection the document still backs`() {
        val session = session()
        session.select(EditorSelection.Node(LEAF))

        assertIs<CommandResult.Rejected>(
            session.dispatch(Command.RemoveNode(ABSENT)),
        )

        assertEquals(EditorSelection.Node(LEAF), session.selection.value)
        assertNotNull(session.inspector())
    }

    @Test
    fun `a selection naming a node outside the document is cleared`() {
        val session = session()
        session.select(EditorSelection.Node(ABSENT))

        session.dispatch(Command.RemoveNode(ABSENT))

        assertEquals(EditorSelection.None, session.selection.value)
    }

    @Test
    fun `the palette comes from the session's own schema`() {
        assertTrue(session().palette().flatMap { it.entries }.any { it.type == LABEL })
    }
}
