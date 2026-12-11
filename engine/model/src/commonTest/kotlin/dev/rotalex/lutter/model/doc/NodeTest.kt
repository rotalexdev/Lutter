package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `Node` contract: the record every other part of the engine reads.
 *
 * Seven fields is a short list, so almost nothing worth testing here is a field. What is worth
 * testing is the three *shapes* and argue for, because a nested tree, an untyped map
 * and an unordered modifier chain would each still compile, still round-trip and still pass a
 * test that only checked equality:
 *
 * * **Children are ids.** `slots` holds `NodeId`s. A nested tree writes
 * `"children":[{"id":…}]` where this writes `"children":["n_1"]`, so the wire form is the
 * only place the two can be told apart — and that is what entire trade rests on.
 * * **The two orderings disagree on purpose.** `props` is a map whose canonical key order is
 * a writer's job; `modifiers` is a list whose order *is* the meaning. Asserting both, in
 * both directions, is the only way the asymmetry stays deliberate rather than accidental.
 * * **A default that is not written is part of the format.** canonical JSON encodes no
 * defaults, so a node with no name, props, modifiers, slots or events is two fields of JSON
 * and nothing else.
 *
 * On that last point one habit is not decoration: **every encode that asserts bytes pins its
 * base type** — `Json.encodeToString<Node>(node)`. `encodeToString` infers its type argument
 * from the value, so an unannotated call resolves the concrete serializer and, for a sealed
 * union, writes no discriminator at all. `Node` is not a union, so the inference would happen
 * to be harmless here; it is written out anyway, because a habit that only breaks for unions
 * is a habit that breaks for the next person who writes one.
 */
class NodeTest {

