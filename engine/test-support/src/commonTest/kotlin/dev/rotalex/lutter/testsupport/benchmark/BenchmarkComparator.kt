package dev.rotalex.lutter.testsupport.benchmark

/**
 * The run-to-run regression comparator, as a pure function of two median maps.
 *
 * It lives in `commonTest` beside [BenchmarkBaseline] rather than in the harness or in
 * workflow shell, for one reason: the gate's arithmetic must be testable without a clock.
 * A synthetic two-fold slowdown trips [REGRESSION_RATIO] here deterministically
 * (`BenchmarkComparatorTest`), which proves the gate can fail — something no amount of
 * green CI runs on real timings can show, because weather never volunteers the case.
 *
 * The tolerance is a ratio, never an absolute millisecond: a committed nanosecond is a fact
 * about the machine that recorded it (see [BenchmarkBaseline]), so the only honest
 * comparison is this run's median against the previous run's median on the same fleet.
 * Rows with no shared clock — absent or zero on either side — are skipped rather than
 * reported, mirroring the convention that `0` means "nobody measured this".
 */
internal object BenchmarkComparator {

    /** §29.3's ">20% regression", as a multiplier. The single definition every gate reads. */
    const val REGRESSION_RATIO: Double = 1.20

    /**
     * The previous run's medians, read from the cache file the workflow restores.
     *
     * The file holds `*.baselineNs <nanos>` lines (the same keys [BenchmarkBaseline] reads),
     * so the committed-baseline parser reads it too; anything that is not a positive
     * nanosecond count for a known row is dropped.
     */
    fun parsePrevious(text: String): Map<Scenario, Long> {
        val entries = BenchmarkBaseline.parse(text)
        return Scenario.values().mapNotNull { scenario ->
            val nanos = entries[BenchmarkBaseline.nanosKey(scenario)]?.toLongOrNull()
            if (nanos != null && nanos > 0) scenario to nanos else null
        }.toMap()
    }

    /**
     * One line per row whose ratio is past [REGRESSION_RATIO]; empty when the run is clean
     * or when no row shares a clock with [previous].
     */
    fun regressions(
        previous: Map<Scenario, Long>,
        current: Map<Scenario, Long>,
    ): List<String> = Scenario.values().mapNotNull { scenario ->
        val before = previous[scenario]?.takeIf { it > 0 } ?: return@mapNotNull null
        val now = current[scenario]?.takeIf { it > 0 } ?: return@mapNotNull null
        val ratio = now.toDouble() / before.toDouble()
        if (ratio > REGRESSION_RATIO) {
            "${scenario.name}: this run $now ns against the previous run $before ns is " +
                "${ratio}x, past the ${REGRESSION_RATIO}x ceiling"
        } else {
            null
        }
    }
}
