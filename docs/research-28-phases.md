# Research: the 28 phases — what was built, what remains, what to improve next

> **Historical snapshot (2026-12-10) — not current documentation.** Everything below
> describes `dev` as of that date, in present tense as written then. Several gaps it
> names as remaining have since shipped (see the §32 index and dated records in
> `PLAN.md`); do not read any statement here as the current state of the tree.


*Exhaustive audit of `PLAN.md` (§32, §36), git history (773 commits on `dev`), and the
current codebase/docs surface. Written 2026-12-10. Companion to `PLAN.md`, which remains
the only plan; this document is a snapshot, not a second source of truth.*

## 1. What exists today, in one paragraph

Lutter is a visual editor that compiles designs into idiomatic Kotlin Compose
Multiplatform code. `dev` holds 773 commits across 21 modules (12 engine, 4 tools,
2 integration, samples + 3 host apps). The pipeline
Document (`UiDocument`) → resolve → analyze → generate is proven end-to-end on every
target, with runtime/generated parity enforced in CI. `main` sits one promotion merge
behind `dev` (12 commits: all of Phase 27/28). There are no stable tags or releases yet:
nightly is the only published line, rebuilt daily from `dev`.

## 2. The 28 phases, honestly

Phases 0–10 (MVP) have no per-phase *Delivered* record in §32; their evidence is §36
(all boxes ticked) and three verification records. Phases 11–17 and 26 carry dated
*Delivered* records. Phases 18–25 and 27–28 lack them — the work shipped (see §3)
but §32 was not backfilled, so the plan understates its own history.

| Phase | Delivered | Notes |
|---|---|---|
| 0 Foundation | §36 ✓ | build-logic, conventions, module graph, ABI |
| 1 Domain model | §36 ✓ | immutable serializable model, canonical numerics, DSL |
| 2 Schema | §36 ✓ | registries, specs, deterministic ordering |
| 3 Serialization | §36 ✓ | canonical JSON envelope, migrations, storage seam |
| 4 Analysis + skeleton | §36 ✓ | passes 1/3/4/7, IR/printer, first conformance |
| 5 Wave 1 + modifiers | §36 ✓ | Row/Box/Spacer/Button/TextField/Card; `Cases` emit |
| 6 Expressions & state | §36 ✓ | 152-case corpus, interpreter + compiled parity |
| 7 Events/actions/nav | §36 ✓ | actions, host functions, `flow.if` |
| 8 Reusable/themes/resources | §36 ✓ | document-component overlay, `componentDefaults` groundwork |
| 9 Editing API | §36 ✓ | controller, planners, invertible patches, diff |
| 10 Tooling/MVP release | §36 ✓ | CLI, preview, benchmarks, determinism/fuzz suites |
| 11 Wave 2 | 2026-11-12 | LazyColumn/Row, Flow*, 5 actions; Font/File modeled-only (still true) |
| 12 Wave 3 + defaults | 2026-11-13 | Scaffold/Dialog/BottomSheet/nav set, `componentDefaults` in resolver |
| 13 Incremental/textual expr | 2026-11-18 | `ExprParser`, compiled `TypedExpr`, schema-revision reuse, dirty sets |
| 14 Scaffold | 2026-11-18 | `lutter scaffold`, own-catalog pinning, CI builds generated projects |
| 15 Strategies | 2026-11-21 | Nav/ViewModel/state/injection seams; nothing survives process death (by design) |
| 16 `.lutterplugin` | 2026-11-22 | deterministic ZIP, `lutter --plugin`; discovery by flag, desktop-only |
| 17 Visual editor | 2026-11-24 | `:apps:editor`, headless session, both hosts |
| 18 Data models | PRs #243–#283 era | records/lists end-to-end (`ResolvedDocument` carries models) |
| 18.5 Canvas/gestures | PRs | `layout.offset`, pure-Kotlin viewport/physics, adaptive shell (D36–D40) |
| 18.6 Command surface | PRs | one `EditorCommand` registry (D41), palette, `EmitTrace` code mirror (D43) |
| 18.7 Action/state editor | PRs | pure `ActionGraph`, step planners, findings on steps |
| 19 Resources I | PRs | real providers, first production `stringFor`, scaffold hosts generated entries |
| 19.5 Demo showcase | PRs | single-page desktop document in conformance loops |
| 20 Resources II | PRs | Image/Font/File/Icon kinds; embedded payloads Base64+SHA-256 (D44) |
| 21 Adaptive layout | #284–#289 | `BreakpointSet` as data, width-selected slots/overrides |
| 22 A11y/theme/ergonomics | #290–#293 | a11y group, M3 roles, `PlatformHost` seam |
| 23 Localization | #294–#295 | plurals, locale ladders, RTL mirroring (D46) |
| 24 Async host calls | #296–#298 | pending/error/cancel states over dispatcher seam (D47) |
| 25 Format v2 | #300 | registered migrations (`1→2` identity), CBOR arm current-schema-only |
| 26 Scale & gates | #301, 2026-12-08 | `perf.*` budgets, `modifier.not_allowed`, benchmark/fuzz gates, warnings census |
| 27 Editor v2 | #306,#307,#317–#322 | platform clipboard, atomic autosave, tabs, diagnostics panel, palette drag |
| 28 MCP server | #323,#324,#329 | stdio+HTTP tools, Android host toggle, `docs/mcp.md` |

