package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class ShapeRecognizerTest {
    private val rnd = Random(7)

    /** Sub-points every ~2 px, so long straight edges are sampled like curves. */
    private fun segs(
        a: Pt,
        b: Pt,
    ) = maxOf(1, (kotlin.math.hypot(b.x - a.x, b.y - a.y) / 2f).toInt())

    /** Adds hand-like jitter of up to [amount] px. */
    private fun List<Pt>.jitter(amount: Float) =
        map { Pt(it.x + rnd.nextFloat() * 2 * amount - amount, it.y + rnd.nextFloat() * 2 * amount - amount) }

    private fun along(
        a: Pt,
        b: Pt,
        n: Int = 30,
    ) = (0..n).map { Pt(a.x + (b.x - a.x) * it / n, a.y + (b.y - a.y) * it / n) }

    private fun ellipsePts(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        rot: Float = 0f,
        sweep: Double = 2 * PI * 0.97,
        start: Double = 0.0,
    ) = (0..80).map {
        val t = start + sweep * it / 80
        val ex = rx * cos(t).toFloat()
        val ey = ry * sin(t).toFloat()
        Pt(cx + ex * cos(rot) - ey * sin(rot), cy + ex * sin(rot) + ey * cos(rot))
    }

    @Test
    fun `a wobbly straight stroke becomes a line between its ends`() {
        val pts = along(Pt(10f, 10f), Pt(300f, 120f)).jitter(3f)
        val s = ShapeRecognizer.recognize(pts)
        assertTrue(s is Shape.Line)
        s as Shape.Line
        assertEquals(pts.first(), s.a)
        assertEquals(pts.last(), s.b)
    }

    @Test
    fun `a rough round loop becomes a circle`() {
        val s = ShapeRecognizer.recognize(ellipsePts(200f, 200f, 100f, 95f).jitter(4f))
        assertTrue("got $s", s is Shape.Ellipse && s.label == "Circle")
        s as Shape.Ellipse
        assertEquals(200f, s.c.x, 6f)
        assertEquals(97f, s.rx, 8f)
    }

    @Test
    fun `a stretched loop becomes a rotated ellipse`() {
        val s = ShapeRecognizer.recognize(ellipsePts(200f, 150f, 160f, 60f, rot = 0.5f).jitter(3f))
        assertTrue("got $s", s is Shape.Ellipse && s.label == "Ellipse")
        s as Shape.Ellipse
        assertEquals(160f, maxOf(s.rx, s.ry), 15f)
        assertEquals(60f, minOf(s.rx, s.ry), 10f)
    }

    @Test
    fun `a closed four-sided stroke becomes a rectangle`() {
        val c = listOf(Pt(50f, 50f), Pt(350f, 50f), Pt(350f, 250f), Pt(50f, 250f))
        val pts = (c.indices).flatMap { along(c[it], c[(it + 1) % 4], 20) }.dropLast(2).jitter(3f)
        val s = ShapeRecognizer.recognize(pts)
        assertTrue("got $s", s is Shape.Rect)
        s as Shape.Rect
        val xs = s.corners.map { it.x }
        assertEquals(50f, xs.min(), 8f)
        assertEquals(350f, xs.max(), 8f)
    }

    @Test
    fun `a tilted rectangle keeps its tilt`() {
        val a = 0.3f

        fun rot(p: Pt) =
            Pt(
                200 + (p.x - 200) * cos(a) - (p.y - 150) * sin(a),
                150 + (p.x - 200) * sin(a) + (p.y - 150) * cos(a),
            )
        val c = listOf(Pt(100f, 100f), Pt(300f, 100f), Pt(300f, 200f), Pt(100f, 200f)).map(::rot)
        val pts = (c.indices).flatMap { along(c[it], c[(it + 1) % 4], 20) }.dropLast(2).jitter(2f)
        val s = ShapeRecognizer.recognize(pts)
        assertTrue("got $s", s is Shape.Rect)
    }

    @Test
    fun `an open curve on a circle becomes an arc`() {
        val s = ShapeRecognizer.recognize(ellipsePts(200f, 200f, 120f, 120f, sweep = PI * 0.8).jitter(2f))
        assertTrue("got $s", s is Shape.Arc)
        s as Shape.Arc
        assertEquals(120f, s.r, 10f)
        assertEquals(PI * 0.8, s.sweep.toDouble(), 0.2)
    }

    @Test
    fun `a scribble stays freehand`() {
        val pts = (0..60).map { Pt(it * 5f, if (it % 2 == 0) 0f else 80f) }
        assertNull(ShapeRecognizer.recognize(pts))
    }

    @Test
    fun `tiny strokes are never snapped`() {
        assertNull(ShapeRecognizer.recognize(along(Pt(0f, 0f), Pt(3f, 2f), 5)))
    }

    @Test
    fun `adjusting scales and rotates about the pivot`() {
        val line = Shape.Line(Pt(0f, 0f), Pt(10f, 0f))
        val moved = line.transformed(Pt(0f, 0f), 2f, (PI / 2).toFloat()) as Shape.Line
        assertEquals(0f, moved.a.x, 1e-4f)
        assertEquals(0f, moved.b.x, 1e-3f)
        assertEquals(20f, moved.b.y, 1e-3f)
    }

    @Test
    fun `outlines start and end where expected`() {
        val circle = Shape.Ellipse(Pt(0f, 0f), 10f, 10f, 0f).outline()
        assertEquals(circle.first(), circle.last())
        assertTrue(circle.all { hypot(it.x, it.y) in 9.9f..10.1f })
        val rect = Shape.Rect(listOf(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f), Pt(0f, 1f))).outline()
        assertEquals(5, rect.size)
    }

    // ---- Strokes as a real pen produces them: uneven speed, slow wobble, and a cluster of jitter
    // points at the end where the pen is held still to snap.

    /** Re-times an ideal path like a hand: slower near the ends, then ~120 hold-jitter points. */
    private fun List<Pt>.likeAPen(wobble: Float = 0f): List<Pt> {
        val dense =
            zipWithNext().flatMap {
                    (a, b) ->
                List(segs(a, b)) { Pt(a.x + (b.x - a.x) * it / segs(a, b), a.y + (b.y - a.y) * it / segs(a, b)) }
            } + last()
        val out = ArrayList<Pt>()
        var i = 0.0
        while (i < dense.size - 1) {
            val t = i / dense.size
            val q = dense[i.toInt()]
            val w = wobble * sin(t * 2 * PI * 3).toFloat()
            out += Pt(q.x + w, q.y - w)
            // Slow (dense samples) at the start and end, fast in the middle.
            i += 0.6 + 4.0 * sin(t * PI)
        }
        val end = dense.last()
        repeat(120) { out += Pt(end.x + rnd.nextFloat() * 1.6f - 0.8f, end.y + rnd.nextFloat() * 1.6f - 0.8f) }
        return out.jitter(1.5f)
    }

    private fun roundedRect(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        r: Float,
        skew: Float = 0f,
    ): List<Pt> {
        val pts = ArrayList<Pt>()
        val corners = listOf(Pt(x1 - r, y0 + r), Pt(x1 - r, y1 - r), Pt(x0 + r, y1 - r), Pt(x0 + r, y0 + r))
        for ((k, c) in corners.withIndex()) {
            for (j in 0..8) {
                val a = -PI / 2 + k * PI / 2 + j * (PI / 2) / 8
                pts += Pt(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
            }
        }
        pts += pts.first()
        // A slightly uneven hand: the far side leans a little.
        return pts.map { Pt(it.x + skew * (it.y - y0), it.y) }
    }

    @Test
    fun `a real pen circle with a gap and a held end becomes a circle`() {
        val s = ShapeRecognizer.recognize(ellipsePts(300f, 300f, 140f, 130f, sweep = 2 * PI * 0.92).likeAPen(4f))
        assertTrue("got $s", s is Shape.Ellipse && s.label == "Circle")
    }

    @Test
    fun `a real pen circle that overshoots its start becomes a circle`() {
        val s = ShapeRecognizer.recognize(ellipsePts(300f, 300f, 120f, 128f, sweep = 2 * PI * 1.12).likeAPen(4f))
        assertTrue("got $s", s is Shape.Ellipse && s.label == "Circle")
    }

    @Test
    fun `an open stroke that goes almost all the way round becomes a circle`() {
        val s =
            ShapeRecognizer.recognize(
                ellipsePts(300f, 300f, 120f, 120f, sweep = 2 * PI * 0.9, start = 1.0).likeAPen(3f),
            )
        assertTrue("got $s", s is Shape.Ellipse)
    }

    @Test
    fun `a real pen oval becomes an ellipse`() {
        val s = ShapeRecognizer.recognize(ellipsePts(300f, 300f, 200f, 90f, rot = 0.3f).likeAPen(4f))
        assertTrue("got $s", s is Shape.Ellipse && s.label == "Ellipse")
    }

    @Test
    fun `a real pen box with rounded corners becomes a rectangle`() {
        val s = ShapeRecognizer.recognize(roundedRect(100f, 100f, 420f, 300f, r = 22f, skew = 0.04f).likeAPen(3f))
        assertTrue("got $s", s is Shape.Rect)
        s as Shape.Rect
        assertEquals(100f, s.corners.minOf { it.x }, 15f)
        assertEquals(300f, s.corners.maxOf { it.y }, 15f)
    }

    @Test
    fun `a real pen square that overshoots its first corner becomes a rectangle`() {
        val sq = roundedRect(100f, 100f, 300f, 300f, r = 14f)
        val s = ShapeRecognizer.recognize((sq + sq.take(6)).likeAPen(2f))
        assertTrue("got $s", s is Shape.Rect)
    }

    @Test
    fun `a real pen arc becomes an arc`() {
        val s =
            ShapeRecognizer.recognize(
                ellipsePts(300f, 300f, 150f, 150f, sweep = PI * 0.9, start = 0.4).likeAPen(3f),
            )
        assertTrue("got $s", s is Shape.Arc)
        s as Shape.Arc
        assertEquals(150f, s.r, 15f)
    }

    @Test
    fun `a held line still snaps between its true ends`() {
        val pts = along(Pt(50f, 50f), Pt(450f, 200f)).likeAPen()
        assertTrue(ShapeRecognizer.recognize(pts) is Shape.Line)
    }

    @Test
    fun `a held S curve stays freehand`() {
        val pts = (0..60).map { Pt(it * 6f, 80f * sin(it / 60.0 * 2 * PI).toFloat()) }.likeAPen()
        assertNull(ShapeRecognizer.recognize(pts))
    }

    @Test
    fun `a held triangle stays freehand`() {
        val c = listOf(Pt(100f, 300f), Pt(250f, 60f), Pt(400f, 300f))
        val pts = (c.indices).flatMap { along(c[it], c[(it + 1) % 3], 20) }.likeAPen()
        assertNull(ShapeRecognizer.recognize(pts))
    }
}
