package dev.bhavyam.min.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.music.LyricLine
import dev.bhavyam.min.music.LyricsSource
import dev.bhavyam.min.music.LyricsState
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.WallPainter
import dev.bhavyam.min.theme.Wallpaper
import dev.bhavyam.min.ui.common.Defocus
import dev.bhavyam.min.ui.common.Themed
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Full-screen scrollable synced lyrics overlay over the blurred/effected album art, matching
 * [PhotoViewer]'s tactile open/dismiss language: grows in smoothly on a [Spring], scrolls with
 * velocity coasting and rubber-band ends, taps any synced line to seek, and dismisses by dragging
 * down from the top, tapping empty space, or pressing back.
 */
@SuppressLint("ViewConstructor")
class LyricsViewer(
    context: Context,
    private val settings: SettingsStore,
    private val wallpaper: Wallpaper,
    private val nowPlaying: NowPlaying,
    private val lyricsProvider: () -> LyricsSource?,
) : FrameLayout(context), Themed {

    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val flingVelocity = Globals.Motion.FLING_VELOCITY * d

    private val backdrop = BackdropView(context)
    private val defocus = Defocus(backdrop, Globals.Motion.LYRIC_VIEWER_BLUR * d)
    private val sheet = LyricsCanvas(context)

    private var theme: Theme? = null
    private var safeLeft = 0
    private var safeTop = 0
    private var safeRight = 0
    private var safeBottom = 0

    /** 0 gone … 1 open. */
    private val presence = Spring(PRECISION) { applyPresence(it) }

    /** Vertical dismiss drag offset (px) when pulling down past the top edge. */
    private val dismissDrag = Spring(SCROLL_PRECISION) { applyPresence(presence.value) }

    var isOpen = false
        private set

    init {
        visibility = GONE
        isClickable = true
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setOnApplyWindowInsetsListener { _, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safeLeft = safe.left
            safeTop = safe.top
            safeRight = safe.right
            safeBottom = safe.bottom
            sheet.updateInsets()
            insets
        }
    }

    fun open() {
        isOpen = true
        visibility = VISIBLE
        dismissDrag.snapTo(0f)
        backdrop.syncPhoto()
        defocus.set(1f)
        sheet.startWatching()
        presence.animateTo(1f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        feel(Haptic.Close)
        presence.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION))
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isOpen = false
        sheet.stopWatching()
        presence.snapTo(0f)
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        backdrop.applyTheme(theme)
        sheet.applyTheme(theme)
    }

    private fun applyPresence(p: Float) {
        val c = p.coerceIn(0f, 1f)
        val dy = dismissDrag.value
        val away = (abs(dy) / maxOf(height, 1)).coerceIn(0f, 1f)
        val visibleAlpha = (c * (1f - away)).coerceIn(0f, 1f)
        backdrop.alpha = visibleAlpha
        val s = SCALE_FROM + (1f - SCALE_FROM) * c
        sheet.scaleX = s
        sheet.scaleY = s
        sheet.alpha = c
        sheet.translationY = dy
        if (p <= 0f && !isOpen) {
            visibility = GONE
            sheet.stopWatching()
        }
    }

    // ------------------------------------------------------------------ blurred album-art backdrop

    private inner class BackdropView(context: Context) : View(context) {
        private val painter = WallPainter(d)
        private var scrim = 0

        fun syncPhoto() {
            painter.setPhoto(wallpaper.bitmap, width, height)
            invalidate()
        }

        fun applyTheme(theme: Theme) {
            painter.applyTheme(theme)
            scrim = Theme.withAlpha(theme.bg, Globals.Alpha.VIEWER_SCRIM)
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            painter.setPhoto(wallpaper.bitmap, w, h)
        }

        override fun onDraw(canvas: Canvas) {
            if (painter.isOn && wallpaper.bitmap != null) {
                painter.draw(canvas)
                canvas.drawColor(scrim)
            } else {
                canvas.drawColor(theme?.bg ?: 0)
            }
        }
    }

    // ------------------------------------------------------------------ scrollable synced lyrics canvas

    private inner class LyricsCanvas(context: Context) : View(context) {

        private val linePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val headerTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val headerArtistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val emptyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        private var source: LyricsSource? = null
        private var watching = false
        private var syncedLines: List<LyricLine> = emptyList()
        private var texts: List<String> = emptyList()
        private var isSynced = false
        private var activeIndex = -1

        private var layouts: Array<StaticLayout> = emptyArray()
        private var lineTops = FloatArray(0)
        private var lineHeights = FloatArray(0)
        private var contentLeft = 0f
        private var contentWidth = 0
        private var headerHeight = 0f
        private var totalContentHeight = 0f
        private var headerTitle = ""
        private var headerArtist = ""

        /** Scroll offset (px), 0 at top … maxScroll at bottom. */
        private val scroll = Spring(SCROLL_PRECISION) { invalidate() }

        /** Continuous focus index for smooth active-line emphasis. */
        private val focus = Spring(PRECISION) { invalidate() }

        /** True while the user is browsing manually; auto-follow resumes after [AUTO_FOLLOW_MS]. */
        private var manualBrowse = false
        private val resumeFollow = Runnable {
            manualBrowse = false
            centerActive(animate = true)
        }

        private val onLyricsChanged: () -> Unit = ::syncState
        private val onSongChanged: () -> Unit = {
            backdrop.syncPhoto()
            updateHeader()
            pollActive()
            invalidate()
        }
        private val pollTick = Runnable { pollActive() }

        // Touch tracking
        private var downX = 0f
        private var downY = 0f
        private var startScroll = 0f
        private var dragging = false
        private var dismissing = false
        private var hitEnd = 0
        private var velocity: VelocityTracker? = null

        fun startWatching() {
            if (watching) return
            watching = true
            manualBrowse = false
            nowPlaying.addListener(onSongChanged)
            source = lyricsProvider()
            source?.addListener(onLyricsChanged)
            updateHeader()
            syncState()
        }

        fun stopWatching() {
            if (!watching) return
            watching = false
            removeCallbacks(pollTick)
            removeCallbacks(resumeFollow)
            nowPlaying.removeListener(onSongChanged)
            source?.removeListener(onLyricsChanged)
            source = null
        }

        fun updateInsets() {
            layoutLines()
            invalidate()
        }

        fun applyTheme(theme: Theme) {
            val t = theme.tokens
            val font = if (t.clock.font in 0 until Fonts.ALL.size) t.clock.font else t.font
            val weight = (t.clock.weight + ACTIVE_WEIGHT_BOOST).toInt().coerceIn(WEIGHT_MIN, WEIGHT_MAX)
            linePaint.typeface = theme.fonts.typeface(font, weight)
            linePaint.textSize = theme.em(Globals.Type.LYRIC_VIEWER)
            headerTitlePaint.typeface = theme.strong
            headerTitlePaint.textSize = theme.em(Globals.Type.RESULT)
            headerArtistPaint.typeface = theme.regular
            headerArtistPaint.textSize = theme.em(Globals.Type.DETAIL)
            emptyPaint.typeface = theme.regular
            emptyPaint.textSize = theme.em(Globals.Type.RESULT)
            updateHeader()
            layoutLines()
            invalidate()
        }

        private fun updateHeader() {
            val song = nowPlaying.song
            val avail = contentWidth.toFloat().coerceAtLeast(1f)
            headerTitle = TextUtils.ellipsize(song?.title.orEmpty(), headerTitlePaint, avail, TextUtils.TruncateAt.END).toString()
            headerArtist = TextUtils.ellipsize(song?.artist.orEmpty(), headerArtistPaint, avail, TextUtils.TruncateAt.END).toString()
        }

        private fun syncState() {
            val state = source?.state ?: LyricsState.None
            when (state) {
                is LyricsState.Synced -> {
                    syncedLines = state.lines
                    texts = state.lines.map { it.text }
                    isSynced = true
                }
                is LyricsState.Plain -> {
                    syncedLines = emptyList()
                    texts = state.lines.filter { it.isNotBlank() }
                    isSynced = false
                }
                LyricsState.Loading, LyricsState.None -> {
                    syncedLines = emptyList()
                    texts = emptyList()
                    isSynced = false
                }
            }
            layoutLines()
            if (isSynced && syncedLines.isNotEmpty()) {
                activeIndex = (source?.indexAt(nowPlaying.position) ?: -1).coerceAtLeast(0)
                focus.snapTo(activeIndex.toFloat())
                centerActive(animate = false)
            } else {
                activeIndex = -1
                scroll.snapTo(0f)
            }
            pollActive()
            invalidate()
        }

        private fun pollActive() {
            removeCallbacks(pollTick)
            if (!watching || !isSynced || syncedLines.isEmpty()) return
            val idx = (source?.indexAt(nowPlaying.position) ?: -1).coerceAtLeast(0)
            if (idx != activeIndex) {
                activeIndex = idx
                focus.animateTo(idx.toFloat(), settings.spring(SettingsRegistry.MOVE_MOTION))
                if (!manualBrowse && !dragging) centerActive(animate = true)
            }
            if (nowPlaying.isPlaying) postDelayed(pollTick, POLL_MS)
        }

        private fun maxScroll(): Float {
            val viewport = (height - safeTop - safeBottom - headerHeight).coerceAtLeast(1f)
            return (totalContentHeight - viewport).coerceAtLeast(0f)
        }

        private fun centerActive(animate: Boolean) {
            if (activeIndex !in layouts.indices || height == 0) return
            val viewport = (height - safeTop - safeBottom - headerHeight).coerceAtLeast(1f)
            val center = lineTops[activeIndex] + lineHeights[activeIndex] / 2f
            val target = (center - viewport * ACTIVE_VIEWPORT_SHARE).coerceIn(0f, maxScroll())
            if (animate) scroll.animateTo(target, settings.spring(SettingsRegistry.PAGE_MOTION))
            else scroll.snapTo(target)
        }

        private fun layoutLines() {
            val w = width
            if (w == 0) return
            val edge = Globals.Space.EDGE * d
            val maxW = (Globals.Space.CONTENT_MAX_WIDTH * d).roundToInt()
            val inner = (w - safeLeft - safeRight - (edge * 2f).roundToInt()).coerceAtLeast(1)
            contentWidth = minOf(inner, maxW)
            contentLeft = safeLeft + edge + (inner - contentWidth) / 2f
            headerHeight = headerTitlePaint.fontSpacing + headerArtistPaint.fontSpacing + edge

            updateHeader()
            val gap = Globals.Space.LYRIC_VIEWER_GAP * d
            val padY = Globals.Space.LYRIC_VIEWER_PAD_Y * d
            val n = texts.size
            if (n == 0) {
                layouts = emptyArray()
                lineTops = FloatArray(0)
                lineHeights = FloatArray(0)
                totalContentHeight = 0f
                return
            }
            val built = Array(n) { i ->
                StaticLayout.Builder.obtain(texts[i], 0, texts[i].length, linePaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .setLineSpacing(0f, LINE_SPACING_MULT)
                    .build()
            }
            val tops = FloatArray(n)
            val heights = FloatArray(n)
            var y = padY
            for (i in 0 until n) {
                val h = built[i].height.toFloat()
                tops[i] = y
                heights[i] = h
                y += h + gap
            }
            layouts = built
            lineTops = tops
            lineHeights = heights
            totalContentHeight = y + padY
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            layoutLines()
            if (activeIndex in layouts.indices) centerActive(animate = false)
        }

        override fun onDraw(canvas: Canvas) {
            val t = theme ?: return
            val edge = Globals.Space.EDGE * d
            // Quiet header: track title + artist
            val topY = safeTop + edge * 0.6f
            headerTitlePaint.color = t.text
            headerArtistPaint.color = t.muted
            canvas.drawText(headerTitle, contentLeft, topY - headerTitlePaint.ascent(), headerTitlePaint)
            canvas.drawText(headerArtist, contentLeft, topY + headerTitlePaint.fontSpacing - headerArtistPaint.ascent(), headerArtistPaint)

            val listTop = safeTop + headerHeight
            val listBottom = height - safeBottom.toFloat()

            if (layouts.isEmpty()) {
                emptyPaint.color = t.muted
                canvas.drawText(NO_LYRICS, width / 2f, (listTop + listBottom) / 2f, emptyPaint)
                return
            }

            val saveClip = canvas.save()
            canvas.clipRect(0f, listTop, width.toFloat(), listBottom)
            val sy = scroll.value
            val focusIdx = focus.value
            for (i in layouts.indices) {
                val y = listTop + lineTops[i] - sy
                val h = lineHeights[i]
                if (y + h < listTop || y > listBottom) continue

                val emphasis = if (isSynced) (1f - abs(i - focusIdx)).coerceIn(0f, 1f) else 1f
                val alpha = if (isSynced) {
                    Globals.Alpha.LYRIC_VIEWER_IDLE + (1f - Globals.Alpha.LYRIC_VIEWER_IDLE) * emphasis
                } else {
                    1f
                }
                val scale = if (isSynced) 1f + (Globals.Motion.LYRIC_ACTIVE_SCALE - 1f) * emphasis else 1f
                linePaint.color = Theme.withAlpha(t.text, alpha)

                val save = canvas.save()
                canvas.translate(contentLeft, y)
                if (scale > 1.0005f) canvas.scale(scale, scale, 0f, h / 2f)
                layouts[i].draw(canvas)
                canvas.restoreToCount(save)
            }
            canvas.restoreToCount(saveClip)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!isOpen) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    scroll.stop()
                    downX = e.x
                    downY = e.y
                    startScroll = scroll.value
                    dragging = false
                    dismissing = false
                    hitEnd = 0
                    velocity?.recycle()
                    velocity = VelocityTracker.obtain().apply { addMovement(e) }
                }
                MotionEvent.ACTION_MOVE -> {
                    velocity?.addMovement(e)
                    val dy = e.y - downY
                    if (!dragging && abs(dy) > slop) {
                        dragging = true
                        manualBrowse = true
                        removeCallbacks(resumeFollow)
                        if (startScroll <= 0f && dy > 0f) dismissing = true
                    }
                    if (!dragging) return true
                    if (dismissing) {
                        dismissDrag.snapTo(dy.coerceAtLeast(0f))
                    } else {
                        val max = maxScroll()
                        val want = startScroll - dy
                        val clamped = when {
                            want < 0f -> -rubberBand(-want, height.toFloat(), Globals.Motion.RUBBER_BAND)
                            want > max -> max + rubberBand(want - max, height.toFloat(), Globals.Motion.RUBBER_BAND)
                            else -> want
                        }
                        scroll.snapTo(clamped)
                        val edge = if (want < 0f) -1 else if (want > max) 1 else 0
                        if (edge != 0 && edge != hitEnd) feel(Haptic.End)
                        hitEnd = edge
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val vy = velocity?.run {
                        addMovement(e)
                        computeCurrentVelocity(MILLIS_PER_SECOND)
                        yVelocity
                    } ?: 0f
                    velocity?.recycle()
                    velocity = null
                    when {
                        dismissing -> {
                            val far = dismissDrag.value > height * DISMISS_SHARE || vy > flingVelocity
                            if (far && e.actionMasked == MotionEvent.ACTION_UP) close()
                            else dismissDrag.animateTo(0f, settings.spring(SettingsRegistry.OVERLAY_MOTION), vy)
                        }
                        dragging -> {
                            val max = maxScroll()
                            val current = scroll.value
                            val scrollVel = -vy
                            if (current < 0f) {
                                scroll.animateTo(0f, settings.spring(SettingsRegistry.PAGE_MOTION), scrollVel)
                            } else if (current > max) {
                                scroll.animateTo(max, settings.spring(SettingsRegistry.PAGE_MOTION), scrollVel)
                            } else {
                                val coast = settings.spring(SettingsRegistry.COAST_MOTION)
                                val target = (current + scrollVel / sqrt(coast.stiffness)).coerceIn(0f, max)
                                val least = sqrt(coast.stiffness)
                                val most = sqrt(settings.spring(SettingsRegistry.PAGE_MOTION).stiffness)
                                val rate = if (target == current) most else (scrollVel / (target - current)).coerceIn(least, most)
                                scroll.animateTo(target, SpringSpec(rate * rate, 1f), scrollVel)
                            }
                            postDelayed(resumeFollow, AUTO_FOLLOW_MS)
                        }
                        e.actionMasked == MotionEvent.ACTION_UP -> handleTap(e.x, e.y)
                    }
                    dragging = false
                    dismissing = false
                }
            }
            return true
        }

        private fun handleTap(x: Float, y: Float) {
            val listTop = safeTop + headerHeight
            if (isSynced && y >= listTop && x in contentLeft..(contentLeft + contentWidth)) {
                val contentY = y - listTop + scroll.value
                for (i in layouts.indices) {
                    if (contentY in lineTops[i]..(lineTops[i] + lineHeights[i])) {
                        feel(Haptic.Do)
                        nowPlaying.seekTo(syncedLines[i].timeMs)
                        activeIndex = i
                        manualBrowse = false
                        removeCallbacks(resumeFollow)
                        focus.animateTo(i.toFloat(), settings.spring(SettingsRegistry.MOVE_MOTION))
                        centerActive(animate = true)
                        return
                    }
                }
            }
            close()
        }
    }

    private companion object {
        const val PRECISION = 0.001f
        const val SCROLL_PRECISION = 0.5f
        const val MILLIS_PER_SECOND = 1000
        const val POLL_MS = 80L
        const val AUTO_FOLLOW_MS = 4000L
        const val SCALE_FROM = 0.94f
        const val DISMISS_SHARE = 0.18f
        const val ACTIVE_VIEWPORT_SHARE = 0.36f
        const val ACTIVE_WEIGHT_BOOST = 140f
        const val WEIGHT_MIN = 300
        const val WEIGHT_MAX = 900
        const val LINE_SPACING_MULT = 1.12f
        const val NO_LYRICS = "No lyrics for this track"
    }
}
