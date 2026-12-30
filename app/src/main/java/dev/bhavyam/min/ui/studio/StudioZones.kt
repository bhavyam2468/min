package dev.bhavyam.min.ui.studio

import android.graphics.RectF
import dev.bhavyam.min.clock.ClockSpec
import dev.bhavyam.min.clock.ClockText
import dev.bhavyam.min.clock.Tone
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.ButtonVariant
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.theme.WallEffect
import dev.bhavyam.min.ui.home.Block
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

/** Where on a block a touch landed; [sx] / [sy] say which side (−1 left/top · 1 right/bottom · 0 neither). */
enum class Part(val sx: Int, val sy: Int) {
    Body(0, 0), Left(-1, 0), Right(1, 0), Top(0, -1), Bottom(0, 1),
    TopLeft(-1, -1), TopRight(1, -1), BottomLeft(-1, 1), BottomRight(1, 1);

    val isCorner get() = sx != 0 && sy != 0

    companion object {
        /**
         * The part of [r] at ([x], [y]), or null if the point is further than [outside] from it.
         * Edge bands reach [outside] beyond the edge and up to [inside] in (less on small blocks,
         * so there is always a body to touch).
         */
        fun at(r: RectF, x: Float, y: Float, outside: Float, inside: Float): Part? {
            if (r.isEmpty || x < r.left - outside || x > r.right + outside || y < r.top - outside || y > r.bottom + outside) return null
            val inX = min(inside, r.width() / BODY_SHARE)
            val inY = min(inside, r.height() / BODY_SHARE)
            val sx = if (x < r.left + inX) -1 else if (x > r.right - inX) 1 else 0
            val sy = if (y < r.top + inY) -1 else if (y > r.bottom - inY) 1 else 0
            return entries.first { it.sx == sx && it.sy == sy }
        }

        private const val BODY_SHARE = 4f
    }
}

/** A drag in progress, in dp from where the finger went down, and the touched block's size then (dp). */
class Drag {
    var dx = 0f
    var dy = 0f
    var width = 0f
    var height = 0f

    /** How far a group's held end moves for a padding of 1 more between its rows (dp). */
    var give = 1f
}

/**
 * What a touch is editing: a zone, the block and part it landed on, (while moving) the anchor in
 * reach, and (inside the clock) which piece: its [line] and [index].
 */
data class Hit(
    val zone: Zone, val block: Block? = null, val part: Part = Part.Body, val anchor: Anchor? = null,
    val line: Int = -1, val index: Int = -1,
)

/**
 * The home editor's zones — Token Studio's idea, mapped onto home itself. Where the finger lands
 * decides what it edits: [drag] maps a displacement onto the tokens as they were when the finger
 * went down, [tap] and [pinch] make their own changes.
 */
