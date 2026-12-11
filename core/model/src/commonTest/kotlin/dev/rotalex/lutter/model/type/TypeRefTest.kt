package dev.rotalex.lutter.model.type

import dev.rotalex.lutter.model.ids.TypeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `TypeRef` contract: nineteen variants, each of which has to keep its place in a stored
 * document while the code around it moves.
 *
 * Three things are defended here:
 *
 * * **The tag is the wire form.** A `@SerialName` that drifts from the tag, or a tag that
 * starts following the class name, breaks every document already written and breaks
 * silently. The test reads the discriminator back out of the encoded JSON rather than
 * trusting the annotation, so it fails when the two disagree — which is the only way to
 * catch a rename.
 * * **The five dimensions of answer the two the model owns.** `serialTag` and
 * `runtimeType` are a table, not a comment, and this is the table test.
 * * **No two variants share a tag.** A duplicate in a sealed union is silent data
 * corruption: the decoder picks one of the two and nobody finds out which.
 */
class TypeRefTest {

    /** A type, the tag it must write, and the runtime answer gives it. */
    private data class Case(
        val type: TypeRef,
        val tag: String,
        val runtimeType: RuntimeType,
    )

    /**
 * All nineteen, once.
 *
 * One list rather than three, because three lists would drift and a drifting list is a
 * test that passes. The tag and the runtime answer are stated here explicitly rather than
 * read back off the type, so a variant that declares the wrong one fails instead of
 * agreeing with itself.
 */
    private val cases: List<Case> = listOf(
        Case(TypeRef.Bool, "bool", RuntimeType.Boolean),
        Case(TypeRef.Int32, "i32", RuntimeType.Int),
        Case(TypeRef.Int64, "i64", RuntimeType.Long),
        Case(TypeRef.Float32, "f32", RuntimeType.Float),
        Case(TypeRef.Float64, "f64", RuntimeType.Double),
        Case(TypeRef.Str, "str", RuntimeType.Text),
        Case(TypeRef.Color, "color", RuntimeType.Color),
        Case(TypeRef.Dp, "dp", RuntimeType.Dp),
        Case(TypeRef.Sp, "sp", RuntimeType.TextUnit),
        Case(TypeRef.Url, "url", RuntimeType.Text),
        Case(TypeRef.Icon(set = "material"), "icon", RuntimeType.Icon),
        Case(TypeRef.Dimension, "dimension", RuntimeType.Dimension),
        Case(TypeRef.Nullable(TypeRef.Color), "nullable", RuntimeType.Optional),
        Case(TypeRef.ListOf(TypeRef.Dp), "list", RuntimeType.List),
        Case(TypeRef.MapOf(TypeRef.Str), "map", RuntimeType.Map),
        Case(TypeRef.Enum(TypeId("Alignment")), "enum", RuntimeType.EnumValue),
        Case(TypeRef.Object(TypeId("Thing")), "object", RuntimeType.ObjectValue),
        Case(TypeRef.Ref(RefKind.Page), "ref", RuntimeType.Reference),
        Case(TypeRef.Token(TokenKind.Typography), "token", RuntimeType.ThemeToken),
    )

    @Test
    fun `the union has nineteen variants and no two share a tag`() {

        assertEquals(19, cases.size, "the list of variants is not §9.1's")

        val tags = cases.map { it.tag }
        assertEquals(tags.size, tags.toSet().size, "two variants share a tag: $tags")
    }

    @Test
    fun `every variant round trips through json and comes back equal`() {
        for (case in cases) {
            val text = Json.encodeToString(case.type)
            assertEquals(
                case.type,
                Json.decodeFromString<TypeRef>(text),
                "lost '${case.tag}' via '$text'",
            )
        }
    }

    @Test
    fun `the serial name is the wire form and not the class name`() {
        for (case in cases) {
            val text = Json.encodeToString(case.type)

            assertEquals(case.tag, discriminatorOf(text), "wrong discriminator in '$text'")

            assertEquals(case.tag, case.type.serialTag, "'${case.tag}' disagrees with its own tag")

            assertNotEquals(
                case.type::class.simpleName,
                case.tag,
                "'${case.type::class.simpleName}' is writing itself as the tag",
            )
        }
    }

