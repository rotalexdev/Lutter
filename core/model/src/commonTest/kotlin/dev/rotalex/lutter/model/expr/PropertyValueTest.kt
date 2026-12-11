package dev.rotalex.lutter.model.expr

import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `PropertyValue` contract: two arms, the currency every property map in the document is
 * denominated in.
 *
 * The tests are grouped by the promise each one defends:
 *
 * * **The tag is the wire form**, and both arms carry one. `Node.props`,
 * `ModifierEntry.args` and `ActionStep.args` are all this shape, so a tag that
 * moved would move in three places at once.
 * * **A computed property carries a real expression**, and the numbers inside it keep D1's
 * canonical spelling — the wrapper is where an expression stops being syntax and starts
 * being a document.
 * * **Decoding consults nothing** (D4), one level deeper than `ValueTest` goes.
 * * **Two arms, and no third.** A property is a constant or a computation, and the invalid
 * third state — both or neither — is not representable.
 */
class PropertyValueTest {
    /** A property value and the tag it must write. */
    private data class Case(val property: PropertyValue, val tag: String)
    /** two arms, each with the tag it must write. */
    private val cases: List<Case> = listOf(
        Case(PropertyValue.Const(Value.Dp(16.5f)), "const"),
        Case(
            PropertyValue.Computed(
                Expr.Binary(
                    op = BinaryOp.Add,
                    left = Expr.Ref(RefTarget.State(StateId("s_count"))),
                    right = Expr.Const(Value.Int32(1)),
                ),
            ),
            "expr",
        ),
    )
    @Test
    fun `the union has two arms and no two share a tag`() {

        assertEquals(2, cases.size, "the list of arms is not §5.4's")
        val tags = cases.map { it.tag }
        assertEquals(tags.size, tags.toSet().size, "two arms share a tag: $tags")
    }
    @Test
    fun `both arms round trip through json and come back equal`() {
        for (case in cases) {
            val text = Json.encodeToString<PropertyValue>(case.property)
            assertEquals(
                case.property,
                Json.decodeFromString<PropertyValue>(text),
                "lost '${case.tag}' via '$text'",
            )
        }
    }
    @Test
    fun `the serial name is the wire form and not the class name`() {
        for (case in cases) {
            val text = Json.encodeToString<PropertyValue>(case.property)

            assertEquals(case.tag, discriminatorOf(text), "wrong discriminator in '$text'")

            assertNotEquals(
                case.property::class.simpleName,
                case.tag,
                "'${case.property::class.simpleName}' is writing itself as the tag",
            )
        }
    }
    @Test
    fun `a constant property is the value with a tag around it`() {

        assertEquals(
            """{"type":"dp","v":16.5}""",
            Json.encodeToString<Value>(Value.Dp(16.5f)),
        )
        assertEquals(
            "{\"type\":\"const\",\"value\":{\"type\":\"dp\",\"v\":16.5}}",
            Json.encodeToString<PropertyValue>(PropertyValue.Const(Value.Dp(16.5f))),
        )
    }
    @Test
    fun `a computed property carries the expression and not a string of it`() {

        val expression = Expr.If(
            cond = Expr.Member(Expr.Ref(RefTarget.Param(ParamName("user"))), "isAdmin", safe = true),
            then = Expr.Const(Value.Str("admin")),
            otherwise = Expr.Const(Value.Str("user")),
        )
        val text = Json.encodeToString<PropertyValue>(PropertyValue.Computed(expression))
        val decoded = assertIs<PropertyValue.Computed>(Json.decodeFromString<PropertyValue>(text))
        assertEquals(expression, decoded.expr, "the expression came back as something else")
        assertTrue(
            "\"type\":\"if\"" in text,
            "the nested expression lost its own discriminator",
        )
    }
    @Test
    fun `a document round trips through value to property value to expr`() {

        val document: PropertyValue = PropertyValue.Computed(
            Expr.Template(
                listOf(
                    Expr.Const(Value.Str("greeting: ")),
                    Expr.Binary(
                        op = BinaryOp.Mul,
                        left = Expr.Const(Value.Dp(2.5f)),
                        right = Expr.Ref(RefTarget.State(StateId("s_scale"))),
                    ),
                ),
            ),
        )
        val text = Json.encodeToString<PropertyValue>(document)
        val decoded = Json.decodeFromString<PropertyValue>(text)
        assertEquals(document, decoded, "the chain did not close: '$text'")

        assertEquals(text, Json.encodeToString<PropertyValue>(decoded))

        assertTrue("\"v\":2.5" in text, "the dp lost its canonical spelling: '$text'")
    }
    @Test
    fun `a computed property decodes without knowing which component owns it`() {

        val text = "{\"type\":\"expr\",\"expr\":{\"type\":\"template\",\"parts\":[" +
            "{\"type\":\"const\",\"value\":{\"type\":\"str\",\"v\":\"Hi \"}}," +
            "{\"type\":\"member\",\"receiver\":{\"type\":\"ref\"," +
            "\"target\":{\"type\":\"param\",\"name\":\"user\"}},\"name\":\"displayName\"}," +
            "{\"type\":\"call\",\"function\":\"vendor.redact\"," +
            "\"args\":[{\"type\":\"ref\",\"target\":{\"type\":\"state\",\"id\":\"s_secret\"}}]}" +
            "]}}"
        assertEquals("expr", discriminatorOf(text), "the wrapper lost its own tag")
        val computed = assertIs<PropertyValue.Computed>(Json.decodeFromString<PropertyValue>(text))
        val template = assertIs<Expr.Template>(computed.expr)
        assertEquals(3, template.parts.size, "a part was lost: ${template.parts}")

        assertEquals(
            Json.parseToJsonElement(text),
            Json.parseToJsonElement(Json.encodeToString<PropertyValue>(computed)),
            "the round trip rewrote the document",
        )
    }
    @Test
    fun `a tag the union does not have is refused`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<PropertyValue>("""{"type":"value","v":1}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<PropertyValue>("""{"type":"bind","expr":"s_count"}""")
        }
    }
    /**
 * The discriminator, read out of encoded JSON rather than off the annotation.
 *
 * Parsing the text back is the point: reading the tag off the serializer descriptor would
 * be reading the same declaration the test is supposed to be checking.
 *
 * Every caller encodes through the sealed base — `encodeToString<PropertyValue>(…)` — and
 * that is not decoration. `encodeToString` infers its type argument from the value, so a
 * concrete subtype resolves that subtype's own serializer, and a concrete serializer
 * writes no discriminator at all: `encodeToString(PropertyValue.Const(…))` produces
 * `{"value":…}` and this helper throws on it.
 */
    private fun discriminatorOf(text: String): String =
        Json.parseToJsonElement(text).jsonObject.getValue("type").jsonPrimitive.content
}