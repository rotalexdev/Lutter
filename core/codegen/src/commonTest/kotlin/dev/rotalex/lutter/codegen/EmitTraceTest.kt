package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.model.ids.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The marker machinery behind [TracedFile], on its own.
 *
 * The fixture test proves the spans describe the generated files; this proves the scan itself,
 * which is where a nesting bug would hide — a stack that pops the wrong entry still produces spans
 * with plausible boundaries on a flat file, and only a nested one shows it.
 */
class EmitTraceTest {

    @Test
    fun `a nested marker pair closes innermost first and leaves clean text`() {
        val marked: String = "a" + open("outer") + "b" + open("inner") + "c" + TraceEnd + "d" + TraceEnd + "e"
        val (text, spans) = extractSpans(marked)

        assertEquals("abcde", text)
        assertEquals(
            listOf(EmitSpan(NodeId("inner"), 2, 3), EmitSpan(NodeId("outer"), 1, 4)),
            spans,
            "the inner range closes first, and the outer one still covers it",
        )
    }

    @Test
    fun `a file with no markers keeps its text and reports no spans`() {
        val (text, spans) = extractSpans("fun main() {}\n")

        assertEquals("fun main() {}\n", text)
        assertTrue(spans.isEmpty())
    }

    @Test
    fun `visible length does not count the markers`() {
        val marked: String = open("n") + "Box(" + TraceEnd

        assertEquals("Box(".length, visibleLength(marked))
        assertEquals("Box(".length, extractSpans(marked).first.length)
    }

    @Test
    fun `an unclosed range is refused rather than silently dropped`() {
        val marked: String = open("n") + "Box("

        val failure: Throwable? = runCatching { extractSpans(marked) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException, "an unclosed range must not pass: $failure")
    }

    @Test
    fun `the innermost span owns a character, and a line is where the span starts`() {
        val text: String = "fun page() {\n    Box {\n        Text()\n    }\n}\n"
        val boxStart: Int = text.indexOf("Box")
        val textStart: Int = text.indexOf("Text")
        val file = TracedFile(
            path = "Page.kt",
            text = text,
            spans = listOf(
                EmitSpan(NodeId("box"), boxStart, text.indexOf("}\n}")),
                EmitSpan(NodeId("text"), textStart, textStart + "Text()".length),
            ),
        )

        assertEquals(NodeId("text"), file.nodeAt(textStart))
        assertEquals(NodeId("box"), file.nodeAt(boxStart))
        assertEquals(NodeId("box"), file.spanOf(NodeId("box"))?.nodeId)
        assertNull(file.spanOf(NodeId("missing")))
        assertNull(file.nodeAt(text.length + 5))
        assertEquals(2, file.lineOf(file.spanOf(NodeId("box"))!!))
        assertEquals(3, file.lineOf(file.spanOf(NodeId("text"))!!))
    }

    private fun open(nodeId: String): String = traceMarker(EmitTrace(NodeId(nodeId)))
}
