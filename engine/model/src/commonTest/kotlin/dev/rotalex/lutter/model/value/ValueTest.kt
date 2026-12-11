package dev.rotalex.lutter.model.value

import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `Value` contract: eighteen variants that all have to survive a document, a rename, a
 * JDK upgrade and a reader that has never heard of what the document names.
 *
 * The tests are grouped by the promise each one defends:
 *
 * * **The tag is the wire form.** A rename must not be able to change what a document says.
 * * **Numbers have one spelling** (D1), including the widening artifact that a naive JSON
 * encoder would put in a document.
 * * **Decoding consults nothing** (D4), which is the property the whole format is built for.
 * * **A colour is eight hex digits** and its channels cannot be out of range.
 * * **A kind accepts its own value and refuses the other seventeen.**
 */
class ValueTest {

    /** A value and the tag it must write. */
    private data class Case(val value: Value, val tag: String)

    /**
 * All eighteen of variants, each with the tag it must write.
 *
 * One list carrying both, because a list of values and a separate list of tags would
 * drift: a variant added to one and not the other still compiles, still passes the round
 * trip, and is quietly untested for its tag.
 */
    private val cases: List<Case> = listOf(
        Case(Value.Null, "null"),
        Case(Value.Bool(true), "bool"),
        Case(Value.Int32(42), "i32"),
        Case(Value.Int64(-9_000_000_000L), "i64"),
        Case(Value.Float32(1.5f), "f32"),
        Case(Value.Float64(0.1), "f64"),
        Case(Value.Str("hello"), "str"),
        Case(Value.Color(ColorArgb.parse("#FF6200EE")), "color"),
        Case(Value.Dp(16.5f), "dp"),
        Case(Value.Sp(14f), "sp"),
        Case(Value.Enum("Start"), "enum"),
        Case(Value.Url("https://example.com/a"), "url"),
        Case(Value.Ref(RefKind.DataModel, "user"), "ref"),
        Case(Value.Icon("material", "Home"), "icon"),
        Case(Value.Token(TokenKind.Typography, "md.typography.headlineMedium"), "token"),
        Case(Value.ListOf(listOf(Value.Dp(8f), Value.Str("gap"))), "list"),
        Case(
            Value.MapOf(
                value = Value.Str("px"),
                entries = mapOf(
                    PropertyKey("sm") to Value.Dp(4f),
                    PropertyKey("lg") to Value.Dp(8f),
                ),
            ),
            "map",
        ),
        Case(Value.Obj(TypeId("Thing"), mapOf(PropertyKey("label") to Value.Str("hi"))), "obj"),
    )

    @Test
    fun `the union has eighteen variants and no two share a tag`() {

        assertEquals(18, cases.size, "the list of variants is not the union's")

        val tags = cases.map { it.tag }
        assertEquals(tags.size, tags.toSet().size, "two variants share a tag: $tags")
    }

    @Test
    fun `every variant round trips through json and comes back equal`() {
        for (case in cases) {
            val text = Json.encodeToString(case.value)
            assertEquals(
                case.value,
                Json.decodeFromString<Value>(text),
                "lost '${case.tag}' via '$text'",
            )
        }
    }

    @Test
    fun `the serial name is the wire form and not the class name`() {
        for (case in cases) {
            val text = Json.encodeToString(case.value)

            assertEquals(case.tag, discriminatorOf(text), "wrong discriminator in '$text'")

            assertNotEquals(
                case.value::class.simpleName,
                case.tag,
                "'${case.value::class.simpleName}' is writing itself as the tag",
            )
        }
    }

    @Test
    fun `a dp is written as a canonical number`() {

        assertEquals("""{"type":"dp","v":16.5}""", Json.encodeToString<Value>(Value.Dp(16.5f)))
    }

    @Test
    fun `a float is never written as a widened double`() {

        assertEquals("""{"type":"dp","v":0.1}""", Json.encodeToString<Value>(Value.Dp(0.1f)))
        assertEquals("""{"type":"f32","v":0.1}""", Json.encodeToString<Value>(Value.Float32(0.1f)))
        assertEquals("""{"type":"f64","v":0.1}""", Json.encodeToString<Value>(Value.Float64(0.1)))
        assertEquals("""{"type":"sp","v":14}""", Json.encodeToString<Value>(Value.Sp(14f)))

        assertEquals("""{"type":"f32","v":100000000}""", Json.encodeToString<Value>(Value.Float32(1.0e8f)))

        assertEquals("""{"type":"dp","v":16}""", Json.encodeToString<Value>(Value.Dp(16.0f)))
    }

    @Test
    fun `decoding canonicalizes the number it is given`() {

        val decoded = Json.decodeFromString<Value>("""{"type":"dp","v":0.123456}""")

        assertEquals(Value.Dp(0.1235f), decoded)
        assertEquals("""{"type":"dp","v":0.1235}""", Json.encodeToString(decoded))
    }

