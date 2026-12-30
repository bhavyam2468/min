# 05: No sliders anywhere

`Slider`, `SliderView` and `MotionSetting` sliders are deleted. There are 19 slider settings
today. They become two controls.

## Motion feel (replaces anim_speed and 8 × stiffness/bounce)

The user sets **one feel**: `pace ∈ [0,1]` (calm → snappy) and `bounce ∈ [0,1]` (still → playful).
Every spring is derived from it:

```
role = (baseStiffness, bounceWeight)       // per motion role, in Globals.Motion (today's defaults)
stiffness = baseStiffness · 4^(pace − 0.5)  // 0.5× … 2×, today's look at pace 0.5
damping   = 1 − min(0.6, role.bounceWeight · bounceScale(bounce))
bounceScale(b) = b / 0.5 for b ≤ 0.5, else 1 + (b − 0.5) · 1.2   // today's look at bounce 0.5
```

`bounceWeight` is today's default bounce for that role. Blur has 0 and stays critically damped.

**The control is the feel pad**, a settings row:
- A square card (width = row width, at most 280dp) with one dot at `(pace, bounce)`. Bounce
  grows upward.
- Dragging anywhere on the card moves the dot there.
- The card snaps to a 5 × 5 grid of detents, with a `SEGMENT_TICK` on entering each cell.
- On release, the dot travels from the finger to its detent *using the new spring*. That
  travel is the preview of the feel.
- The four edges carry muted labels: `calm` / `snappy` on x, `still` / `playful` on y.
- Settings row title: "Feel". There is no value text, because the dot is the value.
- adb: `set_setting feel <pace> <bounce>`. `get_setting feel` prints `pace bounce`.

## Opening apps (replaces blur toggle, blur_radius and launch_zoom)

A **choice row**: tap cycles `Off → Soft → Deep`.
- `Off`: no blur, no zoom.
- `Soft`: 18dp blur, 0.03 zoom.
- `Deep`: 36dp blur, 0.06 zoom. This is today's default.

The row's trailing area holds a small rounded preview square. On every tap it plays the open
effect once at the new setting. adb takes `set_setting opening off|soft|deep`.

## New setting kinds (settings/SettingTypes)

- `Choice(key, title, options: List<String>, default)`: tap cycles the options. adb accepts an
  option name.
- `Feel(key, title)`: the pad above. adb accepts two numbers in 0..1.

Settings search, persistence and adb pick these up through the registry, as they do for toggles.

## Settings sections after this change

- **Display:** Status bar, Opening apps
- **Customisation:** Customise home, Surprise me, Reset look
- **Motion:** Feel
- **Search providers:** unchanged (contributed by the `websearch` module)
- **Permissions:** unchanged (Contacts and Calls contributed by the `contacts` module)

Update min's `AGENTS.md`. The rule that springs take their spec from a `MotionSetting` becomes:
"springs take their spec from `settings.spring(role)`, which derives it from Feel".
