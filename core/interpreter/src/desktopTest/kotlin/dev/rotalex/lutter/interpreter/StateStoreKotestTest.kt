package dev.rotalex.lutter.interpreter

import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * The map state store as a Kotest spec, mirroring `StateStoreTest`
 * assertion for assertion: writes round-trip; unknown ids read as
 * null rather than a default.
 *
 * Second file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class StateStoreKotestTest :
    FunSpec({

        val id: StateId = StateId("s_count")

        test("a write reads back the same value") {
            val store: MapStateStore =
                MapStateStore()
            store.set(id, Value.Int32(3))

            store.get(id) shouldBe Value.Int32(3)
        }

        test("a later write replaces the earlier value") {
            val store: MapStateStore =
                MapStateStore()
            store.set(id, Value.Int32(3))
            store.set(id, Value.Int32(4))

            store.get(id) shouldBe Value.Int32(4)
        }

        test("an unknown state reads as null") {
            val store: MapStateStore =
                MapStateStore()

            store.get(id).shouldBeNull()
        }

        test("seeds carry their initial values") {
            val store: MapStateStore =
                MapStateStore(mapOf(id to Value.Str("Hi")))

            store.get(id) shouldBe Value.Str("Hi")
        }
    })
