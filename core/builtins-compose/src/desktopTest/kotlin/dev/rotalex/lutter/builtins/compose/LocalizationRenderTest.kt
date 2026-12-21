package dev.rotalex.lutter.builtins.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * One document across locales: the counted form follows the locale's plural
 * rules, and an Arabic locale mirrors the row the English one reads left to
 * right — with no regeneration, the environment's locale is the only input.
 */
@OptIn(ExperimentalTestApi::class)
class LocalizationRenderTest {
    @Test
    fun `plurals follow the locale and rows mirror under an RTL locale`() =
        runComposeUiTest {
            val schema = BuiltinEngine.schema()
            val document =
                buildDocument("Loc") {
                    resource("r_items", "items", ResourceKind.Plural) {
                        variant(
                            emptySet(),
                            ResourceSource.Text(""),
                            plurals =
                                mapOf(
                                    PluralCategory.One to "1 item",
                                    PluralCategory.Other to "%1\$d items",
                                ),
                        )
                        variant(
                            setOf(Qualifier.Locale("ar")),
                            ResourceSource.Text(""),
                            plurals =
                                mapOf(
                                    PluralCategory.Zero to "ar-zero",
                                    PluralCategory.One to "ar-one",
                                    PluralCategory.Two to "ar-two",
                                    PluralCategory.Few to "ar-few",
                                    PluralCategory.Many to "ar-many",
                                    PluralCategory.Other to "ar-other",
                                ),
                        )
                    }
                    page("Home", route = "home") {
                        node("core.Row", id = NodeId("n_row")) {
                            val one =
                                node("m3.Text", id = NodeId("n_one")) {
                                    prop("text", Value.Plural("r_items", 1))
                                }
                            val five =
                                node("m3.Text", id = NodeId("n_five")) {
                                    prop("text", Value.Plural("r_items", 5))
                                }
                            slot("children", listOf(one, five))
                        }
                    }
                }
            val resolved = BuiltinEngine.resolve(schema, document)
            val runtime = BuiltinEngine.runtime(schema)
            var locale by mutableStateOf("en")

            setContent {
                UiApp(
                    runtime,
                    resolved,
                    RuntimeEnvironment(
                        navigator = BackStackNavigator(document.app.startPage),
                        resources = DocumentResources(document.resources),
                        locale = locale,
                    ),
                )
            }

            onNodeWithText("1 item").assertExists()
            onNodeWithText("5 items").assertExists()
            val englishFirst: Float = onNodeWithText("1 item").fetchSemanticsNode().positionInRoot.x
            val englishSecond: Float = onNodeWithText("5 items").fetchSemanticsNode().positionInRoot.x
            assertTrue(englishFirst < englishSecond, "en row reads left to right: $englishFirst !< $englishSecond")

            locale = "ar"
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("ar-one").fetchSemanticsNodes().isNotEmpty() }
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("ar-few").fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("ar-one").assertExists()
            onNodeWithText("ar-few").assertExists()
            val arabicFirst: Float = onNodeWithText("ar-one").fetchSemanticsNode().positionInRoot.x
            val arabicSecond: Float = onNodeWithText("ar-few").fetchSemanticsNode().positionInRoot.x
            assertTrue(arabicFirst > arabicSecond, "ar row mirrors: $arabicFirst !> $arabicSecond")
        }
}
