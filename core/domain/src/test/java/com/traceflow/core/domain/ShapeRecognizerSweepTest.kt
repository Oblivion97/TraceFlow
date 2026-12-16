package com.traceflow.core.domain

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hit rates over hundreds of random hand-like strokes: uneven speed, slow wobble, jitter, gaps,
 * overshoot, rounded corners and the cluster of points left by holding the pen still to snap.
 * Guards against tuning that fixes one drawing and quietly breaks many others.
 */
class ShapeRecognizerSweepTest {
    private val rnd = Random(42)

    /** Sub-points every ~2 px, so long straight edges are sampled like curves. */
    private fun segs(
        a: Pt,
        b: Pt,
    ) = maxOf(1, (kotlin.math.hypot(b.x - a.x, b.y - a.y) / 2f).toInt())

    private fun f(
        a: Double,
        b: Double,
    ) = a + rnd.nextDouble() * (b - a)

    private fun pen(
        ideal: List<Pt>,
        wobble: Float,
    ): List<Pt> {
        val dense =
            ideal.zipWithNext().flatMap { (a, b) ->
                List(segs(a, b)) { Pt(a.x + (b.x - a.x) * it / segs(a, b), a.y + (b.y - a.y) * it / segs(a, b)) }
            } + ideal.last()
        val out = ArrayList<Pt>()
        val phase = f(0.0, 6.0)
        val cycles = f(2.0, 4.0)
        var i = 0.0
        while (i < dense.size - 1) {
            val t = i / dense.size
            val q = dense[i.toInt()]
            val w = wobble * sin(t * 2 * PI * cycles + phase).toFloat()
            out += Pt(q.x + w, q.y - w * 0.7f)
            i += f(0.4, 1.0) + f(2.0, 5.0) * sin(t * PI)
        }
        val end = dense.last()
        repeat(rnd.nextInt(60, 160)) { out += Pt(end.x + rnd.nextFloat() * 2 - 1, end.y + rnd.nextFloat() * 2 - 1) }
        return out.map { Pt(it.x + rnd.nextFloat() * 3 - 1.5f, it.y + rnd.nextFloat() * 3 - 1.5f) }
    }

    private fun ellipse(
        r1: Double,
        r2: Double,
        sweep: Double,
        rot: Double,
        start: Double,
    ) = (0..100).map {
        val t = start + sweep * it / 100
        val ex = r1 * cos(t)
        val ey = r2 * sin(t)
        Pt((400 + ex * cos(rot) - ey * sin(rot)).toFloat(), (400 + ex * sin(rot) + ey * cos(rot)).toFloat())
    }

    /** A closed box with rounded corners, starting at a random point and overshooting by [extra] points. */
    private fun box(
        w: Double,
        h: Double,
        roundness: Double,
        rot: Double,
        extra: Int,
    ): List<Pt> {
        val r = roundness * minOf(w, h)
        val centres =
            listOf(w / 2 - r to -h / 2 + r, w / 2 - r to h / 2 - r, -w / 2 + r to h / 2 - r, -w / 2 + r to -h / 2 + r)
        val loop = ArrayList<Pt>()
        for ((k, c) in centres.withIndex()) {
            for (j in 0..6) {
                val a = -PI / 2 + k * PI / 2 + j * (PI / 2) / 6
                loop += Pt((c.first + r * cos(a)).toFloat(), (c.second + r * sin(a)).toFloat())
            }
        }
        val shift = rnd.nextInt(0, loop.size)
        val start = loop.drop(shift) + loop.take(shift)
        return (start + start.take(1 + extra)).map {
            Pt((400 + it.x * cos(rot) - it.y * sin(rot)).toFloat(), (400 + it.x * sin(rot) + it.y * cos(rot)).toFloat())
        }
    }

    private fun rate(
        gen: () -> List<Pt>,
        ok: (Shape?) -> Boolean,
    ): Int = (1..N).count { ok(ShapeRecognizer.recognize(gen())) } * 100 / N

