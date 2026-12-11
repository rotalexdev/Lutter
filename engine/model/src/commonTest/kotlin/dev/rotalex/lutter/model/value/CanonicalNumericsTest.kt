package dev.rotalex.lutter.model.value

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/**
 * The canonical number contract.
 *
 * Three things are being defended here, and they are separable, so they are tested
 * separately:
 *
 * * **One spelling per value.** Rounding to four fractional digits, and trimming the
 * fractional part to its last non-zero digit, so `16.0` is `16` and there is no second
 * way to write a number.
 * * **No `toString`.** The text comes out of a scaled `Long`, so a `Float` widens into a
 * `Double` without its binary noise ever reaching the document. The tests that matter
 * here are the ones that put a value next to what `toString` would have said about it.
 * * **Refusal over approximation.** NaN, the infinities, and magnitudes past
 * [MAX_CANONICAL_MAGNITUDE] are errors rather than something spelled approximately.
 *
 * Every expected value in this file was derived from the algorithm and then checked against
 * an independent IEEE-754 model rather than against a run of this code, so a wrong
 * expectation here means the algorithm changed and not that the arithmetic was retyped.
 */
class CanonicalNumericsTest {

    @Test
    fun `a value with at most four fractional digits is unchanged`() {

        val unchanged = listOf(
            16.5,
            0.1234,
            -0.4,
            1234.5678,
            0.0625,
            100.0,
            -0.0001,
        )

        for (value in unchanged) {
            assertEquals(value, canonicalize(value), "expected '$value' to be unchanged")
        }

        for (value in listOf(16.5f, 0.1234f, -0.4f, 0.0625f, 100.0f)) {
            assertEquals(value, canonicalize(value), "expected '$value' to be unchanged")
        }
    }

    @Test
    fun `a fifth fractional digit rounds to the nearest`() {
        assertEquals(0.1235, canonicalize(0.123456))
        assertEquals(0.1234, canonicalize(0.12344))
        assertEquals(-0.1235, canonicalize(-0.123456))
        assertEquals(10.0, canonicalize(9.99995))
        assertEquals(2.0, canonicalize(1.99995))

        assertEquals(1.2346f, canonicalize(1.23456789f))
    }

    @Test
    fun `a value exactly half way rounds away from zero`() {

        assertEquals(0.0313, canonicalize(0.03125))
        assertEquals(-0.0313, canonicalize(-0.03125))
        assertEquals(0.0001, canonicalize(0.00005))
        assertEquals(0.0313f, canonicalize(0.03125f))
    }

    @Test
    fun `a value that rounds to zero loses its sign`() {

        assertEquals(0.0, canonicalize(-2.7e-25))
        assertEquals(0.0, canonicalize(-0.0))
        assertEquals(0.0f, canonicalize(-0.0f))

        assertEquals("0", canonicalText(-2.7e-25))
        assertEquals("0", canonicalText(-0.0))
        assertEquals("0", canonicalText(0.0))

        assertEquals("-0.0001", canonicalText(-0.0001))
    }

    @Test
    fun `canonicalization is idempotent`() {

        val doubles = listOf(
            0.0, -0.0, 1.0, -1.0, 16.5, -16.5, 0.1, 0.123456, 0.03125, 0.0625,
            0.0001, 1234.5678, 839.0, 1024.0, -1024.0, 1.0e8, -1.0e8, 1.0e11,
            MAX_CANONICAL_MAGNITUDE, 99999.99999, 0.00005, 9.99995, 511.99995,
        )

        for (value in doubles) {
            val once = canonicalize(value)
            assertEquals(once, canonicalize(once), "not idempotent for '$value'")
        }

        val floats = listOf(
            0.0f, -0.0f, 1.0f, -1.0f, 16.5f, 0.1f, 0.123456f, 0.03125f, 0.1234f,
            -0.4f, 1.23456789f, 839.0f, 839.00006103515625f, 1024.0f, 2048.5f,
            1.0e8f, 99999.99f, 511.99995f,
        )

        for (value in floats) {
            val once = canonicalize(value)
            assertEquals(once, canonicalize(once), "not idempotent for '$value'")
        }
    }