    @Test
    fun `a value decodes with nothing but the json text`() {

        val text = """
            [
              {"type":"obj","typeId":"mysteryThing","fields":{"label":{"type":"str","v":"hi"}}},
              {"type":"ref","kind":"page","id":"p_added_later"},
              {"type":"enum","entry":"AnEntryNoSpecDeclares"},
              {"type":"icon","set":"aSetNobodyRegistered","name":"SomethingNew"},
              {"type":"token","kind":"typography","name":"brand.accent"}
            ]
        """.trimIndent()

        val decoded = Json.decodeFromString<List<Value>>(text)

        assertEquals(5, decoded.size, "lost a value: $decoded")

        assertEquals(
            Value.Obj(
                TypeId("mysteryThing"),
                mapOf(PropertyKey("label") to Value.Str("hi")),
            ),
            decoded[0],
        )
        assertEquals(Value.Ref(RefKind.Page, "p_added_later"), decoded[1])
        assertEquals(Value.Enum("AnEntryNoSpecDeclares"), decoded[2])
        assertEquals(Value.Icon("aSetNobodyRegistered", "SomethingNew"), decoded[3])
        assertEquals(Value.Token(TokenKind.Typography, "brand.accent"), decoded[4])

        assertEquals(
            Json.parseToJsonElement(text),
            Json.parseToJsonElement(Json.encodeToString(decoded)),
            "the round trip rewrote the document",
        )
    }

    @Test
    fun `a value decodes with no document around it`() {

        val decoded = Json.decodeFromString<Value>(
            """{"type":"enum","entry":"AnEntryNoSpecDeclares"}""",
        )

        assertEquals(Value.Enum("AnEntryNoSpecDeclares"), decoded)
    }

