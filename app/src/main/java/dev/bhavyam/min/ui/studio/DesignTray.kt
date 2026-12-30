package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.SavedDesign
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.theme.Tokens
import dev.bhavyam.min.ui.common.ThumbDrawable
import dev.bhavyam.min.ui.common.Themed

/**
 * Floating horizontal swatch strip for saved home designs, branching sideways out of the `Designs`
 * button in [ToolPuck]. Each tile wears its own saved design's background colour, ink/accent dot,
 * the photo behind it, and corner radius — tap a swatch to morph home into it, hold it to share or
 * remove it, tap `+` to keep the current look. Never shifts home's layout and uses no dialogs or dropdowns.
 */
@SuppressLint("ViewConstructor")
class DesignTray(
    context: Context,
    settings: SettingsStore,
    private val fonts: Fonts,
    private val onPick: (SavedDesign) -> Unit,
    private val onSave: () -> Unit,
    /** The design at this place is held, by its tile. */
    private val onHold: (Int, View) -> Unit,
    /** Finds a kept photo by its name, small, and hands it over once it is read. */
    private val photoOf: (String, (Bitmap) -> Unit) -> Unit,
) : SideTray(context, settings), Themed {

    private val saveButton = ToolButton(context, Icons.plus, null, "Save design", settings).apply {
        setOnClickListener {
            feel(Haptic.Do)
            onSave()
        }
    }
    private val swatches = ArrayList<SwatchView>()
    private val photos = HashMap<String, Bitmap>()
    private var theme: Theme? = null
    private var designs: List<SavedDesign> = emptyList()
    private var activeIndex = -1

    /** Refresh the strip's saved designs and highlight [active] (−1 if current look is unsaved). */
    fun setDesigns(list: List<SavedDesign>, active: Int) {
        designs = list
        activeIndex = active
        rebuild()
    }

    /** `+` sits closest to the puck's Designs button, so saving is one short thumb move; saved designs fan out inward from it (newest closest). */
    override fun fill() {
        while (swatches.size < designs.size) swatches += SwatchView()
        if (!openLeft) addToStrip(saveButton)
        val order = if (openLeft) designs.indices else designs.indices.reversed()
        for (i in order) {
            val tile = swatches[i]
            tile.bind(designs[i], i, selected = i == activeIndex)
            theme?.let { tile.applyTheme(it) }
            addToStrip(tile)
        }
        if (openLeft) addToStrip(saveButton)
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        saveButton.applyTheme(theme)
        for (i in 0 until designs.size) swatches[i].applyTheme(theme)
    }

    /**
     * One saved design preview tile: painted with that design's own background colour, corner
     * radius, and an inner dot wearing its accent/ink colour. Sinks on press like [ToolButton].
     */
    private inner class SwatchView : View(context) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val rect = RectF()
        private val sink = Spring(SINK_PRECISION) { scaleX = it; scaleY = it }.also { it.snapTo(1f) }

        private var boundDesign: SavedDesign? = null
        private var previewTokens: Tokens? = null
        private var index = -1
        private var selected = false
        private var cornerRadius = Float.MAX_VALUE
        private var photo: ThumbDrawable? = null

        init {
            isClickable = true
            isLongClickable = true
            setOnClickListener {
                val d = boundDesign ?: return@setOnClickListener
                feel(Haptic.Step)
                onPick(d)
            }
            setOnLongClickListener {
                if (index < 0) return@setOnLongClickListener false
                feel(Haptic.Lift)
                onHold(index, this)
                true
            }
        }

        fun bind(design: SavedDesign, i: Int, selected: Boolean) {
            this.boundDesign = design
            this.index = i
            this.selected = selected
            val tokens = design.tokens
            if (previewTokens != tokens) {
                previewTokens = tokens
                val preview = Theme.derive(tokens, fonts, resources.displayMetrics)
                bgPaint.color = preview.bg
                dotPaint.color = if (tokens.chroma > CHROMA_EPSILON) preview.primary.ink else preview.text
                cornerRadius = preview.radiusField
            }
            photo = null
            design.photo?.let(::picture)
            contentDescription = "Saved design ${i + 1}"
            theme?.let(::applyTheme)
            invalidate()
        }

        private fun picture(name: String) {
            photos[name]?.let {
                photo = ThumbDrawable(it)
                return
            }
            photoOf(name) { found ->
                photos[name] = found
                if (boundDesign?.photo == name) {
                    photo = ThumbDrawable(found)
                    invalidate()
                }
            }
        }

        fun applyTheme(theme: Theme) {
            ringPaint.color = if (selected) theme.text else Theme.withAlpha(theme.text, RING_ALPHA)
            ringPaint.strokeWidth = theme.dp(if (selected) SELECTED_RING_DP else IDLE_RING_DP)
            invalidate()
        }

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            sink.animateTo(if (pressed) PRESSED_SCALE else 1f, settings.spring(SettingsRegistry.CONTROL_MOTION))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val s = (Globals.Space.TOOL * d).toInt()
            setMeasuredDimension(s, s)
        }

        override fun onDraw(canvas: Canvas) {
            val inset = ringPaint.strokeWidth / 2f
            rect.set(inset, inset, width - inset, height - inset)
            val r = minOf(cornerRadius, rect.height() / 2f)
            canvas.drawRoundRect(rect, r, r, bgPaint)
            photo?.let {
                it.radius = r
                it.setBounds(0, 0, width, height)
                it.draw(canvas)
            }
            canvas.drawRoundRect(rect, r, r, ringPaint)
            canvas.drawCircle(width / 2f, height / 2f, DOT_RADIUS_DP * d, dotPaint)
        }
    }

    private companion object {
        const val SINK_PRECISION = 0.0005f
        const val PRESSED_SCALE = 0.94f
        const val RING_ALPHA = 0.22f
        const val IDLE_RING_DP = 1f
        const val SELECTED_RING_DP = 2f
        const val DOT_RADIUS_DP = 5f
        const val CHROMA_EPSILON = 0.01f
    }
}
