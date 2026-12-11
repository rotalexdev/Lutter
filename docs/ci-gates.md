# CI gates: what each one means, and what a red run tells you

This page describes the quality gates that run on every pull request and push to the
integration branch, what failure of each one means, and the order in which to triage it.
If this page and a workflow disagree, the workflow is the bug report — but the code and the
tests named here are the contract both are measured against.

## The gates

### Build, test and verify

The main gate. It compiles every module (Android and Desktop/JVM), runs the full test
suites, checks the committed ABI dumps against the compiled surface, and verifies the
module dependency graph. A failure here is a code failure until proven otherwise: read the
first failing task, not the last — Gradle stops reporting new information after the first
real breakage, and everything after it is usually fallout.

ABI failures deserve a second look before any regeneration. A changed dump is a reviewable
API change, in either direction: if the diff is the change you meant to make, commit it; if
it is not, the code — not the dump — is wrong.

### Warnings as errors

Since Phase 26, `./gradlew check` runs with `allWarningsAsErrors` on by default
(`lutter.warningsAsErrors=true` in `gradle.properties`). A warning is a failed compile, in
CI and locally alike.

The census that made this safe attributed every warning CI had ever printed:

- Two compiler-argument warnings (`-Xcontext-parameters`, `-Xexplicit-backing-fields`
  "redundant for language version 2.4") were traced to the shared external JVM convention
  plugin, which passes both flags itself. The four modules on that plugin now strip them
  at the task level; the engine modules never received them.
- One redundant cast and one unnecessary safe call were removed.
- Five deprecated modal-sheet states were rewritten to the explicit
  hidden-or-expanded form the deprecation prescribes.
- Two deprecated window-size computations moved to the breakpoint-set API.
- Four deprecated Compose test-rule factories are narrowly suppressed in the Android
  activity tests, with the reason recorded at each site: the v2 replacements change
  dispatcher semantics those tests lean on, and migrating them blind would trade a
  deprecation warning for a possible test hang.

Suppressing a new warning to get green is allowed only the same way: narrowest scope,
reason in a comment at the site, and a named follow-up. A file-level or module-level
suppression defeats the gate and will be treated as a defect in review.

One module-level exemption exists, and it is documented in its build script rather than
hidden: `:integration:generated-compile` compiles generated sources, and Metro reports an
IR-phase `SuspiciousUnusedMultibinding` diagnostic on the generated dependency graph that
is neither suppressible nor severity-configurable. That module therefore drops `-Werror`;
its compilations still fail on every real error, which is the check the module exists to
perform. Hand-written test sources there lose warning-as-error with the generated ones —
the accepted price, named in `integration/generated-compile/build.gradle.kts`.

### Fuzz batch of generated documents

A seeded batch of generated documents, compiled for real. Pull requests run seeds 1–50;
pushes to the integration branch and the nightly schedule run the full 200.

Red here means generated Kotlin did not compile — a codegen gap the hand-picked fixtures
never reach. The failing seed range is printed in the log, and the generated sources are
uploaded as an artifact on failure. Reproduce locally with the same seed count:

```
gradle -Plutter.fuzzBatch=true -Plutter.fuzzCount=50 :integration:generated-compile:compileKotlinDesktop
```

Seeds are prefixes: the pull-request batch is the first 50 of the nightly 200, so a
nightly-only failure names a seed above 50 that no pull request can see.

One codegen limitation is known and documented at its generator constraint: a lazy
slot's iteration source is spelled as the `items(...)` argument, which is evaluated in
the lazy scope rather than a composable context, so a computed source that reads app
state cannot yet be emitted there. The seeded generator therefore draws constant lists
for iteration sources; hand-authored documents with computed lazy sources hit a codegen
refusal instead of broken output, tracked as a follow-up rather than silently accepted.

### Benchmark §29's six rows (advisory — never blocks a merge)

The six performance rows on the 10,000-node workload, compared **run to run on the same
fleet**. Each row is measured in two passes and the faster median stands — interference
only ever adds time, so the minimum is the estimator host noise cannot inflate; seed
recordings use the same estimator, so both sides of the ratio agree. The reference is a
seed, not a single run: the median of the last five green integration-branch recordings
per row, kept in the workflow cache. The tolerance
is a documented ratio, not a coin flip: a row fails when it is more than 1.20× the seed
median **and** past a twentieth of its own ceiling in absolute terms
(`BenchmarkComparator`, whose synthetic two-fold self-test proves the gate can fail) —
the floor keeps microsecond-scale rows (Command, Incremental) from tripping on
measurement weather alone, and the multi-run seed keeps one fast or slow host from
freezing itself as the bar. Absolute milliseconds are never asserted — a wall-clock
number is a fact about the machine that recorded it, and a committed baseline of zeros
stays zero by design.

Triage order when this gate fires:

1. Read both runs' machine lines. A runner-image or CPU change shifts every row at once;
   if all six rows moved together, suspect the fleet, not the engine, and re-run.
2. If one row moved, suspect the change. The measured table and the `.baselineNs` lines
   are in the run's report artifact.
3. If the slowdown is intentional (a new pass, a larger workload), the fix is a deliberate
   re-seed: the gate never advances its own baseline on a red run, so a green push is what
   records the new medians. Never raise the 1.20 ratio to make a run pass — that edits the
   definition of "regression" to hide one.

Pull requests never write the cache on success either: their medians are measured against
the integration branch and must not become its baseline.

If the gate fires on every row at once against the cache while a same-day dispatch on the
integration branch measures within noise of the pull request, the seed is stale — the
fleet moved since the recordings that formed it. The remedy is the re-seed the next
integration pushes perform (each green push rotates one more recording into the
window), never a wider tolerance: read the numbers first, then decide.

### Runtime versus generated code, and the branch-title check

The conformance and determinism gates: runtime semantics and generated code must agree,
byte for byte where the plan requires it. A failure here is a parity defect between the
two backends, not a flaky test — treat it as the most serious red this repository produces,
because it means the same document does two different things depending on how it runs.

## Required checks

Which of the above are *required* (merge-blocking) is a branch-protection setting on the
repository, not something a workflow file can declare. On the integration branch the
required set is four checks: `Build, test and verify`, `Branch type and PR title`,
`Runtime versus generated code` and `Fuzz batch of generated documents` (promoted
2026-12-08, after the benchmark was demoted to advisory — see below) — the last one
benchmark cache was re-seeded by a green integration-branch push, so the comparison a
pull request is judged against is same-fleet. If that seed ever goes empirically stale
again (every row elevated against it, integration branch included), the remedy is the
re-seed above, never a wider tolerance and never silently dropping the requirement.

## When the meter runs out

Actions minutes are finite and exhaustible. Nothing about the gates changes when the
budget does: jobs queue or fail to start, and the correct response is to wait for the
reset, not to disable gates to get a green tick. A branch pushed while the budget is
exhausted has *unverified* CI, however green the local diff looks — say so in the pull
request, and re-run the affected workflows after the reset before treating any result as
evidence.

## The one rule underneath all of it

A gate that passes because nobody ran it, a baseline that was never measured, and a
threshold raised until the red went away are the same defect in three costumes: a check
that asserts nothing while wearing the shape of one. Every gate above exists to fail
loudly and specifically. Keep it that way.
