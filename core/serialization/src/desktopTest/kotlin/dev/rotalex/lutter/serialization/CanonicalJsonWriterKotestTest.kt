package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonNull

/**
 * The canonical writer contract as a Kotest spec, mirroring
 * `CanonicalJsonWriterTest` assertion for assertion: sorted keys,
 * model-order arrays, verbatim scalars.
 *
 * First file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class CanonicalJsonWriterKotestTest :
    FunSpec({

        test("object keys are emitted in sorted order at every depth") {
            val input =
                LutterJson.parseToJsonElement(
                    """{"zebra":1,"apple":{"y":true,"b":false},"mango":[3,2]}""",
                )
            val expected =
                "{\n  \"apple\": {\n    \"b\": false,\n    \"y\": true\n  },\n" +
                    "  \"mango\": [\n    3,\n    2\n  ],\n  \"zebra\": 1\n}\n"

            CanonicalJsonWriter.write(input) shouldBe expected
        }

        test("empty structures stay inline and every text ends with a newline") {
            CanonicalJsonWriter.write(LutterJson.parseToJsonElement("{}")) shouldBe "{}\n"
            CanonicalJsonWriter.write(LutterJson.parseToJsonElement("[]")) shouldBe "[]\n"
            CanonicalJsonWriter.write(JsonNull) shouldBe "null\n"
        }

        test("whole numbers write without a decimal point") {
            CanonicalJsonWriter.encode(Value.serializer(), Value.Dp(16f)) shouldBe
                "{\n  \"type\": \"dp\",\n  \"v\": 16\n}\n"
            CanonicalJsonWriter.encode(Value.serializer(), Value.Dp(16.5f)) shouldBe
                "{\n  \"type\": \"dp\",\n  \"v\": 16.5\n}\n"

            shouldThrow<IllegalArgumentException> {
                CanonicalJsonWriter.encode(Value.serializer(), Value.Dp(Float.NaN))
            }
        }
    })
