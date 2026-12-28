package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.CanvasPane
import dev.rotalex.lutter.editor.ui.PageBar
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import dev.rotalex.lutter.model.doc.Page as DocPage

/**
 * The active page in the UI: chips move the canvas and the tree, a framed preview hit-tests at
 * frame size, and run mode navigates without touching the document.
 */
@OptIn(ExperimentalTestApi::class)
class ActivePageUiTest {
    private val settingsId: PageId = PageId("p_settings")
    private val settingsRoot: NodeId = NodeId("n_settings_root")
    private val settingsLeaf: NodeId = NodeId("n_settings_leaf")
    private val homeLeaf: NodeId = NodeId("n_home_leaf")

    private fun twoPageSession(): EditorSession {
        val table: NodeTable =
            NodeTable.EMPTY
                .with(Node(id = ROOT, type = ComponentType("core.Column"), slots = mapOf(CHILDREN to listOf(homeLeaf))))
                .with(
                    Node(
                        id = homeLeaf,
                        type = ComponentType("m3.Text"),
                        props = mapOf(TEXT to PropertyValue.Const(Value.Str("HomeAlpha"))),
                    ),
                ).with(
                    Node(
                        id = settingsRoot,
                        type = ComponentType("core.Column"),
                        slots = mapOf(CHILDREN to listOf(settingsLeaf)),
                    ),
                ).with(
                    Node(
                        id = settingsLeaf,
                        type = ComponentType("m3.Text"),
                        props = mapOf(TEXT to PropertyValue.Const(Value.Str("SettingsAlpha"))),
                    ),
                )
        val document =
            UiDocument(
                meta = DocumentMeta("ActivePage"),
                app = AppSpec("com.example.pages", HOME),
                pages =
                    mapOf(
                        HOME to DocPage(id = HOME, name = "Home", route = "/home", root = ROOT),
                        settingsId to
                            DocPage(id = settingsId, name = "Settings", route = "/settings", root = settingsRoot),
                    ),
                components = emptyMap(),
                nodes = table,
            )
        return session(document = document, schema = BuiltinEngine.schema())
    }

    private fun rendered(session: EditorSession): Pair<UiRuntime, PreviewState.Rendered> {
        val schema = BuiltinEngine.schema()
        val resolved: ResolvedDocument =
            Analyzer(schema).analyze(session.document).resolved ?: error("fixture must resolve")
        return BuiltinEngine.runtime(schema) to
            PreviewState.Rendered(session.document, resolved, PreviewOrigin.Session)
    }

    @Test
    fun `tapping a page chip changes canvas content to that page`() =
        runComposeUiTest {
            val session = twoPageSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(800.dp, 600.dp)) {
                        Column {
                            PageBar(session = session)
                            CanvasPane(session = session, runtime = runtime, state = state)
                        }
                    }
                }
            }
            onNodeWithText("HomeAlpha").assertIsDisplayed()

            onNodeWithTag("page:${settingsId.value}").performClick()
            waitForIdle()

            assertEquals(settingsId, session.activePage.value)
            onNodeWithText("SettingsAlpha").assertIsDisplayed()
            assertTrue(
                onAllNodesWithTag("canvas-selection").fetchSemanticsNodes().isEmpty(),
                "no selection ring carries over to the other page",
            )
        }

    @Test
    fun `the tree root follows the active page and names it`() =
        runComposeUiTest {
            val session = twoPageSession()
            session.select(EditorSelection.Page(settingsId))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        dev.rotalex.lutter.editor.ui
                            .TreePane(session = session, diagnostics = emptyList())
                    }
                }
            }
            onNodeWithTag("tree-page").assertTextEquals("Page: Settings · /settings")
            onNodeWithText("SettingsAlpha").assertIsDisplayed()
            assertTrue(
                onAllNodesWithTag("tree-row:${homeLeaf.value}").fetchSemanticsNodes().isEmpty(),
                "the home page's leaf is not in the settings tree",
            )
        }

    @Test
    fun `hit testing at a framed size selects the node under the pointer`() =
        runComposeUiTest {
            val session = twoPageSession()
            val (runtime, state) = rendered(session)
            val config = PreviewConfiguration.DEFAULT.copy(device = PreviewDevice.Phone)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(1000.dp, 900.dp)) {
                        CanvasPane(
                            session = session,
                            runtime = runtime,
                            state = state,
                            previewConfig = config,
                        )
                    }
                }
            }
            val frame = onNodeWithTag("preview-frame").fetchSemanticsNode().boundsInRoot
            assertTrue(
                frame.width < 600f && frame.height < 900f,
                "the phone frame is inset in the window: $frame",
            )
            onNodeWithText("HomeAlpha").performTouchInput { click(center) }
            waitForIdle()
            assertEquals(EditorSelection.Node(homeLeaf), session.selection.value)
        }

    @Test
    fun `run mode navigates without writing and restores the edit selection on exit`() =
        runComposeUiTest {
            val session = twoPageSession()
            val (runtime, state) = rendered(session)
            var running by mutableStateOf(false)
            session.select(EditorSelection.Node(homeLeaf))
            val beforeBytes = JsonDocumentCodec.encode(session.document).toList()
            val beforeRevision = session.controller.state.value.revision
            setContent {
                MaterialTheme {
                    Box(Modifier.size(800.dp, 600.dp)) {
                        CanvasPane(
                            session = session,
                            runtime = runtime,
                            state = state,
                            running = running,
                            onExitRun = { running = false },
                        )
                    }
                }
            }
            assertTrue(session.controller.state.value.canUndo == false, "fixture starts with no undo")

            running = true
            waitForIdle()
            assertTrue(
                onAllNodesWithTag("canvas-selection").fetchSemanticsNodes().isEmpty(),
                "run mode draws no selection ring",
            )
            assertTrue(
                onAllNodesWithTag("canvas-surface").fetchSemanticsNodes().isEmpty(),
                "run mode has no edit overlay surface; the app receives the taps",
            )

            onNodeWithTag("canvas-surface").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertFalse(running, "Esc exits run mode")

            assertEquals(beforeBytes, JsonDocumentCodec.encode(session.document).toList())
            assertEquals(beforeRevision, session.controller.state.value.revision)
            assertEquals(EditorSelection.Node(homeLeaf), session.selection.value)
            assertEquals(HOME, session.activePage.value)
        }

    @Test
    fun `golden page bar with second page active compact`() =
        runDesktopComposeUiTest {
            val session = twoPageSession()
            session.select(EditorSelection.Page(settingsId))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        PageBar(session = session, compact = true)
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/pages-pagebar-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden page bar with second page active expanded`() =
        runDesktopComposeUiTest {
            val session = twoPageSession()
            session.select(EditorSelection.Page(settingsId))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(900.dp, 200.dp)) {
                        PageBar(session = session)
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/pages-pagebar-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `compact pages golden differs from the expanded capture`() {
        fun sha256(file: String): String? =
            File("src/desktopTest/snapshots/$file")
                .takeIf { it.exists() }
                ?.let { source ->
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(source.readBytes())
                        .joinToString("") { "%02x".format(it) }
                }

        val compact = sha256("pages-pagebar-compact.png")
        val expanded = sha256("pages-pagebar-expanded.png")
        if (compact != null && expanded != null) {
            assertTrue(
                compact != expanded,
                "compact pages golden is a real compact capture, not the expanded one",
            )
        }
    }
}
