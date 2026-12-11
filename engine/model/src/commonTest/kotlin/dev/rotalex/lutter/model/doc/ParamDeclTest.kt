package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * The `ParamDecl` contract: a typed input, and the three fields names for it.
 *
 * Two things are worth pinning beyond a round trip, and both are the reason this record can
 * be built at all. never declares the type, so its shape was read off one sentence —
 * *"provided args match the target's `ParamDecl`s (name, type, required)"* — and a shape
 * reconstructed from prose is worth asserting field by field rather than only in aggregate.
 */
class ParamDeclTest {

    @Test
    fun `a required param is the three fields and nothing else`() {

        val param = ParamDecl(ParamName("userId"), TypeRef.Str)

        val text = Json.encodeToString<ParamDecl>(param)

        assertEquals("""{"name":"userId","type":{"type":"str"}}""", text)
        assertEquals(param, Json.decodeFromString<ParamDecl>(text))
        assertEquals(
            listOf("name", "type"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
            "a field moved on the wire, or a default leaked out",
        )
    }

    @Test
    fun `an optional param says so and the flag is not a fact about the type`() {

        val optional = ParamDecl(ParamName("page"), TypeRef.Int32, required = false)

        val text = Json.encodeToString<ParamDecl>(optional)

        assertEquals("""{"name":"page","type":{"type":"i32"},"required":false}""", text)
        assertEquals(optional, Json.decodeFromString<ParamDecl>(text))

        assertEquals(
            ParamDecl(ParamName("page"), TypeRef.Int32),
            Json.decodeFromString<ParamDecl>(
                """{"name":"page","type":{"type":"i32"},"required":true}""",
            ),
        )
    }

    @Test
    fun `the declared type is a full type and decodes without a schema`() {

        val param = ParamDecl(ParamName("user"), TypeRef.Object(TypeId("User")))

        val text = Json.encodeToString<ParamDecl>(param)

        assertEquals(
            """{"name":"user","type":{"type":"object","id":"User"}}""",
            text,
        )
        assertEquals(param, Json.decodeFromString<ParamDecl>(text))

        val optional = ParamDecl(
            ParamName("query"),
            TypeRef.Nullable(TypeRef.ListOf(TypeRef.Str)),
        )
        assertEquals(
            """{"name":"query","type":{"type":"nullable","inner":{"type":"list",""" +
                """"element":{"type":"str"}}}}""",
            Json.encodeToString<ParamDecl>(optional),
        )
    }

    @Test
    fun `both halves are required and both validate themselves`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<ParamDecl>("""{"type":{"type":"str"}}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<ParamDecl>("""{"name":"userId"}""")
        }

        assertFailsWith<IllegalArgumentException> { ParamName("has space") }
        assertFailsWith<IllegalArgumentException> { ParamName("has.dot") }

        assertFailsWith<SerializationException> {
            Json.decodeFromString<ParamDecl>("""{"name":"userId","type":{"type":"money"}}""")
        }
    }

    @Test
    fun `a param is a value, so a document diff can tell two apart`() {

        val one = ParamDecl(ParamName("userId"), TypeRef.Str)
        val other = ParamDecl(ParamName("userId"), TypeRef.Int32)

        assertEquals(one, one.copy())
        assertEquals(one.hashCode(), one.copy().hashCode())
        assertNotEquals(one, other, "two params with different types compared equal")
        assertNotEquals(
            Json.encodeToString<ParamDecl>(one),
            Json.encodeToString<ParamDecl>(other),
            "two different params produced the same bytes",
        )
    }
}
