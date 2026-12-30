package dev.bhavyam.min.theme

import kotlin.math.roundToInt

/**
 * Where a block sits on home: a point of the grid, as fractions across ([fx]) and down ([fy]) the
 * safe box. Fractions, not grid indices, so changing how many dots the grid has never moves anything.
 *
 * A block's centre sits on its point (held inside home's box near an edge). The side its content
 * lines up to follows the point: left/top third → left/top, middle third → centre, right/bottom
 * third → right/bottom.
 */
data class Anchor(val fx: Float, val fy: Float) {

    /** 0 left · 1 centre · 2 right. */
    val column get() = third(fx)

    /** 0 top · 1 middle · 2 bottom. */
    val row get() = third(fy)

    /** How far into the block (0..1) its point on the anchor is, across and down. */
    val alignX get() = column / 2f
    val alignY get() = row / 2f

    /** Off the grid, flush on the screen's bottom edge: only Music Mode's player goes there. */
    val isDock get() = this == Dock

    /** "fx,fy" — how anchors are saved. */
    fun encode() = if (isDock) DOCK else "${round(fx)},${round(fy)}"

    companion object {
        val TopLeft = Anchor(0f, 0f)
        val BottomLeft = Anchor(0f, 1f)

        /** Below every row of dots. */
        val Dock = Anchor(0.5f, 2f)

        /** A saved anchor: "fx,fy", the dock, or one of the old nine names (TopLeft, Center, BottomRight…). */
        fun decode(raw: String?): Anchor? {
            if (raw.isNullOrEmpty()) return null
            if (raw == DOCK) return Dock
            val parts = raw.split(',')
            if (parts.size == 2) {
                val x = parts[0].toFloatOrNull() ?: return null
                val y = parts[1].toFloatOrNull() ?: return null
                return Anchor(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            val i = LEGACY.indexOf(raw)
            return if (i < 0) null else Anchor((i % 3) / 2f, (i / 3) / 2f)
        }

        private const val DOCK = "dock"
        private val LEGACY = listOf("TopLeft", "Top", "TopRight", "Left", "Center", "Right", "BottomLeft", "Bottom", "BottomRight")
        private const val THIRD_LOW = 0.3f
        private const val THIRD_HIGH = 0.7f
        private const val PRECISION = 1000f

        private fun third(f: Float) = if (f <= THIRD_LOW) 0 else if (f >= THIRD_HIGH) 2 else 1
        private fun round(f: Float) = (f * PRECISION).roundToInt() / PRECISION
    }
}
