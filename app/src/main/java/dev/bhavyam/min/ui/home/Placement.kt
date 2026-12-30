package dev.bhavyam.min.ui.home

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Where blocks sit inside home's box. Pure, so the editor can ask "what if this block went
 * there?" for every anchor without moving anything.
 *
 * Anchor points are fixed fractions of the box. A block puts its centre on its anchor, held inside
 * the box: on an edge point its edge meets the box's edge, so the points never move, whatever the
 * blocks' sizes. [Req.alignX] and [Req.alignY] say which way its content leans.
 *
 * Blocks are resolved in order. One that would touch an earlier block (closer than [gap]) steps
 * aside: pushed vertically away from it or, if there is no room for that, onto the free grid dot
 * nearest its own. Only when there is none is it shrunk ([Out.fit], down to [MIN_FIT]) until it
 * clears. Every block ends up inside the box. The editor lets a moved block push others, but never
 * shrink them; that only happens when the screen changes (rotation, font size).
 */
object Placement {

    /**
     * One block's request: its size, and its anchor point as fractions of the box ([fx], [fy]) with
     * how far into the block that point is ([alignX], [alignY]: 0 left/top · ½ centre · 1 right/bottom).
     * [inset] lets text, not padding, meet the box's side edges.
     */
    class Req(
        var width: Float = 0f, var height: Float = 0f, var inset: Float = 0f,
        var fx: Float = 0f, var fy: Float = 0f, var alignX: Float = 0f, var alignY: Float = 0f,
    )

    /** The resolved block: [rect] is where it is drawn, [fit] the scale (≤ 1) it is drawn at. */
    class Out {
        val rect = Box()
        var fit = 1f
    }

    /** A rectangle; Placement's own so it stays plain Kotlin (and unit-testable off the device). */
    class Box(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
        val width get() = right - left
        val height get() = bottom - top
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
        val isEmpty get() = left >= right || top >= bottom

        fun set(l: Float, t: Float, r: Float, b: Float) {
            left = l
            top = t
            right = r
            bottom = b
        }

        fun set(o: Box) = set(o.left, o.top, o.right, o.bottom)

        fun offset(dx: Float, dy: Float) = set(left + dx, top + dy, right + dx, bottom + dy)
    }

    const val MIN_FIT = 0.5f
    private const val FIT_STEPS = 8
    private const val CENTRE = 0.5f

    private val scratch = Box()

    /** Resolves [count] blocks of [reqs] into [outs], in order; [across] × [down] are the grid's dots (0: none to step aside to). */
    fun resolve(box: Box, gap: Float, reqs: Array<Req>, outs: Array<Out>, count: Int = reqs.size, across: Int = 0, down: Int = 0) {
        for (i in 0 until count) {
            val req = reqs[i]
            val out = outs[i]
            val most = largestFit(box, req)
            if (tryAt(box, gap, req, most, outs, i, out.rect)) {
                out.fit = most
                continue
            }
            if (most == 1f && toNearestDot(box, gap, req, outs, i, across, down, out.rect)) {
                out.fit = 1f
                continue
            }
            var lo = MIN_FIT
            var hi = most
            var found = false
            repeat(FIT_STEPS) {
                val mid = (lo + hi) / 2f
                if (tryAt(box, gap, req, mid, outs, i, scratch)) {
                    lo = mid
                    found = true
                } else {
                    hi = mid
                }
            }
            out.fit = if (found) lo else MIN_FIT
            tryAt(box, gap, req, out.fit, outs, i, out.rect)
        }
    }

    /**
     * True if the block [req] can sit at its anchor at full size without being pushed or shrunk,
     * given the first [count] already-resolved [placed] blocks.
     */
    fun isFree(box: Box, gap: Float, req: Req, placed: Array<Out>, count: Int): Boolean {
        if (largestFit(box, req) < 1f) return false
        at(box, req, 1f, scratch)
        return clear(scratch, gap, placed, count)
    }