    @Test
    fun `a caller-chosen width keeps the trailing zeros`() {

        assertEquals("1.20", fixedDecimalText(1.2, 2))
        assertEquals("1.23", fixedDecimalText(1.234, 2))
        assertEquals("2.000", fixedDecimalText(2.0, 3))
        assertEquals("16.5000", fixedDecimalText(16.5, 4))
        assertEquals("17", fixedDecimalText(16.5, 0))
    }

    @Test
    fun `a width the scale cannot hold is clamped rather than refused`() {

        assertEquals(fixedDecimalText(1.5, 9), fixedDecimalText(1.5, 40))
        assertEquals("2", fixedDecimalText(1.5, -3))
        assertEquals("1.200000000", fixedDecimalText(1.2, 9))
    }

    @Test
    fun `a fixed width rounds half away from zero and asks the sign of the integer`() {
        assertEquals("2", fixedDecimalText(1.5, 0))
        assertEquals("-2", fixedDecimalText(-1.5, 0))
        assertEquals("-1.3", fixedDecimalText(-1.25, 1))
        assertEquals("1.3", fixedDecimalText(1.25, 1))

        assertEquals("0.00", fixedDecimalText(-0.001, 2))
        assertEquals("0", fixedDecimalText(-0.001, 0))
    }

    @Test
    fun `a value no scaled integer can hold saturates instead of overflowing`() {

        assertEquals("92233720368547758.07", fixedDecimalText(1e308, 2))
    }

    @Test
    fun `a non finite value is spelled by hand`() {

        assertEquals("NaN", fixedDecimalText(Double.NaN, 2))
        assertEquals("Infinity", fixedDecimalText(Double.POSITIVE_INFINITY, 2))
        assertEquals("-Infinity", fixedDecimalText(Double.NEGATIVE_INFINITY, 2))
    }

    @Test
    fun `no exponent ever reaches the text, which is what toString would have written`() {
        assertEquals("0.0000", fixedDecimalText(1.0e-5, 4))
        assertEquals("100000000", fixedDecimalText(1.0e8, 0))
        assertEquals("0.10", fixedDecimalText(1.0e-1, 2))
    }

    @Test
    fun `the scaled integer is what writes the digits`() {

        assertEquals("16.5", canonicalText(16.5))
        assertEquals("16.5", canonicalText(16.5f))
    }

    @Test
    fun `trailing fractional zeros are not written`() {

        assertEquals("16", canonicalText(16.0))
        assertEquals("16", canonicalText(16.0f))
        assertEquals("16.5", canonicalText(16.5))
        assertEquals("1.25", canonicalText(1.25))
        assertEquals("0.5", canonicalText(0.5))
        assertEquals("100", canonicalText(100.0))
        assertEquals("-16", canonicalText(-16.0))
        assertEquals("-0.5", canonicalText(-0.5))
        assertEquals("0.0625", canonicalText(0.0625))
    }

    @Test
    fun `a float is written from its exact value and not from its widened double`() {

        assertEquals("0.1", canonicalText(0.1f))
        assertEquals("0.1", canonicalText(0.1))

        assertEquals("100000000", canonicalText(1.0e8f))
        assertEquals("100000000", canonicalText(1.0e8))
    }

    @Test
    fun `the largest canonical value is written as a plain integer`() {

        assertEquals("99999997952", canonicalText(1.0e11f))
        assertEquals("100000000000", canonicalText(1.0e11))

        for (value in listOf(1.0e8, 1.0e11, MAX_CANONICAL_MAGNITUDE, 123456789.0)) {
            val text = canonicalText(value)
            assertTrue(
                '.' !in text && 'e' !in text && 'E' !in text,
                "unexpected '$text' for '$value'",
            )
        }
    }

