package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.model.doc.BreakpointClass
import dev.rotalex.lutter.model.doc.BreakpointRow
import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.editor.ui.CanvasPane
import kotlin.test.Test

/**
 * A pinned window class previews its own breakpoint row on a canvas narrower
 * than that class: the override the expanded row owns shows at 300dp wide.
 */
@OptIn(ExperimentalTestApi::class)
class CanvasPaneBreakpointTest {

    @Test
    fun `pinning expanded forces the expanded row on a narrow canvas`() = runComposeUiTest {
        val schema = editorSchema()
        val document = editorDocument().copy(
            breakpoints = BreakpointSet(
                listOf(
                    BreakpointRow(
                        BreakpointClass.Compact,
                        propertyOverrides = override("Compact hello"),
                    ),
                    BreakpointRow(
                        BreakpointClass.Expanded,
                        propertyOverrides = override("Wide hello"),
                    ),
                ),
            ),
        )
        val resolved: ResolvedDocument = Analyzer(schema).analyze(document).resolved
            ?: error("the breakpoint fixture must resolve")
        val state = PreviewState.Rendered(document, resolved, PreviewOrigin.Session)
        val runtime = UiRuntime(
            RendererRegistryBuilder()
                .apply {
                    register(PANEL, PanelRenderer)
                    register(LABEL, LabelRenderer)
                }
                .build(),
            ModifierApplierRegistryBuilder().build(),
            Implementations.None,
            schema,
        )
        var pinned by mutableStateOf<EditorWindowClass?>(null)

        setContent {
            MaterialTheme {
                CanvasPane(
                    session = session(document),
                    runtime = runtime,
                    state = state,
                    modifier = Modifier.width(300.dp),
                    onMeasured = {},
                    pinnedWindowClass = pinned,
                )
            }
        }

        onNodeWithText("Compact hello").assertExists()
        onNodeWithText("Wide hello").assertDoesNotExist()

        pinned = EditorWindowClass.Expanded
        waitForIdle()

        onNodeWithText("Wide hello").assertExists()
        onNodeWithText("Compact hello").assertDoesNotExist()
        onNodeWithText("Hello").assertDoesNotExist()
    }

    private fun override(text: String) = mapOf(LEAF to mapOf(TEXT to PropertyValue.Const(Value.Str(text))))

    private object PanelRenderer : ComponentRenderer {
        @Composable
        override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
            Column { scope.RenderSlot(node, CHILDREN) }
        }
    }

    private object LabelRenderer : ComponentRenderer {
        @Composable
        override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
            Text(scope.props(node)[TextProp] ?: "")
        }
    }

    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }
}
