package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.ui.ComponentEditorDialog
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test

/**
 * The component editor and an instance's inspector as retained goldens, expanded and
 * compact — recorded by the roborazzi dispatch workflow, verified by `check`.
 */
class ComponentEditorGoldenTest {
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
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            ComponentEditorDialog(session, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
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
                            ComponentEditorDialog(session, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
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
}
