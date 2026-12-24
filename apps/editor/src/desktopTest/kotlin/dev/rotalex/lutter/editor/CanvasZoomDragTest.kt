package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.CanvasPane
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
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

    private fun offsetSession(): EditorSession {
        val leaf =
            Node(
                id = LEAF,
                type = LABEL,
                props = mapOf(TEXT to HELLO),
            )
        return session(document = editorDocument(leaf = leaf), schema = editorSchema())
    }

    private fun runtimeFor(session: EditorSession): Pair<UiRuntime, PreviewState.Rendered> {
        val schema = editorSchema()
        val resolved: ResolvedDocument =
            Analyzer(schema).analyze(session.document).resolved ?: error("the fixture must resolve")
        return UiRuntime(
            RendererRegistryBuilder()
                .apply {
                    register(PANEL, PanelRenderer)
                    register(LABEL, LabelRenderer)
                }.build(),
            ModifierApplierRegistryBuilder().build(),
            Implementations.None,
            schema,
        ) to PreviewState.Rendered(session.document, resolved, PreviewOrigin.Session)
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

            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(center)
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

            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(center)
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

            repeat(7) {
                onNodeWithTag("canvas-surface").performMouseInput {
                    moveTo(center)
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
    fun `probe tap points at unit zoom`() =
        runComposeUiTest {
            val session = offsetSession()
            val (runtime, state) = runtimeFor(session)
            var measuredNow: Map<dev.rotalex.lutter.model.ids.NodeId, dev.rotalex.lutter.editor.CanvasBox> =
                emptyMap()
            setContent {
                MaterialTheme {
                    CanvasPane(
                        session = session,
                        runtime = runtime,
                        state = state,
                        modifier = Modifier,
                        onMeasured = { measuredNow = it },
                    )
                }
            }
            waitForIdle()

            val surface = onNodeWithTag("canvas-surface").fetchSemanticsNode().boundsInRoot
            val rendered = onNodeWithText("Hello").fetchSemanticsNode().boundsInRoot
            val measuredText = measuredNow.toString()
            val centreLocal = rendered.center - surface.topLeft
            val points =
                listOf(
                    "centre-local" to centreLocal,
                    "centre-local-up6" to (centreLocal + Offset(0f, -6f)),
                    "rendered-centre-as-local" to rendered.center,
                    "origin" to Offset(2f, 2f),
                )
            val results = mutableListOf<String>()
            for ((label, point) in points) {
                session.select(EditorSelection.None)
                onNodeWithTag("canvas-surface").performTouchInput { click(point) }
                waitForIdle()
                results +=
                    "$label($point)=${session.selection.value}; selNodes=${onAllNodesWithTag(
                        "canvas-selection",
                    ).fetchSemanticsNodes().size}"
            }
            session.select(EditorSelection.Node(LEAF))
            waitForIdle()
            val outlines =
                onAllNodesWithTag("canvas-selection")
                    .fetchSemanticsNodes()
                    .map { it.boundsInRoot }
            onNodeWithText("Hello").performClick()
            waitForIdle()
            results += "after-programmatic-select outlines=$outlines"
            results += "after-text-click selection=${session.selection.value}"
            assertTrue(
                results.any { it.contains("Node(id=n_leaf)") },
                "probe rendered=$rendered surface=$surface measured=$measuredText results=$results",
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
            onNodeWithTag("canvas-surface").performTouchInput { click(start) }
            waitForIdle()
            assertEquals(
                EditorSelection.Node(LEAF),
                session.selection.value,
                "probe: tap at unit zoom selects; rendered=$rendered surface=$surface",
            )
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

    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }
}
