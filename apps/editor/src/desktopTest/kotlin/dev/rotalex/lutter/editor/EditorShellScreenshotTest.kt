package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.renderComposeScene
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * The shell itself as a PNG, so a CI run leaves something a human can look at.
 *
 * `EditorShell` is the exact composable the desktop and Android hosts draw — not a stand-in:
 * if this renders wrongly, the window renders wrongly. Headless through `renderComposeScene`,
 * the same property the sample's screenshot test relies on, and the file lands in
 * `build/screenshots`, which the check workflow already uploads beside the smoke screenshot.
 */
@OptIn(ExperimentalComposeUiApi::class)
class EditorShellScreenshotTest {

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
        const val WIDTH: Int = 1400
        const val HEIGHT: Int = 850
        const val OUTPUT_DIR: String = "build/screenshots"
    }

    @Test
    fun `the shell renders expanded with its panes`() {
        val output = File(OUTPUT_DIR).apply { mkdirs() }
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

        val image: Image = renderComposeScene(width = WIDTH, height = HEIGHT) {
            LutterTheme {
                Surface {
                    EditorShell(session, preview, runtime, save = null)
                }
            }
        }

        val bytes: ByteArray = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        output.resolve("editor-shell.png").writeBytes(bytes)
        assertTrue(image.width > 0 && image.height > 0, "the shell rendered empty")
        assertTrue(bytes.isNotEmpty(), "the shell screenshot encoded to nothing")
    }
}
