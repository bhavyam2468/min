package dev.bhavyam.min.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import dev.bhavyam.min.Globals
import dev.bhavyam.min.groups.HomeGroups
import dev.bhavyam.min.groups.Slot
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Carrying something onto home or around it: the card under the finger. Hold a result in search or
 * a row on home and it lifts, drawn as the row it would be on home, hanging from the touch point
 * and leaning subtly with horizontal drag velocity. Moving it (search steps aside) opens a gap in
 * the group where it would land, with a tick at each new place; on empty home it would start a
 * block of its own at the nearest grid point (what's playing starts a player). Let go over home
 * and it straightens and glides into its place, landing with [Haptic.Land] and a soft nudge to its
 * nearest neighbours. Let go away from home and it fades: a row carried from home is taken off it,
 * a result just isn't added. Until it moves nothing shows of it: what holding brought up (the menu)
 * has the screen, and stays if it is let go like that.
 *
 * The topmost layer. While [isCarrying], the activity hands it every touch, in window coordinates
 * (the same as home's).
 */
@SuppressLint("ViewConstructor")
class CarryLayer(
    context: Context,
    private val settings: SettingsStore,
    private val home: HomeView,
    private val groups: HomeGroups,
) : View(context) {

    private var item: SearchItem? = null
    private var picture: Bitmap? = null
    private var fromHome = false
    private var onLeave: (() -> Unit)? = null

    /** The finger is still down on it. */
    var isCarrying = false
        private set

    private var moved = false
    private var droppedOnSlot = false
    private var downX = 0f
    private var downY = 0f
    private var x = 0f
    private var y = 0f
    private var lastX = 0f
    private var lastMoveTime = 0L
    private var velX = 0f

    /** Where on the card (its own pixels) the finger holds it, and its resting hang tilt. */
    private var grabX = 0f
    private var grabY = 0f
    private var hangAngle = 0f
    private var slot: Slot? = null

    /** The row it glides into after a drop, or null while it is under the finger (or fading). */
    private var landing: String? = null
    private val target = RectF()
    private val location = IntArray(2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    /** Its size over home's rows: lifted while held, back to 1 as it lands, smaller as it fades. */
    private val scale = Spring(PRECISION) { invalidate() }

    /** 1 where it would land … dimmed where letting go adds or keeps nothing … 0 gone. */
    private val shown = Spring(PRECISION) { invalidate() }.also { it.onRest = ::faded }

    /** 0 under the finger … 1 in its place on home. */
    private val travel = Spring(PRECISION) { invalidate() }.also { it.onRest = ::landed }

    /** Degrees of pendulum tilt around the touch point: gravity hang plus velocity lean. */
    private val angle = Spring(ANGLE_PRECISION) { invalidate() }

    /** When the finger stops moving mid-drag, the card swings gently back to its hang angle. */
    private val settleLean = Runnable {
        if (isCarrying) {
            velX = 0f
            angle.animateTo(hangAngle, settings.spring(SettingsRegistry.MOVE_MOTION))
        }
    }

    /**
     * Picks [item] up from [source] with the finger at ([x], [y]); [fromHome] if it is a row of home.
     * [leave] runs once it moves. False if it can't be drawn.
     */
    fun start(item: SearchItem, source: View, x: Float, y: Float, fromHome: Boolean, leave: () -> Unit): Boolean {
        reset()
        val picture = home.picture(item) ?: return false
        this.item = item
        this.picture = picture
        this.fromHome = fromHome
        onLeave = leave
        isCarrying = true
        moved = false
        droppedOnSlot = false
        downX = x
        downY = y
        this.x = x
        this.y = y
        lastX = x
        lastMoveTime = SystemClock.uptimeMillis()
        velX = 0f
        source.getLocationInWindow(location)
        val s = home.rowScale
        grabX = ((x - location[0]) / s).coerceIn(0f, picture.width.toFloat())
        grabY = ((y - location[1]) / s).coerceIn(0f, picture.height.toFloat())
        hangAngle = hangDegrees(grabX, picture.width.toFloat())
        travel.snapTo(0f)
        angle.snapTo(0f)
        feel(Haptic.Lift)
        return true
    }

    /** The finger moved: from here on it is the card under it. */
    private fun rise() {
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        if (fromHome) {
            // The row itself comes up off home, as the menu held it.
            item?.let { home.endHint(it.id) }
            scale.snapTo(Globals.Motion.LIFT_SCALE)
            shown.snapTo(1f)
        } else {
            scale.snapTo(Globals.Motion.POPUP_SCALE_FROM)
            shown.snapTo(0f)
            shown.animateTo(1f, spec)
            scale.animateTo(Globals.Motion.LIFT_SCALE, spec)
        }
    }

    fun touch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val now = e.eventTime
                val dt = (now - lastMoveTime).coerceAtLeast(1L)
                val inst = (e.x - lastX) * MILLIS_PER_SECOND / dt
                velX = if (dt > VELOCITY_RESET_MS) inst else velX * (1f - VELOCITY_ALPHA) + inst * VELOCITY_ALPHA
                lastX = e.x
                lastMoveTime = now
                x = e.x
                y = e.y
                if (!moved && hypot(x - downX, y - downY) > touchSlop) {
                    moved = true
                    rise()
                    onLeave?.invoke()
                }
                if (moved) {
                    aim()
                    val h = picture?.height?.toFloat() ?: 0f
                    val lean = hangAngle + leanDegrees(velX, density, grabY, h)
                    angle.animateTo(lean, settings.spring(SettingsRegistry.MOVE_MOTION))
                    removeCallbacks(settleLean)
                    postDelayed(settleLean, SETTLE_LEAN_MS)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> drop()
            MotionEvent.ACTION_CANCEL -> {
                // Taken away by the system: put it back where it came from, nothing else.
                moved = false
                drop()
            }
        }
    }

    /** Where it would land now: a tick and a new gap when that changes. */
    private fun aim() {
        val item = item ?: return
        val next = home.slotAt(x, y)
        if (next == slot && slot != null) return
        if (next != slot) feel(Haptic.Step)
        slot = next
        home.hint(next, item.id.takeIf { it in groups })
        shown.animateTo(if (next == null) Globals.Alpha.DIMMED else 1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
    }

    private fun drop() {
        val item = item ?: return
        removeCallbacks(settleLean)
        isCarrying = false
        val slot = slot
        when {
            !moved -> reset()
            slot != null -> {
                droppedOnSlot = true
                groups.place(item.id, slot, home.isWide)
                home.endHint(item.id)
                land(item.id)
            }
            fromHome -> {
                droppedOnSlot = false
                groups.remove(item.id)
                fade()
            }
            else -> {
                droppedOnSlot = false
                home.endHint(null)
                fade()
            }
        }
    }

    private fun land(id: String) {
        landing = id
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        scale.animateTo(1f, spec)
        shown.animateTo(1f, spec)
        angle.animateTo(0f, spec)
        travel.animateTo(1f, spec)
    }

    private fun fade() {
        val spec = settings.spring(SettingsRegistry.MOVE_MOTION)
        scale.animateTo(Globals.Motion.POPUP_SCALE_FROM, spec)
        angle.animateTo(0f, spec)
        shown.animateTo(0f, spec)
    }

    private fun landed() {
        val id = landing ?: return
        if (travel.value < 1f) return
        val didDrop = droppedOnSlot
        if (didDrop) {
            feel(Haptic.Land)
            for (i in 0 until home.childCount) (home.getChildAt(i) as? GroupView)?.onLanded(id)
        }
        reset()
    }

    private fun faded() {
        if (!isCarrying && landing == null && shown.value <= 0f) reset()
    }

    /** Puts everything down at once (the launcher left, or a new carry began). */
    fun reset() {
        removeCallbacks(settleLean)
        if (item == null) return
        item = null
        picture?.recycle()
        picture = null
        isCarrying = false
        droppedOnSlot = false
        landing = null
        slot = null
        onLeave = null
        velX = 0f
        hangAngle = 0f
        travel.snapTo(0f)
        shown.snapTo(0f)
        angle.snapTo(0f)
        home.endHint(null)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val picture = picture ?: return
        if (!moved) return
        val s = home.rowScale * scale.value
        var left = x - grabX * s
        var top = y - grabY * s
        val id = landing
        if (id != null && home.rowBounds(id, target)) {
            val t = travel.value
            left += (target.left - left) * t
            top += (target.top - top) * t
        }
        val pivotX = left + grabX * s
        val pivotY = top + grabY * s
        paint.alpha = (shown.value.coerceIn(0f, 1f) * OPAQUE).toInt()
        val save = canvas.save()
        canvas.translate(pivotX, pivotY)
        val deg = angle.value
        if (abs(deg) > MIN_ANGLE) canvas.rotate(deg)
        canvas.scale(s, s)
        canvas.translate(-grabX, -grabY)
        canvas.drawBitmap(picture, 0f, 0f, paint)
        canvas.restoreToCount(save)
    }

    companion object {
        private const val PRECISION = 0.001f
        private const val ANGLE_PRECISION = 0.05f
        private const val MIN_ANGLE = 0.02f
        private const val OPAQUE = 255
        private const val MILLIS_PER_SECOND = 1000f

        /** Subtle resting droop when held off-centre horizontally (degrees). */
        private const val MAX_HANG_DEG = 2.5f

        /** Velocity-driven pendulum lean (degrees) and half-saturation speed (dp/s). */
        private const val MAX_LEAN_DEG = 8.5f
        private const val MAX_TOTAL_LEAN_DEG = 11f
        private const val LEAN_HALF_SPEED_DP = 900f
        private const val LEVER_BASE = 0.75f
        private const val LEVER_SPAN = 0.5f

        private const val VELOCITY_ALPHA = 0.35f
        private const val VELOCITY_RESET_MS = 80L
        private const val SETTLE_LEAN_MS = 48L

        /** Gravity hang angle (degrees) when a card of [width] is held at [grabX]: heavier far end droops. */
        internal fun hangDegrees(grabX: Float, width: Float): Float {
            if (width <= 0f) return 0f
            val offset = ((width * 0.5f - grabX) / (width * 0.5f)).coerceIn(-1f, 1f)
            return offset * MAX_HANG_DEG
        }

        /** Velocity-driven lean angle (degrees): moving right tilts bottom left (+deg), stronger when held higher. */
        internal fun leanDegrees(velPxPerSec: Float, density: Float, grabY: Float, height: Float): Float {
            val vDp = velPxPerSec / density.coerceAtLeast(1f)
            val norm = vDp / (abs(vDp) + LEAN_HALF_SPEED_DP)
            val lever = if (height > 0f) LEVER_BASE + LEVER_SPAN * (1f - (grabY / height).coerceIn(0f, 1f)) else 1f
            return (norm * MAX_LEAN_DEG * lever).coerceIn(-MAX_TOTAL_LEAN_DEG, MAX_TOTAL_LEAN_DEG)
        }
    }
}
