package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.IconDrawable
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.search.Level
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.search.ChecklistView
import dev.bhavyam.min.widgets.OwnWidget
import dev.bhavyam.min.widgets.OwnWidgetView
import dev.bhavyam.min.widgets.Pick
import dev.bhavyam.min.widgets.Spans
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Anything search finds, as a card on the widgets page; its saved state is the result's id. A level
 * (brightness, a volume) is the whole card, dragged; a checklist (the tasks) ticks right there; a
 * photo fills it; anything else is its glyph and name, lit while it is on, and a tap does it.
 */
class ItemWidget(private val settings: SettingsStore) : OwnWidget {
    override val kind = "item"
    override val title = "From search"
    override val spans = Spans(2, 1, 1, 1, 8, 6)

    override fun create(context: Context): OwnWidgetView = ItemCard(context, settings)

    /** [item] as something to add: a list or a photo starts taller than the rest. */
    fun pick(item: SearchItem) = Pick.Own(this, item.id, item.title, spans.w, if (item.checklist != null || item.isPhoto) TALL else spans.h)

    companion object {
        private const val TALL = 2

        /** Where [item] comes among those offered: levels, then what is switched right there, then what only says how it is. */
        fun rank(item: SearchItem) = if (item.level != null) 0 else if (item.actions.any { !it.opens }) 1 else 2
    }
}

@SuppressLint("ViewConstructor")
private class ItemCard(context: Context, private val settings: SettingsStore) : LinearLayout(context), OwnWidgetView {

    private val app = MinApp.of(context)
    private var id = ""
    private var item: SearchItem? = null
    private var theme: Theme? = null

    /** Over a checklist: what it is, how much is left, and a plus. Touch it to add to the list. */
    private val plus = IconDrawable(Icons.plus)
    private val headingPress = PressDrawable(settings)
    private val heading = TextView(context).apply {
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        background = headingPress
        setOnClickListener { item?.let(::run) }
    }
    private val list = ChecklistView(context, settings)
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(list)
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wash = Paint()
    private val photo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val crop = Matrix()
    private val name = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fact = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var icon: IconDrawable? = null
    private var picture: Bitmap? = null
    private var pictureOf: String? = null
    private var nameText = ""
    private var factText = ""

    /** Where a level's fill ends, 0 … 1. */
    private val filled = Spring(PRECISION) { invalidate() }

    /** How lit a switch that is on is, and how pressed the card. */
    private val lit = Spring(PRECISION) { invalidate() }
    private val press = Spring(PRECISION) { invalidate() }

    private var downX = 0f
    private var downY = 0f
    private var sliding = false
    private var tapping = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    override val view: View get() = this

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun bind(state: String, save: (String) -> Unit) {
        id = state
        refresh()
    }

    override fun refresh() {
        val found = app.engine.find(id)
        if (found?.actions?.firstOrNull()?.glyph !== item?.actions?.firstOrNull()?.glyph || icon == null) {
            icon = found?.actions?.firstOrNull()?.let { IconDrawable(it.glyph) }
        }
        item = found
        contentDescription = found?.title
        val checks = found?.checklist
        heading.visibility = if (checks == null) GONE else VISIBLE
        scroll.visibility = heading.visibility
        list.bind(checks)
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        found?.level?.let { if (!sliding) filled.animateTo(it.value.coerceIn(0f, 1f), spec) }
        lit.animateTo(if (found?.isOn == true) 1f else 0f, spec)
        loadPhoto(found)
        write()
    }

    override fun applyTheme(theme: Theme) {
        val t = theme.atReadingSize
        this.theme = t
        name.typeface = t.strong
        name.textSize = t.em(Globals.Type.ROW)
        fact.typeface = t.regular
        fact.textSize = t.em(Globals.Type.DETAIL)
        heading.style(t, Globals.Type.DETAIL, t.muted)
        val pad = t.dp(Globals.Space.CARD_PAD_Y).toInt()
        val size = t.dp(Globals.Space.POPUP_ICON).toInt()
        plus.setBounds(0, 0, size, size)
        plus.style(t.muted)
        heading.setCompoundDrawablesRelative(null, null, plus, null)
        headingPress.color = t.pressed
        headingPress.radius = t.radiusInside(pad / 2f)
        heading.minHeight = size + pad
        setPadding(pad, pad / 2, pad, 0)
        list.applyTheme(t)
        shade()
        write()
    }

    private fun loadPhoto(item: SearchItem?) {
        val thumbnail = item?.takeIf { it.isPhoto }?.thumbnail
        if (thumbnail == null) {
            picture = null
            pictureOf = null
            return
        }
        if (pictureOf == item.id) return
        val wanted = item.id
        pictureOf = wanted
        app.background.execute {
            val made = thumbnail.load(app, Globals.Space.PHOTO_PX)
            post {
                if (pictureOf != wanted) return@post
                picture = made
                photo.shader = made?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                frame()
                invalidate()
            }
        }
    }

    /** What the card says, cut to its width. */
    private fun write() {
        val t = theme ?: return
        val item = item
        if (item?.checklist != null) {
            heading.text = listOfNotNull(item.title, item.detail).joinToString(" · ")
            return
        }
        val beside = if (isLow) t.dp(Globals.Space.ICON) + paddingLeft else 0f
        val room = (width - paddingLeft - paddingRight - beside).coerceAtLeast(0f)
        nameText = TextUtils.ellipsize(item?.title ?: MISSING, name, room, TextUtils.TruncateAt.END).toString()
        factText = TextUtils.ellipsize(item?.detail.orEmpty(), fact, room, TextUtils.TruncateAt.END).toString()
        invalidate()
    }

