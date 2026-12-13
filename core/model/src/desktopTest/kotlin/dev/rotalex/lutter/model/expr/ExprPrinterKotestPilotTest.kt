package dev.rotalex.lutter.model.expr

import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * Pilot for the test-stack plan (odd/tasks/test-stack-modernization.md, T1): the same
 * spellings `ExprTextRoundTripTest` pins in `commonTest`, restated as a Kotest FunSpec on
 * the desktop JVM target only. The kotlin.test original keeps running everywhere; this
 * spec exists to measure whether Kotest reads better here before any migration.
 */
class ExprPrinterKotestPilotTest :
    FunSpec({

        fun stateRef(id: String): Expr = Expr.Ref(RefTarget.State(StateId(id)))

        test("refs spell with their binding kind") {
            ExprPrinter.print(stateRef("s_count")) shouldBe "state.s_count"
            ExprPrinter.print(Expr.Ref(RefTarget.Param(ParamName("title")))) shouldBe "param.title"
            ExprPrinter.print(Expr.Ref(RefTarget.EventArg("value"))) shouldBe "event.value"
            ExprPrinter.print(Expr.Ref(RefTarget.Item("product"))) shouldBe "item.product"
        }

        test("members spell with a dot and safe access spells with a question mark") {
            ExprPrinter.print(Expr.Member(stateRef("s_user"), "name")) shouldBe "state.s_user.name"
            ExprPrinter.print(Expr.Member(stateRef("s_user"), "name", safe = true)) shouldBe "state.s_user?.name"
            ExprPrinter.print(
                Expr.Member(Expr.Member(stateRef("s_user"), "address"), "city"),
            ) shouldBe "state.s_user.address.city"
        }

        test("calls spell fully qualified") {
            ExprPrinter.print(
                Expr.Call(FunctionId("list.isNotEmpty"), listOf(stateRef("s_items"))),
            ) shouldBe "list.isNotEmpty(state.s_items)"
            ExprPrinter.print(Expr.Call(FunctionId("core.now"), emptyList())) shouldBe "core.now()"
        }

        test("operators spell with their symbols") {
            ExprPrinter.print(Expr.Unary(UnaryOp.Not, stateRef("s_flag"))) shouldBe "!state.s_flag"
            ExprPrinter.print(Expr.Unary(UnaryOp.Neg, stateRef("s_amount"))) shouldBe "-state.s_amount"
            ExprPrinter.print(
                Expr.Binary(BinaryOp.And, stateRef("s_a"), stateRef("s_b")),
            ) shouldBe "state.s_a && state.s_b"
            ExprPrinter.print(
                Expr.Binary(
                    BinaryOp.Mul,
                    Expr.Binary(BinaryOp.Add, stateRef("s_a"), stateRef("s_b")),
                    stateRef("s_c"),
                ),
            ) shouldBe "(state.s_a + state.s_b) * state.s_c"
        }

        test("if spells with keywords and compound branches carry parens") {
            ExprPrinter.print(Expr.If(stateRef("s_c"), stateRef("s_t"), stateRef("s_o"))) shouldBe
                "if (state.s_c) then state.s_t else state.s_o"
        }

        test("literals spell in kotlin-like form") {
            ExprPrinter.print(Expr.Const(Value.Int32(42))) shouldBe "42"
            ExprPrinter.print(Expr.Const(Value.Int64(42L))) shouldBe "42L"
            ExprPrinter.print(Expr.Const(Value.Float64(1.5))) shouldBe "1.5"
            ExprPrinter.print(Expr.Const(Value.Float32(1.5f))) shouldBe "1.5f"
            ExprPrinter.print(Expr.Const(Value.Bool(true))) shouldBe "true"
            ExprPrinter.print(Expr.Const(Value.Null)) shouldBe "null"
            ExprPrinter.print(Expr.Const(Value.Dp(16f))) shouldBe "16.0.dp"
            ExprPrinter.print(Expr.Const(Value.Str("hello"))) shouldBe "\"hello\""
        }

        test("negation and negative literals spell unambiguously") {
            ExprPrinter.print(Expr.Const(Value.Int32(-5))) shouldBe "-5"
            ExprPrinter.print(Expr.Unary(UnaryOp.Neg, Expr.Const(Value.Int32(5)))) shouldBe "-(5)"
        }

        test("nesting past the limit is refused by name") {
            val deep = "(".repeat(300) + "1" + ")".repeat(300)

            val failure = shouldThrow<IllegalArgumentException> { ExprParser.parse(deep) }

            ("too deeply" in failure.message.orEmpty()) shouldBe true
        }
    })
