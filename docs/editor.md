# The editor

Lutter ships an editor in this repository. It is two screens over one
document. The **Editor** screen shows a palette, a live preview and an
inspector: on a wide window they sit in a row, at medium width the palette
is a rail, and on a phone the canvas comes first with a bottom bar whose
sheets carry the palette, the inspector and the diagnostics. The **Code**
screen is what that document becomes: the Kotlin `:core:codegen` emits for
it, one block per file, read-only.

Both hosts reach the two screens the same way — a bottom navigation bar on a phone, a navigation
rail on a desktop, both over one back stack — and both keep the save line visible on either
screen, because "did that save?" is a question the Code screen raises too.

This page describes the editor as it exists in the code — what each pane asks the engine,
what the session persists, and what the preview guarantees. Behaviour here is pinned by the
tests in `apps/editor`, `apps/desktop` and `apps/android`, so if this page and the editor ever
disagree, that is a reportable bug.

## Running it

From the repository root:

```
./gradlew :apps:desktop:run
```

The window opens on the starter document,
`apps/desktop/src/commonMain/resources/default-document.json`: an About screen built from the
palette — a surface, a header row with an icon and a headline, a tagline, a divider, three
label/value rows and a button — plus a second page the button navigates to. It is a preset, so it
shows what the components do without pretending to be an app, and it is the only document in the
repository that no other harness owns: both read paths are pinned by `BundledDocumentTest`, which
also resolves it with the engine so a schema change that invalidates it fails there.

Pass one or more documents as arguments and each opens in its own tab:

```
./gradlew :apps:desktop:run --args="path/to/document.json other.json"
```

Tabs are the editor's multi-document shape (Phase 27): every open document carries its own
controller, undo history, preview and saver, the tab bar above the panes switches between
them, and each tab autosaves on its own subscription. The last open tab cannot close — the
workspace model always has exactly one answer to "where does this save" — and opening a
location that is already open activates its tab instead of doubling its history.

The Android host is `:apps:android`, a single activity. It packages that same starter file as an
asset — the desktop module's resources directory is one of its asset roots, so the phone opens on
the screen the desktop opens on, and there is no second copy to fall behind.

### The packaged application

A packaged build has no repository around it: the working directory belongs to whoever
double-clicked the launcher, and `DEFAULT_DOCUMENT` — module-relative — resolves to nothing.
`readDocument` therefore falls back to the same file read out of the jar. There is no second
copy to drift: `DEFAULT_DOCUMENT` **is** the resource, so `./gradlew :apps:desktop:run` reads it from disk and a
packaged launcher reads the identical bytes from the classpath. What the fallback needs is a
document the engine accepts, and `BundledDocumentTest` resolves the bundled copy with the same
`BuiltinEngine` the window builds — a present but unrunnable default would otherwise be found by
a user rather than by CI.

### Where to download a build

| | Built by | When |
| --- | --- | --- |
| `.msi`, `.deb`, `.apk` | `.github/workflows/nightly.yml` | nightly: daily cron + manual dispatch, built from `dev`; stable: every push to `main` (a promotion) |
| a pull request's `.msi`, `.deb` | `.github/workflows/editor-artifacts.yml` | that pull request, as proof it packages and launches |

Two channels, the same split RotaBlock uses. **Nightly** is the default: a daily cron
(04:00 UTC) and manual dispatches rebuild the tip of `dev`, tag it
`X.Y.Z-nightly` (version bumped from the last stable tag over the conventional
subjects in between, by `scripts/release-version.sh`), and publish it as the one
pre-release — the previous nightly is deleted first, so exactly one nightly ever
exists and each build merely replaces it. File names carry no version at all. **Stable**
comes only from a promotion: a push to `main` whose tree matches a `dev` commit
publishes that commit's bumped `vX.Y.Z` as the latest release, and refuses to republish
a tree that was already released. If any of the three legs fails, nothing is published:
a "nightly" missing the installer somebody came for is worse than a red run.

Nothing is signed: Windows SmartScreen warns about the `.msi`, the `.deb` has no gpg signature, and
the APK is debug-signed because the repository holds no release keystore.

jpackage cannot cross-build, so each runner packages its own OS: `ubuntu-latest` produces a `.deb`
and an app-image, `windows-latest` an `.msi` and an app-image. Every leg then runs
`scripts/probe-desktop-package.sh`, which launches the packaged binary and distinguishes a broken
package ("Failed to launch JVM") from a runner with no display — the difference a green build had
not been able to make.

## The frame

`EditorShell` — in `:apps:editor`, drawn by both hosts — owns everything between the window and
the panes: the app bar, the primary navigation, the destination the back stack is showing, and
the save line. Each host now only opens a window, a theme and a session: the arrangement is not
implemented twice, which is also why the Android activity and the desktop window stopped
disagreeing about the theme.

**Where the app is, is a stack.** `EditorShell` holds one `rememberNavBackStack(EditorRoute)` and
renders it with `NavDisplay`; the three destinations are `@Serializable` `NavKey`s. Editor and
Code are what the navigation offers, so switching between them replaces the stack's entry rather
than piling up; Settings is pushed over whichever screen opened it, so leaving it is a pop and the
platform's own back gesture performs it. A configuration change restores the stack, because the
keys are serialisable — a boolean "the settings are showing" would have restored a flag and
forgotten which screen it was showing over.

