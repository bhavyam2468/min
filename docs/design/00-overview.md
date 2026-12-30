# min: design overview

This folder says how min was meant to work and why. The code has moved on in places; where the two
disagree, the code is right.

## What min is

A launcher the user can reshape into anything, from bare minimal to dense. Every change is made
on the real thing by touching it, and the result can't look broken however hard the user tries.

## Four laws (every doc below applies them)

1. **Edit the thing itself.** No sliders, no forms, no toolbars over the canvas. Values change by
   gestures on the element they belong to, with continuous feedback, and settle on good values
   (detents).
2. **Intent in, coherence out.** The user sets a few meaningful inputs. Everything else is derived
   by rule, and every input range is limited to values that look right.
3. **Editing never moves the design.** What the user sees while editing is exactly what home
   will be afterwards. Editor overlays float above the content and never take up layout space.
4. **Features are removable modules.** The core never names a feature. Deleting a feature's
   folder removes that feature, and the app still builds and runs.

## Documents

| Doc | Covers |
|---|---|
| `01-architecture.md` | The core, modules, contracts, how state is split, the generated module index |
| `02-home-layout.md` | Fixed anchor grid, collisions, fitting, portrait vs landscape |
| `03-editor.md` | Entering and leaving, the one gesture vocabulary, selection levels, value readout, undo |
| `04-clock.md` | The clock as pieces: model, rendering, editing |
| `05-motion-and-settings.md` | Removing every slider: the motion "feel" pad and choice rows |
| `06-search.md` | Search layout follows the apps block |
| `07-guardrails.md` | The rules that keep any combination from looking bad |
| `08-future.md` | Widgets, wallpaper, new search kinds: contracts only, nothing built yet |

## Status (2026-11-25)

Built by the planner directly, on device-verified commits: T5, T6, T7, T8, T9 and T10. They differ
from the docs below in these ways, and the code is the reference for each:
- **Grid.** Anchors are fractions of the safe box, so density can change (3×3, 5×5 or 7×7 from
  the tools handle) without moving anything. A block's edge or centre sits on its dot, chosen by
  which third of the box the dot is in.
- **Chrome.** Instead of zero chrome there is one floating **tools handle**: done, undo, redo, grid,
  surprise, reset, help and settings. It never takes layout space, and it steps aside from blocks.
  Two- and three-finger undo/redo were not built.
- **Entering the editor.** Holding the clock or empty home opens the editor. Settings is in the
  tools handle and the `open_settings` adb command.
- **Colour.** The background glide turns the palette hue (↔) and dark/light (↕). The apps glide
  sets vividness (↕) and tint (↔). Tint is capped at half the vividness, so every hue is
  reachable, but only as one palette.
- **Search.** It reads the apps' anchor, size and style from the tokens directly. The `SearchLook`
  contract arrives with T4.
- **Tooltip and tool buttons.** These take their colours, typeface and radius from the theme.

Still open: **T4** (core and modules) and **T11** (guard-rail tests).

## Milestones (one task file each)

| Task | Delivers | Depends on |
|---|---|---|
| T4 | Core, module system and contracts. No visible change | n/a |
| T5 | Placement engine: fixed grid, no overlaps, fit, per orientation | T4 |
| T6 | Editor without chrome: gestures, readout, undo | T5 |
| T7 | New clock model and renderer | T4 |
| T8 | Clock editing: drill-in, pieces, tray | T6, T7 |
| T9 | No sliders anywhere | T4 |
| T10 | Search follows the apps block | T4 |
| T11 | Guard-rail audit and tests | T5–T10 |
