package dev.rotalex.lutter.interpreter

import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * Constant property values as a Kotest spec, mirroring
 * `ConstantValueTest` assertion for assertion: constants resolve,
 * wrapped or not; anything else needs the evaluator.
 *
 * Third file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ConstantValueKotestTest :
    FunSpec({

        test("a direct constant resolves") {
            PropertyValue.Const(Value.Str("Hi")).constantOrNull() shouldBe Value.Str("Hi")
        }

        test("a computed constant resolves without the evaluator") {
            val value: PropertyValue =
                PropertyValue.Computed(Expr.Const(Value.Int32(3)))

            value.constantOrNull() shouldBe Value.Int32(3)
        }

        test("a state read needs the evaluator") {
            val value: PropertyValue =
                PropertyValue.Computed(Expr.Ref(RefTarget.State(StateId("s_count"))))

            value.constantOrNull().shouldBeNull()
        }

        test("a composite needs the evaluator even over constants") {
            val value: PropertyValue =
                PropertyValue.Computed(
                    Expr.Template(listOf(Expr.Const(Value.Str("Hi")))),
                )

            value.constantOrNull().shouldBeNull()
        }
    })
