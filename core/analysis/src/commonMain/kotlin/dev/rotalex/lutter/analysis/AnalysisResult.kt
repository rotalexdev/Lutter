package dev.rotalex.lutter.analysis

import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.Severity

/**
 * What analysis found, and the lowered document when nothing failed.
 *
 * A plain class: identity is the run, not the two fields, so no structural copy.
 */
public class AnalysisResult(
    /** Every finding, in the catalog's deterministic sort order. */
    public val diagnostics: List<Diagnostic>,
    /** The lowered document, or null when any finding is an error. */
    public val resolved: ResolvedDocument?,
) {
    /** Whether any diagnostic is an error; warnings alone still resolve. */
    public val hasErrors: Boolean get() = diagnostics.any { it.severity == Severity.Error }
}
