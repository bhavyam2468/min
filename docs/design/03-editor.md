# 03: The editor: home is the editor

## Removed

The Done bar, the undo/redo/shuffle/reset toolbar, the legend chips, the clock format sheet, and
the dark tooltip with its hard-coded colours. Anything that took layout space or covered home
with controls is gone.

## Enter and leave

- **Enter:** long-press empty home background (420ms, `Globals.Motion.LIFT_DELAY`), or
  Settings → Customisation → "Customise home". Settings closes as it does now.
- **Leave:** back gesture or the home button. Everything is already saved.
- **First time only:** a whisper line, centred in `S` and themed muted, reads
  "Touch anything to change it · back when done". It fades on first touch, and a stored flag
  stops it appearing again.

While editing, each block shows its dashed outline (existing `OutlineView`, themed). There is
nothing else on screen.

## One gesture vocabulary (the same meaning on every target)

| Gesture | Meaning |
|---|---|
| Tap | Next style (cycles a small, curated list) |
| Pinch | Size (steps along a ramp, with detents) |
| Vertical glide | Weight or intensity |
| Horizontal glide | Colour or tone |
| Drag an edge or corner | Shape: padding, spacing, radius (only on targets that have a shape) |
| Hold, then drag | Move: blocks snap to anchors (02), pieces move between positions (04) |
| Double-tap | Go inside: edit the parts of a block (only blocks with parts, e.g. the clock) |
| Two-finger tap | Undo |
| Three-finger tap | Redo |

**Glides are relative and detented.** The value moves with the finger from where it started. A
glide has a 12dp dead zone and then locks to one axis. Where a value has named stops, fire
`SEGMENT_TICK` on each stop (`CLOCK_TICK` below API 34).

### Targets

| Target | Tap | Pinch | Vertical glide | Horizontal glide | Edges |
|---|---|---|---|---|---|
| Background | Global typeface | Global scale | Dark ⇄ light | Background tint hue | n/a |
| Favorites | Button style | App size | Vividness | Hue | Sides: padX · top/bottom: padY · corners: radius → pill |
| Clock (block) | Clock typeface (cycles "same as apps" first, then fonts) | Clock size | Weight (all pieces) | Tone of all pieces | Sides: tracking · top/bottom: leading |
| Clock piece (inside) | Next form | Size step | Weight step | Tone | n/a |

`EditTarget<S>` (core) expresses this table:

```kotlin
interface EditTarget<S> {
    fun bounds(out: RectF)                         // in block coordinates
    val parts: List<EditTarget<S>> get() = emptyList()
    val label: String
    fun value(s: S): String                        // for the readout
    fun tap(s: S): S? = null
    fun pinch(start: S, ratio: Float): S? = null
    fun glide(start: S, dx: Float, dy: Float): S? = null   // dp, axis-locked by the framework
    fun edge(start: S, part: Part, dx: Float, dy: Float): S? = null
    fun hint: String                                // one line, shown once per target kind
}
```

A `null` return means "this gesture does nothing here". The framework then shows nothing and
fires nothing.

## Going inside a block

Double-tap a block that has `parts` to go inside it:
- Every other block fades to 25%.
- That block's outline turns solid, and each part gets a faint outline.
- Gestures now land on parts.

Double-tap again, tap outside the block, or press back to come out. Back pressed at the top
level leaves the editor.

## Readout (the only feedback text)

- Appears when a gesture starts and shows `label · value`, for example `Hour · size 3×`.
- It is a themed pill: `theme.surface` at 92% alpha, `theme.text`, `theme.radiusCard`, at the
  current scale. **No hard-coded colours.**
- It is placed centred in `S`, horizontally, in whichever vertical half of `S` does *not* contain
  the centre of the target being edited. It never moves during a gesture.
- It fades 1100ms after the gesture ends.
- The first time each kind of target is touched, a second muted line shows the target's
  `hint`. A stored set of seen hints prevents repeats.
- Undo and redo show "Undo", "Redo", or "Nothing to undo".

## History

`StudioHistory` keeps snapshots of the `Scene` (01). One gesture is one entry, committed on
release. Undo and redo morph to the snapshot with `THEME` motion.

**Shuffle and Reset** move to Settings → Customisation as two action rows, "Surprise me" and
"Reset look". Both are recorded in history, so undo in the editor can revert them.
