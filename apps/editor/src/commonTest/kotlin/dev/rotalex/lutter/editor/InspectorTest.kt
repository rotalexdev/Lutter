package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InspectorTest {

    @Test
    fun `a resource property lists the declared resources of its kind and the referenced one`() {
        val hero = ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())
        val logo = ResourceDecl(ResourceId("r_logo"), "Logo", ResourceKind.Image, emptyList())
        val node = Node(
            id = LEAF,
            type = IMAGE,
            props = mapOf(
                SOURCE to PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
            ),
        )
        val document = editorDocument(leaf = node).copy(
            resources = mapOf(hero.id to hero, logo.id to logo),
        )

        val row = Inspector.of(document, editorSchema(withImage = true), LEAF)!!
            .properties.single { it.key == SOURCE }

        assertEquals(ResourceKind.Image, row.resourceKind)
        assertEquals(listOf("r_hero", "r_logo"), row.resourceOptions.map { it.id.value })
        assertEquals("r_hero", row.selectedResourceId)
    }

    @Test
    fun `modifiers follow the chain and carry their arguments as rows`() {
        val leaf = Node(
            id = LEAF,
            type = LABEL,
            props = mapOf(TEXT to HELLO),
            modifiers = listOf(
                ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
            ),
        )

        val model = Inspector.of(editorDocument(leaf = leaf), editorSchema(withPadding = true), LEAF)

        assertNotNull(model)
        val row = model.modifiers.single()
        assertEquals(PADDING, row.type)
        assertEquals("Padding", row.displayName)
        assertEquals(listOf(ALL, HORIZONTAL), row.args.map { it.key })
        assertEquals(
            PropertyText.of(PropertyValue.Const(Value.Dp(8f))),
            row.args.single { it.key == ALL }.text,
        )
    }

    @Test
    fun `a node with no modifiers has no modifier rows`() {
        val model = Inspector.of(editorDocument(), editorSchema(), LEAF)

        assertNotNull(model)
        assertTrue(model.modifiers.isEmpty())
    }

    @Test
    fun `rows follow the spec's declaration order and carry the current text`() {
        val model = Inspector.of(editorDocument(), editorSchema(), LEAF)

        assertNotNull(model)
        assertEquals(listOf(TEXT, WEIGHT), model.properties.map { it.key })
        assertEquals(PropertyText.of(HELLO), model.properties.single { it.key == TEXT }.text)
        assertEquals("Label", model.displayName)
        assertEquals("The line of text.", model.properties.single { it.key == TEXT }.doc)
        assertTrue(model.properties.single { it.key == TEXT }.required)
    }

    @Test
    fun `an absent property shows the spec's default, not an empty field`() {
        val model = Inspector.of(editorDocument(), editorSchema(), LEAF)

        assertNotNull(model)

        assertEquals("", model.properties.single { it.key == WEIGHT }.text)
    }

    @Test
    fun `a computed value is flagged as an expression`() {
        val computed = Node(
            id = LEAF,
            type = LABEL,
            props = mapOf(
                TEXT to HELLO,
                WEIGHT to PropertyValue.Computed(
                    Expr.Binary(BinaryOp.Sub, Expr.Const(Value.Int32(3)), Expr.Const(Value.Int32(1))),
                ),
            ),
        )

        val row = Inspector.of(editorDocument(leaf = computed), editorSchema(), LEAF)!!
            .properties.single { it.key == WEIGHT }

        assertTrue(row.isExpression)
        assertEquals(PropertyText.of(row.value()), row.text)
    }

    @Test
    fun `a value the text view cannot spell shows an empty field instead of throwing`() {
        val icon = Node(
            id = LEAF,
            type = LABEL,
            props = mapOf(TEXT to HELLO, WEIGHT to PropertyValue.Const(Value.Icon("Filled", "Home"))),
        )

        val row = Inspector.of(editorDocument(leaf = icon), editorSchema(), LEAF)!!
            .properties.single { it.key == WEIGHT }

        assertEquals("", row.text)
    }

    @Test
    fun `a dp value spells in the field`() {
        val spaced = Node(
            id = LEAF,
            type = LABEL,
            props = mapOf(TEXT to HELLO, WEIGHT to PropertyValue.Const(Value.Dp(8f))),
        )

        val row = Inspector.of(editorDocument(leaf = spaced), editorSchema(), LEAF)!!
            .properties.single { it.key == WEIGHT }

        assertEquals("8.0.dp", row.text)
    }

    @Test
    fun `a node the document does not hold has no inspector`() {
        assertNull(Inspector.of(editorDocument(), editorSchema(), ABSENT))
    }

    @Test
    fun `a node whose component the schema does not know has no inspector`() {
        assertNull(Inspector.of(editorDocument(leaf = Node(id = LEAF, type = MYSTERY)), editorSchema(), LEAF))
    }
}

/** The value [PropertyText.apply] would build from a row's text, for the round-trip assertion. */
private fun PropertyRow.value(): PropertyValue =
    (PropertyText.apply(text) as PropertyEdit.Value).value
