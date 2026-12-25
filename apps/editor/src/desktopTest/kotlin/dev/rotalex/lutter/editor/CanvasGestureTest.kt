package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.CanvasPane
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
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Live canvas drags: the rendered content itself tracks the gesture (preview document), the
 * insertion line names the exact slot the drop commits, cancel discards everything, and a
 * drag that starts on a node never also marquees.
 */
@OptIn(ExperimentalTestApi::class)
class CanvasGestureTest {
    private val nodeA = NodeId("n_a")
    private val nodeB = NodeId("n_b")
    private val nodeC = NodeId("n_c")

    private fun textLeaf(
        id: NodeId,
        text: String,
    ): Node =
        Node(
            id = id,
            type = ComponentType("m3.Text"),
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
                meta = DocumentMeta("CanvasGesture"),
                app = AppSpec("com.example.canvas", HOME),
                pages =
                    mapOf(
                        HOME to Page(id = HOME, name = "Home", route = "/home", root = root.id),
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

    private fun childrenOf(
        session: EditorSession,
        parent: NodeId,
    ): List<NodeId> =
        session.document.nodes[parent]
            ?.slots
            ?.values
            ?.flatten()
            .orEmpty()

    private fun offsetOf(
        session: EditorSession,
        id: NodeId,
    ): Pair<Float, Float>? {
        val entry =
            session.document.nodes[id]
                ?.modifiers
                ?.firstOrNull { it.type == ModifierType("layout.offset") }
                ?: return null

        fun arg(key: String): Float =
            ((entry.args[PropertyKey(key)] as? PropertyValue.Const)?.value as? Value.Dp)?.v ?: 0f
        return arg("x") to arg("y")
    }

    @Test
    fun `the dragged node renders at the pointer mid-drag and commits there in one undo`() =
        runComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val before = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center
            val start = before - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(start)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()

            val mid = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center
            assertTrue(
                mid.x - before.x in 50f..70f,
                "mid-drag the rendered node tracks the pointer (+60px), moved ${mid.x - before.x}",
            )
            onNodeWithTag("canvas-move-preview").assertIsDisplayed()
            onAllNodesWithTag("canvas-marquee").fetchSemanticsNodes().let {
                assertTrue(it.isEmpty(), "a drag on a node never marquees")
            }

            onNodeWithTag("canvas-surface").performTouchInput {
                moveBy(Offset(40f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            val committed = offsetOf(session, nodeA)
            assertTrue(
                committed != null && committed.first in 90f..110f,
                "drop commits the previewed 100px as about 100dp, was $committed",
            )
            assertTrue(session.undo(), "one undo for the whole drag")
            assertEquals(null, offsetOf(session, nodeA))
            assertTrue(!session.undo(), "the drag was exactly one undo step")
        }

    @Test
    fun `the dragged node renders at the pointer mid-drag at compact width`() =
        runComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        CanvasPane(session = session, runtime = runtime, state = state)
                    }
                }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val before = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center
            val start = before - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(start)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()

            val mid = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center
            assertTrue(
                mid.x - before.x in 50f..70f,
                "compact mid-drag rendered node tracks the pointer, moved ${mid.x - before.x}",
            )

            onNodeWithTag("canvas-surface").performTouchInput {
                moveBy(Offset(40f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            val committed = offsetOf(session, nodeA)
            assertTrue(
                committed != null && committed.first in 90f..110f,
                "compact drop commits about 100dp, was $committed",
            )
        }

    @Test
    fun `long-press reorder shows the insertion index it commits within a parent`() =
        runComposeUiTest {
            val session =
                sessionOf(
                    column(ROOT, listOf(nodeA, nodeB, nodeC)),
                    listOf(textLeaf(nodeA, "Alpha"), textLeaf(nodeB, "Bravo"), textLeaf(nodeC, "Charlie")),
                )
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val bCentre =
                onNodeWithText("Bravo").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            val cCentre =
                onNodeWithText("Charlie").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, cCentre.y - bCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()

            onNodeWithContentDescription("insertion-index-2").assertIsDisplayed()
            assertEquals(
                listOf(nodeA, nodeB, nodeC),
                childrenOf(session, ROOT),
                "nothing is committed while the reorder preview is up",
            )

            onNodeWithTag("canvas-surface").performTouchInput {
                up()
            }
            waitForIdle()

            assertEquals(
                listOf(nodeA, nodeC, nodeB),
                childrenOf(session, ROOT),
                "drop commits the index the line named",
            )
            assertTrue(session.undo(), "one undo for the reorder")
            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))
            assertTrue(!session.undo(), "the reorder was exactly one undo step")
        }

    @Test
    fun `long-press reorder reparents into the slot the insertion line names`() =
        runComposeUiTest {
            val inner = NodeId("n_inner")
            val session =
                sessionOf(
                    column(ROOT, listOf(inner, nodeB)),
                    listOf(
                        column(inner, listOf(nodeA)),
                        textLeaf(nodeA, "Alpha"),
                        textLeaf(nodeB, "Bravo"),
                    ),
                )
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val aCentre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            val bCentre =
                onNodeWithText("Bravo").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(aCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, bCentre.y - aCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()

            onNodeWithContentDescription("insertion-index-2").assertIsDisplayed()
            assertEquals(
                inner,
                DocumentIndex(session.document).parentOf(nodeA)?.parentId,
                "reparent is previewed only until the drop",
            )

            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertEquals(ROOT, DocumentIndex(session.document).parentOf(nodeA)?.parentId)
            assertEquals(listOf(inner, nodeB, nodeA), childrenOf(session, ROOT))
            assertEquals(
                emptyList(),
                childrenOf(session, inner),
                "the source slot is vacated by the same commit",
            )
            assertTrue(session.undo(), "one undo for the reparent")
            assertEquals(inner, DocumentIndex(session.document).parentOf(nodeA)?.parentId)
        }

    @Test
    fun `long-press reorder into an empty container commits index zero there`() =
        runComposeUiTest {
            val inner = NodeId("n_inner")
            val session =
                sessionOf(
                    column(ROOT, listOf(inner, nodeB)),
                    listOf(column(inner, emptyList()), textLeaf(nodeB, "Bravo")),
                )
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val bCentre =
                onNodeWithText("Bravo").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(-16f, -10f))
                advanceEventTime(100)
            }
            waitForIdle()

            val tagMerged =
                onAllNodesWithTag("canvas-insertion-line").fetchSemanticsNodes().map {
                    it.boundsInRoot
                }
            val tagUnmerged =
                onAllNodesWithTag("canvas-insertion-line", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .map { it.boundsInRoot }
            val descMerged =
                onAllNodesWithContentDescription("insertion-index-0")
                    .fetchSemanticsNodes()
                    .map { it.boundsInRoot }
            assertTrue(
                false,
                "LINEPROBE tagMerged=$tagMerged tagUnmerged=$tagUnmerged descMerged=$descMerged",
            )

            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertEquals(listOf(nodeB), childrenOf(session, inner))
            assertEquals(listOf(inner), childrenOf(session, ROOT))
        }

    @Test
    fun `resize renders at the previewed size mid-drag and commits it in one undo`() =
        runComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)

            val before = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(60f, 30f))
                advanceEventTime(100)
            }
            waitForIdle()

            val outlineCount =
                onAllNodesWithTag("canvas-resize-preview").fetchSemanticsNodes().size
            val moveOutlineCount =
                onAllNodesWithTag("canvas-move-preview").fetchSemanticsNodes().size
            assertTrue(
                outlineCount > 0,
                "mid-drag resize outline drawn (resize=$outlineCount move=$moveOutlineCount); " +
                    "handle=${onNodeWithTag("canvas-handle-bottom-right").fetchSemanticsNode().boundsInRoot}",
            )
            val mid = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot
            assertTrue(
                mid.width > before.width + 40f,
                "mid-drag the node renders at the previewed wider size: ${before.width} -> ${mid.width}",
            )

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
            waitForIdle()

            val size =
                session.document.nodes[nodeA]?.modifiers?.firstOrNull {
                    it.type == ModifierType("layout.size")
                }
            val width =
                ((size?.args?.get(PropertyKey("width")) as? PropertyValue.Const)?.value as? Value.Dp)?.v
            assertTrue(
                width != null && width in 90f..130f,
                "drop commits the previewed width (was ${before.width}px, now $width dp)",
            )
            assertTrue(session.undo(), "one undo for the resize")
            assertTrue(
                session.document.nodes[nodeA]?.modifiers?.none {
                    it.type == ModifierType("layout.size")
                } ?: false,
                "undo removes the committed size",
            )
        }

    @Test
    fun `cancelling a move leaves the document byte-identical and selection unchanged`() =
        runComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
            val before = JsonDocumentCodec.encode(session.document)

            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("canvas-move-preview").assertIsDisplayed()

            onNodeWithTag("canvas-surface").performTouchInput { cancel() }
            waitForIdle()

            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "cancel leaves the document byte-identical",
            )
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
            assertTrue(!session.undo(), "cancel pushes no undo entry")
        }

    @Test
    fun `a marquee from empty canvas selects without moving anything`() =
        runComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            onNodeWithTag("canvas-surface").performTouchInput {
                down(Offset(200f, 80f))
                advanceEventTime(100)
                moveBy(Offset(-160f, -60f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("canvas-marquee").assertIsDisplayed()
            onAllNodesWithTag("canvas-move-preview").fetchSemanticsNodes().let {
                assertTrue(it.isEmpty(), "a marquee never becomes a move")
            }

            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            val selected =
                when (val selection = session.selection.value) {
                    is EditorSelection.Node -> setOf(selection.id)
                    is EditorSelection.Nodes -> selection.ids
                    else -> emptySet()
                }
            assertEquals(setOf(nodeA), selected)
            assertEquals(null, offsetOf(session, nodeA), "marquee writes no offset")
            assertTrue(!session.undo(), "marquee selection is not an undoable edit")
        }

    @Test
    fun `golden mid-drag move expanded`() =
        runDesktopComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(80f, 40f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/drag-move-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-surface").performTouchInput { up() }
        }

    @Test
    fun `golden mid-reorder with insertion line expanded`() =
        runDesktopComposeUiTest {
            val session =
                sessionOf(
                    column(ROOT, listOf(nodeA, nodeB, nodeC)),
                    listOf(textLeaf(nodeA, "Alpha"), textLeaf(nodeB, "Bravo"), textLeaf(nodeC, "Charlie")),
                )
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val bCentre =
                onNodeWithText("Bravo").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            val cCentre =
                onNodeWithText("Charlie").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, cCentre.y - bCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/drag-reorder-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-surface").performTouchInput { up() }
        }

    @Test
    fun `golden mid-resize expanded`() =
        runDesktopComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(60f, 30f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/drag-resize-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
        }

    @Test
    fun `golden mid-drag move compact`() =
        runDesktopComposeUiTest {
            val session = sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        CanvasPane(session = session, runtime = runtime, state = state)
                    }
                }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val centre =
                onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(80f, 40f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/drag-move-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-surface").performTouchInput { up() }
        }
}
