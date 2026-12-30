# 04: The clock is pieces, not a format string

## Problems this replaces

- A typed format language whose letters change meaning with case (`m` and `M`).
- A sheet with text fields.
- No way to size hour and minute differently.
- No way to split time over lines while keeping the date on one line.

## Model (clock module state)

```kotlin
enum class Field { Hour, Minute, AmPm, Weekday, Day, Month, Year, Text }
enum class Tone { Muted, Text, Accent }

data class Piece(
    val field: Field,
    val form: Int = 0,          // index into the field's FORMS
    val step: Int = BASE_STEP,  // index into SIZE_RAMP
    val weight: Int = 0,        // offset in 100s from the clock weight, −3..+3
    val tone: Tone = Tone.Text,
    val joiner: Int = 0,        // index into the joiner options for (previous piece → this piece)
    val text: String = "",      // only for Field.Text
)
data class Line(val pieces: List<Piece>)
data class ClockState(
    val lines: List<Line>,      // 0..MAX_LINES (4). Empty = clock hidden.
    val size: Float,            // base em, as clockSize today
    val font: Int,              // −1 = same as apps; else Fonts index
    val weight: Float,          // 300..800
    val tracking: Int,          // index into TRACKING = [−0.04, −0.02, 0, 0.02, 0.05, 0.1] em
    val leading: Int,           // index into LEADING  = [0.85, 0.95, 1.05, 1.2, 1.4]
)
```

**Forms.** Case is part of the form, so it never changes what a field means.

| Field | Forms (in tap order) |
|---|---|
| Hour | `9`, `09` (12/24h follows the system) |
| Minute | `05` |
| AmPm | `pm`, `PM` (renders empty in 24h) |
| Weekday | `Fri`, `Friday`, `FRI`, `FRIDAY`, `fri`, `friday` |
| Day | `2`, `02` |
| Month | `Nov`, `November`, `11`, `NOV`, `NOVEMBER`, `nov`, `november` |
| Year | `2026`, `26`, `’26` |
| Text | the user's text as typed |

`SIZE_RAMP = [0.5, 0.625, 0.75, 0.875, 1, 1.25, 1.5, 2, 2.5, 3, 4, 5, 6, 8]` (× clock size), with
`BASE_STEP = 4` (×1).

**Joiners.** These are the gap glyphs between two pieces on the same line. They are chosen by
the field pair, and the right-hand piece's `joiner` picks among them. The first option is the
default:
- `Hour→Minute`: `:` `.` ` ` (thin space) `` (none)
- `Minute→AmPm`, and any time↔date pair: ` ` (space), `  ` (two spaces), ` · `
- `Weekday→Day`: `, ` ` `
- date↔date: ` ` `/` `-` `.`
- any pair involving Text: ` ` and `` (none)

A joiner renders at the *smaller* neighbour's size, in `Muted` if either neighbour is `Muted`,
otherwise `Text`.

**Default:** one line, `Weekday(Fri) · Day(2) · Month(November) · Hour(9) · Minute`, all at
step 4, `size = 0.875`, `font = −1`, `weight = 400`, `tracking = 2`, `leading = 2`.
This matches today's look, "Tue, 10 November  2:25".

## Rendering (`ClockView`, inside the clock module)

- Pieces on a line share one baseline. Line advance is
  `LEADING[leading] × max(fontSpacing of the line's pieces)`.
- Lines align left, centre or right by `BlockContext.column()`.
- **Text is computed only on minute ticks or state changes.** Layout (piece x offsets, line
  baselines, total size) is cached and recomputed only when text or state changes. `onDraw`
  draws cached strings with pooled `TextPaint`s, one per distinct (size, weight, tone, font).
  Nothing is allocated per frame.
- The size reported to placement is the measured block at `fit` (02). `fit` scales `size`.
- Ticking: keep the existing `ACTION_TIME_TICK`, `TIME_CHANGED` and `TIMEZONE_CHANGED` receiver.
- `ClockFormat`, `ClockPresets` and `ClockEditor` are deleted. Remove them from `Tokens`, from
  shuffle, and from any test that references them.

## Editing (needs 03)

**At block level** the clock row of the target table in 03 applies. In addition, hold-drag moves the
block between anchors.

**Inside the clock** (after a double-tap):

- **Pieces.** Each piece is a target: tap = next form, pinch = size step, vertical glide = weight
  step, horizontal glide = tone. Joiner glyphs are targets too: tap = next joiner.
- **Moving a piece.** Hold (300ms) on a piece to lift it under the finger. A caret marks the
  drop slot:
  - a vertical caret for "between two pieces on this line"
  - a horizontal caret for "a new line here", between lines or above or below all of them
  Release on a slot to drop the piece there. Release more than 48dp outside the clock's outline
  to remove the piece (it shrinks into the tray). Lines left empty disappear. A new line can't be
  created once there are `MAX_LINES`, so no caret is shown for one.
- **The tray.** While inside the clock, every field *not* on the clock appears as a ghost piece,
  plus one `Text` ghost (Text can appear more than once). Ghosts render in real form at step 4,
  `Muted` tone, 50% alpha. They sit in one wrapping row 16dp outside the clock, on the side facing
  the centre of `S`: below if the clock is in row 0 or 1, above if it is in row 2. The tray is an
  overlay and takes no layout space. Drag a ghost into the clock to insert it, using the same slot
  carets.
- **Text pieces.** Inserting a `Text` piece, or double-tapping one, opens inline editing *on the
  clock*. The piece becomes an `EditText` in place, and the keyboard rises. If the keyboard
  would cover the clock, the clock floats above the keyboard for the duration (an overlay copy;
  placement is untouched). Enter or a tap outside commits, and an empty text removes the piece.

## Guard rails specific to the clock

- The largest piece step divided by the smallest is at most 8× (the `SIZE_RAMP` ratio). A pinch
  that would exceed it stops with `REJECT`.
- Effective weight is clamped to the typeface's range.
- Growth that would collide or overflow `S` stops (02).
- All pieces removed means the clock is hidden. The outline stays visible in the editor, so
  the user can double-tap it and drag pieces back from the tray.
