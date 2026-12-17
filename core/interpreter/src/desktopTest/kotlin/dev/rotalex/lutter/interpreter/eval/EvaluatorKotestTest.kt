package dev.rotalex.lutter.interpreter.eval

import dev.rotalex.lutter.interpreter.EvalScope
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.expr.UnaryOp
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.kind.ValueKinds
import dev.rotalex.lutter.schema.registry.RegistryBuilder
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The evaluator as a Kotest spec, mirroring `EvaluatorTest`
 * assertion for assertion: the nine variants, and the two kinds
 * of failure that are not the same thing.
 *
 * Fourteenth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class EvaluatorKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val echo: FunctionId = FunctionId("test.echo")
        val evaluator: Evaluator = Evaluator()
        val scope: EvalScope = MapEvalScope(MapStateStore(mapOf(count to Value.Int32(3))))

        fun typed(
            expr: Expr,
            type: TypeRef,
        ): TypedExpr = TypedExpr(expr, ExprType.Of(type), emptySet())

        fun eval(
            expr: Expr,
            type: TypeRef,
        ): Value = evaluator.eval(typed(expr, type), scope)

        fun negated(times: Int): Expr {
            var expr: Expr = Expr.Const(Value.Bool(true))
            repeat(times) { expr = Expr.Unary(UnaryOp.Not, expr) }

            return expr
        }

        fun unreachable(): Expr = Expr.Call(FunctionId("test.missing"), emptyList())

        fun user(fields: Map<PropertyKey, Value>): Expr =
            Expr.Const(Value.Obj(TypeId("User"), fields))

        test("an expression nested past the limit throws instead of overflowing") {
            val deep =
                negated(300)

            val unchecked =
                shouldThrow<IllegalStateException> {
                    evaluator.evalUnchecked(deep, scope)
                }

            ("too deeply" in unchecked.message.orEmpty()) shouldBe true

            val compiled =
                shouldThrow<IllegalStateException> {
                    eval(deep, TypeRef.Bool)
                }

            ("too deeply" in compiled.message.orEmpty()) shouldBe true
        }

        test("nesting under the limit evaluates as before") {
            evaluator.evalUnchecked(negated(100), scope) shouldBe Value.Bool(true)
            eval(negated(100), TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("a constant evaluates to itself") {
            eval(Expr.Const(Value.Str("Hi")), TypeRef.Str) shouldBe Value.Str("Hi")
        }

        test("a state reference reads through the scope") {
            val expr =
                Expr.Ref(RefTarget.State(count))

            eval(expr, TypeRef.Int32) shouldBe Value.Int32(3)
        }

        test("a member reads a field of its receiver") {
            val expr =
                Expr.Member(user(mapOf(PropertyKey("name") to Value.Str("Ada"))), "name")

            eval(expr, TypeRef.Str) shouldBe Value.Str("Ada")
        }

        test("a call runs the implementation registered for its id") {
            val registry =
                RegistryBuilder<FunctionId, FunctionImpl>()
            registry.register(echo, FunctionImpl { args -> args.single() })
            val subject =
                typed(Expr.Call(echo, listOf(Expr.Const(Value.Str("Hi")))), TypeRef.Str)

            Evaluator(FunctionImpls(registry.build())).eval(subject, scope) shouldBe Value.Str("Hi")
        }

        test("a unary operator applies to its one operand") {
            eval(Expr.Unary(UnaryOp.Neg, Expr.Const(Value.Int32(5))), TypeRef.Int32) shouldBe Value.Int32(-5)
            eval(Expr.Unary(UnaryOp.Not, Expr.Const(Value.Bool(true))), TypeRef.Bool) shouldBe Value.Bool(false)
        }

        test("a binary operator applies to both operands") {
            val expr =
                Expr.Binary(BinaryOp.Add, Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(2)))

            eval(expr, TypeRef.Int32) shouldBe Value.Int32(3)
        }

        test("an if answers with the branch its condition takes") {
            val expr =
                Expr.If(
                    Expr.Const(Value.Bool(true)),
                    Expr.Const(Value.Int32(1)),
                    Expr.Const(Value.Int32(2)),
                )

            eval(expr, TypeRef.Int32) shouldBe Value.Int32(1)
        }

        test("a list literal evaluates its items in order") {
            val expr =
                Expr.ListLiteral(listOf(Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(2))))

            eval(expr, TypeRef.ListOf(TypeRef.Int32)) shouldBe Value.ListOf(listOf(Value.Int32(1), Value.Int32(2)))
        }

        test("a template concatenates its parts") {
            val expr =
                Expr.Template(listOf(Expr.Const(Value.Str("Hi ")), Expr.Const(Value.Int32(1))))

            eval(expr, TypeRef.Str) shouldBe Value.Str("Hi 1")
        }

        test("eval answers from the tree and never reads the settled type") {
            val subject =
                TypedExpr(Expr.Const(Value.Str("Hi")), ExprType.Of(TypeRef.Int32), emptySet())

            evaluator.eval(subject, scope) shouldBe Value.Str("Hi")
        }

        test("an unchecked constant answers with its own value") {
            evaluator.evalUnchecked(Expr.Const(Value.Str("Hi")), scope) shouldBe Value.Str("Hi")
        }

        test("an unchecked reference resolves through the scope") {
            evaluator.evalUnchecked(Expr.Ref(RefTarget.State(count)), scope) shouldBe Value.Int32(3)
        }

        test("an unchecked expression answers what its checked form answers") {
            val expr =
                Expr.Binary(BinaryOp.Add, Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Int32(1)))

            evaluator.evalUnchecked(expr, scope) shouldBe evaluator.eval(typed(expr, TypeRef.Int32), scope)
        }

        test("an unchecked operand pair the rows refuse throws naming the operator") {
            val expr =
                Expr.Binary(BinaryOp.Add, Expr.Const(Value.Int32(1)), Expr.Const(Value.Str("x")))

            val failure =
                shouldThrow<IllegalStateException> {
                    evaluator.evalUnchecked(expr, scope)
                }

            ("'add'" in failure.message.orEmpty()) shouldBe true
        }

        test("an unchecked call with no registered implementation throws naming the id") {
            val failure =
                shouldThrow<IllegalStateException> {
                    evaluator.evalUnchecked(unreachable(), scope)
                }

            ("test.missing" in failure.message.orEmpty()) shouldBe true
        }

        test("or answers true without reading a right side that would throw") {
            val expr =
                Expr.Binary(BinaryOp.Or, Expr.Const(Value.Bool(true)), unreachable())

            eval(expr, TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("and answers false without reading a right side that would throw") {
            val expr =
                Expr.Binary(BinaryOp.And, Expr.Const(Value.Bool(false)), unreachable())

            eval(expr, TypeRef.Bool) shouldBe Value.Bool(false)
        }

        test("and still reads the right side when the left one does not answer") {
            val expr =
                Expr.Binary(BinaryOp.And, Expr.Const(Value.Bool(true)), Expr.Const(Value.Bool(true)))

            eval(expr, TypeRef.Bool) shouldBe Value.Bool(true)
        }

        test("if does not evaluate the branch it does not take") {
            val expr =
                Expr.If(Expr.Const(Value.Bool(true)), Expr.Const(Value.Int32(1)), unreachable())

            eval(expr, TypeRef.Int32) shouldBe Value.Int32(1)
        }

        test("a field the receiver left out reads as null") {
            val expr =
                Expr.Member(user(emptyMap()), "name")

            eval(expr, TypeRef.Object(TypeId("User"))) shouldBe Value.Null
        }

        test("a field read of something that is not an object reads as null") {
            val expr =
                Expr.Member(Expr.Const(Value.Str("not an object")), "name")

            eval(expr, TypeRef.Str) shouldBe Value.Null
        }

        test("a safe read of null reads as null") {
            val read =
                Expr.Member(Expr.Const(Value.Null), "name", safe = true)

            evaluator.eval(TypedExpr(read, ExprType.Null, emptySet()), scope) shouldBe Value.Null
        }

        test("a call with no registered implementation throws naming the id") {
            val failure =
                shouldThrow<IllegalStateException> {
                    eval(unreachable(), TypeRef.Str)
                }

            ("test.missing" in failure.message.orEmpty()) shouldBe true
        }

        test("an operand pair the checker refuses throws naming the rule") {
            val expr =
                Expr.Binary(BinaryOp.Add, Expr.Const(Value.Int32(1)), Expr.Const(Value.Float64(1.5)))

            val failure =
                shouldThrow<IllegalStateException> {
                    eval(expr, TypeRef.Str)
                }

            ("no implicit numeric conversion" in failure.message.orEmpty()) shouldBe true
        }

        test("a non-bool condition throws") {
            val expr =
                Expr.If(Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(2)))

            shouldThrow<IllegalStateException> {
                eval(expr, TypeRef.Int32)
            }
        }

        test("a non-bool logical operand throws") {
            val expr =
                Expr.Binary(BinaryOp.And, Expr.Const(Value.Str("x")), Expr.Const(Value.Bool(true)))

            shouldThrow<IllegalStateException> {
                eval(expr, TypeRef.Bool)
            }
        }

        test("reading through null with safe false throws") {
            val expr =
                Expr.Member(Expr.Const(Value.Null), "name", safe = false)

            shouldThrow<IllegalStateException> {
                eval(expr, TypeRef.Object(TypeId("User")))
            }
        }

        test("the value produced is the kind the checker's settled type names") {
            val cases =
                listOf(
                    typed(
                        Expr.Template(listOf(Expr.Const(Value.Str("Hi ")), Expr.Const(Value.Int32(1)))),
                        TypeRef.Str,
                    ) to Value.Str("Hi 1"),
                    typed(
                        Expr.Binary(BinaryOp.Add, Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(2))),
                        TypeRef.Int32,
                    ) to Value.Int32(3),
                )

            for ((subject, expected) in cases) {
                val produced =
                    evaluator.eval(subject, scope)

                produced shouldBe expected
                val declared =
                    (subject.type as ExprType.Of).type

                ValueKinds.kindFor(declared).accepts(produced) shouldBe true
            }
        }
    })
