package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.CanvasPane
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.UiRuntime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The zoom transform as a user meets it: at a viewport scale other than 1, a tap must land on
 * the node drawn under it, and a drag of N screen pixels must move the node by N/scale dp —
 * the same distance the preview shows, because the drop commits once.
 */
@OptIn(ExperimentalTestApi::class)
class CanvasZoomDragTest {
    private fun offsetSession(): EditorSession {
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Text"),
                props = mapOf(TEXT to HELLO),
            )
        return session(
            document =
                editorDocument(rootType = ComponentType("core.Column"), leaf = leaf),
            schema = BuiltinEngine.schema(),
        )
    }

    private fun runtimeFor(session: EditorSession): Pair<UiRuntime, PreviewState.Rendered> {
        val schema = BuiltinEngine.schema()
        val resolved: ResolvedDocument =
            Analyzer(schema).analyze(session.document).resolved ?: error("the fixture must resolve")
        return BuiltinEngine.runtime(schema) to
            PreviewState.Rendered(session.document, resolved, PreviewOrigin.Session)
    }

    private fun offsetX(session: EditorSession): Float? {
        val offset =
            session.document.nodes[LEAF]
                ?.modifiers
                ?.firstOrNull { it.type == ModifierType("layout.offset") }
        return ((offset?.args?.get(PropertyKey("x")) as? PropertyValue.Const)?.value as? Value.Dp)?.v
    }

    @Test
    fun `tapping a node at double zoom selects it`() =
        runComposeUiTest {
            val session = offsetSession()
            val (runtime, state) = runtimeFor(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val anchorLocal =
                onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot.center -
                    onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot.topLeft
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchorLocal)
                    scroll(Offset(0f, -1f))
                }
                waitForIdle()
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val rendered = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
            val tapLocal = rendered.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput { click(tapLocal) }
            waitForIdle()

            assertEquals(
                EditorSelection.Node(LEAF),
                session.selection.value,
                "a tap at the node's rendered position selects it at double zoom",
            )
        }

    @Test
    fun `dragging at double zoom moves by screen pixels divided by the scale`() =
        runComposeUiTest {
            val session = offsetSession()
            val (runtime, state) = runtimeFor(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val anchorLocal =
                onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot.center -
                    onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot.topLeft
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchorLocal)
                    scroll(Offset(0f, -1f))
                }
                waitForIdle()
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val rendered = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
            val start = rendered.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(start)
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            val moved = offsetX(session)
            assertTrue(
                moved != null && moved in 44f..60f,
                "100 screen px at ~2x zoom should move about 50dp, was $moved",
            )
        }

    @Test
    fun `dragging at half zoom moves by screen pixels divided by the scale`() =
        runComposeUiTest {
            val session = offsetSession()
            val (runtime, state) = runtimeFor(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val anchorLocal =
                onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot.center -
                    onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot.topLeft
            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(anchorLocal)
                    scroll(Offset(0f, 1f))
                }
                waitForIdle()
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val rendered = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
            val start = rendered.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(start)
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            val moved = offsetX(session)
            assertTrue(
                moved != null && moved in 175f..215f,
                "100 screen px at ~0.5x zoom should move about 195dp, was $moved",
            )
        }

    @Test
    fun `dragging at unit zoom moves by screen pixels in dp`() =
        runComposeUiTest {
            val session = offsetSession()
            val (runtime, state) = runtimeFor(session)
            setContent {
                MaterialTheme { CanvasPane(session = session, runtime = runtime, state = state) }
            }

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val rendered = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
            val start = rendered.center - surface.topLeft
            onNodeWithTag("canvas-surface").performTouchInput {
                down(start)
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                moveBy(Offset(50f, 0f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            val moved = offsetX(session)
            assertTrue(
                moved != null && moved in 98f..102f,
                "100 screen px at unit zoom and density 1 should move 100dp, was $moved; selection=${session.selection.value}; modifiers=${session.document.nodes[LEAF]?.modifiers}",
            )
        }
}