The routes and the three list operations (`switchTo`, `push`, `pop`) live in
`ui/EditorRoutes.kt` and are asserted in `EditorRoutesTest` without a window: what a phone draws
is the composition's business, and what the stack holds afterwards is the file's.

**Three arrangements, chosen by `EditorWindowClass`.** The class is a value with Material's own
boundaries — under 600dp compact, 600 to 839dp medium, 840dp and above expanded — and the frame
asks it once instead of comparing `maxWidth` wherever a decision is needed.

- **Compact** is a phone held in one hand: a `NavigationBar` at the bottom edge, one pane in the
  window, the palette behind a floating button, the inspector behind the selection's
  `Properties` action and the code beside the node behind the bar's code button, all as
  `ModalBottomSheet`s. The platform's sheet brings its own dismissal,
  drag handle, back navigation and screen-reader focus order; a hand-rolled overlay would have to
  re-earn all four.
- **Medium** is a small tablet window: the canvas and the inspector side by side, so the node being
  edited stays visible beside its properties — which is the only reason to inspect anything — and
  the palette still arrives as a sheet, because it is used once and dismissed.
- **Expanded** is a desk: the palette, the canvas and the inspector in one row.

**The right column holds one of two panes.** The inspector and the code pane answer the same
question from two sides — what the selected node *is* and what it *becomes* — so the bar's code
button swaps which one the column shows instead of adding a fourth column. At the width the
expanded arrangement is built for, a fourth column would leave the canvas under the compact
breakpoint; the canvas keeps the width it had, which is what "fits the pane" has to mean.

**The switch is for review, not for resizing.** The app bar's overflow offers *automatic*,
*compact*, *medium* and *expanded*; pinning one shows that arrangement at the current window size.
It exists because the compact sheets are otherwise unreachable on the only host with a desk, so the
arrangement a phone meets would be the one nobody looks at. Pane widths are fractions of the window
with a ceiling, so pinning *expanded* on a phone still leaves the canvas something to draw in.

**Settings is an action, not a tab.** The app bar's "more options" (⋮) button opens a
`DropdownMenu` with `Settings`; the settings destination has a back arrow and no navigation suite,
because it is not somewhere the editor *is*. The icons are Material's, from
`material-icons-extended` (`rootLibs`), not hand-drawn paths.

**A selection has three actions.** On a narrow screen they dock above the save line, where the
thumb already is: `Properties` opens the inspector sheet, `Duplicate` copies the subtree, and
`Delete` removes it — with `Undo` in the app bar, one tap away, because a delete that can be
taken back does not need a confirmation. Undo and redo go through `EditorSession.undo`/`redo`
rather than the controller, so the selection is reconciled with them: stepping back over an
insert leaves nothing selected, instead of leaving an inspector open on a node that no longer
exists.

## One command set, three views

`CommandRegistry` lists every capability the editor has as an `EditorCommand`: an `id`, a `title`,
the `Shortcut`s that run it, an `enabled(state)` predicate and a `run(state)` that returns whether
it acted. `Shortcut` is a key plus exact modifiers — a press with an extra modifier held does not
match, so one entry cannot silently swallow another's press — and carries the label the palette
prints.

Three surfaces read that one list: the canvas's key handler looks a press up and runs the command
it names; the palette (`CommandPalette`) lists the same entries, fuzzy-matches titles, keeps the
last five run and prints the reason a disabled entry gives; and the app bar's undo/redo and the
selection dock's duplicate/delete ask the same `enabled` predicate, so a button and its shortcut
cannot disagree about whether the command can run. A command that cannot run stays *listed* with
its reason rather than vanishing: an entry that explains the state it waits for is what teaches the
state.

`EditorCommandState` is what the predicates read — the session, the boxes the canvas last measured
and the current density — because alignment and distribution need the same evidence the keys use.
Measurement reaches it through the internal `CanvasPane` overload that hands `bounds` back; the
public composable keeps its signature, so a seam the frame owns does not move the module's ABI.

**Adding a command is one line and one test.** Append it to `CommandRegistry.all` (which is
declared last, so the list reads top-down) and `CommandRegistryTest` fails if the entry has no
title, no shortcut or would shadow one already bound; the palette and the keymap pick it up with
no second edit. Chrome that changes what the frame shows — opening the palette, swapping the right
column — is deliberately *not* in the registry: it acts on the view, never on the document.

## The three panes

### Palette

`Palette.of(schema)` groups the schema's components by their declared `Category` and returns
the sections in a fixed order, with each component's display name and keywords. That is
metadata the schema already holds, so the palette is a view of the schema rather than a list
someone maintains twice.

Clicking an entry calls `EditorSession.dropTargets(type)` — `DropTargets.forNode`'s own
answer, the check the planner will run anyway — and inserts at the first target it returns.
An entry with no target is still shown: a component that cannot go anywhere right now is a
fact worth knowing, and the palette does not hide it.

What lands is a **template**, not a bare node: `paletteSubtree` adds the least a type needs to be
visible — a `m3.Button` gets a `m3.Text` in its `content` slot reading `Button`, a `m3.Text` gets
its required `text`, a `core.Column` gets one child. The shape comes from the schema (the first
slot that admits the label type, or the required `Str` properties), never from a list of type
names, so a plugin's components get the same treatment and a schema without the builtin label
type inserts the bare node instead of guessing one. Properties are still `analysis`'s to default:
a template adds *structure*, and the label it writes is the author's own word for the thing they
just added.

