# AGENTS.md

Two kinds of agent work on **min**, a minimal Android launcher (Kotlin, plain framework Views, no
libraries). The **programming agent** writes code. The **testing agent** builds, runs and checks it,
and writes down what happened. They talk to each other through one file, `logs/LATEST.md`.

```
user prompt ──► programming agent ──► push to branch ──► testing agent ──► logs/LATEST.md ─┐
     ▲                                                                                     │
     └────────────────────── programming agent reads the log on its next turn ◄────────────┘
```

---

## The project in one screen

| Path (under `app/src/main/java/dev/bhavyam/min/`) | One job |
|---|---|
| `Globals.kt` | Every UI variable: default design tokens, type ramp, spacing, alphas, motion defaults. The `globals.css` of the app. |
| `MinApp.kt` | Process-wide state (settings, theme, home groups, app index, contacts, search engine). Background executor + main handler. |
| `LauncherActivity.kt` | Puts the layers together (home → search → settings → home editor → popup) and decides what back, home and leaving do. |
| `LauncherUi.kt` | What the visible launcher exposes to the adb command line. |
| `motion/Spring.kt`, `motion/RubberBand.kt` | The one damped spring (closed-form, velocity-preserving) used for **every** animation; rubber-band resistance. |
| `apps/` | App index (`AppIndex`), launch options, usage recency. |
| `music/` | `NowPlaying` (active media session, playback wake fallback, transport), `PlayerBackend` (direct player bridge, e.g. Spotify), `LyricsSource` (timed/plain lyrics contract), `LikeAction` (which of a player's own buttons is its like), `UpNext` (a song coming up). |
| `signals/` | `Signals` (everything going on right now — charging, the torch, a call, a new notification — raised by modules, what matters most first) and `Signal` (one of them: its icon, a word, what a tap does). |
| `names/` | `Names` (names the user gave things: a result, a link, or a file kept in min's storage), `NamesProvider` (finds them by name), `NamedItem`, `KeptFiles` (serves kept files, read-only, by grant). |
| `groups/` | `HomeGroups`: what's on home besides the clock — blocks of search ids (apps, levels, switches, people, files), each at its own grid spot with its own name size and look (`GroupLook`); placing/moving/renaming, first-run seed, the old favorites read into one group. |
| `search/` | `FuzzyMatcher` (the strict matching rules, and where a query matched), `SearchItem` / `ItemAction` (what a result is and does; every action has a glyph; a `Level` or `Checklist` it shows in its row), `Query` (what was typed; whether it reads as writing), `Pins` (what the empty search shows), `Copied` (what was just copied, without reading it), `SearchProvider` + `Hits` (how sources report), `SearchEngine` (top hit, sections, offers), `Usage` + `UsageStore` (what search learns), `AppsProvider`. |
| `settings/` | `SettingTypes` (vocabulary; `Shelf` = a card of the index, `SourcePage` = which page a module's settings join), `SettingsRegistry` (every setting, as data, and the index's shelves), `SettingsStore` (persistence + listeners). |
| `tasks/` | `Tasks` (the to-do list; ticked ones go at the end of the day), `TaskList` (all of it as one result with a checklist), `NewTask` (`task …` typed), `TasksProvider`. |
| `theme/` | Token Studio's model, adapted: `Tokens` (look + layout) → `Theme.derive` (OKLCH colour engine in `Oklch`), fonts, button variants and their colours (`ButtonColours`: never dull; pure and unit-tested), anchors, `ThemeStore` (live + persisted; one look upright, another on its side), `Palette` (the colours an album cover takes over), `DesignFile` (a saved design as one file to share), `Wallpaper` (the photo, kept screen-sized, plus ephemeral override), `WallFx` (its effect layers, which all mix), `WallShaders` (the AGSL for fluted glass and grain), `WallPainter` (draws it in its layers, for home and for baking), `StandIn` (the wallpaper's colours in place of a picture min doesn't have), `WallpaperSync` (follows the phone's wallpaper and syncs min's wallpaper/effects back to the phone's home screen), and `MusicLook` (syncs album art, global home-screen wallpaper, and OKLCH palette in Music Mode). |
| `clock/` | `ClockSpec` (the clock as lines of pieces, and edits on it) and `ClockText` (what each piece and gap reads at a given time); `Sky` (one reading of the weather, and what to say of it; pure and unit-tested) and `Weather` (asks Open-Meteo for the city typed into the weather piece, only while one is on the clock). |
| `icons/` | SVG path parser, the icon set (stroked outlines), and the drawable that paints them; `AppIcons` (every app's icon as one shape to colour, made once and kept) and `IconMask` (finds the drawing inside a colourful icon; pure and unit-tested), `AppPicture` (an app's icon in its own colours, for search); `MorphDrawable` turns one icon into the next, stroke by stroke, by `Morph` (which stroke becomes which; pure and unit-tested). |
| `ui/home/` | Home: `Block` (the clock or a group), `ClockView`, `GroupView` (one group: its name, rows of any search item as names, icons with names or icons alone, live state, levels; the drop gap; its name hint in the editor), `WallpaperView` (the photo behind home, drawn by `theme/WallPainter`), `PhotoFlow` (one photo turning into the next, as when the song changes), `CornerView` (the one icon in home's top corner that says what is going on), `NoteView` (min speaking: one big line over melted home, whose full stop drops between two words and is slid onto one), `IconGrid` (where a group's lone icons stand: columns and spacing from the editor's dots; pure and unit-tested), `MarkView` (one icon in one colour), `CarryLayer` (the card carried from search or home onto a slot, or onto empty home as a new block), `Placement` (fixed anchor grid → positions, no overlaps, fit; pure and unit-tested), `BlockOrder` (which block keeps its spot when two want the same room: the one put down last), `HoldChoice` (what letting go of a held player does, by where the finger slid; pure and unit-tested), `BlockMotion` (move / FLIP / pop / fit), the pull-down and hold-to-edit gestures. |
| `ui/search/` | `SearchLayer` (two-beat open/close: keyboard, then everything else; gestures; two-tap actions), `SearchField` (completion, leading glyph, › sends the query to the AI; wraps, and Enter makes new lines once it reads as writing), `GlyphView` (the icon that says what Enter does), `LevelView` (brightness and volumes: a thick gradient bar dragged in its row), `PasteChip` (what was copied in the last two minutes, as a pill on the empty bar: "Paste link"), `OfferBar` (web/app searches, on the bar; lit when it is what Enter does), `ChecklistView` (a result's checklist: touch a line to tick it), `ResultList` / `ResultRow` (top hit, sections, rows gliding as you type), `WaysView` (a result's ways as tiles; the highlight glides, slide along to choose), `Emblem` (what stands before a result: its picture, or a glyph or initial on a tile). |
| `core/` | `Module` + `ModuleHost` (how features plug in), and what modules share: `Http`, `Launch`, `CopyAction`, `Share` (what holding a result sends), `Thumbnail` (a photo's or a PDF's first page, beside its name), `Viewer` (a file opened in min when it can be — a photo — else in the phone's app for it), `LiveSnapshot` (provider data kept fresh), `RelativeTime`. |
| `modules/` | Search sources, each with its switch on its Settings page (People & chats, On this phone, Answers, The web, AI, Music): `contacts` (people, messengers, call log), `shortcuts` (chats, inside apps), `notifications` (recent chats), `calendar`, `messages`, `photos`, `files`, `systemsettings` (+ quick toggles; battery, storage, Wi-Fi… say how the phone is), `typed` (a phone number, email address, link or colour code typed), `calculator`, `time`, `currency`, `alarms`, `media`, `places`, `answers` (offline WordNet dictionary, Wikipedia, AI), `websearch`, `plugins`. |
| `ui/popup/` | What holding something brings up: `ContextPopup` (everything else dark and out of focus, the held thing sharp), `MenuButtons` (what it offers, as buttons sliding out from behind it, each on its own spring), `ButtonFlow` (where they go; pure and unit-tested), `ItemMenu` (what each thing offers: on/off home, share, name it, app info). |
| `ui/viewer/` | `PhotoViewer`: a photo whole on black; drag away, tap or back closes. |
| `ui/settings/` | Settings overlay built from the registry: an index of pages on three cards (Look, Search, More), each page its own (module settings join their `SourcePage`); a summary only where the title can't say it, a permission only while it is missing; switch, choice, `TextEntry` (a value typed on its row), the Feel pad, provider list (drag to reorder). |
| `ui/studio/` | The home editor, an overlay on the real home: `StudioView` (gestures, lift-and-snap, inside-the-clock editing), `StudioZones` (gesture → token maps), `OutlineView` (outlines, dots, pieces, tray), `ToolPuck` (the one tools handle), `CueView` (the live preview above the finger: colour, corner, gap, the wallpaper's effect and amount), `SideTray` (a strip out of a tool) → `DesignTray` + `theme/SavedDesigns` (saved looks), `PieceTextEditor`, history. |
| `ui/common/` | Small shared views/drawables (press highlight, buttons, icon views, max-width layout, text styling), `Backdrop` (home melts into a glow of its own colours behind search and settings, whose cards are frosted glass, `Theme.glass`) and `ImeDriver` (moves the keyboard on a spring). |
| `ui/LaunchBlur.kt` | Blur-to-focus when the launcher returns, blur-out as an app opens. |
| `ui/WallpaperShot.kt`, `ui/ShotCue.kt` | A picture of the wallpaper without access to files: the screen empties, the user takes a screenshot and picks it. |
| `welcome/`, `ui/welcome/` | The first time min is opened, once: `NameView` (says "min."), `WelcomeView` (the wheel of real, small homes; the chosen one grows into home and its blocks come into focus), `Template` (the homes to start from, design files in `assets/homes`), `Wheel` (where the cards stand and how a throw spins them; pure and unit-tested). |
| `updates/` | `Updates` (asks GitHub once a day for a newer release, downloads it into the system's installer), `Release` (one release, read and compared; pure and unit-tested), `InstallReceiver` (what the installer answers). |
| `about/` | The About & updates page: `VersionRow`, `AuthorCard` (who makes min, read from their GitHub profile by `Author`), the star. |
| `cli/` | adb receiver and the command table. |

Tests live in `app/src/test/java/dev/bhavyam/min/` (JVM unit tests, JUnit 4).

---

## Programming agent

You turn user prompts and the testing agent's log into code.

### Before writing anything
1. Read `logs/LATEST.md` if it exists. Fix every **FAIL** and **BUILD BREAK** it reports before
   starting new work, unless the user says otherwise. If the log shows the testing agent made a
   stop-gap fix, replace it with a proper one (or keep it, and say why).
2. Read the files you are about to touch. Match their style.

### Rules (non-negotiable)
- **Minimalism is the product.** Build what the user asked for, nothing more. No extra settings,
  options, screens or "improvements" to the design.
- **No dead code, no unused imports, no duplicate logic, no magic hacks.** Every class, function,
  constant and import must be used and must be explainable — the user asks why things exist.
- **One job per file.** If a file starts doing two things, split it.
- **No hard-coded UI values in views.** Sizes, colours, alphas, timings come from `Globals` or the
  `Theme`. Component-internal geometry may be a named `private const` with a comment.
- **All motion is `motion/Spring`.** No `ValueAnimator`, `ObjectAnimator`, `ViewPropertyAnimator`,
  `Transition`s or interpolators. Springs take their spec from `settings.spring(motion)`, which
  derives it from the user's Feel — never a per-animation knob.
- **No sliders, anywhere.** Values are edited by touching what they change (the editor), by tapping
  through a few options (`Choice`), or on a purpose-built pad (`Feel`). The one exception, asked for
  by the user: the phone's own levels in search results (brightness, each volume), dragged along
  their row (`LevelView`).
- **Immersive, never form-like.** Everything is done by touching the thing itself — gestures,
  glides, drags — with live feedback under the finger. No dialogs, dropdowns or form rows for
  anything a gesture can do.
- **Editing never moves the design.** Editor overlays float over home; nothing in the editor may
  change the box home lays out in.
- **Every input stays inside good-looking ranges.** Colour is one palette (the tint follows the apps'
  hue), sizes step along ramps, blocks never overlap.
- **Settings are data.** A new setting is one entry in `SettingsRegistry` (and a `Section`/`Group`
  placement). Storage, the settings screen, settings search and adb `get_setting`/`set_setting`
  pick it up with no other change. Only a brand-new *kind* of control needs a new row class.
- **Search goes through `FuzzyMatcher`.** Every source and the settings screen share it. Its rules are in
  its KDoc and pinned by `FuzzyMatcherTest` — change them only on the user's instruction, and update
  the test in the same change.
- **Low allocation on hot paths.** Nothing allocated per keystroke (beyond the result list) or per
  animation frame. Spring callbacks must not allocate.
- **Respect insets everywhere** (system bars, display cutout, IME). Phones, tablets and landscape
  must all look intentional — use `MaxWidthLayout` for text-heavy screens.
- **Phone's wallpaper is min's wallpaper.** Whenever min changes the wallpaper for any feature (user photo, album art, effects), it updates the phone's home-screen wallpaper with effects (`FLAG_SYSTEM`) and the lock-screen wallpaper with the clean, un-effected image (`FLAG_LOCK`) via `WallpaperSync`.
- **No new dependencies** unless the user asks. The fonts in `assets/fonts` are OFL-licensed
  (`assets/fonts/OFL.txt`).
- `logs/` is never committed, and `logs/LATEST.md` is never edited by you: it belongs to the testing agent.

### Extending, the intended way
- **Setting:** add to `SettingsRegistry`. Done.
- **Fallback search provider:** add a `SearchTarget` to `SearchTargets.CATALOG` (it is offered only
  when its intent resolves on the device).
- **Search source:** a module that registers a `SearchProvider` (a `CatalogProvider` if it is a list
  of named things). See `docs/MODULES.md`.
- **adb command:** add a `Command` to the table in `cli/Commands.kt`; `help` lists it automatically.
- **UI variable:** add it to `Globals` in the right object, with its unit in the comment.

### Before you push
- The project must compile (`./gradlew assembleDebug`) and unit tests must pass
  (`./gradlew testDebugUnitTest`). If you can't run Gradle in your environment, at least type-check
  the sources with `kotlinc` against a **public SDK** `android.jar` (API 35) — AOSP jars contain
  hidden APIs that compile but won't link.
- Grep for leftovers: unused imports, unused private members, `TODO`, debug logging.
- Commit with a message that says *what* and *why*. Push to the session branch only.

---

## Testing agent

You take the latest version of the branch, build it, test it, and write an honest log. You do
**not** develop features or redesign anything.

### 1. Start clean
```sh
git fetch origin && git checkout <branch> && git reset --hard origin/<branch>
rm -f logs/*.md logs/*.txt            # delete every log from past turns
mkdir -p logs
```
Then create `logs/LATEST.md` from the template below and keep appending to it as you go — write
down every command you run and its outcome *as you run it*, not afterwards from memory.

### 2. Environment
- JDK 17, Android SDK with `platforms;android-35`, `build-tools;35.0.0`, `platform-tools`.
- `local.properties` with `sdk.dir=…` (never commit it).
- Record versions: `java -version`, `./gradlew --version`, `sdkmanager --list_installed`.

### 3. Build and unit tests
```sh
./gradlew --no-daemon assembleDebug testDebugUnitTest lintDebug 2>&1 | tee logs/build.txt
```
`logs/build.txt` is scratch (not committed); copy the relevant part of any failure into
`LATEST.md`.

### 4. Debug just enough to make it work
If the build breaks you may make the **smallest** change that gets it compiling and running
(a wrong import, a missing resource, a Gradle version). Rules:
- No refactors, no style changes, no "while I'm here" fixes, no new features.
- Every change is listed in the log under **Stop-gap fixes** with file, diff summary and reason.
- If a fix would need a design decision, don't make it: log it as **BUILD BREAK** and stop.

### 5. Run it
On an emulator (API 31 and API 35 if possible; one phone, one tablet or landscape run):
```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk   # "min dev", beside the real min
adb shell am start -n dev.bhavyam.min.dev/dev.bhavyam.min.LauncherActivity
adb shell input keyevent KEYCODE_HOME
```
Drive it with the adb command line (see below) and `adb shell input`, and capture evidence:
`adb exec-out screencap -p > logs/<name>.png`, `adb logcat -d -b crash`, `adb shell dumpsys gfxinfo
dev.bhavyam.min` for jank. Screenshots are scratch — describe what they show in the log.

### 6. What to check (each gets PASS / FAIL / SKIP with a one-line reason)
- Home: black, date + time top-left, live, follows 12/24 h. Long-press clock opens settings.
  A first group of common apps seeded on first run; tap runs a row (an app opens, a switch flips and
  says how it is, a level drags in its row). Hold a search result and drag: search closes, a gap
  opens where it lands (tick per slot), it glides in; on empty home it starts a block of its own at
  the nearest grid point. Hold a home
  row: drag to move, off home removes; as soon as it is held, its buttons slide out from behind it on its own side, the rest dark and blurred (home, share, name it — or rename and remove name once it has one, app info). Customise: tap a group name
  (or the NAME hint) to rename in place, pinch it to size the name alone.
- Pull down opens search in two beats: only the keyboard rises with the finger; once it is up, home
  blurs and the bar and results fade in together, no overshoot; fast flicks too. Closing reverses. The list never scrolls by itself while it opens.
  Push up from the list's end (or on the field), tap empty space, back or home closes.
  With the keyboard put away (back), the results take the whole screen.
  Text in search and settings stays one size whatever home's scale is.
- Categories page horizontally; contacts page hidden without permission.
- Fuzzy rules: `search chastgpt` / `search chtgpt` find ChatGPT; `search cshtgpt` / `search ctgpt`
  don't (install or mock an app labelled ChatGPT, or use another multi-word label).
- Enter runs the top result, which the bar names ("spotify — Open"). The empty query shows what is pinned and, if switched on, what is usually opened that isn't on home. No match: the web offer lights and Enter searches; "nothing" shows only with no offers.
- One list: top hit on a larger card nearest the field with its ways open, then sections (≤3 rows,
  "N more" expands; past the best three kinds only "Files · 24", a tap unfolds it; a message found by what was said is never the top hit); web/YouTube/Maps as icons on the bar; the bar's leading icon shows the top
  hit's action. Completion in the field. As you type, rows glide, not jump. People: first tap shows their ways with the usual one
  picked, second runs it. `whats <chat>` finds chats inside apps. `12*7`, `5 km to mi` answer.
  Message and chat rows show who and when, never what was said. `search <q>` over adb
  prints the same `top:` and sections. Search opens as Settings → Search → Search opens says (empty / last for 5 min / last search).
  Hold a result, *Pin to search*: the empty search shows it (live: a level drags, the tasks tick); *Unpin from search* takes it off.
  `task buy milk` + Enter adds a task, and the bar waits on `task ` for the next, the list in sight; `tasks` / `to do` lists them with boxes; a tap ticks (strikes through), again unticks.
  Hold a result, *Name it*, type a name, Enter: search shows it under that name. Share a PDF or a
  link into min from another app: the bar asks for its name; the PDF shows a thumbnail and opens in
  the phone's PDF app; a named photo shows whole in its row, one tap opens min's photo viewer (drag it
  away), no ways tiles; an audio file opens in the phone's player. A long or multi-line query
  offers Save as note / Save as task (a task per line) / Share / Copy; the bar wraps up to five lines, and once the text reads as writing the keyboard's Enter makes a new line (before that it searches). Holding a file, person or
  link offers Share. An app pinning a shortcut: min takes it and search shows it.
- Result lists fade out at the top edge while scrolled, and at the bottom edge once scrolled away
  from the best match (none at rest).
- Settings: the index has Look (Home, Motion, Music), Search (Search, People & chats, On this phone, Answers, The web) and More (AI: switch, your service, chats; Plugins: offline dictionary, other apps' search); switches, the Opening choice and the Feel pad persist;
  provider drag-reorder persists; permission rows grant, then go (a search still finds them). Music: not connected, Spotify is three numbered steps and Connect; connected, one line and Disconnect.
- AI: › grows a frosted card out of the search bar with the answer; each question makes it taller until it is the screen; back closes it into the bar, search as it was.
- Groups of home each keep their own style, size, padding, corner and typeface (the first group's are the tokens', which search follows); vividness is shared.
- Music Mode's lyrics stay on whatever dot they are dropped on; they dock only when dropped below the dots, on the bottom edge. In the editor a tap on the dock goes through its backgrounds; out of the dock they have none, and a tap goes through their colour (text, grey, accent).
- Customise home (hold home, or Settings → Customisation): home becomes the editor without anything
  moving (dashed outlines, one tools handle). Check every zone: background glide ↕ (lightness, black to white, every colour between)
  + hold then glide (↔ hue, ↕ saturation) + pinch (scale), a single tap does nothing; double-tap the background: the
  photo picker, then the photo behind home with its colours, back in the editor (a few seconds later the
  phone's home-screen wallpaper is the same photo in min's effect; the lock screen is untouched; setting a
  wallpaper outside min makes min show it, even with "no wallpaper" chosen or in Music Mode, where it waits under the cover); with a wallpaper,
  ↔ moves along the layers (no wallpaper, dark, blur, mono, grain, dreamy, tint, glass) and ↕ sets
  that one's amount 0–100 % while the others keep theirs (they mix), a pill above the finger showing both;
  grain is even (no bands), glass is fluted reeds, its amount adds a reed per step (a tick each), blur frosts it (none: glossy), dreamy bleeds its colours (13+ only); slow glides
  step finely, flicks sweep the range and coast, but what steps (layer, typeface, reed) follows the finger one step per
  fixed distance at any speed and never coasts; each glide stays on its first axis; groups glide (vividness ↕, typeface ↔), tap
  (style cycles; on icons their colour: ink, gray, accent, then apps' own icons), double-tap (names → icons and names → icons alone; alone, the sides
  set how many columns and top/bottom the spacing, both by the dots), side/top/bottom/corner drags (padding, spacing down to rows touching, radius → pill), pinch (size); clock tap (typeface, after
  the double-tap window), glide (weight), sides (letter spacing), top/bottom (line spacing),
  corners + pinch (size). Double-tap the clock: pieces outlined, tray beside it; tap a piece (form),
  pinch (size), glide (weight ↕, tone ↔), hold + drag (move / new line / off the clock removes),
  tap a gap (closes it up or opens it again; separators are text pieces), a lone `:` is easy to take
  hold of, drag from the tray (adds; text opens for typing, weather asks for a city; tapping weather goes through its forms, then the city again). Hold the clock or any group ~0.4 s:
  fixed grid dots appear (hollow where the others could not make room), it is drawn to them (how far off follows the Feel pad) with a tick and
  glides into place; the others step aside for it, and are back on their own spots once it moves away; undo puts a group back too. Tools handle: done, undo, redo, designs, grid (3/5/7), surprise, reset,
  settings; it steps aside from blocks. Rotation keeps separate spots. Search follows the apps.
- First open: the name, the wheel (a throw spins it), the chosen home comes into focus; then, once, whether min should be the home app (Settings → Home keeps a line for it while it isn't), and after that the wallpaper, if the home wears effects.
- Corner icon: something that begins (plugged in, flashlight, Do Not Disturb, hotspot, headphones, no internet, the microphone in use, a download, an order under way, an event in 10 min, a loud notification) takes it for a moment with a word beside it, the icons morphing; a tap does what it offers (flashlight and DND off, notification and call open), or says the word again; hold lists everything going on; Settings → Home sets it to everything, Music Mode's button only, or off.
- Turned on its side, home is edited on its own (look, group styles, spots); what is on home stays the same both ways. Saved designs bring their photo back; hold one: Share / Remove; a shared design file sent to min joins the saved ones.
- Songs changing while the screen is off or another app is open change no wallpaper (home or lock); coming home plays the change to the current cover, once.
- Turning Music Mode off, or min being stopped in it, never leaves an album cover as the wallpaper.
- Blur-to-focus on return from an app and on unlock; launcher resets to home after leaving.
- Rotation, tablet width, display cutout, gesture vs 3-button navigation.
- Every adb command, including error cases (unknown command, unknown app, bad value).
- `adb logcat -d -b crash` is empty at the end.

### 7. Log template — `logs/LATEST.md`
```md
# Test run — <date, UTC> — <branch>@<short sha>

## Environment
## Commands run (in order, with outcome)
## Build
## Unit tests
## Stop-gap fixes
## Checks
| Area | Result | Notes |
## Failures (each: steps, expected, actual, logcat/stack trace)
## Performance notes
## For the programming agent (prioritised list)
```

### 8. Finish
Commit any stop-gap fixes (nothing else) to the same branch, message `test: <summary>`, and push.
`logs/` stays on the machine.

---

## adb command line

The launcher accepts commands through an exported receiver protected by `android.permission.DUMP`,
which `adb shell` holds and ordinary apps can't get. Reply text comes back as the broadcast's result
data; result code 0 = ok, 1 = error.

```sh
adb shell am broadcast -a dev.bhavyam.min.CMD -n dev.bhavyam.min/.cli.CliReceiver --es cmd "'help'"
```

For a build from the source ("min dev") the receiver is `dev.bhavyam.min.dev/dev.bhavyam.min.cli.CliReceiver`.

**Quoting:** `adb shell` joins its arguments and hands them to the device's shell, which splits
them again. So a command with spaces needs two layers: double quotes for your shell, single quotes
inside for the device shell — `--es cmd "'add_to_home chat gpt'"`. With only one layer the device
sees `--es cmd add_to_home` followed by a stray `chat gpt`.

| Command | Does |
|---|---|
| `help` | lists commands |
| `status` | launcher / search / settings state, counts |
| `search <query>` | `top: <hit>`, then each section with its rows, ranked like the search screen |
| `open_app <name>` | launches the best match |
| `list_home` | home's groups, each with what's in it, top to bottom |
| `add_to_home <query>` / `remove_from_home <query>` | the best result that can live on home, to the first group / off home (`ok: added X to home`) |
| `export_design` | writes home's design (look, groups, photo) to a file for `adb pull`, and says where |
| `rename_group <number> [name]` | name a group (1 = top); no name clears it |
| `open_settings` / `close_settings` | settings overlay |
| `open_search [query]` / `close_search` | search layer |
| `get_setting [key]` | one or all settings (`status_bar`, `opening`, `search_opens`, …) |
| `set_setting <key> <value>` | `on`/`off` for switches, an option name for choices (`opening soft`), `<pace> <bounce>` (0..1 each) for `feel`, any text for text settings (`ai_model …`) |
