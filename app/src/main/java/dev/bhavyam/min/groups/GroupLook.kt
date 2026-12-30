package dev.bhavyam.min.groups

import dev.bhavyam.min.theme.ButtonVariant
import dev.bhavyam.min.theme.Fonts
import dev.bhavyam.min.theme.Tokens
import org.json.JSONObject

/**
 * How one group of home looks when it has a look of its own: the shape, size, spacing and typeface of
 * its rows. The colours stay home's, so whatever groups look like they are one palette. A group
 * without one wears the tokens' (as the first group always does, and search follows that one).
 */
data class GroupLook(
    val style: Int,
    val size: Float,
    val padX: Float,
    val padY: Float,
    val radius: Float,
    val font: Int,
) {
    /** [t] as this group wears it. */
    fun on(t: Tokens) = t.copy(appStyle = style, appSize = size, padX = padX, padY = padY, radius = radius, font = font)

    fun toJson(): JSONObject = JSONObject().put(STYLE, ButtonVariant.entries[style].id).put(SIZE, size.toDouble())
        .put(PAD_X, padX.toDouble()).put(PAD_Y, padY.toDouble()).put(RADIUS, radius.toDouble()).put(FONT, font)

    companion object {
        private const val STYLE = "style"
        private const val SIZE = "size"
        private const val PAD_X = "padX"
        private const val PAD_Y = "padY"
        private const val RADIUS = "radius"
        private const val FONT = "font"

        /** What the groups wear in [t]. */
        fun of(t: Tokens) = GroupLook(t.appStyle, t.appSize, t.padX, t.padY, t.radius, t.font)

        /** Null when there is none, or it can't be read whole. */
        fun fromJson(o: JSONObject?): GroupLook? {
            if (o == null || listOf(STYLE, SIZE, PAD_X, PAD_Y, RADIUS, FONT).any { o.optDouble(it).isNaN() }) return null
            fun f(key: String) = o.optDouble(key).toFloat()
            return GroupLook(
                style = ButtonVariant.placeOf(o.optInt(STYLE)),
                size = f(SIZE).coerceAtLeast(0f),
                padX = f(PAD_X).coerceIn(Tokens.PAD_X_MIN, Tokens.PAD_X_MAX),
                padY = f(PAD_Y).coerceIn(Tokens.PAD_Y_MIN, Tokens.PAD_Y_MAX),
                radius = f(RADIUS).coerceIn(0f, Tokens.RADIUS_MAX),
                font = o.optInt(FONT).coerceIn(0, Fonts.ALL.lastIndex),
            )
        }
    }
}
