package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.DynamicsCurve
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** B-02: pressure, speed, taper and tilt in real pixels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DynamicsStrokeTest {
    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "Dynamics").apply { addRasterLayer() }

    private fun brush(
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        flow: Float = 1f,
        dynamics: BrushDynamics? = null,
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = Color.BLACK,
        opacity = 1f,
        flow = flow,
        stabilizer = 0,
        dynamics = dynamics,
    )

    /** A straight line from x 20 to 180 at [y], one point every [step] px, [msPerPoint] ms apart. */
    private fun line(
        ed: Editor,
        b: BrushSettings,
        pressure: Float = 1f,
        y: Float = 50f,
        step: Int = 5,
        msPerPoint: Long = 0L,
        tilt: Float = 0f,
        azimuth: Float = 0f,
        commit: Boolean = true,
    ) {
        var time = 1000L

        fun pt(x: Float) = StrokePoint(x, y, pressure, tilt, time, azimuth)
        assertEquals(null, ed.beginStroke(pt(20f), b))
        for (x in 20 + step..180 step step) {
            time += msPerPoint
            ed.addPoint(pt(x.toFloat()))
        }
        if (commit) ed.endStroke(pt(180f))
    }

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun alphaAt(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y)) / 255f

    /** Painted height of column [x] (pixels at least half covered). */
    private fun widthAt(
        b: Bitmap,
        x: Int,
    ): Int = (0 until b.height).count { Color.alpha(b.getPixel(x, it)) >= 128 }

    /** Painted width of row [y] between [x0] and [x1]. */
    private fun extentX(
        b: Bitmap,
        y: Int,
        x0: Int = 0,
        x1: Int = b.width,
    ): Int = (x0 until x1).count { Color.alpha(b.getPixel(it, y)) >= 64 }

    // ------------------------------------------------------------ pressure

    @Test
    fun `a light pencil stroke is visibly paler than a hard one`() {
        val light = editor().also { line(it, brush(BrushKind.PENCIL), pressure = 0.2f) }
        val hard = editor().also { line(it, brush(BrushKind.PENCIL), pressure = 1f) }
        val a = alphaAt(ink(light), 100, 50)
        val b = alphaAt(ink(hard), 100, 50)
        assertEquals("hard pencil keeps its old strength", 0.85f, b, 0.02f)
        assertTrue("light $a vs hard $b", a < b * 0.6f)
        assertTrue("light is still visible: $a", a > 0.2f)
    }

    @Test
    fun `a light low-flow pencil stroke is paler than a hard one too`() {
        val light = editor().also { line(it, brush(BrushKind.PENCIL, flow = 0.5f), pressure = 0.2f) }
        val hard = editor().also { line(it, brush(BrushKind.PENCIL, flow = 0.5f), pressure = 1f) }
        val a = alphaAt(ink(light), 100, 50)
        val b = alphaAt(ink(hard), 100, 50)
        assertTrue("light $a vs hard $b", a < b * 0.7f)
    }

    @Test
    fun `a pressure-opacity line is even along its length, with no dark beads at the joins`() {
        val ed = editor()
        line(ed, brush(BrushKind.PENCIL), pressure = 0.3f, step = 3)
        val alphas = (40..160).map { Color.alpha(ink(ed).getPixel(it, 50)) }
        val spread = alphas.max() - alphas.min()
        assertTrue("alpha along the line ${alphas.min()}..${alphas.max()}", spread <= 3)
    }

    @Test
    fun `pressure drives size`() {
        val light = editor().also { line(it, brush(), pressure = 0.3f) }
        val hard = editor().also { line(it, brush(), pressure = 1f) }
        assertTrue(widthAt(ink(light), 100) < widthAt(ink(hard), 100) - 6)
    }

    @Test
    fun `a pressure-flow curve lays down less with a light touch and builds up on a second pass`() {
        val dyn = BrushDynamics(size = DynamicsCurve.FLAT, flow = DynamicsCurve.ramp(0.1f))
        val ed = editor()
        line(ed, brush(dynamics = dyn), pressure = 0.3f)
        val once = alphaAt(ink(ed), 100, 50)
        line(ed, brush(dynamics = dyn), pressure = 0.3f)
        val twice = alphaAt(ink(ed), 100, 50)
        val hard = editor().also { line(it, brush(dynamics = dyn), pressure = 1f) }
        // Flow at p 0.3 = 0.1 + 0.9 × 0.3 = 0.37.
        assertEquals(0.37f, once, 0.08f)
        assertTrue("builds up: $once -> $twice", twice > once + 0.1f)
        assertEquals("full pressure is full flow", 1f, alphaAt(ink(hard), 100, 50), 0.02f)
    }

    // ------------------------------------------------------------ speed

    @Test
    fun `a fast flick is thinner than a slow stroke at the same pressure`() {
        val slow = editor().also { line(it, brush(), msPerPoint = 8L) } // 0.6 px/ms
        val fast = editor().also { line(it, brush(), step = 10, msPerPoint = 1L) } // 10 px/ms
        val still = editor().also { line(it, brush()) } // no times
        val ws = widthAt(ink(slow), 150)
        val wf = widthAt(ink(fast), 150)
        assertEquals("slow strokes keep their width", widthAt(ink(still), 150), ws)
        assertTrue("fast $wf vs slow $ws", wf <= ws - 3)
    }

    // ------------------------------------------------------------ taper

    private val tapered = BrushDynamics(size = DynamicsCurve.FLAT, taperIn = 2f, taperOut = 2f, taperTip = 0.2f)

    @Test
    fun `taper thins the start and the end and leaves the middle alone`() {
        val ed = editor()
        line(ed, brush(dynamics = tapered))
        val plain = editor().also { line(it, brush(dynamics = BrushDynamics())) }
        val mid = widthAt(ink(ed), 100)
        assertEquals("middle untouched", widthAt(ink(plain), 100), mid)
        val start = widthAt(ink(ed), 24)
        val end = widthAt(ink(ed), 176)
        assertTrue("start $start < mid $mid", start <= mid / 2)
        assertTrue("end $end < mid $mid", end <= mid / 2)
        assertTrue("start and end taper alike: $start vs $end", abs(start - end) <= 2)
        // Widths rise steadily into the stroke.
        val rising = (22..60 step 4).map { widthAt(ink(ed), it) }
        rising.zipWithNext().forEach { (a, b) -> assertTrue("rising $rising", b >= a) }
    }

    @Test
    fun `a low-flow taper narrows the line without changing its tone`() {
        val ed = editor()
        line(ed, brush(flow = 0.3f, dynamics = tapered))
        val mid = alphaAt(ink(ed), 100, 50)
        val nearEnd = alphaAt(ink(ed), 165, 50)
        val nearStart = alphaAt(ink(ed), 35, 50)
        assertEquals(0.3f, mid, 0.08f)
        assertEquals("end tone $nearEnd", mid, nearEnd, 0.1f)
        assertEquals("start tone $nearStart", mid, nearStart, 0.1f)
        assertTrue(
            widthAt(ink(ed), 176) < widthAt(ink(ed), 100) || alphaAt(ink(ed), 176, 58) < alphaAt(ink(ed), 100, 58),
        )
    }

    @Test
    fun `a tap with taper is still a full dot`() {
        val ed = editor()
        val b = brush(dynamics = tapered)
        ed.beginStroke(StrokePoint(100f, 50f, 1f), b)
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        val plain = editor()
        plain.beginStroke(StrokePoint(100f, 50f, 1f), brush(dynamics = BrushDynamics()))
        plain.endStroke(StrokePoint(100f, 50f, 1f))
        assertEquals(widthAt(ink(plain), 100), widthAt(ink(ed), 100))
        assertTrue(widthAt(ink(ed), 100) >= 18)
    }

    @Test
    fun `a snapped shape keeps an even width, without taper`() {
        val ed = editor(200, 200)
        val pts =
            (0..60).map {
                val t = 2 * Math.PI * 0.97 * it / 60
                StrokePoint(100f + 60f * cos(t).toFloat(), 100f + 60f * sin(t).toFloat(), 1f, time = it * 1L)
            }
        ed.beginStroke(pts.first(), brush(size = 8f, dynamics = tapered.copy(speedThinning = 0.9f)))
        pts.drop(1).forEach(ed::addPoint)
        assertTrue(ed.snapLiveStroke())
        val s = requireNotNull(ed.liveStroke)
        assertTrue(s.shaped)
        ed.endStroke(StrokePoint(160f, 100f, 1f))
        assertTrue("one even width", s.segs.all { it.w == 8f })
        // The circle's start (angle 0) is as wide as its far side.
        val bmp = ink(ed)
        val atStart = (90..110).count { Color.alpha(bmp.getPixel(160, it)) >= 128 }
        val atFar = (90..110).count { Color.alpha(bmp.getPixel(40, it)) >= 128 }
        assertTrue("$atStart vs $atFar", abs(atStart - atFar) <= 1)
    }

    // ------------------------------------------------------------ tilt

    @Test
    fun `when the pen reports no tilt the pixels are exactly as without tilt dynamics`() {
        val withTilt = editor().also { line(it, brush(BrushKind.PENCIL), pressure = 0.6f, msPerPoint = 4L) }
        val noTiltDyn = BrushDynamics.forKind(BrushKind.PENCIL).copy(tiltSize = 0f, tiltFlatten = 0f)
        val without =
            editor().also {
                line(it, brush(BrushKind.PENCIL, dynamics = noTiltDyn), pressure = 0.6f, msPerPoint = 4L)
            }
        assertArrayEquals(pixels(ink(without)), pixels(ink(withTilt)))
        // And a low-flow pencil too (stamps).
        val a = editor().also { line(it, brush(BrushKind.PENCIL, flow = 0.4f), pressure = 0.6f) }
        val b = editor().also { line(it, brush(BrushKind.PENCIL, flow = 0.4f, dynamics = noTiltDyn), pressure = 0.6f) }
        assertArrayEquals(pixels(ink(b)), pixels(ink(a)))
    }

    @Test
    fun `a pencil on its side draws a broader line`() {
        val upright = editor().also { line(it, brush(BrushKind.PENCIL), tilt = 0.4f) }
        val side = editor().also { line(it, brush(BrushKind.PENCIL), tilt = 1.5f) }
        val wu = widthAt(ink(upright), 100)
        val ws = widthAt(ink(side), 100)
        assertTrue("side $ws vs upright $wu", ws >= wu * 2)
    }

    @Test
    fun `tilted stamps follow the pen's direction`() {
        // Low flow pencil, so it is drawn as stamps that can flatten. A single tap shows one stamp's shape.
        fun tap(azimuth: Float): Bitmap {
            val ed = editor(120, 120)
            val b = brush(BrushKind.PENCIL, size = 40f, flow = 0.9f)
            ed.beginStroke(StrokePoint(60f, 60f, 1f, tilt = 1.5f, azimuth = azimuth), b)
            ed.endStroke(StrokePoint(60f, 60f, 1f, tilt = 1.5f, azimuth = azimuth))
            return ink(ed)
        }
        val along = tap(0f) // leaning along x
        val across = tap((Math.PI / 2).toFloat()) // leaning along y
        val alongW = extentX(along, 60)
        val alongH = (0 until 120).count { Color.alpha(along.getPixel(60, it)) >= 64 }
        val acrossW = extentX(across, 60)
        val acrossH = (0 until 120).count { Color.alpha(across.getPixel(60, it)) >= 64 }
        assertTrue("along: $alongW wide, $alongH tall", alongW > alongH * 1.5f)
        assertTrue("across: $acrossW wide, $acrossH tall", acrossH > acrossW * 1.5f)
    }

    // ------------------------------------------------------------ determinism, undo, overlay

    @Test
    fun `the same input always gives the same pixels, and undo and redo restore them exactly`() {
        fun draw(ed: Editor) {
            line(ed, brush(BrushKind.PENCIL), pressure = 0.4f, msPerPoint = 2L, tilt = 1.2f, azimuth = 0.7f)
            line(ed, brush(flow = 0.35f, dynamics = tapered.copy(speedThinning = 0.5f)), y = 60f, msPerPoint = 1L)
            line(ed, brush(BrushKind.AIRBRUSH, size = 30f), pressure = 0.5f, y = 40f, tilt = 1.4f)
        }
        val a = editor().also(::draw)
        val b = editor().also(::draw)
        val drawn = pixels(ink(a))
        assertArrayEquals(drawn, pixels(ink(b)))
        assertTrue(a.undo())
        assertTrue(a.undo())
        assertTrue(a.undo())
        assertTrue("undone", pixels(ink(a)).all { Color.alpha(it) == 0 })
        assertTrue(a.redo())
        assertTrue(a.redo())
        assertTrue(a.redo())
        assertArrayEquals(drawn, pixels(ink(a)))
    }

    @Test
    fun `incremental overlay deltas add up to the committed dynamics stroke`() {
        // Pressure size, speed thinning and a start taper: all applied as the stroke grows, so the deltas
        // the overlay draws piece by piece must add up to the commit. (Pressure → opacity lines are sent
        // whole instead; see GradedStrokeTest.)
        val dyn =
            BrushDynamics(
                size = DynamicsCurve.ramp(0.3f),
                speedThinning = 0.5f,
                taperIn = 2f,
            )
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 0.5f, time = 0L), brush(dynamics = dyn))
        val deltas = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        var segs = 0
        var t = 0L
        for (x in 23..180 step 3) {
            t += if (x > 100) 1L else 6L
            ed.addPoint(StrokePoint(x.toFloat(), 50f + (x % 7), 0.3f + (x % 5) / 10f, time = t))
            val info = requireNotNull(ed.liveInfo)
            assertEquals(255, info.alpha)
            assertFalse("not graded, so incremental", info.graded)
            requireNotNull(ed.liveDelta(segs, 0)).draw(Canvas(deltas))
            segs = info.segments
        }
        // The committed stroke is the reference: (livePreview adds a bridge dot to the nib, the deltas don't).
        ed.endStroke(null)
        val pa = pixels(deltas)
        val pb = pixels(ink(ed))
        val worst = pa.indices.maxOf { abs(Color.alpha(pa[it]) - Color.alpha(pb[it])) }
        assertTrue("deltas vs committed: $worst", worst <= 2)
        assertTrue("stroke drawn", pb.count { Color.alpha(it) > 200 } > 500)
        // With pressure → opacity the stroke reports itself graded, so the overlay sends whole frames.
        val graded = editor()
        graded.beginStroke(StrokePoint(20f, 50f, 0.5f), brush(dynamics = dyn.copy(opacity = DynamicsCurve.ramp(0.3f))))
        assertTrue(requireNotNull(graded.liveInfo).graded)
    }

    @Test
    fun `the live pencil preview matches the committed pencil stroke`() {
        val ed = editor()
        line(ed, brush(BrushKind.PENCIL), pressure = 0.35f, commit = false)
        val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
        ed.endStroke(null)
        assertEquals(alphaAt(ink(ed), 100, 50), alphaAt(live, 100, 50), 0.02f)
    }

    // ------------------------------------------------------------ guarantees that must hold

    @Test
    fun `the side-button eraser erases fully whatever the brush's dynamics`() {
        val ed = editor()
        line(ed, brush())
        val custom = BrushDynamics(flow = DynamicsCurve.ramp(0.05f), opacity = DynamicsCurve.ramp(0.05f), taperIn = 3f)
        val b = brush(BrushKind.PENCIL, size = 30f, flow = 0.2f, dynamics = custom)
        ed.beginStroke(StrokePoint(20f, 50f, 0.1f), b, forceEraser = true)
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 0.1f))
        ed.endStroke(StrokePoint(180f, 50f, 0.1f))
        assertEquals(0f, alphaAt(ink(ed), 100, 50), 0f)
    }

    @Test
    fun `dynamics strokes on an ink layer never touch the reference, which stays out of the export`() {
        val ed = Editor(200, 100, "Ref")
        ed.addReferenceLayer(solid(50, 25, Color.RED))
        val ref = ed.layers.first()
        val refBefore = pixels(ref.bitmap)
        line(ed, brush(BrushKind.PENCIL), pressure = 0.3f)
        assertTrue(ref.props.locked)
        assertArrayEquals(refBefore, pixels(ref.bitmap))
        val flat = ed.flatten(background = null)
        assertEquals("reference excluded", 0, Color.alpha(flat.getPixel(5, 5)))
        assertNotEquals(0, Color.alpha(flat.getPixel(100, 50)))
        // Drawing on the locked reference itself is refused.
        ed.setActive(ref.props.id)
        assertFalse(ed.beginStroke(StrokePoint(10f, 10f, 1f), brush(BrushKind.PENCIL)) == null)
    }
}