In a wide window a palette row can also be **dragged** onto the canvas: long-press a row
and move, and a ghost chip follows the pointer over the canvas; releasing over a node
inserts there when that node's slots admit the type, and anywhere else falls back to the
first legal target — the same answer a tap gives. Both gestures end at the same
`EditorSession.insert`, so the planner's rejections are identical either way (pinned by
`EditorPaletteParityTest`). In narrower arrangements the palette is a sheet and stays
tap-only.

### Canvas

`CanvasPane` draws what the preview resolved. The preview is the runtime's own `UiApp` — the
same renderer the shipped applications use — so what the canvas shows and what a built app
shows cannot drift apart.

**The canvas is in edit mode, not in run mode.** A transparent overlay sits above the preview
and owns every pointer, so tapping a `m3.Button` on the canvas *selects* it instead of pressing
it. That is the split the Android Studio layout editor makes too, and the alternative — a preview
that runs the app you are editing — is how an author loses the ability to reach the node they
just dropped.

**Selection is visible.** A click selects the deepest node under the pointer, and the selected
node gets a ring drawn from its measured box. A click on the margin clears the selection, the way
every layout editor does it.

**A node can be moved.** A long press picks the node up and a drop on a container that admits its
type calls `EditorSession.move`; the container under the finger is outlined while the drag is
over it. The list of legal homes is `session.dropTargets(type)` — the engine's own answer, asked
once at the start of the drag — so a drag can only end where the planner would have allowed the
move. A node's own subtree is never offered, because a move into it would cut the branch out from
under the node being moved.

Positions on the canvas are *measured*, not stored: a document is a layout and its nodes have no
`x`/`y`. `RenderHooks.onNodeMeasured` reports each node's box from `:core:runtime`, and
`NodeBounds` keeps those boxes for the overlay. Placement is therefore a **modifier**, not a
coordinate field: a drag writes `layout.offset(x, y)` and a handle writes `layout.size(width,
height)`, both of which the runtime's applier draws and the generator emits (D36). A document that
places a node is still a current (`schemaVersion 2`) document, and a page that uses none of this
renders exactly as it did before the canvas could place anything.

**Placing a node.** A plain drag on a node commits one `layout.offset` for the whole gesture,
added to whatever the node already carried; releasing with a multi-selection moves every selected
root by the same delta inside one transaction, so one undo takes back the whole gesture. The
arithmetic lives in `EditorSession.moveBy`, not in a composable, and `Placement` names the
modifier types the canvas looks for.

**Snapping.** While a drag is in flight `Snapping.snap` collects the measured boxes of the node's
siblings, tries their edges, their centres and the equal gaps between them on each axis, and
returns the correction with the lowest weighted distance under a hysteresis band — plus the guide
lines and the gaps in dp to draw. A grid fallback catches the case where no sibling is near. The
correction is what the release commits, computed from the same values the preview shows, so the
canvas cannot promise a place the commit does not take.

**Resizing.** Eight grips, each asking `Resizing.apply` for the new size from the box the runtime
measured; the grip decides which axes it may touch, an aspect lock keeps a square square, and a
minimum size stops a node from being dragged to nothing. Pulling a left or top grip also moves the
origin, so the opposite edge stays where the author put it, and a size and an offset committed in
the same transaction stay one undo step.

**Marquee and groups.** A plain drag that starts on the page's margin draws a marquee and selects
every node whose box it crosses — the deepest ones only, so a selected container does not also
select its children, and page roots excluded, because selecting the page is what "select nothing"
means. The selection is `EditorSelection.Nodes(ids, primary)`: the primary is what the inspector
and the dock act on, and the set is normalised so none, one and several have one representation
each.

**The viewport.** Wheel zoom about the pointer, and a second finger pans (two fingers pan; they do not pinch-zoom); `EditorViewport`
owns the one transform and its inverse, so a hit test under zoom is arithmetic rather than a second
implementation. The preview is transformed with `graphicsLayer`, which is why a pan redraws the
layer and not the composition.

**The keyboard.** The canvas takes focus on arrival and again on any tap, because a canvas that
needs a click on its background before the arrows do anything reads as broken. Arrows nudge the
selection by 1 dp and shift-arrows by 8 dp — the smallest step a document can express, and the
distance a deliberate drag would cover — and a multi-selection moves as one group, one undo step
per press. `Alt` plus an arrow aligns the selection to that edge of its own bounding box
(`Alt+Left` start, `Alt+Right` end, `Alt+Up` top, `Alt+Down` bottom) and `Alt+Shift` plus an arrow
distributes it along that axis, keeping the outer two where they are; both are one transaction,
so one undo takes the whole arrangement back. `Escape` selects the parent and clears at the page
root, `Enter` drills into the selected container's first child, and `Tab`/`shift-Tab` walk the
siblings and wrap. Each of those answers whether it acted, so a press the canvas cannot use is
left for whatever else wants it — which is what keeps `Tab` able to leave the canvas.

**Motion.** `Physics` holds the two closed forms a release owes: an exponential decay for a fling
and a critically damped spring for a zoom step, both functions of elapsed time rather than
per-frame accumulations, so 60 and 120 Hz land in the same place. A new press cancels whichever is
running.

### Inspector

