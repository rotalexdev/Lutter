package dev.rotalex.lutter.testsupport.benchmark

import dev.rotalex.lutter.testsupport.Golden
import dev.rotalex.lutter.testsupport.classpathGoldenSource
import java.util.Locale
import kotlin.test.Test
import kotlin.test.fail

/** Untimed runs per row before the first sample is taken. See the file KDoc. */
private const val WARMUP_REPEATS: Int = 3

/** How long each row is measured for, in nanoseconds. */
private const val MEASURE_BUDGET_NANOS: Long = 1_000_000_000L

/** Samples taken per row before the budget is allowed to end the loop. */
private const val MIN_REPEATS: Int = 20

/** Samples taken per row whatever the budget says. The bound on the one-millisecond row. */
private const val MAX_REPEATS: Int = 200

/** The system property naming the mode. */
private const val MODE_PROPERTY: String = "lutter.benchmark"

/** The system property naming the previous run's medians file (`-Plutter.benchmarkPreviousFile`). */
private const val PREVIOUS_FILE_PROPERTY: String = "lutter.benchmarkPreviousFile"

/** What `-Dlutter.benchmark=` asked for. */
private enum class Mode { Off, Measure, Record, Assert, Compare }

/** One row's samples, and what this run concluded from them. */
private class Measurement(
    val scenario: Scenario,
    val samples: List<Long>,
    val medianNanos: Long,
    val fastestNanos: Long,
) {

    /** The middle sample in milliseconds, which is what a table shows. */
    val medianMillis: Double get() = medianNanos / NANOS_PER_MILLI

    /** The fastest sample in milliseconds. Not a result — the noise floor. */
    val fastestMillis: Double get() = fastestNanos / NANOS_PER_MILLI

    /** How many samples the loop took. A row that hit [MAX_REPEATS] was too cheap to fill the budget. */
    val count: Int get() = samples.size

    /** One line: row, ceiling, and what this machine did. */
    fun report(recordedMillis: Double?): String {
        val ratio = recordedMillis?.let { medianMillis / it }
        return buildString {
            append(scenario.name).append('\n')
            append("    §29 target     ").append(scenario.targetMillis).append(" ms\n")
            append("    median         ").append(format(medianMillis)).append(" ms  (")
            append(count).append(" samples)\n")
            append("    fastest        ").append(format(fastestMillis)).append(" ms\n")
            append("    recorded       ").append(recordedMillis?.let { format(it) + " ms" } ?: "nothing recorded")
            append(ratio?.let { "  (ratio " + format(it) + ")" } ?: "")
            append('\n')
        }
    }
}

/**
 * The suite, and the one test in it.
 *
 * A single test rather than one per row because the rows share a ten-thousand-node document
 * and building it is the expensive part; six tests would build it six times to report six
 * lines that belong together anyway.
 */
class PerformanceHarnessTest {

    @Test
    fun `the six performance rows, measured on a ten thousand node document`() {
        val mode = readMode()
        if (mode == Mode.Off) {
            println(
                "[lutter.benchmark] $MODE_PROPERTY is not set, so §29's six rows were not measured. " +
                    "Set -D$MODE_PROPERTY=measure, =record, =assert or =compare to run them.",
            )
            return
        }

        val composed = composeLargeDocument()
        val workload = BenchmarkWorkload(composed)
        val bodies = scenarioBodies(workload)
        val entries = BenchmarkBaseline.parse(Golden.read(BenchmarkBaseline.RESOURCE, classpathGoldenSource()))

        println("[lutter.benchmark] ${machine()} (JVM Desktop; §29 scopes the table to this target)")
        println(
            "[lutter.benchmark] workload: ${composed.describe()}, " +
                "${workload.bytes.size} canonical bytes; baseline machine '${entries["machine"]}'",
        )

        val measurements: Map<Scenario, Measurement> = bodies.associate { body ->
            val first: Measurement = measure(body)
            val second: Measurement = measure(body)
            body.scenario to if (second.medianNanos < first.medianNanos) second else first
        }

        println()
        for (body in bodies) {
            print(measurements.getValue(body.scenario).report(BenchmarkBaseline.recordedMillis(entries, body.scenario)))
        }

        if (mode == Mode.Record) {
            println("[lutter.benchmark] baseline to commit:\n")
            print(BenchmarkBaseline.render(machine(), entries, measurements.mapValues { it.value.medianNanos }))
            return
        }

        if (mode == Mode.Compare) {
            compareAgainstPrevious(measurements)
            return
        }

        if (mode == Mode.Assert) {
            assertAgainstBaseline(entries, measurements)
        }
    }

