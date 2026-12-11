package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.value.ColorArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `ColorSpec` contract: one colour role's light and dark pair,.
 *
 * The assertion that carries the most weight is the one about the *spelling*. A `ColorArgb` is
 * packed into an `Int`, and an ordinary `@Serializable` would write the packed integer —
 * `{"light":-10203410}` — which is unreadable in a document nobody can review. `#AARRGGBB` is
 * Serialization column, and it only reaches the wire because the serializer sits on the
 * properties. A reader who strips those two annotations sees every other test here fail at
 * once, which is the intended alarm.
 */
class ColorSpecTest {

    @Test
    fun `a colour is written as eight hex digits and not as a packed int`() {
        val spec = ColorSpec(light = ColorArgb.parse("#FF6200EE"))

        val text = Json.encodeToString<ColorSpec>(spec)

        assertEquals("""{"light":"#FF6200EE"}""", text)
        assertEquals(spec, Json.decodeFromString<ColorSpec>(text))
        assertEquals(
            "#FF6200EE",
            Json.parseToJsonElement(text).jsonObject.getValue("light").jsonPrimitive.content,
        )

        assertTrue(
            ColorArgb.parse("#FF6200EE").argb < 0,
            "an opaque colour packed as a positive Int",
        )
        assertFalse(
            ColorArgb.parse("#FF6200EE").argb.toString() in text,
            "the packed Int reached the wire alongside the hex",
        )
    }

    @Test
    fun `a role with no dark value omits it and a role with one writes it`() {

        val lightOnly = ColorSpec(light = ColorArgb.parse("#FF6200EE"))
        val pair = ColorSpec(
            light = ColorArgb.parse("#FF6200EE"),
            dark = ColorArgb.parse("#FFFFBB33"),
        )

        assertEquals("""{"light":"#FF6200EE"}""", Json.encodeToString<ColorSpec>(lightOnly))
        assertEquals(
            listOf("light"),
            Json.parseToJsonElement(Json.encodeToString<ColorSpec>(lightOnly)).jsonObject.keys.toList(),
        )
        assertEquals(
            """{"light":"#FF6200EE","dark":"#FFFFBB33"}""",
            Json.encodeToString<ColorSpec>(pair),
        )

        assertNull(Json.decodeFromString<ColorSpec>("""{"light":"#FF6200EE"}""").dark)
        assertNull(Json.decodeFromString<ColorSpec>("""{"light":"#FF6200EE","dark":null}""").dark)
        assertEquals(
            pair,
            Json.decodeFromString<ColorSpec>("""{"light":"#FF6200EE","dark":"#FFFFBB33"}"""),
        )
    }

    @Test
    fun `a hex string is read in any case and written in one`() {

        val lower = Json.decodeFromString<ColorSpec>("""{"light":"#ff6200ee"}""")

        assertEquals(ColorArgb.parse("#FF6200EE"), lower.light)
        assertEquals("""{"light":"#FF6200EE"}""", Json.encodeToString<ColorSpec>(lower))

        val mixed = """{"light":"#FF6200EE","dark":"#ffffbb33"}"""
        assertNotEquals(
            mixed,
            Json.encodeToString<ColorSpec>(Json.decodeFromString<ColorSpec>(mixed)),
            "a mixed-case fragment came back unchanged",
        )
        assertEquals(
            """{"light":"#FF6200EE","dark":"#FFFFBB33"}""",
            Json.encodeToString<ColorSpec>(Json.decodeFromString<ColorSpec>(mixed)),
        )

        val canonical = """{"light":"#FF6200EE","dark":"#FFFFBB33"}"""
        assertEquals(
            canonical,
            Json.encodeToString<ColorSpec>(Json.decodeFromString<ColorSpec>(canonical)),
            "the canonical spelling did not round trip byte for byte",
        )
    }

    @Test
    fun `a malformed colour is refused by the parser it belongs to`() {

        for (text in listOf("6200EE", "#ZZ0033", "#FF6200EEA", "red")) {
            assertFailsWith<IllegalArgumentException>("'$text' was accepted") {
                Json.decodeFromString<ColorSpec>("""{"light":"$text"}""")
            }
        }
        assertFailsWith<IllegalArgumentException> {
            Json.decodeFromString<ColorSpec>("""{"light":"#FF6200EE","dark":"#ZZ0033"}""")
        }

        assertFailsWith<SerializationException> {
            Json.decodeFromString<ColorSpec>("""{"dark":"#FF6200EE"}""")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<ColorSpec>("""{"light":"#FF6200EE","alpha":128}""")
        }
    }

    @Test
    fun `a spec is a value, so a document diff can tell two apart`() {

        val a = ColorSpec(ColorArgb.rgb(0x62, 0x00, 0xEE), ColorArgb.rgb(0xBB, 0x33, 0x11))
        val b = ColorSpec(ColorArgb.rgb(0x62, 0x00, 0xEE), ColorArgb.rgb(0xBB, 0x33, 0x22))

        assertEquals(a, a.copy())
        assertEquals(a.hashCode(), a.copy().hashCode())
        assertNotEquals(a, b, "two specs with different dark values compared equal")
        assertNotEquals(
            Json.encodeToString<ColorSpec>(a),
            Json.encodeToString<ColorSpec>(b),
            "two different specs produced the same bytes",
        )

        val transparent = ColorSpec(ColorArgb(0x00FF6200))

        assertEquals("""{"light":"#00FF6200"}""", Json.encodeToString<ColorSpec>(transparent))
    }
}
