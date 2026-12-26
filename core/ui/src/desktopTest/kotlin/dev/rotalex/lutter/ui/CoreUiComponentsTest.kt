package dev.rotalex.lutter.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The shared primitives behave as their contracts say: the overflow opens its menu and
 * closes it through the action, and an expandable row shows its content only expanded.
 */
@OptIn(ExperimentalTestApi::class)
class CoreUiComponentsTest {
    @Test
    fun `the overflow button opens its menu and an item click runs and closes`() =
        runComposeUiTest {
            var chosen: String? = null
            setContent {
                MaterialTheme {
                    OverflowMenuButton(tag = "overflow", description = "Actions") { close ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Remove") },
                            onClick = {
                                chosen = "remove"
                                close()
                            },
                            modifier = Modifier.testTag("overflow-remove"),
                        )
                    }
                }
            }

            onNodeWithTag("overflow").performClick()
            waitForIdle()
            onNodeWithTag("overflow-remove").performClick()
            waitForIdle()

            assertEquals("remove", chosen)
            onNodeWithTag("overflow-remove").assertDoesNotExist()
        }

    @Test
    fun `an expandable row shows its content only while expanded`() =
        runComposeUiTest {
            setContent {
                var expanded: Boolean by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        false,
                    )
                }
                MaterialTheme {
                    ExpandableRow(
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                        header = { Text("Header", modifier = Modifier.testTag("header")) },
                    ) {
                        Text("Body")
                    }
                }
            }

            onNodeWithText("Body").assertDoesNotExist()
            onNodeWithText("Header").performClick()
            waitForIdle()
            assertTrue(expanded)
            onNodeWithText("Body").assertExists()
        }
}
