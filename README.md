<p align="center"><img src="docs/images/logo.svg" width="112" alt=""></p>

<h1 align="center">min.</h1>

<p align="center">Yet another android homeskin, but not "just" another. The time, your things, and your own look. Everything else is one pull away.</p>

<p align="center">
  <a href="https://github.com/bhavyam2468/min/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/bhavyam2468/min?style=flat-square&amp;labelColor=000&amp;color=333&amp;label=release"></a>
  <a href="https://github.com/bhavyam2468/min#get-it"><img alt="Android 12 or newer" src="https://img.shields.io/badge/Android-12%2B-333?style=flat-square&amp;labelColor=000&amp;color=333&amp;logo=android&amp;logoColor=fff"></a>
  <a href="https://github.com/bhavyam2468/min/actions/workflows/check.yml"><img alt="Check" src="https://img.shields.io/github/actions/workflow/status/bhavyam2468/min/check.yml?branch=main&amp;style=flat-square&amp;labelColor=000&amp;label=check"></a>
  <a href="LICENSE"><img alt="Licence: GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-333?style=flat-square&amp;labelColor=000&amp;color=333"></a>
  <a href="https://github.com/bhavyam2468/min/stargazers"><img alt="Stars" src="https://img.shields.io/github/stars/bhavyam2468/min?style=flat-square&amp;labelColor=000&amp;color=333&amp;label=stars"></a>
</p>

<p align="center"><a href="https://youtu.be/JLni1dL2LF4"><b>Watch the film</b></a> (2:54) · <a href="https://min.thatguy.in"><b>min.thatguy.in</b></a></p>

[![Home screens lying side by side, seen from low down](docs/images/tilted.webp)](https://youtu.be/JLni1dL2LF4)

- **Home is yours.** Hold anything and move it. Tap to change its style, slide through typefaces, pinch to size it. There are no sliders and no forms: you touch the thing itself.
- **Pull down to find anything.** Apps, people, chats, files, settings, sums, words, songs, tasks. One typo is forgiven.
- **Music Mode.** The cover becomes your wallpaper, and the words sing along.
- **Wallpapers** with glass, grain, blur and more, mixed under your finger.
- **Calm, snappy or playful.** One pad sets how everything moves.

![A wall of home screens, no two alike](docs/images/no-two-alike.webp)

No ads, no tracking, no account. What min learns stays on your phone. It goes online only for what you ask of it: definitions, Wikipedia, exchange rates, the weather, lyrics, Spotify, an AI service you add yourself, and its own updates here on GitHub.

## Get it

Android 12 or newer. Download the APK from [Releases](https://github.com/bhavyam2468/min/releases), open it, press home, and choose **min**.

[How to use min](docs/GUIDE.md) shows every gesture.

## Build it

JDK 17 and the Android SDK (platform 35).

```sh
./gradlew installDebug
```

This installs **min dev** beside your real min, so you can work on it without touching the home screen you live in.

## Take part

Bug reports, ideas and code are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) says how the project is put together and what a good change looks like. You can also add to min without changing it: [a search plugin](docs/PLUGINS.md) is an app of your own.

## Licence

[GPL-3.0-or-later](LICENSE), with one [exception](LICENSE-EXCEPTION.md) for the Spotify App Remote library, which is Spotify's own and not free software. The fonts are under the SIL Open Font License ([OFL.txt](app/src/main/assets/fonts/OFL.txt)). Many icons are drawn from [Lucide](https://lucide.dev) (ISC).
