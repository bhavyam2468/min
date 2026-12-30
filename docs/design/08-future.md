# 08: Future features (planned, not built)

Nothing here is to be built until a task asks for it. These notes make sure the contracts
in 01 already fit these features.

## Widgets (a block type with many instances)

- Module `widgets/`. `BlockType<WidgetState(appWidgetId, cellsW, cellsH)>`.
- It hosts views with `AppWidgetHost`. Call `startListening` in `onStart` and `stopListening`
  in `onStop`. Bind through `bindAppWidgetIdIfAllowed`, falling back to `ACTION_APPWIDGET_BIND`.
  Honour `configuration_optional` and `reconfigurable`. Free the id with `deleteAppWidgetId` when
  the block is removed or configuration is cancelled.
- **Size.** An edge drag changes cells, with detents. On release only, send
  `updateAppWidgetSize(Bundle, List<SizeF>)` in dp. Never send it per frame.
- **Adding blocks.** While editing, long-press empty background opens an "add" tray, built the
  same way as the clock tray: ghost previews in an overlay. Dragging one onto a free anchor
  creates an instance.
- **Deleting a block.** Hold-drag it off the edge of `S`.

## Wallpaper

- Module `wallpaper/`. It needs a new contract in the core:
  `interface BackgroundSource { val showsWallpaper: Boolean; fun colors(): WallpaperColors? }`.
- When the source is present and enabled, the window shows the wallpaper. The theme's `bg`
  becomes a scrim derived from `WallpaperColors` and its dark-text hints. Contrast floors (07)
  are computed against that scrim.
- A background tap in the editor gains a "follow wallpaper" stop.

## More search kinds

- Each kind is one module with a `SearchProvider`.
- If a row needs a trailing action (for example, call), add an optional `action` to
  `SearchResult` once, in the core, the first time it is needed.
