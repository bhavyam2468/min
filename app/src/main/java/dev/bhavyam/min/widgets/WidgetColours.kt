package dev.bhavyam.min.widgets

import android.R.color.*
import android.content.Context
import android.content.res.Configuration
import android.util.SparseIntArray
import android.view.ContextThemeWrapper
import dev.bhavyam.min.theme.Oklch
import dev.bhavyam.min.theme.Theme
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * min's palette in the phone's own colour names. Apps' widgets that follow the phone's colours
 * (Material You) then wear min's instead, and its light or dark, so they look at home beside min's
 * own. Widgets with fixed colours keep them.
 */
object WidgetColours {

    /** The phone's five palettes, each from white (tone 0) to black (tone 1000). */
    private val ACCENT = intArrayOf(system_accent1_0, system_accent1_10, system_accent1_50, system_accent1_100, system_accent1_200, system_accent1_300, system_accent1_400, system_accent1_500, system_accent1_600, system_accent1_700, system_accent1_800, system_accent1_900, system_accent1_1000)
    private val QUIET = intArrayOf(system_accent2_0, system_accent2_10, system_accent2_50, system_accent2_100, system_accent2_200, system_accent2_300, system_accent2_400, system_accent2_500, system_accent2_600, system_accent2_700, system_accent2_800, system_accent2_900, system_accent2_1000)
    private val OTHER = intArrayOf(system_accent3_0, system_accent3_10, system_accent3_50, system_accent3_100, system_accent3_200, system_accent3_300, system_accent3_400, system_accent3_500, system_accent3_600, system_accent3_700, system_accent3_800, system_accent3_900, system_accent3_1000)
    private val GREY = intArrayOf(system_neutral1_0, system_neutral1_10, system_neutral1_50, system_neutral1_100, system_neutral1_200, system_neutral1_300, system_neutral1_400, system_neutral1_500, system_neutral1_600, system_neutral1_700, system_neutral1_800, system_neutral1_900, system_neutral1_1000)
    private val TINTED = intArrayOf(system_neutral2_0, system_neutral2_10, system_neutral2_50, system_neutral2_100, system_neutral2_200, system_neutral2_300, system_neutral2_400, system_neutral2_500, system_neutral2_600, system_neutral2_700, system_neutral2_800, system_neutral2_900, system_neutral2_1000)
    private val TONES = intArrayOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)

    /** The quieter accents' vividness, and the third one's turn of hue, next to the apps' colour. */
    private const val QUIET_SHARE = 0.4f
    private const val OTHER_SHARE = 0.7f
    private const val OTHER_TURN = 40f
    private const val TINTED_SHARE = 1.5f

    /** The greys' vividness on the most colourful home. */
    private const val GREY_CHROMA = 0.06f

    /** Every one of the phone's palette colours, as [theme] would have it. */
    fun of(theme: Theme): SparseIntArray {
        val t = theme.tokens
        val out = SparseIntArray(TONES.size * 5)
        fun fill(ids: IntArray, chroma: Float, hue: Float) {
            for (i in ids.indices) out.put(ids[i], Oklch.toArgb(lightness(TONES[i]), chroma, hue))
        }
        fill(ACCENT, t.chroma, t.hue)
        fill(QUIET, t.chroma * QUIET_SHARE, t.hue)
        fill(OTHER, t.chroma * OTHER_SHARE, t.hue + OTHER_TURN)
        fill(GREY, t.sat * GREY_CHROMA, t.hue)
        fill(TINTED, t.sat * GREY_CHROMA * TINTED_SHARE, t.hue)
        return out
    }

    /** [context] as light or dark as [theme], which is how a widget made with it draws itself. */
    fun dressed(context: Context, theme: Theme): Context = ContextThemeWrapper(context, 0).apply {
        applyOverrideConfiguration(
            Configuration().apply { uiMode = if (theme.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO },
        )
    }

    /** The phone's tone (0 white … 1000 black, evenly to the eye) as OKLCH lightness. */
    private fun lightness(tone: Int): Float {
        val l = 100f - tone / 10f
        val y = if (l > 8f) ((l + 16f) / 116f).pow(3) else l / 903.3f
        return cbrt(y)
    }
}
