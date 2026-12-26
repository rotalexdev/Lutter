package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.CanvasPane
import dev.rotalex.lutter.editor.ui.TreePane
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The layers tree over the same document and selection as the canvas: sync both ways,
 * search, drag and keyboard reorder, inline rename, lock/hide as session state, and
 * per-node diagnostic badges.
 */
@OptIn(ExperimentalTestApi::class)
class TreePaneTest {
    private val nodeA = NodeId("n_a")
    private val nodeB = NodeId("n_b")
    private val nodeC = NodeId("n_c")
    private val inner = NodeId("n_inner")

    private fun textLeaf(
        id: NodeId,
        text: String,
        name: String? = null,
    ): Node =
        Node(
            id = id,
            type = ComponentType("m3.Text"),
            name = name,
            props = mapOf(TEXT to PropertyValue.Const(Value.Str(text))),
        )

    private fun column(
        id: NodeId,
        children: List<NodeId>,
    ): Node =
        Node(
            id = id,
            type = ComponentType("core.Column"),
            slots = mapOf(CHILDREN to children),
        )

    private fun sessionOf(
        root: Node,
        leaves: List<Node>,
    ): EditorSession {
        var table = NodeTable.EMPTY.with(root)
        leaves.forEach { table = table.with(it) }
        val document =
            UiDocument(
                meta = DocumentMeta("TreePane"),
                app = AppSpec("com.example.tree", HOME),
                pages =
                    mapOf(
                        HOME to Page(id = HOME, name = "Home", route = "/home", root = root.id),
                    ),
                components = emptyMap(),
                nodes = table,
            )
        return session(document = document, schema = BuiltinEngine.schema())
    }

    private fun flatSession(): EditorSession =
        sessionOf(
            column(ROOT, listOf(nodeA, nodeB, nodeC)),
            listOf(textLeaf(nodeA, "Alpha"), textLeaf(nodeB, "Bravo"), textLeaf(nodeC, "Charlie")),
        )

    private fun nestedSession(): EditorSession =
        sessionOf(
            column(ROOT, listOf(inner, nodeB)),
            listOf(
                column(inner, listOf(nodeA)),
                textLeaf(nodeA, "Alpha"),
                textLeaf(nodeB, "Bravo"),
            ),
        )

    private fun rendered(session: EditorSession): Pair<UiRuntime, PreviewState.Rendered> {
        val schema = BuiltinEngine.schema()
        val resolved: ResolvedDocument =
            Analyzer(schema).analyze(session.document).resolved ?: error("fixture must resolve")
        return BuiltinEngine.runtime(schema) to
            PreviewState.Rendered(session.document, resolved, PreviewOrigin.Session)
    }

    private fun childrenOf(
        session: EditorSession,
        parent: NodeId,
    ): List<NodeId> =
        session.document.nodes[parent]
            ?.slots
            ?.values
            ?.flatten()
            .orEmpty()

    /** Touches the row's label (its centre can sit over the action buttons at narrow widths). */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.clickTreeLabel(depth: Int) {
        val bounds = fetchSemanticsNode().boundsInRoot
        performTouchInput {
            click(Offset(depth * 16f + 56f, bounds.height / 2f))
        }
    }

    private fun warningFor(id: NodeId): Diagnostic =
        Diagnostic(
            Severity.Warning,
            DiagnosticCode("test.warning"),
            DiagnosticLocation(nodeId = id),
            "Alpha needs attention",
        )

