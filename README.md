<div align="center">

# Lutter

**Design visually. Ship real Compose code.**

[![CI](https://github.com/rotalexdev/Lutter/actions/workflows/check.yml/badge.svg)](https://github.com/rotalexdev/Lutter/actions/workflows/check.yml)

Lutter is a visual editor that compiles your designs into idiomatic
Kotlin Compose Multiplatform code — with resources, theming, accessibility
and responsiveness resolved by an analyzer, not by hand.

<img src="docs/assets/windows/lutter-editor-prototype-windows-canvas.png" alt="Concept render of the Lutter editor on desktop: component palette, canvas, inspector and generated code" width="860">

<sub>Concept render — the screen it shows is a design mockup, not a screenshot of the shipped editor.</sub>

</div>

Kotlin Multiplatform, two targets today: the editor and the generated code target
**Android** and **JVM desktop**. iOS and web (JS/Wasm) are not shipped — no iOS,
wasmJs or JS target is compiled or tested in this repository — and no date is
promised for them. The shared code is written target-first, but a target that is
not built here is not a target Lutter supports yet.

## Why Lutter

Most visual UI tools produce code you would never ship: generated soup that
fights back the moment you touch it. Hand-written UI code has the opposite
problem — every screen is hours of plumbing before the design even starts.

Lutter takes a third path. You compose the interface in a real editor
(canvas, palette, inspector), and Lutter analyzes the design and generates
the Compose code a Kotlin developer would write — screens, theme, resources
and wiring included. The generated code is yours: plain `.kt` files in a
normal Compose Multiplatform project, reviewed and edited like any other code.

And because the same document also runs in a live interpreter, the preview
in the editor is never a mockup of the output — it *is* the output semantics,
running before a single line is generated.

## Features

- **A real editor, not a mockup tool** — registry-driven component palette,
  canvas with selection and resizing, and an inspector covering properties,
  state, actions and the generated code as you edit.
- **Code you would write by hand** — Compose Multiplatform screens generated
  from the document, with imports, state hoisting and navigation resolved.
- **Resources without the plumbing** — strings, plurals with per-locale forms,
  and images embedded with content hashes. The analyzer resolves every
  reference (and every locale fallback) before anything runs.
- **Material 3 theming from document tokens** — light and dark
  schemes, shapes, typography and tokens are declared on the document's
  theme and generated coherently, in code and at runtime. There is no
  seed-color picker in the editor yet; colors are authored as theme tokens.
- **Accessible by construction** — labels, roles, hidden flags and focus
  order are declared on components and emitted as semantics on both backends.
- **Responsive from the first screen** — Compact, Medium and Expanded
  breakpoints with per-slot overrides, pinned per project; navigation chrome
  appears only where the breakpoints call for it.
- **Actions that behave like code** — navigation, state updates and async
  host calls with `then`/`error` arms, loading and error states, and
  cancellation when the page is left.
- **Desktop and Android, one editor** — design on desktop or on a phone;
  generated apps run on both. The editor itself adapts: panes on wide
  screens, sheets and a floating mode toggle on compact ones.

## See it in action

<table>
  <tr>
    <td width="50%"><img src="docs/assets/windows/lutter-editor-prototype-windows-canvas.png" alt="Concept render of the desktop editor"><br><sub>Desktop editor (concept render) — palette, canvas, inspector and generated code.</sub></td>
    <td width="50%"><img src="docs/assets/android/lutter-editor-prototype-android-home.png" alt="Concept render of the Android editor"><br><sub>Android editor (concept render) — the same document, palette, canvas and inspector on a phone.</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/assets/android/lutter-editor-prototype-android-new.png" alt="Concept render of a new-project screen"><br><sub>New document (concept render) — project creation like this is planned, not shipped.</sub></td>
    <td width="50%"><img src="docs/assets/android/lutter-editor-prototype-android-code.png" alt="Concept render of the generated code view"><br><sub>Generated code (concept render) — the design as the Kotlin it compiles to.</sub></td>
  </tr>
</table>

## Quick start

You need JDK 21 and Git. The Gradle wrapper (9.5.0) is committed, so a fresh clone
builds with nothing else installed; the Android app additionally needs an Android SDK
(`ANDROID_HOME`, or `sdk.dir` in `local.properties`).

```bash
git clone https://github.com/rotalexdev/Lutter.git
cd Lutter

# Desktop editor — run it
./gradlew :apps:desktop:run

# Android app — build the debug APK (then install it with `adb install`, or open
# the project in Android Studio). The APK lands in
# apps/android/build/outputs/apk/debug/ after the build.
./gradlew :apps:android:assembleDebug

# Full verification suite
./gradlew check
```

The first build downloads the pinned Gradle distribution and every dependency;
after that, the Gradle cache carries offline runs. See
[Getting started](docs/getting-started.md) for the module map and the CLI tour.

The desktop editor opens on a starter document; documents passed as CLI
arguments open in tabs, and a file picker with recents lets you open others.
On Android the editor opens the one private document it keeps on device.
On wide windows, drag components onto the canvas (on compact windows, tap a
palette item to insert it — `docs/editor.md`); watch the generated code update
in the code view (a swappable pane on desktop, a separate screen on Android).

## How it works

![From design to running app](docs/assets/readme/architecture-diagram.png)

1. **You design in the editor.** Layouts, state, resources and actions are
   captured in one document — no code involved.
2. **The analyzer resolves the document.** Resource references, locales,
   theme roles and bindings are validated up front; problems surface in the
   editor as diagnostics, not at runtime as crashes.
3. **Two ways to run it.** The code generator emits idiomatic Compose
   Multiplatform Kotlin for your project. The interpreter renders the same
   document live inside the editor, so the preview and the generated app
   share one semantics.

## Project layout

| Path | What lives there |
| --- | --- |
| `apps/editor` | The editor UI, shared by desktop and Android hosts |
| `apps/desktop` / `apps/android` | The desktop and Android applications |
| `core/model`, `core/schema` | The document model and component schemas |
| `core/analysis` | Resource resolution and validation |
| `core/codegen` | Compose code generation |
| `core/runtime`, `core/interpreter` | The live runtime that renders documents as-is |
| `core/builtins`, `core/builtins-compose` | The component catalogs |
| `core/scaffold`, `core/editing`, `core/serialization` | Project scaffolding, editing operations, canonical JSON |
| `tools/cli` | Command-line tooling |
| `integration` | Generated-code compile checks and fixtures |
| `samples` | Sample projects |

## Documentation

- [What is Lutter?](docs/what-is-lutter.md) — a plain-language tour.
- [Getting started](docs/getting-started.md) — setup and first project.
- [The editor](docs/editor.md) — canvas, inspector, actions and code views.
- [Format specification](docs/format-spec.md) — the document envelope and canonical JSON.
- [CLI](docs/cli.md) — command-line tooling.
- [Plugin guide](docs/plugin-guide.md) and [publishing](docs/plugin-publishing.md) — extend the component catalog.

## Contributing

`dev` is the trunk. Work on a branch cut from it, open a pull request back
into `dev` with a Conventional Commit title, and keep CI green — the check
workflow builds, tests and verifies every change, including the generated
code compiling for real.

---

<div align="center">
<sub>Design visually. Ship Compose.</sub>
</div>
