package dev.rotalex.lutter.analysis

/**
 * The scale budgets pass 1 enforces as the `perf.*` diagnostics.
 *
 * Two bands per metric, because a gate needs both: an early [Warning] that says a document is
 * heading somewhere expensive, and an [Error] ceiling that makes it fail. The warning alone
 * would never fail CI — `lutter check` rejects only on `Severity.Error` — and an error with no
 * warning band would arrive without notice.
 *
 * Defaults are derived from the measured fixture corpus, not guessed: the largest column in
 * the corpus holds 152 children, the deepest nesting is 7, and the largest document holds
 * 153 nodes. The warning bands sit just above those maxima (200 / 16 / 10,000 — the node band
 * is §29's own 10,000-node workload), and every error ceiling is at least five times the
 * corresponding corpus maximum, so no fixture that exists today trips either band.
 */
public data class PerformanceLimits(
    /** Children in one slot at which `perf.large_column` starts warning. */
    public val columnWarningChildren: Int = 200,
    /** Children in one slot at which `perf.large_column` becomes an error. */
    public val columnErrorChildren: Int = 1_000,
    /** Nesting depth at which `perf.deep_nesting` starts warning. Root depth is 1. */
    public val depthWarning: Int = 16,
    /** Nesting depth at which `perf.deep_nesting` becomes an error. */
    public val depthError: Int = 64,
    /** Nodes in the table at which `perf.node_budget` starts warning. */
    public val nodeWarning: Int = 10_000,
    /** Nodes in the table at which `perf.node_budget` becomes an error. */
    public val nodeError: Int = 50_000,
) {
    init {
        require(columnWarningChildren in 1..columnErrorChildren) {
            "column warning band must sit at or below the error ceiling"
        }
        require(depthWarning in 1..depthError) { "depth warning band must sit at or below the error ceiling" }
        require(nodeWarning in 1..nodeError) { "node warning band must sit at or below the error ceiling" }
    }
}
