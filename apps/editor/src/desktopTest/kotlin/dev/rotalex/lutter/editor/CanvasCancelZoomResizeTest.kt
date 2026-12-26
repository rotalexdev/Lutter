package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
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
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Escape cancels every canvas gesture (move, marquee, reorder, resize) without writing;
 * resize starts from the node's current size at any zoom; and the compact-width proofs
 * the first drag pass left at move-only.
 */
@OptIn(ExperimentalTestApi::class)
class CanvasCancelZoomResizeTest {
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
                meta = DocumentMeta("CanvasCancelZoomResize"),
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

    private fun singleSession(): EditorSession =
        sessionOf(column(ROOT, listOf(nodeA)), listOf(textLeaf(nodeA, "Alpha")))

    private fun flatSession(): EditorSession =
        sessionOf(
            column(ROOT, listOf(nodeA, nodeB, nodeC)),
            listOf(textLeaf(nodeA, "Alpha"), textLeaf(nodeB, "Bravo"), textLeaf(nodeC, "Charlie")),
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

    private fun androidx.compose.ui.test.SemanticsNodeInteractionsProvider.canvasCentreOf(text: String): Offset {
        val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
        return onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center - surface.topLeft
    }

    @Test
    fun `escape cancels a move and writes nothing`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }
            val centre = canvasCentreOf("Alpha")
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

