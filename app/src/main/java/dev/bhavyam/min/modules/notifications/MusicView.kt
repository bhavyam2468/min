package dev.bhavyam.min.modules.notifications

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Oklch
import dev.bhavyam.min.theme.PhotoColours
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.widgets.OwnWidgetView
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * The music widget: the song's cover, words, progress and controls, in one of three [Face]s, on a
 * card that takes a little of the cover's colour. Tap a control to use it, drag along the progress to
 * move through the song, tap anywhere else to open the player.
 *
 * Held open ([editing]) it shows every piece in a dashed outline, the ones that are off faint: touch
 * one to turn it on or off, touch the card between them for the next face.
 */
@SuppressLint("ViewConstructor")
internal class MusicView(
    context: Context,
    private val settings: SettingsStore,
    private val source: MusicSource,
    private val onAllow: () -> Unit,
) : View(context), OwnWidgetView {

    override val view: View get() = this

    override var editing = false
        set(value) {
            if (field == value) return
            field = value
            arrange(animate = true)
        }

    private var save: (String) -> Unit = {}
    private var face = Face.Side
    private var on = Piece.ALL

    private var theme: Theme? = null
    private val layout = MusicLayout()

    // each piece: where it glides from and to, and how strongly it is drawn at each end
    private val from = Array(COUNT) { RectF() }
    private val to = Array(COUNT) { RectF() }
    private val strongFrom = FloatArray(COUNT)
    private val strongTo = FloatArray(COUNT)
    private val box = RectF()

    /** 0 the pieces where they were … 1 where they go. */
    private val change = Spring(PRECISION) { invalidate() }

    /** 0 the last song … 1 this one: its cover and words come in, and the card takes its colour. */
    private val turn = Spring(PRECISION) { invalidate() }.also { it.snapTo(1f) }

    /** 0 paused … 1 playing, and how thick the progress is under a finger. */
    private val play = Spring(PRECISION) { invalidate() }
    private val thick = Spring(PRECISION) { invalidate() }

    private var song: MusicSource.Song? = null
    private var cover: Bitmap? = null
    private var lastCover: Bitmap? = null
    private var tint = 0
    private var lastTint = 0
    private var accent = 0

    private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lastPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val crop = Matrix()
    private val fade = Paint()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val previousIcon = IconDrawable(Icons.previous)
    private val playIcon = IconDrawable(Icons.play)
    private val pauseIcon = IconDrawable(Icons.pause)
    private val nextIcon = IconDrawable(Icons.next)

    private var titleText = ""
    private var artistText = ""
    private var appText = ""
    private var lengthText = ""
    private var elapsedText = ""
    private var elapsed = -1L

    private var watching = false
    private var downX = 0f
    private var downY = 0f
    private var tapping = false
    private var seeking = false
    private var seekTo = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val heard: () -> Unit = ::update
    private val tick = Runnable { invalidate() }

    // ---------------------------------------------------------------- what it shows

    override fun bind(state: String, save: (String) -> Unit) {
        this.save = save
        try {
            if (state.isNotEmpty()) {
                val o = JSONObject(state)
                face = Face.entries.firstOrNull { it.name == o.optString(FACE) } ?: Face.Side
                on = Piece.entries.fold(0) { set, p -> if (o.optBoolean(p.key, true)) set or p.bit else set }
            }
        } catch (_: JSONException) {
            // Unreadable: it starts whole.
        }
        update()
    }

    private fun store() {
        val o = JSONObject().put(FACE, face.name)
        for (p in Piece.entries) o.put(p.key, on and p.bit != 0)
        save(o.toString())
    }

    override fun refresh() = source.watch()

    /** It listens only while it can be seen, so a closed page costs nothing. */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible == watching) return
        watching = isVisible
        if (isVisible) source.addListener(heard) else {
            source.removeListener(heard)
            removeCallbacks(tick)
        }
    }

    /** The song, or whether it plays, may have changed. */
    private fun update() {
        val now = source.song
        play.animateTo(if (source.isPlaying) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        val same = now?.title == song?.title && now?.artist == song?.artist
        if (!same || now?.art !== cover) {
            lastCover = cover
            lastPaint.shader = coverPaint.shader
            cover = now?.art
            coverPaint.shader = cover?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            lastTint = tint
            colour()
            turn.snapTo(0f)
            turn.animateTo(1f, settings.spring(SettingsRegistry.THEME_MOTION))
        }
        song = now
        arrange(animate = false)
    }

    override fun applyTheme(theme: Theme) {
        val t = theme.atReadingSize
        this.theme = t
        titlePaint.typeface = t.strong
        smallPaint.typeface = t.regular
        dashes.color = Theme.withAlpha(t.text, Globals.Alpha.OUTLINE)
        dashes.strokeWidth = t.dp(1f)
        val dash = t.dp(DASH_DP)
        dashes.pathEffect = DashPathEffect(floatArrayOf(dash, dash), 0f)
        colour()
        lastTint = tint
        arrange(animate = false)
    }

    /** The card's colour and the progress's: the cover's hue, as deep as min's surfaces are; without one, the theme's own. */
    private fun colour() {
        val t = theme ?: return
        val c = cover?.let(PhotoColours::of)
        if (c == null || c.chroma == 0f) {
            tint = t.surface
            accent = t.primary.color
            return
        }
        tint = Oklch.toArgb(if (t.dark) TINT_DARK else TINT_LIGHT, c.chroma.coerceAtMost(TINT_CHROMA), c.hue)
        accent = Oklch.toArgb(if (t.dark) ACCENT_DARK else ACCENT_LIGHT, c.chroma.coerceAtMost(ACCENT_CHROMA), c.hue)
    }

    // ---------------------------------------------------------------- where the pieces go

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = arrange(animate = false)

    private fun arrange(animate: Boolean) {
        val t = theme ?: return
        if (width == 0 || height == 0) return
        if (animate) for (i in 0 until COUNT) {
            strongFrom[i] = strength(i)
            at(i)
            from[i].set(box)
        }
        smallPaint.textSize = t.em(Globals.Type.DETAIL)
        titlePaint.textSize = t.em(Globals.Type.POPUP)
        words()
        val pad = t.dp(Globals.Space.CARD_PAD_Y)
        if (face == Face.Type && !editing) {
            // The title is as large as fits its line, up to a headline.
            val room = width - 2 * pad
            val natural = titlePaint.measureText(titleText).coerceAtLeast(1f)
            titlePaint.textSize = (titlePaint.textSize * room / natural * SNUG).coerceIn(t.em(Globals.Type.RESULT), minOf(t.em(HEADLINE_EM), height * HEADLINE_SHARE))
        }
        val m = Metrics(
            pad, t.dp(BUTTON_DP), titlePaint.fontSpacing * LINE, smallPaint.fontSpacing * LINE, t.dp(PROGRESS_DP),
            leastCover = t.dp(LEAST_COVER_DP), leastText = t.dp(LEAST_TEXT_DP),
        )
        val shown = if (editing) {
            layout.lay(face, Piece.ALL, width.toFloat(), height.toFloat(), m)
            Piece.ALL
        } else {
            layout.fit(face, if (source.isAllowed) on else Piece.Title.bit or Piece.Artist.bit, width.toFloat(), height.toFloat(), m)
        }
        for (i in 0 until COUNT) {
            to[i].set(layout.left[i], layout.top[i], layout.right[i], layout.bottom[i])
            val bit = 1 shl i
            strongTo[i] = if (shown and bit == 0) 0f else if (editing && on and bit == 0) OFF_ALPHA else 1f
            // A piece coming in appears in its place rather than flying there.
            if (!animate || strongFrom[i] == 0f) from[i].set(to[i])
            if (!animate) strongFrom[i] = strongTo[i]
        }
        contentDescription = "$titleText $artistText"
        if (face == Face.Type) {
            // Beside the controls there may be less room than the whole card: the title shrinks into it before it is cut.
            val share = to[Piece.Title.ordinal].width() / titlePaint.measureText(titleText).coerceAtLeast(1f)
            if (share < 1f) titlePaint.textSize = (titlePaint.textSize * share * SNUG).coerceAtLeast(t.em(Globals.Type.RESULT))
        }
        titleText = cut(titleText, titlePaint, Piece.Title)
        artistText = cut(artistText, smallPaint, Piece.Artist)
        appText = cut(appText, smallPaint, Piece.App)
        fade.shader = LinearGradient(
            0f, height * FADE_FROM, 0f, height.toFloat(), Theme.withAlpha(t.bg, 0f), Theme.withAlpha(t.bg, FADE_ALPHA), Shader.TileMode.CLAMP,
        )
        change.snapTo(if (animate) 0f else 1f)
        if (animate) change.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        invalidate()
    }

    private fun words() {
        val s = song
        titleText = if (!source.isAllowed) MUSIC else s?.title ?: NOTHING
        artistText = if (!source.isAllowed) NOT_ALLOWED else s?.artist.orEmpty()
        appText = if (source.isAllowed) s?.app.orEmpty() else ""
        lengthText = if (s == null || s.length <= 0) "" else DateUtils.formatElapsedTime(s.length / SECOND)
        elapsed = -1L
    }

    private fun cut(text: String, paint: TextPaint, piece: Piece) =
        TextUtils.ellipsize(text, paint, to[piece.ordinal].width().coerceAtLeast(0f), TextUtils.TruncateAt.END).toString()

    private fun strength(i: Int) = (strongFrom[i] + (strongTo[i] - strongFrom[i]) * change.value).coerceIn(0f, 1f)

    /** Piece [i]'s place this frame, in [box]. */
    private fun at(i: Int) {
        val p = change.value
        val a = from[i]
        val b = to[i]
        box.set(a.left + (b.left - a.left) * p, a.top + (b.top - a.top) * p, a.right + (b.right - a.right) * p, a.bottom + (b.bottom - a.bottom) * p)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        val t = theme ?: return
        val s = turn.value.coerceIn(0f, 1f)
        canvas.drawColor(Theme.mix(lastTint, tint, s))
        drawCover(canvas, t, s)
        if (face == Face.Full && !editing && cover != null) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fade)
        drawWords(canvas, titleText, titlePaint, t.text, Piece.Title, s)
        drawWords(canvas, artistText, smallPaint, t.muted, Piece.Artist, s)
        drawWords(canvas, appText, smallPaint, t.muted, Piece.App, s)
        drawProgress(canvas, t)
        val ready = if (source.hasPlayer || editing) 1f else Globals.Alpha.DISABLED
        glyph(canvas, t, Piece.Previous, previousIcon, ready)
        glyph(canvas, t, Piece.Next, nextIcon, ready)
        val p = play.value.coerceIn(0f, 1f)
        glyph(canvas, t, Piece.Play, playIcon, ready * (1f - p))
        glyph(canvas, t, Piece.Play, pauseIcon, ready * p)
        if (editing) drawEdges(canvas, t)

        removeCallbacks(tick)
        val moving = strongTo[Piece.Progress.ordinal] > 0f || strongTo[Piece.Times.ordinal] > 0f
        if (source.isPlaying && moving && !seeking && !editing) postDelayed(tick, TICK_MS)
    }

    private fun drawCover(canvas: Canvas, t: Theme, s: Float) {
        val i = Piece.Cover.ordinal
        val strong = strength(i)
        if (strong <= 0f) return
        at(i)
        val full = face == Face.Full && !editing
        val radius = if (full) 0f else t.radiusInside(t.dp(Globals.Space.CARD_PAD_Y))
        val quiet = if (song != null && !source.hasPlayer) Globals.Alpha.OUTLINE else 1f
        if (cover == null && lastCover == null) {
            fill.color = Theme.withAlpha(t.text, Globals.Alpha.PRESSED * strong)
            canvas.drawRoundRect(box, radius, radius, fill)
            return
        }
        lastCover?.let { if (s < 1f) picture(canvas, it, lastPaint, radius, strong * quiet * (1f - s)) }
        cover?.let { picture(canvas, it, coverPaint, radius, strong * quiet * s) }
    }

    /** [bitmap] cropped to fill [box]. */
    private fun picture(canvas: Canvas, bitmap: Bitmap, paint: Paint, radius: Float, alpha: Float) {
        val scale = max(box.width() / bitmap.width, box.height() / bitmap.height)
        crop.setScale(scale, scale)
        crop.postTranslate(box.centerX() - bitmap.width * scale / 2f, box.centerY() - bitmap.height * scale / 2f)
        paint.shader.setLocalMatrix(crop)
        paint.alpha = (alpha * OPAQUE).toInt()
        canvas.drawRoundRect(box, radius, radius, paint)
    }

    private fun drawWords(canvas: Canvas, text: String, paint: TextPaint, ink: Int, piece: Piece, s: Float) {
        val strong = strength(piece.ordinal)
        if (strong <= 0f) return
        at(piece.ordinal)
        paint.color = Theme.withAlpha(ink, strong * s)
        canvas.drawText(text, box.left, box.centerY() - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    private fun drawProgress(canvas: Canvas, t: Theme) {
        val bar = strength(Piece.Progress.ordinal)
        val times = strength(Piece.Times.ordinal)
        if (bar <= 0f && times <= 0f) return
        val length = song?.length ?: 0L
        val share = if (seeking) seekTo else if (length > 0) (source.position / length.toFloat()).coerceIn(0f, 1f) else 0f
        if (bar > 0f) {
            at(Piece.Progress.ordinal)
            val h = t.dp(BAR_DP + (BAR_HELD_DP - BAR_DP) * thick.value)
            val left = box.left
            val right = box.right
            box.set(left, box.centerY() - h / 2f, right, box.centerY() + h / 2f)
            fill.color = Theme.withAlpha(t.text, Globals.Alpha.PRESSED * 2 * bar)
            canvas.drawRoundRect(box, h / 2f, h / 2f, fill)
            box.right = left + ((right - left) * share).coerceAtLeast(h)
            fill.color = Theme.withAlpha(accent, bar)
            canvas.drawRoundRect(box, h / 2f, h / 2f, fill)
        }
        if (times <= 0f || length <= 0) return
        val second = (share * length).toLong() / SECOND
        if (second != elapsed) { // a new string each second, not each frame
            elapsed = second
            elapsedText = DateUtils.formatElapsedTime(second)
        }
        at(Piece.Times.ordinal)
        val base = box.centerY() - (smallPaint.ascent() + smallPaint.descent()) / 2f
        smallPaint.color = t.muted
        smallPaint.alpha = (Color.alpha(t.muted) * times).toInt()
        canvas.drawText(elapsedText, box.left, base, smallPaint)
        canvas.drawText(lengthText, box.right - smallPaint.measureText(lengthText), base, smallPaint)
    }

    private fun glyph(canvas: Canvas, t: Theme, piece: Piece, icon: IconDrawable, share: Float) {
        val strong = strength(piece.ordinal) * share
        if (strong <= 0f) return
        at(piece.ordinal)
        val half = t.dp(Globals.Space.ICON) / 2f * (SHRINK + (1f - SHRINK) * share)
        icon.setBounds((box.centerX() - half).toInt(), (box.centerY() - half).toInt(), (box.centerX() + half).toInt(), (box.centerY() + half).toInt())
        icon.style(Theme.withAlpha(t.text, strong))
        icon.draw(canvas)
    }

    /** Held open, every piece is outlined, as the clock's are in the editor. */
    private fun drawEdges(canvas: Canvas, t: Theme) {
        val r = t.radiusInside(t.dp(Globals.Space.CARD_PAD_Y))
        for (i in 0 until COUNT) {
            at(i)
            canvas.drawRoundRect(box, minOf(r, box.height() / 2f), minOf(r, box.height() / 2f), dashes)
        }
    }

    // ---------------------------------------------------------------- touching it

    private fun touches(piece: Piece, x: Float, y: Float) = strongTo[piece.ordinal] > 0f && to[piece.ordinal].contains(x, y)

    /** On the progress, or near enough above or below it. */
    private fun onProgress(x: Float, y: Float): Boolean {
        val r = to[Piece.Progress.ordinal]
        val reach = (theme ?: return false).dp(SEEK_REACH_DP)
        return strongTo[Piece.Progress.ordinal] > 0f && x in r.left..r.right && abs(y - r.centerY()) <= reach
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                tapping = true
                val control = touches(Piece.Play, e.x, e.y) || touches(Piece.Next, e.x, e.y) || touches(Piece.Previous, e.x, e.y)
                seeking = !editing && !control && source.hasPlayer && (song?.length ?: 0L) > 0 && onProgress(e.x, e.y)
                if (seeking) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    thick.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                    seek(e.x)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) tapping = false
                if (seeking) seek(e.x)
            }
            MotionEvent.ACTION_UP -> if (seeking) {
                source.seekTo((seekTo * (song?.length ?: 0L)).toLong())
                endSeek()
            } else if (tapping) {
                tap(e.x, e.y)
            }
            MotionEvent.ACTION_CANCEL -> if (seeking) endSeek()
        }
        return true
    }

    private fun seek(x: Float) {
        val r = to[Piece.Progress.ordinal]
        seekTo = ((x - r.left) / r.width()).coerceIn(0f, 1f)
        invalidate()
    }

    private fun endSeek() {
        seeking = false
        thick.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun tap(x: Float, y: Float) {
        if (editing) {
            val piece = Piece.entries.firstOrNull { touches(it, x, y) }
            if (piece != null) on = on xor piece.bit else face = Face.entries[(face.ordinal + 1) % Face.entries.size]
            feel(if (piece == null) Haptic.Step else if (on and piece.bit != 0) Haptic.On else Haptic.Off)
            store()
            arrange(animate = true)
            return
        }
        feel(Haptic.Do)
        when {
            !source.isAllowed -> onAllow()
            touches(Piece.Play, x, y) -> source.playPause()
            touches(Piece.Previous, x, y) -> source.previous()
            touches(Piece.Next, x, y) -> source.next()
            else -> source.open(this)
        }
    }

    private companion object {
        val COUNT = Piece.entries.size
        const val FACE = "face"
        const val NOTHING = "Nothing playing"
        const val MUSIC = "Music"
        const val NOT_ALLOWED = "Tap to let min see what's playing"

        const val PRECISION = 0.001f
        const val OPAQUE = 255
        const val SECOND = 1000L
        const val TICK_MS = 500L

        /** The card and the progress wear the cover's hue: how light (OKLCH) in the dark and in the light, and how vivid at most. */
        const val TINT_DARK = 0.24f
        const val TINT_LIGHT = 0.93f
        const val TINT_CHROMA = 0.045f
        const val ACCENT_DARK = 0.8f
        const val ACCENT_LIGHT = 0.55f
        const val ACCENT_CHROMA = 0.14f

        /** The largest title on the [Face.Type] face: this many em, and this share of the card's height. */
        const val HEADLINE_EM = 2.6f
        const val HEADLINE_SHARE = 0.3f

        /** Text sized to fill a line is made this much smaller, or rounding could cut its end off. */
        const val SNUG = 0.99f

        /** A line's height, in the font's own. */
        const val LINE = 1.05f
        const val BUTTON_DP = 40f
        const val LEAST_COVER_DP = 40f
        const val LEAST_TEXT_DP = 72f

        /** The progress: the room it takes, its bar at rest and under a finger, and how far off it a finger still takes it. */
        const val PROGRESS_DP = 20f
        const val BAR_DP = 3f
        const val BAR_HELD_DP = 9f
        const val SEEK_REACH_DP = 16f

        /** Behind the words of the [Face.Full] face the cover darkens from this far down, to this much. */
        const val FADE_FROM = 0.15f
        const val FADE_ALPHA = 0.88f

        /** A piece that is off, while the widget is held open. */
        const val OFF_ALPHA = 0.28f
        const val DASH_DP = 4f

        /** The play glyph's size as the pause glyph takes over from it. */
        const val SHRINK = 0.6f
    }
}