enum class Zone {
    /**
     * The background: ↔ moves along the wallpaper's row, where the first place is no wallpaper and each
     * other one an effect. ↕ sets how light home's own colour is, black to white, or on the wallpaper how
     * much of the effect it wears; the others stay as they were, so any mix can be made. The text
     * follows light or dark.
     * Held first, it is the colour itself that changes ([Hue]). A tap does nothing (a double tap picks
     * a wallpaper).
     */
    Background {
        override val oneAxis get() = true
        override fun glides(across: Boolean, start: Tokens) =
            !across && WallEffect.at(start.wallFocus) != WallEffect.Glass
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val focus = (start.wallFocus + (g.dx / EFFECT_STEP_DP).roundToInt()).coerceIn(0, WallEffect.entries.size)
            if (focus == 0 && !start.wallOn) return start.copy(light = (start.light - g.dy * LIGHT_PER_DP).coerceIn(0f, 1f))
            val effect = WallEffect.at(start.wallFocus)
            val fx = if (effect == null) start.wallFx else start.wallFx.with(effect, start.wallFx[effect] - g.dy / AMOUNT_SPAN_DP)
            return start.copy(
                wallFocus = focus,
                wallFx = fx,
                light = if (focus == 0) start.light else Tokens.groundOn(fx, start.wallLight),
            )
        }
    },
    /** The background held, then glided: ↔ turns the hue of the whole palette, ↕ sets how much of it is in the background. */
    Hue {
        override val oneAxis get() = true
        override fun glides(across: Boolean, start: Tokens) = true
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start.copy(
            hue = Tokens.mod(start.hue + g.dx * HUE_PER_DP),
            sat = (start.sat - g.dy / AMOUNT_SPAN_DP).coerceIn(0f, 1f),
        )
    },
    /** The background held in Music Mode: album art drives hue, while sideways glide adjusts tint intensity. */
    MusicTint {
        override fun glides(across: Boolean, start: Tokens) = across
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val nextTint = (start.wallFx[WallEffect.Tint] + g.dx / AMOUNT_SPAN_DP).coerceIn(0f, 1f)
            return start.copy(wallFx = start.wallFx.with(WallEffect.Tint, nextTint))
        }
    },
    Scale {
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
        override fun pinch(start: Tokens, ratio: Float, hit: Hit) = start.copy(scale = (start.scale * ratio).coerceIn(Tokens.SCALE_MIN, Tokens.SCALE_MAX))
    },
    /** A group's body: the glide sets vividness (↕) and steps through the typefaces (↔); a tap cycles the button style. */
    AppColor {
        override val oneAxis get() = true
        override fun glides(across: Boolean, start: Tokens) = !across
        override fun tap(t: Tokens, hit: Hit) = t.copy(appStyle = (t.appStyle + 1) % ButtonVariant.entries.size)
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val fonts = Fonts.ALL.size
            return start.copy(
                chroma = (start.chroma - g.dy * Tokens.CHROMA_MAX / CHROMA_SPAN_DP).coerceIn(0f, Tokens.CHROMA_MAX),
                font = ((start.font + (g.dx / FONT_STEP_DP).roundToInt()) % fonts + fonts) % fonts,
            )
        }
    },
    AppSize {
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
        override fun pinch(start: Tokens, ratio: Float, hit: Hit) = start.copy(appSize = size(start.appSize * ratio))
    },
    AppPadX {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(padX = (start.padX + hit.part.sx * g.dx / 2f / start.scale).coerceIn(Tokens.PAD_X_MIN, Tokens.PAD_X_MAX))
    },
    AppPadY {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(padY = (start.padY + hit.part.sy * g.dy / g.give).coerceIn(Tokens.PAD_Y_MIN, Tokens.PAD_Y_MAX))
    },
    /**
     * Icons alone pulled by a side: how many stand to a line. By their top or bottom: how far apart,
     * up to home's own dots. Both are the group's own ([HomeGroup]), so the tokens stay as they are.
     */
    IconColumns {
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    IconSpread {
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    AppRadius {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(radius = (start.radius - outward(g, hit.part) / 2f / start.scale).coerceIn(0f, Tokens.RADIUS_MAX))
    },
    Typeface {
        override fun glides(across: Boolean, start: Tokens) = true
        override fun tap(t: Tokens, hit: Hit) =
            t.copy(clock = t.clock.copy(font = if (t.clock.font + 1 >= Fonts.ALL.size) -1 else t.clock.font + 1))
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start.copy(
            clock = start.clock.copy(weight = (start.clock.weight + (g.dx - g.dy) * WEIGHT_PER_DP).coerceIn(Tokens.WEIGHT_MIN, Tokens.WEIGHT_MAX)),
        )
    },
    ClockDetail {
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val steps = (hit.part.sx * g.dx / LINE_STEP_DP).roundToInt()
            return start.copy(clock = start.clock.copy(tracking = (start.clock.tracking + steps).coerceIn(0, ClockSpec.TRACKING.lastIndex)))
        }
    },
    ClockLines {
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val steps = (hit.part.sy * g.dy / LINE_STEP_DP).roundToInt()
            return start.copy(clock = start.clock.copy(leading = (start.clock.leading + steps).coerceIn(0, ClockSpec.LEADING.lastIndex)))
        }
    },
    ClockSize {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(clockSize = size(start.clockSize * (1f + outward(g, hit.part) / (g.width + g.height).coerceAtLeast(1f))))
        override fun pinch(start: Tokens, ratio: Float, hit: Hit) = start.copy(clockSize = size(start.clockSize * ratio))
    },
    NowPlayingSize {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(nowPlayingSize = size(start.nowPlayingSize * (1f + outward(g, hit.part) / (g.width + g.height).coerceAtLeast(1f))))
        override fun pinch(start: Tokens, ratio: Float, hit: Hit) = start.copy(nowPlayingSize = size(start.nowPlayingSize * ratio))
    },
    NowPlayingStyle {
        override val oneAxis get() = true
        override fun tap(t: Tokens, hit: Hit): Tokens {
            val current = if (t.nowPlayingStyle >= 0) t.nowPlayingStyle else t.appStyle
            return t.copy(nowPlayingStyle = (current + 1) % ButtonVariant.entries.size)
        }
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val fonts = Fonts.ALL.size
            val baseFont = if (start.nowPlayingFont >= 0) start.nowPlayingFont else start.font
            val steps = (g.dx / FONT_STEP_DP).roundToInt()
            return if (steps == 0) start else start.copy(nowPlayingFont = ((baseFont + steps) % fonts + fonts) % fonts)
        }
    },
    NowPlayingWidth {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(nowPlayingWidth = (start.nowPlayingWidth + hit.part.sx * g.dx / WIDTH_SPAN_DP).coerceIn(Tokens.WIDTH_MIN, Tokens.WIDTH_MAX))
    },
    NowPlayingHeight {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(nowPlayingHeight = (start.nowPlayingHeight + hit.part.sy * g.dy / HEIGHT_SPAN_DP).coerceIn(Tokens.HEIGHT_MIN, Tokens.HEIGHT_MAX))
    },
    LyricsSize {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(lyricsSize = size(start.lyricsSize * (1f + outward(g, hit.part) / (g.width + g.height).coerceAtLeast(1f))))
        override fun pinch(start: Tokens, ratio: Float, hit: Hit) = start.copy(lyricsSize = size(start.lyricsSize * ratio))
    },
    /** The docked lyrics: a tap goes through the dock's backgrounds. */
    LyricsStyle {
        override fun tap(t: Tokens, hit: Hit) =
            t.copy(lyricsStyle = when (t.lyricsStyle) { 1 -> 0; 0 -> 2; 2 -> 3; else -> 1 })
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    /** Lyrics out of the dock have no background: a tap goes through their colours, white, grey, accent (dark on a light home). */
    LyricsTone {
        override fun tap(t: Tokens, hit: Hit) = t.copy(lyricsTone = when (t.lyricsTone) {
            Tone.Text -> Tone.Muted
            Tone.Muted -> Tone.Accent
            Tone.Accent -> Tone.Text
        })
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    LyricsWidth {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(lyricsWidth = (start.lyricsWidth + hit.part.sx * g.dx / WIDTH_SPAN_DP).coerceIn(Tokens.WIDTH_MIN, Tokens.WIDTH_MAX))
    },
    LyricsHeight {
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(lyricsHeight = (start.lyricsHeight + hit.part.sy * g.dy / HEIGHT_SPAN_DP).coerceIn(Tokens.HEIGHT_MIN, Tokens.HEIGHT_MAX))
    },
    Piece {
        override val oneAxis get() = true
        override fun tap(t: Tokens, hit: Hit): Tokens? {
            val p = t.clock.lines.getOrNull(hit.line)?.getOrNull(hit.index) ?: return null
            val forms = ClockText.forms(p.field)
            if (forms < 2) return null
            return t.copy(clock = t.clock.update(hit.line, hit.index) { it.copy(form = (it.form + 1) % forms) })
        }
        override fun pinch(start: Tokens, ratio: Float, hit: Hit): Tokens? {
            val p = start.clock.lines.getOrNull(hit.line)?.getOrNull(hit.index) ?: return null
            val steps = (ln(ratio) / ln(PINCH_STEP_RATIO)).roundToInt()
            val step = (p.step + steps).coerceIn(0, ClockSpec.SIZE_RAMP.lastIndex)
            val next = start.clock.update(hit.line, hit.index) { it.copy(step = step) }
            // the biggest piece stays within MAX_RATIO of the smallest
            val lo = next.pieces.minOf { ClockSpec.SIZE_RAMP[it.step] }
            val hi = next.pieces.maxOf { ClockSpec.SIZE_RAMP[it.step] }
            return if (hi / lo > ClockSpec.MAX_RATIO) null else start.copy(clock = next)
        }
        override fun drag(g: Drag, start: Tokens, hit: Hit): Tokens {
            val p = start.clock.lines.getOrNull(hit.line)?.getOrNull(hit.index) ?: return start
            val weight = (p.weight + (-g.dy / STEP_DP).roundToInt()).coerceIn(-ClockSpec.WEIGHT_STEPS, ClockSpec.WEIGHT_STEPS)
            val tone = Tone.entries[(p.tone.ordinal + (g.dx / STEP_DP).roundToInt()).coerceIn(0, Tone.entries.lastIndex)]
            return start.copy(clock = start.clock.update(hit.line, hit.index) { it.copy(weight = weight, tone = tone) })
        }
    },
    /** The space before a piece: a tap closes it up ("2:25") or opens it again. */
    Gap {
        override fun tap(t: Tokens, hit: Hit): Tokens? {
            if (t.clock.lines.getOrNull(hit.line)?.getOrNull(hit.index) == null || hit.index == 0) return null
            return t.copy(clock = t.clock.update(hit.line, hit.index) { it.copy(tight = !it.tight) })
        }
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    Move {
        override fun drag(g: Drag, start: Tokens, hit: Hit) = start
    },
    /** While the grid's dots show, anywhere on home: the glide adds or takes away dots, across (↔) or down (↕). */
    Grid {
        override val oneAxis get() = true
        override fun drag(g: Drag, start: Tokens, hit: Hit) =
            start.copy(grid = start.grid.stepped((g.dx / STEP_DP).roundToInt(), (g.dy / STEP_DP).roundToInt()))
    };

    abstract fun drag(g: Drag, start: Tokens, hit: Hit): Tokens

    /** Its glide's two directions change two different things, so a glide keeps to the one it starts along. */
    open val oneAxis get() = false

    /**
     * Whether its glide [across] (else along) sets a value rather than pulling an edge or stepping:
     * then it goes by speed (slow is fine, fast sweeps the whole range) and keeps going a little after
     * the finger lets go. What steps (an effect, a reed, a typeface) follows the finger as it moves.
     */
    open fun glides(across: Boolean, start: Tokens) = false

    /** A tap's discrete change, or null when tapping does nothing here. */
    open fun tap(t: Tokens, hit: Hit): Tokens? = null

    /** Two fingers spreading by [ratio] since they landed, or null when pinching does nothing here. */
    open fun pinch(start: Tokens, ratio: Float, hit: Hit): Tokens? = null

    companion object {
        /** What two fingers resize: the clock, Music Mode widgets, the groups' rows, or (on the background) everything. */
        fun pinchOf(block: Block?) = when {
            block == null -> Scale
            block.isClock -> ClockSize
            block.isNowPlaying -> NowPlayingSize
            block.isLyrics -> LyricsSize
            else -> AppSize
        }

        /** The zone for a touch on [part] of [block] (or on the background, when [block] is null); [icons]: it is a group of icons alone; [docked]: it is the lyrics, in the dock. */
        fun of(block: Block?, part: Part, icons: Boolean = false, docked: Boolean = false) = when {
            block == null -> Background
            block.isClock -> when {
                part == Part.Body -> Typeface
                part.isCorner -> ClockSize
                part.sx != 0 -> ClockDetail
                else -> ClockLines
            }
            block.isNowPlaying -> when {
                part == Part.Body -> NowPlayingStyle
                part.isCorner -> NowPlayingSize
                part.sx != 0 -> NowPlayingWidth
                else -> NowPlayingHeight
            }
            block.isLyrics -> when {
                part == Part.Body -> if (docked) LyricsStyle else LyricsTone
                part.isCorner -> LyricsSize
                part.sx != 0 -> LyricsWidth
                else -> LyricsHeight
            }
            else -> when {
                part == Part.Body -> AppColor
                part.isCorner -> AppRadius
                part.sx != 0 -> if (icons) IconColumns else AppPadX
                else -> if (icons) IconSpread else AppPadY
            }
        }

        // Token Studio's pointer gains, per dp of finger travel.
        private const val WEIGHT_PER_DP = 1.6f
        private const val HUE_PER_DP = 0.5f
        private const val CHROMA_SPAN_DP = 260f
        private const val LIGHT_PER_DP = 0.0028f
        /** Finger travel per wallpaper effect, and for its amount from none to full. */
        private const val EFFECT_STEP_DP = 64f
        private const val AMOUNT_SPAN_DP = 280f

        /** Finger travel per step of anything stepped (spacing, piece weight, tone). */
        private const val STEP_DP = 36f

        /** Finger travel per step of the clock's letter or line spacing: they are many and small. */
        private const val LINE_STEP_DP = 14f

        /** Finger travel per unit of independent Music Mode widget width / height resize. */
        private const val WIDTH_SPAN_DP = 180f
        private const val HEIGHT_SPAN_DP = 140f
        /** Finger travel per typeface: wider than [STEP_DP], so each face can be read before the next. */
        private const val FONT_STEP_DP = 56f

        /** Spread per size step when pinching a clock piece. */
        private const val PINCH_STEP_RATIO = 1.18f

        /** How far a drag moves away from the block's centre, through the touched side or corner. */
        private fun outward(g: Drag, part: Part) = part.sx * g.dx + part.sy * g.dy

        private fun size(v: Float) = v.coerceIn(Tokens.SIZE_MIN, Tokens.SIZE_MAX)
    }
}