    @Test
    fun `the two dimensions the model owns answer for every variant`() {

        for (case in cases) {
            assertEquals(
                case.runtimeType,
                case.type.runtimeType,
                "wrong runtime type for '${case.tag}'",
            )
        }

        assertEquals(RuntimeType.Text, TypeRef.Str.runtimeType)
        assertEquals(RuntimeType.Text, TypeRef.Url.runtimeType)

        assertEquals(RuntimeType.Optional, TypeRef.Nullable(TypeRef.Bool).runtimeType)
    }

    @Test
    fun `a nested type round trips`() {

        val nested = TypeRef.MapOf(
            TypeRef.Nullable(TypeRef.ListOf(TypeRef.Enum(TypeId("Alignment")))),
        )
        val text = Json.encodeToString<TypeRef>(nested)

        assertEquals(nested, Json.decodeFromString<TypeRef>(text))
        assertEquals("map", discriminatorOf(text), "wrong discriminator in '$text'")
    }

    @Test
    fun `the post MVP dimension type is declared and stores its tag`() {

        val text = Json.encodeToString<TypeRef>(TypeRef.Dimension)

        assertEquals("dimension", discriminatorOf(text))
        assertEquals(TypeRef.Dimension, Json.decodeFromString<TypeRef>(text))
    }

    @Test
    fun `an icon type with no set still stores its tag`() {

        val text = Json.encodeToString<TypeRef>(TypeRef.Icon(set = null))

        assertEquals("icon", discriminatorOf(text))
        assertEquals(TypeRef.Icon(null), Json.decodeFromString<TypeRef>(text))
    }

    @Test
    fun `a ref kind is written as its name`() {

        val expected = mapOf(
            RefKind.Page to "page",
            RefKind.Component to "component",
            RefKind.Resource to "resource",
            RefKind.DataModel to "dataModel",
        )

        for ((kind, name) in expected) {
            assertEquals("\"$name\"", Json.encodeToString(kind), "wrong name for $kind")
            assertEquals(kind, Json.decodeFromString<RefKind>("\"$name\""))
            assertNotEquals(kind.name, name, "'$name' is the entry name, not the wire form")
        }
    }

    @Test
    fun `a token kind is written as its name`() {

        val expected = mapOf(
            TokenKind.Color to "color",
            TokenKind.Typography to "typography",
            TokenKind.Shape to "shape",
            TokenKind.Dimension to "dimension",
        )

        for ((kind, name) in expected) {
            assertEquals("\"$name\"", Json.encodeToString(kind), "wrong name for $kind")
            assertEquals(kind, Json.decodeFromString<TokenKind>("\"$name\""))
            assertNotEquals(kind.name, name, "'$name' is the entry name, not the wire form")
        }
    }

    @Test
    fun `a kind enum is written inside the type that carries it`() {

        val ref = Json.encodeToString<TypeRef>(TypeRef.Ref(RefKind.DataModel))
        assertTrue("\"dataModel\"" in ref, "expected 'dataModel' in '$ref'")

        val token = Json.encodeToString<TypeRef>(TypeRef.Token(TokenKind.Typography))
        assertTrue("\"typography\"" in token, "expected 'typography' in '$token'")
    }

    /**
 * The discriminator, read out of encoded JSON rather than off the annotation.
 *
 * Parsing the text back is the point. Reading the tag from the serializer descriptor would
 * be reading the same declaration the test is supposed to be checking.
 *
 * Every caller encodes through the base type — `encodeToString<TypeRef>(...)` — and that
 * is not decoration. `encodeToString` infers its type argument from the value, so passing
 * a concrete subtype resolves that subtype's own serializer, and a concrete serializer
 * writes no discriminator at all. `encodeToString(TypeRef.Dimension)` produces `{}` and
 * this helper throws on it; `encodeToString<TypeRef>(TypeRef.Dimension)` produces
 * `{"type":"dimension"}`, which is what a document actually stores.
 *
 * A real document always holds a `Value` or a `TypeRef` behind a property of that type, so
 * the polymorphic path is the one that runs. The tests that hold a concrete value were the
 * only ones not exercising it — which is why a real defect in the model would have passed
 * them, and why they were asserting a wire form their own call could not produce.
 */
    private fun discriminatorOf(text: String): String =
        Json.parseToJsonElement(text).jsonObject.getValue("type").jsonPrimitive.content
}
