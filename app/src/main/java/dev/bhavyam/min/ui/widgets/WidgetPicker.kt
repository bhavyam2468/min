package dev.bhavyam.min.ui.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.FilterField
import dev.bhavyam.min.ui.common.MaxWidthLayout
import dev.bhavyam.min.ui.common.Sink
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.common.styleCaps
import dev.bhavyam.min.widgets.Cells
import dev.bhavyam.min.widgets.Maker
import dev.bhavyam.min.widgets.PhoneWidgets
import dev.bhavyam.min.widgets.Pick
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * Every widget there is to add, on a sheet over the page: min's own first, then each app's under its
 * name, all shown as they will look ([Previews]). Typing in the bar narrows them; touching one adds
 * it. The sheet goes the way it came: pull it down, or touch above it.
 */
@SuppressLint("ViewConstructor")
class WidgetPicker(
    context: Context,
    private val settings: SettingsStore,
    private val phone: PhoneWidgets,
    private val own: () -> List<Pick>,
    private val worker: Executor,
    private val onPick: (Pick) -> Unit,
) : FrameLayout(context), Themed {

    private var makers: List<Maker> = emptyList()
    private var shown: List<Maker> = emptyList()
    private var cells: Cells? = null
    private var theme: Theme? = null

    private val previews = Previews(context, phone, worker, this)
    private val rows = Rows()
    private val list = ListView(context).apply {
        divider = null
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        clipToPadding = false
        adapter = rows
        setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) = Unit
            override fun onScrollStateChanged(view: AbsListView, state: Int) {
                previews.paused = state == AbsListView.OnScrollListener.SCROLL_STATE_FLING
            }
        })
    }
    private val field = FilterField(context, "find a widget") { narrow() }
    private val fieldRow = MaxWidthLayout(context, Globals.Space.CONTENT_MAX_WIDTH).apply { addView(field) }
    private val shape = GradientDrawable()
    private val sheet = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = shape
        isClickable = true // a touch between the widgets is the sheet's, not the scrim's
        addView(list, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(fieldRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val scrim = ColorDrawable(Color.BLACK)

    var isOpen = false
        private set

    /** 0 below the screen … 1 up. */
    private val spring = Spring(PRECISION) { p ->
        sheet.translationY = maxOf(1f - p, 0f) * height
        scrim.alpha = (p.coerceIn(0f, 1f) * Globals.Alpha.SCRIM * OPAQUE).toInt()
        if (p <= 0f && !isOpen) {
            visibility = GONE
            makers = emptyList()
            field.set("")
            previews.clear(null)
        }
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fling = Globals.Motion.FLING_VELOCITY * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var pulling = false

    /** Pulled far enough that letting go sends it away. */
    private var past = false
    private var velocity: VelocityTracker? = null

    init {
        visibility = GONE
        background = scrim
        setOnClickListener { close() }
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val bottom = maxOf(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)
            (sheet.layoutParams as LayoutParams).topMargin = bars.top + dp(Globals.Space.WIDGET_GAP)
            sheet.requestLayout()
            sheet.setPadding(bars.left, 0, bars.right, bottom + dp(Globals.Space.FIELD_BOTTOM))
            insets
        }
    }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    /** Slides up with everything that fits a page of [cells]. */
    fun open(cells: Cells) {
        this.cells = cells
        isOpen = true
        visibility = VISIBLE
        previews.clear(theme)
        makers = listOf(Maker(MIN, own()))
        narrow()
        spring.animateTo(1f, settings.spring(SettingsRegistry.PAGE_MOTION))
        worker.execute {
            val apps = phone.makers(cells)
            post {
                if (!isOpen) return@post
                makers = makers.take(1) + apps
                narrow()
            }
        }
    }

    fun close(velocity: Float = 0f) {
        if (!isOpen) return
        isOpen = false
        field.leave()
        spring.animateTo(0f, settings.spring(SettingsRegistry.PAGE_MOTION), velocity)
    }

    /** Gone at once (the launcher went to the background). */
    fun reset() {
        isOpen = false
        field.leave()
        spring.snapTo(0f)
    }

    private fun narrow() {
        val query = field.query
        shown = makers.mapNotNull { it.matching(query) }.filter { it.picks.isNotEmpty() }
        rows.notifyDataSetChanged()
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        shape.setColor(theme.bg)
        val r = theme.radiusSurface
        shape.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        field.applyTheme(theme)
        val side = theme.dp(Globals.Space.EDGE).toInt()
        fieldRow.setPadding(side, theme.dp(Globals.Space.FIELD_BOTTOM).toInt(), side, 0)
        if (!isOpen) return
        previews.clear(theme)
        rows.notifyDataSetChanged()
    }

    // ---------------------------------------------------------------- pulling it down

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                pulling = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - downY
                if (dy > slop && dy > abs(e.x - downX) && !list.canScrollVertically(-1)) {
                    pulling = true
                    past = false
                    downY = e.y
                    velocity = VelocityTracker.obtain()
                }
            }
        }
        return pulling
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(e)
        velocity?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                spring.snapTo((1f - (e.y - downY) / height).coerceAtMost(1f))
                val now = spring.value < 1f - Globals.Motion.COMMIT_FRACTION
                if (now != past) feel(if (now) Haptic.Arm else Haptic.Disarm)
                past = now
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pulling = false
                val down = velocity?.run {
                    computeCurrentVelocity(MS_PER_SECOND)
                    yVelocity
                } ?: 0f
                velocity?.recycle()
                velocity = null
                if (down > fling || (down > -fling && past)) close(-down / height)
                else spring.animateTo(1f, settings.spring(SettingsRegistry.PAGE_MOTION), -down / height)
            }
        }
        return true
    }

    // ---------------------------------------------------------------- the list

    /** A row for each maker: its name, then its widgets side by side. */
    private inner class Rows : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, old: View?, parent: ViewGroup): View = (old as? Row ?: Row()).also { it.bind(shown[position]) }
    }

    private inner class Row : LinearLayout(context) {
        private val name = TextView(context)
        private val strip = LinearLayout(context)
        private val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }

        init {
            orientation = VERTICAL
            addView(name)
            addView(scroll)
        }

        fun bind(maker: Maker) {
            val theme = theme ?: return
            val side = theme.dp(Globals.Space.EDGE).toInt()
            name.text = maker.name
            name.styleCaps(theme, Globals.Type.SECTION)
            name.setPadding(side, theme.dp(Globals.Space.SECTION_TOP).toInt(), side, theme.dp(Globals.Space.SECTION_BOTTOM).toInt())
            strip.setPadding(side, 0, side - theme.dp(Globals.Space.WIDGET_GAP).toInt(), 0)
            while (strip.childCount < maker.picks.size) strip.addView(Tile())
            for (i in 0 until strip.childCount) {
                val tile = strip.getChildAt(i) as Tile
                tile.visibility = if (i < maker.picks.size) VISIBLE else GONE
                if (i < maker.picks.size) tile.bind(maker.picks[i], theme)
            }
            scroll.scrollTo(0, 0)
        }
    }

    /** One widget: how it will look, then what it is called and how many cells it takes. */
    private inner class Tile : LinearLayout(context), Previews.Tile {
        private val picture = Miniature(context, settings)
        private val title = TextView(context).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        private val size = TextView(context)
        private val sink = Sink(this, settings)
        private var pick: Pick? = null

        init {
            orientation = VERTICAL
            addView(picture, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(title)
            addView(size)
            setOnClickListener {
                feel(Haptic.Do)
                pick?.let(onPick)
            }
        }

        fun bind(pick: Pick, theme: Theme) {
            val cells = cells ?: return
            this.pick = pick
            val gap = theme.dp(Globals.Space.WIDGET_GAP).toInt()
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = gap }
            val w = cells.width(pick.w)
            val h = cells.height(pick.h)
            val scale = minOf(SCALE, theme.dp(PICTURE_DP) / h)
            picture.reserve(w, h, scale, theme)
            title.text = pick.title
            title.style(theme, Globals.Type.DETAIL)
            title.maxWidth = maxOf(w * scale, theme.dp(NAME_DP)).toInt()
            title.setPadding(0, gap / 2, 0, 0)
            size.text = "${pick.w} × ${pick.h}"
            size.style(theme, Globals.Type.CHIP, theme.muted)
            previews.of(pick, this)?.let { picture.show(it, bare = pick is Pick.Phone, animate = false) }
        }

        override fun show(pick: Pick, preview: View) {
            if (pick === this.pick) picture.show(preview, bare = pick is Pick.Phone, animate = true)
        }

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            sink.set(pressed)
        }
    }

    private companion object {
        const val MIN = "min"
        const val PRECISION = 0.0005f
        const val OPAQUE = 255
        const val MS_PER_SECOND = 1000

        /** Widgets are shown at this share of their real size, or smaller when that would be taller than this (dp). */
        const val SCALE = 0.6f
        const val PICTURE_DP = 168f

        /** The least width (dp) a small widget's name gets. */
        const val NAME_DP = 96f
    }
}
