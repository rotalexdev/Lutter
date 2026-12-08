---
name: lutter-ui-design
description: "Trigger: UI design, prototype, mockup, Material 3, M3 theme, seed color, layout, Android desktop screen. Design Lutter screens to M3 rules from one seed."
license: Apache-2.0
metadata:
  author: "rotalexdev"
  version: "1.0"
---

## Activation Contract

Load before designing or revising any Lutter screen, prototype, mockup, or capture — Android,
desktop, editor panes, generated-app surfaces, and `docs/assets` renders.

## Hard Rules

- Derive every colour from ONE M3 seed (`Seed`, dark green `0xFF2E7D32`) through
  `darkColorScheme`/`lightColorScheme` tonal roles. Never invent a hue per widget; the only
  non-seed colours allowed are semantic: `error` roles and amber reserved for warnings.
- Reference scheme roles, never raw hex, after the scheme block: `Bg=background`, `Panel=surface`,
  `Panel2=surfaceContainerHigh`, `Line=outlineVariant`, `Accent=primary`, `Accent2=tertiary`,
  text on a filled role uses its `on*` pair. Dark wraps use `DarkScheme`; light uses `LightScheme`.
- Space on the 4dp grid only. Radii from the M3 scale: 4/8/12/16/28dp, full for pills.
- Type from the M3 scale steps only (11/12/14/16/20/22sp); no arbitrary sizes.
- Touch targets ≥48dp on compact Android; desktop density is deliberate, never accidental.
- One accent per region: selection outline + its chip are the single accent event; a filled
  button is the single primary action. Never two competing accents in one region.
- Icons are real Material icons (`Icons.Filled.*`; AutoMirrored where direction matters) with a
  `contentDescription` (null only when decorative beside a label). Never Canvas-drawn glyphs,
  text glyphs, or emoji standing in for icons.
- Navigation structure: a Projects hub is the root (open or create, no bottom bar). The editor
  screen has no bottom bar either: a Design/Code segmented control switches modes, and top
  icon buttons raise the palette, inspector, and actions sheets over the canvas.
- Depict only functionality that exists (schema-driven palette, real action ids, real generated
  Kotlin shapes). No fake controls, no placeholder lorem, no dead buttons presented as working.
- Every capture must render standalone: `package prototype`, compose/material3/material-icons
  imports only, all symbols declared in the file, `@Preview` sized to its form factor.

## Decision Gates

| Situation | Choice |
|---|---|
| Width <600dp | Compact: Projects hub root, then the editor screen — no bottom bar at either level; Design/Code segmented control, sheets peek at one third |
| 600–839dp | Medium: canvas + inspector side by side, palette as sheet |
| ≥840dp | Expanded: palette + canvas + inspector panes, bottom panel |
| Sheet content is properties | Inspector sheet: fields first, Accessibility section last |
| Sheet content is steps | Actions sheet: branch groups indented under their step card |
| Dark or light | Same seed; swap scheme only; never re-pick hues per mode |

## Execution Steps

1. Fix `Seed` and build the full tonal scheme (all roles) before any layout.
2. Compose with role tokens and M3 components (`Slider`, `Switch`, cards, segmented controls).
   Icons come from the real Material set (`Icons.Filled.*`); never draw glyphs or use text
   symbols as icons.
3. `fast-compose check` the file; render every preview at density 2.
4. View every PNG. Fix overlaps, clipped text, and misaligned selection outlines before shipping.
5. Commit the `.kt` and its PNGs together, named `lutter-editor-prototype*.{kt,png}`.

## Output Contract

Return: files created or modified; captures rendered and viewed; any deviation from these rules
with its reason. A capture nobody viewed does not count as done.

## References

- `docs/assets/lutter-editor-prototype.kt` — seed-derived token block and desktop shell to mirror.
- `PLAN.md` §14.2 — theme resolution the schemes must match.
- `app/editor/src/commonMain/kotlin/dev/rotalex/lutter/editor/ui/EditorShell.kt` — the real
  compact/medium/expanded arrangements the prototypes depict.
