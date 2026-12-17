package dev.rotalex.lutter.interpreter.eval

import dev.rotalex.lutter.interpreter.EvalScope
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.expr.UnaryOp
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * Operator rows as a Kotest spec, mirroring `OperatorsTest`
 * assertion for assertion, reached through the evaluator rather
 * than through the tables a document observes.
 *
 * Ninth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class OperatorsKotestTest :
    FunSpec({

        val evaluator: Evaluator = Evaluator()
        val scope: EvalScope = MapEvalScope(MapStateStore())

        fun eval(
            expr: Expr,
            type: TypeRef = TypeRef.Int32,
        ): Value = evaluator.eval(TypedExpr(expr, ExprType.Of(type), emptySet()), scope)

        fun arithmetic(
            op: BinaryOp,
            left: Value,
            right: Value,
        ): Expr = Expr.Binary(op, Expr.Const(left), Expr.Const(right))

        test("each numeric pair stays in its own type") {
            eval(arithmetic(BinaryOp.Add, Value.Int32(1), Value.Int32(2))) shouldBe Value.Int32(3)
            eval(arithmetic(BinaryOp.Add, Value.Int64(1), Value.Int64(2))) shouldBe Value.Int64(3)

            val float32 =
                eval(arithmetic(BinaryOp.Add, Value.Float32(1f), Value.Float32(2f)), TypeRef.Float32)

            float32 shouldBe Value.Float32(3f)

            val float64 =
                eval(arithmetic(BinaryOp.Add, Value.Float64(1.0), Value.Float64(2.0)), TypeRef.Float64)

            float64 shouldBe Value.Float64(3.0)
        }

        test("an int and a float have no row between them") {
            val failure =
                shouldThrow<IllegalStateException> {
                    eval(arithmetic(BinaryOp.Add, Value.Int32(1), Value.Float64(1.5)))
                }

            val message =
                failure.message.orEmpty()

            ("no implicit numeric conversion" in message) shouldBe true
            ("num.toDouble" in message) shouldBe true
        }

        test("dp and sp are quantities rather than numbers to add") {
            shouldThrow<IllegalStateException> {
                eval(arithmetic(BinaryOp.Add, Value.Dp(1f), Value.Dp(2f)), TypeRef.Dp)
            }
        }

        test("neg takes a number and refuses text") {
            eval(Expr.Unary(UnaryOp.Neg, Expr.Const(Value.Int32(5)))) shouldBe Value.Int32(-5)
            shouldThrow<IllegalStateException> {
                eval(Expr.Unary(UnaryOp.Neg, Expr.Const(Value.Str("x"))), TypeRef.Str)
            }
        }

        test("str plus str concatenates") {
            val expr =
                arithmetic(BinaryOp.Add, Value.Str("Hi "), Value.Str("there"))

            eval(expr, TypeRef.Str) shouldBe Value.Str("Hi there")
        }

        test("mixing text and a number has no row") {
            shouldThrow<IllegalStateException> {
                eval(arithmetic(BinaryOp.Add, Value.Str("n="), Value.Int32(1)))
            }
        }

        test("ordering has no text arm") {
            val failure =
                shouldThrow<IllegalStateException> {
                    eval(arithmetic(BinaryOp.Lt, Value.Str("a"), Value.Str("b")), TypeRef.Bool)
                }

            val message =
                failure.message.orEmpty()

            ("text comparison is limited to ==" in message) shouldBe true
        }

        test("equality and inequality compare text") {
            eval(arithmetic(BinaryOp.Eq, Value.Str("a"), Value.Str("a")), TypeRef.Bool) shouldBe Value.Bool(true)
            eval(arithmetic(BinaryOp.Neq, Value.Str("a"), Value.Str("b")), TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("equality holds for two nulls") {
            val expr =
                arithmetic(BinaryOp.Eq, Value.Null, Value.Null)

            eval(expr, TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("ordering answers a bool over numbers") {
            val expr =
                arithmetic(BinaryOp.Lt, Value.Int32(1), Value.Int32(2))

            eval(expr, TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("int arithmetic wraps the way Kotlin does") {
            val expr =
                arithmetic(BinaryOp.Add, Value.Int32(Int.MAX_VALUE), Value.Int32(1))

            eval(expr) shouldBe Value.Int32(Int.MIN_VALUE)
        }

        test("a float result is not rounded") {
            val expr =
                arithmetic(BinaryOp.Add, Value.Float64(0.1), Value.Float64(0.2))

            val found =
                eval(expr, TypeRef.Float64) as Value.Float64

            (found.v != 0.3) shouldBe true
        }
    })