    @Test
    fun `a node with only its required fields is two fields of json`() {

        val node = Node(id = NodeId("n_1"), type = ComponentType("core.Column"))

        val text = Json.encodeToString<Node>(node)

        assertEquals("""{"id":"n_1","type":"core.Column"}""", text)
        assertEquals(node, Json.decodeFromString<Node>(text))

        assertEquals(
            listOf("id", "type"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
            "the node's field names moved on the wire",
        )

        assertEquals("core.Column", Json.parseToJsonElement(text).text("type"))
    }

    @Test
    fun `a decoded node gets its five defaults back and writes none of them`() {

        val text = """{"id":"n_1","type":"core.Column"}"""

        val decoded = Json.decodeFromString<Node>(text)

        assertEquals(NodeId("n_1"), decoded.id)
        assertEquals(ComponentType("core.Column"), decoded.type)
        assertNull(decoded.name, "name did not come back null")
        assertEquals(emptyMap(), decoded.props, "props did not come back empty")
        assertEquals(emptyList(), decoded.modifiers, "modifiers did not come back empty")
        assertEquals(emptyMap(), decoded.slots, "slots did not come back empty")
        assertEquals(emptyMap(), decoded.events, "events did not come back empty")

        assertEquals(text, Json.encodeToString<Node>(decoded), "the round trip rewrote the node")

        assertEquals(text, Json.encodeToString<Node>(decoded.copy()))
    }

    @Test
    fun `only id and type are required`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<Node>("""{"id":"n_1"}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<Node>("""{"type":"core.Column"}""")
        }

        val complete = Json.decodeFromString<Node>(
            """{"id":"n_1","type":"core.Column","name":null,"props":{},"modifiers":[],""" +
                """"slots":{},"events":{}}""",
        )
        assertEquals(Node(id = NodeId("n_1"), type = ComponentType("core.Column")), complete)
        assertEquals("""{"id":"n_1","type":"core.Column"}""", Json.encodeToString<Node>(complete))
    }

    @Test
    fun `a name is written when it is there and an empty one is not a missing one`() {

        val named = Node(id = NodeId("n_root"), type = ComponentType("core.Column"), name = "content")

        assertEquals("""{"id":"n_root","type":"core.Column","name":"content"}""", Json.encodeToString<Node>(named))
        assertEquals("content", Json.decodeFromString<Node>(Json.encodeToString<Node>(named)).name)

        val blank = Json.decodeFromString<Node>("""{"id":"n_root","type":"core.Column","name":""}""")

        assertEquals("", blank.name)
        assertEquals("""{"id":"n_root","type":"core.Column","name":""}""", Json.encodeToString<Node>(blank))
    }

    @Test
    fun `slots hold node ids and not nested nodes`() {

        val parent = Node(
            id = NodeId("n_root"),
            type = ComponentType("core.Column"),
            slots = mapOf(SlotName("children") to listOf(NodeId("n_title"), NodeId("n_btn"))),
        )

        val text = Json.encodeToString<Node>(parent)

        assertEquals(
            """{"id":"n_root","type":"core.Column","slots":{"children":["n_title","n_btn"]}}""",
            text,
        )

        val children = Json.parseToJsonElement(text).at("slots", "children").jsonArray
        assertEquals(2, children.size, "a child was lost: '$text'")
        assertTrue(
            children.all { it.jsonPrimitive.isString },
            "a child was written as an object, so slots holds nodes: '$text'",
        )

        val decodedIds: List<NodeId> = Json.decodeFromString<Node>(text).slots.getValue(SlotName("children"))
        assertEquals(listOf(NodeId("n_title"), NodeId("n_btn")), decodedIds)
    }

    @Test
    fun `a slot names ids the table does not have to contain`() {

        val dangling = Json.decodeFromString<Node>(
            """{"id":"n_root","type":"core.Column","slots":{"children":["n_gone"]}}""",
        )

        assertEquals(listOf(NodeId("n_gone")), dangling.slots.getValue(SlotName("children")))

        val twoSlots = Node(
            id = NodeId("n_btn"),
            type = ComponentType("m3.Button"),
            slots = mapOf(
                SlotName("content") to listOf(NodeId("n_label")),
                SlotName("topBar") to listOf(NodeId("n_close")),
            ),
        )
        val decoded = Json.decodeFromString<Node>(Json.encodeToString<Node>(twoSlots))

        assertEquals(setOf("content", "topBar"), decoded.slots.keys.map { it.value }.toSet())
        assertEquals(listOf(NodeId("n_label")), decoded.slots.getValue(SlotName("content")))

        assertFailsWith<IllegalArgumentException> { SlotName("has space") }
        assertFailsWith<IllegalArgumentException> { SlotName("has.dot") }
    }

    @Test
    fun `the order inside a slot is render order and survives`() {

        val forwards = Node(
            id = NodeId("n_root"),
            type = ComponentType("core.Column"),
            slots = mapOf(SlotName("children") to listOf(NodeId("n_title"), NodeId("n_btn"))),
        )
        val backwards = forwards.copy(
            slots = mapOf(SlotName("children") to listOf(NodeId("n_btn"), NodeId("n_title"))),
        )

        val forwardsText = Json.encodeToString<Node>(forwards)
        val backwardsText = Json.encodeToString<Node>(backwards)

        assertNotEquals(forwardsText, backwardsText, "two slot orders produced the same bytes")
        assertTrue(
            forwardsText.indexOf("n_title") < forwardsText.indexOf("n_btn"),
            "the slot order is not the list order: '$forwardsText'",
        )
        assertEquals(
            listOf(NodeId("n_title"), NodeId("n_btn")),
            Json.decodeFromString<Node>(forwardsText).slots.getValue(SlotName("children")),
        )
    }

    @Test
    fun `modifiers are applied in the order they are written`() {

        val padding = ModifierEntry(
            type = ModifierType("layout.padding"),
            args = mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(8f))),
        )
        val background = ModifierEntry(
            type = ModifierType("layout.background"),
            args = mapOf(
                PropertyKey("color") to PropertyValue.Const(Value.Color(ColorArgb.parse("#FF6200EE"))),
            ),
        )
        val inner = Node(
            id = NodeId("n_root"),
            type = ComponentType("core.Column"),
            modifiers = listOf(padding, background),
        )
        val outer = inner.copy(modifiers = listOf(background, padding))

        val innerText = Json.encodeToString<Node>(inner)
        val outerText = Json.encodeToString<Node>(outer)

        assertNotEquals(innerText, outerText, "two modifier orders produced the same bytes")
        assertTrue(
            innerText.indexOf("layout.padding") < innerText.indexOf("layout.background"),
            "the encoded order is not the list order: '$innerText'",
        )
        assertEquals(
            listOf("layout.padding", "layout.background"),
            Json.decodeFromString<Node>(innerText).modifiers.map { it.type.value },
        )
        assertEquals(
            listOf("layout.background", "layout.padding"),
            Json.decodeFromString<Node>(outerText).modifiers.map { it.type.value },
        )

        val twice = inner.copy(modifiers = listOf(padding, padding))
        assertEquals(2, Json.decodeFromString<Node>(Json.encodeToString<Node>(twice)).modifiers.size)
    }

    @Test
    fun `a modifier with no arguments is one object and not two`() {

        assertEquals(
            """{"type":"layout.fillMaxSize"}""",
            Json.encodeToString<ModifierEntry>(ModifierEntry(ModifierType("layout.fillMaxSize"))),
        )
        assertEquals(
            """{"type":"layout.padding","args":{"all":{"type":"const","value":{"type":"dp","v":8}}}}""",
            Json.encodeToString<ModifierEntry>(
                ModifierEntry(
                    type = ModifierType("layout.padding"),
                    args = mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(8f))),
                ),
            ),
        )

        assertFailsWith<SerializationException> {
            Json.decodeFromString<ModifierEntry>("""{"args":{}}""")
        }
    }

    @Test
    fun `a modifier type this engine has never heard of still decodes`() {

        val text = """{"type":"vendor.animate","args":{"duration":{"type":"const",""" +
            """"value":{"type":"dp","v":250}}}}"""

        val decoded = Json.decodeFromString<ModifierEntry>(text)

        assertEquals(ModifierType("vendor.animate"), decoded.type)
        assertEquals(
            PropertyValue.Const(Value.Dp(250f)),
            decoded.args.getValue(PropertyKey("duration")),
        )
        assertEquals(text, Json.encodeToString<ModifierEntry>(decoded), "the round trip rewrote it")

        assertFailsWith<IllegalArgumentException> { ModifierType("padding") }
    }

    @Test
    fun `props are written in the map's own order and this record does not sort them`() {
        // §5.3 annotates this field *sorted by key when written*, and that promise has to be
        // split in two, because the halves live in different places.
        //
        // What this record can deliver — and does, which is what the first assertion pins — is
        // fidelity: the map's iteration order is written, unchanged. The generated serializer

        val node = Node(
            id = NodeId("n_title"),
            type = ComponentType("m3.Text"),
            props = mapOf(
                PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
                PropertyKey("text") to PropertyValue.Const(Value.Str("Welcome")),
            ),
        )

        val text = Json.encodeToString<Node>(node)

        assertEquals(
            listOf("id", "type", "props"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
        )
        assertEquals(
            listOf("width", "text"),
            Json.parseToJsonElement(text).at("props").jsonObject.keys.toList(),
            "the property map was reordered on the way out",
        )
        assertEquals(node, Json.decodeFromString<Node>(text), "lost via '$text'")

        assertEquals(
            """{"id":"n_title","type":"m3.Text","props":{"width":{"type":"const",""" +
                """"value":{"type":"dp","v":320}},"text":{"type":"const",""" +
                """"value":{"type":"str","v":"Welcome"}}}}""",
            text,
        )

        val swapped = node.copy(
            props = mapOf(
                PropertyKey("text") to PropertyValue.Const(Value.Str("Welcome")),
                PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
            ),
        )
        assertNotEquals(text, Json.encodeToString<Node>(swapped), "insertion order made no difference")
    }

    @Test
    fun `the canonical key order is reachable and is the opposite of this one`() {

        val unsorted = mapOf(
            PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
            PropertyKey("text") to PropertyValue.Const(Value.Str("Welcome")),
        )
        val canonical = unsorted.entries
            .sortedBy { it.key.value }
            .associate { it.key to it.value }

        val sorted = Json.encodeToString<Node>(
            Node(id = NodeId("n_title"), type = ComponentType("m3.Text"), props = canonical),
        )

        assertEquals(
            listOf("text", "width"),
            Json.parseToJsonElement(sorted).at("props").jsonObject.keys.toList(),
            "the canonical order is not sorted",
        )
        assertEquals(
            """{"id":"n_title","type":"m3.Text","props":{"text":{"type":"const",""" +
                """"value":{"type":"str","v":"Welcome"}},"width":{"type":"const",""" +
                """"value":{"type":"dp","v":320}}}}""",
            sorted,
        )

        val fromUnsorted = Json.decodeFromString<Node>(
            Json.encodeToString<Node>(
                Node(id = NodeId("n_title"), type = ComponentType("m3.Text"), props = unsorted),
            ),
        )
        assertEquals(Json.decodeFromString<Node>(sorted), fromUnsorted)
    }

    @Test
    fun `a property map is keyed by a checked name on both sides`() {

        assertFailsWith<IllegalArgumentException> { PropertyKey("has space") }
        assertFailsWith<IllegalArgumentException> { PropertyKey("has.dot") }

        assertFailsWith<SerializationException> {
            Json.decodeFromString<Node>(
                """{"id":"n_1","type":"core.Column","props":{"x":{"type":"bound"}}}""",
            )
        }
    }

    @Test
    fun `a computed property keeps its nesting under a tag another arm also uses`() {

        val computed = Node(
            id = NodeId("n_title"),
            type = ComponentType("m3.Text"),
            props = mapOf(
                PropertyKey("text") to PropertyValue.Computed(
                    Expr.Ref(RefTarget.State(StateId("s_greeting"))),
                ),
            ),
        )

        val text = Json.encodeToString<Node>(computed)
        val parsed = Json.parseToJsonElement(text)

        assertEquals("expr", parsed.text("props", "text", "type"), "the wrapper lost its own tag")
        assertEquals("ref", parsed.text("props", "text", "expr", "type"), "the expression lost its tag")
        assertEquals(
            "state",
            parsed.text("props", "text", "expr", "target", "type"),
            "the reference target lost its tag",
        )
        assertEquals("s_greeting", parsed.text("props", "text", "expr", "target", "id"))

        assertEquals("m3.Text", parsed.text("type"))
        assertEquals(4, Regex("\"type\":").findAll(text).count(), "a discriminator is missing or doubled")

        val value = Json.decodeFromString<Node>(text).props.getValue(PropertyKey("text"))
        val wrapper = assertIs<PropertyValue.Computed>(value, "the computed arm came back as a constant")
        assertEquals(Expr.Ref(RefTarget.State(StateId("s_greeting"))), wrapper.expr)
    }

    @Test
    fun `a constant expression and a constant property share a fragment and not a value`() {

        val constant = Json.encodeToString<Node>(
            Node(
                id = NodeId("n_1"),
                type = ComponentType("m3.Text"),
                props = mapOf(PropertyKey("text") to PropertyValue.Const(Value.Int32(1))),
            ),
        )
        val constantExpression = Json.encodeToString<Node>(
            Node(
                id = NodeId("n_1"),
                type = ComponentType("m3.Text"),
                props = mapOf(
                    PropertyKey("text") to PropertyValue.Computed(Expr.Const(Value.Int32(1))),
                ),
            ),
        )

        val shared = "\"type\":\"const\",\"value\":{\"type\":\"i32\",\"v\":1}"
        assertTrue(shared in constant, "the constant arm lost its fragment: '$constant'")
        assertTrue(shared in constantExpression, "the nested expression lost its fragment")
        assertNotEquals(constant, constantExpression, "the two nestings produced the same bytes")

        assertEquals("const", Json.parseToJsonElement(constant).text("props", "text", "type"))
        assertEquals("expr", Json.parseToJsonElement(constantExpression).text("props", "text", "type"))
        assertEquals("const", Json.parseToJsonElement(constantExpression).text("props", "text", "expr", "type"))

        assertEquals(
            PropertyValue.Const(Value.Int32(1)),
            Json.decodeFromString<Node>(constant).props.getValue(PropertyKey("text")),
        )
        assertEquals(
            PropertyValue.Computed(Expr.Const(Value.Int32(1))),
            Json.decodeFromString<Node>(constantExpression).props.getValue(PropertyKey("text")),
            "a constant expression decoded as a constant property",
        )
    }

    @Test
    fun `a node written against a component this engine has never heard of still decodes`() {

        val text = "{\"id\":\"n_chart\",\"type\":\"vendor.Chart\"," +
            "\"props\":{\"series\":{\"type\":\"const\",\"value\":{\"type\":\"i32\",\"v\":7}}}," +
            "\"modifiers\":[{\"type\":\"vendor.animate\"}]," +
            "\"events\":{\"onSelect\":{\"steps\":[{\"action\":\"vendor.select\"}]}}}"

        val decoded = Json.decodeFromString<Node>(text)

        assertEquals(NodeId("n_chart"), decoded.id)
        assertEquals(ComponentType("vendor.Chart"), decoded.type)
        assertEquals(
            PropertyValue.Const(Value.Int32(7)),
            decoded.props.getValue(PropertyKey("series")),
        )
        assertEquals(ModifierType("vendor.animate"), decoded.modifiers.single().type)
        assertEquals(
            "vendor.select",
            decoded.events.getValue(EventKey("onSelect")).steps.single().action.value,
        )

        assertEquals(text, Json.encodeToString<Node>(decoded), "the round trip rewrote the document")

        assertFailsWith<IllegalArgumentException> { ComponentType("Chart") }
    }

    @Test
    fun `an unknown model field is an error and not something to keep`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<Node>(
                """{"id":"n_1","type":"core.Column","layout":{"align":"top"}}""",
            )
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<Node>("""{"id":"n_1","type":"core.Column","slotz":{}}""")
        }
    }

    @Test
    fun `events are keyed by a checked name and carry a data handler`() {

        val text = """{"id":"n_btn","type":"m3.Button","events":{"onClick":""" +
            """{"steps":[{"action":"nav.navigate"}]}}}"""

        val decoded = Json.decodeFromString<Node>(text)

        assertEquals(
            listOf("id", "type", "events"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
            "the node's field names moved on the wire",
        )
        assertEquals(EventKey("onClick"), decoded.events.keys.single())
        assertEquals(
            "nav.navigate",
            decoded.events.getValue(EventKey("onClick")).steps.single().action.value,
            "the handler did not survive",
        )
        assertEquals(text, Json.encodeToString<Node>(decoded), "the round trip rewrote the document")

        assertFailsWith<IllegalArgumentException> { EventKey("on click") }
        assertEquals(
            "onValueChange",
            Json.decodeFromString<Node>(
                """{"id":"n_1","type":"core.Column","events":{"onValueChange":{"steps":[]}}}""",
            ).events.keys.single().value,
        )
    }

    @Test
    fun `two equal nodes are equal and a document diff can tell them apart`() {

        val left = Node(id = NodeId("n_1"), type = ComponentType("core.Column"), name = "root")

        assertEquals(left, left.copy(), "two equal nodes did not compare equal")
        assertEquals(left.hashCode(), left.copy().hashCode(), "equal nodes have different hash codes")
        assertNotEquals(left, left.copy(name = "other"), "two different nodes compared equal")

        val one = PropertyValue.Const(Value.Bool(true))
        val other = PropertyValue.Const(Value.Bool(false))
        assertEquals(
            Node(
                id = NodeId("n_1"),
                type = ComponentType("core.Column"),
                props = mapOf(PropertyKey("a") to one, PropertyKey("b") to other),
            ),
            Node(
                id = NodeId("n_1"),
                type = ComponentType("core.Column"),
                props = mapOf(PropertyKey("b") to other, PropertyKey("a") to one),
            ),
            "two property maps with the same entries did not compare equal",
        )

        assertNotEquals(
            Node(id = NodeId("n_1"), type = ComponentType("core.Column")),
            Node(id = NodeId("n_2"), type = ComponentType("core.Column")),
            "two nodes with different ids compared equal",
        )
    }

    /**
 * Walks down to the element at [path] and reads it as a string.
 *
 * These tests are about *structure* — which key holds what, at which depth — and a chain of
 * `getValue` calls long enough to walk three nested unions hides the very shape it is
 * asserting. Reading back out of parsed JSON rather than off a serializer descriptor is also
 * the point: the descriptor would be the same declaration the test is supposed to be
 * checking.
 */
    private fun JsonElement.text(vararg path: String): String = at(*path).jsonPrimitive.content

    /** The element at [path], from the root object downwards. */
    private fun JsonElement.at(vararg path: String): JsonElement =
        path.fold(this) { element, key -> element.jsonObject.getValue(key) }
}
