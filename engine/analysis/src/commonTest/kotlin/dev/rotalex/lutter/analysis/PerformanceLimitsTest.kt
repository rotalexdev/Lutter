package dev.rotalex.lutter.analysis

import dev.rotalex.lutter.analysis.diagnostic.DiagnosticCodes
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pass 1's `perf.*` rows: each metric warns in its band and fails at its ceiling.
 *
 * The limits are shrunk per test so the documents stay small; the default ceilings are
 * asserted separately against a generated thousand-child column, which is the acceptance
 * shape §32 Phase 26 names — a thousand-node column must fail CI, not warn on it.
 */
class PerformanceLimitsTest {

    private fun analyzerWith(limits: PerformanceLimits): Analyzer<String, String, String> =
        Analyzer(testSchema(), limits)

    private val smallLimits = PerformanceLimits(
        columnWarningChildren = 3,
        columnErrorChildren = 5,
        depthWarning = 3,
        depthError = 5,
        nodeWarning = 10,
        nodeError = 20,
    )

    private fun wideDocument(children: Int) = homeDocument {
        node(ColumnType) {
            val ids = (1..children).map { i ->
                node(TextType) { prop("text", Value.Str("c$i")) }
            }
            slot("children", ids)
        }
    }

    @Test
    fun `a column past the warning band warns but still resolves`() {
        val result = analyzerWith(smallLimits).analyze(wideDocument(3))

        val finding = result.diagnostics.single { it.code == DiagnosticCodes.PerfLargeColumn }
        assertEquals(Severity.Warning, finding.severity)
        assertTrue(result.resolved != null, "a warning must not block resolution: ${result.diagnostics}")
    }

    @Test
    fun `a column past the error ceiling is an error`() {
        val result = analyzerWith(smallLimits).analyze(wideDocument(5))

        val finding = result.diagnostics.single { it.code == DiagnosticCodes.PerfLargeColumn }
        assertEquals(Severity.Error, finding.severity)
        assertTrue(result.hasErrors, "expected errors, got ${result.diagnostics}")
    }

    @Test
    fun `a narrow column emits none of the large column code`() {
        val codes = analyzerWith(smallLimits).analyze(wideDocument(2)).diagnostics.map { it.code.value }

        assertTrue(codes.none { it == DiagnosticCodes.PerfLargeColumn.value }, "got $codes")
    }

    @Test
    fun `deep nesting past the warning band warns`() {
        val document = homeDocument {
            node(ColumnType) {
                val middle = node(ColumnType) {
                    val inner = node(ColumnType) {
                        val leaf = node(TextType) { prop("text", Value.Str("deep")) }
                        slot("children", listOf(leaf))
                    }
                    slot("children", listOf(inner))
                }
                slot("children", listOf(middle))
            }
        }

        val result = analyzerWith(smallLimits).analyze(document)
        val finding = result.diagnostics.single { it.code == DiagnosticCodes.PerfDeepNesting }
        assertEquals(Severity.Warning, finding.severity)
    }

    @Test
    fun `shallow nesting emits none of the deep nesting code`() {
        val codes = analyzerWith(smallLimits).analyze(validDocument()).diagnostics.map { it.code.value }

        assertTrue(codes.none { it == DiagnosticCodes.PerfDeepNesting.value }, "got $codes")
    }

    @Test
    fun `a document past the node budget warns in the band and errors at the ceiling`() {
        val warned = analyzerWith(smallLimits).analyze(wideDocument(10))
        val warning = warned.diagnostics.single { it.code == DiagnosticCodes.PerfNodeBudget }
        assertEquals(Severity.Warning, warning.severity)

        val failed = analyzerWith(smallLimits).analyze(wideDocument(20))
        val error = failed.diagnostics.single { it.code == DiagnosticCodes.PerfNodeBudget }
        assertEquals(Severity.Error, error.severity)
    }

    @Test
    fun `a small document emits none of the node budget code`() {
        val codes = analyzerWith(smallLimits).analyze(validDocument()).diagnostics.map { it.code.value }

        assertTrue(codes.none { it == DiagnosticCodes.PerfNodeBudget.value }, "got $codes")
    }

    @Test
    fun `the default ceiling rejects a thousand child column`() {
        // §32 Phase 26 acceptance, at the shipped defaults: 1,001 children in one Column.
        val result = Analyzer(testSchema()).analyze(wideDocument(1_001))

        val finding = result.diagnostics.single { it.code == DiagnosticCodes.PerfLargeColumn }
        assertEquals(Severity.Error, finding.severity)
        assertTrue(result.hasErrors, "expected errors, got ${result.diagnostics}")
    }
}
