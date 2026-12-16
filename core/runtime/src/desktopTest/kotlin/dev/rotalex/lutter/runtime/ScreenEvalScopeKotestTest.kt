package dev.rotalex.lutter.runtime

import dev.rotalex.lutter.analysis.resolved.ResolvedState
import dev.rotalex.lutter.interpreter.EvalScope
import dev.rotalex.lutter.interpreter.StateStore
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * The screen eval scope as a Kotest spec, mirroring
 * `ScreenEvalScopeTest` assertion for assertion: the page store
 * answers before the app store, and a derived declaration is
 * computed on every read rather than looked up.
 *
 * Eighth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScreenEvalScopeKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val doubled: StateId = StateId("s_doubled")

        fun scopeOf(
            page: StateStore = SnapshotStateStore.Empty,
            app: StateStore = SnapshotStateStore.Empty,
            params: Map<ParamName, Value> = emptyMap(),
            declarations: List<ResolvedState> = emptyList(),
        ): EvalScope = ScreenEvalScope(declarations, page, app, params, Evaluator())

        fun store(vararg slots: Pair<StateId, Value>): SnapshotStateStore =
            SnapshotStateStore.seeded(
                slots.map { (id, value) ->
                    ResolvedState(StateDecl(id = id, name = id.value, type = TypeRef.Int32, initial = value), null)
                },
            )

        fun doubling(): ResolvedState {
            val target =
                RefTarget.State(count)
            val body =
                Expr.Binary(BinaryOp.Add, Expr.Ref(target), Expr.Const(Value.Int32(1)))
            val typed =
                TypedExpr(body, ExprType.Of(TypeRef.Int32), setOf(target))

            return ResolvedState(
                StateDecl(id = doubled, name = "doubled", type = TypeRef.Int32, derived = body),
                typed,
            )
        }

        test("a held page declaration resolves") {
            val scope =
                scopeOf(page = store(count to Value.Int32(3)))

            scope.read(RefTarget.State(count)) shouldBe Value.Int32(3)
        }

        test("a held app declaration resolves through the environment's store") {
            val scope =
                scopeOf(app = store(count to Value.Int32(3)))

            scope.read(RefTarget.State(count)) shouldBe Value.Int32(3)
        }

        test("the page store answers before the app store for one id") {
            val scope =
                scopeOf(store(count to Value.Int32(3)), store(count to Value.Int32(9)))

            scope.read(RefTarget.State(count)) shouldBe Value.Int32(3)
        }

        test("a derived declaration is computed, not stored") {
            val page =
                store(count to Value.Int32(3))
            val scope =
                scopeOf(page, declarations = listOf(doubling()))

            scope.read(RefTarget.State(doubled)) shouldBe Value.Int32(4)
            page.get(doubled).shouldBeNull()
        }

        test("a derived read reflects the write it depends on") {
            val page =
                store(count to Value.Int32(3))
            val scope =
                scopeOf(page, declarations = listOf(doubling()))
            page.set(count, Value.Int32(10))

            scope.read(RefTarget.State(doubled)) shouldBe Value.Int32(11)
        }

        test("a derived declaration in the app scope is computed too") {
            val scope =
                scopeOf(
                    app = store(count to Value.Int32(5)),
                    declarations = listOf(doubling()),
                )

            scope.read(RefTarget.State(doubled)) shouldBe Value.Int32(6)
        }

        test("a seeded param resolves") {
            val scope =
                scopeOf(params = mapOf(ParamName("title") to Value.Str("Hi")))

            scope.read(RefTarget.Param(ParamName("title"))) shouldBe Value.Str("Hi")
        }

        test("an unknown param refuses naming it") {
            val scope =
                scopeOf()

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Param(ParamName("title")))
                }

            ("title" in failure.message.orEmpty()) shouldBe true
        }

        test("an event arg refuses outside a handler") {
            val failure =
                shouldThrow<IllegalStateException> {
                    scopeOf().read(RefTarget.EventArg("value"))
                }

            ("Phase 7" in failure.message.orEmpty()) shouldBe true
        }

        test("an item ref refuses outside an iterating slot's children") {
            val failure =
                shouldThrow<IllegalStateException> {
                    scopeOf().read(RefTarget.Item("item"))
                }

            ("Iteration variable 'item'" in failure.message.orEmpty()) shouldBe true
        }

        test("a declaration nothing holds refuses rather than answering null") {
            val failure =
                shouldThrow<IllegalStateException> {
                    scopeOf().read(RefTarget.State(count))
                }

            ("s_count" in failure.message.orEmpty()) shouldBe true
        }
    })
