package dev.rotalex.lutter.editor

import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The component authoring loop at session level: extract, parameterize, instantiate,
 * inspect — each step one command, and the required-flag semantics read off the analyzer
 * that already judges them.
 *
 * The fixture document is the shared one (a panel root holding one label); extracting the
 * label mints `Hero` with the label as its body and an instance in its place, which is
 * the exact starting point the editor's authoring loop begins from.
 */
class ComponentAuthoringTest {
    private fun authored(): Pair<EditorSession, NodeId> {
        val session = session()
        session.select(EditorSelection.Node(LEAF))
        val result = session.extractComponent(LEAF, "Hero")
        assertTrue(result is CommandResult.Ok, "the extract was refused: $result")
        val instance =
            (session.selection.value as? EditorSelection.Node)?.id
                ?: error("the extracted instance was not selected")
        return session to instance
    }

    private fun hero(session: EditorSession): ComponentDecl =
        assertNotNull(session.document.components[ComponentDeclId("Hero")], "Hero was not declared")

    private fun encode(session: EditorSession): String = JsonDocumentCodec.encode(session.document).decodeToString()

    @Test
    fun `the palette lists the declared component and inserts a second instance`() {
        val (session, firstInstance) = authored()
        val entries = session.palette().flatMap { it.entries }
        val hero = entries.singleOrNull { it.type == ComponentType("doc.Hero") }
        assertNotNull(hero, "doc.Hero is missing from the palette: ${entries.map { it.type }}")
        assertEquals("Hero", hero.displayName)

        val target = assertNotNull(session.dropTargets(ComponentType("doc.Hero")).firstOrNull())
        val inserted = session.insert(ComponentType("doc.Hero"), target)

        assertTrue(inserted is CommandResult.Ok, "inserting the instance was refused: $inserted")
        val second =
            (session.selection.value as? EditorSelection.Node)?.id
                ?: error("the inserted instance was not selected")
        assertEquals(2, session.instancesOf(ComponentDeclId("Hero")).size)
        assertTrue(second != firstInstance, "the insert selected the first instance again")
    }

    @Test
    fun `the inspector describes an instance by its declared params`() {
        val (session, instance) = authored()
        val added =
            session.putComponent(
                hero(session).copy(
                    params =
                        listOf(
                            ParamDecl(ParamName("label"), TypeRef.Str, required = true),
                            ParamDecl(ParamName("count"), TypeRef.Int32, required = false),
                        ),
                ),
            )
        assertTrue(added is CommandResult.Ok, "parameterizing Hero was refused: $added")

        session.select(EditorSelection.Node(instance))
        val model = assertNotNull(session.inspector(), "the instance has no inspector model")
        assertEquals(
            listOf("label", "count"),
            model.properties.map { it.key.value },
            "the inspector rows do not follow the declaration params",
        )
        assertEquals(listOf(true, false), model.properties.map { it.required })
    }

    @Test
    fun `renaming a declaration with instances is refused and renames freely without them`() {
        val (session, instance) = authored()
        val before: String = encode(session)

        val refused = session.renameComponentDecl(ComponentDeclId("Hero"), "Badge")

        assertTrue(refused is CommandResult.Rejected, "the in-use rename was accepted")
        assertEquals(listOf(EditCodes.ComponentInUse), refused.reasons.map { it.code })
        assertEquals(before, encode(session), "the refused rename changed the document")

        assertTrue(session.remove(instance) is CommandResult.Ok)
        val renamed = session.renameComponentDecl(ComponentDeclId("Hero"), "Badge")
        assertTrue(renamed is CommandResult.Ok, "the instance-free rename was refused: $renamed")
        assertEquals(
            "Badge",
            session.document.components
                .getValue(ComponentDeclId("Badge"))
                .name,
        )

        assertTrue(session.undo())
        assertTrue(ComponentDeclId("Hero") in session.document.components, "one undo did not restore the rename")
    }

    @Test
    fun `reordering params is one undo step`() {
        val (session, _) = authored()
        val a = ParamDecl(ParamName("aaa"), TypeRef.Str, required = true)
        val b = ParamDecl(ParamName("bbb"), TypeRef.Int32, required = false)
        assertTrue(session.putComponent(hero(session).copy(params = listOf(a, b))) is CommandResult.Ok)
        val before: String = encode(session)

        assertTrue(session.putComponent(hero(session).copy(params = listOf(b, a))) is CommandResult.Ok)
        assertEquals(listOf(b, a), hero(session).params)

        assertTrue(session.undo())
        assertEquals(before, encode(session), "undo did not restore the pre-reorder declaration")
    }

    @Test
    fun `an instance may omit a param only when the declaration does not require it`() {
        val analyzer = Analyzer(editorSchema())

        val optional = analyzeWith(analyzer, required = false, instanceProps = emptyMap())
        assertTrue(
            optional.none { "label" in it.message },
            "omitting an optional param was refused: ${optional.filter { "label" in it.message }}",
        )

        val required = analyzeWith(analyzer, required = true, instanceProps = emptyMap())
        assertTrue(
            required.any { "label" in it.message },
            "omitting a required param produced no finding naming it: $required",
        )
    }

    @Test
    fun `an override the declaration forbids is refused by name in analysis`() {
        val analyzer = Analyzer(editorSchema())
        val wrongType =
            analyzeWith(
                analyzer,
                required = true,
                instanceProps =
                    mapOf(
                        dev.rotalex.lutter.model.ids
                            .PropertyKey("label") to PropertyValue.Const(Value.Int32(3)),
                    ),
            )
        assertTrue(
            wrongType.any { "label" in it.message },
            "a wrong-typed override produced no finding naming the param: $wrongType",
        )

        val unknown =
            analyzeWith(
                analyzer,
                required = true,
                instanceProps =
                    mapOf(
                        dev.rotalex.lutter.model.ids
                            .PropertyKey("label") to PropertyValue.Const(Value.Str("Live")),
                        dev.rotalex.lutter.model.ids
                            .PropertyKey("nope") to PropertyValue.Const(Value.Str("Live")),
                    ),
            )
        assertTrue(
            unknown.any { "nope" in it.message },
            "an unknown override produced no finding naming the prop: $unknown",
        )
    }

    private fun analyzeWith(
        analyzer: Analyzer<*, *, *>,
        required: Boolean,
        instanceProps: Map<dev.rotalex.lutter.model.ids.PropertyKey, PropertyValue>,
    ): List<dev.rotalex.lutter.model.diagnostic.Diagnostic> {
        val instance =
            Node(id = LEAF, type = ComponentType("doc.Hero"), props = instanceProps)
        val body = Node(id = NodeId("n_hero_body"), type = LABEL, props = mapOf(TEXT to HELLO))
        val document =
            editorDocument(leaf = instance).copy(
                nodes =
                    editorDocument(leaf = instance)
                        .nodes
                        .with(body),
                components =
                    mapOf(
                        ComponentDeclId("Hero") to
                            ComponentDecl(
                                id = ComponentDeclId("Hero"),
                                name = "Hero",
                                params = listOf(ParamDecl(ParamName("label"), TypeRef.Str, required = required)),
                                slots = emptyList(),
                                root = NodeId("n_hero_body"),
                            ),
                    ),
            )
        return analyzer.analyze(document).diagnostics
    }
}
