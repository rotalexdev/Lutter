package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The binding wire form as a Kotest spec, mirroring `CodegenBindingTest`
 * assertion for assertion.
 *
 * Fifth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class CodegenBindingKotestTest :
    FunSpec({

        val call: CodegenBinding.ComposeCall =
            CodegenBinding.ComposeCall(
                function = KotlinSymbol("androidx.compose.material3", "Text"),
                params =
                    listOf(
                        ParamBinding(
                            param = "text",
                            from = listOf(PropertyKey("text")),
                            positional = Positional.WhenSole,
                        ),
                        ParamBinding(
                            param = "verticalArrangement",
                            from = listOf(PropertyKey("spacing"), PropertyKey("verticalArrangement")),
                            emit =
                                ValueEmit.Cases(
                                    listOf(
                                        EmitCase(
                                            setOf(PropertyKey("spacing")),
                                            "Arrangement.spacedBy({spacing})",
                                            listOf(KotlinSymbol("androidx.compose.foundation.layout", "Arrangement")),
                                        ),
                                    ),
                                ),
                        ),
                    ),
                events =
                    listOf(EventBinding(EventKey("onClick"), "onClick", listOf("it"))),
                slots =
                    listOf(
                        SlotBinding(
                            SlotName("content"),
                            LambdaTarget.NamedParam("content"),
                            KotlinSymbol("androidx.compose.foundation.layout", "ColumnScope"),
                        ),
                    ),
            )

        fun tagOf(text: String): String =
            Json
                .parseToJsonElement(text)
                .jsonObject
                .getValue("type")
                .jsonPrimitive.content

        test("the three variants carry their tags through the base type") {
            val cases: List<Pair<CodegenBinding, String>> =
                listOf(
                    call to "composeCall",
                    CodegenBinding.Custom(EmitterId("custom.text")) to "custom",
                    CodegenBinding.Intrinsic to "intrinsic",
                )
            cases.size shouldBe 3

            for ((binding, tag) in cases) {
                val text =
                    Json.encodeToString<CodegenBinding>(binding)

                tagOf(text) shouldBe tag
                Json.decodeFromString<CodegenBinding>(text) shouldBe binding
            }
        }

        test("a full compose call round trips") {
            val text =
                Json.encodeToString<CodegenBinding>(call)

            Json.decodeFromString<CodegenBinding>(text) shouldBe call
            (tagOf(text) == "composeCall") shouldBe true
        }

        test("the pin is load-bearing an unpinned encode loses the tag") {
            val pinned =
                Json.encodeToString<CodegenBinding>(CodegenBinding.Intrinsic)
            val unpinned =
                Json.encodeToString(CodegenBinding.Intrinsic)

            ("\"type\":\"intrinsic\"" in pinned) shouldBe true
            ("\"type\"" in unpinned) shouldBe false
        }

        test("an unknown tag fails instead of decoding") {
            shouldThrow<SerializationException> {
                Json.decodeFromString<CodegenBinding>("""{"type":"nope"}""")
            }
        }

        test("blank emitter and scope ids fail at construction") {
            shouldThrow<IllegalArgumentException> { EmitterId("") }
            shouldThrow<IllegalArgumentException> { ScopeId("  ") }
            EmitterId("custom.text").toString() shouldBe "custom.text"
        }

        test("every value emit and lambda target spells its tag") {
            val emits: List<Pair<ValueEmit, String>> =
                listOf(
                    ValueEmit.Direct to "direct",
                    ValueEmit.Cases(emptyList()) to "cases",
                )
            val targets: List<Pair<LambdaTarget, String>> =
                listOf(
                    LambdaTarget.Trailing to "trailing",
                    LambdaTarget.NamedParam("content") to "namedParam",
                )
            emits.size shouldBe 2
            targets.size shouldBe 2

            for ((emit, tag) in emits) {
                tagOf(Json.encodeToString<ValueEmit>(emit)) shouldBe tag
            }
            for ((target, tag) in targets) {
                tagOf(Json.encodeToString<LambdaTarget>(target)) shouldBe tag
            }
        }
    })
