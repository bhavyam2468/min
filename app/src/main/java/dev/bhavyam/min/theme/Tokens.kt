package dev.bhavyam.min.theme

import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.clock.Tone
import kotlin.random.Random
import org.json.JSONException
import org.json.JSONObject

/**
 * Everything the home editor changes, as a handful of raw values. [Theme.derive] expands the look
 * tokens into colours, radii, spacing and typefaces; the layout tokens place the clock and the apps.
 * Lengths are in em (multiples of [scale], which is in sp).
 */
data class Tokens(
    /** App colour: hue (degrees) and vividness (OKLCH chroma). */
    val hue: Float,
    val chroma: Float,
    /** Home's own colour, behind everything: how light it is (0 black … 1 white), and how much of [hue] is in it (0 grey … 1 as vivid as a screen can show there). */
    val light: Float,
    val sat: Float,
    val radius: Float,
    val padX: Float,
    val padY: Float,
    val font: Int,
    val weight: Float,
    val scale: Float,
    /** [ButtonVariant] index of the apps on home. */
    val appStyle: Int,
    val appSize: Float,
    /** Where a group of home without a spot of its own sits (the first, until it is moved); search lines up with it. */
    val appAnchor: Anchor,
    /** The clock's pieces, lines and looks; no lines hides it. */
    val clock: ClockSpec,
    val clockSize: Float,
    val clockAnchor: Anchor,
    /** Where the clock and the apps sit when the screen is wider than tall; null → as in portrait. */
    val clockAnchorWide: Anchor? = null,
    val appAnchorWide: Anchor? = null,
    /** Home's placement grid, dots across and down. */
    val grid: Grid = Grid.DEFAULT,
    /**
     * Where the editor's sideways glide rests along the wallpaper's row: 0 is no wallpaper (the
     * background colour), then one place per [WallEffect], whose amount the up-and-down glide sets.
     */
    val wallFocus: Int = 0,
    /** How much of every effect the wallpaper wears; they all mix. */
    val wallFx: WallFx = WallFx(),
    /** How bright the picked photo is (0..1): whether text reads light or dark on it. */
    val wallLight: Float = 0f,
    /** Individual size, style, font and box multipliers for Music Mode blocks on home. */
    val nowPlayingSize: Float = 1f,
    val lyricsSize: Float = 1f,
    /** Independent [ButtonVariant] index for NowPlaying (-1: follow [appStyle]). */
    val nowPlayingStyle: Int = -1,
    /** Independent font index for NowPlaying (-1: follow [font]). */
    val nowPlayingFont: Int = -1,
    val nowPlayingWidth: Float = 1f,
    val nowPlayingHeight: Float = 1f,
    /** Independent font index for Lyrics (-1: follow app font). */
    val lyricsFont: Int = -1,
    /** The docked lyrics' background (0: blur · 1: black/white · 2: accent · 3: none). */
    val lyricsStyle: Int = 0,
    /** The colour of lyrics out of the dock, which never have a background. */
    val lyricsTone: Tone = Tone.Text,
    /** Independent weight for Lyrics (-1f: follow app weight). */
    val lyricsWeight: Float = -1f,
    val lyricsWidth: Float = 1f,
    val lyricsHeight: Float = 1f,
) {
    val wallOn get() = wallFocus > 0

    /**
     * This look on a new photo of [c]'s colours: the hue and vividness of its colourful parts (none in black and white), and light
     * or dark text to suit it. With [show] a wall that was off comes on; otherwise an off wall stays
     * off and the look only remembers how bright the photo is.
     */
    fun withPhoto(c: PhotoColours, show: Boolean): Tokens {
        val focus = if (!wallOn && show) 1 else wallFocus
        if (focus == 0) return copy(wallLight = c.light)
        // A photo without colour takes the colour out of the look too, rather than leave the last one's.
        val tinted = if (c.chroma > 0f) copy(hue = c.hue, chroma = c.chroma.coerceIn(WALL_CHROMA_MIN, WALL_CHROMA_MAX)) else copy(chroma = 0f)
        return tinted.copy(wallFocus = focus, wallLight = c.light, light = groundOn(wallFx, c.light), sat = minOf(sat, WALL_SAT_MAX))
    }

    /** The background's real lightness: colour in it lifts a black a little, or there would be nothing to see of it. */
    val ground get() = light + (1f - light) * SAT_LIFT * sat

    /** Whether text on it is light. */
    val isDark get() = ground < DARK_BELOW

    fun clockAt(wide: Boolean) = if (wide) clockAnchorWide ?: clockAnchor else clockAnchor
    fun appsAt(wide: Boolean) = if (wide) appAnchorWide ?: appAnchor else appAnchor

    /** Moves the clock, in the current orientation only. */
    fun placedClock(wide: Boolean, anchor: Anchor) = if (wide) copy(clockAnchorWide = anchor) else copy(clockAnchor = anchor)

    fun toJson(): JSONObject = JSONObject()
        .put("hue", hue.toDouble()).put("chroma", chroma.toDouble())
        .put("light", light.toDouble()).put("sat", sat.toDouble())
        .put("radius", radius.toDouble()).put("padX", padX.toDouble()).put("padY", padY.toDouble())
        .put("font", font).put("weight", weight.toDouble()).put("scale", scale.toDouble())
        .put("appStyle", ButtonVariant.entries[appStyle].id).put("appSize", appSize.toDouble()).put("appAnchor", appAnchor.encode())
        .put("clockSpec", clock.toJson()).put("clockSize", clockSize.toDouble()).put("clockAnchor", clockAnchor.encode())
        .putOpt("clockAnchorWide", clockAnchorWide?.encode()).putOpt("appAnchorWide", appAnchorWide?.encode())
        .put("grid", grid.across).put("gridDown", grid.down)
        .put("wallFocus", wallFocus).put("wallFx", wallFx.toJson()).put("wallLight", wallLight.toDouble())
        .put("nowPlayingSize", nowPlayingSize.toDouble()).put("lyricsSize", lyricsSize.toDouble())
        .put("nowPlayingStyle", if (nowPlayingStyle < 0) -1 else ButtonVariant.entries[nowPlayingStyle].id).put("nowPlayingFont", nowPlayingFont)
        .put("nowPlayingWidth", nowPlayingWidth.toDouble()).put("nowPlayingHeight", nowPlayingHeight.toDouble())
        .put("lyricsFont", lyricsFont).put("lyricsStyle", lyricsStyle).put("lyricsTone", lyricsTone.name).put("lyricsWeight", lyricsWeight.toDouble())
        .put("lyricsWidth", lyricsWidth.toDouble()).put("lyricsHeight", lyricsHeight.toDouble())

    companion object {
        const val RADIUS_MAX = 2.5f
        const val PILL_THRESHOLD = 2.45f
        const val PAD_X_MIN = 0.3f
        const val PAD_X_MAX = 3f
        /** Rows of names, from nearer than touching (below 0) to far apart; past [PAD_Y_FULL] it is the space between them that grows, not they. */
        const val PAD_Y_MIN = -0.35f
        const val PAD_Y_FULL = 1.5f
        const val PAD_Y_MAX = 4f
        const val WEIGHT_MIN = 300f
        const val WEIGHT_MAX = 800f
        const val CHROMA_MAX = 0.3f
        const val SCALE_MIN = 11f
        const val SCALE_MAX = 24f
        const val SIZE_MIN = 0.5f
        const val SIZE_MAX = 6f
        const val WIDTH_MIN = 0.45f
        const val WIDTH_MAX = 1.8f
        const val HEIGHT_MIN = 0.35f
        const val HEIGHT_MAX = 3.6f
        const val LYRICS_STYLE_COUNT = 4

        /** A photo at least this bright gets dark text (a light surface) unless its effects darken it. */
        const val LIGHT_PHOTO = 0.62f
        const val LIGHT_GROUND = 0.93f

        /** Below this lightness a background takes light text: white on teal and cobalt, black on red and yellow. */
        private const val DARK_BELOW = 0.58f
        private const val SAT_LIFT = 0.2f

        /** Over a photo the greys only lean towards its colour. */
        private const val WALL_SAT_MAX = 0.25f

        /** Vividness taken from a wallpaper stays in a range that reads well over it. */
        private const val WALL_CHROMA_MIN = 0.06f
        private const val WALL_CHROMA_MAX = 0.2f

        /** The background that suits a photo of [light] brightness through [fx], for the text on it. */
        fun groundOn(fx: WallFx, light: Float) = if (fx.lightOf(light) >= LIGHT_PHOTO) LIGHT_GROUND else 0f

        /** The background's lightness as it was kept before every lightness could be had: a dark band, then a light one. */
        fun oldLight(surface: Float) = if (surface < 0.5f) surface * 0.6f else 0.77f + surface * 0.19f

        /** Missing or broken keys fall back to [base], so older saved looks keep working. */
        fun fromJson(json: JSONObject, base: Tokens): Tokens {
            fun f(key: String, d: Float) = json.optDouble(key, d.toDouble()).toFloat()
            fun anchorOrNull(key: String) = Anchor.decode(json.optString(key))
            fun anchor(key: String, d: Anchor) = anchorOrNull(key) ?: d
            return Tokens(
                hue = f("hue", base.hue), chroma = f("chroma", base.chroma),
                light = if (json.has(OLD_LIGHT)) oldLight(f(OLD_LIGHT, 0f)) else f("light", base.light),
                sat = if (json.has(OLD_SAT)) oldSat(f(OLD_SAT, 0f), oldLight(f(OLD_LIGHT, 0f)), f("hue", base.hue)) else f("sat", base.sat),
                radius = f("radius", base.radius), padX = f("padX", base.padX), padY = f("padY", base.padY),
                font = json.optInt("font", base.font).coerceIn(0, Fonts.ALL.lastIndex),
                weight = f("weight", base.weight), scale = f("scale", base.scale),
                appStyle = if (json.has("appStyle")) ButtonVariant.placeOf(json.optInt("appStyle")) else base.appStyle,
                appSize = f("appSize", base.appSize), appAnchor = anchor("appAnchor", base.appAnchor),
                // The old typed-format clock ("clock": [...]) is not carried over: it starts from the default.
                clock = ClockSpec.fromJson(json.optJSONObject("clockSpec"), base.clock), clockSize = f("clockSize", base.clockSize),
                clockAnchor = anchor("clockAnchor", base.clockAnchor),
                clockAnchorWide = anchorOrNull("clockAnchorWide"), appAnchorWide = anchorOrNull("appAnchorWide"),
                // Saves from before rows had their own count kept one number: a square grid.
                grid = json.optInt("grid", base.grid.across).let { Grid.of(it, json.optInt("gridDown", it)) } ?: base.grid,
                wallFocus = wallFocusOf(json, base),
                wallFx = wallFxOf(json, base),
                wallLight = f("wallLight", base.wallLight).coerceIn(0f, 1f),
                nowPlayingSize = f("nowPlayingSize", base.nowPlayingSize).coerceIn(SIZE_MIN, SIZE_MAX),
                lyricsSize = f("lyricsSize", base.lyricsSize).coerceIn(SIZE_MIN, SIZE_MAX),
                nowPlayingStyle = json.optInt("nowPlayingStyle", -1).let { if (it < 0) -1 else ButtonVariant.placeOf(it) },
                nowPlayingFont = json.optInt("nowPlayingFont", base.nowPlayingFont).coerceIn(-1, Fonts.ALL.lastIndex),
                nowPlayingWidth = f("nowPlayingWidth", base.nowPlayingWidth).coerceIn(WIDTH_MIN, WIDTH_MAX),
                nowPlayingHeight = f("nowPlayingHeight", base.nowPlayingHeight).coerceIn(HEIGHT_MIN, HEIGHT_MAX),
                lyricsFont = json.optInt("lyricsFont", base.lyricsFont).coerceIn(-1, Fonts.ALL.lastIndex),
                lyricsStyle = json.optInt("lyricsStyle", base.lyricsStyle).coerceIn(0, LYRICS_STYLE_COUNT - 1),
                lyricsTone = Tone.entries.firstOrNull { it.name == json.optString("lyricsTone") } ?: base.lyricsTone,
                lyricsWeight = json.optDouble("lyricsWeight", base.lyricsWeight.toDouble()).toFloat().let { if (it < 0f) -1f else it.coerceIn(WEIGHT_MIN, WEIGHT_MAX) },
                lyricsWidth = f("lyricsWidth", base.lyricsWidth).coerceIn(WIDTH_MIN, WIDTH_MAX),
                lyricsHeight = f("lyricsHeight", base.lyricsHeight).coerceIn(HEIGHT_MIN, HEIGHT_MAX),
            )
        }

        /** Looks saved with one wallpaper effect ("wallEffect") come back as that effect's layers. */
        private fun wallFocusOf(json: JSONObject, base: Tokens): Int = when {
            json.has("wallFocus") -> json.optInt("wallFocus").coerceIn(0, WallEffect.entries.size)
            json.has(OLD_WALL) -> if (json.optString(OLD_WALL) == "Off") 0 else 1
            else -> base.wallFocus
        }

        private fun wallFxOf(json: JSONObject, base: Tokens): WallFx = when {
            json.has("wallFx") -> WallFx.fromJson(json.optJSONObject("wallFx"))
            json.has(OLD_WALL) -> WallFx.fromStyle(json.optString(OLD_WALL), json.optDouble("wallAmount", 0.0).toFloat())
            else -> base.wallFx
        }

        private const val OLD_WALL = "wallEffect"
        private const val OLD_LIGHT = "surface"
        private const val OLD_SAT = "tint"

        /** A background's colour was kept as chroma, the same however much of it could be shown. */
        private fun oldSat(chroma: Float, light: Float, hue: Float) = (chroma / Oklch.most(light.coerceIn(SAT_LIFT, LIGHT_GROUND), hue)).coerceIn(0f, 1f)

        fun parse(raw: String, base: Tokens): Tokens = try {
            fromJson(JSONObject(raw), base)
        } catch (_: JSONException) {
            base
        }

        /** Continuous tokens blend (hue the short way round); discrete ones take [b]'s value. */
        fun lerp(a: Tokens, b: Tokens, t: Float): Tokens {
            fun mix(x: Float, y: Float) = x + (y - x) * t
            val dh = ((b.hue - a.hue) % 360f + 540f) % 360f - 180f
            return b.copy(
                hue = mod(a.hue + dh * t), chroma = mix(a.chroma, b.chroma),
                light = mix(a.light, b.light), sat = mix(a.sat, b.sat),
                radius = mix(a.radius, b.radius), padX = mix(a.padX, b.padX), padY = mix(a.padY, b.padY),
                weight = mix(a.weight, b.weight), scale = mix(a.scale, b.scale),
                appSize = mix(a.appSize, b.appSize), clockSize = mix(a.clockSize, b.clockSize),
                nowPlayingSize = mix(a.nowPlayingSize, b.nowPlayingSize), lyricsSize = mix(a.lyricsSize, b.lyricsSize),
                nowPlayingWidth = mix(a.nowPlayingWidth, b.nowPlayingWidth), nowPlayingHeight = mix(a.nowPlayingHeight, b.nowPlayingHeight),
                lyricsWidth = mix(a.lyricsWidth, b.lyricsWidth), lyricsHeight = mix(a.lyricsHeight, b.lyricsHeight),
                wallFx = WallFx.lerp(a.wallFx, b.wallFx, t),
            )
        }

        /**
         * "Surprise me": everything — colour, type, shape, sizes, the clock's arrangement and where the
         * clock and apps sit (in different rows, so they never crowd each other) — drawn only from
         * ranges that look intentional.
         */
        fun random(current: Tokens, rng: Random = Random.Default): Tokens {
            fun r(a: Float, b: Float) = a + rng.nextFloat() * (b - a)
            val dark = rng.nextFloat() < DARK_ODDS
            val coloured = rng.nextFloat() < COLOURED_ODDS
            val clockRow = rng.nextInt(2)
            val appsRow = if (clockRow == 0) 1 + rng.nextInt(2) else 2
            fun spot(row: Int) = Anchor(rng.nextInt(3) / 2f, row / 2f)
            return current.copy(
                hue = r(0f, 360f).toInt().toFloat(), chroma = r(0.08f, 0.22f),
                light = if (coloured) r(0.25f, 0.8f) else if (dark) r(0f, 0.2f) else r(0.9f, 0.97f), sat = if (coloured) r(0.5f, 0.95f) else r(0f, 0.2f),
                radius = if (rng.nextFloat() < PILL_ODDS) RADIUS_MAX else r(0f, 1.2f),
                padX = r(0.8f, 1.5f), padY = r(0.45f, 0.9f),
                font = rng.nextInt(Fonts.ALL.size), weight = r(380f, 700f).toInt().toFloat(),
                scale = r(14f, 19f),
                appStyle = rng.nextInt(ButtonVariant.entries.size), appSize = r(1f, 1.8f),
                clock = ClockSpec.random(rng).copy(font = if (rng.nextFloat() < OWN_FONT_ODDS) rng.nextInt(Fonts.ALL.size) else -1),
                clockSize = r(0.8f, 1.6f),
                clockAnchor = spot(clockRow), appAnchor = spot(appsRow),
                clockAnchorWide = null, appAnchorWide = null,
            )
        }

        fun mod(h: Float) = ((h % 360f) + 360f) % 360f

        private const val DARK_ODDS = 0.5f
        private const val COLOURED_ODDS = 0.3f
        private const val PILL_ODDS = 0.2f
        private const val OWN_FONT_ODDS = 0.4f
    }
}
