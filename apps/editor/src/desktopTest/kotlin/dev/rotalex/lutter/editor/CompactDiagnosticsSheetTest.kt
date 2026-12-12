package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.runtime.UiRuntime
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CompactDiagnosticsSheetTest {

    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }

    private object PanelRenderer : ComponentRenderer {
        @Composable
        override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
            Column { scope.RenderSlot(node, CHILDREN) }
        }
    }

    private object LabelRenderer : ComponentRenderer {
        @Composable
        override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
            androidx.compose.material3.Text(scope.props(node)[TextProp] ?: "")
        }
    }

    @Test
    fun `the diagnostics toggle opens the sheet on a narrow canvas`() = runComposeUiTest {
        val schema = editorSchema()
        val session = session()
        val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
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
            LutterTheme {
                Surface(Modifier.size(390.dp, 700.dp)) {
                    EditorShell(session = session, preview = preview, runtime = runtime, save = null)
                }
            }
        }

        onNodeWithContentDescription("More options").performClick()
        onNodeWithTag("diagnostics-menu-item").performClick()
        onNodeWithText("No diagnostics — this document analyzes clean.").assertExists()
    }
}
