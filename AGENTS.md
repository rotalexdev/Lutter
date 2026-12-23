# AGENTS.md — Lutter repository contract

Load this file's skills **before** reading, writing, reviewing, testing, or
creating artifacts in this repo. Paths are exact and verified against
`~/.config/opencode/.atl/skill-registry.md`.

## 1. Project snapshot

| Fact | Truth |
|---|---|
| What | Lutter is a UI document engine for Kotlin Multiplatform + Compose Multiplatform |
| Targets | Android + JVM desktop only (no iOS/web) |
| Integration branch | `dev` — branch new work from `dev`, one PR per deliverable |
| PRs | Squash-only to `dev`; conventional commit/PR titles; promotions `dev → main` only by PR from `dev` (merge commits allowed there); never delete `dev` |
| Artifacts | English (code, comments/KDoc, docs, commits, PR text) |
| Versions | `rootLibs` shared catalog is external — never edit it and never duplicate its versions in `gradle/libs.versions.toml` (that file is gap-filler only, to be deleted once the shared catalog carries those entries) |
| Build verification | Gradle is **CI-only**: never run Gradle locally. Local ktlint CLI pre-checks are allowed (see `ktlint-spotless` skill); they are UNVERIFIED-CI until the CI run on the exact commit passes |
| Scripts | Bash only, under `scripts/`; never Python for repo scripts |
| Comments | KDoc only; no inline `//`, no plan/phase/section references in code comments |

## 2. Mandatory skill-loading protocol

1. Match the task to the tables below by trigger/area, then **read the full
   `SKILL.md` at the exact path** before touching code.
2. When delegating, pass **only the matching paths** to subagents under a
   `## Skills to load before work` heading and require them to read those
   files first. Do not inject skill summaries in place of the files.
3. If no skill matches, proceed without project skill injection and report
   `skill_resolution: none`.
4. Registered Lutter skill names spell `lutter_*` (with a **u**), even when a
   brief writes `litter_*`. Use the paths below, not the brief's spelling.

## 3. ALWAYS load for any code change

| Skill | Path (`/root/.config/opencode/skills/…`) |
|---|---|
| kotlin-quality-gate | `kotlin-quality-gate/SKILL.md` |
| ktlint-spotless | `ktlint-spotless/SKILL.md` |
| detekt | `detekt/SKILL.md` — load before any detekt topic; detekt is **not** wired into this repo's gate today (no config/pin/workflow): do not add it without owner approval |
| kotest | `kotest/SKILL.md` |
| kover | `kover/SKILL.md` |

## 4. ALWAYS load the Lutter skill matching the area touched

| Area | Skill path (`/root/.config/opencode/skills/…`) |
|---|---|
| Public API, dependencies, `.api` dumps, explicit API | `lutter_abi_explicit_api/SKILL.md` |
| Interpreter/codegen parity, generated-output invariance, goldens | `lutter_codegen_invariance/SKILL.md` |
| Inspector controls, `EditorHints`, `PropertySpec`, `TypeRef`/`Value` variants | `lutter_typed_editor_schema/SKILL.md` |
| Editor gestures, commands, undo/commit discipline | `lutter_undo_commit_discipline/SKILL.md` |
| Tests, coverage claims, RED-first, assertions from contract | `lutter_test_honesty/SKILL.md` |
| `README`, `docs/`, `PLAN.md`, `CHANGELOG.md` truth | `lutter_docs_truth/SKILL.md` |

## 5. Load when the task touches that tool/area

| Skill | Path (`/root/.config/opencode/skills/…`) | Trigger |
|---|---|---|
| mockk | `mockk/SKILL.md` | MockK tests only |
| turbine | `turbine/SKILL.md` | Flow tests only |
| pitest | `pitest/SKILL.md` | Mutation runs are scheduled/dispatch on `:core:model` + `:core:editing` (floors 65/70 raw), never a per-PR gate |
| paparazzi-roborazzi | `paparazzi-roborazzi/SKILL.md` | Snapshot verify in CI; record only as a deliberate reviewed act (dispatch workflows) |
| maestro | `maestro/SKILL.md` | E2E flows; pinned CLI 2.13.0, nightly/manual only until two consecutive green nights earn PR gating |
| compose-agent | `compose-agent/SKILL.md` | Compose UI work |
| fast-compose | `fast-compose/SKILL.md` | Compose preview render/check |
| material-3 | `material-3/SKILL.md` | Material 3 UI work |
| adaptive | `jetpack-compose/adaptive/SKILL.md` | Adaptive layouts/windows |
| lutter-ui-design | `lutter-ui-design/SKILL.md` | Lutter screens to M3 rules from one seed |
| work-unit-commits | `work-unit-commits/SKILL.md` | Delivery/PR slicing |
| branch-pr | `branch-pr/SKILL.md` | Creating/opening PRs |
| github-pr | `github-pr/SKILL.md` | PR titles/descriptions, `gh` PR work |

