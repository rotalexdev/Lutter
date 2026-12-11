package dev.rotalex.lutter.model.ids

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/**
 * The identifier contract: what is accepted, what is rejected, and what an id looks like
 * once it is in a log or in a document.
 */
class IdsTest {

    @Test
    fun `a simple id accepts letters digits and underscore`() {
        val accepted = listOf(
            "n_1",
            "p_home",
            "A",
            "_leading",
            "trailing_",
            "0",
            "a".repeat(IdSyntax.MAX_LENGTH),
        )

        for (value in accepted) {
            NodeId(value)
            PageId(value)
            PropertyKey(value)
        }
    }

    @Test
    fun `a simple id rejects anything else`() {
        val rejected = listOf(
            "",
            "a".repeat(IdSyntax.MAX_LENGTH + 1),
            "has space",
            "has.dot",
            "has-dash",
            "emoji-\u2764",
            "quote\"",
            "\n",
        )

        for (value in rejected) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                NodeId(value)
            }
        }
    }

    @Test
    fun `a namespaced id needs at least two dot separated segments`() {
        val accepted = listOf(
            "core.Column",
            "m3.Text",
            "layout.padding",
            "nav.navigate",
            "list.isNotEmpty",
            "lutter.material3",
            "a.b.c",
        )

        for (value in accepted) {
            ComponentType(value)
            ModifierType(value)
            ActionId(value)
            FunctionId(value)
            PluginId(value)
        }
    }

    @Test
    fun `a namespaced id rejects a bare segment and an empty one`() {
        val overBound = (1..30).joinToString(".") { "segment$it" }

        val rejected = listOf(
            "Column",
            "core.",
            ".Column",
            "core..Column",
            "core.Column.",
            overBound,
            "core.Column Extra",
            "core.Column-Extra",
        )

        for (value in rejected) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                ComponentType(value)
            }
        }
    }

    @Test
    fun `the same string is not both a simple and a namespaced id`() {

        assertFailsWith<IllegalArgumentException> { NodeId("core.Column") }
        assertFailsWith<IllegalArgumentException> { ComponentType("Column") }
    }

    @Test
    fun `an id prints as its own value`() {

        assertEquals("n_1", NodeId("n_1").toString())
        assertEquals("core.Column", ComponentType("core.Column").toString())
        assertEquals("p_home", PageId("p_home").toString())
    }

    @Test
    fun `an id round trips as a bare json string`() {

        val encoded = Json.encodeToString(NodeId.serializer(), NodeId("n_1"))
        assertEquals("\"n_1\"", encoded)
        assertEquals(NodeId("n_1"), Json.decodeFromString(NodeId.serializer(), encoded))
    }

    @Test
    fun `a namespaced id round trips as a bare json string`() {
        val encoded = Json.encodeToString(ComponentType.serializer(), ComponentType("m3.Text"))
        assertEquals("\"m3.Text\"", encoded)
        assertEquals(
            ComponentType("m3.Text"),
            Json.decodeFromString(ComponentType.serializer(), encoded),
        )
    }

    @Test
    fun `decoding validates the syntax`() {

        assertFailsWith<IllegalArgumentException> {
            Json.decodeFromString(NodeId.serializer(), "\"has space\"")
        }
    }

    @Test
    fun `the sequential generator counts`() {
        val generator = SequentialIdGenerator()

        assertEquals("n_1", generator.nextNodeId().toString())
        assertEquals("n_2", generator.nextNodeId().toString())
        assertEquals("n_3", generator.nextNodeId().toString())
    }

    @Test
    fun `the sequential generator honours its prefix`() {
        val generator = SequentialIdGenerator(prefix = "node_")

        assertEquals("node_1", generator.nextNodeId().toString())
        assertEquals(NodeId("node_2"), generator.peek())
    }

    @Test
    fun `the random generator produces ids this model accepts`() {
        val generator = RandomIdGenerator()

        val alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        repeat(200) {
            val id = generator.nextNodeId()

            assertEquals(11, id.value.length, "expected 'n' plus ten characters, got '$id'")

            assertEquals('n', id.value.first(), "expected the 'n' prefix, got '$id'")

            assertTrue(
                id.value.drop(1).all { it in alphabet },
                "unexpected character in '$id'",
            )
        }
    }

    @Test
    fun `the random generator does not use the four ambiguous characters`() {

        val generator = RandomIdGenerator()
        val seen = buildSet { repeat(500) { add(generator.nextNodeId().value) } }

        val ambiguous = setOf('I', 'L', 'O', 'U')
        assertTrue(
            seen.none { id -> id.any { it in ambiguous } },
            "an ambiguous character appeared in $seen",
        )
    }
}
