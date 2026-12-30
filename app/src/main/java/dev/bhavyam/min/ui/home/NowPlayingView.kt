package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.music.PlayerBackend
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.ButtonVariant
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.popup.MenuOption
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Music Mode's Now Playing block on home: editorial typography (title + artist), a tactile progress
 * bar dragged directly to seek (with overscroll rubber-band and strength-scaled step ticks), and
 * stroked Lucide transport controls (Prev · Play/Pause · Next · Heart).
 *
 * Play/pause flips optimistically on tap so playback feels instantaneous even during wakeup.
 * Horizontal swipe across the card skips next/previous with rubber-band resistance; long-press
 * opens min's context menu (Like, Add to queue, Open in Spotify, Share).
 */
@SuppressLint("ViewConstructor")
class NowPlayingView(
    context: Context,
    private val settings: SettingsStore,
    private val nowPlaying: NowPlaying,
    private val playerProvider: () -> PlayerBackend?,
    private val onMenu: (List<MenuOption>, View) -> Unit,
    private val onOpenPlayer: (View) -> Unit,
    private val onShare: (String, View) -> Unit,
    private val onAllow: () -> Unit,
    private val onPlayingVisual: (Boolean) -> Unit,
) : View(context), Themed {

    /** Which side content aligns to: the anchor column (0 left · 1 centre · 2 right). */
    var column = 0
        set(value) {
            if (field == value) return
            field = value
            layoutGeometry()
            invalidate()
        }

    /** True while the card wears a frosted surface (non-plain/ghost appStyle); false for pure editorial ink. */
    var inset = 0f
        private set

    private var theme: Theme? = null
    private var song: NowPlaying.Song? = null
    private var watching = false

    /** Optimistic play/pause override cleared once [nowPlaying] settles or after timeout. */
    private var optimisticPlaying: Boolean? = null
    private val clearOptimistic = Runnable {
        optimisticPlaying = null
        syncPlayVisual()
    }

    /** Whether the current track is liked (optimistic toggle, reconciled by backend callback). */
    private var liked = false
    private var likedTrackKey = ""

    private val effectivePlaying get() = optimisticPlaying ?: nowPlaying.isPlaying

    // Springs — zero allocations in callbacks
    private val playMorph = Spring(PRECISION) { invalidate() }
    private val trackTurn = Spring(PRECISION) { invalidate() }.also { it.snapTo(1f) }
    private val swipeSpring = Spring(SWIPE_PRECISION) { invalidate() }
    private val barThick = Spring(PRECISION) { invalidate() }
    private val barOverscroll = Spring(SWIPE_PRECISION) { invalidate() }
    private val heartPop = Spring(PRECISION) { invalidate() }.also { it.snapTo(1f) }
    private val controlSink = Array(CONTROL_COUNT) {
        Spring(PRECISION) { invalidate() }.also { it.snapTo(1f) }
    }

    // Reusable paints & geometry — zero per-frame allocation
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val timePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heartFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val prevIcon = IconDrawable(Icons.previous)
    private val playIcon = IconDrawable(Icons.play)
    private val pauseIcon = IconDrawable(Icons.pause)
    private val nextIcon = IconDrawable(Icons.next)
    private val heartIcon = IconDrawable(Icons.heart)

    private val cardRect = RectF()
    private val barRect = RectF()
    private val fillRect = RectF()
    private val barTouchRect = RectF()
    private val controlRects = Array(CONTROL_COUNT) { RectF() }

    private var padX = 0f
    private var padY = 0f
    private var titleBaseline = 0f
    private var artistBaseline = 0f
    private var timeBaseline = 0f
    private var textLeft = 0f
    private var textWidth = 0f
    private var totalHeight = 0f
    private var cardRadius = 0f
    private var swipeDir = 1f

    private var titleDrawn = ""
    private var artistDrawn = ""
    private var durationText = ""
    private var elapsedText = ""
    private var lastSecond = -1L

    // Touch state
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingThreshold = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density
    private val swipeCommit = Globals.Motion.MUSIC_SWIPE_COMMIT * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var mode = TouchMode.NONE
    private var pressedControl = -1
    private var seekFraction = 0f
    private var lastSeekStep = -1
    private var hitEnd = 0
    private var swipeArmed = false
    private var velocity: VelocityTracker? = null

    private enum class TouchMode { NONE, TAP, SEEK, SWIPE }

    private val holdRunnable = Runnable {
        if (mode == TouchMode.TAP) {
            mode = TouchMode.NONE
            releaseControlPress()
            feel(Haptic.Lift)
            openMenu()
        }
    }

    private val tick = Runnable { invalidate() }
    private val onSongChanged: () -> Unit = ::syncSong

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible == watching) return
        watching = isVisible
        if (isVisible) {
            nowPlaying.addListener(onSongChanged)
            syncSong()
        } else {
            nowPlaying.removeListener(onSongChanged)
            removeCallbacks(tick)
            removeCallbacks(clearOptimistic)
            removeCallbacks(holdRunnable)
        }
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        val tk = theme.tokens
        val s = tk.nowPlayingSize
        val hs = tk.nowPlayingHeight
        val ownStyle = ownStyleOf(theme)
        val hasShape = ownStyle.hasShape
        val ownFont = if (tk.nowPlayingFont >= 0) tk.nowPlayingFont else tk.font
        padX = if (hasShape) theme.dp(Globals.Space.CARD_PAD) * s else 0f
        padY = if (hasShape) theme.dp(Globals.Space.CARD_PAD_Y) * s * hs else 0f
        inset = if (hasShape) 0f else theme.dp(EDITORIAL_INSET_DP)
        cardRadius = theme.radiusSurface

        cardPaint.color = Theme.withAlpha(theme.surface, Globals.Alpha.GLASS)
        cardBorderPaint.color = Theme.withAlpha(theme.border, Globals.Alpha.OUTLINE)
        cardBorderPaint.strokeWidth = theme.dp(1f)

        titlePaint.typeface = theme.fonts.typeface(ownFont, (tk.weight + 150f).toInt().coerceIn(300, 800))
        titlePaint.textSize = theme.em(Globals.Type.NOW_TITLE) * s
        artistPaint.typeface = theme.fonts.typeface(ownFont, tk.weight.toInt().coerceIn(300, 800))
        artistPaint.textSize = theme.em(Globals.Type.NOW_ARTIST) * s
        timePaint.typeface = theme.fonts.typeface(ownFont, tk.weight.toInt().coerceIn(300, 800))
        timePaint.textSize = theme.em(Globals.Type.NOW_TIME) * s

        trackPaint.color = Theme.withAlpha(theme.text, Globals.Alpha.PRESSED * 2f)
        heartFillPaint.color = theme.primary.color

        layoutGeometry()
        shadeProgress()
        requestLayout()
        invalidate()
    }

    private fun syncSong() {
        val next = nowPlaying.song
        val sameTrack = next?.title == song?.title && next?.artist == song?.artist
        if (!sameTrack) {
            song = next
            val key = "${next?.title.orEmpty()}|${next?.artist.orEmpty()}"
            if (key != likedTrackKey) {
                likedTrackKey = key
                liked = false
            }
            optimisticPlaying = null
            removeCallbacks(clearOptimistic)
            trackTurn.snapTo(0f)
            trackTurn.animateTo(1f, settings.spring(SettingsRegistry.THEME_MOTION))
            lastSecond = -1L
            durationText = if (next == null || next.length <= 0L) "" else DateUtils.formatElapsedTime(next.length / SECOND_MS)
            ellipsizeTexts()
        } else {
            song = next
            if (optimisticPlaying != null && nowPlaying.isPlaying == optimisticPlaying) {
                optimisticPlaying = null
                removeCallbacks(clearOptimistic)
            }
        }
        syncPlayVisual()
        contentDescription = if (song == null) NOTHING_PLAYING else "${song!!.title} ${song!!.artist}"
        invalidate()
    }

    private fun syncPlayVisual() {
        val playing = effectivePlaying
        playMorph.animateTo(if (playing) 1f else 0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        onPlayingVisual(playing)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val t = theme
        val d = resources.displayMetrics.density
        val s = t?.tokens?.nowPlayingSize ?: 1f
        val ws = t?.tokens?.nowPlayingWidth ?: 1f
        val maxW = (Globals.Space.NOW_MAX_WIDTH * d * s * ws).roundToInt()
        val availW = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            maxW
        } else {
            minOf(MeasureSpec.getSize(widthMeasureSpec), maxW)
        }
        val measuredH = if (t == null) (FALLBACK_HEIGHT_DP * d).roundToInt() else ceil(computeHeight(t)).toInt()
        setMeasuredDimension(availW.coerceAtLeast(1), resolveSize(measuredH.coerceAtLeast(1), heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutGeometry()
        shadeProgress()
    }

    private fun computeHeight(t: Theme): Float {
        val s = t.tokens.nowPlayingSize
        val hs = t.tokens.nowPlayingHeight
        val gap = t.dp(Globals.Space.NOW_GAP) * s * hs
        val titleH = titlePaint.fontSpacing
        val artistH = artistPaint.fontSpacing
        val barH = t.dp(Globals.Space.NOW_BAR_TOUCH) * s
        val timeH = timePaint.fontSpacing
        val controlH = t.dp(Globals.Space.NOW_CONTROL) * s
        return padY * 2f + titleH + ARTIST_GAP_DP * resources.displayMetrics.density * s * hs + artistH + gap + barH + timeH + gap + controlH
    }

    private fun layoutGeometry() {
        val t = theme ?: return
        val w = width.toFloat()
        if (w <= 0f) return
        val d = resources.displayMetrics.density
        val s = t.tokens.nowPlayingSize
        val hs = t.tokens.nowPlayingHeight
        val gap = t.dp(Globals.Space.NOW_GAP) * s * hs
        totalHeight = computeHeight(t)
        cardRect.set(0f, 0f, w, totalHeight)

        textLeft = padX
        textWidth = (w - padX * 2f).coerceAtLeast(0f)

        var y = padY
        titleBaseline = y - titlePaint.ascent()
        y += titlePaint.fontSpacing + ARTIST_GAP_DP * d * s * hs

        artistBaseline = y - artistPaint.ascent()
        y += artistPaint.fontSpacing + gap

        val barTouchH = t.dp(Globals.Space.NOW_BAR_TOUCH) * s
        barTouchRect.set(textLeft, y, textLeft + textWidth, y + barTouchH)
        y += barTouchH

        timeBaseline = y - timePaint.ascent()
        y += timePaint.fontSpacing + gap

        val btnSize = t.dp(Globals.Space.NOW_CONTROL) * s
        val btnGap = t.dp(Globals.Space.NOW_CONTROL_GAP) * s
        val iconInset = ((btnSize - t.dp(Globals.Space.ICON)) / 2f).coerceAtLeast(0f)
        val rowW = CONTROL_COUNT * btnSize + (CONTROL_COUNT - 1) * btnGap
        val startX = when (column) {
            1 -> (w - rowW) / 2f
            2 -> (w - padX - rowW + iconInset).coerceAtLeast(padX)
            else -> padX - iconInset
        }
        for (i in 0 until CONTROL_COUNT) {
            val left = startX + i * (btnSize + btnGap)
            controlRects[i].set(left, y, left + btnSize, y + btnSize)
        }
        ellipsizeTexts()
    }

    private fun ellipsizeTexts() {
        val s = song
        val rawTitle = when {
            !nowPlaying.isAllowed -> ALLOW_TITLE
            s != null -> s.title
            else -> NOTHING_PLAYING
        }
        val rawArtist = when {
            !nowPlaying.isAllowed -> ALLOW_DETAIL
            s != null -> s.artist
            else -> TAP_TO_RESUME
        }
        val avail = textWidth.coerceAtLeast(0f)
        titleDrawn = if (avail > 0f) TextUtils.ellipsize(rawTitle, titlePaint, avail, TextUtils.TruncateAt.END).toString() else rawTitle
        artistDrawn = if (avail > 0f) TextUtils.ellipsize(rawArtist, artistPaint, avail, TextUtils.TruncateAt.END).toString() else rawArtist
    }

    private fun shadeProgress() {
        val t = theme ?: return
        if (textWidth <= 0f) return
        fillPaint.shader = LinearGradient(
            textLeft, 0f, textLeft + textWidth, 0f,
            t.primary.gradientStart, t.primary.gradientEnd, Shader.TileMode.CLAMP,
        )
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        val t = theme ?: return
        val turn = trackTurn.value.coerceIn(0f, 1f)
        val swipeDx = swipeSpring.value

        val save = canvas.save()
        if (swipeDx != 0f) canvas.translate(swipeDx, 0f)

        if (ownStyleOf(t).hasShape) {
            val r = minOf(cardRadius, cardRect.height() / 2f)
            canvas.drawRoundRect(cardRect, r, r, cardPaint)
            canvas.drawRoundRect(cardRect, r, r, cardBorderPaint)
        }

        // Track title & artist (subtle slide + fade on track change)
        val slide = (1f - turn) * TRACK_SLIDE_DP * resources.displayMetrics.density * swipeDir
        titlePaint.color = Theme.withAlpha(t.text, turn)
        artistPaint.color = Theme.withAlpha(t.muted, turn)
        canvas.drawText(titleDrawn, alignedX(titleDrawn, titlePaint) + slide, titleBaseline, titlePaint)
        canvas.drawText(artistDrawn, alignedX(artistDrawn, artistPaint) + slide * ARTIST_SLIDE_RATIO, artistBaseline, artistPaint)

        drawProgress(canvas, t)
        drawControls(canvas, t)

        canvas.restoreToCount(save)

        removeCallbacks(tick)
        if (effectivePlaying && mode != TouchMode.SEEK && (song?.length ?: 0L) > 0L) {
            postDelayed(tick, TICK_MS)
        }
    }

    private fun ownStyleOf(t: Theme): ButtonVariant =
        if (t.tokens.nowPlayingStyle >= 0) ButtonVariant.entries[t.tokens.nowPlayingStyle] else t.appStyle

    private fun alignedX(text: String, paint: TextPaint): Float = when (column) {
        1 -> textLeft + (textWidth - paint.measureText(text)) / 2f
        2 -> textLeft + textWidth - paint.measureText(text)
        else -> textLeft
    }

    private fun drawProgress(canvas: Canvas, t: Theme) {
        val length = song?.length ?: 0L
        val share = if (mode == TouchMode.SEEK) {
            seekFraction
        } else if (length > 0L) {
            (nowPlaying.position / length.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val thick = barThick.value.coerceIn(0f, 1f)
        val barH = t.dp(Globals.Space.NOW_BAR + (Globals.Space.NOW_BAR_HELD - Globals.Space.NOW_BAR) * thick)
        val cy = barTouchRect.centerY()
        val over = barOverscroll.value
        val left = barTouchRect.left + if (over < 0f) over else 0f
        val right = barTouchRect.right + if (over > 0f) over else 0f

        barRect.set(left, cy - barH / 2f, right, cy + barH / 2f)
        val r = barH / 2f
        canvas.drawRoundRect(barRect, r, r, trackPaint)

        if (length > 0L && share > 0f) {
            val fillEnd = left + ((right - left) * share).coerceAtLeast(barH)
            fillRect.set(left, cy - barH / 2f, fillEnd, cy + barH / 2f)
            canvas.drawRoundRect(fillRect, r, r, fillPaint)
        }

        if (length > 0L) {
            val sec = ((share * length).toLong() / SECOND_MS).coerceAtLeast(0L)
            if (sec != lastSecond) {
                lastSecond = sec
                elapsedText = DateUtils.formatElapsedTime(sec)
            }
            timePaint.color = t.muted
            canvas.drawText(elapsedText, barTouchRect.left, timeBaseline, timePaint)
            canvas.drawText(durationText, barTouchRect.right - timePaint.measureText(durationText), timeBaseline, timePaint)
        }
    }

    private fun drawControls(canvas: Canvas, t: Theme) {
        val ready = if (nowPlaying.hasPlayer || song != null) 1f else Globals.Alpha.DISABLED
        val iconHalf = t.dp(Globals.Space.ICON) / 2f

        // 0: Previous
        drawGlyph(canvas, prevIcon, controlRects[BTN_PREV], iconHalf * controlSink[BTN_PREV].value, Theme.withAlpha(t.text, ready))

        // 1: Play / Pause cross-morph
        val p = playMorph.value.coerceIn(0f, 1f)
        val playScale = controlSink[BTN_PLAY].value
        if (1f - p > 0.01f) {
            val half = iconHalf * PLAY_SCALE * playScale * (MORPH_MIN + (1f - MORPH_MIN) * (1f - p))
            drawGlyph(canvas, playIcon, controlRects[BTN_PLAY], half, Theme.withAlpha(t.text, 1f - p))
        }
        if (p > 0.01f) {
            val half = iconHalf * PLAY_SCALE * playScale * (MORPH_MIN + (1f - MORPH_MIN) * p)
            drawGlyph(canvas, pauseIcon, controlRects[BTN_PLAY], half, Theme.withAlpha(t.text, p))
        }

        // 2: Next
        drawGlyph(canvas, nextIcon, controlRects[BTN_NEXT], iconHalf * controlSink[BTN_NEXT].value, Theme.withAlpha(t.text, ready))

        // 3: Heart / Like
        val heartScale = controlSink[BTN_HEART].value * heartPop.value
        val heartAlpha = if (canLike()) 1f else Globals.Alpha.DISABLED
        val heartHalf = iconHalf * heartScale
        val hr = controlRects[BTN_HEART]
        if (liked) {
            val save = canvas.save()
            canvas.translate(hr.centerX() - heartHalf, hr.centerY() - heartHalf)
            canvas.scale(heartHalf * 2f / ICON_GRID, heartHalf * 2f / ICON_GRID)
            heartFillPaint.alpha = (heartAlpha * OPAQUE).toInt()
            val paths = Icons.heart.paths
            for (i in paths.indices) canvas.drawPath(paths[i], heartFillPaint)
            canvas.restoreToCount(save)
        }
        val heartColor = if (liked) Theme.withAlpha(t.primary.color, heartAlpha) else Theme.withAlpha(t.muted, heartAlpha)
        drawGlyph(canvas, heartIcon, hr, heartHalf, heartColor)
    }

    private fun drawGlyph(canvas: Canvas, icon: IconDrawable, box: RectF, half: Float, color: Int) {
        icon.setBounds(
            (box.centerX() - half).roundToInt(),
            (box.centerY() - half).roundToInt(),
            (box.centerX() + half).roundToInt(),
            (box.centerY() + half).roundToInt(),
        )
        icon.style(color)
        icon.draw(canvas)
    }

    // ------------------------------------------------------------------ gestures

    private fun controlAt(x: Float, y: Float): Int {
        for (i in 0 until CONTROL_COUNT) if (controlRects[i].contains(x, y)) return i
        return -1
    }

    private fun onBar(x: Float, y: Float): Boolean {
        val reach = (theme ?: return false).dp(SEEK_REACH_DP)
        return x in (barTouchRect.left - reach)..(barTouchRect.right + reach) &&
            abs(y - barTouchRect.centerY()) <= reach
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(e) }
                pressedControl = controlAt(e.x, e.y)
                if (pressedControl >= 0) {
                    mode = TouchMode.TAP
                    controlSink[pressedControl].animateTo(SINK_SCALE, settings.spring(SettingsRegistry.CONTROL_MOTION))
                    postDelayed(holdRunnable, Globals.Motion.LIFT_DELAY)
                } else if ((song?.length ?: 0L) > 0L && onBar(e.x, e.y)) {
                    mode = TouchMode.SEEK
                    hitEnd = 0
                    lastSeekStep = -1
                    parent?.requestDisallowInterceptTouchEvent(true)
                    barThick.animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                    updateSeek(e.x)
                } else {
                    mode = TouchMode.TAP
                    swipeArmed = false
                    postDelayed(holdRunnable, Globals.Motion.LIFT_DELAY)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(e)
                when (mode) {
                    TouchMode.SEEK -> updateSeek(e.x)
                    TouchMode.SWIPE -> updateSwipe(e.x - downX)
                    TouchMode.TAP -> {
                        val dx = e.x - downX
                        val dy = e.y - downY
                        if (abs(dx) > slop || abs(dy) > slop) {
                            removeCallbacks(holdRunnable)
                            releaseControlPress()
                            if (abs(dx) > abs(dy) && abs(dx) > slop) {
                                mode = TouchMode.SWIPE
                                parent?.requestDisallowInterceptTouchEvent(true)
                                updateSwipe(dx)
                            } else {
                                // Yield vertical drags to HomeView (pull-down search / pull-up widgets).
                                mode = TouchMode.NONE
                            }
                        }
                    }
                    TouchMode.NONE -> Unit
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(holdRunnable)
                val v = velocity?.run {
                    addMovement(e)
                    computeCurrentVelocity(MILLIS_PER_SECOND)
                    xVelocity
                } ?: 0f
                recycleVelocity()
                when (mode) {
                    TouchMode.SEEK -> finishSeek(commit = true)
                    TouchMode.SWIPE -> finishSwipe(v)
                    TouchMode.TAP -> handleTap(pressedControl)
                    TouchMode.NONE -> Unit
                }
                releaseControlPress()
                mode = TouchMode.NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(holdRunnable)
                recycleVelocity()
                when (mode) {
                    TouchMode.SEEK -> finishSeek(commit = false)
                    TouchMode.SWIPE -> swipeSpring.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
                    else -> Unit
                }
                releaseControlPress()
                mode = TouchMode.NONE
            }
        }
        return true
    }

    private fun releaseControlPress() {
        if (pressedControl >= 0) {
            controlSink[pressedControl].animateTo(1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
            pressedControl = -1
        }
    }

    private fun recycleVelocity() {
        velocity?.recycle()
        velocity = null
    }

    private fun updateSeek(x: Float) {
        val barW = barTouchRect.width().coerceAtLeast(1f)
        val raw = (x - barTouchRect.left) / barW
        seekFraction = raw.coerceIn(0f, 1f)

        // Strength-scaled haptic step every SEEK_STEPS notch (mirrors LevelView feel).
        val step = (seekFraction * SEEK_STEPS).roundToInt()
        if (step != lastSeekStep && lastSeekStep >= 0) {
            feel(Haptic.Step, SEEK_STRENGTH_MIN + (1f - SEEK_STRENGTH_MIN) * seekFraction)
        }
        lastSeekStep = step

        // Rubber-band overscroll past bar ends + Haptic.End once per edge hit.
        val overPx = when {
            raw < 0f -> -rubberBand(-raw * barW, barW, Globals.Motion.RUBBER_BAND) * OVERSCROLL_SCALE
            raw > 1f -> rubberBand((raw - 1f) * barW, barW, Globals.Motion.RUBBER_BAND) * OVERSCROLL_SCALE
            else -> 0f
        }
        barOverscroll.snapTo(overPx)
        val edge = if (raw < 0f) -1 else if (raw > 1f) 1 else 0
        if (edge != 0 && edge != hitEnd) feel(Haptic.End)
        hitEnd = edge
        invalidate()
    }

    private fun finishSeek(commit: Boolean) {
        if (commit) {
            val length = song?.length ?: 0L
            if (length > 0L) {
                nowPlaying.seekTo((seekFraction * length).toLong())
                feel(Haptic.Land)
            }
        }
        barThick.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        barOverscroll.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun updateSwipe(dx: Float) {
        val span = maxOf(width.toFloat(), swipeCommit * 2f)
        val resisted = if (abs(dx) <= swipeCommit) {
            dx
        } else {
            val sign = if (dx >= 0f) 1f else -1f
            sign * (swipeCommit + rubberBand(abs(dx) - swipeCommit, span, Globals.Motion.RUBBER_BAND))
        }
        swipeSpring.snapTo(resisted)
        val armed = abs(dx) >= swipeCommit
        if (armed != swipeArmed) {
            feel(if (armed) Haptic.Arm else Haptic.Disarm)
            swipeArmed = armed
        }
    }

    private fun finishSwipe(vx: Float) {
        val dx = swipeSpring.value
        val committed = swipeArmed || abs(vx) > flingThreshold
        if (committed) {
            feel(Haptic.Do)
            if (dx < 0f || (dx == 0f && vx < 0f)) {
                swipeDir = 1f
                nowPlaying.next()
            } else {
                swipeDir = -1f
                nowPlaying.previous()
            }
        }
        swipeArmed = false
        swipeSpring.animateTo(0f, settings.spring(SettingsRegistry.MOVE_MOTION), vx)
    }

    private fun handleTap(control: Int) {
        if (!nowPlaying.isAllowed) {
            feel(Haptic.Do)
            onAllow()
            return
        }
        when (control) {
            BTN_PREV -> {
                feel(Haptic.Do)
                swipeDir = -1f
                nowPlaying.previous()
            }
            BTN_PLAY -> {
                feel(Haptic.Do)
                // Optimistic instant flip so play/pause feels instantaneous even during wakeup.
                optimisticPlaying = !effectivePlaying
                removeCallbacks(clearOptimistic)
                postDelayed(clearOptimistic, OPTIMISTIC_TIMEOUT_MS)
                syncPlayVisual()
                nowPlaying.playPause()
            }
            BTN_NEXT -> {
                feel(Haptic.Do)
                swipeDir = 1f
                nowPlaying.next()
            }
            BTN_HEART -> toggleLike()
            else -> {
                feel(Haptic.Do)
                onOpenPlayer(this)
            }
        }
    }

    private fun canLike(): Boolean {
        val p = playerProvider() ?: return false
        val id = song?.trackId.orEmpty()
        return p.isConnected && id.isNotEmpty()
    }

    private fun toggleLike() {
        val p = playerProvider()
        val id = song?.trackId.orEmpty()
        if (p == null || !p.isConnected || id.isEmpty()) {
            feel(Haptic.No)
            return
        }
        liked = !liked
        feel(if (liked) Haptic.On else Haptic.Off)
        heartPop.snapTo(HEART_POP_FROM)
        heartPop.animateTo(1f, settings.spring(SettingsRegistry.POPUP_MOTION))
        p.toggleLike(id) { confirmed ->
            post {
                liked = confirmed
                invalidate()
            }
        }
    }

    private fun openMenu() {
        val s = song ?: return
        val p = playerProvider()
        val trackUri = s.trackUri
        val options = buildList {
            if (p != null && p.isConnected && s.trackId.isNotEmpty()) {
                add(MenuOption(Icons.heart, if (liked) "Unlike" else "Like") { toggleLike() })
            }
            if (p != null && p.isConnected && trackUri.isNotEmpty()) {
                add(MenuOption(Icons.plus, "Add to queue") {
                    p.queueUri(trackUri)
                    feel(Haptic.Do)
                })
            }
            val openLabel = if (s.app.isNotEmpty()) "Open in ${s.app}" else "Open player"
            add(MenuOption(Icons.open, openLabel) { v -> onOpenPlayer(v) })
            add(MenuOption(Icons.share, "Share") { v ->
                val text = buildString {
                    append(s.title)
                    if (s.artist.isNotEmpty()) append(" — ").append(s.artist)
                    val id = s.trackId
                    if (id.isNotEmpty()) append("\nhttps://open.spotify.com/track/").append(id)
                }
                onShare(text, v)
            })
        }
        onMenu(options, this)
    }

    private companion object {
        const val BTN_PREV = 0
        const val BTN_PLAY = 1
        const val BTN_NEXT = 2
        const val BTN_HEART = 3
        const val CONTROL_COUNT = 4

        const val PRECISION = 0.001f
        const val SWIPE_PRECISION = 0.5f
        const val OPAQUE = 255
        const val ICON_GRID = 24f
        const val SECOND_MS = 1000L
        const val MILLIS_PER_SECOND = 1000
        const val TICK_MS = 250L
        const val OPTIMISTIC_TIMEOUT_MS = 1800L

        const val NOTHING_PLAYING = "Nothing playing"
        const val TAP_TO_RESUME = "Tap play to resume"
        const val ALLOW_TITLE = "Music"
        const val ALLOW_DETAIL = "Tap to allow notification access"

        /** Component-internal geometry & motion proportions. */
        const val FALLBACK_HEIGHT_DP = 136f
        const val ARTIST_GAP_DP = 2f
        const val EDITORIAL_INSET_DP = 0f
        const val SEEK_REACH_DP = 18f
        const val TRACK_SLIDE_DP = 18f
        const val ARTIST_SLIDE_RATIO = 0.65f
        const val PLAY_SCALE = 1.18f
        const val MORPH_MIN = 0.6f
        const val SINK_SCALE = 0.86f
        const val HEART_POP_FROM = 1.28f
        const val SEEK_STEPS = 50
        const val SEEK_STRENGTH_MIN = 0.35f
        const val OVERSCROLL_SCALE = 0.14f
    }
}
