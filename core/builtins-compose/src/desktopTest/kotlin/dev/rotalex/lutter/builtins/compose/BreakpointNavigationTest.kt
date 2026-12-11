package dev.rotalex.lutter.builtins.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.model.doc.BreakpointClass
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import kotlin.test.Test

/**
 * One breakpointed two-page document across a resize: the bar answers below the
 * expanded row and the rail from it up, each replacing the other.
 */
@OptIn(ExperimentalTestApi::class)
class BreakpointNavigationTest {

    @Test
    fun `the rail replaces the bar when the window widens past expanded`() = runComposeUiTest {
        val schema = BuiltinEngine.schema()
        val document = buildDocument("BreakpointNav") {
            page("Home", route = "home") {
                node("m3.Text", id = NodeId("n_home")) { prop("text", Value.Str("Home page")) }
            }
            page("Settings", route = "settings") {
                node("m3.Text", id = NodeId("n_settings")) {
                    prop("text", Value.Str("Settings page"))
                }
            }
            breakpoints {
                row(BreakpointClass.Compact) {}
                row(BreakpointClass.Expanded) {}
            }
        }
        val resolved = BuiltinEngine.resolve(schema, document)
        val runtime = BuiltinEngine.runtime(schema)
        var width by mutableStateOf(400.dp)

        setContent {
            Box(Modifier.width(width)) {
                UiApp(
                    runtime,
                    resolved,
                    RuntimeEnvironment(navigator = BackStackNavigator(document.app.startPage)),
                )
            }
        }

        onNodeWithTag("nav-bar").assertExists()
        onNodeWithTag("nav-rail").assertDoesNotExist()

        width = 1000.dp
        waitForIdle()

        onNodeWithTag("nav-rail").assertExists()
        onNodeWithTag("nav-bar").assertDoesNotExist()
    }
}
