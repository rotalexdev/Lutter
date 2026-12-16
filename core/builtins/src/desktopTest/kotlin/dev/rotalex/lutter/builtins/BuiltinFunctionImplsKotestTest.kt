package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.interpreter.eval.FunctionImpl
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.model.value.fixedDecimalText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The seed implementations as a Kotest spec, mirroring
 * `BuiltinFunctionImplsTest` assertion for assertion.
 *
 * Second file of the T2 migration inside `:core:builtins`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BuiltinFunctionImplsKotestTest :
    FunSpec({

        val table =
            builtinFunctionImpls()

        fun call(
            id: String,
            args: List<Value>,
        ): Value {
            val impl: FunctionImpl =
                table[FunctionId(id)] ?: error("'$id' is not registered")
            return impl.invoke(args)
        }

        fun items(vararg values: Value): Value = Value.ListOf(values.toList())

        fun str(value: String): Value = Value.Str(value)

        fun format(
            value: Double,
            decimals: Int,
        ): Value = call("num.format", listOf(Value.Float64(value), Value.Int32(decimals)))

        fun format(
            value: Value.Float32,
            decimals: Int,
        ): Value = call("num.format", listOf(value, Value.Int32(decimals)))

        test("a list answers its size and its two emptiness questions") {
            call("list.isEmpty", listOf(items(str("a"), str("b")))) shouldBe Value.Bool(false)
            call("list.isNotEmpty", listOf(items(str("a"), str("b")))) shouldBe Value.Bool(true)
            call("list.size", listOf(items(str("a"), str("b")))) shouldBe Value.Int32(2)
            call("list.isEmpty", listOf(items())) shouldBe Value.Bool(true)
        }

        test("a missing element is a value the document does not have, not an error") {
            val pair =
                items(str("a"), str("b"))

            call("list.get", listOf(pair, Value.Int32(0))) shouldBe Value.Str("a")
            call("list.get", listOf(pair, Value.Int32(2))) shouldBe Value.Null
            call("list.get", listOf(pair, Value.Int32(-1))) shouldBe Value.Null
        }

        test("an element the list does not hold is false, not an error") {
            call("list.contains", listOf(items(str("a")), str("a"))) shouldBe Value.Bool(true)
            call("list.contains", listOf(items(str("a")), str("z"))) shouldBe Value.Bool(false)
            call("list.contains", listOf(items(), str("a"))) shouldBe Value.Bool(false)
        }

        test("text answers its own questions") {
            call("str.isBlank", listOf(str("  \t"))) shouldBe Value.Bool(true)
            call("str.isBlank", listOf(str(" x "))) shouldBe Value.Bool(false)
            call("str.length", listOf(str("abc"))) shouldBe Value.Int32(3)
            call("str.uppercase", listOf(str("ab c"))) shouldBe Value.Str("AB C")
            call("str.lowercase", listOf(str("AB C"))) shouldBe Value.Str("ab c")
            call("str.trim", listOf(str("  ab \n"))) shouldBe Value.Str("ab")
            call("str.contains", listOf(str("abcd"), str("bc"))) shouldBe Value.Bool(true)
            call("str.contains", listOf(str("abcd"), str("x"))) shouldBe Value.Bool(false)
        }

        test("a case fold is the root locale and not the platform's") {
            call("str.uppercase", listOf(str("i"))) shouldBe Value.Str("I")
            call("str.lowercase", listOf(str("I"))) shouldBe Value.Str("i")
        }

        test("a formatted number keeps the width the caller asked for") {
            format(1.2, 2) shouldBe Value.Str("1.20")
            format(1.234, 2) shouldBe Value.Str("1.23")
            format(1.5, 0) shouldBe Value.Str("2")
            format(2.0, 3) shouldBe Value.Str("2.000")
            format(-1.25, 1) shouldBe Value.Str("-1.3")
            format(-0.001, 2) shouldBe Value.Str("0.00")
        }

        test("a width outside the scale is clamped rather than refused") {
            format(1.5, 40) shouldBe Value.Str(fixedDecimalText(1.5, 9))
            format(1.5, -3) shouldBe Value.Str("2")
        }

        test("a non finite value is spelled by hand rather than refused") {
            format(Double.NaN, 2) shouldBe Value.Str("NaN")
            format(Double.POSITIVE_INFINITY, 2) shouldBe Value.Str("Infinity")
            format(Double.NEGATIVE_INFINITY, 2) shouldBe Value.Str("-Infinity")
        }

        test("a magnitude too large to scale saturates rather than overflowing") {
            format(1e308, 2) shouldBe Value.Str("92233720368547758.07")
        }

        test("a float formats as the double it is") {
            format(Value.Float32(1.5f), 3) shouldBe Value.Str(fixedDecimalText(1.5, 3))
        }

        test("every numeric type converts to a double and nothing else does") {
            call("num.toDouble", listOf(Value.Int32(2))) shouldBe Value.Float64(2.0)
            call("num.toDouble", listOf(Value.Int64(2L))) shouldBe Value.Float64(2.0)
            call("num.toDouble", listOf(Value.Float32(1.5f))) shouldBe Value.Float64(1.5)
            call("num.toDouble", listOf(Value.Float64(1.5))) shouldBe Value.Float64(1.5)
        }

        test("coalesce answers the fallback only for a value the document does not have") {
            call("core.coalesce", listOf(str("a"), str("b"))) shouldBe Value.Str("a")
            call("core.coalesce", listOf(Value.Null, str("b"))) shouldBe Value.Str("b")
            call("core.isNull", listOf(Value.Null)) shouldBe Value.Bool(true)
            call("core.isNull", listOf(str("a"))) shouldBe Value.Bool(false)
        }

        test("an argument the signature does not declare is the two halves disagreeing") {
            val failure =
                shouldThrow<IllegalStateException> { call("str.trim", listOf(Value.Int32(1))) }

            ("str.trim" in failure.message.orEmpty()) shouldBe true
        }
    })