`Inspector.of(document, schema, nodeId)` returns one row per declared property: the key, the
declared type, whether it is required, the spec's help text, the resolved editing hint, and the
value state — absent with a spec default, absent, an explicit null, a literal, a computed
expression or a resource reference. Each row header shows that state as a chip (`Default`,
`None`, `None (set)`, `Set`, `Expression`, `Resource`) next to the declared type, and the row
menu offers the expression editor, replacing a computed value with a literal, clearing the
property and resetting it to its default.

The control a row renders is chosen by its hint. A declared hint wins; `EditorHints.None`
derives one from the declared type (a boolean gets a switch — or a Default/On/Off segmented
control when nullable — an enum gets its presentation's choice control, a number a numeric
field, a string a text field, a colour the colour picker, a token the token picker, an icon
name icon search, a string list list editing). Every builtin property and modifier parameter
declares a hint, and a registry-driven test fails the build if a future one does not, so the
derivation is a fallback for plugin schemas rather than the common path. A hint that does not
fit its property's type, and any computed value, shows the expression editor with a note
instead: rendering a row never converts a stored value, and conversion happens only on an
explicit commit. Properties declared with a resource kind get a Literal/Resource switch;
resource mode lists the declared resources of that kind and picks by reference.

Committing a typed row goes through the session's typed entry points, which dispatch the same
`SetProperty` and modifier commands the text path dispatches — one completed edit is one undo
step, slider drags and stepper long-presses included. A commit is never dispatched when it
equals the value already in effect, so showing a default, opening a picker or clearing a menu
writes nothing until you actually commit. Draft-based controls (text, numbers, list items)
commit when you leave them — focus moves elsewhere, or the keyboard's **Done** — and not on
every keystroke, and a draft that was never edited commits nothing on blur or disposal; that
`isNewEdit(sent, draft)` guard is what keeps undo honest without a screen. When the engine
refuses a commit — an invalid hex colour, a non-number, a hard-range violation, overlong
text — its message appears under the control and the document is left unchanged.

The expression field remains the view of free expressions. Text is a view of the AST, never
the truth: `PropertyText.apply` parses what was typed, `PropertyText.of` prints the canonical
form of a value, and a commit that parses to a literal becomes a `PropertyValue.Const` rather
than an expression that happens to evaluate to one. `parse(print(expr)) == expr` is
`ExprParser`'s own guarantee, and the editor relies on it instead of re-implementing it.

Values the grammar has no literal for are no longer a bare text field. A colour is picked
from theme and baseline swatches, session recents, the HSV pad with hue and alpha sliders, or
typed as `#AARRGGBB` hex — picking never requires typing. An icon name is searched inside the
set its sibling `set` property names; a token is searched across the resolved theme's tokens
and the Material vocabulary for its kind. When the stored value is not in the installed
schema — a token the theme does not declare, an icon outside the selected set — the row says
so and keeps the current value visible; nothing is rewritten until you pick a replacement.

A node the schema cannot describe — a document that outlived the plugin that authored it —
gets no inspector rows rather than an empty panel. The canvas is where that diagnostic is
already visible, so the panel says nothing instead of claiming the component has no
properties.

### Modifiers

Below the properties, the inspector always shows a **Modifiers** section for the selected
node — including a node with no modifiers yet, which is exactly the state that used to hide
the only way in. The header carries the order note (modifiers apply in list order, top
first) and the **Add modifier** button; on a component whose policy accepts no modifiers
(such as a Dialog) the button is disabled with that reason written under it, not hidden.
Every edit the section makes — add, argument edit, reorder, duplicate, remove — is one
whole-chain command addressed by position, so two entries of the same type never edit
each other by accident, and one completed edit is exactly one undo step. Dragging a row
previews locally and commits once where it lands; cancelling the drag writes nothing.

Each chain entry is a row: a drag handle, the display name, type and description, its
argument controls (the same typed controls its properties use), and a row menu with Move
up, Move down, Duplicate and Remove. Rows with arguments expand and collapse; a
no-argument modifier (`fillMaxSize`, `clickable`) is a single compact row. Duplicates are
legitimate — the same modifier twice is two rows, addressed by position, and duplicating
inserts the copy immediately after the original.

Every chain write — add, edit, reorder, duplicate, remove — replaces the whole chain in
one command through the session's index-addressed helpers, so there is no first-match
accident when a type appears twice, and entries the pane did not touch survive exactly,
computed arguments included. An entry whose type the installed schema does not describe
(a document written against another catalog) renders behind a warning that it is not in
the installed catalog: its type and arguments stay visible and editable as expressions,
reorder/duplicate/remove still work, and nothing is dropped or rewritten by rendering.

**Add modifier** opens the catalog — a dialog on wide windows, a bottom sheet on compact
ones, decided by the window width class rather than the pane's — fed by the schema
registry rather than a hand-kept list. Escape or back from the add form returns to the
catalog list, not out of the catalog, and writes nothing. Entries are grouped by
type prefix (`layout`, `decoration`, `interaction`, then any other prefix), and each
shows its display name, type, description and a parameter summary. The search field
filters on name, type, description and parameter names, and says so plainly when nothing
matches. Legality is computed in the model for the selected node: the component's modifier
policy, the scopes its ancestors' slots actually provide (a `layout.weight` needs a Row
parent; `layout.align` needs a Row, Column, Box or BoxWithConstraints ancestor), so an
unavailable entry stays visible and disabled with its reason — "Needs a Row parent" beats
a missing entry nobody can ask about. An entry already in the chain is marked `In chain
×N` and remains addable, duplicates being legal.

