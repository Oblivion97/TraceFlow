package com.traceflow.core.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Pt(val x: Float, val y: Float)

/** A clean shape that a hand-drawn stroke snapped to (P2-03). */
sealed class Shape {
    abstract val label: String

    /** The outline as a polyline, ready to be drawn as a stroke. */
    abstract fun outline(): List<Pt>

    data class Line(val a: Pt, val b: Pt) : Shape() {
        override val label = "Line"

        override fun outline() = listOf(a, b)
    }

    /** Ellipse with semi-axes [rx], [ry] along an axis rotated by [angle] radians; a circle when rx == ry. */
    data class Ellipse(val c: Pt, val rx: Float, val ry: Float, val angle: Float) : Shape() {
        override val label = if (abs(rx - ry) < 1e-3f * max(rx, ry)) "Circle" else "Ellipse"

        override fun outline(): List<Pt> = arcPoints(c, rx, ry, angle, 0f, (2 * PI).toFloat(), closed = true)
    }

    /** Rectangle from its four corners in drawing order. */
    data class Rect(val corners: List<Pt>) : Shape() {
        override val label = "Rectangle"

        override fun outline() = corners + corners.first()
    }

    /** Circular arc from [start] sweeping [sweep] radians (sign = direction). */
    data class Arc(val c: Pt, val r: Float, val start: Float, val sweep: Float) : Shape() {
        override val label = "Arc"

        override fun outline() = arcPoints(c, r, r, 0f, start, sweep, closed = false)
    }

    /** The same shape scaled by [k] and rotated by [rot] radians about [pivot]. */
    fun transformed(
        pivot: Pt,
        k: Float,
        rot: Float,
    ): Shape {
        fun t(p: Pt): Pt {
            val dx = (p.x - pivot.x) * k
            val dy = (p.y - pivot.y) * k
            return Pt(pivot.x + dx * cos(rot) - dy * sin(rot), pivot.y + dx * sin(rot) + dy * cos(rot))
        }
        return when (this) {
            is Line -> Line(t(a), t(b))
            is Ellipse -> Ellipse(t(c), rx * k, ry * k, angle + rot)
            is Rect -> Rect(corners.map(::t))
            is Arc -> Arc(t(c), r * k, start + rot, sweep)
        }
    }
}

private fun arcPoints(
    c: Pt,
    rx: Float,
    ry: Float,
    angle: Float,
    from: Float,
    sweep: Float,
    closed: Boolean,
): List<Pt> {
    val steps = max(16, (abs(sweep) / (2 * PI) * 96).toInt())
    val ca = cos(angle)
    val sa = sin(angle)
    val out = ArrayList<Pt>(steps + 1)
    for (i in 0..steps) {
        if (closed && i == steps) break
        val t = from + sweep * i / steps
        val ex = rx * cos(t)
        val ey = ry * sin(t)
        out += Pt(c.x + ex * ca - ey * sa, c.y + ex * sa + ey * ca)
    }
    if (closed) out += out.first()
    return out
}

// Each classifier is a chain of "not this shape" exits, clearer as early returns than nested ifs.

/**
 * Recognises a hand-drawn stroke as a line, circle, ellipse, rectangle or arc, or returns null when
 * it is none of them (the stroke then stays freehand). Thresholds are relative to the stroke's size,
 * so they work at any zoom.
 *
 * Real pen strokes are uneven: the pen slows into corners and ends, and holding still to snap adds a
 * cluster of jitter points at the end. So the stroke is first cleaned (jitter dropped) and resampled
 * evenly along its length, and closed strokes are fitted as both an ellipse and a rectangle, keeping
 * whichever outline lies closer to the drawn points.
 */
@Suppress("ReturnCount")
object ShapeRecognizer {
    private const val LINE_TOLERANCE = 0.06f
    private const val CLOSED_GAP = 0.44f
    private const val ELLIPSE_TOLERANCE = 0.06f

    // A circle lies ~0.05 from its own bounding box, so a rectangle must fit more tightly than that.
    private const val RECT_TOLERANCE = 0.04f
    private const val CIRCLE_RATIO = 0.85f
    private const val ARC_TOLERANCE = 0.15f
    private const val MIN_SIZE = 8f
    private const val AXIS_SNAP_DEG = 4.0
    private const val PERIMETER_MIN = 0.7f
    private const val PERIMETER_MAX = 1.8f

