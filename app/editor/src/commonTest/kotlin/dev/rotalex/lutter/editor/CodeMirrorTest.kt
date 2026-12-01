package dev.rotalex.lutter.editor

import dev.rotalex.lutter.codegen.EmitSpan
import dev.rotalex.lutter.codegen.TracedFile
import dev.rotalex.lutter.model.ids.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The pane's two decisions — which file, which lines — without a window.
 *
 * The composable is deliberately not asserted here: what can be wrong is the arithmetic, and every
 * way it can be wrong is a pair of offsets in a string. The UI test in `:desktopApp` proves the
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

        // A slot outlet draws no box of its own, so the generator gives it no span: the selection
        // is still a place on the canvas and the pane still has something to read.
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

        // Lines are zero-based here and one-based in the generator's own `lineOf`, and this is
        // where the two meet: `Card` starts on the second line and its lambda closes on the fourth.
        assertEquals(1..3, mirror?.highlight)
        assertEquals(0, mirror?.anchor)
    }

    @Test
    fun `the anchor keeps two lines of context above the selection`() {
        val lines = (1..8).joinToString("\n") { "line$it()" } + "\n"
        val last = "line8()"
        val home = file("Long.kt", lines, "n_last" to last)

        val mirror = codeMirror(listOf(home), NodeId("n_last"))

        // Line eight is index seven; two lines of context put the pane's top at index five.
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

    private fun file(path: String, text: String, span: Pair<String, String>): TracedFile {
        val (node, written) = span
        val start = text.indexOf(written)
        return TracedFile(
            path = path,
            text = text,
            spans = listOf(EmitSpan(NodeId(node), start, start + written.length)),
        )
    }
}
