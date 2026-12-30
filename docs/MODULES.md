# Adding a feature to min (in-app module)

1. Create `app/src/main/java/dev/bhavyam/min/modules/<name>/`.
2. In it, write exactly one `object <Name>Module : Module` (`core/Module.kt`). Give it an `id` and an
   `order`; lower comes first, for settings sections (and, among equal matches, search results).
3. In `install(host)`, register what the module adds:
   - `host.searchProvider(...)`: a search source, shown as its own section. `query()` runs on every
     keystroke, so it must be fast: keep data in memory, load it on `host.background`, and call
     `host.refreshSearch()` when it changes. A list of named things is a `CatalogProvider`; slow
     work (files, the web) answers later, the way `modules/files` and `modules/answers` do.
   - `host.settingsSection(page, groups…)`: settings rows (toggles, choices, permissions, or `Custom`
     for your own control). They show on the `SourcePage` you name (People & chats, On this phone,
     Answers, The web, AI, Music), with the modules like yours: a group without a title joins the page's
     first card, one with a title gets its own. A search source's first row is a `Toggle` (key = the module id) that
     switches it on and off; its provider's `isAvailable` respects it. Settings search and adb
     `get_setting` / `set_setting` pick these up automatically.
   - Every `ItemAction` carries a glyph from `icons/Icons.kt`: it marks the action's chip, and the
     search bar wears it when the action is what Enter does.
   - Shared helpers live in `core/` (`Http`, `Launch`, `CopyAction`, `LiveSnapshot`, `RelativeTime`).
   - `host.onAppsChanged` / `host.onPermissionsChanged`: to react to those changes.
4. Import only from the core, never from another module. `ModuleBoundaryTest` fails the build if
   you do.

That's it. The build finds the module on its own (`generateModuleIndex`). Deleting the folder
removes the feature, and nothing else has to change.

Examples: `modules/contacts`, `modules/shortcuts`, `modules/calculator`, `modules/files`,
`modules/answers`, `modules/websearch`, `modules/plugins`.
