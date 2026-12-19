package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test

/**
 * The desktop shell as a retained golden instead of a PNG nobody compares.
 *
 * `EditorShellScreenshotTest` keeps the human-inspectable dump; this test is the
 * one that fails on drift. The fake runtime is the screenshot test's own — a
 * panel and a label are all the shell needs to lay its panes out over — and the
 * session and schema are the shared fixtures every desktop suite reads. The
 * golden is recorded by the roborazzi workflow, never by hand, and the module's
 * `check` verifies against it through `verifyRoborazziDesktop`.
 */
class EditorShellGoldenTest {
    private object PanelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Column { scope.RenderSlot(node, CHILDREN) }
        }
    }

    private object LabelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Text(scope.props(node)[TextProp] ?: "")
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the shell renders expanded with its panes as a golden`() =
        runDesktopComposeUiTest {
            val schema = editorSchema()
            val session = session()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val runtime =
                UiRuntime(
                    RendererRegistryBuilder()
                        .apply {
                            register(PANEL, PanelRenderer)
                            register(LABEL, LabelRenderer)
                        }.build(),
                    ModifierApplierRegistryBuilder().build(),
                    Implementations.None,
                    schema,
                )

            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            EditorShell(session, preview, runtime, save = null)
                        }
                    }
                }
            }
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/editor-shell-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the shell renders compact as a golden`() =
        runDesktopComposeUiTest {
            val schema = editorSchema()
            val session = session()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val runtime =
                UiRuntime(
                    RendererRegistryBuilder()
                        .apply {
                            register(PANEL, PanelRenderer)
                            register(LABEL, LabelRenderer)
                        }.build(),
                    ModifierApplierRegistryBuilder().build(),
                    Implementations.None,
                    schema,
                )

            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            EditorShell(session, preview, runtime, save = null)
                        }
                    }
                }
            }
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/editor-shell-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    private fun inspectorSession(): EditorSession {
        val session =
            session(
                document =
                    editorDocument(
                        leaf =
                            Node(
                                id = LEAF,
                                type = ComponentType("m3.Text"),
                                props = mapOf(TEXT to PropertyValue.Const(Value.Str("Hello"))),
                            ),
                    ),
                schema = BuiltinEngine.schema(),
            )
        session.select(EditorSelection.Node(LEAF))
        return session
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the typed inspector renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val session = inspectorSession()

            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            InspectorPane(session, session.selection.value)
                        }
                    }
                }
            }
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/typed-inspector-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the typed inspector renders compact as a golden`() =
        runDesktopComposeUiTest {
            val session = inspectorSession()

            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            InspectorPane(session, session.selection.value)
                        }
                    }
                }
            }
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/typed-inspector-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the open colour picker renders as a golden`() =
        runDesktopComposeUiTest {
            val session = inspectorSession()

            setContent {
                LutterTheme {
                    Box(Modifier.size(500.dp, 700.dp)) {
                        Surface {
                            InspectorPane(session, session.selection.value)
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodesWithText("Pick colour")[0].performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/typed-inspector-colour-picker.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }
}
