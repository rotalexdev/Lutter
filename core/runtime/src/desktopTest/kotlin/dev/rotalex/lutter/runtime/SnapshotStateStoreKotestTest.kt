package dev.rotalex.lutter.runtime

import dev.rotalex.lutter.analysis.resolved.ResolvedState
import dev.rotalex.lutter.interpreter.StateWriter
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * The snapshot state store as a Kotest spec, mirroring
 * `SnapshotStateStoreTest` assertion for assertion: one slot per
 * held declaration, a write the next read sees, and no slot at all
 * for a declaration that computes on read.
 *
 * Sixth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SnapshotStateStoreKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val doubled: StateId = StateId("s_doubled")

        fun storeOf(vararg declarations: ResolvedState): SnapshotStateStore =
            SnapshotStateStore.seeded(declarations.toList())

        fun held(
            id: StateId,
            name: String,
            type: TypeRef,
            initial: Value? = null,
        ): ResolvedState = ResolvedState(StateDecl(id = id, name = name, type = type, initial = initial), null)

        fun doublingOf(
            id: StateId,
            name: String,
            reads: StateId,
        ): ResolvedState {
            val target =
                RefTarget.State(reads)
            val body =
                Expr.Binary(BinaryOp.Add, Expr.Ref(target), Expr.Const(Value.Int32(1)))
            val typed =
                TypedExpr(body, ExprType.Of(TypeRef.Int32), setOf(target))

            return ResolvedState(
                StateDecl(id = id, name = name, type = TypeRef.Int32, derived = body),
                typed,
            )
        }

        test("a seeded declaration holds its initial value") {
            val store =
                storeOf(held(count, "count", TypeRef.Int32, Value.Int32(3)))

            store.get(count) shouldBe Value.Int32(3)
        }

        test("a write is what the next read answers") {
            val store: SnapshotStateStore =
                storeOf(held(count, "count", TypeRef.Int32, Value.Int32(3)))
            store.set(count, Value.Int32(4))

            store.get(count) shouldBe Value.Int32(4)
        }

        test("a second write replaces the first") {
            val store: SnapshotStateStore =
                storeOf(held(count, "count", TypeRef.Int32, Value.Int32(3)))
            store.set(count, Value.Int32(4))
            store.set(count, Value.Int32(5))

            store.get(count) shouldBe Value.Int32(5)
        }

        test("a held declaration with no initial holds nothing, so a read is null") {
            val store =
                storeOf(held(count, "count", TypeRef.Int32))

            store.get(count).shouldBeNull()
        }

        test("a derived declaration is given no slot") {
            val store =
                storeOf(doublingOf(doubled, "doubled", count))

            store.get(doubled).shouldBeNull()
        }

        test("writing a derived declaration refuses rather than replacing its body") {
            val store: StateWriter =
                storeOf(doublingOf(doubled, "doubled", count))

            val failure =
                shouldThrow<IllegalStateException> {
                    store.set(doubled, Value.Int32(2))
                }

            ("derived" in failure.message.orEmpty()) shouldBe true
        }

        test("writing an undeclared id refuses rather than minting a slot") {
            val store: StateWriter =
                storeOf(held(count, "count", TypeRef.Int32, Value.Int32(3)))

            val failure =
                shouldThrow<IllegalStateException> {
                    store.set(doubled, Value.Int32(2))
                }

            ("No state declaration" in failure.message.orEmpty()) shouldBe true
        }

        test("the empty store holds nothing and refuses every write") {
            SnapshotStateStore.Empty.get(count).shouldBeNull()
            shouldThrow<IllegalStateException> {
                SnapshotStateStore.Empty.set(count, Value.Int32(1))
            }
        }

        test("the environment's app state takes this store, the empty marker being gone") {
            val store =
                storeOf(held(count, "count", TypeRef.Int32, Value.Int32(3)))

            val environment =
                RuntimeEnvironment(StubNavigator, appState = store)

            environment.appState.get(count) shouldBe Value.Int32(3)
        }
    })

/** Shared stub navigator for the state store spec above. */
private object StubNavigator : Navigator {
    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ): Unit = Unit

    override fun back(): Boolean = false
}
