# 07: Guard rails: no combination can look broken

Inputs are free, and outputs are constrained. Enforce each rule where values are *derived*.
Where a rule needs a stop during a gesture, the gesture stops at the limit with `REJECT`, rather
than the input being silently clamped.

| Area | Rule | Where it is enforced |
|---|---|---|
| Colour | `text` on `bg` ≥ 7:1, `muted` on `bg` ≥ 4.5:1, `primary.ink` on `bg` ≥ 3:1, `primary.on` on `primary.color` ≥ 4.5:1. If a derived colour misses its floor, move its OKLCH lightness away from `bg` until it passes. | `Theme.derive` + `ContrastTest` sweeping hue 0..360 step 15 × chroma {0, .1, .2, .3} × surface {0, .25, .49, .51, .75, 1} × tint {0, max} |
| Space | Blocks never overlap and always sit inside `S`. | `Placement.resolve` + `PlacementTest` |
| Size | Every size is a ramp step or bounded continuous range. The clock's piece ratio is ≤ 8×. Growth that collides stops. | targets (03, 04) |
| Type | At most two typefaces on screen (global + clock override). Weight is clamped to the face. | `Theme`, clock module |
| Motion | Every spring is derived from Feel. Damping is ≥ 0.4. | `SettingsStore.spring` |
| Undo | Every change is undoable, including Surprise me and Reset look. | `StudioHistory` |
| Data | Unreadable state falls back to defaults per module, never crashes. | every `read()` |

**Surprise me** samples only inside these rails. It picks pace and bounce from their middle 60%,
and the clock state from four curated arrangements defined in the clock module (single line,
stacked time, big hour + small date, date above time).
