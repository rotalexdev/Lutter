package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `NodeTable` contract: the four members adds to a class the table would not
 * work without, plus the wire form.
 *
 * `EMPTY`, `equals`, `ids` and `with`-replaces are each a *consequence* the plan had to
 * state, and each would compile without being written — an identity `equals`, a
 * `map.keys`-as-`ids`, a `with` that refuses an existing id. So the assertions below are
 * about the thing that was chosen over the thing that merely compiles, which is why
 * `ids` is checked against an insertion order that is deliberately *not* ascending and
 * against a second table built in a different order.
 *
 * Every encode pins its base type. `encodeToString` infers the type argument from the value,
 * and a custom-serialized class inferred that way would resolve through a different path than
 * the one a document goes through.
 */
class NodeTableTest {

    private fun column(id: String) = Node(id = NodeId(id), type = ComponentType("core.Column"))

    @Test
    fun `EMPTY is a constructible zero-length table`() {

        assertEquals(0, NodeTable.EMPTY.size)
        assertEquals(emptyList(), NodeTable.EMPTY.ids().toList())
        assertNull(NodeTable.EMPTY[NodeId("n_1")])
        assertFalse(NodeId("n_1") in NodeTable.EMPTY)
        assertEquals("{}", Json.encodeToString(NodeTableSerializer(),NodeTable.EMPTY))
        assertEquals(NodeTable.EMPTY, Json.decodeFromString(NodeTableSerializer(),"{}"))

        val grown = NodeTable.EMPTY.with(column("n_1"))
        assertEquals(0, NodeTable.EMPTY.size, "EMPTY grew")
        assertEquals(1, grown.size)
    }

    @Test
    fun `ids are ascending by the id string and not in insertion order`() {

        val table = NodeTable.EMPTY
            .with(column("n_9"))
            .with(column("n_10"))
            .with(column("n_2"))

        val ids = table.ids().toList()

        assertEquals(listOf(NodeId("n_10"), NodeId("n_2"), NodeId("n_9")), ids)
        assertNotEquals(
            listOf(NodeId("n_9"), NodeId("n_10"), NodeId("n_2")),
            ids,
            "ids() returned the order the nodes were added in",
        )
    }

    @Test
    fun `ids is a function of the contents and not of how the table was built`() {

        val oneWay = NodeTable.EMPTY
            .with(column("n_c"))
            .with(column("n_a"))
            .with(column("n_b"))
        val other = NodeTable.EMPTY
            .with(column("n_b"))
            .with(column("n_c"))
            .with(column("n_a"))

        assertEquals(oneWay.ids().toList(), other.ids().toList())
        assertEquals(listOf(NodeId("n_a"), NodeId("n_b"), NodeId("n_c")), oneWay.ids().toList())
    }

    @Test
    fun `two tables holding the same nodes are equal however they were built`() {

        val oneWay = NodeTable.EMPTY.with(column("n_1")).with(column("n_2"))
        val other = NodeTable.EMPTY.with(column("n_2")).with(column("n_1"))

        assertEquals(oneWay, other)
        assertEquals(oneWay.hashCode(), other.hashCode())
        assertEquals("""{"n_1":{"id":"n_1","type":"core.Column"},"n_2":{"id":"n_2","type":"core.Column"}}""",
            Json.encodeToString(NodeTableSerializer(),oneWay))
        assertEquals("""{"n_1":{"id":"n_1","type":"core.Column"},"n_2":{"id":"n_2","type":"core.Column"}}""",
            Json.encodeToString(NodeTableSerializer(),other))

        assertNotEquals(oneWay, oneWay.without(NodeId("n_2")))

        assertEquals("NodeTable(size=0)", NodeTable.EMPTY.toString())
        assertEquals("NodeTable(size=1)", NodeTable.EMPTY.with(column("n_1")).toString())
    }

