# 02: Home layout: a fixed grid, no overlaps, fit

## Problems this replaces

- The snap dots were computed from block sizes, so they drifted and bunched up when the clock was big.
- The editor's bars shrank the layout box, so things moved when you pressed Done.
- Top and bottom blocks could overlap, and landscape overlapped badly.

## Safe box

`S` is the window minus the system-bar and cutout insets, minus the edge margins already in
`Globals` (24dp left, top and right; 40dp bottom). **Nothing else changes `S`**: not the editor,
the keyboard, or overlays. `HomeView.setEditRoom` and everything feeding it are deleted.

## Anchors: nine fixed points

Columns `c ∈ {0,1,2}` sit at `x = S.left, S.centerX, S.right`. Rows `r ∈ {0,1,2}` sit at
`y = S.top, S.centerY, S.bottom`. A block anchored at `(c, r)` with size `w × h` is placed with
the *matching point of the block* on the anchor:

```
left = ax − w · c/2  (− inset if c = 0, + inset if c = 2)
top  = ay − h · r/2
```

The dots never move, so dragging a block always travels toward a fixed point.

## Resolving overlaps (pure function, unit-tested)

`Placement.resolve(S, blocks: List<Req>, gap) → List<Placed>`

- `Req = (instance, anchor, natural size, inset)`. Blocks resolve in list order (home's instance order).
- `Placed = (instance, rect, fit)`.

For each block `b`, in order:
1. Place `b` at its anchor with `fit = 1`.
2. If its rect, grown by `gap` (28dp, `Globals.Space.CLOCK_GAP`), intersects any already-placed
   rect, **push** it vertically just far enough to clear:
   - row 0 pushes down
   - row 2 pushes up
   - row 1 pushes away from the centre of the rect it hits
   Clamp to `S`.
3. If it still intersects, or the clamp cut it off, find the largest `fit ∈ [MIN_FIT = 0.5, 1]`
   (by bisection, 8 steps) for which steps 1–2 give a clear rect. The block is measured at
   `fit × natural`.
4. If nothing is clear even at `MIN_FIT`, place it at `MIN_FIT` where steps 1–2 leave it. The
   editor never lets the user create this state (below). It can only come from rotation or a
   change of system font size.

Blocks are always fully inside `S`, and a block larger than `S` is fitted down.

## Portrait and landscape

`Layout` stores anchors separately for `portrait` and `landscape`, keyed by
`width > height` of the window. If landscape has no saved anchors, it uses a copy of portrait's.
Editing in an orientation saves only that orientation.

## Editor rules that keep this true (see 03)

- **Moving.** On lift, compute the resolved rect for the dragged block at each of the 9 anchors,
  with the other blocks fixed. An anchor is **free** if `resolve` places the block there at
  `fit = 1` with no push. Free dots are drawn solid. Blocked dots are drawn hollow at 40% alpha,
  and the magnet ignores them. Releasing nearest to a blocked dot returns the block to where it
  started, with a reject haptic.
- **Growing** (pinch or an edge drag that increases size): if the new size would need push or fit,
  clamp to the last clear value. Fire `HapticFeedbackConstants.REJECT` once per gesture and show
  "max" in the readout.
- Snap feedback is unchanged: a haptic tick on entering a dot's magnet, and a spring glide on drop.

## Alignment inside a block

A block learns its anchor column through `BlockContext.column()`. Content inside aligns
left, centre or right to match. This is how the clock behaves today, and it now applies to every block.
