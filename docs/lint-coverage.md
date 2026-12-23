# Lint, formatting and coverage: options and decision

> **Decision record.** The comparison and decision below are historical (written
> before either tool was adopted). The paragraph under this banner states the
> tooling state as of the 2026-12-23 documentation audit; the options analysis
> that follows it is the record of how the decision was reached.

What enforces style and complexity in this repository today: Kotlin compiler warnings
as errors (`lutter.warningsAsErrors`), Android Lint on the Android modules, Spotless
formatting enforced in CI (root build `spotless` block, `spotless-format.yml`
dispatch, format check in the PR gate), Kover coverage measured and verified in CI
(`koverVerify`, aggregated at the root build over the `:core:*` modules), and the
hand-written architecture scanners in `:tools:architecture-tests` (module graph,
no-untyped-maps, serial-name tags and friends). This page records the options that
were compared before adopting any of them, and the decision.

## Constraints any candidate must satisfy

- **Gradle 9.5.0 with the configuration cache on and `problems=fail`**
  (`gradle.properties`). A plugin whose tasks merely warn about cache problems fails
  this build.
- **Kotlin 2.3.20, Kotlin Multiplatform (Android + JVM desktop)** with the default
  source-set hierarchy (`commonMain`, `androidMain`, `desktopMain`, tests).
- **~124,000 lines of Kotlin** already written to an unwritten style. Rewriting the
  tree is not on the table; a candidate needs a baseline or a ratchet so it can be
  born green.
- **Versions live in one of two catalogs**: the shared `rootLibs` (owned outside this
  repository, not edited here) or this repository's gap-filler
  `gradle/libs.versions.toml`, which is where anything the shared catalog does not
  carry goes (the Dokka and FileKit entries set the precedent).

## The options

| | detekt | ktlint (Gradle plugin) | Spotless + ktlint | Kover |
|---|---|---|---|---|
| Kind | Analysis: style, complexity, code smells | Style + formatting rules | Formatter aggregator (runs ktlint among others) | Coverage measurement |
| Format enforcement | Formatting rules were removed from detekt core; formatting lives in ktlint | Yes, with `format` tasks | Yes, `apply` reformats in place | n/a |
| Complexity / smells | Broad rule sets (cyclomatic complexity, long methods, feature envy, ...) | No — style rules only | No — formatters only | n/a |
| KMP source sets | Yes in principle | Yes, all Kotlin source sets | Yes, targets are globs over the tree | Yes, mixed Android+JVM aggregation is a documented layout |
| Gradle 9.5 / Kotlin 2.3.20 fit | **No.** Stable 1.23.8 is tested against Gradle 8.12.1 / Kotlin 2.0.21. The 2.0 line is alpha and requires Gradle 9.6.1+ / Kotlin 2.4.10 — newer than this build on both axes | Current plugin line (14.x/15.x) tracks recent Gradle/Kotlin; ktlint engine updates land continuously | Spotless 8.11.0 (Nov 2026), actively released; ktlint version is selectable | 0.9.8, JetBrains-maintained |
| Configuration cache | Historically the weak point; 2.0 alpha is a rewrite whose cache story is unproven here | Cache support added in 9.3.0 and improved since; recent releases are explicit about it | Cache-compatible; one known wart: the ratchet reads `.git/HEAD`, so switching branches invalidates the cache entry instead of failing | Cache-compatible (advertised on the plugin portal) |
| Born-green path | Baseline XML | Baseline XML | **Ratchet**: only files changed since the merge base are checked | n/a (threshold set from measurement) |
| Speed on 124k lines | Analysis over the whole tree each run; baseline makes iteration tolerable | Fast; baseline-filtered | Ratchet scopes work to changed files, so the gate costs seconds on a normal PR | Runs with the tests; aggregation report over all modules |

Two already-present tools complete the picture and were not candidates to replace:
Android Lint runs on the Android modules as part of `check`, and the architecture
scanners cover module-graph and source invariants that none of the above express.

## Decision

**Spotless (ktlint) for formatting, Kover for coverage. No detekt — yet.**

- Spotless over the standalone ktlint plugin: the ratchet gives a born-green start
  with no baseline file to maintain, and the same plugin covers any future format
  targets. The cost is CI-side: the ratchet needs git history, so the build job
  checks out with full history.
- Kover over JaCoCo: KMP mixed Android+JVM aggregation is its documented layout,
  and it is configuration-cache compatible.
- detekt is rejected *for now*, on evidence rather than taste: its stable line
  predates this build's Gradle and Kotlin by a major version each, and its 2.0 line
  is alpha requiring newer versions than the repository runs. The revisit trigger
  is detekt 2.0 stable supporting Gradle 9.5 / Kotlin 2.3. Complexity and smell
  rules are a real gap in the meantime; compiler warnings-as-errors and the
  architecture scanners carry what they can, and this page is where the gap stays
  written down.

Maintaining two format tools was considered and rejected: Spotless *is* the ktlint
runner, so a second ktlint plugin would enforce the same ruleset twice.

## Running them

```bash
./gradlew spotlessCheck        # formatting gate (ratcheted to changes vs origin/dev)
./gradlew spotlessApply        # reformat the ratcheted files in place
./gradlew koverHtmlReport      # coverage report (build/reports/kover/html)
./gradlew koverVerify          # coverage threshold gate
```

The ratchet compares against `origin/dev` by default; there is no baseline file to
regenerate — formatting debt outside a change is left alone until the file is touched,
at which point the whole file must be clean. To reformat the whole tree in one go,
temporarily remove the `ratchetFrom` line, run `spotlessApply`, review the diff like
any other change, and restore the line before committing.

Kover's threshold was set from the measured aggregate of the first CI report
(88.0% of lines, 12,553 of 14,259 across the twelve core modules): the gate binds
at 85%, a soft floor that absorbs one flaky test task's partial execution data
without letting coverage walk away. Raise the number in the root build script when
coverage genuinely grows; lowering it to make a red run pass is the one edit this
gate exists to refuse.