    @Test
    fun `hand-drawn circles snap to circles`() {
        val pct =
            rate({
                val r = f(60.0, 250.0)
                pen(ellipse(r, r * f(0.9, 1.1), 2 * PI * f(0.9, 1.15), 0.0, f(0.0, 6.0)), (r * f(0.0, 0.05)).toFloat())
            }) { it is Shape.Ellipse && it.label == "Circle" }
        assertTrue("circles $pct%", pct >= 95)
    }

    @Test
    fun `hand-drawn ovals snap to ellipses`() {
        val pct =
            rate({
                val r = f(100.0, 250.0)
                pen(
                    ellipse(r, r * f(0.4, 0.75), 2 * PI * f(0.92, 1.12), f(0.0, 3.0), f(0.0, 6.0)),
                    (r * f(0.0, 0.04)).toFloat(),
                )
            }) { it is Shape.Ellipse }
        assertTrue("ellipses $pct%", pct >= 95)
    }

    @Test
    fun `hand-drawn boxes snap to rectangles`() {
        val pct =
            rate({
                pen(
                    box(f(120.0, 450.0), f(100.0, 400.0), f(0.0, 0.15), f(-0.05, 0.05), rnd.nextInt(0, 4)),
                    f(0.0, 5.0).toFloat(),
                )
            }) { it is Shape.Rect }
        assertTrue("rectangles $pct%", pct >= 90)
    }

    @Test
    fun `hand-drawn tilted boxes snap to rectangles`() {
        val pct =
            rate({
                pen(
                    box(f(150.0, 400.0), f(120.0, 300.0), f(0.0, 0.12), f(0.2, 1.2), rnd.nextInt(0, 3)),
                    f(0.0, 4.0).toFloat(),
                )
            }) { it is Shape.Rect }
        assertTrue("tilted rectangles $pct%", pct >= 90)
    }

    @Test
    fun `hand-drawn arcs snap to arcs`() {
        val pct =
            rate({
                val r = f(80.0, 300.0)
                val dir = if (rnd.nextBoolean()) 1 else -1
                pen(ellipse(r, r, dir * PI * f(0.3, 1.65), 0.0, f(0.0, 6.0)), (r * f(0.0, 0.03)).toFloat())
            }) { it is Shape.Arc }
        assertTrue("arcs $pct%", pct >= 95)
    }

    @Test
    fun `S curves, triangles, chevrons and scribbles never snap`() {
        val curves =
            rate({
                val a = f(40.0, 120.0)
                pen((0..60).map { Pt(it * 6f, (a * sin(it / 60.0 * 2 * PI)).toFloat()) }, 2f)
            }) { it == null }
        val triangles =
            rate({
                val s = f(150.0, 350.0)
                val c = listOf(Pt(0f, 0f), Pt((s / 2).toFloat(), (-s * 0.85).toFloat()), Pt(s.toFloat(), 0f))
                pen((0..3).map { c[it % 3] }, 2f)
            }) { it == null }
        val chevrons =
            rate({
                val half = f(0.5, 1.1) // half the apex angle, ~30°–63°
                val len = f(150.0, 350.0)

                fun arm(sign: Int) = Pt((300 + sign * len * sin(half)).toFloat(), (200 + len * cos(half)).toFloat())
                pen(listOf(arm(-1), Pt(300f, 200f), arm(1)), 2f)
            }) { it == null }
        val scribbles =
            rate({ pen((0..40).map { Pt(f(0.0, 300.0).toFloat(), f(0.0, 300.0).toFloat()) }, 0f) }) { it == null }
        assertTrue(
            "curves $curves% triangles $triangles% chevrons $chevrons% scribbles $scribbles%",
            curves == 100 && triangles == 100 && chevrons == 100 && scribbles == 100,
        )
    }

    private companion object {
        const val N = 200
    }
}