    /**
 * This run against the previous run's medians, the pull-request gate.
 *
 * Always prints the `.baselineNs` lines first, so the workflow's cache plumbing reads the
 * same shape whichever mode ran. A missing or empty previous file is the first run on a
 * fleet: there is no shared clock, so nothing can regress and this run becomes the seed.
 * Regressions also print as `REGRESSION...` lines, which the workflow collects into the
 * sticky issue without re-parsing the table.
 */
    private fun compareAgainstPrevious(measurements: Map<Scenario, Measurement>) {
        val current: Map<Scenario, Long> = measurements.mapValues { it.value.medianNanos }
        for (scenario in Scenario.values()) {
            println("    ${BenchmarkBaseline.nanosKey(scenario)} ${current.getValue(scenario)}")
        }
        val path = System.getProperty(PREVIOUS_FILE_PROPERTY)?.trim().orEmpty()
        val text = if (path.isEmpty()) "" else runCatching { java.io.File(path).readText() }.getOrDefault("")
        val previous = BenchmarkComparator.parsePrevious(text)
        if (previous.isEmpty()) {
            println("[lutter.benchmark] compare: no previous medians at '$path'; this run seeds the next comparison")
            return
        }
        val regressions = BenchmarkComparator.regressions(previous, current)
        for (line in regressions) {
            println("REGRESSION $line")
        }
        if (regressions.isEmpty()) return
        fail(
            "benchmark regressions against the previous run's medians:\n  " +
                regressions.joinToString("\n  "),
        )
    }

    /**
 * Every recorded row against this run, as a ratio.
 *
 * A row the baseline has never recorded is a failure and not a skip: asking to assert
 * against a baseline that records nothing is a misconfiguration, and quietly passing it
 * is how a suite stops checking anything while still being green.
 */
    private fun assertAgainstBaseline(
        entries: Map<String, String>,
        measurements: Map<Scenario, Measurement>,
    ) {
        val regressions = mutableListOf<String>()
        for (scenario in Scenario.values()) {
            val measurement = measurements.getValue(scenario)
            val recorded: Double? = BenchmarkBaseline.recordedMillis(entries, scenario)
            if (recorded == null) {
                regressions += "${scenario.name}: the baseline records no time for it (${BenchmarkBaseline.nanosKey(scenario)})"
                continue
            }
            val ratio = measurement.medianMillis / recorded
            if (ratio > BenchmarkComparator.REGRESSION_RATIO) {
                regressions += "${scenario.name}: " +
                    "${format(measurement.medianMillis)} ms against a recorded " +
                    "${format(recorded)} ms is ${format(ratio)}x, over the ${format(BenchmarkComparator.REGRESSION_RATIO)}x §29.3 allows"
            }
        }
        if (regressions.isEmpty()) return
        fail(
            "benchmark regressions against '$MODE_PROPERTY=assert' (baseline machine: " +
                "'${entries["machine"]}'):\n  " + regressions.joinToString("\n  ") +
                "\nRe-record with -D$MODE_PROPERTY=record if the change was intended.",
        )
    }
}

/**
 * [body]'s median and fastest sample, over a warm-up and a time budget.
 *
 * The loop's exit condition is the protocol, and it is worth reading twice: it ends when the
 * row has been measured for [MEASURE_BUDGET_NANOS] **and** [MIN_REPEATS] samples are in hand,
 * or when [MAX_REPEATS] is reached for a row too cheap to spend the budget on. A row that hit
 * the cap says so through [Measurement.count], and a five-hundred-millisecond row taking four
 * samples is a different kind of number from a one-millisecond row taking two hundred.
 */
private fun measure(body: ScenarioBody): Measurement {
    repeat(WARMUP_REPEATS) { body.run() }

    val samples = mutableListOf<Long>()
    val started = System.nanoTime()
    while (samples.size < MAX_REPEATS) {
        val before = System.nanoTime()
        body.run()
        samples += System.nanoTime() - before
        if (samples.size >= MIN_REPEATS && System.nanoTime() - started >= MEASURE_BUDGET_NANOS) break
    }

    val ordered = samples.sorted()
    return Measurement(
        scenario = body.scenario,
        samples = ordered,
        medianNanos = ordered[ordered.size / 2],
        fastestNanos = ordered.first(),
    )
}

/** The mode, and a refusal for a mode nobody wrote rather than a silent fallback. */
private fun readMode(): Mode = when (val asked = System.getProperty(MODE_PROPERTY)?.trim()) {
    null, "" -> Mode.Off
    "measure" -> Mode.Measure
    "record" -> Mode.Record
    "assert" -> Mode.Assert
    "compare" -> Mode.Compare
    else -> fail("unknown -D$MODE_PROPERTY='$asked'; use measure, record, assert or compare")
}

/**
 * A description of the host, for the baseline's `machine` line.
 *
 * `os.name` alone would say "Linux" and identify nothing: the point of the line is that two
 * baselines are only comparable when they were taken on the same machine, and "Linux" is every
 * machine this repository will ever run on.
 */
private fun machine(): String {
    val processors = Runtime.getRuntime().availableProcessors()
    return System.getProperty("os.name") + " " + System.getProperty("os.arch") +
        ", " + processors + " cpu thread(s), jvm " + System.getProperty("java.version")
}

/** One decimal, and a fixed decimal point, so two tables line up when printed beside each other. */
private fun format(millis: Double): String = String.format(Locale.ROOT, "%.1f", millis)

private const val NANOS_PER_MILLI: Double = 1_000_000.0