Tapping a no-argument entry adds it at once. Tapping a parameterized one opens a form in
the same sheet: typed controls for each parameter, seeded from the spec's defaults or the
obvious first values (size 100, offset 0, border 1 on black, alpha 100%, clip Rectangle).
Nothing is written while the form is open — pickers preview locally and commit once on
apply — and the form reads its own buffer, so what it shows is what **Add** writes.
**Add** revalidates the whole buffer (required parameters, hard ranges, value kinds)
inline and only then dispatches one whole-chain command; an invalid Add is an inline
error with zero commands dispatched. **Cancel** returns to the list having written nothing.
Clearing a required argument is disabled with its reason shown: removing the modifier is
the way out. `layout.padding` additionally gets a shape selector —
All | Horizontal + Vertical | Horizontal | Vertical — in the form and when editing an
existing entry, showing exactly that shape's fields and writing exactly those arguments:
absent axes stay absent rather than being zero-filled. An entry holding both `all` and an
axis displays as All with a note that the axis is shadowed (it wins at emission); the
clean single shape is written only when a commit happens from the form.

What the pane writes is what a gesture writes: a `layout.offset`, `layout.size` or
`layout.padding` entry created or edited here is the same record the canvas drag writes
for the same values, and a gesture-written entry opens in the pane showing those values.

### Actions

`actionGraph(event, sequence)` flattens a handler into addressable nodes: `step0` is its first
step, `step0.then.step1` the second step of that step's `then` arm. The address **is** the analysis
path joined with `.` — the same strings pass 6 puts in a `DiagnosticLocation` — so there is no
mapping table between what the analysis names and what the pane draws, and a finding lands on its
step by construction.

The pane is rows, not a node-and-wire graph. A handler is an ordered sequence with named arms and
the interpreter runs it in that order; a free graph would draw edges the interpreter does not have
and would need an execution model invented to justify them. So the picture is the sequence: rows
top to bottom, an arm's rows indented under the step that owns them, and a `+` in every gap — the
top of the handler, between steps, and inside each arm the document declares. Clicking a row
selects it, and the selected step is the one whose arguments are shown.

Every edit is one of the engine's four step commands — `InsertStep`, `MoveStep`, `RemoveStep`,
`WrapInBranch` — dispatched through `EditorSession.dispatch` like every other edit. The pane adds
no mutation path: the undo entry, the patch and the refusal message are the ones the rest of the
editor produces. **Wrapping is how an arm is made.** A branch the document does not have has no
rows, so it cannot be filled directly; a run of steps is wrapped into `then` (or the action's first
declared branch), and the rows that appear are the arm's. The optional `else` of `flow.if` cannot
be materialised from the canvas yet — a declared-but-absent arm needs an `AddBranch` command the
engine does not have, and until it exists the emitter answers a missing alternative with an empty
one.

The event chips are the union of what the component's spec declares and what the document already
binds, so a handler for an event the schema does not list stays editable instead of hidden.

**Arguments are read off the spec, not written per action.** `argFields(spec, step.args)` turns
`ActionSpec.params` (typed by a `TypeRef`) and `ActionSpec.argRules` (`StateRef`, `TargetValue`,
`ElementValue`, `Positional`) into the controls that can write them: a literal field, a picker over
the page's own state declarations, or a list of positional values. Committing parses with
`PropertyText` — the inspector's own grammar — and dispatches `SetStepArg`; blank is refused rather
than read as absence, because clearing an argument is `clearStepArg`, a different edit. A test
walks the installed schema, so an action added to the builtins fails the day it is added if the
pane would show it with no fields.

**Findings are drawn where they point.** A pass-6 diagnostic whose `DiagnosticLocation` names a
`nodeId`, an `event` and a `path` is drawn under that step, one line per step joined with `; ` and
tinted by the worst severity it carries. Only the editing session's own diagnostics are offered: a
render built from watched bytes describes *that* file, and an address is positional, so its
findings would highlight a step of the document being edited. A finding deeper than a step but
inside its subtree belongs to the deepest enclosing step; one that names no step of this handler is
dropped rather than guessed onto the first row.

### State

`StateEditor` is the panel's arithmetic: the rows (`name`, declared type, opening value as
canonical text), the ids it mints, and the page it edits. The page is not a separate selection — it
is the page that owns the selected node, because that is the screen the author is looking at; with
nothing selected the first page is the answer. A declaration belongs to exactly one page, and a
page's state is not writable through `RecordRef.State`, which addresses `appState` only: the
planner writes it as a `PutRecord` of `RecordRef.Page`, which is why the panel and a `state.set`
step agree about which declaration they are changing.

**The type picker is a bound, not the whole type system.** A declaration the panel creates needs an
opening value `PropertyText` can spell, so `StateEditor.types` is `Bool`, `Int32`, `Int64`,
`Float64`, `Str`, `Color` and `Dp`; the composite arms are declarations the DSL spells rather than
a picker. A type outside that list is still *editable* — the panel renders the one the document
holds, it just cannot create one.