## 6. Quality gate (canonical source: `kotlin-quality-gate`)

Do not duplicate the gate here; load the skill and run its detector
(`assets/ci_gate.py` in that skill — the agent runs it, never the user), then
replicate the exact workflow commands. Current truth from the workflows:

| Gate | Exact command / trigger |
|---|---|
| Build-logic conventions | `gradle -p build-logic :convention:check` (`check.yml`) |
| Main gate | `gradle check verifyModuleGraph checkKotlinAbi` (`check.yml`; warnings are errors) |
| Coverage | `gradle koverLog koverHtmlReport koverVerify` (on main-gate success) |
| Required checks on `dev` | `Build, test and verify`, `Branch type and PR title`, `Runtime versus generated code`, `Fuzz batch of generated documents` (PR seeds 1–50, nightly 200) |
| Advisory only | Benchmark six rows — never blocks a merge; never widen its tolerance to go green |
| Formatting rotation | Dispatch `spotless-format.yml` (`gradle spotlessApply`, auto-commits `**/src/**/*.kt`); PR checks verify |
| Android goldens | Dispatch `paparazzi.yml` to record (`:apps:android:recordPaparazziDebug`); verify runs in unit tests |
| Desktop goldens | Dispatch `roborazzi.yml` to record (`:apps:editor:recordRoborazziDesktop`); verify via `verifyRoborazziDesktop` in `check` |
| Mutation | `pitest.yml` schedule/dispatch only (`:core:model:pitest :core:editing:pitest`) |
| E2E smoke | `maestro.yml` nightly/manual only |

Non-negotiables: format-apply the changed scope before check; snapshot
**verify** only in CI (record is a separate, reviewed dispatch); never fake
green (no silent baseline/threshold/golden changes, no raised tolerances);
evidence must name the exact commit SHA or be marked `UNVERIFIED-CI`. Bot
auto-commits (Spotless/ABI/goldens) land PR runs in `action_required` —
approve them via `POST /repos/{owner}/{repo}/actions/runs/{id}/approve`.

`PLAN.md` keeps phase state truthful: the §32 index carries a Status column
(`Pending`/`Partial`/`Done`, defined once in PLAN.md §32), and delivered work gets
a dated `Delivered` record in the phase body. If docs and code disagree, the
docs are the bug (see the reporting rule below).

### Reporting rule (permanent)

- A completion report audits the code on the exact commit, line by line.
  Summarizing PLAN.md, the docs, or green CI is not a report and must never be
  presented as one; CI green proves the tests that exist pass, not that the
  claims are true.
- Every capability or coverage claim in a report or in current-state
  documentation carries its evidence beside it: `file:line` or the named test.
  A claim without evidence beside it is not made.
- Deleting, renaming, or replacing a named test is prohibited unless the task
  explicitly orders it and the report names the test, the reason, and what
  proves the same behaviour now. Replacing a test with a different test while
  reporting "zero `@Ignore` added" is a false report.
- When docs and code disagree, the docs are the bug (§6 above) — this rule
  cross-references that sentence rather than restating it differently.

## 7. Do NOT load by default

Load only when the owner explicitly asks or the trigger clearly matches;
never load irrelevant skills (camera, media, Go, etc.) for this repo.

| Skill | Path (`/root/.config/opencode/skills/…`) | Only when |
|---|---|---|
| material3-design-picker | `material3-design-picker/SKILL.md` | Owner asks to explore design options |
| kotlin-tooling-agp9-migration | `kotlin-tooling-agp9-migration/SKILL.md` | AGP 9 / KMP migration work (family: `kotlin-tooling-*`) |
| android-cli | `devtools/android-cli/SKILL.md` | `android` CLI/device tooling is the task |
| edge-to-edge | `system/edge-to-edge/SKILL.md` | Edge-to-edge migration is the task |
| jetpack-compose-audit | `jetpack-compose-audit/SKILL.md` | Owner asks for a Compose audit/score |
| navigation-3 | `navigation/navigation-3/SKILL.md` | Navigation 3 migration/feature is the task |
| skill-creator | `skill-creator/SKILL.md` | Creating a new skill |
| skill-improver | `skill-improver/SKILL.md` | Auditing/refactoring skills |
