package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.CanvasPane
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.model.type.TypeRef
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CanvasMiddlePanTest {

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

    @Test
    fun `a middle-button drag pans the canvas`() = runComposeUiTest {
        val schema = editorSchema()
        val session = session()
        val document = session.document
        val resolved: ResolvedDocument = Analyzer(schema).analyze(document).resolved
            ?: error("the fixture must resolve")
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

        setContent {
            MaterialTheme {
                CanvasPane(session = session, runtime = runtime, state = state)
            }
        }

        val before = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot.center
        onNodeWithTag("canvas-surface").performMouseInput {
            moveTo(Offset(120f, 120f))
            buttonDown(MouseButton.Middle)
            moveTo(Offset(180f, 120f))
            buttonUp(MouseButton.Middle)
        }
        val after = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot.center

        assertTrue(before.x != after.x, "the middle-button drag should pan the canvas")
    }

    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }
}
