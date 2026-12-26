package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.editor.ui.ExtractDialogContent
import dev.rotalex.lutter.editor.ui.RenameDialogContent
import dev.rotalex.lutter.editor.ui.WrapDialogContent
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test
import kotlin.test.assertTrue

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
                            WrapDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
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
                            WrapDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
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
                            RenameDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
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
                            RenameDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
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
                            ExtractDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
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
                            ExtractDialogContent(session, LEAF, onDismiss = {})
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/structural-extract-dialog-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    /**
     * The compact/expanded pairs must differ in bytes and dimensions.
     *
     * The dialog pairs used to capture the popup window root, which is the same 1024x768
     * whatever host width rendered the content — the "compact" files were byte-identical
     * to the expanded ones and proved nothing. Capturing the sized host fixed that; this
     * assertion keeps it from silently regressing.
     */
    @Test
    fun `compact goldens differ from expanded in bytes and dimensions`() {
        if (System.getProperty("roborazzi.test.record") == "true") return
        val pairs =
            listOf(
                "structural-wrap-dialog",
                "structural-rename-dialog",
                "structural-extract-dialog",
                "component-editor",
            )
        for (pair in pairs) {
            val compact = java.io.File("src/desktopTest/snapshots/$pair-compact.png")
            val expanded = java.io.File("src/desktopTest/snapshots/$pair-expanded.png")
            assertTrue(compact.exists(), "$pair compact golden is missing")
            assertTrue(expanded.exists(), "$pair expanded golden is missing")
            assertTrue(
                !compact.readBytes().contentEquals(expanded.readBytes()),
                "$pair compact and expanded goldens are byte-identical",
            )
            val compactImage = javax.imageio.ImageIO.read(compact)
            val expandedImage = javax.imageio.ImageIO.read(expanded)
            assertTrue(
                compactImage.width != expandedImage.width || compactImage.height != expandedImage.height,
                "$pair compact (${compactImage.width}x${compactImage.height}) and expanded " +
                    "(${expandedImage.width}x${expandedImage.height}) share dimensions",
            )
        }
    }
}
