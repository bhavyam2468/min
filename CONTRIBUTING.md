# Taking part in min

Thank you for looking in here. min is small on purpose, so the best changes are often small too.

## Before you write code

- **A bug:** open an issue with what you did, what happened, your phone and its Android version. Or just fix it.
- **A new feature or a changed design:** open an issue first. min says no to many good ideas to stay calm, and it would be a pity if your work met that no at the end.
- **Something only some people need:** write [a search plugin](docs/PLUGINS.md). It is an app of your own and needs nobody's yes.

## Set up

You need JDK 17 and the Android SDK (platform 35). Android Studio brings both.

```sh
./gradlew installDebug        # installs "min dev" beside your real min
./gradlew testDebugUnitTest   # the unit tests, no phone needed
./gradlew lintDebug           # the code checker
```

You can drive min dev from the command line, which is quick for trying search:

```sh
adb shell am broadcast -a dev.bhavyam.min.CMD -n dev.bhavyam.min.dev/dev.bhavyam.min.cli.CliReceiver --es cmd "'search chat'"
```

`help` lists every command. Mind the two layers of quotes: your shell takes the first, the phone's shell the second.

### Trying the updater

min dev asks your computer for updates instead of GitHub. Put a `latest.json` (shaped like [GitHub's answer](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)) and an APK of min dev with a higher version in a folder, then:

```sh
adb reverse tcp:8765 tcp:8765
python3 -m http.server 8765
```

## Find your way

| Where (under `app/src/main/java/dev/bhavyam/min/`) | What |
|---|---|
| `Globals.kt` | Every size, opacity and timing. Views never hold their own numbers. |
| `modules/` | One folder for each feature. Delete the folder and the feature is gone; nothing else changes. |
| `search/` | How results are matched and ranked. |
| `ui/home/`, `ui/studio/` | Home, and the editor that lies over it. |
| `theme/` | A few tokens in, every colour, corner and font size out. |
| `motion/Spring.kt` | The one spring everything moves on. |

[AGENTS.md](AGENTS.md) has the full map, file by file. [docs/MODULES.md](docs/MODULES.md) shows how to add a feature, and [docs/design/](docs/design/00-overview.md) says why things are the way they are.

## What a good change looks like

- **It does one thing.** Two fixes are two pull requests.
- **You touch the thing itself.** No sliders, dialogs or forms for what a finger can do directly.
- **It moves on a spring** from `settings.spring(…)`, so it follows the user's Feel.
- **No numbers in views.** Sizes and colours come from `Globals` or the `Theme`.
- **Nothing is made per frame or per keystroke.** Old phones should stay smooth.
- **No new libraries** without talking about it first.
- **A new rule has a test.** The parts that decide things are plain Kotlin, so they can be tested without a phone.
- **Every line can be explained.** Use whatever tools you like to write it, but be able to say why each part is there.

Match the style of the code around yours: short comments that say why, not what.

## Pull requests

Say what changed and why, and add a short screen recording if it can be seen or felt. The unit tests and the code checker run by themselves on every pull request and must pass.

By sending a change you agree that it is published under [min's licence](LICENSE), with its [exception](LICENSE-EXCEPTION.md).
