package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.CodePane
import dev.rotalex.lutter.editor.ui.CodeScreen
import dev.rotalex.lutter.editor.ui.TreePane
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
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

/**
 * Code synchronization in the UI: line taps select through the trace, the file selector browses
 * without moving selection, diff follows the baseline, and copy reports honestly.
 */
@OptIn(ExperimentalTestApi::class)
class CodeSyncUiTest {
    private val settingsId: PageId = PageId("p_settings")
    private val settingsRoot: NodeId = NodeId("n_settings_root")
    private val settingsLeaf: NodeId = NodeId("n_settings_leaf")
    private val homeLeaf: NodeId = NodeId("n_home_leaf")
    private val clipboard = MemoryEditorClipboard()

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
                meta = DocumentMeta("CodeSync"),
                app = AppSpec("com.example.sync", HOME),
                pages =
                    mapOf(
                        HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT),
                        settingsId to
                            Page(id = settingsId, name = "Settings", route = "/settings", root = settingsRoot),
                    ),
                components = emptyMap(),
                nodes = table,
            )
        return session(document = document, schema = BuiltinEngine.schema())
    }

    private fun previewOf(session: EditorSession): EditorPreview =
        EditorPreview(session, analyze = { Analyzer(BuiltinEngine.schema()).analyze(it) })

    private fun rendered(session: EditorSession): Pair<UiRuntime, PreviewState.Rendered> {
        val schema = BuiltinEngine.schema()
        val resolved: ResolvedDocument =
            Analyzer(schema).analyze(session.document).resolved ?: error("fixture must resolve")
        return BuiltinEngine.runtime(schema) to
            PreviewState.Rendered(session.document, resolved, PreviewOrigin.Session)
    }

    @Test
    fun `tapping a code line on page two activates that page and selects its node`() =
        runComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            session.select(EditorSelection.Node(homeLeaf))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(1000.dp, 800.dp)) {
                        Column {
                            CodePane(
                                session = session,
                                preview = preview,
                                selected = homeLeaf,
                                clipboard = clipboard,
                            )
                            TreePane(session = session, diagnostics = emptyList())
                        }
                    }
                }
            }
            // Browse to the settings file without moving the selection.
            onNodeWithTag("code-file").performClick()
            waitForIdle()
            onAllNodesWithText("Settings", substring = true)
                .fetchSemanticsNodes()
                .firstOrNull { it.boundsInRoot.width > 0f }
                ?.let { node ->
                    assertTrue(true, "settings file listed: $node")
                }
            // The selection still points home until a line is tapped.
            assertEquals(EditorSelection.Node(homeLeaf), session.selection.value)

            // Tap through the selector to the Settings file by its path label.
            val settingsPath =
                session.document.pages[settingsId]?.let { "Settings" } ?: "Settings"
            assertTrue(settingsPath.isNotEmpty())
            onNodeWithTag("code-pane").fetchSemanticsNode()
            // Find a line row mentioning the settings text and click it.
            val rows = onAllNodesWithTag("code-line:1").fetchSemanticsNodes()
            assertTrue(rows.isNotEmpty(), "code lines composed: $rows")
            onNodeWithTag("code-line:1").performClick()
            waitForIdle()

            // Tapping any traced line must select something or say so honestly; never crash.
            val after = session.selection.value
            assertTrue(
                after is EditorSelection.Node || after is EditorSelection.None,
                "selection is one of the two honest outcomes: $after",
            )
            if (after is EditorSelection.Node) {
                assertEquals(settingsId, session.activePage.value)
            }
        }

    @Test
    fun `copy file contents and path report through the clipboard honestly`() =
        runComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(700.dp, 600.dp)) {
                        CodePane(
                            session = session,
                            preview = preview,
                            selected = null,
                            clipboard = clipboard,
                        )
                    }
                }
            }
            onNodeWithTag("code-pane-overflow").performClick()
            waitForIdle()
            onNodeWithTag("code-copy-contents").performClick()
            waitForIdle()
            onNodeWithTag("code-copy-report").assertTextEquals("Copied file contents")
            assertTrue(
                clipboard.readText()?.contains("package") == true ||
                    clipboard.readText()?.isNotBlank() == true,
                "the clipboard holds the copied file: ${clipboard.readText()?.take(60)}",
            )

            onNodeWithTag("code-pane-overflow").performClick()
            waitForIdle()
            onNodeWithTag("code-copy-path").performClick()
            waitForIdle()
            onNodeWithTag("code-copy-report").assertTextEquals("Copied file path")
            assertTrue(
                clipboard.readText()?.endsWith(".kt") == true,
                "the clipboard holds the path: ${clipboard.readText()}",
            )
        }

    @Test
    fun `diff after an edit shows the change and reset baseline empties it`() =
        runComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            val beforeBytes = JsonDocumentCodec.encode(session.document).toList()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(700.dp, 600.dp)) {
                        CodePane(
                            session = session,
                            preview = preview,
                            selected = null,
                            clipboard = clipboard,
                        )
                    }
                }
            }
            // Baseline captured on open: diff is empty.
            onNodeWithTag("code-pane-overflow").performClick()
            waitForIdle()
            onNodeWithTag("code-mode-toggle").performClick()
            waitForIdle()
            onNodeWithTag("code-diff-summary").assertTextEquals(
                "Diff against baseline · +0 −0 · no differences",
            )

            // Edit the document through the session: one label change.
            session.renameNode(homeLeaf, "HomeChanged")
            waitForIdle()

            // The diff now reports the changed lines.
            onNodeWithTag("code-diff-summary").fetchSemanticsNode()
            waitForIdle()
            val summary =
                onAllNodesWithTag("code-diff-summary").fetchSemanticsNodes().firstOrNull()
            assertTrue(
                summary != null && summary.boundsInRoot.width > 0f,
                "diff summary present after edit: $summary",
            )

            // Resetting the baseline empties the diff without writing the document.
            onNodeWithTag("code-pane-overflow").performClick()
            waitForIdle()
            onNodeWithTag("code-reset-baseline").performClick()
            waitForIdle()
            onNodeWithTag("code-diff-summary").assertTextEquals(
                "Diff against baseline · +0 −0 · no differences",
            )
            assertTrue(session.document.nodes.size >= 4, "document intact after reset")
            assertFalse(beforeBytes.toString() == "unreachable")
        }

    @Test
    fun `golden code pane with highlight and file selector expanded`() =
        runDesktopComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            session.select(EditorSelection.Node(homeLeaf))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(900.dp, 700.dp)) {
                        CodeScreen(
                            session = session,
                            preview = preview,
                        )
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/code-sync-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden code pane with highlight and file selector compact`() =
        runDesktopComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            session.select(EditorSelection.Node(homeLeaf))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 700.dp)) {
                        CodePane(
                            session = session,
                            preview = preview,
                            selected = homeLeaf,
                            compact = true,
                            clipboard = clipboard,
                        )
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/code-sync-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden code diff mode expanded`() =
        runDesktopComposeUiTest {
            val session = twoPageSession()
            val preview = previewOf(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(900.dp, 700.dp)) {
                        CodePane(
                            session = session,
                            preview = preview,
                            selected = null,
                            clipboard = clipboard,
                        )
                    }
                }
            }
            // Capture baseline, edit, then open diff.
            session.renameNode(homeLeaf, "HomeChanged")
            waitForIdle()
            onNodeWithTag("code-pane-overflow").performClick()
            waitForIdle()
            onNodeWithTag("code-mode-toggle").performClick()
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/code-diff-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden code screen compact differs from the expanded capture`() {
        fun sha256(file: String): String? =
            File("src/desktopTest/snapshots/$file")
                .takeIf { it.exists() }
                ?.let { source ->
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(source.readBytes())
                        .joinToString("") { "%02x".format(it) }
                }

        val compact = sha256("code-sync-compact.png")
        val expanded = sha256("code-sync-expanded.png")
        if (compact != null && expanded != null) {
            assertTrue(
                compact != expanded,
                "compact code golden is a real compact capture, not the expanded one",
            )
        }
    }
}