    /** Share of the path trimmed at each end before fitting: the hooks left by landing and stopping. */
    private const val HOOK_TRIM = 0.04f
    private const val REFINE_STEPS = 8

    /** Points within this share of the curve's depth from the end-to-end line count as on it. */
    private const val ONE_SIDE_SLACK = 0.1f

    /** Share of points an arc may have on the wrong side of its end-to-end line (wobble near the ends). */
    private const val ONE_SIDE_STRAY = 0.12f
    private const val SAMPLES = 128
    private const val MIN_SPACING_RATIO = 0.01f
    private const val REST_RATIO = 0.025f
    private const val MIN_REST_RADIUS = 3f

    /** How far (relative to the box) the stroke may stay from a box corner and still be a rectangle. */
    private const val CORNER_REACH = 0.17f

    fun recognize(points: List<Pt>): Shape? {
        if (points.size < 4) return null
        val clean = dropJitter(points)
        if (clean.size < 3) return null
        val length = pathLength(clean)
        if (length < MIN_SIZE * 2) return null
        val chord = dist(clean.first(), clean.last())

        if (maxDeviationFromLine(clean, clean.first(), clean.last()) <= LINE_TOLERANCE * max(chord, 1f) &&
            chord > length * 0.8f
        ) {
            return Shape.Line(points.first(), points.last())
        }
        val even = resample(clean, SAMPLES)
        // Measured on the resampled path, which no longer zig-zags with pen jitter.
        val evenLength = pathLength(even)
        // Closed if the end comes back near the start, or runs past it (an overshoot ends further
        // along the shape, so the plain end-to-start distance would call it open).
        val head = even.size / 5
        val closure =
            minOf(
                chord,
                even.take(head).minOf { dist(it, even.last()) },
                even.takeLast(head).minOf { dist(it, even.first()) },
            )
        val gap = closure / (evenLength / PI.toFloat())
        if (gap < CLOSED_GAP) return closedShape(even, evenLength)
        // A clear gap means an arc, however far round it goes: a "C" is drawn open on purpose.
        val trim = (SAMPLES * HOOK_TRIM).toInt()
        return arc(even.subList(trim, even.size - trim), even)
    }

    /**
     * Removes the pen's dwell: the cluster of points where it rested before moving and while it was
     * held still to snap (left in, its zig-zag counts as path length and turning), then points closer
     * than ~1% of the stroke's size to the last kept one.
     */
    private fun dropJitter(p: List<Pt>): List<Pt> {
        val diag = hypot(p.maxOf { it.x } - p.minOf { it.x }, p.maxOf { it.y } - p.minOf { it.y })
        val rest = max(MIN_REST_RADIUS, diag * REST_RATIO)
        var end = p.size - 1
        while (end > 0 && dist(p[end - 1], p.last()) < rest) end--
        var start = 0
        while (start < end && dist(p[start + 1], p.first()) < rest) start++
        val minGap = max(1f, diag * MIN_SPACING_RATIO)
        val out = ArrayList<Pt>(end - start + 1)
        out += p[start]
        for (i in start + 1..end) if (dist(p[i], out.last()) >= minGap) out += p[i]
        return out
    }

    /** [n] points spaced evenly along the path, so slow and fast parts weigh the same. */
    private fun resample(
        p: List<Pt>,
        n: Int,
    ): List<Pt> {
        val step = pathLength(p) / (n - 1)
        val out = ArrayList<Pt>(n)
        out += p.first()
        var carry = 0f
        for ((a, b) in p.zipWithNext()) {
            val seg = dist(a, b)
            var t = step - carry
            while (t <= seg && out.size < n) {
                out += Pt(a.x + (b.x - a.x) * t / seg, a.y + (b.y - a.y) * t / seg)
                t += step
            }
            carry = seg - (t - step)
        }
        while (out.size < n) out += p.last()
        return out
    }

    private fun dist(
        a: Pt,
        b: Pt,
    ) = hypot(a.x - b.x, a.y - b.y)

    private fun pathLength(p: List<Pt>) = p.zipWithNext().sumOf { (a, b) -> dist(a, b).toDouble() }.toFloat()

    private fun maxDeviationFromLine(
        p: List<Pt>,
        a: Pt,
        b: Pt,
    ): Float {
        val len = dist(a, b)
        if (len < 1e-3f) return Float.MAX_VALUE
        return p.maxOf { abs((b.x - a.x) * (a.y - it.y) - (a.x - it.x) * (b.y - a.y)) / len }
    }

