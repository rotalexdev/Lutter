# The lutter CLI

`lutter` is the command-line front door of the engine. It validates UI documents, turns
them into Kotlin source files and carries an older document to the current schema. The
tool is deliberately small: four commands, no configuration file, no state between runs.

This page describes the CLI as it exists in the code — command surface, flags, output, and
the exit-code contract that scripts can rely on. Behavior here is pinned by tests in
`tools/cli`, so if this page and the tool ever disagree, that is a reportable bug.

## Building the launcher

```
./gradlew :tools:cli:installDist
```

The install script lands at `tools/cli/build/install/cli/bin/<launcher-name>` (the launcher
shares the module's application name). Re-run the task after code changes — it is cheap and
the scripts do not hot-reload.

## The commands

### `lutter generate`

```
lutter generate <document.json> [--out <dir>] [--package <package>]
                [--platforms <android,desktop>]
                [--navigation <simple|navigation-compose|navigation3>]
                [--state <snapshot|viewmodel>] [--injection <none|koin|metro|hilt>]
                [--resources-package <package>]
                [--plugin <file.lutterplugin>]...
```

Generates Kotlin source from a valid document.

| Flag | Meaning | Default |
|---|---|---|
| `--out` | Output directory for generated files | `generated` (relative to the working directory) |
| `--package` | Root package of the generated code | The document's own `app.packageName` |
| `--platforms` | The target set the code is generated for. Read by the container refusal, which is the only thing in codegen that depends on the project rather than the document — `hilt` is Android-only, so `--platforms android` is what satisfies it | every platform |
| `--navigation` | Which navigation the emitted code runs (see below) | `simple` |
| `--state` | Which state model the emitted code uses (see below) | `snapshot` |
| `--injection` | Who builds a screen's state holder (see below) | `none` |
| `--resources-package` | The package the compose-resources `Res` class generates into. The same value `lutter scaffold` writes; absent, a resource reference is refused with a finding | none |
| `--plugin` | A plugin container to install before analysis and generation. Repeatable; see [Loading plugins](#loading-plugins) | none |

Success output, on stdout, is one line that tells you exactly where everything went:

```
lutter generate: wrote 14 files to '/tmp/out'
```

If the document fails validation, nothing is generated: the diagnostics are printed to
stderr and the process exits `1` (the rejected-exit code). `generate` never leaves a
half-written tree behind.

#### Choosing the strategies

A document says *what* an app has; the two flags say *how* the code for it is built. Every
pair works with every document — that is the point of the seam — and the default pair emits
a generated app that depends on nothing beyond Compose Multiplatform itself.

| `--navigation` | Emits | Generated app needs |
|---|---|---|
| `simple` | A generated `Route` hierarchy and `AppNavigator`; `AppRoot` dispatches with a `when` | nothing |
| `navigation-compose` | `Route` keys and a `NavHost`; screens receive the `NavHostController` | `navigation-compose` |
| `navigation3` | `NavKey` routes and a `SnapshotStateList` stack, rendered by `NavDisplay` | `navigation3-ui` |

| `--state` | Emits | Generated app needs |
|---|---|---|
| `snapshot` | `@Stable` state classes held with `remember` and `mutableStateOf` | nothing |
| `viewmodel` | A `ViewModel` per page owns its state; screens read `viewModel()` | `lifecycle-viewmodel-compose` |

| `--injection` | Emits | Generated app needs |
|---|---|---|
| `none` | The state strategy's own lookup: `rememberHomeScreenState()` or `viewModel()` | nothing |
| `koin` | `di/Injection.kt` with one binding per page holder, `AppRoot` wrapped in `KoinApplication`, screens defaulting to `koinViewModel()` | `koin-core`, `koin-compose-viewmodel` |
| `hilt` | Screens defaulting to `hiltViewModel()`, and holders decorated `@HiltViewModel` with an `@Inject` constructor. **Android-only**: a document that targets any other platform is refused, because Hilt has no Kotlin Multiplatform ViewModel integration | `hilt-android`, `hilt-navigation-compose`, plus Hilt's compiler — and a project whose source set is Android-only, which `lutter scaffold` does not emit yet (see below) |
| `metro` | `di/Injection.kt` with a `@DependencyGraph` interface contributing every holder and binding its `MetroViewModelFactory`, `AppRoot` creating the graph and providing the factory, screens defaulting to `metroViewModel()` | `dev.zacsweers.metro:runtime`, `dev.zacsweers.metro:metrox-viewmodel-compose`, and the `dev.zacsweers.metro` compiler plugin |

Hilt cannot be scaffolded yet, and `lutter scaffold --injection hilt` says so instead of writing a
tree that does not build. `lutter generate --injection hilt --platforms android` emits the lookup and
the holder decorations correctly, but `lutter scaffold` emits a Kotlin Multiplatform project: its
shared module compiles `commonMain` for every target, and Hilt's compiler only runs on an Android
compilation. Until the scaffold can emit an Android-only layout, a Hilt project's Android module is
written by hand and takes the generated Kotlin.

`--platforms` exists on `generate` for exactly that sentence: the target-set refusal tells a caller
to select an Android-only target set, and a refusal a command cannot answer is a dead end.

Metro is the one strategy that also brings a compiler plugin: its graph is an interface the
plugin implements, so `metro-runtime` on the classpath without `dev.zacsweers.metro` applied
compiles nothing. A scaffolded project declares the plugin for you.

The two flags compose, and one pair is refused rather than emitted. `koin` and `metro` resolve a
`ViewModel`, whose lifetime a `ViewModelStore` owns; a `snapshot` holder is remembered inside
the page's composition, and handing it to the container would move a page's state out of the
page's lifetime — a different policy, not a different lookup. So `--state snapshot --injection
koin` and `--state snapshot --injection metro` fail with a diagnostic naming the fix, and
`--state viewmodel --injection koin` and `--state viewmodel --injection metro` are the pairs
that emit.

A strategy's library is a fact the strategy states, not something a caller wires: `lutter
scaffold` accepts the same three flags and emits the matching `gradle/libs.versions.toml`
entries and `shared` dependencies, so a generated project built under `navigation3` resolves
`navigation3-ui` without anyone editing its build files. Passing a library-needing strategy to
`lutter generate` alone gives you Kotlin and no Gradle project — the dependency is then yours
to declare.

An unknown name is refused with the accepted ones listed, and nothing is generated: a typo
must not quietly produce the default strategy's project.

#### What the generated tree holds

The document decides which files exist; the strategies decide what they contain.

| Path | Emitted when |
|---|---|
| `App.kt` | always: the composable that owns the start page |
| `Navigation.kt` | always: the route hierarchy the navigation strategy fills in |
| `AppHost.kt` | always: one member per declared host function, so a `host.call` names something that exists |
| `state/AppState.kt` | the document declares app state |
| `state/PersistentStore.kt` | at least one state is `saveable` |
| `model/Models.kt` | the document declares `dataModels` or `enums` — one data class per model, one enum per enum type, in the package `<package>.model` |
| `di/Injection.kt` | the injection strategy emits a container module |
| `screens/<Page>Screen.kt` | one per page |
| `components/<id>.kt` | one per declared component |

`model/Models.kt` is the file a record type becomes: a `dataModels` entry `dm_user` named `User`
with fields `name` and `age` emits `public data class User(public val name: String, public val age:
Int)` and nothing else — no defaults, no builders. A state or a property typed `TypeRef.Object`
spells that class, a `Value.Obj` in the document spells its constructor call (`User(name = "Ada",
age = 36)`), and a `Value.Obj` naming a field the model does not declare is refused instead of
being dropped. The runtime reads the same record as a map keyed by those field names, so a
document renders identically interpreted and compiled.

### `lutter check`

```
lutter check <document.json>
```

```
lutter check <document.json> [--plugin <file.lutterplugin>]...
```

Validates a document without generating anything — the CI-friendly and editor-hook-friendly
command.

stdout is exactly one summary line:

```
lutter check: 0 errors, 1 warning, 2 info in 'todo-list.json'
```

stderr carries one finding per line, in a stable, greppable shape:

```
Error component.unknown at nodes[3]: unknown component type 'TextCreativity'
```

Each finding line names its severity, machine-readable code, source location, and message —
the same catalog of codes the engine produces, [documented in the format specification](format-spec.md).

A document written for a newer engine is the one decode failure `check` reports as a finding
rather than a usage error, so a version mismatch is visible to a script that already reads
diagnostics:

```
Error format.unsupported at document: schemaVersion 3 is newer than supported schemaVersion 2
```

stdout still carries the usual counts line and the exit code is `1` (`Rejected`); every other
decode failure stays `2` (`Unusable`).

### `lutter migrate`

```
lutter migrate <document.json> [--out <file>]
```

Reads a document at any `schemaVersion` the registered chain can reach the current one from,
runs that chain, and writes the canonical envelope at the current version. A document that is
already current is still rewritten canonically, so this is also the way to normalize bytes.

Without `--out`, stdout carries the document and nothing else, so
`lutter migrate old.json > new.json` is a pipeline:

```
lutter migrate old.json > new.json
```

The human-facing fact goes to stderr:

```
lutter migrate: 'old.json' migrated from schemaVersion 1 to 2
lutter migrate: 'current.json' is already schemaVersion 2
```

With `--out`, the file is written and stdout stays empty. The command never edits its input
in place; `lutter migrate app.json --out app.json` is the explicit overwrite.

Exit `0` on success and `2` when the file is missing, the JSON does not decode, or the
document's `schemaVersion` is newer than this engine supports. A document older than the
earliest chain entry is equally `2`: there is no path to carry it. Nothing here is
`Rejected` — a migration is not a verdict about the document's content; `lutter check` is the
command that asks that question.

### `lutter scaffold`

```
lutter scaffold <app-name> [--package <pkg>] [--out <dir>] [--platforms android,desktop]
                [--document <file.json>] [--navigation <simple|navigation-compose|navigation3>]
                [--state <snapshot|viewmodel>] [--injection <none|koin|metro|hilt>]
                [--resources-package <pkg>]
```

Writes a Gradle project — `shared/`, `apps/android/`, `apps/desktop/` — for a generated app. With
`--document`, it runs the same decode, validate and generate pipeline `lutter generate` runs and
places the resulting Kotlin under `shared/src/commonMain/kotlin/`; a rejected document writes
nothing at all, because half a project is worse than none.

| Flag | Meaning | Default |
|---|---|---|
| `--package` | Root package of the generated sources, and the app modules' `namespace` | `com.example.<slug of the app name>` |
| `--out` | Directory the project is written to | `scaffolded` |
| `--platforms` | The app modules to emit; only `android` and `desktop` can be built | `android,desktop` |
| `--document` | The document whose UI the project hosts, generated into `shared/` | none: an empty `shared` module |
| `--navigation`, `--state`, `--injection` | The same strategies `lutter generate` takes. They also decide the project's catalog and `shared` dependencies, so a `navigation3` project resolves `navigation3-ui` without anyone editing a build file | the strategy defaults |
| `--resources-package` | The package the compose-resources `Res` class generates into | `<basePackage>.resources` when the document declares resources; otherwise nothing is wired |

A strategy's library is the scaffold's to declare: the project's `gradle/libs.versions.toml` is
emitted from the versions this repository builds against, so a generated app never pins a version
the engine was not tested with.

`lutter scaffold` is also where a resource declaration becomes a file. Each `string` resource
whose unqualified variant holds `text` becomes a `<string>` entry in
`shared/src/commonMain/composeResources/values/strings.xml`, with XML metacharacters escaped and
the `compose { resources { packageOfResClass } }` block generating `Res` into the package the
generated screens import. Localized directories (`values-es`, …) are not emitted yet, so a string
with no unqualified text is refused by name rather than written under the wrong locale.

With `--document`, the entry points host the generated UI: `MainActivity` calls
`setContent { GeneratedAppRoot() }` and the desktop `main` opens a window over the same
composable. `GeneratedAppRoot` is written into `shared/` beside the codegen it calls, so the
navigator is built once, under whichever navigation strategy was chosen, and the app modules
stay platform-only. The document itself is written to `apps/android/src/main/assets/document.json`
and `apps/desktop/src/main/resources/document.json`. Without `--document` there is no generated
UI to host, and the entry points say so instead of pretending otherwise.

The generated screens are compiled Compose: they need no engine runtime to run, so the project
resolves only Maven artifacts (Compose, the strategy libraries, `Res`). A document whose screens
demand host, snackbar or dialog receivers is refused by name, because the scaffolded host does
not supply them yet. File resources are not copied: generated code has no spelling for file
bytes, so they stay runtime-only data for interpreted hosts. Embedded image and font payloads are
decoded and verified against their hash while scaffolding; a mismatch refuses the scaffold.

## Loading plugins

A document can name the plugins it was authored against in `meta.plugins`, and a component a
plugin contributes is unknown until that plugin is installed. `--plugin` is how a container
reaches the schema, and `check` and `generate` take it (the other two commands do not):

```
lutter check todo-list.json --plugin ../plugins/com.acme.charts.lutterplugin
lutter generate todo-list.json --plugin charts.lutterplugin --plugin inline.lutterplugin
```

`--plugin` is **repeatable** and order is preserved: plugins are installed in the order given,
because that is the only order a `dependsOn` between two of them can mean. Each loaded container
reports its identity on stdout before the usual summary:

```
lutter check: loaded plugin com.acme.charts 2.1.0 (api 1, full)
```

A plugin set the engine refuses — the same id twice, a `dependsOn` no earlier plugin satisfies,
or a component key two plugins both register — exits `2` and names the reason. So does a
container this host cannot execute: the CLI runs on the JVM, so it loads a jar and refuses an
`android-only` container by naming the build it declares. A container whose manifest does not
match its payloads, or whose `apiVersion` this engine does not implement, is refused the same
way, before any class is loaded.

## Exit codes

| Code | Meaning |
|---|---|
| `0` | Success — the operation completed. |
| `1` | Rejected — the document failed validation, or `check` could not evaluate it because it names a newer schema version. |
| `2` | Unusable input — bad usage, unknown command, missing flags, or a file that cannot be read or decoded. |
| `3` | Engine failure — the engine itself failed; not your document's fault. |

The split that matters for scripting: `1` means "this document has problems, here they are";
`2` means "I could not run at all — fix the invocation or the file path"; `3` means "report
this as a bug".

Concrete shapes you will meet:

| Invocation | Result |
|---|---|
| `lutter` with no arguments | Exit `2`; usage text on stderr. |
| `lutter lint` | Exit `2`; `unknown command 'lint' … known: generate, check, migrate, scaffold`. |
| `lutter check missing.json` | Exit `2`; `lutter check: no such file 'missing.json'`. |
| `lutter check corrupt.json` | Exit `2`; `lutter check: cannot decode 'corrupt.json': <reason>`. |
| `lutter check future.json` | Exit `1`; `Error format.unsupported at document: schemaVersion 3 is newer than supported schemaVersion 2`. |
| `lutter migrate missing.json` | Exit `2`; `lutter migrate: no such file 'missing.json'`. |
| `lutter migrate old.json` | Exit `0`; canonical current document on stdout, status line on stderr. |

## Argument-parsing rules

The CLI uses a hand-rolled parser — no argument-parsing library — with deliberately strict
rules, all verified in tests:

- Flags are the documented ones only. An unknown flag exits `2`, and the error names the
  flags the command accepts (no silent swallowing of typos like `--ouptut`).
- A flag repeated twice exits `2` (duplicates are mistakes, not overrides) — except a repeatable
  flag, which today is `--plugin` alone.
- A flag's value may not look like a flag — `--out --package foo` exits `2`.
- `--` ends flag parsing, letting you pass values that start with `-`.
- A lone `-` is a legitimate value (for an actual file literally named `-`).
- `-h` / `--help` prints the signature and exits, and is allowed even where positional
  arguments are expected.
- Surplus or missing positional arguments quote the exact expected signature.

## Library equivalence

Everything the CLI does is also available programmatically: `tools/cli` is a thin shell over
the engine modules (`model`, `schema`, `serialization`, `analysis`, `codegen`, `builtins`),
and its command implementations (see `GenerateCommand.kt`, `CheckCommand.kt`,
`MigrateCommand.kt` and `ScaffoldCommand.kt` next to `Main.kt`) are about forty lines each.
If you need check/generate semantics inside a Gradle task or an editor extension, those
files are the reference for composing the same calls. The migration half is
`serialization`'s `migrateEnvelope`, which returns the canonical text, the decoded document
and the version it came from.
