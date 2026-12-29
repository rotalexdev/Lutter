package dev.rotalex.lutter.editor

import dev.rotalex.lutter.codegen.EmitSpan
import dev.rotalex.lutter.codegen.TracedFile
import dev.rotalex.lutter.model.ids.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pane's two decisions — which file, which lines — without a window.
 *
 * The composable is deliberately not asserted here: what can be wrong is the arithmetic, and every
 * way it can be wrong is a pair of offsets in a string. The UI test in `:apps:desktop` proves the
 * pane scrolls to what this returns; this proves the value it scrolls to.
 */
class CodeMirrorTest {
    @Test
    fun `the selected node chooses the file its span lives in`() {
        val home = file("screens/HomeScreen.kt", text = "Column(\n    Text()\n)\n", "n_text" to "Text()")
        val settings = file("screens/SettingsScreen.kt", text = "Column(\n)\n", "n_settings" to "Column(")

        val mirror = codeMirror(listOf(home, settings), NodeId("n_settings"))

        assertEquals("screens/SettingsScreen.kt", mirror?.path)
        assertEquals(listOf("Column(", ")"), mirror?.lines)
        assertEquals(0..0, mirror?.highlight)
    }

    @Test
    fun `nothing selected shows the first file, untinted`() {
        val home = file("App.kt", text = "Box(\n)\n", "n_box" to "Box(")

        val mirror = codeMirror(listOf(home), selected = null)

        assertEquals("App.kt", mirror?.path)
        assertNull(mirror?.highlight)
        assertEquals(0, mirror?.anchor)
    }

    @Test
    fun `a node no file traces falls back to the first file rather than an empty pane`() {
        val home = file("App.kt", text = "Box(\n)\n", "n_box" to "Box(")

        val mirror = codeMirror(listOf(home), NodeId("n_outlet"))

        assertEquals("App.kt", mirror?.path)
        assertNull(mirror?.highlight)
    }

    @Test
    fun `a call that wraps highlights every line it covers`() {
        val text = "fun page() {\n    Card {\n        Text()\n    }\n}\n"
        val start = text.indexOf("Card")
        val end = text.indexOf("}\n}") + 1
        val home = file("Home.kt", text, "n_card" to text.substring(start, end))

        val mirror = codeMirror(listOf(home), NodeId("n_card"))

        assertEquals(1..3, mirror?.highlight)
        assertEquals(0, mirror?.anchor)
    }

    @Test
    fun `the anchor keeps two lines of context above the selection`() {
        val lines = (1..8).joinToString("\n") { "line$it()" } + "\n"
        val last = "line8()"
        val home = file("Long.kt", lines, "n_last" to last)

        val mirror = codeMirror(listOf(home), NodeId("n_last"))

        assertEquals(7..7, mirror?.highlight)
        assertEquals(5, mirror?.anchor)
        assertEquals(8, mirror?.lines?.size)
    }

    @Test
    fun `a file with no newline at the end does not grow an empty line`() {
        val home = file("One.kt", "Box()", "n_box" to "Box()")

        assertEquals(listOf("Box()"), codeMirror(listOf(home), null)?.lines)
    }

    @Test
    fun `a refusal shows nothing rather than an empty file`() {
        assertNull(codeMirror(emptyList(), NodeId("n_box")))
    }

    @Test
    fun `offset resolution picks the innermost call on a shared line`() {
        val text = "Row(Text(\"a\"), Text(\"b\"))\n"
        val first = text.indexOf("Text(\"a\")")
        val second = text.indexOf("Text(\"b\")")
        val traced =
            TracedFile(
                path = "F.kt",
                text = text,
                spans =
                    listOf(
                        EmitSpan(NodeId("n_row"), text.indexOf("Row"), text.indexOf("\n")),
                        EmitSpan(NodeId("n_a"), first, first + "Text(\"a\")".length),
                        EmitSpan(NodeId("n_b"), second, second + "Text(\"b\")".length),
                    ),
            )

        assertEquals(NodeId("n_a"), nodeAtOffset(traced, first + 1))
        assertEquals(NodeId("n_b"), nodeAtOffset(traced, second + 1))
        assertEquals(NodeId("n_row"), nodeAtOffset(traced, text.indexOf("Row") + 1))
        assertNull(nodeAtOffset(traced, text.indexOf("\n")))
    }

    @Test
    fun `multi-selection highlights every traced range with the primary first`() {
        val text = "fun p() {\n    Text(\"a\")\n    Text(\"b\")\n}\n"
        val a = text.indexOf("Text(\"a\")")
        val b = text.indexOf("Text(\"b\")")
        val traced =
            TracedFile(
                path = "F.kt",
                text = text,
                spans =
                    listOf(
                        EmitSpan(NodeId("n_a"), a, a + "Text(\"a\")".length),
                        EmitSpan(NodeId("n_b"), b, b + "Text(\"b\")".length),
                    ),
            )
        val selection = EditorSelection.Nodes(setOf(NodeId("n_a"), NodeId("n_b")), NodeId("n_b"))

        val mirror = codeMirror(listOf(traced), selection)

        assertEquals("F.kt", mirror?.path)
        assertEquals(listOf(2..2, 1..1), mirror?.highlights)
        assertEquals(2..2, mirror?.highlight)
    }

    @Test
    fun `a page selection highlights the page root range`() {
        val text = "fun Settings() {\n    Column {}\n}\n"
        val start = text.indexOf("Column")
        val traced =
            TracedFile(
                path = "screens/SettingsScreen.kt",
                text = text,
                spans = listOf(EmitSpan(ROOT, start, text.indexOf("\n", start))),
            )

        assertEquals(1..1, pageRange(traced, ROOT))
        assertNull(pageRange(traced, NodeId("n_absent")))
    }

    @Test
    fun `the baseline captures once and reset re-baselines`() {
        val baseline = CodeBaseline()
        val first = mapOf("App.kt" to "a()\n")

        assertEquals(first, baseline.capture(first))
        assertEquals(first, baseline.capture(mapOf("App.kt" to "b()\n")))
        assertTrue(baseline.held)

        baseline.reset()
        assertEquals(mapOf("App.kt" to "b()\n"), baseline.capture(mapOf("App.kt" to "b()\n")))
    }

    private fun file(
        path: String,
        text: String,
        span: Pair<String, String>,
    ): TracedFile {
        val (node, written) = span
        val start = text.indexOf(written)
        return TracedFile(
            path = path,
            text = text,
            spans = listOf(EmitSpan(NodeId(node), start, start + written.length)),
        )
    }
}