    @Test
    fun `a tag the union does not have is refused`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<Value>("""{"type":"date","v":"2026-01-01"}""")
        }
    }

    @Test
    fun `a channel out of range is refused`() {

        for (outOfRange in listOf(-1, 256, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertFailsWith<IllegalArgumentException>("alpha=$outOfRange was accepted") {
                ColorArgb.of(outOfRange, 0, 0, 0)
            }
            assertFailsWith<IllegalArgumentException>("red=$outOfRange was accepted") {
                ColorArgb.of(0, outOfRange, 0, 0)
            }
            assertFailsWith<IllegalArgumentException>("green=$outOfRange was accepted") {
                ColorArgb.of(0, 0, outOfRange, 0)
            }
            assertFailsWith<IllegalArgumentException>("blue=$outOfRange was accepted") {
                ColorArgb.of(0, 0, 0, outOfRange)
            }
        }

        val failure = assertFailsWith<IllegalArgumentException> { ColorArgb.rgb(0, 0, 300) }
        assertTrue("blue" in failure.message.orEmpty(), "unhelpful message: ${failure.message}")
    }

    @Test
    fun `the four channels are read back out of the packed value`() {
        val color = ColorArgb.of(0x80, 0x11, 0x22, 0x33)

        assertEquals(0x80, color.alpha)
        assertEquals(0x11, color.red)
        assertEquals(0x22, color.green)
        assertEquals(0x33, color.blue)

        assertTrue(
            ColorArgb.parse("#FF6200EE").argb < 0,
            "an opaque colour packed as a positive Int",
        )
        assertEquals(ColorArgb.of(255, 0x62, 0x00, 0xEE), ColorArgb.parse("#FF6200EE"))
    }

    @Test
    fun `a colour round trips as eight hex digits`() {

        assertEquals("#FF6200EE", ColorArgb.parse("#FF6200EE").toHexString())
        assertEquals("#00000000", ColorArgb.of(0, 0, 0, 0).toHexString())
        assertEquals("#0000000F", ColorArgb.of(0, 0, 0, 15).toHexString())
        assertEquals("#FFFFFFFF", ColorArgb.of(255, 255, 255, 255).toHexString())

        assertEquals(ColorArgb.parse("#FF6200EE"), ColorArgb.parse("#ff6200ee"))
        assertEquals("#FF6200EE", ColorArgb.parse("#ff6200ee").toHexString())

        assertEquals("#FF6200EE", ColorArgb.parse("#FF6200EE").toString())
    }

    @Test
    fun `anything that is not a colour is refused`() {

        for (text in listOf(
            "",
            "FF6200EE",
            "#",
            "#FF6200EEA",
            "#FF6200E",
            "#FF6200EG",
            "0xFF6200EE",
            "red",
        )) {
            assertFailsWith<IllegalArgumentException>("'$text' was accepted") {
                ColorArgb.parse(text)
            }
        }
    }

    @Test
    fun `a colour is judged on its digit count and nothing else`() {

        assertEquals("#FFF6200E", ColorArgb.parse("#FFF6200E").toHexString())
    }

    @Test
    fun `a colour is written as a string and not as a packed integer`() {

        assertEquals(
            """{"type":"color","argb":"#FF6200EE"}""",
            Json.encodeToString<Value>(Value.Color(ColorArgb.parse("#FF6200EE"))),
        )
        assertEquals(
            Value.Color(ColorArgb.parse("#FF6200EE")),
            Json.decodeFromString<Value>("""{"type":"color","argb":"#FF6200EE"}"""),
        )

        assertEquals(
            """{"type":"color","argb":"#FF6200EE"}""",
            Json.encodeToString<Value>(Value.Color(ColorArgb.parse("#ff6200ee"))),
        )
    }

    /**
 * A kind and one value of the eighteen that belongs to it.
 *
 * The type is stated rather than left to inference because the eleven pairs have
 * eleven different types, and a `listOf` over them infers a least upper bound that a
 * star projection makes hard to predict.
 */
    private val kinds: List<Pair<ValueKind<*>, Value>> = listOf(
        BoolValueKind to Value.Bool(true),
        Int32ValueKind to Value.Int32(1),
        Int64ValueKind to Value.Int64(1L),
        Float32ValueKind to Value.Float32(1.5f),
        Float64ValueKind to Value.Float64(1.5),
        StringValueKind to Value.Str("a"),
        UrlValueKind to Value.Url("https://example.com"),
        ColorValueKind to Value.Color(ColorArgb.parse("#FF6200EE")),
        DpValueKind to Value.Dp(16.5f),
        SpValueKind to Value.Sp(14f),
        EnumEntryValueKind(TypeRef.Enum(TypeId("Alignment"))) to Value.Enum("Start"),
    )

    @Test
    fun `a kind accepts its own value and refuses the other seventeen`() {

        for ((kind, own) in kinds) {
            for (value in cases.map { it.value }) {

                assertEquals(
                    value::class == own::class,
                    kind.accepts(value),
                    "${kind.type.serialTag} on ${value::class.simpleName}",
                )
            }
        }
    }

    @Test
    fun `a kind answers with the payload of its own value`() {
        assertEquals(true, BoolValueKind.decode(Value.Bool(true)))
        assertEquals(42, Int32ValueKind.decode(Value.Int32(42)))
        assertEquals(42L, Int64ValueKind.decode(Value.Int64(42L)))
        assertEquals(1.5f, Float32ValueKind.decode(Value.Float32(1.5f)))
        assertEquals(1.5, Float64ValueKind.decode(Value.Float64(1.5)))
        assertEquals("hello", StringValueKind.decode(Value.Str("hello")))
        assertEquals("https://example.com", UrlValueKind.decode(Value.Url("https://example.com")))
        assertEquals(
            ColorArgb.parse("#FF6200EE"),
            ColorValueKind.decode(Value.Color(ColorArgb.parse("#FF6200EE"))),
        )

        assertEquals(16.5f, DpValueKind.decode(Value.Dp(16.5f)))
        assertEquals(14f, SpValueKind.decode(Value.Sp(14f)))
        assertEquals(TypeRef.Dp, DpValueKind.type)

        assertEquals(
            "Start",
            EnumEntryValueKind(TypeRef.Enum(TypeId("Alignment"))).decode(Value.Enum("Start")),
        )
    }

    @Test
    fun `a kind refuses a value of another type`() {

        assertFailsWith<IllegalArgumentException> { DpValueKind.decode(Value.Sp(14f)) }
        assertFailsWith<IllegalArgumentException> { DpValueKind.decode(Value.Str("14")) }
        assertFailsWith<IllegalArgumentException> { DpValueKind.decode(Value.Null) }
        assertFailsWith<IllegalArgumentException> { StringValueKind.decode(Value.Url("x")) }
        assertFailsWith<IllegalArgumentException> {
            EnumEntryValueKind(TypeRef.Enum(TypeId("Alignment"))).decode(Value.Str("Start"))
        }

        val failure = assertFailsWith<IllegalArgumentException> {
            DpValueKind.decode(Value.Sp(14f))
        }
        assertTrue("dp" in failure.message.orEmpty(), "unhelpful message: ${failure.message}")
    }

    @Test
    fun `a value no kind claims is refused by all of them`() {

        val unclaimed = listOf(
            Value.Null,
            Value.Ref(RefKind.Page, "p_home"),
            Value.Icon("material", "Home"),
            Value.Token(TokenKind.Color, "md.color.primary"),
            Value.ListOf(listOf(Value.Dp(8f))),
            Value.Obj(TypeId("Thing"), mapOf(PropertyKey("label") to Value.Str("hi"))),
        )

        for ((kind, _) in kinds) {
            for (value in unclaimed) {
                assertFalse(
                    kind.accepts(value),
                    "${kind.type.serialTag} claimed ${value::class.simpleName}",
                )
            }
        }
    }

    /**
 * The discriminator, read out of encoded JSON rather than off the annotation.
 *
 * Parsing the text back is the point. Reading the tag from the serializer descriptor would
 * be the test agreeing with itself.
 */
    private fun discriminatorOf(text: String): String =
        Json.parseToJsonElement(text).jsonObject.getValue("type").jsonPrimitive.content
}
