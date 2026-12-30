package dev.bhavyam.min.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.motion.rubberBand
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * A photo seen whole, on black, right in min. It rises directly out of its originating row's
 * rectangle and falls back into it on dismiss; drag it away while unzoomed (or tap / press back)
 * to close, or pinch to zoom and pan around with spring-bounded edges. Decoded at the screen's
 * size on [background], so it never holds more than it shows, and draws nothing when idle.
 */
@SuppressLint("ViewConstructor")
class PhotoViewer(
    context: Context,
    private val settings: SettingsStore,
    private val background: Executor,
) : FrameLayout(context) {

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val drawMatrix = Matrix()
    private val clipPath = Path()
    private val fromWindow = Rect()
    private val fromRect = FloatArray(4)
    private val toRect = FloatArray(4)
    private val curBounds = FloatArray(4)
    private val curRect = RectF()
    private val winLoc = IntArray(2)

    private var bitmap: Bitmap? = null
    private var hasOrigin = false
    private var originDirty = false
    private var fromRadius = 0f

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
    private val doubleTapSlop = ViewConfiguration.get(context).scaledDoubleTapSlop
    private val fling = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var panning = false
    private var pinching = false
    private var pointerCountMax = 0
    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private var velocity: VelocityTracker? = null

    /** Which photo is wanted: a decode that finishes after another was opened is dropped. */
    private var ticket = 0

    /** 0 at origin / gone … 1 full-screen shown. */
    private val presence = Spring(PRECISION) { onPresenceChanged() }

    /** Drag-to-dismiss offset (px) while unzoomed. */
    private val dragX = Spring(PX_PRECISION) { invalidate() }
    private val dragY = Spring(PX_PRECISION) { invalidate() }

    /** Pinch-to-zoom scale (1 … [MAX_ZOOM]) and pan offset (px) while zoomed. */
    private val zoom = Spring(PRECISION) { invalidate() }
    private val panX = Spring(PX_PRECISION) { invalidate() }
    private val panY = Spring(PX_PRECISION) { invalidate() }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            pinching = true
            dragging = false
            panning = false
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val prevZoom = zoom.value
            val raw = prevZoom * detector.scaleFactor
            val nextZoom = rubberBandZoom(raw)
            val ratio = if (prevZoom > 0f) nextZoom / prevZoom else 1f
            val cx = width / 2f
            val cy = height / 2f
            val fx = detector.focusX - cx
            val fy = detector.focusY - cy
            val nextPanX = fx - (fx - panX.value) * ratio
            val nextPanY = fy - (fy - panY.value) * ratio
            zoom.snapTo(nextZoom)
            panX.snapTo(nextPanX)
            panY.snapTo(nextPanY)
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            pinching = false
            settleZoomAndPan()
        }
    }).apply { isQuickScaleEnabled = false }

    var isOpen = false
        private set

    init {
        visibility = GONE
        isClickable = true
        setWillNotDraw(false)
        zoom.snapTo(1f)
    }

    /** Opens [uri], rising out of [source] (or the most recently remembered row rect if null). */
    fun open(uri: Uri, source: View? = null) {
        val wanted = ++ticket
        bitmap = null
        hasOrigin = false
        fromRadius = 0f
        if (source != null && source.width > 0 && source.height > 0) {
            source.getLocationInWindow(winLoc)
            fromWindow.set(winLoc[0], winLoc[1], winLoc[0] + source.width, winLoc[1] + source.height)
            hasOrigin = true
            originDirty = true
        } else if (originRight > originLeft && originBottom > originTop && SystemClock.uptimeMillis() - originAt <= ORIGIN_MAX_AGE_MS) {
            fromWindow.set(originLeft, originTop, originRight, originBottom)
            fromRadius = originRadius
            bitmap = originPreview
            hasOrigin = true
            originDirty = true
        }
        clearRememberedOrigin()
        updateLocalOrigin()

        isOpen = true
        visibility = VISIBLE
        dragX.snapTo(0f)
        dragY.snapTo(0f)
        zoom.snapTo(1f)
        panX.snapTo(0f)
        panY.snapTo(0f)
        presence.snapTo(0f)
        feel(Haptic.Open)
        presence.animateTo(1f, spec())

        val side = max(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        background.execute {
            val decoded = decode(uri, side)
            post {
                if (wanted == ticket && decoded != null) {
                    bitmap = decoded
                    invalidate()
                }
            }
        }
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        feel(Haptic.Close)
        zoom.animateTo(1f, spec())
        panX.animateTo(0f, spec())
        panY.animateTo(0f, spec())
        presence.animateTo(0f, spec())
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isOpen = false
        hasOrigin = false
        dragX.snapTo(0f)
        dragY.snapTo(0f)
        zoom.snapTo(1f)
        panX.snapTo(0f)
        panY.snapTo(0f)
        presence.snapTo(0f)
    }

    private fun spec() = settings.spring(SettingsRegistry.OVERLAY_MOTION)

    private fun onPresenceChanged() {
        if (presence.value <= 0f && !isOpen) {
            visibility = GONE
            bitmap = null
            hasOrigin = false
            dragX.snapTo(0f)
            dragY.snapTo(0f)
            zoom.snapTo(1f)
            panX.snapTo(0f)
            panY.snapTo(0f)
            return
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        originDirty = true
        updateLocalOrigin()
    }

    private fun updateLocalOrigin() {
        if (!hasOrigin || !isAttachedToWindow) return
        originDirty = false
        getLocationInWindow(winLoc)
        fromRect[0] = (fromWindow.left - winLoc[0]).toFloat()
        fromRect[1] = (fromWindow.top - winLoc[1]).toFloat()
        fromRect[2] = (fromWindow.right - winLoc[0]).toFloat()
        fromRect[3] = (fromWindow.bottom - winLoc[1]).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        val p = presence.value
        val c = p.coerceIn(0f, 1f)
        if (c <= 0f) return
        if (originDirty) updateLocalOrigin()
        val dx = dragX.value
        val dy = dragY.value
        val away = (hypot(dx, dy) / max(height, 1)).coerceIn(0f, 1f)
        val scrimAlpha = (c * (1f - away) * OPAQUE).toInt()
        if (scrimAlpha > 0) canvas.drawARGB(scrimAlpha, 0, 0, 0)

        val bmp = bitmap ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || bmp.width <= 0 || bmp.height <= 0) return

        fittedBounds(w, h, bmp.width.toFloat(), bmp.height.toFloat(), toRect)
        val z = zoom.value.coerceAtLeast(MIN_RUBBER_ZOOM)
        val px = panX.value
        val py = panY.value
        val shrink = 1f - away * DRAG_SHRINK * c

        val corner: Float
        if (hasOrigin && fromRect[2] > fromRect[0] && fromRect[3] > fromRect[1]) {
            lerpBounds(fromRect, toRect, p, curBounds)
            curRect.set(curBounds[0], curBounds[1], curBounds[2], curBounds[3])
            val totalScale = z * shrink
            if (totalScale != 1f) scaleRectAboutCenter(curRect, totalScale)
            curRect.offset(dx * c + px * c, dy * c + py * c)
            corner = (fromRadius * (1f - c)).coerceAtLeast(0f)
            bitmapPaint.alpha = if (!isOpen && c < DISMISS_TAIL_FADE) {
                ((c / DISMISS_TAIL_FADE) * OPAQUE).toInt()
            } else {
                OPAQUE
            }
        } else {
            curRect.set(toRect[0], toRect[1], toRect[2], toRect[3])
            val s = (SCALE_FROM + (1f - SCALE_FROM) * c) * shrink * z
            scaleRectAboutCenter(curRect, s)
            curRect.offset(dx + px, dy + py)
            corner = 0f
            bitmapPaint.alpha = (c * OPAQUE).toInt()
        }

        if (curRect.width() <= 0f || curRect.height() <= 0f) return
        val sx = curRect.width() / bmp.width
        val sy = curRect.height() / bmp.height
        val imgScale = if (hasOrigin && c < 0.999f) max(sx, sy) else minOf(sx, sy)
        drawMatrix.setScale(imgScale, imgScale)
        drawMatrix.postTranslate(
            curRect.centerX() - bmp.width * imgScale / 2f,
            curRect.centerY() - bmp.height * imgScale / 2f,
        )

        if (corner > CORNER_EPSILON) {
            clipPath.rewind()
            clipPath.addRoundRect(curRect, corner, corner, Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)
            canvas.restoreToCount(save)
        } else {
            canvas.drawBitmap(bmp, drawMatrix, bitmapPaint)
        }
    }

    private fun maxPanX(targetZoom: Float): Float {
        val bmp = bitmap ?: return 0f
        fittedBounds(width.toFloat(), height.toFloat(), bmp.width.toFloat(), bmp.height.toFloat(), toRect)
        return (((toRect[2] - toRect[0]) * targetZoom - width) / 2f).coerceAtLeast(0f)
    }

    private fun maxPanY(targetZoom: Float): Float {
        val bmp = bitmap ?: return 0f
        fittedBounds(width.toFloat(), height.toFloat(), bmp.width.toFloat(), bmp.height.toFloat(), toRect)
        return (((toRect[3] - toRect[1]) * targetZoom - height) / 2f).coerceAtLeast(0f)
    }

    private fun settleZoomAndPan() {
        val targetZoom = when {
            zoom.value < ZOOM_RESET_THRESHOLD -> 1f
            zoom.value > MAX_ZOOM -> MAX_ZOOM
            else -> zoom.value
        }
        zoom.animateTo(targetZoom, spec())
        val limX = maxPanX(targetZoom)
        val limY = maxPanY(targetZoom)
        val targetPanX = if (targetZoom <= 1f) 0f else panX.value.coerceIn(-limX, limX)
        val targetPanY = if (targetZoom <= 1f) 0f else panY.value.coerceIn(-limY, limY)
        panX.animateTo(targetPanX, spec())
        panY.animateTo(targetPanY, spec())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isOpen) return false
        scaleDetector.onTouchEvent(e)
        if (e.pointerCount > pointerCountMax) pointerCountMax = e.pointerCount

        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                lastX = e.rawX
                lastY = e.rawY
                dragging = false
                panning = false
                pointerCountMax = 1
                velocity?.recycle()
                velocity = VelocityTracker.obtain().also { it.addMovement(e) }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                dragging = false
                panning = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching || e.pointerCount > 1) {
                    lastX = e.rawX
                    lastY = e.rawY
                    return true
                }
                velocity?.addMovement(e)
                val stepX = e.rawX - lastX
                val stepY = e.rawY - lastY
                lastX = e.rawX
                lastY = e.rawY
                val totalX = e.rawX - downX
                val totalY = e.rawY - downY
                if (zoom.value > ZOOM_ACTIVE_EPSILON) {
                    if (!panning && hypot(totalX, totalY) > touchSlop) panning = true
                    if (panning) {
                        val limX = maxPanX(zoom.value)
                        val limY = maxPanY(zoom.value)
                        panX.snapTo(applyPanStep(panX.value, stepX, limX, width * PAN_RUBBER_EXTENT))
                        panY.snapTo(applyPanStep(panY.value, stepY, limY, height * PAN_RUBBER_EXTENT))
                    }
                } else {
                    if (!dragging && hypot(totalX, totalY) > touchSlop) dragging = true
                    if (dragging) {
                        dragX.snapTo(totalX * DRAG_X_SHARE)
                        dragY.snapTo(totalY)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val vx: Float
                val vy: Float
                val vt = velocity
                if (vt != null) {
                    vt.addMovement(e)
                    vt.computeCurrentVelocity(MS_PER_SECOND)
                    vx = vt.xVelocity
                    vy = vt.yVelocity
                    vt.recycle()
                    velocity = null
                } else {
                    vx = 0f
                    vy = 0f
                }

                if (zoom.value > ZOOM_ACTIVE_EPSILON || pointerCountMax > 1) {
                    if (e.actionMasked == MotionEvent.ACTION_UP && !panning && pointerCountMax == 1) {
                        val now = SystemClock.uptimeMillis()
                        val isDouble = now - lastTapTime <= doubleTapTimeout &&
                            hypot(e.rawX - lastTapX, e.rawY - lastTapY) <= doubleTapSlop
                        if (isDouble) {
                            lastTapTime = 0L
                            zoom.animateTo(1f, spec())
                            panX.animateTo(0f, spec())
                            panY.animateTo(0f, spec())
                        } else {
                            lastTapTime = now
                            lastTapX = e.rawX
                            lastTapY = e.rawY
                        }
                    } else {
                        settleZoomAndPan()
                    }
                } else {
                    val far = abs(dragY.value) > height * DISMISS_SHARE || abs(vy) > fling
                    when {
                        !dragging && e.actionMasked == MotionEvent.ACTION_UP -> close()
                        dragging && far -> close()
                        else -> {
                            dragX.animateTo(0f, spec(), vx * DRAG_X_SHARE)
                            dragY.animateTo(0f, spec(), vy)
                        }
                    }
                }
                dragging = false
                panning = false
            }
        }
        return true
    }

    /** The photo scaled down to at most [side] px on its longer side; null when it can't be read. */
    private fun decode(uri: Uri, side: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            if (longest > side) {
                val f = side / longest.toFloat()
                decoder.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
            }
        }
    } catch (e: IOException) {
        Log.w(TAG, "can't show a photo", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "not allowed to show a photo", e)
        null
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val PX_PRECISION = 0.5f
        private const val OPAQUE = 255
        private const val MS_PER_SECOND = 1000
        private const val TAG = "min/photo"

        /** Fallback scale when opened without an originating row rectangle. */
        private const val SCALE_FROM = 0.92f

        /** Dragged further than this share of the screen, it closes on release. */
        private const val DISMISS_SHARE = 0.18f

        /** Subtle shrink and horizontal follow during vertical drag-to-dismiss. */
        private const val DRAG_SHRINK = 0.14f
        private const val DRAG_X_SHARE = 0.35f

        /** Final tail of origin dismiss fade so hiding never pops by a pixel. */
        private const val DISMISS_TAIL_FADE = 0.08f
        private const val CORNER_EPSILON = 0.25f

        /** Pinch-to-zoom limits and rubber-band overshoots. */
        private const val MIN_ZOOM = 1f
        private const val MAX_ZOOM = 4f
        private const val MIN_RUBBER_ZOOM = 0.80f
        private const val ZOOM_RESET_THRESHOLD = 1.06f
        private const val ZOOM_ACTIVE_EPSILON = 1.02f
        private const val ZOOM_UNDER_EXTENT = 0.20f
        private const val ZOOM_OVER_EXTENT = 0.80f
        private const val PAN_RUBBER_EXTENT = 0.22f

        /** Maximum age (ms) of a remembered originating row rect before it expires. */
        private const val ORIGIN_MAX_AGE_MS = 600L

        private var originLeft = 0
        private var originTop = 0
        private var originRight = 0
        private var originBottom = 0
        private val originLoc = IntArray(2)
        private var originRadius = 0f
        private var originAt = 0L
        private var originPreview: Bitmap? = null

        /** Records [view]'s screen rectangle and corner radius so the next [open] rises out of it. */
        fun rememberOrigin(view: View, cornerRadius: Float = 0f, preview: Bitmap? = null) {
            if (view.width <= 0 || view.height <= 0) return
            view.getLocationInWindow(originLoc)
            originLeft = originLoc[0]
            originTop = originLoc[1]
            originRight = originLoc[0] + view.width
            originBottom = originLoc[1] + view.height
            originRadius = cornerRadius
            originAt = SystemClock.uptimeMillis()
            originPreview = preview
        }

        private fun clearRememberedOrigin() {
            originLeft = 0
            originTop = 0
            originRight = 0
            originBottom = 0
            originRadius = 0f
            originAt = 0L
            originPreview = null
        }

        /** Computes the centred aspect-fit bounds [left, top, right, bottom] of ([imgW]×[imgH]) inside ([viewW]×[viewH]). */
        internal fun fittedBounds(viewW: Float, viewH: Float, imgW: Float, imgH: Float, out: FloatArray) {
            if (viewW <= 0f || viewH <= 0f || imgW <= 0f || imgH <= 0f) {
                out[0] = 0f; out[1] = 0f; out[2] = 0f; out[3] = 0f
                return
            }
            val scale = minOf(viewW / imgW, viewH / imgH)
            val w = imgW * scale
            val h = imgH * scale
            val l = (viewW - w) / 2f
            val t = (viewH - h) / 2f
            out[0] = l; out[1] = t; out[2] = l + w; out[3] = t + h
        }

        /** Linearly interpolates [from] to [to] ([left, top, right, bottom]) by [p] (allowing subtle spring overshoot). */
        internal fun lerpBounds(from: FloatArray, to: FloatArray, p: Float, out: FloatArray) {
            for (i in 0 until 4) out[i] = from[i] + (to[i] - from[i]) * p
        }

        private fun scaleRectAboutCenter(r: RectF, scale: Float) {
            val cx = r.centerX()
            val cy = r.centerY()
            val hw = r.width() * scale / 2f
            val hh = r.height() * scale / 2f
            r.set(cx - hw, cy - hh, cx + hw, cy + hh)
        }

        /** Applies rubber-band resistance outside [[MIN_ZOOM], [MAX_ZOOM]]. */
        internal fun rubberBandZoom(raw: Float): Float = when {
            raw < MIN_ZOOM -> (MIN_ZOOM + rubberBand(raw - MIN_ZOOM, ZOOM_UNDER_EXTENT, Globals.Motion.RUBBER_BAND)).coerceAtLeast(MIN_RUBBER_ZOOM)
            raw > MAX_ZOOM -> MAX_ZOOM + rubberBand(raw - MAX_ZOOM, ZOOM_OVER_EXTENT, Globals.Motion.RUBBER_BAND)
            else -> raw
        }

        /** Advances a pan coordinate by [delta], applying rubber-band damping past ±[limit]. */
        internal fun applyPanStep(current: Float, delta: Float, limit: Float, extent: Float): Float {
            val next = current + delta
            return when {
                next > limit -> limit + rubberBand(next - limit, extent, Globals.Motion.RUBBER_BAND)
                next < -limit -> -limit + rubberBand(next + limit, extent, Globals.Motion.RUBBER_BAND)
                else -> next
            }
        }
    }
}
