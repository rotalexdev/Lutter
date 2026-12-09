package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.ids.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Phase 27 T4 at the model layer: a diagnostics row click selects what the finding names,
 * and the findings a panel may show are this session's own.
 */
class EditorDiagnosticsTest {

    private fun diagnostic(location: DiagnosticLocation): Diagnostic =
        Diagnostic(Severity.Warning, DiagnosticCode("test.finding"), location, "something is off")

    @Test
    fun `a finding naming a node selects it`() {
        val session = session()

        assertTrue(session.selectDiagnostic(diagnostic(DiagnosticLocation(nodeId = LEAF))))
        assertEquals(EditorSelection.Node(LEAF), session.selection.value)
    }

    @Test
    fun `a finding naming a page selects the page`() {
        val session = session()

        assertTrue(session.selectDiagnostic(diagnostic(DiagnosticLocation(pageId = HOME))))
        assertEquals(EditorSelection.Page(HOME), session.selection.value)
    }

    @Test
    fun `a finding naming a missing node selects nothing`() {
        val session = session()
        session.selectNodes(setOf(LEAF))

        assertFalse(session.selectDiagnostic(diagnostic(DiagnosticLocation(nodeId = NodeId("n_gone")))))
        assertEquals(EditorSelection.Node(LEAF), session.selection.value, "the selection is left alone")
    }

    @Test
    fun `a finding naming nothing in particular selects nothing`() {
        val session = session()

        assertFalse(session.selectDiagnostic(diagnostic(DiagnosticLocation())))
        assertEquals(EditorSelection.None, session.selection.value)
    }

    @Test
    fun `only this session's findings reach the panel`() {
        val finding = diagnostic(DiagnosticLocation(nodeId = LEAF))
        val document = editorDocument()
        val resolved = checkNotNull(
            dev.rotalex.lutter.analysis.Analyzer(
                editorSchema(),
            ).analyze(document).resolved,
        )

        val sessionRendered = PreviewState.Rendered(
            document = document,
            resolved = resolved,
            origin = PreviewOrigin.Session,
            diagnostics = listOf(finding),
        )
        assertEquals(listOf(finding), sessionRendered.findings())

        val externalRendered = sessionRendered.copy(origin = PreviewOrigin.External)
        assertEquals(emptyList(), externalRendered.findings(), "watched-file findings are not this document's")

        val refused = PreviewState.Refused(
            origin = PreviewOrigin.Session,
            diagnostics = listOf(finding),
            lastRendered = null,
        )
        assertEquals(listOf(finding), refused.findings())
    }
}
