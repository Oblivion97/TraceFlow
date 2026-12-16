package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.traceflow.core.domain.PaperTexture
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PaperGrain
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** B-03: tips, seeded jitter and canvas-fixed paper grain, in real pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TipsAndGrainStrokeTest {
    private val holes = PaperTexture.holes()

    private fun hole(
        x: Int,
        y: Int,
    ) = holes[(y % PaperTexture.SIZE) * PaperTexture.SIZE + x % PaperTexture.SIZE]

    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "Tips").apply { addRasterLayer() }

    private fun brush(
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        flow: Float = 1f,
        tip: BrushTip? = null,
        grain: PaperGrain? = null,
        jitter: BrushJitter? = null,
        dynamics: BrushDynamics? = BrushDynamics(),
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = Color.BLACK,
        opacity = 1f,
        flow = flow,
        stabilizer = 0,
        dynamics = dynamics,
        tip = tip,
        grain = grain,
        jitter = jitter,
    )

    /** A stroke through [pts] (x, y pairs), every 3 px. */
    private fun stroke(
        ed: Editor,
        b: BrushSettings,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        pressure: Float = 1f,
        tilt: Float = 0f,
        azimuth: Float = 0f,
        commit: Boolean = true,
    ) {
        val n = (maxOf(abs(x1 - x0), abs(y1 - y0)) / 3f).toInt().coerceAtLeast(1)

        fun pt(t: Float) =
            StrokePoint(
                x0 + (x1 - x0) * t,
                y0 + (y1 - y0) * t,
                pressure,
                tilt,
                (t * 100).toLong(),
                azimuth,
            )
        assertEquals(null, ed.beginStroke(pt(0f), b))
        for (i in 1..n) ed.addPoint(pt(i / n.toFloat()))
        if (commit) ed.endStroke(null)
    }

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun alpha(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y))

    /** Largest alpha difference, over columns before [untilX]. */
    private fun maxAlphaDiff(
        a: Bitmap,
        b: Bitmap,
        untilX: Int = a.width,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        return pa.indices.filter { it % a.width < untilX }.maxOf { abs(Color.alpha(pa[it]) - Color.alpha(pb[it])) }
    }

    private fun correlation(
        a: List<Int>,
        b: List<Int>,
    ): Double {
        val ma = a.average()
        val mb = b.average()
        var num = 0.0
        var da = 0.0
        var db = 0.0
        for (i in a.indices) {
            num += (a[i] - ma) * (b[i] - mb)
            da += (a[i] - ma) * (a[i] - ma)
            db += (b[i] - mb) * (b[i] - mb)
        }
        return num / sqrt(da * db)
    }

    // ------------------------------------------------------------ classic brushes unchanged

    @Test
    fun `the plain hard round tip draws exactly like the classic brushes`() {
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH)) {
            for (flow in listOf(1f, 0.4f)) {
                val classic = editor()
                stroke(classic, brush(kind, flow = flow, dynamics = null), 20f, 40f, 180f, 60f, pressure = 0.6f)
                val round = editor()
                stroke(
                    round,
                    brush(kind, flow = flow, dynamics = null, tip = BrushTip.HARD_ROUND),
                    20f,
                    40f,
                    180f,
                    60f,
                    pressure = 0.6f,
                )
                assertArrayEquals("$kind flow $flow", pixels(ink(classic)), pixels(ink(round)))
            }
        }
    }

    @Test
    fun `every tip draws, and each looks different`() {
        val results =
            BrushTip.entries.associateWith { tip ->
                val ed = editor()
                stroke(ed, brush(size = 24f, tip = tip), 20f, 50f, 180f, 50f)
                pixels(ink(ed))
            }
        for ((tip, px) in results) {
            assertTrue("$tip draws", px.count { Color.alpha(it) > 60 } > 300)
            // Nothing far outside the stroke.
            assertTrue("$tip stays near its path", (0 until 200).all { Color.alpha(px[10 * 200 + it]) == 0 })
        }
        val all = results.values.toList()
        for (i in all.indices) {
            for (j in i + 1 until all.size) assertFalse("tips $i and $j differ", all[i].contentEquals(all[j]))
        }
    }

    // ------------------------------------------------------------ grain fixed to the canvas

    @Test
    fun `grain is fixed to the paper - two different strokes show the same grain at the same place`() {
        val grain = PaperGrain(strength = 0.8f)
        val across = editor()
        stroke(across, brush(size = 40f, grain = grain), 10f, 50f, 190f, 50f)
        val down = editor()
        stroke(down, brush(size = 40f, grain = grain), 103f, 2f, 97f, 98f)
        val a = ink(across)
        val b = ink(down)
        val inA = ArrayList<Int>()
        for (y in 40..60) {
            for (x in 90..110) {
                assertEquals("($x, $y)", alpha(a, x, y).toFloat(), alpha(b, x, y).toFloat(), 1f)
                // And it is the paper's own grain: ink only where the fibres are.
                val expected = 255f * (1f - 0.8f * hole(x, y))
                assertEquals("grain at ($x, $y)", expected, alpha(a, x, y).toFloat(), 2.5f)
                inA += alpha(a, x, y)
            }
        }
        assertTrue("the grain shows", inA.max() - inA.min() > 150)
    }

    @Test
    fun `pencil and charcoal grain stays on the paper, not on the stroke`() {
        for (tip in listOf(BrushTip.PENCIL, BrushTip.CHARCOAL)) {
            val b = brush(BrushKind.PENCIL, size = 40f, tip = tip, grain = PaperGrain(strength = 1f), dynamics = null)
            val one = editor()
            stroke(one, b, 10f, 48f, 190f, 52f)
            val two = editor()
            stroke(two, b, 98f, 95f, 102f, 5f)
            checkSharedGrain("$tip", ink(one), ink(two))
        }
    }

    /** Two strokes crossing at (100, 50): empty valleys, inked fibre tops, and the same pattern in both. */
    private fun checkSharedGrain(
        name: String,
        p: Bitmap,
        q: Bitmap,
    ) {
        val sa = ArrayList<Int>()
        val sb = ArrayList<Int>()
        var tops = 0
        var inkedTops = 0
        for (k in 0 until 17 * 17) {
            val x = 92 + k % 17
            val y = 42 + k / 17
            val h = hole(x, y)
            // The paper's deepest valleys stay empty under every stroke.
            if (h > 0.97f) assertTrue("$name valley ($x, $y)", alpha(p, x, y) <= 8 && alpha(q, x, y) <= 8)
            if (h < 0.03f) {
                tops += 2
                if (alpha(p, x, y) > 40) inkedTops++
                if (alpha(q, x, y) > 40) inkedTops++
            }
            sa += alpha(p, x, y)
            sb += alpha(q, x, y)
        }
        assertTrue("$name inks the fibre tops ($inkedTops of $tops)", inkedTops > tops * 0.6)
        val c = correlation(sa, sb)
        assertTrue("$name: two strokes share the paper's pattern (r = $c)", c > 0.6)
    }

    @Test
    fun `grain moves with the drawing when the view pans or zooms`() {
        val grain = PaperGrain(strength = 0.8f)
        val ed = editor()
        stroke(ed, brush(size = 40f, tip = BrushTip.PENCIL, grain = grain), 10f, 50f, 190f, 50f, commit = false)
        val preview = requireNotNull(ed.livePreview(emptyList()))
        ed.endStroke(null)
        // Zoomed, the tip image is resampled at the new size, so a plain round tip isolates the grain there.
        val round = editor()
        stroke(round, brush(size = 40f, grain = grain), 10f, 50f, 190f, 50f, commit = false)
        val roundPreview = requireNotNull(round.livePreview(emptyList()))
        round.endStroke(null)
        val cases =
            listOf(
                Triple(Matrix().apply { setTranslate(13f, 7f) }, preview, ink(ed)),
                Triple(Matrix().apply { setScale(2f, 2f) }, roundPreview, ink(round)),
            )
        for ((m, pv, layer) in cases) {
            // The overlay draws the preview through the view matrix. Each screen pixel must show the grain of the
            // canvas pixel under it, i.e. the grain the committed layer has there.
            val live = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            Canvas(live).apply { concat(m) }.also(pv::draw)
            val inverse = Matrix().also { m.invert(it) }
            var worst = 0
            var checked = 0
            val pts = FloatArray(2)
            for (sy in 0 until 200) {
                for (sx in 0 until 400) {
                    pts[0] = sx + 0.5f
                    pts[1] = sy + 0.5f
                    inverse.mapPoints(pts)
                    val cx = pts[0].toInt()
                    val cy = pts[1].toInt()
                    if (cx !in 30..170 || cy !in 40..60) continue
                    worst = maxOf(worst, abs(alpha(live, sx, sy) - alpha(layer, cx, cy)))
                    checked++
                }
            }
            assertTrue(checked > 2000)
            assertTrue("grain under $m: $worst", worst <= 3)
        }
        // Rotated: the same pattern, sampled differently.
        val rot = Matrix().apply { setRotate(30f, 100f, 50f) }
        val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        Canvas(live).apply { concat(rot) }.also(preview::draw)
        val committed = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        Canvas(committed).drawBitmap(ink(ed), rot, Paint(Paint.FILTER_BITMAP_FLAG))
        val la = ArrayList<Int>()
        val lb = ArrayList<Int>()
        for (y in 45..55) {
            for (x in 80..120) {
                la += alpha(live, x, y)
                lb += alpha(committed, x, y)
            }
        }
        assertTrue("rotated grain matches", correlation(la, lb) > 0.7)
    }

    // ------------------------------------------------------------ live preview and overlay

    @Test
    fun `the live preview and the live composite match the committed stroke for every tip with grain`() {
        for (tip in BrushTip.entries) {
            for (flow in listOf(1f, 0.5f)) {
                val ed = editor()
                val b =
                    brush(BrushKind.PENCIL, size = 24f, flow = flow, tip = tip, grain = PaperGrain(), dynamics = null)
                stroke(ed, b, 20f, 40f, 180f, 62f, pressure = 0.8f, commit = false)
                val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
                requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
                val composite = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
                ed.composite(Canvas(composite))
                ed.endStroke(null)
                val flat = ed.flatten(background = null)
                // A solid line (hard round at Flow 100 %) gets a dot bridging to the nib at its end in the preview
                // (B-01/B-02 behaviour, gone on commit), so its last few px are left out.
                val until = if (tip.isRound && flow == 1f) 170 else 200
                val worst = maxAlphaDiff(live, ink(ed), until)
                assertTrue("$tip $flow preview $worst", worst <= 3)
                assertTrue("$tip $flow composite", maxAlphaDiff(composite, flat) <= 3)
            }
        }
    }

    @Test
    fun `grained strokes go to the overlay whole, textured tips without grain stream deltas`() {
        val grained = editor()
        stroke(grained, brush(tip = BrushTip.CHALK, grain = PaperGrain()), 20f, 50f, 40f, 50f, commit = false)
        val info = requireNotNull(grained.liveInfo)
        assertTrue(info.textured)
        assertTrue(info.wholeFrames)
        assertFalse(info.graded)

        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(size = 24f, tip = BrushTip.CHARCOAL))
        assertFalse(requireNotNull(ed.liveInfo).wholeFrames)
        val deltas = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        var dabs = 0
        for (x in 23..180 step 3) {
            ed.addPoint(StrokePoint(x.toFloat(), 50f + (x % 7), 1f))
            requireNotNull(ed.liveDelta(0, dabs)).draw(Canvas(deltas))
            dabs = requireNotNull(ed.liveInfo).dabs
        }
        ed.endStroke(null)
        assertTrue("deltas vs committed", maxAlphaDiff(deltas, ink(ed)) <= 2)
    }

    // ------------------------------------------------------------ seeded jitter

    @Test
    fun `jitter varies the stamps, the same way every time`() {
        fun dabs(): List<Dab> {
            val ed = editor()
            stroke(ed, brush(size = 24f, tip = BrushTip.CHALK), 20f, 50f, 180f, 50f, commit = false)
            return requireNotNull(ed.liveStroke).dabs.toList()
        }
        val a = dabs()
        val b = dabs()
        assertEquals(a.size, b.size)
        for (i in a.indices) {
            assertEquals(a[i].x, b[i].x, 0f)
            assertEquals(a[i].y, b[i].y, 0f)
            assertEquals(a[i].r, b[i].r, 0f)
            assertEquals(a[i].spin, b[i].spin, 0f)
        }
        assertTrue("sizes vary", a.map { it.r }.distinct().size > a.size / 2)
        assertTrue("angles vary", a.map { it.spin }.distinct().size > a.size / 2)
        assertTrue("positions scatter", a.any { abs(it.y - 50f) > 0.5f })
        // Spacing comes from the un-jittered size, so stamps stay evenly spaced along the path on average.
        assertTrue(a.zipWithNext().all { (p, q) -> q.x - p.x < 24f })
    }

    @Test
    fun `the same input gives the same pixels, and undo and redo restore them exactly`() {
        val b =
            brush(
                BrushKind.PENCIL,
                size = 30f,
                flow = 0.6f,
                tip = BrushTip.CHARCOAL,
                grain = PaperGrain(),
                dynamics = null,
            )

        fun draw(ed: Editor) {
            stroke(ed, b, 20f, 30f, 180f, 70f, pressure = 0.7f)
            stroke(ed, b.copy(tip = BrushTip.CHALK), 30f, 80f, 170f, 20f, pressure = 0.9f)
        }
        val one = editor()
        draw(one)
        val two = editor()
        draw(two)
        val drawn = pixels(ink(one))
        assertArrayEquals(drawn, pixels(ink(two)))
        assertTrue(drawn.any { Color.alpha(it) in 1..250 })
        assertTrue(one.undo())
        assertTrue(one.undo())
        assertTrue(pixels(ink(one)).all { it == 0 })
        assertTrue(one.redo())
        assertTrue(one.redo())
        assertArrayEquals(drawn, pixels(ink(one)))
    }

    @Test
    fun `a snapped shape with a textured tip and grain is drawn and repeatable`() {
        fun snapped(): IntArray {
            val ed = editor(200, 200)
            val pts =
                (0..60).map {
                    val t = 2 * Math.PI * 0.97 * it / 60
                    StrokePoint(100f + 60f * cos(t).toFloat(), 100f + 60f * sin(t).toFloat(), 1f, time = it * 1L)
                }
            ed.beginStroke(pts.first(), brush(size = 10f, tip = BrushTip.PENCIL, grain = PaperGrain()))
            pts.drop(1).forEach(ed::addPoint)
            assertTrue(ed.snapLiveStroke())
            ed.endStroke(StrokePoint(160f, 100f, 1f))
            return pixels(ink(ed))
        }
        val a = snapped()
        assertArrayEquals(a, snapped())
        // Ink all the way round the circle.
        for (deg in 0 until 360 step 45) {
            val t = Math.toRadians(deg.toDouble())
            val x = (100 + 60 * cos(t)).toInt()
            val y = (100 + 60 * sin(t)).toInt()
            var near = 0
            for (dy in -4..4) for (dx in -4..4) near = maxOf(near, Color.alpha(a[(y + dy) * 200 + x + dx]))
            assertTrue("ink at $deg°", near > 100)
        }
    }

    // ------------------------------------------------------------ dynamics with tips

    @Test
    fun `a light touch with a pencil tip is paler than a hard one`() {
        fun mean(pressure: Float): Double {
            val ed = editor()
            stroke(
                ed,
                brush(BrushKind.PENCIL, size = 24f, tip = BrushTip.PENCIL, dynamics = null),
                20f,
                50f,
                180f,
                50f,
                pressure,
            )
            val px = pixels(ink(ed)).map { Color.alpha(it) }.filter { it > 0 }
            return px.average()
        }
        assertTrue(mean(0.2f) < mean(1f) * 0.75)
    }

    @Test
    fun `flat and bristle tips turn with the pen's lean, or with the direction of travel`() {
        fun extentAcross(
            b: Bitmap,
            x: Int,
        ) = (0 until b.height).count { alpha(b, x, it) > 60 }

        fun extentAlong(
            b: Bitmap,
            y: Int,
        ) = (0 until b.width).count { alpha(b, it, y) > 60 }
        val flat = brush(size = 30f, tip = BrushTip.FLAT)
        // No tilt: across the direction of travel, so a horizontal stroke is a broad band…
        val broad = editor()
        stroke(broad, flat, 20f, 50f, 180f, 50f)
        assertTrue("broad ${extentAcross(ink(broad), 100)}", extentAcross(ink(broad), 100) >= 22)
        // …and so is a vertical one, broad across x.
        val down = editor(100, 200)
        stroke(down, flat, 50f, 20f, 50f, 180f)
        assertTrue("down ${extentAlong(ink(down), 100)}", extentAlong(ink(down), 100) >= 22)
        // Tilted pen leaning along the stroke: the flat edge lies along the path, a thin line.
        val thin = editor()
        stroke(thin, flat, 20f, 50f, 180f, 50f, tilt = 1f, azimuth = (Math.PI / 2).toFloat())
        assertTrue("thin ${extentAcross(ink(thin), 100)}", extentAcross(ink(thin), 100) <= 10)
        // Bristles leave parallel streaks along a horizontal stroke.
        val bristle = editor()
        stroke(bristle, brush(size = 40f, tip = BrushTip.BRISTLE), 20f, 50f, 180f, 50f)
        var streaks = 0
        var inside = false
        for (y in 0 until 100) {
            val now = alpha(ink(bristle), 100, y) > 60
            if (now && !inside) streaks++
            inside = now
        }
        assertTrue("streaks: $streaks", streaks >= 5)
    }

    // ------------------------------------------------------------ QA round 1 (docs/qa/B-03.md)

    /** Highest alpha anywhere above row [y]. */
    private fun inkAbove(
        b: Bitmap,
        y: Int,
    ) = (0 until y).maxOf { row -> (0 until b.width).maxOf { alpha(b, it, row) } }

    @Test
    fun `bug 1 - a turned tip without tilt leaves no stray mark behind where the stroke started`() {
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            for (grain in listOf(null, PaperGrain())) {
                val ed = editor(100, 200)
                stroke(ed, brush(size = 40f, tip = tip, grain = grain), 50f, 60f, 50f, 180f, commit = false)
                val live = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888)
                requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
                ed.endStroke(null)
                // The band is 40 px across x; along y it starts at the stamp's half thickness above y = 60.
                assertEquals("$tip $grain committed", 0, inkAbove(ink(ed), 50))
                assertEquals("$tip $grain live", 0, inkAbove(live, 50))
                // Bristles leave separate streaks, so fewer columns are solid across the band.
                val least = if (tip == BrushTip.BRISTLE) 8 else 20
                assertTrue("$tip draws", (30..70).count { alpha(ink(ed), it, 120) > 60 } >= least)
                // The very first stamp is turned like the rest: ink at the start spans the band's width.
                assertTrue("$tip start is broad", (30..70).count { alpha(ink(ed), it, 61) > 0 } >= 20)
            }
        }
    }

    @Test
    fun `bug 1 - a tap with a turned tip still leaves a mark, live preview and commit agree`() {
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            val ed = editor()
            assertEquals(null, ed.beginStroke(StrokePoint(100f, 50f, 0.8f), brush(size = 30f, tip = tip)))
            ed.addPoint(StrokePoint(100.1f, 50.1f, 0.8f))
            ed.endStroke(StrokePoint(100.1f, 50.1f, 0.8f))
            assertTrue("$tip tap", pixels(ink(ed)).count { Color.alpha(it) > 60 } > 10)
        }
        // A diagonal stroke: the first stamp faces the path, so the stroke is as wide at its start as in its middle.
        val ed = editor(200, 200)
        stroke(ed, brush(size = 30f, tip = BrushTip.FLAT), 40f, 40f, 160f, 160f)
        assertEquals("nothing behind the start", 0, inkAbove(ink(ed), 25))
    }

    @Test
    fun `O2 - a stroke that starts upright and then leans follows the pen from then on`() {
        // Horizontal stroke, upright for the first half, then leaning along the stroke (azimuth 0): the second half
        // is drawn with the flat edge along the path, a thin line; the first half stays a broad band.
        val ed = editor()
        val b = brush(size = 30f, tip = BrushTip.FLAT)
        assertEquals(null, ed.beginStroke(StrokePoint(20f, 50f, 1f), b))
        for (x in 23..180 step 3) {
            val leaning = x > 100
            ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f, if (leaning) 1f else 0f, x.toLong(), (Math.PI / 2).toFloat()))
        }
        ed.endStroke(null)
        val early = (0 until 100).count { alpha(ink(ed), 60, it) > 60 }
        val late = (0 until 100).count { alpha(ink(ed), 150, it) > 60 }
        assertTrue("upright part broad: $early", early >= 22)
        assertTrue("leaning part thin: $late", late <= 10)
    }

    // ------------------------------------------------------------ erasers and references

    @Test
    fun `the side-button eraser erases fully whatever the tip, grain and jitter`() {
        val ed = editor()
        stroke(ed, brush(size = 30f), 20f, 50f, 180f, 50f)
        val textured =
            brush(
                BrushKind.PENCIL,
                size = 40f,
                flow = 0.3f,
                tip = BrushTip.CHALK,
                grain = PaperGrain(1f),
                dynamics = null,
            )
        ed.beginStroke(StrokePoint(20f, 50f, 0.3f), textured, forceEraser = true)
        for (x in 23..180 step 3) ed.addPoint(StrokePoint(x.toFloat(), 50f, 0.3f))
        ed.endStroke(null)
        for (x in 40..160 step 10) assertEquals(0, alpha(ink(ed), x, 50))
    }

    @Test
    fun `a grained eraser leaves ink in the paper's valleys`() {
        val ed = editor()
        stroke(ed, brush(size = 40f), 10f, 50f, 190f, 50f)
        stroke(ed, brush(BrushKind.ERASER, size = 30f, grain = PaperGrain(strength = 1f)), 10f, 50f, 190f, 50f)
        var checked = 0
        for (y in 44..56) {
            for (x in 40..160) {
                val h = hole(x, y)
                if (h > 0.97f) {
                    assertTrue("valley keeps ink", alpha(ink(ed), x, y) >= 245)
                    checked++
                }
                if (h < 0.03f) assertTrue("fibre top erased", alpha(ink(ed), x, y) <= 10)
            }
        }
        assertTrue(checked > 20)
        // One undo brings the stroke back.
        assertTrue(ed.undo())
        assertEquals(255, alpha(ink(ed), 100, 50))
    }

    @Test
    fun `textured strokes never touch the reference, which stays locked and out of the export`() {
        val ed = Editor(200, 100, "Ref")
        ed.addReferenceLayer(solid(50, 25, Color.RED))
        val ref = ed.layers.first()
        val refBefore = pixels(ref.bitmap)
        stroke(
            ed,
            brush(BrushKind.PENCIL, size = 30f, tip = BrushTip.CHARCOAL, grain = PaperGrain()),
            20f,
            50f,
            180f,
            50f,
        )
        assertTrue(ref.props.locked)
        assertEquals(0.35f, ref.props.opacity, 0f)
        assertTrue(ref.props.excludeFromExport)
        assertArrayEquals(refBefore, pixels(ref.bitmap))
        val flat = ed.flatten(background = null)
        assertEquals("reference excluded", 0, Color.alpha(flat.getPixel(5, 5)))
        assertNotEquals(0, (60..140).maxOf { Color.alpha(flat.getPixel(it, 50)) })
        ed.setActive(ref.props.id)
        assertFalse(ed.beginStroke(StrokePoint(10f, 10f, 1f), brush(tip = BrushTip.CHALK)) == null)
    }

    // ------------------------------------------------------------ tip images

    @Test
    fun `tip images are shared per size bucket and never larger than 256 px`() {
        val a = TipBitmaps.tip(BrushTip.CHALK, 20f)
        assertSame(a, TipBitmaps.tip(BrushTip.CHALK, 30f))
        assertEquals(32, a.width)
        assertTrue(TipBitmaps.isCached(BrushTip.CHALK, TipBitmaps.bucketFor(20f)))
        assertEquals(Bitmap.Config.ALPHA_8, a.config)
        val huge = TipBitmaps.tip(BrushTip.FLAT, 2000f)
        assertEquals(256, huge.width)
        assertEquals(16, TipBitmaps.tip(BrushTip.FLAT, 1f).width)
        assertSame(TipBitmaps.grain(), TipBitmaps.grain())
        assertEquals(PaperTexture.SIZE, TipBitmaps.grain().width)
    }
}
