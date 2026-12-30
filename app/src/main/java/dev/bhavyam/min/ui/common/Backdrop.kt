package dev.bhavyam.min.ui.common

import android.view.View
import dev.bhavyam.min.Globals

/**
 * What a layer over home (search, settings) does to it: as the layer comes forward, [behind] melts
 * into a glow of its own colours, the way a camera racks focus onto something nearer, and comes a
 * touch closer so its soft edges stay off the screen. Layers share one, each with a [Claim], so one
 * leaving while another arrives never fight over it.
 */
class Backdrop(private val behind: View) {

    private val claims = ArrayList<Claim>()
    private val focus = Defocus(behind, Globals.Motion.BACKDROP_BLUR * behind.resources.displayMetrics.density, Globals.Motion.BACKDROP_SATURATION)

    /** One layer's say in it: 0 it wants home sharp … 1 fully melted. */
    inner class Claim {
        internal var wanted = 0f

        fun set(progress: Float) {
            wanted = progress.coerceIn(0f, 1f)
            apply()
        }
    }

    fun claim() = Claim().also(claims::add)

    private fun apply() {
        var p = 0f
        for (i in claims.indices) p = maxOf(p, claims[i].wanted)
        focus.set(p)
        val scale = 1f + p * Globals.Motion.BACKDROP_CLOSER
        if (behind.width > 0 && behind.height > 0) {
            behind.pivotX = behind.width / 2f
            behind.pivotY = behind.height / 2f
        }
        behind.scaleX = scale
        behind.scaleY = scale
    }
}
