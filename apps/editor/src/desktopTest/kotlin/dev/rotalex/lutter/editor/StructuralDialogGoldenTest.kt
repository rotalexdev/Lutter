package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.editor.ui.StructuralDialogHost
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test

/**
 * The three structural dialogs as retained goldens, expanded and compact — the same
 * treatment the inspector and the modifier catalog get, because a dialog a phone cannot
 * use is a dialog the compact tests alone would never show.
 *
 * Recorded by the roborazzi dispatch workflow, never by hand; `check` verifies.
 */
class StructuralDialogGoldenTest {
    private fun leafSession(labelled: Boolean): EditorSession {
        val leaf =
            Node(
                id = LEAF,
                type = LABEL,
                name = if (labelled) "Caption" else null,
                props = mapOf(TEXT to PropertyValue.Const(Value.Str("Hello"))),
            )
        val session = session(document = editorDocument(leaf = leaf))
        session.select(EditorSelection.Node(LEAF))
        return session
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the wrap dialog renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = false)
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Wrap, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-wrap-dialog-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the wrap dialog renders compact as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = false)
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Wrap, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-wrap-dialog-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the rename dialog renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = true)
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Rename, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-rename-dialog-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the rename dialog renders compact as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = true)
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Rename, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-rename-dialog-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the extract dialog renders expanded as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = false)
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Extract, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-extract-dialog-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `the extract dialog renders compact as a golden`() =
        runDesktopComposeUiTest {
            val session = leafSession(labelled = false)
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            StructuralDialogHost(session, StructuralDialogKind.Extract, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onAllNodes(isRoot())[1].captureRoboImage(
                "src/desktopTest/snapshots/structural-extract-dialog-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }
}