    /** Too low to hold the glyph above the words: it goes beside them. */
    private val isLow get() = theme?.let { height < it.dp(Globals.Space.WIDGET_ROW) * LOW } ?: true

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shade()
        frame()
        write()
    }

    /** The level's gradient spans the whole card, so filling more reveals more of it. */
    private fun shade() {
        val t = theme ?: return
        if (width > 0) fill.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, t.primary.gradientStart, t.primary.gradientEnd, Shader.TileMode.CLAMP)
    }

    /** The photo, cropped to fill the card. */
    private fun frame() {
        val b = picture ?: return
        val s = max(width / b.width.toFloat(), height / b.height.toFloat())
        crop.setScale(s, s)
        crop.postTranslate((width - b.width * s) / 2f, (height - b.height * s) / 2f)
        photo.shader?.setLocalMatrix(crop)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        val t = theme ?: return
        val item = item
        if (item?.checklist != null) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (picture != null) {
            canvas.drawRect(0f, 0f, w, h, photo)
        } else if (item?.level != null) {
            // The words turn to the fill's ink exactly where it reaches them.
            val end = w * filled.value.coerceIn(0f, 1f)
            words(canvas, t, if (item.detail == null) t.muted else t.text, t.muted)
            val save = canvas.save()
            canvas.clipRect(0f, 0f, end, h)
            canvas.drawRect(0f, 0f, w, h, fill)
            words(canvas, t, t.primary.on, t.primary.on)
            canvas.restoreToCount(save)
        } else {
            val on = lit.value.coerceIn(0f, 1f)
            if (on > 0f) {
                wash.color = Theme.withAlpha(t.primary.color, on)
                canvas.drawRect(0f, 0f, w, h, wash)
            }
            words(canvas, t, Theme.mix(if (item == null) t.muted else t.text, t.primary.on, on), Theme.mix(t.muted, t.primary.on, on))
        }
        val p = press.value.coerceIn(0f, 1f)
        if (p <= 0f) return
        wash.color = Theme.withAlpha(t.text, Globals.Alpha.PRESSED * p)
        canvas.drawRect(0f, 0f, w, h, wash)
    }

    /** The glyph, the name in [ink] and the fact under it in [quiet]. */
    private fun words(canvas: Canvas, t: Theme, ink: Int, quiet: Int) {
        name.color = ink
        fact.color = quiet
        val pad = paddingLeft
        val size = t.dp(Globals.Space.ICON).toInt()
        val nameH = name.descent() - name.ascent()
        val factH = if (factText.isEmpty()) 0f else fact.descent() - fact.ascent()
        val low = isLow
        val x = (if (low) pad * 2 + size else pad).toFloat()
        val top = if (low) (height - nameH - factH) / 2f else height - pad - nameH - factH
        icon?.let {
            it.style(ink)
            val y = if (low) (height - size) / 2 else pad
            it.setBounds(pad, y, pad + size, y + size)
            it.draw(canvas)
        }
        canvas.drawText(nameText, x, top - name.ascent(), name)
        if (factH > 0f) canvas.drawText(factText, x, top + nameH - fact.ascent(), fact)
    }

    // ---------------------------------------------------------------- touching it

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val item = item ?: return false
        if (item.checklist != null) return false
        val level = item.level
        val spec = settings.spring(SettingsRegistry.CONTROL_MOTION)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                sliding = false
                tapping = true
                if (level == null) press.animateTo(1f, spec)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(e.x - downX)
                val dy = abs(e.y - downY)
                if (dx > slop || dy > slop) {
                    tapping = false
                    press.animateTo(0f, spec)
                }
                if (level != null && !sliding && dx > slop && dx > dy) {
                    sliding = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (sliding && level != null) setTo(item, level, e.x)
            }
            MotionEvent.ACTION_UP -> {
                press.animateTo(0f, spec)
                if (tapping && level != null) setTo(item, level, e.x) else if (tapping) run(item)
                sliding = false
            }
            MotionEvent.ACTION_CANCEL -> {
                press.animateTo(0f, spec)
                sliding = false
            }
        }
        return true
    }

    /** What a screen reader's double tap does. */
    override fun performClick(): Boolean {
        item?.let(::run)
        return super.performClick()
    }

    private fun run(item: SearchItem) {
        feel(if (!item.isSwitch) Haptic.Do else if (item.isOn) Haptic.Off else Haptic.On)
        app.ui?.run(item, this)
        refresh()
    }

    /** The level goes to where the finger is, in its own steps. */
    private fun setTo(item: SearchItem, level: Level, x: Float) {
        var v = (x / width).coerceIn(0f, 1f)
        val steps = level.steps
        if (steps > 0) v = (v * steps).roundToInt() / steps.toFloat()
        if (v == filled.target) return
        if (!level.set(v)) {
            // The phone won't let min yet: what the item does opens the page that allows it.
            sliding = false
            tapping = false
            run(item)
            return
        }
        if (steps > 0) feel(Haptic.Step, LEAST_FELT + (1f - LEAST_FELT) * v)
        if (sliding) filled.snapTo(v) else filled.animateTo(v, settings.spring(SettingsRegistry.CONTROL_MOTION))
        write()
    }

    private companion object {
        const val PRECISION = 0.001f

        const val MISSING = "Not here any more"

        /** How strongly the lowest step of a level is felt, next to the highest. */
        const val LEAST_FELT = 0.4f

        /** A card lower than this many rows is too low to stack its glyph over its words. */
        const val LOW = 1.2f
    }
}