    private fun distToSegment(
        q: Pt,
        a: Pt,
        b: Pt,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6f) return dist(q, a)
        val t = (((q.x - a.x) * dx + (q.y - a.y) * dy) / len2).coerceIn(0f, 1f)
        return hypot(q.x - (a.x + t * dx), q.y - (a.y + t * dy))
    }

    /** Mean distance from the drawn points to [shape]'s outline, relative to the shape's size. */
    private fun misfit(
        p: List<Pt>,
        shape: Shape,
    ): Float {
        val outline = shape.outline()
        val segs = outline.zipWithNext()
        val size =
            (outline.maxOf { it.x } - outline.minOf { it.x } + outline.maxOf { it.y } - outline.minOf { it.y }) / 2f
        if (size < 1e-3f) return Float.MAX_VALUE
        return p.map { q -> segs.minOf { (a, b) -> distToSegment(q, a, b) } }.average().toFloat() / size
    }

    /**
     * A rectangle wins when it fits: it only exists if the stroke reaches into all four corners of its
     * box, which round shapes never do. Otherwise the ellipse, if it fits.
     */
    private fun closedShape(
        p: List<Pt>,
        length: Float,
    ): Shape? {
        rectangle(p, length)?.takeIf { misfit(p, it) <= RECT_TOLERANCE }?.let { return it }
        return ellipse(p, length)?.takeIf { misfit(p, it) <= ELLIPSE_TOLERANCE }
    }

    /** Principal axes of the points: centre and axis angle. */
    private class Pca(val c: Pt, val angle: Float)

    private fun pca(p: List<Pt>): Pca {
        val cx = p.sumOf { it.x.toDouble() } / p.size
        val cy = p.sumOf { it.y.toDouble() } / p.size
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (q in p) {
            val dx = q.x - cx
            val dy = q.y - cy
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        return Pca(Pt(cx.toFloat(), cy.toFloat()), (0.5 * atan2(2 * sxy, sxx - syy)).toFloat())
    }

    /** Coordinates of [q] in the frame centred on [c] and rotated by [angle]. */
    private fun local(
        q: Pt,
        c: Pt,
        angle: Float,
    ): Pt {
        val dx = q.x - c.x
        val dy = q.y - c.y
        return Pt(dx * cos(angle) + dy * sin(angle), -dx * sin(angle) + dy * cos(angle))
    }

    private fun ellipse(
        p: List<Pt>,
        length: Float,
    ): Shape.Ellipse? {
        val f = pca(p)
        // Centre on the middle of the extents: unlike the mean, it isn't dragged by a stroke that
        // overshoots and covers part of the loop twice.
        val raw = p.map { local(it, f.c, f.angle) }
        val mx = (raw.maxOf { it.x } + raw.minOf { it.x }) / 2
        val my = (raw.maxOf { it.y } + raw.minOf { it.y }) / 2
        val c = Pt(f.c.x + mx * cos(f.angle) - my * sin(f.angle), f.c.y + mx * sin(f.angle) + my * cos(f.angle))
        val loc = raw.map { Pt(it.x - mx, it.y - my) }
        val (rx, ry) = semiAxes(loc) ?: return null
        if (min(rx, ry) < MIN_SIZE / 2) return null
        // Ramanujan's perimeter: rejects scribbles that happen to fill an oval area.
        val h = ((rx - ry) * (rx - ry)) / ((rx + ry) * (rx + ry))
        val perimeter = (PI * (rx + ry) * (1 + 3 * h / (10 + sqrt(4 - 3 * h)))).toFloat()
        if (length !in PERIMETER_MIN * perimeter..PERIMETER_MAX * perimeter) return null
        // Close enough to round: snap to a true circle.
        if (min(rx, ry) / max(rx, ry) > CIRCLE_RATIO) {
            val r = (rx + ry) / 2f
            return Shape.Ellipse(c, r, r, 0f)
        }
        return Shape.Ellipse(c, rx, ry, f.angle)
    }

    /**
     * Least-squares semi-axes for points in the ellipse's own frame: fits x²·A + y²·B = 1 (A = 1/rx²,
     * B = 1/ry²), which, unlike averaging, does not depend on how the points are spread along the outline.
     */
    private fun semiAxes(loc: List<Pt>): Pair<Float, Float>? {
        var sx4 = 0.0
        var sy4 = 0.0
        var sx2y2 = 0.0
        var sx2 = 0.0
        var sy2 = 0.0
        for (q in loc) {
            val x2 = q.x.toDouble() * q.x
            val y2 = q.y.toDouble() * q.y
            sx4 += x2 * x2
            sy4 += y2 * y2
            sx2y2 += x2 * y2
            sx2 += x2
            sy2 += y2
        }
        val det = sx4 * sy4 - sx2y2 * sx2y2
        if (abs(det) < 1e-12) return null
        val a = (sx2 * sy4 - sy2 * sx2y2) / det
        val b = (sy2 * sx4 - sx2 * sx2y2) / det
        if (a <= 0 || b <= 0) return null
        return (1 / sqrt(a)).toFloat() to (1 / sqrt(b)).toFloat()
    }

    private fun rectangle(
        p: List<Pt>,
        length: Float,
    ): Shape.Rect? {
        val c = pca(p).c
        // The minimum-area box is far steadier than the principal axis on hand-drawn corners.
        var best = 0f
        var bestArea = Float.MAX_VALUE
        for (deg in 0 until 90) {
            val a = (deg * PI / 180).toFloat()
            val loc = p.map { local(it, c, a) }
            val area = (loc.maxOf { it.x } - loc.minOf { it.x }) * (loc.maxOf { it.y } - loc.minOf { it.y })
            if (area < bestArea) {
                bestArea = area
                best = a
            }
        }
        // Nearly level rectangles are almost always meant to be level.
        val deg = Math.toDegrees(best.toDouble())
        if (deg < AXIS_SNAP_DEG || deg > 90 - AXIS_SNAP_DEG) best = 0f
        val loc = p.map { local(it, c, best) }
        val minX = loc.minOf { it.x }
        val maxX = loc.maxOf { it.x }
        val minY = loc.minOf { it.y }
        val maxY = loc.maxOf { it.y }
        val w = maxX - minX
        val h = maxY - minY
        if (min(w, h) < MIN_SIZE) return null
        // A scribble can hug a box too; a real outline is about as long as the box's perimeter.
        if (length !in PERIMETER_MIN * 2 * (w + h)..PERIMETER_MAX * 2 * (w + h)) return null
        // A rectangle reaches into all four corners of its box; a circle stays ~0.21 of the box away.
        val box = listOf(Pt(minX, minY), Pt(maxX, minY), Pt(maxX, maxY), Pt(minX, maxY))
        val reach = box.maxOf { corner -> loc.minOf { dist(it, corner) } } / min(w, h)
        if (reach > CORNER_REACH) return null
        val corners =
            box.map { q ->
                Pt(c.x + q.x * cos(best) - q.y * sin(best), c.y + q.x * sin(best) + q.y * cos(best))
            }
        return Shape.Rect(corners)
    }

    /** True when the whole path stays on one side of the line joining its ends; an S curve crosses it. */
    private fun staysOnOneSide(p: List<Pt>): Boolean {
        val a = p.first()
        val b = p.last()
        val len = dist(a, b)
        if (len < 1e-3f) return true
        val side = p.map { ((b.x - a.x) * (it.y - a.y) - (b.y - a.y) * (it.x - a.x)) / len }
        val far = side.maxOf { abs(it) }
        val left = side.count { it > ONE_SIDE_SLACK * far }
        val right = side.count { it < -ONE_SIDE_SLACK * far }
        return min(left, right) <= p.size * ONE_SIDE_STRAY
    }

    /** Mean distance from the points to the best two-segment polyline (a "V" with its corner on the path). */
    private fun cornerFit(p: List<Pt>): Float =
        (2 until p.size - 2).minOf { k ->
            val a = p.first()
            val m = p[k]
            val b = p.last()
            p.withIndex().sumOf {
                    (i, q) ->
                (if (i <= k) distToSegment(q, a, m) else distToSegment(q, m, b)).toDouble()
            }
        }.toFloat() / p.size

    /**
     * Gauss-Newton steps on the true distance to the circle, starting from the algebraic (Kåsa) fit,
     * which is biased on partial arcs: it pulls the circle towards the inside of the curve.
     */
    private fun refineCircle(
        p: List<Pt>,
        x0: Double,
        y0: Double,
        r0: Double,
    ): Pair<Pt, Float>? {
        var cx = x0
        var cy = y0
        var r = r0
        repeat(REFINE_STEPS) {
            // Normal equations JᵀJ·δ = -Jᵀres for residual d - r, J = [-(x-cx)/d, -(y-cy)/d, -1].
            val m = Array(3) { DoubleArray(3) }
            val g = DoubleArray(3)
            for (q in p) {
                val dx = q.x - cx
                val dy = q.y - cy
                val d = sqrt(dx * dx + dy * dy)
                if (d < 1e-9) continue
                val j = doubleArrayOf(-dx / d, -dy / d, -1.0)
                val res = d - r
                for (a in 0..2) {
                    g[a] += j[a] * res
                    for (b in 0..2) m[a][b] += j[a] * j[b]
                }
            }
            val step = solve3(m, g.map { -it }.toDoubleArray()) ?: return@repeat
            cx += step[0]
            cy += step[1]
            r += step[2]
        }
        if (!r.isFinite() || r <= 0) return null
        return Pt(cx.toFloat(), cy.toFloat()) to r.toFloat()
    }

    /** Solves a 3×3 linear system by Cramer's rule; null when singular. */
    private fun solve3(
        m: Array<DoubleArray>,
        v: DoubleArray,
    ): DoubleArray? {
        fun det(a: Array<DoubleArray>) =
            a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) -
                a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0]) +
                a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0])
        val d = det(m)
        if (abs(d) < 1e-12) return null
        return DoubleArray(
            3,
        ) { col -> det(Array(3) { row -> DoubleArray(3) { k -> if (k == col) v[row] else m[row][k] } }) / d }
    }

    /** Least-squares circle through the points (Kåsa fit, then refined), accepted as an arc when they lie on it. */
    private fun arc(
        p: List<Pt>,
        whole: List<Pt> = p,
    ): Shape.Arc? {
        val n = p.size.toDouble()
        val mx = p.sumOf { it.x.toDouble() } / n
        val my = p.sumOf { it.y.toDouble() } / n
        var suu = 0.0
        var svv = 0.0
        var suv = 0.0
        var suuu = 0.0
        var svvv = 0.0
        var suvv = 0.0
        var svuu = 0.0
        for (q in p) {
            val u = q.x - mx
            val v = q.y - my
            suu += u * u
            svv += v * v
            suv += u * v
            suuu += u * u * u
            svvv += v * v * v
            suvv += u * v * v
            svuu += v * u * u
        }
        val det = suu * svv - suv * suv
        if (abs(det) < 1e-9) return null
        val a = 0.5 * (suuu + suvv)
        val b = 0.5 * (svvv + svuu)
        val uc = (a * svv - b * suv) / det
        val vc = (b * suu - a * suv) / det
        val (c, r) = refineCircle(p, uc + mx, vc + my, sqrt(uc * uc + vc * vc + (suu + svv) / n)) ?: return null
        if (r < MIN_SIZE) return null
        if (!staysOnOneSide(p)) return null
        // Relative to the stroke's own size too: a nearly straight curve fits a huge circle with an
        // error that is tiny next to the radius but large next to the stroke.
        val halfSize = hypot(p.maxOf { it.x } - p.minOf { it.x }, p.maxOf { it.y } - p.minOf { it.y }) / 2
        val err = p.map { abs(dist(it, c) - r) }.average().toFloat() / min(r, halfSize)
        if (err > ARC_TOLERANCE) return null
        // Two straight strokes meeting at a corner ("V", "Λ") fit a polyline better than a circle.
        val circleFit = p.map { abs(dist(it, c) - r) }.average().toFloat()
        if (cornerFit(p) < circleFit) return null
        // Sweep: accumulate the turning angle around the centre so direction and length are right.
        var sweep = 0.0
        // Fitted without the end hooks, but drawn over the whole stroke.
        var prev = atan2((whole.first().y - c.y).toDouble(), (whole.first().x - c.x).toDouble())
        for (q in whole.drop(1)) {
            val ang = atan2((q.y - c.y).toDouble(), (q.x - c.x).toDouble())
            var d = ang - prev
            if (d > PI) d -= 2 * PI
            if (d < -PI) d += 2 * PI
            sweep += d
            prev = ang
        }
        if (abs(sweep) < 0.35) return null
        val start = atan2(whole.first().y - c.y, whole.first().x - c.x)
        return Shape.Arc(c, r, start, sweep.toFloat())
    }
}