    @Test
    fun `a non finite value is rejected`() {

        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalize(value)
            }
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalText(value)
            }
        }

        for (value in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalize(value)
            }
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalText(value)
            }
        }
    }

    @Test
    fun `a magnitude beyond the canonical range is rejected`() {

        for (value in listOf(1.0e30, MAX_CANONICAL_MAGNITUDE * 2, Double.MAX_VALUE, -1.0e30)) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalize(value)
            }
        }

        for (value in listOf(1.0e30f, Float.MAX_VALUE, -1.0e30f)) {
            assertFailsWith<IllegalArgumentException>("expected '$value' to be rejected") {
                canonicalize(value)
            }
        }
    }

    @Test
    fun `the boundary of the canonical range is inside it`() {

        assertEquals(MAX_CANONICAL_MAGNITUDE, canonicalize(MAX_CANONICAL_MAGNITUDE))
        assertEquals("200000000000", canonicalText(MAX_CANONICAL_MAGNITUDE))

        assertFailsWith<IllegalArgumentException> {
            canonicalize(MAX_CANONICAL_MAGNITUDE + 1.0)
        }
    }

    @Test
    fun `a value is written as a bare json number`() {

        assertEquals("16.5", Json.encodeToString(CanonicalDouble(), 16.5))
        assertEquals("16", Json.encodeToString(CanonicalDouble(), 16.0))
        assertEquals("-0.4", Json.encodeToString(CanonicalDouble(), -0.4))
        assertEquals("0", Json.encodeToString(CanonicalDouble(), 0.0))
    }

    @Test
    fun `a float is written as a bare json number`() {
        assertEquals("16.5", Json.encodeToString(CanonicalFloat(), 16.5f))
        assertEquals("0.1", Json.encodeToString(CanonicalFloat(), 0.1f))
        assertEquals("16", Json.encodeToString(CanonicalFloat(), 16.0f))
    }

    @Test
    fun `a value round trips through json unchanged`() {
        val values = listOf(
            16.5, 0.1234, -0.4, 0.1, 0.0001, 100.0, 1234.5678, MAX_CANONICAL_MAGNITUDE,
        )

        for (value in values) {
            val canonical = canonicalize(value)
            val text = Json.encodeToString(CanonicalDouble(), canonical)
            val decoded = Json.decodeFromString(CanonicalDouble(), text)
            assertEquals(canonical, decoded, "lost '$value' via '$text'")
        }

        for (value in listOf(16.5f, 0.1f, 0.0001f, 100.0f)) {
            val canonical = canonicalize(value)
            val text = Json.encodeToString(CanonicalFloat(), canonical)
            val decoded = Json.decodeFromString(CanonicalFloat(), text)
            assertEquals(canonical, decoded, "lost '$value' via '$text'")
        }
    }

    @Test
    fun `encoding a value twice writes the same bytes`() {

        val values = listOf(16.5, -0.4, 0.1, 1234.5678, 1.0e11, 0.0001)

        for (value in values) {
            val once = Json.encodeToString(CanonicalDouble(), canonicalize(value))
            val twice = Json.encodeToString(CanonicalDouble(), canonicalize(value))
            assertEquals(once, twice, "encoding '$value' twice wrote two different documents")
        }

        for (value in values) {
            val text = Json.encodeToString(CanonicalDouble(), canonicalize(value))
            val reencoded = Json.encodeToString(
                CanonicalDouble(),
                Json.decodeFromString(CanonicalDouble(), text),
            )
            assertEquals(text, reencoded, "round trip rewrote '$text' as '$reencoded'")
        }
    }

    @Test
    fun `encoding canonicalizes the value it is given`() {

        assertEquals("0.1235", Json.encodeToString(CanonicalDouble(), 0.123456))
        assertEquals(
            Json.encodeToString(CanonicalDouble(), canonicalize(0.123456)),
            Json.encodeToString(CanonicalDouble(), canonicalize(canonicalize(0.123456))),
        )
        assertEquals("1.2346", Json.encodeToString(CanonicalFloat(), 1.23456789f))
    }

    @Test
    fun `decoding refuses what canonicalization refuses`() {

        assertFailsWith<IllegalArgumentException> {
            Json.decodeFromString(CanonicalDouble(), "1e30")
        }

        val lenient = Json { allowSpecialFloatingPointValues = true }
        assertFailsWith<IllegalArgumentException> {
            lenient.decodeFromString(CanonicalDouble(), "NaN")
        }
        assertFailsWith<IllegalArgumentException> {
            lenient.decodeFromString(CanonicalDouble(), "Infinity")
        }
        assertFailsWith<IllegalArgumentException> {
            lenient.decodeFromString(CanonicalFloat(), "NaN")
        }
    }
}
