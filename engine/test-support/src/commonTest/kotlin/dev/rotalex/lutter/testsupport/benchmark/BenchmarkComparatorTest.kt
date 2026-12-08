package dev.rotalex.lutter.testsupport.benchmark

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The gate proving it can fail: synthetic medians, no clock involved.
 *
 * A deliberate two-fold slowdown of one row must produce exactly that row; an unchanged
 * run and a run at exactly the ceiling must produce nothing.
 */
class BenchmarkComparatorTest {

    private val base: Map<Scenario, Long> = Scenario.values().associateWith { 1_000_000_000L }

    @Test
    fun `a two fold slowdown trips exactly the slowed row`() {
        val current = base + (Scenario.Analyze to 2_000_000_000L)

        val regressions = BenchmarkComparator.regressions(base, current)

        assertEquals(1, regressions.size, "got $regressions")
        assertTrue(regressions.single().startsWith("Analyze:"), "got $regressions")
    }

    @Test
    fun `an unchanged run and a run at the ceiling are clean`() {
        assertTrue(BenchmarkComparator.regressions(base, base).isEmpty())
        val atCeiling = base + (Scenario.Decode to 1_200_000_000L)
        assertTrue(
            BenchmarkComparator.regressions(base, atCeiling).none { it.startsWith("Decode:") },
            "exactly ${BenchmarkComparator.REGRESSION_RATIO}x is the ceiling, not past it",
        )
    }

    @Test
    fun `rows with no shared clock are skipped, not reported`() {
        val previous = base - Scenario.Encode
        val current = base - Scenario.Codegen + (Scenario.Encode to 9_000_000_000L)

        val regressions = BenchmarkComparator.regressions(previous, current)

        assertTrue(regressions.none { it.startsWith("Encode:") }, "got $regressions")
        assertTrue(regressions.none { it.startsWith("Codegen:") }, "got $regressions")
    }

    @Test
    fun `the previous medians parse from the cache file shape`() {
        val text = Scenario.values().joinToString("\n") { scenario ->
            "${BenchmarkBaseline.nanosKey(scenario)} 1000000000"
        } + "\ndecode.baselineNs 0\n"

        val parsed = BenchmarkComparator.parsePrevious(text)

        // The trailing zero line overwrites Decode's parsed value in the map the parser
        // builds, so Decode drops out rather than comparing against a zero clock.
        assertEquals(base - Scenario.Decode, parsed)
    }
}