    @Test
    fun `with replaces on an id the table already holds`() {

        val original = Node(
            id = NodeId("n_1"),
            type = ComponentType("core.Column"),
            name = "before",
        )
        val replacement = original.copy(name = "after")

        val table = NodeTable.EMPTY.with(original)
        val updated = table.with(replacement)

        assertEquals(1, updated.size, "replacing added a node instead of replacing one")
        assertEquals(replacement, updated[NodeId("n_1")])
        assertEquals("after", updated.require(NodeId("n_1")).name)
        assertEquals("before", table.require(NodeId("n_1")).name, "the original table changed")
        assertEquals(listOf(NodeId("n_1")), updated.ids().toList())
    }

    @Test
    fun `without removes a node and ignores an id that is not there`() {
        val table = NodeTable.EMPTY.with(column("n_1")).with(column("n_2"))

        val reduced = table.without(NodeId("n_1"))

        assertEquals(1, reduced.size)
        assertNull(reduced[NodeId("n_1")])
        assertEquals(listOf(NodeId("n_2")), reduced.ids().toList())
        assertEquals(table, table.without(NodeId("n_absent")), "removing an absent id changed the table")
        assertEquals(NodeTable.EMPTY, reduced.without(NodeId("n_2")))
    }

    @Test
    fun `the table is an object of nodes keyed by id, sorted by id`() {

        val table = NodeTable.EMPTY
            .with(column("n_c"))
            .with(column("n_a"))
            .with(column("n_b"))

        val text = Json.encodeToString(NodeTableSerializer(),table)

        assertEquals(
            """{"n_a":{"id":"n_a","type":"core.Column"},"n_b":{"id":"n_b","type":"core.Column"},""" +
                """"n_c":{"id":"n_c","type":"core.Column"}}""",
            text,
        )
        assertEquals(
            listOf("n_a", "n_b", "n_c"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
            "the table is not written in ascending id order",
        )

        assertEquals(
            "n_a",
            Json.parseToJsonElement(text).jsonObject.getValue("n_a").jsonObject
                .getValue("id").jsonPrimitive.content,
        )

        assertEquals(table, Json.decodeFromString(NodeTableSerializer(),text))
    }

    @Test
    fun `the body's id is the key, so a document that disagrees with itself loads by the body`() {
        // The key is derived from `Node.id` and this is what that means. §5.3 makes the id the
        // identity and the section that reports a wrong key is §17.1's, not this one, so a

        val text = """{"n_other":{"id":"n_a","type":"core.Column"}}"""

        val table = Json.decodeFromString(NodeTableSerializer(),text)

        assertEquals(1, table.size)
        assertEquals(NodeId("n_a"), table.ids().single())
        assertNull(table[NodeId("n_other")])
        assertEquals("""{"n_a":{"id":"n_a","type":"core.Column"}}""", Json.encodeToString(NodeTableSerializer(),table))
    }

    @Test
    fun `require names the id it could not find`() {
        val table = NodeTable.EMPTY.with(column("n_1"))

        val failure = assertFailsWith<IllegalStateException> { table.require(NodeId("n_absent")) }

        assertTrue(failure.message.orEmpty().contains("n_absent"), "unhelpful message: ${failure.message}")
        assertTrue(failure.message.orEmpty().contains("1 node"), "unhelpful message: ${failure.message}")

        assertEquals(NodeId("n_1"), table.require(NodeId("n_1")).id)
    }

    @Test
    fun `a malformed node id is refused at the id, and a malformed table is a serialization error`() {

        assertFailsWith<IllegalArgumentException> {
            Json.decodeFromString(NodeTableSerializer(),"""{"has space":{"id":"has space","type":"core.Column"}}""")
        }
        assertFailsWith<IllegalArgumentException> {
            Json.decodeFromString(NodeTableSerializer(),"""{"n_1":{"id":"n_1","type":"no dot"}}""")
        }

        assertFailsWith<SerializationException> {
            Json.decodeFromString(NodeTableSerializer(),"""{"n_1":"core.Column"}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString(NodeTableSerializer(),"""{"n_1":{"type":"core.Column"}}""")
        }

        assertFailsWith<SerializationException> {
            Json.decodeFromString(NodeTableSerializer(),"""{"n_1":{"id":"n_1","type":"core.Column","kind":"x"}}""")
        }
    }
}
