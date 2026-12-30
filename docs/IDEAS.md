# Ideas

Written 24 December 2026. Nothing here is built unless it says so. It is a list to pick from, with enough thought
behind each idea that building it can start from here.

- [App icons](#app-icons)
- [Search](#search)
- [The clock and widgets](#the-clock-and-widgets)
- [Music Mode](#music-mode)
- [How min looks and moves](#how-min-looks-and-moves)

---

## App icons

*Built 29 December 2026: names, both or icons alone, in one colour, on a grid that follows the dots.*

### The idea in one line

An icon is a **piece of a row**, the way the hour is a piece of the clock. It is not a second kind
of home screen.

A group's row today is a name, and sometimes how the thing is now (*On*, *54%*). With icons a row is
a line of pieces: **icon · name · status**. The user decides which pieces a group has. Names only,
icon and name, and icons only are then not three modes to choose from. They are what is left when a
piece is taken out.

### How you'd change it, with gestures min already has

The clock already taught the gesture: **double-tap to go inside**. Do the same on a group:

| In the clock today | Inside a group |
|---|---|
| double-tap: every piece is outlined, a tray waits beside it | the same: icon, name and status are outlined on the first row, the tray holds what is missing |
| drag a piece in or out | drag the icon in, drag the name out: every row of the group follows |
| tap a piece: its next form | tap the icon: tinted → two-tone → its own colours → first letter |
| pinch: its size | pinch the icon: bigger or smaller than the name |
| glide: weight and colour | glide the icon: from min's palette to the app's own colours |

So nothing new has to be learned, and no setting is needed.

**Shape.** No shape setting either. The corner token already runs from square to pill. An icon's
plate takes it, so at the pill end icons are circles, and in between they are the rounded squares
that match the rows and the search bar.

**Layout.** Once the name is dragged out, a list of lone icons looks odd, so the group flows into a
row and then a grid. Dragging the group's side in and out sets how many fit across. Past six rows
the group scrolls inside itself.

### Making every icon look like min

This is the hard part. Apps ship icons that clash with each other. Three looks, from strongest
to loosest:

1. **Tinted** (the default). Android 13 and later let an app ship a one-colour layer
   (`AdaptiveIconDrawable.getMonochrome`). min paints it in the group's ink. The plate follows the
   group's style: *plain* has none, *solid* and *soft* have one, *outline* has a hairline.
2. **Two-tone.** The icon's own light and dark, mapped onto the palette from background to accent.
   This works for every icon, even busy ones, and still looks like one family.
3. **Its own colours**, calmed: vividness is capped by the group's own vividness token, so a neon
   icon doesn't shout on a quiet home.

**When an app has no one-colour layer**, min makes one, and only accepts it if it is good:

1. Take the foreground layer's shape. Accept it if it covers roughly 5–60 % of the icon and leaves
   some space around it.
2. If the foreground fills everything (a photo, a full square), split it into light and dark and
   keep the smaller part as the glyph.
3. If that is speckled, use the first letter of the name in the group's typeface. It always looks
   meant, and it never shows an odd white square.

**Even weight.** Icons drawn at the same box size look uneven, because a thin camera outline seems
smaller than a solid circle. min can measure how much ink each has and scale it a little (at most
±12 %) so a column looks level.

**Icon packs** fit in as a module (`modules/iconpacks`): installed packs announce themselves, and
list which picture belongs to which app. A pack is then a fifth form of the icon piece.

### Keeping it fast

- An icon is drawn **once**, off the main thread, into a mask at its exact size. At the phone's
  density that is about 18 KB for a 48 dp icon, so sixty of them take about 1 MB.
- Because a tinted icon is only a mask, changing colour is changing one paint. Gliding the palette
  stays as smooth as it is now.
- Masks are kept on disk under the app's version, so a restart doesn't redraw them.
- **Names never wait for icons.** Rows appear at once, and an icon fades in if it is late.

### Small things that would make it special

- **Live icons.** The calendar's icon shows today's date and the clock's shows the time, drawn from
  the clock's own pieces.
- **Badges** as a small dot in the accent colour cut into the plate's corner. Notification access
  already tells min enough. A number only appears inside the group editor's tray, for those who want it.
- **Opening** grows out of the icon and closing falls back into it.
- **Dragging the icon in** makes it grow out of the name's first letter.

### Order to build it in

1. The mask store, and the icon as a piece of a row (tinted, with the fallbacks).
2. Going inside a group, with the tray.
3. Icons only: the row, the grid, and scrolling.
4. Two-tone and own colours, then badges and live icons.
5. Icon packs.

---

## Search

Marked **small**, **medium** or **large** by how much code each needs. None needs a library.

### New things to find

- **Weather** (medium). `weather`, `rain tomorrow`, `weather delhi`. Open-Meteo is free and needs no
  key. It would be sent a city or a rough location and nothing else, and only once switched on. The
  same data gives the clock a weather piece (see below).
- **Emoji by name** (small). `:fire` or `emoji party`, and a tap copies it. Android already knows
  every emoji's name, so there is nothing to download.
- **Songs on the phone** (medium). By title, artist or album, playing in the user's own player.
- **What is in the notification shade** (medium). `notifications` lists it, and typing narrows it.
- **Things to do to an app** (small). `uninstall spotify`, `info whatsapp`.
- **Your own words for a place in an app** (small). Any link can already be named. This adds a way to
  name *the screen I'm on* by sharing it into min.

### Better answers

- **Say it in one line** (medium). `text mom running late` opens the chat with the words already
  there. min never sends anything by itself.
- **Quick tools** (small). `flip a coin`, `roll 2d6`, `random 1-100`, `password 16`, `0xff in decimal`.
- **QR codes** (medium). `qr <text or link>` draws the code large in the row, for someone else to scan.
- **Filters by plain words** (medium). `pdf last week`, `photos goa`, `calls yesterday`.
- **A running timer in its row** (small). `timer` shows what is left, counting down.

### More control

- **Order of sources** (medium). Drag the kinds of result into the order they should come in. Today
  the order is fixed, with apps first and min's settings last.
- **One source at a time** (small). `photos:` or `chat:` at the start keeps only that kind.
- **Swipe a result** (medium). One way for its second action, the other to hide it. Both show
  what they will do under the finger before letting go.

### While you type (ideas only, as agreed)

- The letters that matched could settle into place from the bar into the row.
- When the top hit changes, only the words change and the card stays still.
- Deleting could run the last change backwards instead of making a new one.

---

## The clock and widgets

- **Weather as a clock piece.** *Built 29 December 2026.* `24°`, `Rain at 5`,
  `Sunset 5:31`: pieces like any other, with their own forms, sizes and weights.
- **Other pieces the clock could hold**: the next event, the next alarm, battery, steps.
- **More widgets of min's own, all made of pieces.** *You asked to be reminded of this one too.*
  - **Up next**: the next two or three events and the time until each.
  - **Countdown**: days until a date, very large.
  - **Photo**: one photo or an album that changes each day.
  - **Batteries**: the phone and its earbuds and watch, as bars like the levels.
  - **World clock**: the clock's own pieces for another city.
- **A widget language.** The music widget already is *a source, its fields, and pieces to show them*.
  Writing that down would let any app offer a source over the plugin bridge, with min doing all the
  drawing, so nothing foreign ever runs inside min.
- **Stacks.** Drop one card exactly onto another to stack them, then swipe through.

---

## Music Mode

Added 29 December 2026.

### The idea in one line

Music Mode is **home, while a song is on**. It isn't a player app sitting on home. Every idea here either
makes the song more present, or makes it reachable without leaving home.

### One rule for every touch

Most of what feels unclear in it comes from touches that don't agree with each other. One rule fixes
that: **a finger shows what it will do, letting go does it, sliding away takes it back.**

| Touch | Does | State |
|---|---|---|
| hold the left, middle or right, let go | previous, play/pause, next | built |
| slide sideways | scrub | built |
| slide up or down | read the lyrics | built |
| tap a line | go there | built |
| tap the current line | show the name and times | built |
| hold the middle, then slide up | like the song | built |
| hold the left or right, then slide up | what's next (the queue) | built |

The last two grow out of the hold: once the hint fills, one more waits above it, where the player can do
it: a heart over play/pause, a list over previous and next. The finger slides onto it and lets go. Nothing new shows on the
screen until a hold is under way.

### First, what is already built but can't be reached

- **Open the player and share** (small). Both exist in `NowPlayingView`, which home no longer shows. They
  need a place. The view itself can go.
- **Search is already a music remote** (small). Spotify results can play, queue and like. In Music Mode
  the empty search could open on recently played and the user's playlists, so pulling down means
  *pick something else*.

### The lyrics

- **Words that fill as they are sung** (medium). LRCLIB times lines, not words, so min would spread a
  line's time over its letters. It is a guess, and it drifts on long held notes. It should be a soft
  sweep of light, never a hard karaoke edge.
- **Instrumental breaks** (small). A gap of more than about eight seconds shows three dots that breathe and run down,
  so an empty stretch reads as a break and not as something broken.
- **A line to keep** (medium). Hold a line in the full-screen lyrics and it lifts off as a card, on the
  cover's colours in the lyrics' typeface. Drop it to share it, or to set it as the wallpaper.
- **Timing nudge** (small). When a song's lyrics run early or late, two fingers slide them back into step.
  min remembers the offset for that song.
- **No lyrics** (small). The song's title takes their place, set large in the lyrics' typeface, so the dock is never a
  thin empty strip.
- **Another script** (large). A second, quieter line underneath with the romanised words. It needs
  a source for them, which LRCLIB isn't.

### The cover and the wallpaper

- **The cover comes forward** (medium). Pinch out on home and the blurred wallpaper sharpens into the
  whole cover; pinch in and it melts back. It is the effect's own amount, moved by hand.
- **The wallpaper moves with the song** (medium). A very slow drift while it plays, which settles when it is
  paused. Android doesn't let min hear Spotify's sound, so true beat-matching is out. A drift that
  doesn't pretend to follow the beat is more honest than a fake pulse.
- **Skipping has a direction** (small). *Next* brings the new cover in from the right and *previous* from the left.
  Today both dissolve the same way.
- **One palette per album** (small). Songs of one album share a cover, so home should hold still between them and
  only the words change.

### Coming and going

- **It offers itself** (small). When headphones connect, the music button breathes once. A tap enters Music Mode.
  The adaptive setting already enters by itself, for those who want that.
- **It leaves slowly** (small). Adaptive mode leaves 1.5 seconds after a pause, which is short enough to
  flip the whole home during a phone call or a buffering gap. About a minute, or on the next lock, is calmer.
- **Sleep timer** (small). `sleep 30` in search, or *end of this song*. The dock shows a thin line running
  out, and the music fades rather than cuts.

### Listening back

- **What you played** (medium). A quiet list by day, kept on the phone. In search, `that song last night`
  would find it.
- **Songs tied to a place on home** (medium). Pin a playlist as a row of a group. In Music Mode it wears its own
  cover's colour.

### What not to add

- **Shuffle, repeat and volume buttons on the dock.** They turn it back into a player app. Volume has keys,
  and all three can live in search.
- **A fake visualiser.** See the drift above.
- **More than one tap action that seeks.** An accidental jump is the most annoying mistake a player can make.

### Order to build it in

1. Hold, then slide up: like over play/pause, queue over previous and next. *Built 29 December 2026.*
2. The calm fixes: slower leaving, direction when skipping, the title when there are no lyrics, dots
   for breaks.
3. Pinch the cover forward.
4. Words that fill, once the rest feels settled.

---

## How min looks and moves

- **The settings index could show what is set.** *Motion* would say *Deep · Wash*, and *Home* a tiny
  drawing of the home it opens.
- **The unlock wash could start where you unlock.** Android doesn't say where the finger was. The
  editor could let you drop the point once, by hand.
- **One set of haptics.** One tick for a step, one firmer for a commit, one soft for a snap. A quiet /
  normal choice would cover those who want less.
- **The hold menu could lift what it belongs to.** The row stays sharp while the rest of home goes
  softly out of focus.
- **Opening an app** could keep the row's name on screen a moment longer than the rest of home.
- **Landscape and tablets**: search as a column on one side with home still visible beside it.
- **Themes that change with the day**: two designs, one for light hours and one for dark, gliding
  from one to the other at sunset.
