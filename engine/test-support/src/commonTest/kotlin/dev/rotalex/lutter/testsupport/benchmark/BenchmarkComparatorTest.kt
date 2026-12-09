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

        // The trailing zero line is dropped as unrecorded; Decode seeds from its real
        // recorded run, so every row is present at the same value.
        assertEquals(base, parsed)
    }

    @Test
    fun `the seed is the median across recorded runs, not the last one`() {
        // Five seeded runs for Decode with one fast and one slow outlier: the seed is the
        // middle value, so neither outlier sets the bar the next run must clear.
        val text = listOf(100L, 1_000L, 200L, 300L, 2_000L).joinToString("\n") { nanos ->
            "decode.baselineNs $nanos"
        }

        val parsed = BenchmarkComparator.parsePrevious(text)

        assertEquals(mapOf(Scenario.Decode to 300L), parsed)
    }

    @Test
    fun `a ratio excursion inside the noise floor does not trip the gate`() {
        // The command row at microsecond scale: twice the seed is past the ratio and
        // still nowhere near a twentieth of its 15 ms ceiling.
        val previous = mapOf(Scenario.Command to 2_000L)
        val current = mapOf(Scenario.Command to 4_000L)

        assertTrue(BenchmarkComparator.regressions(previous, current).isEmpty())
        // Past the floor, the same 2x trips as before.
        val slow = mapOf(Scenario.Command to 2_000_000L)
        assertEquals(1, BenchmarkComparator.regressions(previous, slow).size)
    }
}
