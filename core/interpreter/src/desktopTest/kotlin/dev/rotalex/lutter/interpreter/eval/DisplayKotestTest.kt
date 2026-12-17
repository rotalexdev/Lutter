package dev.rotalex.lutter.interpreter.eval

import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * Template display strings as a Kotest spec, mirroring
 * `DisplayTest` assertion for assertion: four template part types
 * have exactly one text each, and a fifth has none.
 *
 * Fifth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class DisplayKotestTest :
    FunSpec({

        test("the four permitted parts each have their own text") {
            Value.Str("Hi").toDisplayString() shouldBe "Hi"
            Value.Int32(3).toDisplayString() shouldBe "3"
            Value.Int64(4_000_000_000_000_000_001L).toDisplayString() shouldBe "4000000000000000001"
            Value.Bool(true).toDisplayString() shouldBe "true"
            Value.Bool(false).toDisplayString() shouldBe "false"
        }

        test("an integer past a double's exact range prints every digit") {
            val past: Long =
                4_000_000_000_000_000_001L

            (past > SPEC_MAX_EXACT_DOUBLE) shouldBe true
            Value.Int64(past).toDisplayString() shouldBe past.toString()
        }

        test("a floating part has no text and names the num format function") {
            val failure =
                shouldThrow<IllegalStateException> {
                    Value.Float64(1.5).toDisplayString()
                }

            val message =
                failure.message.orEmpty()

            ("num.format" in message) shouldBe true
            ("str, i32, i64 and bool" in message) shouldBe true
        }

        test("a value outside the four refuses naming the four") {
            shouldThrow<IllegalStateException> {
                Value.Dp(8f).toDisplayString()
            }
            shouldThrow<IllegalStateException> {
                Value.Null.toDisplayString()
            }
        }
    })

/** `2^53`: the largest integer a `Double` holds exactly. */
private const val SPEC_MAX_EXACT_DOUBLE: Double = 9007199254740992.0
