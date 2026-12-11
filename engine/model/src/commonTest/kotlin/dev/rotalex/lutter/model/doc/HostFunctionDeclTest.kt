package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
 * The `HostFunctionDecl` contract: escape hatch, declared on one line and transcribed
 * field for field.
 *
 * The test that matters is the negative one. `returns` is the only field in this package with
 * no default, and the reason is declaration rather than an oversight: a required
 * positional parameter is one a function that returns nothing has to *say* so, and a typo
 * cannot quietly become one — nothing downstream would notice a defaulted `null` until the
 * generated code failed to compile.
 *
 * The refusal below is a fact about the `Json` this file uses and not about the format.
 * kotlinx's default sets `explicitNulls = true` and requires the key to be present; the
 * engine's canonical `Json` omits it for a null and reads an absent nullable back, so a
 * document may leave the key out and be read as a unit function. `ExplicitNullsTest` in
 * `:engine:serialization` is the row that says so against the engine's own configuration.
 */
class HostFunctionDeclTest {

    @Test
    fun `a unit host function writes its null return`() {
        val decl = HostFunctionDecl(
            name = "submitOrder",
            params = emptyList(),
            returns = null,
        )

        val text = Json.encodeToString<HostFunctionDecl>(decl)

        assertEquals("""{"name":"submitOrder","params":[],"returns":null}""", text)
        assertEquals(decl, Json.decodeFromString<HostFunctionDecl>(text))
        assertEquals(
            listOf("name", "params", "returns"),
            Json.parseToJsonElement(text).jsonObject.keys.toList(),
        )
    }

    @Test
    fun `the default json refuses an omitted return`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<HostFunctionDecl>("""{"name":"submitOrder","params":[]}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<HostFunctionDecl>(
                """{"name":"submitOrder","params":[],"suspend":true}""",
            )
        }

        assertFailsWith<SerializationException> {
            Json.decodeFromString<HostFunctionDecl>("""{"params":[],"returns":null}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<HostFunctionDecl>("""{"name":"submitOrder","returns":null}""")
        }
    }

    @Test
    fun `suspend is the flag codegen reads and not the shape of the return`() {

        val suspending = HostFunctionDecl(
            name = "fetchProfile",
            params = listOf(ParamDecl(ParamName("userId"), TypeRef.Str)),
            returns = TypeRef.Object(TypeId("Profile")),
            suspend = true,
        )

        val text = Json.encodeToString<HostFunctionDecl>(suspending)

        assertEquals(
            """{"name":"fetchProfile","params":[{"name":"userId","type":{"type":"str"}}],""" +
                """"returns":{"type":"object","id":"Profile"},"suspend":true}""",
            text,
        )
        assertEquals(suspending, Json.decodeFromString<HostFunctionDecl>(text))

        val suspendingUnit = HostFunctionDecl("logEvent", emptyList(), null, suspend = true)

        assertEquals(
            """{"name":"logEvent","params":[],"returns":null,"suspend":true}""",
            Json.encodeToString<HostFunctionDecl>(suspendingUnit),
        )
        assertTrue(
            Json.decodeFromString<HostFunctionDecl>(
                """{"name":"logEvent","params":[],"returns":null,"suspend":true}""",
            ).suspend,
        )
    }

    @Test
    fun `a return type is a full type and an unknown tag is refused`() {

        val text = """{"name":"render","params":[],"returns":{"type":"map",""" +
            """"value":{"type":"str"}}}"""

        val decoded = Json.decodeFromString<HostFunctionDecl>(text)

        assertEquals(TypeRef.MapOf(TypeRef.Str), decoded.returns)
        assertEquals(text, Json.encodeToString<HostFunctionDecl>(decoded), "the round trip rewrote it")

        assertFailsWith<SerializationException> {
            Json.decodeFromString<HostFunctionDecl>(
                """{"name":"render","params":[],"returns":{"type":"future"}}""",
            )
        }

        assertNull(
            Json.decodeFromString<HostFunctionDecl>(
                """{"name":"render","params":[],"returns":null}""",
            ).returns,
        )
    }

    @Test
    fun `params keep their order and their declared types`() {

        val decl = HostFunctionDecl(
            name = "move",
            params = listOf(
                ParamDecl(ParamName("from"), TypeRef.Int32),
                ParamDecl(ParamName("to"), TypeRef.Int32, required = false),
            ),
            returns = TypeRef.Bool,
        )

        val text = Json.encodeToString<HostFunctionDecl>(decl)

        assertEquals(
            """{"name":"move","params":[{"name":"from","type":{"type":"i32"}},""" +
                """{"name":"to","type":{"type":"i32"},"required":false}],""" +
                """"returns":{"type":"bool"}}""",
            text,
        )
        assertEquals(listOf("from", "to"), Json.parseToJsonElement(text).paramNames())

        assertNotEquals(
            text,
            Json.encodeToString<HostFunctionDecl>(decl.copy(params = decl.params.reversed())),
            "reordering the params made no difference",
        )
    }

    /** The param names in this element, in the order the wire form puts them. */
    private fun JsonElement.paramNames(): List<String> =
        jsonObject.getValue("params").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
}
