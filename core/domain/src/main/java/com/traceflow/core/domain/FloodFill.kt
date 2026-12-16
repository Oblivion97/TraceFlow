package com.traceflow.core.domain

import kotlin.math.abs
import kotlin.math.max

/**
 * The area a fill-bucket tap covers (P2-04).
 * [core] pixels match the tapped colour and are painted normally; [edge] pixels are the 1 px rim of
 * the surrounding lines, painted *under* them so no light halo is left along anti-aliased edges.
 * Bounds are inclusive-exclusive: [left], [top] to [right], [bottom].
 */
class FillRegion(
    val width: Int,
    val core: BooleanArray,
    val edge: BooleanArray,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val isEmpty: Boolean get() = right <= left || bottom <= top

    fun isFilled(
        x: Int,
        y: Int,
    ): Boolean = core[y * width + x] || edge[y * width + x]
}

/** Pure flood fill on ARGB pixels, with colour tolerance and gap closing. */
object FloodFill {
    const val MAX_TOLERANCE = 100
    const val MAX_GAP = 10

    /**
     * @param pixels non-premultiplied ARGB, row-major, [w] x [h]
     * @param tolerance 0 (exact colour) to 100 (anything)
     * @param gapClose openings in lines up to about 2 x this many pixels are treated as closed
     */
    fun region(
        pixels: IntArray,
        w: Int,
        h: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Int,
        gapClose: Int,
    ): FillRegion {
        require(pixels.size == w * h) { "pixels must be $w x $h" }
        require(seedX in 0 until w && seedY in 0 until h) { "seed outside the image" }
        val n = w * h
        val seed = normalize(pixels[seedY * w + seedX])
        val tol = tolerance.coerceIn(0, MAX_TOLERANCE) * 255 / MAX_TOLERANCE
        val fillable = BooleanArray(n) { distance(normalize(pixels[it]), seed) <= tol }

        var gap = gapClose.coerceIn(0, MAX_GAP)
        var core: BooleanArray
        while (true) {
            // Grow the lines by `gap` so small openings close, then fill what is left from the seed.
            val allowed = if (gap == 0) fillable else shrink(fillable, w, h, gap)
            if (allowed[seedY * w + seedX]) {
                core = scanlineFill(allowed, w, h, seedX, seedY)
                if (gap > 0) core = growWithin(core, fillable, w, h, gap)
                break
            }
            // The tap was closer to a line than the gap size: try a smaller gap rather than doing nothing.
            gap--
        }
        val edge = rim(core, fillable, w, h)
        return bounded(w, h, core, edge)
    }

    /** Transparent pixels all count as the same colour whatever their RGB. */
    private fun normalize(c: Int): Int = if ((c ushr 24) == 0) 0 else c

    private fun distance(
        a: Int,
        b: Int,
    ): Int {
        var d = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            d = max(d, abs(((a ushr shift) and 0xFF) - ((b ushr shift) and 0xFF)))
        }
        return d
    }

    /**
     * Chessboard distance (in px) from every pixel to the nearest pixel where [source] is true,
     * capped at [cap]. Two passes, linear time.
     */
    private fun distanceTo(
        source: BooleanArray,
        w: Int,
        h: Int,
        cap: Int,
    ): IntArray {
        val inf = cap + 1
        val d = IntArray(w * h) { if (source[it]) 0 else inf }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                var v = d[i]
                if (v == 0) continue
                if (x > 0) v = minOf(v, d[i - 1] + 1)
                if (y > 0) {
                    v = minOf(v, d[i - w] + 1)
                    if (x > 0) v = minOf(v, d[i - w - 1] + 1)
                    if (x < w - 1) v = minOf(v, d[i - w + 1] + 1)
                }
                d[i] = v
            }
        }
        for (y in h - 1 downTo 0) {
            for (x in w - 1 downTo 0) {
                val i = y * w + x
                var v = d[i]
                if (v == 0) continue
                if (x < w - 1) v = minOf(v, d[i + 1] + 1)
                if (y < h - 1) {
                    v = minOf(v, d[i + w] + 1)
                    if (x < w - 1) v = minOf(v, d[i + w + 1] + 1)
                    if (x > 0) v = minOf(v, d[i + w - 1] + 1)
                }
                d[i] = v
            }
        }
        return d
    }

    /** Fillable pixels farther than [r] from any non-fillable pixel. */
    private fun shrink(
        fillable: BooleanArray,
        w: Int,
        h: Int,
        r: Int,
    ): BooleanArray {
        val barrier = BooleanArray(fillable.size) { !fillable[it] }
        val d = distanceTo(barrier, w, h, r)
        return BooleanArray(fillable.size) { fillable[it] && d[it] > r }
    }

    /** [region] grown by [r] px, but only onto fillable pixels (so it reaches the lines again). */
    private fun growWithin(
        region: BooleanArray,
        fillable: BooleanArray,
        w: Int,
        h: Int,
        r: Int,
    ): BooleanArray {
        val d = distanceTo(region, w, h, r)
        return BooleanArray(region.size) { fillable[it] && d[it] <= r }
    }

    /** Line pixels touching the filled area (8-neighbourhood). */
    private fun rim(
        core: BooleanArray,
        fillable: BooleanArray,
        w: Int,
        h: Int,
    ): BooleanArray {
        val d = distanceTo(core, w, h, 1)
        return BooleanArray(core.size) { !fillable[it] && d[it] == 1 }
    }

    private fun scanlineFill(
        allowed: BooleanArray,
        w: Int,
        h: Int,
        sx: Int,
        sy: Int,
    ): BooleanArray {
        val out = BooleanArray(allowed.size)
        val stack = ArrayDeque<Int>()
        stack.addLast(sy * w + sx)
        while (stack.isNotEmpty()) {
            val start = stack.removeLast()
            val y = start / w
            var x = start % w
            if (out[start]) continue
            while (x > 0 && allowed[y * w + x - 1] && !out[y * w + x - 1]) x--
            var spanUp = false
            var spanDown = false
            while (x < w && allowed[y * w + x] && !out[y * w + x]) {
                val i = y * w + x
                out[i] = true
                if (y > 0) {
                    val up = allowed[i - w] && !out[i - w]
                    if (up && !spanUp) stack.addLast(i - w)
                    spanUp = up
                }
                if (y < h - 1) {
                    val down = allowed[i + w] && !out[i + w]
                    if (down && !spanDown) stack.addLast(i + w)
                    spanDown = down
                }
                x++
            }
        }
        return out
    }

    private fun bounded(
        w: Int,
        h: Int,
        core: BooleanArray,
        edge: BooleanArray,
    ): FillRegion {
        var left = w
        var top = h
        var right = 0
        var bottom = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                if (core[i] || edge[i]) {
                    if (x < left) left = x
                    if (x >= right) right = x + 1
                    if (y < top) top = y
                    if (y >= bottom) bottom = y + 1
                }
            }
        }
        return FillRegion(w, core, edge, left, top, right, bottom)
    }
}
