package dev.rotalex.lutter.schema.kind

import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.EnumEntryValueKind
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/**
 * The kind table as a Kotest spec, mirroring `ValueKindsTest` assertion
 * for assertion.
 *
 * Tenth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ValueKindsKotestTest :
    FunSpec({

        data class Case(
            val type: TypeRef,
            val sample: Value,
            val expected: Any?,
            val wrong: Value,
        )

        val label: PropertyKey =
            PropertyKey("label")
        val thing: TypeId =
            TypeId("Thing")
        val thingFields: Map<PropertyKey, Value> =
            mapOf(label to Value.Str("hi"))

        val cases: List<Case> =
            listOf(
                Case(TypeRef.Bool, Value.Bool(true), true, Value.Str("no")),
                Case(TypeRef.Int32, Value.Int32(42), 42, Value.Bool(true)),
                Case(TypeRef.Int64, Value.Int64(42L), 42L, Value.Int32(1)),
                Case(TypeRef.Float32, Value.Float32(1.5f), 1.5f, Value.Float64(1.5)),
                Case(TypeRef.Float64, Value.Float64(1.5), 1.5, Value.Float32(1.5f)),
                Case(TypeRef.Str, Value.Str("hello"), "hello", Value.Url("https://example.com")),
                Case(
                    TypeRef.Color,
                    Value.Color(ColorArgb.parse("#FF6200EE")),
                    ColorArgb.parse("#FF6200EE"),
                    Value.Str("#FF6200EE"),
                ),
                Case(TypeRef.Dp, Value.Dp(16f), 16f, Value.Sp(16f)),
                Case(TypeRef.Sp, Value.Sp(14f), 14f, Value.Dp(14f)),
                Case(
                    TypeRef.Url,
                    Value.Url("https://example.com"),
                    "https://example.com",
                    Value.Str("https://example.com"),
                ),
                Case(TypeRef.Enum(TypeId("Align")), Value.Enum("Start"), "Start", Value.Str("Start")),
                Case(
                    TypeRef.Nullable(TypeRef.Bool),
                    Value.Bool(true),
                    true,
                    Value.Int32(1),
                ),
                Case(TypeRef.Nullable(TypeRef.Bool), Value.Null, null, Value.Int32(1)),
                Case(
                    TypeRef.ListOf(TypeRef.Dp),
                    Value.ListOf(listOf(Value.Dp(8f))),
                    listOf(8f),
                    Value.ListOf(listOf(Value.Str("wide"))),
                ),
                Case(
                    TypeRef.MapOf(TypeRef.Dp),
                    Value.MapOf(Value.Str("px"), mapOf(PropertyKey("sm") to Value.Dp(4f))),
                    mapOf(PropertyKey("sm") to 4f),
                    Value.MapOf(Value.Str("px"), mapOf(PropertyKey("sm") to Value.Str("wide"))),
                ),
                Case(
                    TypeRef.Object(thing),
                    Value.Obj(thing, thingFields),
                    thingFields,
                    Value.Obj(TypeId("Other"), thingFields),
                ),
                Case(
                    TypeRef.Ref(RefKind.Page),
                    Value.Ref(RefKind.Page, "p_home"),
                    Value.Ref(RefKind.Page, "p_home"),
                    Value.Ref(RefKind.Component, "c_1"),
                ),
                Case(
                    TypeRef.Token(TokenKind.Color),
                    Value.Token(TokenKind.Color, "md.color.primary"),
                    Value.Token(TokenKind.Color, "md.color.primary"),
                    Value.Token(TokenKind.Shape, "md.shape.corner"),
                ),
                Case(
                    TypeRef.Icon("material"),
                    Value.Icon("material", "Home"),
                    Value.Icon("material", "Home"),
                    Value.Icon("other", "Home"),
                ),
                Case(
                    TypeRef.Icon(null),
                    Value.Icon("material", "Home"),
                    Value.Icon("material", "Home"),
                    Value.Str("Home"),
                ),
            )

        test("every kind accepts its sample and decodes it") {
            cases.forEach { (type, sample, expected) ->
                val kind =
                    ValueKinds.kindFor(type)
                kind.accepts(sample) shouldBe true
                kind.decode(sample) shouldBe expected
            }
        }

        test("every kind refuses a foreign value") {
            cases.forEach { (type, _, _, wrong) ->
                val kind =
                    ValueKinds.kindFor(type)
                kind.accepts(wrong) shouldBe false
                shouldThrow<IllegalArgumentException> { kind.decode(wrong) }
            }
        }

        test("dimension has no kind") {
            val failure =
                shouldThrow<IllegalArgumentException> {
                    ValueKinds.kindFor(TypeRef.Dimension)
                }

            ("dimension" in failure.message.orEmpty()) shouldBe true
        }

        test("nested kinds compose") {
            val nullableList =
                ValueKinds.kindFor(TypeRef.Nullable(TypeRef.ListOf(TypeRef.Bool)))

            nullableList.accepts(Value.Null) shouldBe true
            nullableList.accepts(Value.ListOf(listOf(Value.Bool(true)))) shouldBe true
            nullableList.accepts(Value.ListOf(listOf(Value.Str("no")))) shouldBe false

            val optionalItems =
                ValueKinds.kindFor(TypeRef.ListOf(TypeRef.Nullable(TypeRef.Bool)))

            optionalItems.accepts(Value.ListOf(listOf(Value.Bool(true), Value.Null))) shouldBe true
            optionalItems.accepts(Value.ListOf(listOf(Value.Int32(1)))) shouldBe false
        }

        test("enum entries keep the model kind") {
            ValueKinds
                .kindFor(TypeRef.Enum(TypeId("Align")))
                .shouldBeInstanceOf<EnumEntryValueKind>()
        }
    })
