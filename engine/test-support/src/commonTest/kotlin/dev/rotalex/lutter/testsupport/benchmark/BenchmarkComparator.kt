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
 * comparison is this run's median against the previous runs' median on the same fleet.
 * Rows with no shared clock — absent or zero on either side — are skipped rather than
 * reported, mirroring the convention that `0` means "nobody measured this".
 *
 * Two weather guards keep that honest comparison from becoming a coin flip. The seed is
 * the median of the last few integration-branch runs (see [parsePrevious]), not the
 * single run that happened to save last: one fast or slow host no longer freezes itself
 * as the reference every later run must beat. And a ratio excursion under [noiseFloor]
 * cannot trip the gate whatever the ratio: below a twentieth of the row's own ceiling,
 * the absolute movement is smaller than the run-to-run weather this fleet showed while
 * the gate was being promoted (a two-microsecond row swinging between 1.5 and 4
 * microseconds), and no excursion that small endangers a target stated in milliseconds.
 * The 1.20x ratio itself is unchanged — these guards shrink the noise the ratio is
 * applied to, never the definition of a regression.
 */
internal object BenchmarkComparator {

    /** The ceiling in section 29.3's ">20% regression", as a multiplier. */
    const val REGRESSION_RATIO: Double = 1.20

    /** How many integration-branch runs the seed is the median of. */
    const val SEED_RUNS: Int = 5

    /**
     * The absolute movement under which a row cannot trip the gate, in nanoseconds:
     * a twentieth of the row's section 29 ceiling. See the object KDoc for why a floor
     * exists beside the ratio at all.
     */
    fun noiseFloor(scenario: Scenario): Long = scenario.targetMillis * 1_000_000L / 20

    /**
     * The seed: each row's median across the runs the cache file carries.
     *
     * The file holds `*.baselineNs <nanos>` lines (the same keys [BenchmarkBaseline]
     * names), one per recorded run per row, oldest first; the workflow keeps the last
     * [SEED_RUNS] per row. The median is the middle value (upper-middle for an even
     * count, the harness's own convention), so one fast or slow host in the window
     * moves the seed by one rank, not by its whole excursion. Anything that is not a
     * positive nanosecond count for a known row is dropped. A file with one run per
     * row — every cache written before this format — seeds exactly as it always did.
     */
    fun parsePrevious(text: String): Map<Scenario, Long> {
        val byKey: Map<String, List<Long>> = text.lines()
            .mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size != 2) return@mapNotNull null
                val nanos = parts[1].toLongOrNull() ?: return@mapNotNull null
                if (nanos <= 0) return@mapNotNull null
                parts[0] to nanos
            }
            .groupBy({ it.first }, { it.second })
        return Scenario.values().mapNotNull { scenario ->
            val values: List<Long>? = byKey[BenchmarkBaseline.nanosKey(scenario)]?.sorted()
            if (values.isNullOrEmpty()) null else scenario to values[values.size / 2]
        }.toMap()
    }

    /**
     * One line per row whose ratio is past [REGRESSION_RATIO] by more than
     * [noiseFloor]; empty when the run is clean or when no row shares a clock
     * with [previous].
     */
    fun regressions(
        previous: Map<Scenario, Long>,
        current: Map<Scenario, Long>,
    ): List<String> = Scenario.values().mapNotNull { scenario ->
        val before = previous[scenario]?.takeIf { it > 0 } ?: return@mapNotNull null
        val now = current[scenario]?.takeIf { it > 0 } ?: return@mapNotNull null
        val ratio = now.toDouble() / before.toDouble()
        if (ratio > REGRESSION_RATIO && now - before > noiseFloor(scenario)) {
            "${scenario.name}: this run $now ns against the previous run $before ns is " +
                "${ratio}x, past the ${REGRESSION_RATIO}x ceiling"
        } else {
            null
        }
    }
}
