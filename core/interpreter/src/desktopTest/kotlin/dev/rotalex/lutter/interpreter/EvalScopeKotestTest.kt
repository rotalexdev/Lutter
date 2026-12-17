package dev.rotalex.lutter.interpreter

import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The eval scope as a Kotest spec, mirroring `EvalScopeTest`
 * assertion for assertion: state and params resolve, a handler's
 * scope adds the event's arguments, and everything else refuses
 * with a reason.
 *
 * Eleventh file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class EvalScopeKotestTest :
    FunSpec({

        val stateId: StateId = StateId("s_count")

        fun handlerScope(args: Map<String, Value>): EvalScope =
            EventArgScope(MapEvalScope(MapStateStore(mapOf(stateId to Value.Int32(3)))), args)

        test("a seeded state resolves") {
            val scope: EvalScope =
                MapEvalScope(MapStateStore(mapOf(stateId to Value.Int32(3))))

            scope.read(RefTarget.State(stateId)) shouldBe Value.Int32(3)
        }

        test("a written state resolves") {
            val store: MapStateStore =
                MapStateStore()
            store.set(stateId, Value.Bool(true))

            MapEvalScope(store).read(RefTarget.State(stateId)) shouldBe Value.Bool(true)
        }

        test("an unknown state refuses naming the id") {
            val scope: EvalScope =
                MapEvalScope(MapStateStore())

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.State(stateId))
                }

            ("s_count" in failure.message.orEmpty()) shouldBe true
        }

        test("a seeded param resolves") {
            val scope: EvalScope =
                MapEvalScope(
                    MapStateStore(),
                    mapOf(ParamName("title") to Value.Str("Hi")),
                )

            scope.read(RefTarget.Param(ParamName("title"))) shouldBe Value.Str("Hi")
        }

        test("an unknown param refuses naming it") {
            val scope: EvalScope =
                MapEvalScope(MapStateStore())

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Param(ParamName("title")))
                }

            ("title" in failure.message.orEmpty()) shouldBe true
        }

        test("an event arg refuses outside a handler") {
            val scope: EvalScope =
                MapEvalScope(MapStateStore())

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.EventArg("value"))
                }

            ("Phase 7" in failure.message.orEmpty()) shouldBe true
        }

        test("an item ref refuses outside any frame") {
            val scope: EvalScope =
                MapEvalScope(MapStateStore())

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Item("item"))
                }

            ("Iteration variable 'item'" in failure.message.orEmpty()) shouldBe true
        }

        test("an item ref through a handler's scope still refuses") {
            val scope =
                handlerScope(mapOf("item" to Value.Int32(1)))

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Item("item"))
                }

            ("Iteration variable 'item'" in failure.message.orEmpty()) shouldBe true
        }

        test("the frame binds the item name and nothing else") {
            val scope =
                ItemScope(MapEvalScope(MapStateStore(mapOf(stateId to Value.Int32(3)))), "item", Value.Str("a"))

            scope.read(RefTarget.Item("item")) shouldBe Value.Str("a")
            scope.read(RefTarget.State(stateId)) shouldBe Value.Int32(3)
        }

        test("the frame answers only its own variable") {
            val scope =
                ItemScope(MapEvalScope(MapStateStore()), "row", Value.Str("a"))

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Item("item"))
                }

            ("Iteration variable 'item'" in failure.message.orEmpty()) shouldBe true
        }

        test("a nested frame's variable shadows the outer one") {
            val inner =
                ItemScope(MapEvalScope(MapStateStore()), "item", Value.Str("inner"))
            val outer =
                ItemScope(inner, "item", Value.Str("outer"))

            outer.read(RefTarget.Item("item")) shouldBe Value.Str("outer")
        }

        test("two frames at different names both resolve") {
            val silent =
                ItemScope(
                    ItemScope(MapEvalScope(MapStateStore()), "row", Value.Str("row")),
                    "item",
                    Value.Str("a"),
                )

            silent.read(RefTarget.Item("item")) shouldBe Value.Str("a")
            silent.read(RefTarget.Item("row")) shouldBe Value.Str("row")
        }

        test("an event arg resolves where a handler's scope binds it") {
            val scope =
                handlerScope(mapOf("value" to Value.Str("typed")))

            scope.read(RefTarget.EventArg("value")) shouldBe Value.Str("typed")
        }

        test("an event arg the handler's scope does not bind refuses naming it") {
            val scope =
                handlerScope(emptyMap())

            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.EventArg("value"))
                }

            ("value" in failure.message.orEmpty()) shouldBe true
        }

        test("a handler's scope reads the state its inner scope holds") {
            val scope =
                handlerScope(mapOf("value" to Value.Str("typed")))

            scope.read(RefTarget.State(stateId)) shouldBe Value.Int32(3)
        }

        test("the event-arg wrapper does not adjust the item binding its inner frame carries") {
            val scope =
                ItemScope(
                    handlerScope(mapOf("value" to Value.Str("typed"))),
                    "item",
                    Value.Str("a"),
                )

            scope.read(RefTarget.Item("item")) shouldBe Value.Str("a")
            scope.read(RefTarget.EventArg("value")) shouldBe Value.Str("typed")
            scope.read(RefTarget.State(stateId)) shouldBe Value.Int32(3)
        }
    })
