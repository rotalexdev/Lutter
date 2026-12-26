package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.ui.ComponentEditorContent
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test

/**
 * The component editor and an instance's inspector as retained goldens, expanded and
 * compact — recorded by the roborazzi dispatch workflow, verified by `check`.
 */
class ComponentEditorGoldenTest {
    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }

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

    private fun fakeRuntime(
        schema: Schema<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec>,
    ): UiRuntime =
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

    /** Opens the components sheet in a 390dp-wide window and captures its surface. */
    @OptIn(ExperimentalTestApi::class)
    private fun captureSheet(
        body: androidx.compose.ui.test.ComposeUiTest.() -> Unit,
        file: String,
    ) {
        runDesktopComposeUiTest(width = 390, height = 800) {
            val schema = editorSchema()
            val (sheetSession, _) = authored()
            val preview = EditorPreview(sheetSession, analyze = { Analyzer(schema).analyze(it) })
            setContent {
                LutterTheme {
                    Surface(Modifier.fillMaxSize()) {
                        EditorShell(sheetSession, preview, fakeRuntime(schema), save = null)
                    }
                }
            }
            onNodeWithTag("commands-open").performClick()
            waitForIdle()
            onNodeWithTag("command-palette-query").performTextInput("Components")
            waitForIdle()
            onNodeWithTag("command-palette:document.components").performClick()
            waitForIdle()
            body()
            onAllNodes(isRoot())[1].captureRoboImage(
                file,
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }
    }

    private fun authored(): Pair<EditorSession, dev.rotalex.lutter.model.ids.NodeId> {
        val session = session()
        session.select(EditorSelection.Node(LEAF))
        check(session.extractComponent(LEAF, "Hero") is CommandResult.Ok)
        val decl =
            session.document.components.getValue(
                dev.rotalex.lutter.model.ids
                    .ComponentDeclId("Hero"),
            )
        check(
            session.putComponent(
                decl.copy(
                    params =
                        listOf(
                            ParamDecl(ParamName("label"), TypeRef.Str, required = true),
                            ParamDecl(ParamName("count"), TypeRef.Int32, required = false),
                        ),
                ),
            ) is CommandResult.Ok,
        )
        val instance =
            (session.selection.value as? EditorSelection.Node)?.id ?: error("instance was not selected")
        session.setPropertyValue(instance, PropertyKey("label"), PropertyValue.Const(Value.Str("Live")))
        session.setPropertyValue(instance, PropertyKey("count"), PropertyValue.Const(Value.Int32(3)))
        session.select(EditorSelection.Node(instance))
        return session to instance
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the component editor renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val (session, _) = authored()
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp), contentAlignment = Alignment.Center) {
                        Surface(Modifier.widthIn(max = 560.dp)) {
                            ComponentEditorContent(session, onDismiss = {}, compact = false)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/component-editor-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the component editor renders compact as a golden`() =
        runDesktopComposeUiTest {
            val (session, _) = authored()
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            ComponentEditorContent(session, onDismiss = {}, compact = true)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/component-editor-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `an instance inspector renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val (session, _) = authored()
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            InspectorPane(session, session.selection.value)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/component-instance-inspector-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `an instance inspector renders compact as a golden`() =
        runDesktopComposeUiTest {
            val (session, _) = authored()
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            InspectorPane(session, session.selection.value)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/component-instance-inspector-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the components sheet renders on a compact window as a golden`() =
        captureSheet(
            body = {},
            file = "src/desktopTest/snapshots/component-editor-sheet-compact.png",
        )

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the components sheet with a dirty draft renders on a compact window as a golden`() =
        captureSheet(
            body = {
                onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-row:label"))
                onNodeWithTag("component-param-row:label").performClick()
                waitForIdle()
                onNodeWithTag("component-param-name:label").performTextReplacement("not a name")
                waitForIdle()
            },
            file = "src/desktopTest/snapshots/component-editor-sheet-dirty-compact.png",
        )
}
