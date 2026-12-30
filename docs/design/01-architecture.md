# 01: Architecture: core and modules

## Goal

Every feature is a folder. Deleting the folder deletes the feature, and the app still compiles
and runs. Adding a feature means adding a folder and nothing else. A pull request for one
feature touches only that feature's folder.

## Layout on disk

```
dev/bhavyam/min/
  core/          the core. It never imports anything from modules/.
  modules/
    clock/       home block: the clock
    favorites/   home block: the favourite apps
    searchapps/  search provider: installed apps
    contacts/    search provider: contacts (+ permission setting, call action)
    websearch/   search provider: fallback targets (+ provider-order setting)
    cli/         adb receiver and commands (the manifest entry stays in app; see below)
  Globals.kt     unchanged role: every default UI value. Module-specific defaults live in the module.
```

The core holds the shell (`LauncherActivity` and its layers), the home surface, the placement
engine, the editor framework, theme, motion, settings store and screen, the search layer, search
engine and `FuzzyMatcher`, icons, `ui/common`, and launch blur. If something has no contract
below, it stays in the core. Don't invent contracts beyond the ones listed here.

## Module index (generated, so nothing lists modules by hand)

- Each module has exactly one `object <Name>Module : Module` in its folder.
- A Gradle task in `app/build.gradle.kts` (`generateModuleIndex`) scans
  `src/main/java/dev/bhavyam/min/modules/*/` for `object (\w+) *: *Module` and writes
  `build/generated/moduleindex/dev/bhavyam/min/core/ModuleIndex.kt`:
  ```kotlin
  package dev.bhavyam.min.core
  internal val MODULES: List<Module> = listOf(dev.bhavyam.min.modules.clock.ClockModule, /* … sorted by id */)
  ```
  The generated folder is added to `sourceSets["main"].java`, and `preBuild` depends on the
  task. The task uses plain Kotlin in the build script, with no plugin and no KSP.
- **Boundary check.** A JVM unit test, `ModuleBoundaryTest`, reads the source tree and fails if:
  - a file in `core/` imports `dev.bhavyam.min.modules.`
  - a file in `modules/a/` imports `dev.bhavyam.min.modules.b.` (for any `b ≠ a`)

  Modules talk to each other only through core contracts.

## Contracts (all in `core/`)

```kotlin
interface Module {
    val id: String                       // stable, lowercase, used as the storage namespace
    fun install(host: Host)
}

interface Host {
    val context: Context
    val theme: ThemeStore
    val settings: SettingsStore
    fun store(moduleId: String): ModuleStore          // namespaced persistence, see below
    fun block(type: BlockType<*>)                     // home blocks
    fun searchProvider(provider: SearchProvider)      // search categories
    fun settings(section: String, items: List<SettingItem>)   // settings rows, grouped under a section title
    fun command(command: Command)                     // adb commands
}
```

`ModuleStore` is a JSON document per module, stored under the prefs key `m.<id>`. It has
`read(): JSONObject` and `write(JSONObject)`. Every reader must tolerate missing keys and
unknown keys. Each store carries `"v": <int>`. A module migrates its own old versions, and
anything it can't parse falls back to that module's defaults.

### Home blocks

```kotlin
interface BlockType<S : Any> {
    val id: String                                    // "clock"
    val default: S
    fun read(json: JSONObject): S                     // tolerant, never throws
    fun write(state: S): JSONObject
    fun lerp(a: S, b: S, t: Float): S = b             // for undo/redo/reset morphs
    fun create(ctx: BlockContext): BlockView<S>
}

interface BlockView<S : Any> {
    val view: View
    fun bind(state: S, theme: Theme)                  // called on every state or theme frame; no allocation
    /** Natural size at fit = 1, within maxW × maxH (px). */
    fun measure(maxW: Int, maxH: Int): Size
    /** The editor's targets on this block. See 03-editor.md. */
    fun target(): EditTarget<S>
    /** Optical side inset (e.g. text-only rows). Placement shifts outer columns by it. */
    val inset: Float get() = 0f
}

class BlockContext(val host: Host, val instance: String, val column: () -> Int)
```

- **Block instances.** Home holds a list of `BlockInstance(id: String, type: String)`. At first
  run that list is `[clock, favorites]`, each instance id equal to its type id. Future types (such
  as widgets) can have several instances, with ids like `widget-3`.
- **Instances of a missing type are skipped.** If a module is deleted, its blocks quietly
  disappear from home, and their saved state stays in prefs untouched.

### What lives where (state split)

| State | Owner | Was |
|---|---|---|
| `Look`: hue, chroma, surface, tint, radius, padX, padY, font, weight, scale | core `Tokens` | `Tokens` |
| Placement: anchor per block instance, per orientation | core `Layout` (see 02) | `Tokens.clockAnchor/appAnchor` |
| Clock lines, size, typeface, … | clock module state | `Tokens.clock/clockSize` |
| App style, size | favorites module state | `Tokens.appStyle/appSize` |

Editor history snapshots a `Scene`: `Tokens + Layout + Map<instance, JSONObject>`. Undo and redo
morph the `Tokens` and each block's state (through `lerp`) with the theme spring.

**Migration (once).** When the old single `tokens` JSON has `appStyle/appSize/appAnchor/
clockSize/clockAnchor`, move them into their new owners. The old `clock` string list is *not*
converted. The clock starts from its new default (see 04).

## Rules for adding things later

- **New home block:** new folder with a `BlockType` and a `Module` that calls `host.block(...)`.
- **New search kind:** new folder with a `SearchProvider` and a `Module` that calls `host.searchProvider(...)`.
- **New setting for a feature:** contribute it from that feature's module with `host.settings(...)`.
  Core-wide settings stay in the core registry.
- Never edit the core to mention a module. If the core needs to know something, it is
  missing a contract. Stop and ask.

## The manifest

The adb receiver class must be declared in `AndroidManifest.xml`. If the `cli` module is deleted,
the manifest entry dangles, so `cli` keeps its receiver class name stable and the manifest line
is the one documented exception. Put a comment beside it saying so.