            onNodeWithTag("canvas-surface").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "escape mid-move leaves the document byte-identical",
            )
            assertEquals(null, offsetOf(session, nodeA))
            assertTrue(!session.undo(), "escape pushes no undo entry")
        }

    @Test
    fun `escape cancels a marquee and selects nothing`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }
            val before = JsonDocumentCodec.encode(session.document)

            onNodeWithTag("canvas-surface").performTouchInput {
                down(Offset(200f, 80f))
                advanceEventTime(100)
                moveBy(Offset(-160f, -60f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("canvas-marquee").assertIsDisplayed()

            onNodeWithTag("canvas-surface").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertEquals(EditorSelection.None, session.selection.value)
            assertTrue(before.contentEquals(JsonDocumentCodec.encode(session.document)))
            assertTrue(!session.undo(), "escape pushes no undo entry")
        }

    @Test
    fun `escape cancels a reorder and writes nothing`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }
            val before = JsonDocumentCodec.encode(session.document)
            val bCentre = canvasCentreOf("Bravo")
            val cCentre = canvasCentreOf("Charlie")

            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, cCentre.y - bCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("canvas-drop-target").assertIsDisplayed()

            onNodeWithTag("canvas-surface").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))
            assertTrue(before.contentEquals(JsonDocumentCodec.encode(session.document)))
            assertTrue(!session.undo(), "escape pushes no undo entry")
        }

    @Test
    fun `escape cancels a resize and writes nothing`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }
            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
            val before = JsonDocumentCodec.encode(session.document)

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithTag("canvas-resize-preview").assertIsDisplayed()

            onNodeWithTag("canvas-surface").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
            waitForIdle()

            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "escape mid-resize leaves the document byte-identical",
            )
            assertTrue(!session.undo(), "escape pushes no undo entry")
        }

    @Test
    fun `tapping a node at half zoom selects it`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val anchor = canvasCentreOf("Alpha")
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchor)
                    scroll(Offset(0f, 1f))
                }
                waitForIdle()
            }
            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()

            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
        }

    @Test
    fun `tapping a node at unit zoom selects it`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()

            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
        }

    @Test
    fun `resize at double zoom starts from the current size`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val unitWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            val anchor = canvasCentreOf("Alpha")
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchor)
                    scroll(Offset(0f, -1f))
                }
                waitForIdle()
            }
            val beforeWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            val scaleEstimate = beforeWidth / unitWidth
            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()
            val midWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            assertTrue(
                midWidth > beforeWidth + 10f,
                "at double zoom the preview grows from the current size: " +
                    "$beforeWidth -> $midWidth",
            )

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
            waitForIdle()
            val size =
                session.document.nodes[nodeA]?.modifiers?.firstOrNull {
                    it.type == ModifierType("layout.size")
                }
            val width =
                ((size?.args?.get(PropertyKey("width")) as? PropertyValue.Const)?.value as? Value.Dp)?.v
            // Layout base is ~36dp (semantics width includes font padding); 60px drag
            // minus the ~18px touch slop at the settled ~1.95x scale commits ~58dp.
            assertTrue(
                width != null && width in 50f..66f,
                "at double zoom 60 screen px (minus slop) commits about 58dp total, was $width " +
                    "(beforeWidthPx=$beforeWidth unitWidthPx=$unitWidth midWidthPx=$midWidth)",
            )
            assertTrue(session.undo(), "one undo for the zoomed resize")
        }

    @Test
    fun `resize at half zoom starts from the current size`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val unitWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            val anchor = canvasCentreOf("Alpha")
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchor)
                    scroll(Offset(0f, 1f))
                }
                waitForIdle()
            }
            val beforeWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            val scaleEstimate = beforeWidth / unitWidth
            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)

            onNodeWithTag("canvas-handle-left").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(-60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()
            val midWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            assertTrue(
                midWidth > beforeWidth + 5f,
                "at half zoom the preview grows from the current size: $beforeWidth -> $midWidth",
            )

            onNodeWithTag("canvas-handle-left").performTouchInput { up() }
            waitForIdle()
            val size =
                session.document.nodes[nodeA]?.modifiers?.firstOrNull {
                    it.type == ModifierType("layout.size")
                }
            val width =
                ((size?.args?.get(PropertyKey("width")) as? PropertyValue.Const)?.value as? Value.Dp)?.v
            // Layout base is ~36dp; 60px minus slop at the settled ~0.51x scale commits
            // about 36 + 42/0.51 = ~118dp total.
            assertTrue(
                width != null && width in 102f..142f,
                "at half zoom 60 screen px (minus slop) commits about 118dp total, was $width " +
                    "(beforeWidthPx=$beforeWidth unitWidthPx=$unitWidth midWidthPx=$midWidth)",
            )
            assertTrue(session.undo(), "one undo for the zoomed resize")
        }

    @Test
    fun `insertion into the non-empty first slot commits index zero`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val aCentre = canvasCentreOf("Alpha")
            val bCentre = canvasCentreOf("Bravo")
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, aCentre.y - bCentre.y - 10f))
                advanceEventTime(100)
            }
            waitForIdle()
            onNodeWithContentDescription("insertion-index-0").assertIsDisplayed()

            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()

            assertEquals(listOf(nodeB, nodeA, nodeC), childrenOf(session, ROOT))
            assertTrue(session.undo(), "one undo for the first-slot reorder")
            assertEquals(listOf(nodeA, nodeB, nodeC), childrenOf(session, ROOT))
        }

    @Test
    fun `undo after a drag restores the serialized document exactly`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }
            val before = JsonDocumentCodec.encode(session.document)
            val centre = canvasCentreOf("Alpha")

            onNodeWithTag("canvas-surface").performTouchInput {
                down(centre)
                advanceEventTime(100)
                moveBy(Offset(80f, 20f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            assertTrue(
                !before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "the drag changed the document",
            )

            assertTrue(session.undo(), "one undo for the drag")
            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "undo restores the serialized document byte for byte",
            )
            assertTrue(!session.undo(), "the drag was exactly one undo step")
        }

    @Test
    fun `mid-drag reorder at compact width previews and commits the named index`() =
        runComposeUiTest {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        CanvasPane(session = session, runtime = runtime, state = state)
                    }
                }
            }

            val bCentre = canvasCentreOf("Bravo")
            val cCentre = canvasCentreOf("Charlie")
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, cCentre.y - bCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()

            onNodeWithContentDescription("insertion-index-2").assertIsDisplayed()
            val bravoMid = onNodeWithText("Bravo").fetchSemanticsNode().boundsInRoot.center
            val charlieMid = onNodeWithText("Charlie").fetchSemanticsNode().boundsInRoot.center
            assertTrue(
                bravoMid.y > charlieMid.y,
                "compact mid-drag Bravo already renders after Charlie: $bravoMid vs $charlieMid",
            )

            onNodeWithTag("canvas-surface").performTouchInput { up() }
            waitForIdle()
            assertEquals(listOf(nodeA, nodeC, nodeB), childrenOf(session, ROOT))
        }

    @Test
    fun `mid-drag resize at compact width renders the previewed size`() =
        runComposeUiTest {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 844.dp)) {
                        CanvasPane(session = session, runtime = runtime, state = state)
                    }
                }
            }

            val centre = canvasCentreOf("Alpha")
            onNodeWithTag("canvas-surface").performTouchInput { click(centre) }
            waitForIdle()
            assertEquals(EditorSelection.Node(nodeA), session.selection.value)
            val beforeWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(60f, 0f))
                advanceEventTime(100)
            }
            waitForIdle()
            val midWidth = onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.width
            assertTrue(
                midWidth > beforeWidth + 40f,
                "compact mid-drag resize renders wider: $beforeWidth -> $midWidth",
            )

            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
            waitForIdle()
            val size =
                session.document.nodes[nodeA]?.modifiers?.firstOrNull {
                    it.type == ModifierType("layout.size")
                }
            val width =
                ((size?.args?.get(PropertyKey("width")) as? PropertyValue.Const)?.value as? Value.Dp)?.v
            assertTrue(width != null && width in 90f..118f, "compact resize commits, was $width")
        }

    @Test
    fun `golden mid-reorder compact`() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            val session = flatSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val bCentre = canvasCentreOf("Bravo")
            val cCentre = canvasCentreOf("Charlie")
            onNodeWithTag("canvas-surface").performTouchInput {
                down(bCentre)
                advanceEventTime(500)
                moveBy(Offset(0f, cCentre.y - bCentre.y + 10f))
                advanceEventTime(100)
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/drag-reorder-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-surface").performTouchInput { up() }
        }

    @Test
    fun `golden mid-resize compact`() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            val session = singleSession()
            val (runtime, state) = rendered(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val centre = canvasCentreOf("Alpha")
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
                "src/desktopTest/snapshots/drag-resize-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
            onNodeWithTag("canvas-handle-bottom-right").performTouchInput { up() }
        }

    @Test
    fun `compact drag goldens differ from the expanded captures`() {
        fun sha256(file: String): String =
            MessageDigest
                .getInstance("SHA-256")
                .digest(File("src/desktopTest/snapshots/$file").readBytes())
                .joinToString("") { "%02x".format(it) }

        assertTrue(
            sha256("drag-move-compact.png") != sha256("drag-move-expanded.png"),
            "compact move golden is a real compact capture, not the expanded one",
        )
        assertTrue(
            sha256("drag-reorder-compact.png") != sha256("drag-reorder-expanded.png"),
            "compact reorder golden is a real compact capture, not the expanded one",
        )
        assertTrue(
            sha256("drag-resize-compact.png") != sha256("drag-resize-expanded.png"),
            "compact resize golden is a real compact capture, not the expanded one",
        )
    }
}
