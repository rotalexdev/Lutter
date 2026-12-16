package dev.rotalex.lutter.runtime

import dev.rotalex.lutter.analysis.resolved.ResolvedState
import dev.rotalex.lutter.model.doc.Persistence
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * Persistent state as a Kotest spec, mirroring
 * `SnapshotStateStorePersistenceTest` assertion for assertion: a
 * `Persistence.Saveable` declaration is read back from and written
 * to a [PersistentStore], so a value outlives the store that held it.
 *
 * Seventh file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SnapshotStateStorePersistenceKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val page: PageId = PageId("p_home")

        fun storeOf(
            persistent: PersistentStore,
            page: PageId,
            vararg declarations: ResolvedState,
        ): SnapshotStateStore = SnapshotStateStore.seeded(declarations.toList(), store = persistent, scope = page.value)

        fun held(
            id: StateId,
            name: String,
            initial: Value? = null,
        ): ResolvedState = ResolvedState(StateDecl(id = id, name = name, type = TypeRef.Int32, initial = initial), null)

        fun saveable(
            id: StateId,
            name: String,
            initial: Value? = null,
        ): ResolvedState =
            ResolvedState(
                StateDecl(
                    id = id,
                    name = name,
                    type = TypeRef.Int32,
                    initial = initial,
                    persistence = Persistence.Saveable,
                ),
                null,
            )

        test("a saveable declaration a second store reads is the value the first store wrote") {
            val persistent =
                SpecMemoryPersistentStore()
            val before =
                storeOf(persistent, page, saveable(count, "count", Value.Int32(0)))
            before.set(count, Value.Int32(7))

            val after =
                storeOf(persistent, page, saveable(count, "count", Value.Int32(0)))

            after.get(count) shouldBe Value.Int32(7)
        }

        test("a saveable declaration nothing wrote still holds its initial") {
            val store =
                storeOf(SpecMemoryPersistentStore(), page, saveable(count, "count", Value.Int32(3)))

            store.get(count) shouldBe Value.Int32(3)
        }

        test("a declaration that is not saveable ignores what the store holds") {
            val persistent =
                SpecMemoryPersistentStore()
            val before =
                storeOf(persistent, page, saveable(count, "count", Value.Int32(0)))
            before.set(count, Value.Int32(7))

            val after =
                storeOf(persistent, page, held(count, "count", Value.Int32(1)))

            after.get(count) shouldBe Value.Int32(1)
        }

        test("a write to a declaration that is not saveable reaches no store") {
            val persistent =
                SpecMemoryPersistentStore()
            val store =
                storeOf(persistent, page, held(count, "count", Value.Int32(0)))

            store.set(count, Value.Int32(9))

            store.get(count) shouldBe Value.Int32(9)
            persistent.isEmpty() shouldBe true
        }

        test("the same declaration id in two scopes does not collide") {
            val persistent =
                SpecMemoryPersistentStore()
            val home =
                storeOf(persistent, page, saveable(count, "count", Value.Int32(0)))
            val settings =
                storeOf(persistent, PageId("p_settings"), saveable(count, "count", Value.Int32(0)))

            home.set(count, Value.Int32(1))

            home.get(count) shouldBe Value.Int32(1)
            settings.get(count) shouldBe Value.Int32(0)
        }

        test("a store handed nothing persists nothing") {
            val store =
                SnapshotStateStore.seeded(listOf(saveable(count, "count", Value.Int32(0))))

            store.set(count, Value.Int32(4))

            store.get(count) shouldBe Value.Int32(4)
            store.get(StateId("s_absent")).shouldBeNull()
        }
    })

/** The entries a host would keep somewhere a composition does not reach, held in memory here. */
private class SpecMemoryPersistentStore : PersistentStore {
    private val entries: MutableMap<String, Value> = mutableMapOf()

    override fun read(key: String): Value? = entries[key]

    override fun write(
        key: String,
        value: Value,
    ) {
        entries[key] = value
    }

    fun isEmpty(): Boolean = entries.isEmpty()

    fun keys(): Set<String> = entries.keys.toSet()
}
