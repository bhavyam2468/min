package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.WallPainter
import dev.bhavyam.min.theme.Wallpaper
import kotlin.math.hypot

/**
 * The photo behind home, filling the screen, in the tokens' effects (see [WallPainter]). As the phone
 * unlocks it washes in over the phone's own plain photo ([arrive]): a soft-edged circle opening from
 * where a finger unlocks, a faint ring of light on its edge.
 *
 * When the photo changes (a new song in Music Mode), the new one pours in over the old one behind the
 * effects ([PhotoFlow]). While paused in Music Mode, adds a gentle spring-driven dim and reports
 * [onPauseSoftness] so home softly defocuses it until play resumes. [onFlow] runs on every frame the
 * photo moves: whatever shows a copy of it draws again.
 */
@SuppressLint("ViewConstructor")
class WallpaperView(
    context: Context,
    private val settings: SettingsStore,
    private val wallpaper: Wallpaper,
    private val onPauseSoftness: (Float) -> Unit,
    private val onFlow: () -> Unit,
) : View(context) {

    private val painter = WallPainter(resources.displayMetrics.density)
    private var shownBitmap: Bitmap? = null

    /** How much of it has arrived (1: all), and whether as a wash or a plain fade. */
    private var arrived = 1f
    private var washes = true

    /** The photo has moved (or come to rest) since it was last recorded. */
    private var stale = false
    private val flow = PhotoFlow {
        stale = true
        invalidate()
        onFlow()
    }
    private val film: (Canvas) -> Unit = { flow.draw(it, width.toFloat(), height.toFloat()) }

    /** 0 crisp/playing … 1 gently dimmed and softened while paused in Music Mode. */
    private val pauseAmount = Spring(PRECISION) { p ->
        onPauseSoftness(p.coerceIn(0f, 1f))
        invalidate()
    }

    private val place = Matrix()
    private val hole = RadialGradient(0f, 0f, 1f, intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT), floatArrayOf(0f, 1f - SOFT, 1f), Shader.TileMode.CLAMP)
    private val holePaint = Paint().apply {
        shader = hole
        blendMode = BlendMode.DST_IN
    }
    private val ring = RadialGradient(
        0f, 0f, 1f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, GLOW, Color.TRANSPARENT),
        floatArrayOf(0f, 1f - SOFT, 1f - SOFT / 2f, 1f), Shader.TileMode.CLAMP,
    )
    private val ringPaint = Paint().apply {
        shader = ring
        blendMode = BlendMode.PLUS
    }

    /** Pausing softens the photo only once it has lasted: a player often stops for a moment between songs. */
    private val soften = Runnable { pauseAmount.animateTo(1f, settings.spring(SettingsRegistry.THEME_MOTION)) }

    /** What there is to paint: the photo, or what stands in for it once an effect needs one. */
    private val picture get() = wallpaper.bitmap ?: wallpaper.standIn.takeIf { needsPhoto }
    private var needsPhoto = false

    private val onChange: () -> Unit = {
        val next = picture
        if (next !== shownBitmap) {
            val turns = shownBitmap != null && width > 0 && painter.isOn
            shownBitmap = next
            painter.setPhoto(next, width, height)
            if (next != null && turns) flow.turn(next, wallpaper.turn, settings.spring(SettingsRegistry.FLOW_MOTION)) else flow.set(next)
            stale = true
        }
        syncPause()
        refresh()
    }

    /** Whether the phone's own wallpaper has to show through: min's wall is on, but it has no photo to draw. */
    val showsThrough get() = painter.isOn && picture == null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        wallpaper.addListener(onChange)
        onChange()
    }

    override fun onDetachedFromWindow() {
        wallpaper.removeListener(onChange)
        super.onDetachedFromWindow()
    }

    fun applyTheme(theme: Theme) {
        painter.applyTheme(theme)
        val needs = theme.tokens.wallFx.needsPhoto
        if (needs != needsPhoto) {
            needsPhoto = needs
            onChange()
        } else refresh()
    }

    /** Whether the music is paused in Music Mode. */
    private var isPaused = false

    fun setMusicPaused(paused: Boolean) {
        isPaused = paused
        syncPause()
    }

    /** Gently dims and softens the album art while paused; back to crisp on play. Only a cover: the user's own wallpaper is never touched. */
    private fun syncPause() {
        removeCallbacks(soften)
        if (isPaused && wallpaper.hasOverride) postDelayed(soften, PAUSE_PATIENCE_MS) else pauseAmount.animateTo(0f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    /** [p]: 0 not here yet … 1 here. [washes] as a circle opening, or else fades. */
    fun arrive(p: Float, washes: Boolean) {
        arrived = p
        this.washes = washes
        invalidate()
    }

    private fun refresh() {
        visibility = if (painter.isOn) VISIBLE else GONE
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shownBitmap = picture
        flow.set(shownBitmap)
        painter.setPhoto(shownBitmap, w, h)
        invalidate()
    }

    private fun drawPhotos(canvas: Canvas) {
        if (stale) {
            // The last frame of a move is recorded too, so what stays is the photo at rest.
            stale = false
            painter.repaint(film)
        }
        painter.draw(canvas)
        val dim = pauseAmount.value.coerceIn(0f, 1f)
        if (dim > 0f) canvas.drawColor(Theme.withAlpha(Color.BLACK, dim * Globals.Alpha.PAUSE_DIM))
    }

    override fun onDraw(canvas: Canvas) {
        if (arrived >= 1f) return drawPhotos(canvas)
        if (arrived <= 0f) return
        if (!washes) {
            val save = canvas.saveLayerAlpha(null, (arrived * OPAQUE).toInt())
            drawPhotos(canvas)
            canvas.restoreToCount(save)
            return
        }
        val x = width * FROM_X
        val y = height * FROM_Y
        // Far enough that, once open, even its soft edge is past the farthest corner.
        val r = arrived * hypot(maxOf(x, width - x), maxOf(y, height - y)) / (1f - SOFT)
        place.setScale(r, r)
        place.postTranslate(x, y)
        hole.setLocalMatrix(place)
        ring.setLocalMatrix(place)
        val save = canvas.saveLayer(null, null)
        drawPhotos(canvas)
        canvas.drawPaint(holePaint)
        canvas.restoreToCount(save)
        ringPaint.alpha = ((1f - arrived) * OPAQUE).toInt()
        canvas.drawPaint(ringPaint)
    }

    private companion object {
        const val OPAQUE = 255
        const val PRECISION = 0.002f
        /** How long (ms) a pause has to last before the photo softens. */
        const val PAUSE_PATIENCE_MS = 220L

        /** Where the wash starts, as shares of the screen: low in the middle, where a thumb unlocks. */
        const val FROM_X = 0.5f
        const val FROM_Y = 0.8f

        /** The share of the circle's radius its edge fades over. */
        const val SOFT = 0.35f

        /** The light riding the wash's edge, at its brightest. */
        const val GLOW = 0x38FFFFFF
    }
}