    /** Puts [req] on the free dot nearest its own spot; false if there is none. */
    private fun toNearestDot(box: Box, gap: Float, req: Req, placed: Array<Out>, count: Int, across: Int, down: Int, out: Box): Boolean {
        val ownX = req.fx
        val ownY = req.fy
        var least = Float.MAX_VALUE
        for (j in 0 until down) for (i in 0 until across) {
            req.fx = i / (across - 1f)
            req.fy = j / (down - 1f)
            val away = hypot((req.fx - ownX) * box.width, (req.fy - ownY) * box.height)
            if (away < least && isFree(box, gap, req, placed, count)) {
                least = away
                out.set(scratch)
            }
        }
        req.fx = ownX
        req.fy = ownY
        return least < Float.MAX_VALUE
    }

    /** Where [req] sits at full size with nothing else on home. */
    fun place(box: Box, req: Req, out: Box) = at(box, req, 1f, out)

    /** Where an anchor point is, from its fractions of the box. */
    fun anchorX(box: Box, fx: Float) = box.left + box.width * fx
    fun anchorY(box: Box, fy: Float) = box.top + box.height * fy

    /** The largest fit (≤ 1) at which the block fits inside the box at all. */
    private fun largestFit(box: Box, req: Req): Float {
        var fit = 1f
        if (req.width > 0f) fit = min(fit, (box.width + insetRoom(req)) / req.width)
        if (req.height > 0f) fit = min(fit, box.height / req.height)
        return fit.coerceIn(MIN_FIT, 1f)
    }

    private fun insetRoom(req: Req) = if (req.alignX == CENTRE) 0f else req.inset * 2f

    /** Places at the anchor, pushes clear of [placed], keeps it in the box. False if it still touches. */
    private fun tryAt(box: Box, gap: Float, req: Req, fit: Float, placed: Array<Out>, count: Int, out: Box): Boolean {
        at(box, req, fit, out)
        // Pushing can land on another block; one pass per earlier block settles any chain.
        repeat(count) {
            val dy = push(out, req.alignY, gap, placed, count)
            if (dy == 0f) return true
            out.offset(0f, dy)
            keepInside(box, out, req.inset * fit)
        }
        return clear(out, gap, placed, count)
    }

    private fun at(box: Box, req: Req, fit: Float, out: Box) {
        val w = req.width * fit
        val h = req.height * fit
        // The block's centre on its point; near an edge it is held inside the box, where text-only
        // rows hang their padding outside it, so the text itself lines up with the edge.
        val left = anchorX(box, req.fx) - w / 2f
        val top = anchorY(box, req.fy) - h / 2f
        out.set(left, top, left + w, top + h)
        keepInside(box, out, req.inset * fit)
    }

    /** How far [r] must move vertically to clear every earlier block it touches (0 if none). */
    private fun push(r: Box, alignY: Float, gap: Float, placed: Array<Out>, count: Int): Float {
        var down = 0f
        var up = 0f
        for (j in 0 until count) {
            val o = placed[j].rect
            if (!touches(r, o, gap)) continue
            val goDown = if (r.centerY == o.centerY) alignY < 1f else r.centerY > o.centerY
            if (goDown) down = max(down, o.bottom + gap - r.top) else up = max(up, r.bottom + gap - o.top)
        }
        return if (down > 0f) down else -up
    }

    private fun clear(r: Box, gap: Float, placed: Array<Out>, count: Int): Boolean {
        for (j in 0 until count) if (touches(r, placed[j].rect, gap)) return false
        return true
    }

    private fun touches(a: Box, b: Box, gap: Float): Boolean {
        if (a.isEmpty || b.isEmpty) return false
        return a.left < b.right + gap && b.left < a.right + gap && a.top < b.bottom + gap && b.top < a.bottom + gap
    }

    /** Back inside the box; sides may overhang by [inset] (padding around text-only rows). */
    private fun keepInside(box: Box, r: Box, inset: Float) {
        if (r.right > box.right + inset) r.offset(box.right + inset - r.right, 0f)
        if (r.left < box.left - inset) r.offset(box.left - inset - r.left, 0f)
        if (r.bottom > box.bottom) r.offset(0f, box.bottom - r.bottom)
        if (r.top < box.top) r.offset(0f, box.top - r.top)
    }
}