The name becomes an id once, when the declaration is added (`s_` plus the name's letters, digits
and underscores, made unique against the page's existing ids), because an id is what a `state.set`
step refers to and renaming it silently would break every handler that read it. The opening value
uses the inspector's literal editor, so it commits on focus loss or the keyboard's **Done** and
refuses text that does not parse rather than storing an empty value. Removing a declaration is one
command, and it is the row's own button rather than a delete key, because a declaration is shared
by every handler on the page.

### Diagnostics

The fifth right-column answer (toggle in the app bar, wide windows only — a compact layout
has no right column to show it in) lists every finding the current analysis carries for
this session's document: severity dot, code, message, and the node, page or declaration it
names with its path. Clicking a row selects what the finding names — the node, the page,
or the component declaration's root — and shows the inspector on it, so the path from
"this is wrong" to "here it is" is one click. A finding naming something this document no
longer holds selects nothing and leaves the current selection alone. Watched-file
diagnostics (edits made outside the editor) are not offered: their addresses are
positional in another document.

## The Code screen

`generatedCode(schema, resolved, packageName)` calls the same `KotlinGenerator` the CLI and the
acceptance test call, and `CodeScreen` lists what it returns: one card per file, path in the
label, the file's text selectable and monospaced. Nothing is re-formatted, re-sorted or
summarised — `GeneratedFiles` already sorts by path, and a second ordering would be a second
answer to one question.

It reads the **preview's** resolved document rather than analysing again, so the code on that
screen is the code for the tree the canvas draws, not a second resolution that could disagree
with it. It follows the preview while it is shown, for the same reason: the panes are out of the
composition on that screen, and a preview that stopped following would show the code for a
document the author has already edited.

A document the generator cannot handle is a message, not a crash. Refusals arrive as
diagnostics with a location; a *throw* is the generator's own bug, and `generatedCode` catches it
and reports it as one — the screen is a view of a pure function, and a bug in that function must
cost the author a sentence, not the composition they were in.

Read-only is the design, not a missing feature. The document is the source and Kotlin is a
projection of it (ADR-011), so an edit made here would be lost at the next regeneration. When the
generator refuses a document it returns no files *and* its diagnostics; the screen shows the
reason rather than an empty list.

### The code pane

The same generator runs in a second mode for the frame's right column: `generateTraced` marks each
call while the printer writes it and scans the markers off at the end, so the text is byte-identical
to what `generate` returns and every file arrives with a half-open `EmitSpan` per node
(`EmitTrace`). `TracedFile` answers the three questions a text pane has — `spanOf(node)`,
`nodeAt(offset)` and `lineOf(span)` — and `codeMirror` turns them into what the composable draws:
which file, its lines, and the range the selection owns.

The ranges are filled rather than searched for. Finding "the lines this node produced" by looking
for its label in the output breaks the moment two nodes share a label, the node's id is not emitted
at all, or the emitter renames the declaration — the mirror would highlight the wrong function and
the editor would lie about what it will generate. The emitter already knows which node it is
writing for, so the range is recorded at the moment of writing (D43).

The pane follows the selection and the pane's own size. A narrower column wraps a long line onto
more rows, so re-anchoring on the measured size is what "follows a resize" means for a wrapped
pane; no wrapping would trade the bug for clipped code. Lines are numbered, the selection's range
is tinted, and the file's path is printed above them, because a document emits several files and
"which one" is the visible half of the answer.

Read-only, for the Code screen's reason: the document is the source and a two-way mirror would need
a parser back into `Node`s, which this phase deliberately does not build. A document the generator
refuses shows its diagnostics in the pane instead of an empty column.

## The session

`EditorSession` holds a `DocumentController` and a selection, and nothing else (an
editor holds a controller, never a copy of the model). Every edit goes through `dispatch`;
`insert`, `move`, `duplicate`, `remove` and `setProperty` are the named shapes of that one
gateway, and a host that needed another edit would add it here rather than reaching for the
document.

The selection lives in the session and not in the document, because which node a person
clicked is not a fact about the document. It must not enter history and it must not survive a
command that removes the node, so `dispatch` is the one place that reconciles it — a UI that
had to remember to re-check after every command would luttert once, and the failure is an
inspector showing a node that is gone.

### Several documents at once

`EditorTabs` holds the open documents in tab order with one active: an `EditorTab` bundles
a document's workspace, session, preview and saver, so history, selection and save state
are per document by construction — undo in one tab cannot reach another's history or
bytes (pinned by `EditorTabsTest`). The shell's single-session parameters remain as the
one-tab fallback; with a holder, the active tab supplies session, preview and save state,
every tab autosaves on its own subscription, and the registry's commands act on the active
document. Opening a location that is already open activates its tab.

### Copy, cut, paste

`edit.copy`, `edit.cut` and `edit.paste` (Ctrl/Cmd+C, X, V) move subtrees through the
**platform clipboard**: the selection is captured with `NodeTemplate.capture`, written as
one marked text payload, and pasted through `IdRemapper` so the copies carry fresh ids —
in this document or in another window's, which is the same mechanism minus the distance.
Paste lands after the selection (or at the first legal drop target) and selects what it
inserted; text the clipboard holds that no editor wrote is refused by name, never guessed
at. The clipboard itself is an `EditorClipboard` — text in, text out — with the platform
implementation in the UI layer and an in-memory one for tests, so the whole pipeline is
proven headlessly through the session.

## What is persisted

`EditorSessionStore` writes one JSON record through the serialization storage seam
(`DocumentStorage`), so a host can keep it in a file, a `Preferences` entry or a map:

| Field | What it is |
|---|---|
| `documentLocation` | Where the document lives, in `DocumentStorage`'s spelling |
| `selection` | `None`, a node id, or a page id |
| `panels` | Which panes the host had open; the host decides what "open" means |

**History is not persisted.** A reopened session has an empty undo stack: the record
says where to look and what was selected, never how the document got there. An undo stack in
a session file would be a second, unverified history competing with the document's own.

## Settings

Three values describe how the editor is *shown* rather than what the document *is*, and they live
in a DataStore Preferences file (`settings.preferences_pb`) inside the host's private directory:

| Setting | Default | What it changes |
|---|---|---|
| Theme | `System` | The colour scheme at the root of the window, on both hosts |
| Code text size | `1.0×` | The size of the generated Kotlin on the Code screen |
| Autosave | on | With it off, the frame offers a `Save` action and writes only when it is pressed |

`SettingsStore` is the seam: `apps/editor` owns the interface and an in-memory implementation, and
each host owns the one instance per process, because DataStore refuses a second instance over the
same file and an activity is rebuilt on every rotation. The `-core` artifact carries no Android
dependency, so the desktop window and the activity read the same file format.

The defaults are the behaviour the editor had before the screen existed, which is what makes the
screen additive: nobody who never opens it sees a different editor. A file that cannot be read is
replaced by the defaults instead of stopping the launch — a wrong theme is a bad minute, a lost
document is not.

## What the preview guarantees

`EditorPreview` re-resolves on the controller's revision and keeps the last good render when
an edit does not resolve:

- **`refresh()`** returns the current state untouched when the revision has not moved, so a
  renderer is never woken for a revision it already drew.
- **`follow()`** collects `controller.changes` and refreshes on each; cancellation is
  rethrown, because it means the window is gone.
- **`watch(location)`** polls an external file and refreshes when its bytes change, so an edit
  outside the editor still reaches the canvas.
- **`PreviewState.Refused`** carries `lastRendered` rather than the preview keeping a
  document off to one side: "this edit does not resolve" and "the screen still shows the last
  thing that did" are one fact about one screen.
- A refused revision is not recorded as rendered, so the next refresh retries it.

The preview never writes. It decodes the bytes it is given, resolves them, and reports what it
found; persistence stays the session store's job.

## Saving

The editor saves on every change and has no Save button, because there is nothing to decide: it
owns one document at one location, chosen once when it opens. `WorkspaceSaver` combines
`controller.state` (a `StateFlow`, so not Compose snapshot state — `snapshotFlow` would see
nothing) with `selection` and writes the pair; the desktop window's close handler then performs one
final synchronous write, because a coroutine would be cancelled by `exitApplication()` first.

The rule lives in `:apps:editor` (`EditorWorkspace`, `WorkspaceSaver`, `Autosave`, `SaveStatusBar`)
and both hosts use it. A host decides only **where** the two locations point, through the
`DocumentStorage` seam.

### Desktop

| Opened with | Document | Session record |
| --- | --- | --- |
| `LutterEditor my-document.json` | `my-document.json`, **in place** | `<workspace>/session.json` |
| `LutterEditor a.json b.json` | each **in place**, one tab each | first tab: `<workspace>/session.json`; the rest: `<workspace>/session-<hash>.json` |
| no path (`gradle run`, a launcher) | `<workspace>/document.json`, seeded from the starter | `<workspace>/session.json` |

`<workspace>` is `LUTTER_EDITOR_HOME` when set, otherwise the platform's application-data
directory — `%APPDATA%\LutterEditor` on Windows, `~/Library/Application Support/LutterEditor` on
macOS, `$XDG_DATA_HOME/lutter-editor` (or `~/.local/share/lutter-editor`) elsewhere. The starter
is a **seed**, never a file the editor writes back to: `gradle run` does not dirty the repository,
and a packaged launch writes somewhere the user owns.

### Android

The document is `<filesDir>/document.json` and the record `<filesDir>/session.json` — the app's
private storage, removed with the app, no permission asked. The first run seeds it from the
bundled `button_navigate.json`.

Turning the phone **recreates the activity**, and that is now harmless: the activity reopens its
workspace on every creation, so a rotation lands on the document as it was last written, selection
included. Before this host saved, a rotation silently discarded every edit.

The window is drawn **edge to edge** — at `targetSdk` 37 the system enforces it — and the content,
not the window, is inset from the system bars. Before that the palette's first row rendered under
the clock and the status line sat under the gesture handle.

### What every write promises

Every write through the shared storage seam is indivisible: `FileDocumentStorage` writes a
fixed-name `.tmp` sibling and moves it over the target with `atomicMove` (falling back to
delete-then-move where a filesystem cannot replace atomically), so a process killed
mid-save leaves either the old bytes or the new ones — never a truncated document — and
the next write overwrites the interrupted sibling. Android cannot use `java.nio.file` on
every supported API level, so its store makes the same temp-then-rename move with
`File.renameTo`, which is `rename(2)` on Android's filesystems. A kill simulated at the
storage layer (a sink dying two bytes in) is pinned by
`DocumentStorageTest` against a real filesystem.

A document that does not parse is **kept** as `<name>.corrupt` and the seed opens instead, with
the reason in the status bar; throwing it away would discard the only copy of somebody's work. The
line under the panes always says which of those happened, and names the file rather than its path:
`document.json`, not `/data/user/0/dev.rotalex.lutter/files/document.json`. It printed the whole
location until it was seen on a phone, where a private path nobody can open took the bottom two
lines of the window. "NOT SAVED" with the reason is the one message it exists for.

`EditorSessionRecord` carries the selection and not the undo stack, so reopening restores
what was being looked at and starts a fresh history.

## What the editor does not do yet

- **No palette drag on compact layouts.** Diagnostics now have a compact sheet on a
  phone — the toggle beside the canvas lists them and selecting one names its node —
  but dragging a component out of the palette is still a wide-layout gesture; on
  compact, tap insert is what places a component.
- **No hover.** `Enter` drills into the selected container rather than into the container under
  the pointer: `pointerMoveFilter` is a desktop-only API, so a hover target would be one host's
  behaviour wearing the editor's name.
- **No pane for functions.** Actions have their pane, functions do not. Modifiers have one:
  the inspector's Modifiers section adds, edits, reorders and removes chain entries from the
  typed catalog, and entries a canvas gesture wrote (`layout.offset`, `layout.size`,
  `layout.padding`) open in that same pane with the same values.
- **The marquee gesture is reviewed, not tested.** Its model, the group move and the rings are
  covered headlessly; the drag-to-rectangle binding depends on where a fixture's boxes land, and a
  swipe from a guessed margin would assert on the guess.
- **No page management beyond creation.** The page bar's `+ Page` creates pages
  through the session, but selecting a page there does not switch the canvas — the
  canvas always draws the document's start page — and rename, delete, reorder and
  route editing do not exist yet.
- **No pinch-zoom.** Wheel zoom about the pointer and two-finger pan exist; two
  fingers never change scale, and there are no zoom controls or shortcuts yet.
- **No plugin-driven palette without a host.** The palette reads `schema`, so a plugin's
  components appear when the host installs it — the hosts build the builtin engine only.
- **No dex payload.** A plugin container's `android-only` and `full` builds are declared and
  refused by the packager (ADR-018); the editor loads nothing at runtime.

## What is proven

`apps/editor`'s acceptance test authors a document through the session and only the session —
one `dropTargets` answer, one insert, two property commits — then compares it with its own
JSON form three ways:

1. encoding the decoded form reproduces the bytes (the codec is canonical);
2. both resolve to the same tree (the runtime draws `resolved`, so equal trees are equal
   pictures);
3. both generate the same files, byte for byte.

The generation half runs on the builtin schema, because codegen bindings are per component
spec and the module's synthetic fixture schema deliberately carries none. A separate test
round-trips the expression field through `ExprParser`/`ExprPrinter` for each family of
expression the field can hold.

Phase 18.5's acceptance, `FreeformAcceptanceTest`, asks the session what the gestures ask and reads
the document back: a group move and a resize write `layout.offset` and `layout.size` on the nodes,
the bytes survive the codec, and stepping back once takes back the resize while the group move —
its own transaction — is still there. `CapabilityCoverageTest` holds the panes to the installed
schema instead of to a list: every registered component has a palette entry or a recorded reason,
and every palette entry's inspector shows exactly the properties its spec declares.

Phase 18.6 is proven by what reads the one registry: `CommandRegistryTest` fails on a command with
no title, no shortcut or a shortcut bound twice, and a desktop test runs a palette entry and asserts
the same `layout.offset` the arrow key writes, so the two surfaces cannot drift. `EmitTrace` has its
own scans (`EmitTraceTest`) and a coverage test per conformance fixture: every reachable node is
traced exactly once, a library component's span opens with the binding's own function name, spans
are disjoint or nested, and the traced text equals the plain text byte for byte. The pane itself is
asserted on both hosts — a desktop test opens it from the bar, selects the first and the last of
sixty texts and finds each one's generated call on screen (the file's first line is gone from the
composition in between), and an Android test at 320dp opens the same pane as a sheet and finds the
selected node's call.

