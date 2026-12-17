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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * Compiled closures as a Kotest spec, mirroring
 * `ClosureCompilationTest` assertion for assertion, reached
 * through the evaluator and never through the compiler.
 *
 * Tenth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ClosureCompilationKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val echo: FunctionId = FunctionId("test.echo")
        val evaluator: Evaluator =
            Evaluator(
                FunctionImpls.of(listOf(echo to FunctionImpl { args -> args.single() })),
            )

        fun typed(
            expr: Expr,
            type: TypeRef,
        ): TypedExpr = TypedExpr(expr, ExprType.Of(type), emptySet())

        fun scopeOf(countValue: Int): EvalScope = MapEvalScope(MapStateStore(mapOf(count to Value.Int32(countValue))))

        val variants: List<ClosureCase> =
            listOf(
                ClosureCase("const", Expr.Const(Value.Str("Hi")), TypeRef.Str, Value.Str("Hi")),
                ClosureCase("ref", Expr.Ref(RefTarget.State(count)), TypeRef.Int32, Value.Int32(3)),
                ClosureCase(
                    "member",
                    Expr.Member(
                        Expr.Const(Value.Obj(TypeId("User"), mapOf(PropertyKey("name") to Value.Str("Ada")))),
                        "name",
                    ),
                    TypeRef.Str,
                    Value.Str("Ada"),
                ),
                ClosureCase(
                    "call",
                    Expr.Call(echo, listOf(Expr.Const(Value.Int32(1)))),
                    TypeRef.Int32,
                    Value.Int32(1),
                ),
                ClosureCase(
                    "unary",
                    Expr.Unary(UnaryOp.Neg, Expr.Const(Value.Int32(5))),
                    TypeRef.Int32,
                    Value.Int32(-5),
                ),
                ClosureCase(
                    "binary",
                    Expr.Binary(BinaryOp.Add, Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Int32(1))),
                    TypeRef.Int32,
                    Value.Int32(4),
                ),
                ClosureCase(
                    "if",
                    Expr.If(Expr.Const(Value.Bool(true)), Expr.Const(Value.Int32(1)), Expr.Const(Value.Int32(2))),
                    TypeRef.Int32,
                    Value.Int32(1),
                ),
                ClosureCase(
                    "list",
                    Expr.ListLiteral(listOf(Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Int32(1)))),
                    TypeRef.ListOf(TypeRef.Int32),
                    Value.ListOf(listOf(Value.Int32(3), Value.Int32(1))),
                ),
                ClosureCase(
                    "template",
                    Expr.Template(listOf(Expr.Const(Value.Str("n=")), Expr.Ref(RefTarget.State(count)))),
                    TypeRef.Str,
                    Value.Str("n=3"),
                ),
            )

        test("every variant evaluates alike through the compiled path and the walk") {
            val scope =
                scopeOf(3)

            for (case in variants) {
                val subject =
                    typed(case.expr, case.type)

                evaluator.eval(subject, scope) shouldBe case.expected
                evaluator.evalUnchecked(case.expr, scope) shouldBe case.expected
            }
        }

        test("the same typed expression answers per scope") {
            val subject =
                typed(Expr.Ref(RefTarget.State(count)), TypeRef.Int32)

            evaluator.eval(subject, scopeOf(3)) shouldBe Value.Int32(3)
            evaluator.eval(subject, scopeOf(7)) shouldBe Value.Int32(7)
        }

        test("a structurally equal expression shares its compiled closure") {
            val expr =
                Expr.Binary(BinaryOp.Add, Expr.Ref(RefTarget.State(count)), Expr.Const(Value.Int32(1)))
            val first =
                typed(expr, TypeRef.Int32)
            val second =
                typed(expr, TypeRef.Int32)

            evaluator.eval(first, scopeOf(3)) shouldBe Value.Int32(4)
            evaluator.eval(second, scopeOf(7)) shouldBe Value.Int32(8)
        }

        test("a compiled expression that refuses refuses on every evaluation") {
            val subject =
                typed(Expr.Call(FunctionId("test.missing"), emptyList()), TypeRef.Str)

            shouldThrow<IllegalStateException> {
                evaluator.eval(subject, scopeOf(3))
            }
            shouldThrow<IllegalStateException> {
                evaluator.eval(subject, scopeOf(3))
            }
        }
    })

/** One case per variant, spelled the way the resolved properties of a document are. */
private data class ClosureCase(
    val name: String,
    val expr: Expr,
    val type: TypeRef,
    val expected: Value,
)
