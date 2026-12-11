package dev.rotalex.lutter.builtins.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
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
import kotlin.test.assertEquals

/**
 * The same breakpointed document at three widths: slots appear by row, and the
 * expanded row's text override wins over the base value.
 */
@OptIn(ExperimentalTestApi::class)
class BreakpointRenderTest {

    @Test
    fun `the same document renders by width`() = runComposeUiTest {
        val schema = BuiltinEngine.schema()
        val document = buildDocument("Breakpoints") {
            page("Home", route = "home") {
                node("m3.Scaffold", id = NodeId("n_root")) {
                    val top = node("m3.Text") { prop("text", Value.Str("Top bar")) }
                    val body = node("m3.Text", id = NodeId("n_body")) {
                        prop("text", Value.Str("Body only"))
                    }
                    val fab = node("m3.Text") { prop("text", Value.Str("Add")) }
                    slot("topBar", listOf(top))
                    slot("content", listOf(body))
                    slot("fab", listOf(fab))
                }
            }
            breakpoints {
                row(BreakpointClass.Compact) {
                    select(NodeId("n_root"), "content")
                }
                row(BreakpointClass.Expanded) {
                    select(NodeId("n_root"), "topBar")
                    select(NodeId("n_root"), "content")
                    replace(NodeId("n_body"), "text", Value.Str("Wide body"))
                }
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

        fun count(text: String): Int = onAllNodes(hasText(text)).fetchSemanticsNodes().size

        assertEquals(1, count("Body only"), "compact shows the base text")
        assertEquals(0, count("Top bar"), "compact hides the top bar slot")
        assertEquals(0, count("Add"), "compact hides the fab slot")

        width = 700.dp
        waitForIdle()
        assertEquals(0, count("Top bar"), "medium inherits the compact selection")

        width = 1000.dp
        waitForIdle()
        assertEquals(1, count("Top bar"), "expanded shows the top bar slot")
        assertEquals(1, count("Wide body"), "expanded override wins over the base text")
        assertEquals(0, count("Body only"), "base text is overridden at expanded")
        assertEquals(0, count("Add"), "expanded selection still excludes the fab slot")
    }
}
