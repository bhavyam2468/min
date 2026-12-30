package dev.bhavyam.min.icons

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF

/** An icon that turns into the next one, stroke by stroke ([Morph]): [to] says which, [at] how far along it is. */
class MorphDrawable {

    private val stroke = IconDrawable.stroke()
    private val shapes = HashMap<Icons.Icon, List<Morph.Stroke>>()
    private var icon: Icons.Icon? = null
    private var ways: List<Morph.Way> = emptyList()
    private var progress = 1f
    private val path = Path()

    /** Starts turning into [next], from however it looks right now. */
    fun to(next: Icons.Icon) {
        if (next === icon) return
        val target = shapeOf(next)
        val now = if (progress >= 1f || ways.isEmpty()) icon?.let(::shapeOf) else ways.map { Morph.Stroke(mixed(it), closed = false) }
        ways = if (now == null) emptyList() else Morph.ways(now, target)
        icon = next
        progress = 0f
    }

    /** [p] 0 the last icon … 1 this one; a little past either end carries on the same way. */
    fun at(p: Float) {
        progress = p
    }

    fun draw(canvas: Canvas, bounds: RectF, color: Int) {
        val shown = icon ?: return
        stroke.color = color
        val save = canvas.save()
        canvas.translate(bounds.left, bounds.top)
        canvas.scale(bounds.width() / IconDrawable.GRID, bounds.height() / IconDrawable.GRID)
        if (progress == 1f || ways.isEmpty()) {
            for (i in shown.paths.indices) canvas.drawPath(shown.paths[i], stroke)
        } else {
            for (i in ways.indices) {
                val a = ways[i].from
                val b = ways[i].to
                path.rewind()
                path.moveTo(a[0] + (b[0] - a[0]) * progress, a[1] + (b[1] - a[1]) * progress)
                for (k in 1 until Morph.POINTS) {
                    val x = 2 * k
                    path.lineTo(a[x] + (b[x] - a[x]) * progress, a[x + 1] + (b[x + 1] - a[x + 1]) * progress)
                }
                canvas.drawPath(path, stroke)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun mixed(way: Morph.Way) = FloatArray(2 * Morph.POINTS) { way.from[it] + (way.to[it] - way.from[it]) * progress }

    private fun shapeOf(icon: Icons.Icon) = shapes.getOrPut(icon) {
        val out = ArrayList<Morph.Stroke>()
        val measure = PathMeasure()
        val at = FloatArray(2)
        for (p in icon.paths) {
            measure.setPath(p, false)
            do {
                if (measure.length <= 0f) continue
                val xy = FloatArray(2 * Morph.POINTS)
                for (i in 0 until Morph.POINTS) {
                    measure.getPosTan(measure.length * i / (Morph.POINTS - 1), at, null)
                    xy[2 * i] = at[0]
                    xy[2 * i + 1] = at[1]
                }
                out += Morph.Stroke(xy, measure.isClosed)
            } while (measure.nextContour())
        }
        out
    }
}