    @Test
    fun `selecting in the tree selects on the canvas and the reverse`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Row {
                        TreePane(
                            session = session,
                            diagnostics = emptyList(),
                            modifier = Modifier.width(320.dp).fillMaxHeight(),
                        )
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            CanvasPane(session = session, runtime = runtime, state = state)
                        }
                    }
                }
            }

            onNodeWithTag("tree-row:${nodeB.value}").clickTreeLabel(1)
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeB), session.selection.value)
            onNodeWithTag("tree-row:${nodeB.value}").assertIsSelected()
            val outlineNodes =
                onAllNodesWithTag("canvas-selection").fetchSemanticsNodes()
            assertTrue(
                outlineNodes.any { !it.boundsInRoot.isEmpty },
                "canvas selection outline drawn; nodes=${outlineNodes.map { it.boundsInRoot }}; " +
                    "selection=${session.selection.value}",
            )

            session.select(EditorSelection.None)
            waitForIdle()
            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onAllNodesWithText("Alpha")
                    .fetchSemanticsNodes()
                    .last()
                    .boundsInRoot.center -
                    surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
            onNodeWithTag("tree-row:${nodeA.value}").assertIsSelected()
        }

    @Test
    fun `a covered container is selectable from the tree`() =
        runComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            onNodeWithTag("tree-row:${inner.value}").clickTreeLabel(1)
            waitForIdle()

            assertEquals(EditorSelection.Node(inner), session.selection.value)
            onNodeWithTag("tree-row:${inner.value}").assertIsSelected()
        }

    @Test
    fun `multi-selection is reflected in the tree`() =
        runComposeUiTest {
            val session = flatSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }
            session.selectNodes(setOf(nodeA, nodeC))
            waitForIdle()

            onNodeWithTag("tree-row:${nodeA.value}").assertIsSelected()
            onNodeWithTag("tree-row:${nodeC.value}").assertIsSelected()
        }

    @Test
    fun `search keeps ancestors visible and clearing restores expansion`() =
        runComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            onNodeWithTag("tree-expand:${inner.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-row:${nodeA.value}").assertDoesNotExist()

            onNodeWithTag("tree-search").performTextInput("Alpha")
            waitForIdle()
            onNodeWithTag("tree-row:${nodeA.value}").assertIsDisplayed()
            onNodeWithTag("tree-row:${nodeB.value}").assertDoesNotExist()

            onNodeWithTag("tree-search").performTextReplacement("")
            waitForIdle()
            onNodeWithTag("tree-row:${nodeB.value}").assertIsDisplayed()
            onNodeWithTag("tree-row:${nodeA.value}").assertDoesNotExist()
            assertEquals(EditorSelection.None, session.selection.value, "search never selects")
        }

    @Test
    fun `dragging a tree row reorders with the insertion index it commits`() =
        runComposeUiTest {
            val session = flatSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            val bBounds = onNodeWithTag("tree-row:${nodeB.value}").fetchSemanticsNode().boundsInRoot
            val cBounds = onNodeWithTag("tree-row:${nodeC.value}").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput {
                down(center)
                advanceEventTime(500)
                moveBy(Offset(0f, cBounds.center.y - bBounds.center.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()

            onNodeWithContentDescription("insertion-index-2").assertIsDisplayed()
            assertEquals(
                listOf(ROOT, nodeA, nodeB, nodeC).drop(1),
                childrenOf(session, ROOT),
                "nothing committed while the tree drag preview is up",
            )

            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput { up() }
            waitForIdle()

            assertEquals(listOf(nodeA, nodeC, nodeB), childrenOf(session, ROOT))
            assertTrue(session.undo(), "one undo for the tree reorder")
            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))
            assertTrue(!session.undo(), "the tree reorder was exactly one undo step")
        }

    @Test
    fun `dragging a tree row across parents reparents at the named index`() =
        runComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            val aBounds = onNodeWithTag("tree-row:${nodeA.value}").fetchSemanticsNode().boundsInRoot
            val bBounds = onNodeWithTag("tree-row:${nodeB.value}").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput {
                down(center)
                advanceEventTime(500)
                moveBy(Offset(0f, -5f))
                advanceEventTime(50)
            }
            waitForIdle()
            val linesAtStart =
                onAllNodesWithTag("tree-insertion-line").fetchSemanticsNodes()
            val dragProbe =
                onNodeWithTag("tree-pane").fetchSemanticsNode().config[
                    androidx.compose.ui.semantics.SemanticsProperties.ContentDescription,
                ].firstOrNull()
            assertTrue(
                linesAtStart.isNotEmpty(),
                "reparent drag started on long-press; lines=${linesAtStart.map { it.boundsInRoot }}; " +
                    "dragState=$dragProbe; refusals=" +
                    "${onAllNodesWithTag("tree-refusal").fetchSemanticsNodes().size}; " +
                    "bBounds=$bBounds aBounds=$aBounds",
            )
            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput {
                moveBy(Offset(0f, aBounds.center.y - bBounds.center.y - 5f))
                advanceEventTime(100)
            }
            waitForIdle()

            val lineDescs =
                onAllNodesWithTag("tree-insertion-line")
                    .fetchSemanticsNodes()
                    .map {
                        it.config[
                            androidx.compose.ui.semantics.SemanticsProperties.ContentDescription,
                        ].firstOrNull()
                    }
            assertTrue(
                "insertion-index-0" in lineDescs,
                "reparent line index after move; lines=$lineDescs",
            )

            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput { up() }
            waitForIdle()

            assertEquals(inner, DocumentIndex(session.document).parentOf(nodeB)?.parentId)
            assertEquals(listOf(nodeB, nodeA), childrenOf(session, inner))
            assertEquals(listOf(inner), childrenOf(session, ROOT))
            assertTrue(session.undo(), "one undo for the reparent")
            assertEquals(ROOT, DocumentIndex(session.document).parentOf(nodeB)?.parentId)
        }

    @Test
    fun `an illegal tree drop is refused visibly and writes nothing`() =
        runComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }
            val before = JsonDocumentCodec.encode(session.document)

            val innerBounds =
                onNodeWithTag("tree-row:${inner.value}").fetchSemanticsNode().boundsInRoot
            val aBounds = onNodeWithTag("tree-row:${nodeA.value}").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("tree-row:${inner.value}").performTouchInput {
                down(center)
                advanceEventTime(500)
                moveBy(Offset(0f, aBounds.center.y - innerBounds.center.y + 6f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("tree-row:${inner.value}").performTouchInput { up() }
            waitForIdle()

            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "an illegal drop writes nothing",
            )
            onNodeWithTag("tree-refusal").assertIsDisplayed()
            assertTrue(!session.undo(), "an illegal drop pushes no undo entry")
        }

    @Test
    fun `keyboard reorder and indent move the selected row in one undo each`() =
        runComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            onNodeWithTag("tree-row:${nodeB.value}").performClick()
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeB), session.selection.value)

            onNodeWithTag("tree-pane").performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.DirectionRight) }
            }
            waitForIdle()
            assertEquals(inner, DocumentIndex(session.document).parentOf(nodeB)?.parentId)
            assertEquals(listOf(nodeA, nodeB), childrenOf(session, inner))

            onNodeWithTag("tree-pane").performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.DirectionLeft) }
            }
            waitForIdle()
            assertEquals(ROOT, DocumentIndex(session.document).parentOf(nodeB)?.parentId)

            onNodeWithTag("tree-row:${nodeB.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-pane").performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.DirectionUp) }
            }
            waitForIdle()
            assertEquals(listOf(nodeB, inner), childrenOf(session, ROOT))
            assertTrue(session.undo(), "one undo for the keyboard move")
            assertEquals(listOf(inner, nodeB), childrenOf(session, ROOT))
        }

    @Test
    fun `inline rename commits, clears, and a no-op rename writes nothing`() =
        runComposeUiTest {
            val session =
                sessionOf(
                    column(ROOT, listOf(nodeB)),
                    listOf(textLeaf(nodeB, "Bravo", name = "Old")),
                )
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }

            onNodeWithTag("tree-rename:${nodeB.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-rename-field").performTextReplacement("Bee")
            onNodeWithTag("tree-rename-field").performImeAction()
            waitForIdle()
            assertEquals("Bee", session.document.nodes[nodeB]?.name)
            assertTrue(session.undo(), "one undo for the rename commit")
            assertEquals("Old", session.document.nodes[nodeB]?.name)

            onNodeWithTag("tree-rename:${nodeB.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-rename-field").performTextReplacement("")
            onNodeWithTag("tree-rename-field").performImeAction()
            waitForIdle()
            assertEquals(null, session.document.nodes[nodeB]?.name, "empty rename clears the label")

            onNodeWithTag("tree-rename:${nodeB.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-rename-field").performImeAction()
            waitForIdle()
            assertEquals(null, session.document.nodes[nodeB]?.name)
        }

    @Test
    fun `hiding a node removes it from the canvas but not the tree or the document`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Row {
                        TreePane(
                            session = session,
                            diagnostics = emptyList(),
                            modifier = Modifier.width(320.dp).fillMaxHeight(),
                        )
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            CanvasPane(session = session, runtime = runtime, state = state)
                        }
                    }
                }
            }
            val before = JsonDocumentCodec.encode(session.document)

            onNodeWithTag("tree-hide:${nodeA.value}").performClick()
            waitForIdle()

            onAllNodesWithText("Alpha").let {
                assertEquals(1, it.fetchSemanticsNodes().size, "only the tree row still shows Alpha")
            }
            onNodeWithTag("tree-row:${nodeA.value}").assertIsDisplayed()
            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "hide is session state: the document bytes do not change",
            )

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("canvas-surface").performTouchInput { click(Offset(30f, 20f)) }
            waitForIdle()
            assertTrue(
                session.selection.value != EditorSelection.Node(nodeA),
                "a hidden node is not hit-testable on the canvas; selection=${session.selection.value}",
            )

            onNodeWithTag("tree-row:${nodeA.value}").clickTreeLabel(1)
            waitForIdle()
            assertEquals(
                EditorSelection.Node(nodeA),
                session.selection.value,
                "a hidden node stays selectable in the tree",
            )
        }

    @Test
    fun `locking refuses canvas drag, resize and delete until unlocked`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Row {
                        TreePane(
                            session = session,
                            diagnostics = emptyList(),
                            modifier = Modifier.width(320.dp).fillMaxHeight(),
                        )
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            CanvasPane(session = session, runtime = runtime, state = state)
                        }
                    }
                }
            }
            onNodeWithTag("tree-lock:${nodeA.value}").performClick()
            waitForIdle()
            assertEquals(setOf(nodeA), session.lockedNodes.value)

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onAllNodesWithText("Alpha")
                    .fetchSemanticsNodes()
                    .last()
                    .boundsInRoot.center -
                    surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            onNodeWithTag("canvas-refusal").assertIsDisplayed()
            assertEquals(
                null,
                session.document.nodes[nodeA]?.modifiers?.firstOrNull {
                    it.type == ModifierType("layout.offset")
                },
                "a locked node does not move",
            )

            onNodeWithTag("tree-row:${nodeA.value}").clickTreeLabel(1)
            waitForIdle()
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(40f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            onNodeWithTag("canvas-refusal").assertIsDisplayed()

            val removed = session.remove(setOf(nodeA))
            assertTrue(removed is dev.rotalex.lutter.editing.command.CommandResult.Rejected)
            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))

            onNodeWithTag("tree-delete:${nodeA.value}").performClick()
            waitForIdle()
            onNodeWithTag("tree-refusal").assertIsDisplayed()
            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))

            onNodeWithTag("tree-lock:${nodeA.value}").performClick()
            waitForIdle()
            assertEquals(emptySet(), session.lockedNodes.value)
            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            assertTrue(
                session.document.nodes[nodeA]?.modifiers?.any {
                    it.type == ModifierType("layout.offset")
                } ?: false,
                "after unlocking the same drag commits",
            )
        }

    @Test
    fun `lock and hide survive undo and reset on a fresh session`() =
        runComposeUiTest {
            val session = flatSession()
            setContent {
                MaterialTheme { TreePane(session = session, diagnostics = emptyList()) }
            }
            session.setLocked(nodeA, true)
            session.setHidden(nodeA, true)

            val renamed = session.renameNode(nodeB, "Bee")
            assertTrue(renamed is dev.rotalex.lutter.editing.command.CommandResult.Ok)
            assertTrue(session.undo())
            assertEquals(setOf(nodeA), session.lockedNodes.value)
            assertEquals(setOf(nodeA), session.hiddenNodes.value)

            val fresh =
                EditorSession.open(session.document, BuiltinEngine.schema())
            assertEquals(emptySet(), fresh.lockedNodes.value)
            assertEquals(emptySet(), fresh.hiddenNodes.value)
        }

    @Test
    fun `a diagnostic badges its tree row with the reason`() =
        runComposeUiTest {
            val session = flatSession()
            setContent {
                MaterialTheme {
                    TreePane(session = session, diagnostics = listOf(warningFor(nodeA)))
                }
            }

            onNodeWithContentDescription("Alpha needs attention", substring = true).assertIsDisplayed()
            onAllNodesWithText("Bravo needs attention").fetchSemanticsNodes().let {
                assertTrue(it.isEmpty(), "only the diagnosed row carries the badge")
            }
        }

    @Test
    fun `golden populated tree expanded`() =
        runDesktopComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        TreePane(session = session, diagnostics = listOf(warningFor(nodeA)))
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/tree-populated-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden populated tree compact`() =
        runDesktopComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        TreePane(session = session, diagnostics = emptyList())
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/tree-populated-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden tree with search active`() =
        runDesktopComposeUiTest {
            val session = nestedSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        TreePane(session = session, diagnostics = emptyList())
                    }
                }
            }
            onNodeWithTag("tree-search").performTextInput("Alpha")
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/tree-search-active.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden tree hidden and locked rows`() =
        runDesktopComposeUiTest {
            val session = flatSession()
            session.setLocked(nodeB, true)
            session.setHidden(nodeC, true)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        TreePane(session = session, diagnostics = emptyList())
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/tree-hidden-locked.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden tree mid-drag insertion line`() =
        runDesktopComposeUiTest {
            val session = flatSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(420.dp, 640.dp)) {
                        TreePane(session = session, diagnostics = emptyList())
                    }
                }
            }
            val bBounds = onNodeWithTag("tree-row:${nodeB.value}").fetchSemanticsNode().boundsInRoot
            val cBounds = onNodeWithTag("tree-row:${nodeC.value}").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput {
                down(center)
                advanceEventTime(500)
                moveBy(Offset(0f, cBounds.center.y - bBounds.center.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/tree-drag-insertion.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("tree-row:${nodeB.value}").performTouchInput { up() }
        }
}