The keyboard is proven the same way, and in two places: `AlignmentTest` and
`EditorNavigationTest` prove the arithmetic, the tree walk and the batch transaction headlessly, and
one desktop test presses a real arrow key at the focused canvas and asserts the document gained its
`layout.offset` — the half a headless test cannot reach.

Phase 18.7 splits the same way. `ActionGraphTest` and `ActionGraphFindingsTest` prove the walk, the
addresses and the finding-to-step mapping headlessly; `StateEditorTest` proves the panel's rows,
ids and opening values; `ActionArgumentsTest` walks the installed schema so an action with no
editor fails where it is added. `HandlerAcceptanceTest` is the phase's acceptance in the place
generation can be compared: it builds a conditional through the same three commands the pane
dispatches — insert, wrap, type the condition — and asserts the generated files equal the ones a
hand-written sequence produces, including the emitted `if (true) { navigator.back() }`. Both hosts
then prove a person can reach it: a desktop test builds the same handler by clicking and reads the
conditional out of the code pane, and the Android test builds it inside a 320dp sheet and does the
same.

Phase 27 is proven at the layers its pieces live in: `EditorClipboardTest` copies, cuts
and pastes through the registry (fresh ids, cross-session paste through one clipboard,
foreign text refused), `EditorTabsTest` pins per-document history isolation and tab
close/activate semantics, `DocumentStorageTest` kills a write mid-flight against a real
filesystem and finds the previous bytes intact, `EditorDiagnosticsTest` pins the
finding-to-selection mapping and the session-only findings filter, and
`EditorPaletteParityTest` asserts every target the palette offers accepts the insert
while an invented one is refused with the planner's own reason.
