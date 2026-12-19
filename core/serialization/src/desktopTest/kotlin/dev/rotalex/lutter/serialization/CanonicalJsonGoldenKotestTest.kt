package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.testsupport.Golden
import dev.rotalex.lutter.testsupport.classpathGoldenSource
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The canonical golden as a Kotest spec, mirroring
 * `CanonicalJsonGoldenTest` assertion for assertion: golden JSON
 * files identical on every target.
 *
 * Ninth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class CanonicalJsonGoldenKotestTest :
    FunSpec({

        val document =
            UiDocument(
                meta = DocumentMeta("Counter"),
                app = AppSpec(packageName = "com.example.counter", startPage = PageId("p_home")),
                pages =
                    mapOf(
                        PageId("p_home") to
                            Page(
                                id = PageId("p_home"),
                                name = "HomeScreen",
                                route = "/home",
                                root = NodeId("n_root"),
                            ),
                    ),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY
                        .with(
                            Node(
                                id = NodeId("n_total"),
                                type = ComponentType("m3.Text"),
                                props =
                                    mapOf(
                                        PropertyKey("text") to PropertyValue.Const(Value.Str("Total")),
                                    ),
                            ),
                        ).with(
                            Node(
                                id = NodeId("n_root"),
                                type = ComponentType("core.Column"),
                                props =
                                    mapOf(
                                        PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
                                        PropertyKey("spacing") to PropertyValue.Const(Value.Dp(0.1f)),
                                        PropertyKey("padding") to PropertyValue.Const(Value.Dp(16.5f)),
                                    ),
                                modifiers =
                                    listOf(
                                        ModifierEntry(
                                            type = ModifierType("layout.padding"),
                                            args = mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(16f))),
                                        ),
                                        ModifierEntry(type = ModifierType("layout.background")),
                                    ),
                                slots = mapOf(SlotName("children") to listOf(NodeId("n_total"))),
                            ),
                        ),
            )
        val golden = "goldens/counter-document.golden"
        val canonicalNumber = Regex("""-?\d+(\.\d{1,4})?""")

        fun goldenText(): String = Golden.read(golden, classpathGoldenSource())

        fun unsortedObjects(
            element: JsonElement,
            path: String,
        ): List<String> {
            val violations = mutableListOf<String>()
            when (element) {
                is JsonObject -> {
                    val keys = element.keys.toList()
                    val expected = keys.sorted()
                    if (keys != expected) violations += "$path: keys are $keys, not $expected"
                    element.forEach { (key, value) -> violations += unsortedObjects(value, "$path.$key") }
                }

                is JsonArray -> {
                    element.forEachIndexed { index, value ->
                        violations += unsortedObjects(value, "$path[$index]")
                    }
                }

                is JsonPrimitive -> {
                    Unit
                }
            }

            return violations
        }

        fun nonCanonicalNumbers(
            element: JsonElement,
            path: String,
        ): List<String> {
            val violations = mutableListOf<String>()
            when (element) {
                is JsonObject -> {
                    element.forEach { (key, value) ->
                        violations += nonCanonicalNumbers(value, "$path.$key")
                    }
                }

                is JsonArray -> {
                    element.forEachIndexed { index, value ->
                        violations += nonCanonicalNumbers(value, "$path[$index]")
                    }
                }

                is JsonPrimitive -> {
                    if (element !is JsonNull && !element.isString && !canonicalNumber.matches(element.content)) {
                        violations += "$path: '$element' is not a canonical number"
                    }
                }
            }

            return violations
        }

        test("the canonical envelope of a document is the committed golden") {
            Golden.assertEquals(golden, JsonDocumentCodec.encode(document).decodeToString(), classpathGoldenSource())
        }

        test("the golden's own object keys are sorted at every depth") {
            val unsorted =
                unsortedObjects(LutterJson.parseToJsonElement(goldenText()), "$")

            unsorted shouldBe emptyList<String>()
        }

        test("the golden's own numbers are canonical, with no widened float and no exponent") {
            val nonCanonical =
                nonCanonicalNumbers(LutterJson.parseToJsonElement(goldenText()), "$")

            nonCanonical shouldBe emptyList<String>()
        }
    })