**§36 state:** every box is ticked. Two qualifications live in the verification records
(`PLAN.md:3046-3050`, history, not current state): the §29 single-command target was
amended `<1ms → <15ms` because the O(n) `DocumentIndex` rebuild dominates; the
benchmarks row rests on run-to-run ratios against a same-fleet seed, never recorded
absolutes. §36.6 (a newcomer must be able to build P0→P10 from `PLAN.md` alone) remains
the plan's own acceptance question.

## 3. History shape (git, live API 2026-12-10)

- 773 commits on `dev`; subjects: feat 178, fix 177, test 133, chore 91, docs 35,
  ci 15 — plus 132 non-conventional (mostly history before the squash era).
- Squash subjects `(#NNN)`: 179/773 overall, but **69 of the last 100** — the recent era
  is squash-only, as intended. Promotions into `main` still land as merge commits
  (10 total; #117 MVP, #309/#316 the two `v0.1.0` attempts of 2026-12-09).
- No tags, no releases: the `v0.1.0` stable line was deliberately reverted to
  nightly-only (PR #325); stable now requires an explicit manual dispatch.
- Pain patterns, quantified: **68×** `chore(build): record the reference ABI dumps`
  (Oct 30–Nov 28) — ABI regeneration rides nearly every feature branch; 11 `fix(ci)`
  PRs clustered on release machinery (Dec 8–10); benchmark noise answered statistically
  (median-of-5 seed #308, best-of-two #319), never by widening tolerance.

## 4. Codebase map (21 included projects + 2 included builds)

Engine (12): model (records/ids/`Value`/`Expr`), schema (registries/specs), serialization
(envelope/canonical JSON/migrations/CBOR/storage), interpreter (evaluator/actions/state),
analysis (passes 1/3/4/5/6/7 → `ResolvedDocument`), editing (controller/planners/patches/
diff/clipboard templates), codegen (Kt IR + deterministic printer, never sees runtime),
scaffold (project generator), runtime (first Compose module), builtins (pure specs),
builtins-compose (renderers), test-support (sees everything; fakes + benchmark harness).

Tools (4): `lutter` CLI (generate/check/migrate/scaffold/diff), MCP server (stdio+HTTP),
plugin-container (ZIP reader/writer; keeps classloaders out of the engine),
architecture-tests (text scanners, no Konsist by design).

Integration (2): generated-compile (fixtures compiled for real; conformance), fixture-plugin
(proves packager+CLI end to end). App layer: `:apps:editor` (headless panes) +
`desktopApp`/`androidApp` hosts (D28: engine never depends on app). Samples: desktop-preview.

Tests ≈ 240 `*Test*.kt` files: app/editor ~48, engine spread 5–25 per module,
architecture-tests ~13, integration ~19.

## 5. Docs surface and its drift

`docs/` holds 10 documents (~3,100 lines) + 3 prototype `.kt` assets with screenshots.
Spot-checked drift (fix as you touch, not as a campaign):

- `getting-started.md`: says "exactly two commands" (now four) and its module table omits
  scaffold/mcp/plugin-container/editor/hosts.
- `ci-gates.md`: says `./gradlew check` — there is no wrapper by design; workflows use bare `gradle`.
- `ARCHITECTURE_REFINEMENTS.md`: historical (says 11 engine modules, Konsist-enforced,
  "editing not yet implemented") — now 12 modules, text scanners, editing shipped.
- Prototype headers still say "diagnostics drawer (not yet built)" — it shipped (#320).
- 8 engine `*Package.kt` headers still say "Phase 0 shell".

## 6. Known limitations (the honest backlog)

Editor: no diagnostics pane or palette drag on compact layouts; no hover; no
modifier/function pane; no mouse drag-to-pan; marquee gesture untested; no page
authoring (2nd page = JSON); no declared-but-absent arm (`Command.AddBranch` missing);
hosts load builtin schema only.

Engine/tools: MCP has no plugin loader yet; lazy-slot computed iteration sources refuse
(codegen limitation, generator draws constants); scaffold lacks `values-es`, file-resource
copying and Android-only `hilt` source set, and host/snackbar/dialog receivers;
packager refuses `android-only`/`full` dex (ADR-018), no discovery scan (host names each
`--plugin`); `Slider.valueRange` has no emit arm; `Dimension` has no inhabitant;
persistence kinds validate but nothing reads non-`None` yet (`rememberSaveable` absent);
CBOR is current-schema-only; warnings-as-errors suppressions are per-site follow-ups.

## 7. Decisions that still govern (one line each)

Normalized node table (ADR-001); capability data vs single resolver — both backends read
only `ResolvedDocument` (ADR-003/015); custom Kt IR, no KotlinPoet (ADR-004); canonical
JSON primary, migrations JSON-only, CBOR current-only (ADR-006/019); closed typed
expressions, open function registry (ADR-008); actions as data, shapes via
`ArgRule/ArgShape` (ADR-009); one-way generation, never parsed back (ADR-011); patch
algebra must stay expressive or diff/undo lies (ADR-013/D30–D33); canonical numerics +
schema-free decode round-trips unknown plugin content (ADR-016/D1); composition only,
variants are params (ADR-017/D5); plugins load in hosts only, exact-string versions
(ADR-018/D35); editor in-repo, one-way dependency (D28); `Diagnostic` in `:core:model`,
catalog in analysis (D29); canvas = `layout.offset` + pure-Kotlin gestures, one gesture
one transaction (D36–D40); command registry is the shared keymap/palette/MCP vocabulary
(D41); embedded payloads Base64+SHA-256 at consumption, never in the codec (D44);
plurals are a sibling `ResourceKind` (D46); async host calls bind to ordinary states (D47).

## 8. Recommended next improvements (prioritized, cheapest first)

1. **Fix the doc drift (§5)** — three small PRs, no code.
2. **Backfill §32 Delivered records for 18–25, 27, 28** — the plan should not understate
   its own history; one docs PR.
3. **Compact-layout diagnostics + palette sheet drag** — closes the last editor gaps
   from §6; the model already supports selection-by-finding.
4. **MCP plugin loader** — reuse the CLI's `PluginHost` so agents can open documents
   against plugin components (the §28 follow-up already noted in code).
5. **Computed lazy iteration sources in codegen** — hoist the source expression;
   removes the generator's constant-list constraint and a known refusal class.
6. **Page authoring + `Command.AddBranch`** — the last JSON-only authoring gaps.
7. **Reduce ABI-chore noise** — consider scoping ABI checks to modules whose public
   surface changed in the PR (68 identical chore commits is the tax); keep the gate,
   cut the ceremony.
8. **Benchmark seed hygiene** — the median-of-5 + best-of-two + noise floor holds;
   revisit only if rerun rate stays high for a full month.
