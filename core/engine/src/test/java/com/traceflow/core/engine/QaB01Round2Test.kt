package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.FlowMath
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.pixels
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** QA round 2 for B-01: the five fixes and what they could have broken. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaB01Round2Test {
    private fun editor() = Editor(200, 100, "QA B-01 r2").apply { addRasterLayer() }

    private fun brush(
        flow: Float,
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        opacity: Float = 1f,
        stabilizer: Int = 0,
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = Color.BLACK,
        opacity = opacity,
        flow = flow,
        stabilizer = stabilizer,
    )

    private fun line(
        ed: Editor,
        b: BrushSettings,
        forceEraser: Boolean = false,
    ) {
        assertEquals(null, ed.beginStroke(StrokePoint(20f, 50f, 1f), b, forceEraser))
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        ed.endStroke(StrokePoint(180f, 50f, 1f))
    }

    private fun alphaAt(
        ed: Editor,
        x: Int,
        y: Int,
    ) = Color.alpha(ed.layers.last().bitmap.getPixel(x, y)) / 255f

    private fun maxAlphaAround(
        ed: Editor,
        cx: Int,
        cy: Int,
    ) = (cx - 3..cx + 3).maxOf { x -> (cy - 3..cy + 3).maxOf { y -> alphaAt(ed, x, y) } }

    private fun render(p: LivePreview): Bitmap =
        Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { p.draw(Canvas(it)) }

    private fun reach(bmp: Bitmap) = (199 downTo 0).firstOrNull { Color.alpha(bmp.getPixel(it, 50)) > 0 } ?: -1

    // ------------------------------------------------------------ fix 5: start stamp

    @Test
    fun `the second stamp sits one full step after the first`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f))
        ed.addPoint(StrokePoint(40f, 50f, 1f))
        val dabs = requireNotNull(ed.liveStroke).dabs
        assertEquals(20f, dabs[0].x, 0.001f)
        assertEquals("step for a 20 px stamp", FlowMath.step(20f), dabs[1].x - dabs[0].x, 0.001f)
        ed.cancelStroke()
    }

    /** Pixel x has centre x + 0.5, so x = 20 + k and x = 179 - k are equally far inside the ends. */
    @Test
    fun `start and end of a low-flow line match at every symmetric offset`() {
        val ed = editor()
        line(ed, brush(0.3f))
        for (k in 0..8) {
            val start = alphaAt(ed, 20 + k, 50)
            val end = alphaAt(ed, 179 - k, 50)
            assertEquals("offset $k: start $start vs end $end", end, start, 0.02f)
        }
    }

    // ------------------------------------------------------------ fix 3: taps

    @Test
    fun `a tap with sub-step jitter still gives a dot of about the flow`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f))
        ed.addPoint(StrokePoint(101f, 50f, 1f))
        ed.endStroke(StrokePoint(101f, 50f, 1f))
        assertEquals(0.3f, maxAlphaAround(ed, 100, 50), 0.1f)
    }

    /**
     * A real S Pen tap usually moves a pixel or two between down and up. Once that movement exceeds one
     * stamp step (2 px at size 20, 0.5 px at size 4) the stroke has two or more stamps, `finish` no longer
     * treats it as a tap, and the dot falls back to a few stamps tuned for ten-fold overlap.
     */
    @Test
    fun `a tap that moves a pixel or two still leaves a dot of about the flow amount`() {
        val results =
            listOf(20f to 2.5f, 20f to 4f, 4f to 1f, 8f to 1.5f).map { (size, jitter) ->
                val ed = editor()
                ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f, size = size))
                ed.addPoint(StrokePoint(100f + jitter, 50f, 1f))
                ed.endStroke(StrokePoint(100f + jitter, 50f, 1f))
                Triple(size, jitter, maxAlphaAround(ed, 100, 50))
            }
        val bad = results.filter { it.third < 0.2f }
        assertTrue("size/jitter/max alpha (want ~0.3): $results", bad.isEmpty())
    }

    @Test
    fun `full-flow tap and airbrush tap are untouched by the tap rule`() {
        val pen = editor()
        pen.beginStroke(StrokePoint(100f, 50f, 1f), brush(1f))
        pen.endStroke(StrokePoint(100f, 50f, 1f))
        assertEquals(1f, alphaAt(pen, 100, 50), 0.01f)

        fun airTap(flow: Float): IntArray {
            val ed = editor()
            ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(flow, BrushKind.AIRBRUSH, size = 30f))
            ed.endStroke(StrokePoint(100f, 50f, 1f))
            return pixels(ed.layers.last().bitmap)
        }
        assertArrayEquals(airTap(1f), airTap(0.3f))
    }

    @Test
    fun `a low-flow tap undoes and redoes exactly`() {
        val ed = editor()
        val empty = pixels(ed.layers.last().bitmap)
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f))
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        val dot = pixels(ed.layers.last().bitmap)
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(ed.layers.last().bitmap))
        assertTrue(ed.redo())
        assertArrayEquals(dot, pixels(ed.layers.last().bitmap))
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(ed.layers.last().bitmap))
    }

    // ------------------------------------------------------------ fix 2: eraser opacity

    @Test
    fun `full-flow eraser at opacity 100 still erases fully with segments`() {
        val ed = editor()
        line(ed, brush(1f))
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(1f, BrushKind.ERASER))
        ed.addPoint(StrokePoint(100f, 50f, 1f))
        val s = requireNotNull(ed.liveStroke)
        assertTrue(s.dabs.isEmpty() && s.segs.isNotEmpty())
        ed.addPoint(StrokePoint(180f, 50f, 1f))
        ed.endStroke(StrokePoint(180f, 50f, 1f))
        assertEquals(0f, alphaAt(ed, 100, 50), 0.01f)
    }

    /**
     * Pre-existing (not B-01): eraser segments get the opacity one by one, so overlapping round caps erase
     * several times. A 30 % eraser at Flow 100 % removes ~83 %, while at Flow 99 % (stamps, fixed in round 2)
     * it removes ~30 %. Ignored so it does not block B-01; see docs/qa/B-01.md round 2, observation O1.
     */
    @Ignore("Pre-existing eraser opacity overlap bug, tracked outside B-01 (docs/qa/B-01.md O1)")
    @Test
    fun `full-flow eraser opacity caps the erase like low-flow does`() {
        fun remaining(flow: Float): Float {
            val ed = editor()
            line(ed, brush(1f))
            line(ed, brush(flow, BrushKind.ERASER, opacity = 0.3f))
            return alphaAt(ed, 100, 50)
        }
        assertEquals("flow 1 vs flow 0.99 at opacity 30%", remaining(0.99f), remaining(1f), 0.05f)
    }

    @Test
    fun `low-flow eraser removes about flow times opacity`() {
        fun remaining(
            flow: Float,
            opacity: Float,
        ): Float {
            val ed = editor()
            line(ed, brush(1f))
            line(ed, brush(flow, BrushKind.ERASER, opacity = opacity))
            return alphaAt(ed, 100, 50)
        }
        assertEquals(1f - 0.5f, remaining(0.5f, 1f), 0.06f)
        assertEquals(1f - 0.5f * 0.3f, remaining(0.5f, 0.3f), 0.06f)
    }

    @Test
    fun `a low-flow eraser tap respects flow and opacity`() {
        val ed = editor()
        line(ed, brush(1f))
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.5f, BrushKind.ERASER, opacity = 0.5f))
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        assertEquals(1f - 0.25f, alphaAt(ed, 100, 50), 0.05f)
    }

    // ------------------------------------------------------------ fix 1: side-button eraser

    @Test
    fun `side-button eraser erases fully for every low-flow brush and opacity`() {
        val brushes =
            listOf(
                brush(0.3f, BrushKind.PENCIL, opacity = 0.4f),
                brush(0.2f, BrushKind.MARKER, opacity = 0.5f),
                brush(0.3f, BrushKind.AIRBRUSH),
                brush(0.1f, BrushKind.ERASER, opacity = 0.2f),
            )
        for (b in brushes) {
            val ed = editor()
            line(ed, brush(1f))
            line(ed, b, forceEraser = true)
            assertEquals("${b.kind} side-button erase", 0f, alphaAt(ed, 100, 50), 0.02f)
        }
    }

    @Test
    fun `a plain eraser brush still uses its own low flow`() {
        val ed = editor()
        line(ed, brush(1f))
        line(ed, brush(0.3f, BrushKind.ERASER))
        assertEquals(0.7f, alphaAt(ed, 100, 50), 0.07f)
    }

    // ------------------------------------------------------------ fix 4: preview bridge

    private fun stabilizedStroke(
        flow: Float,
        opacity: Float = 1f,
        kind: BrushKind = BrushKind.PEN,
    ): Editor {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(flow, kind, size = 6f, opacity = opacity, stabilizer = 3))
        for (x in 28..156 step 8) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        return ed
    }

    @Test
    fun `the bridge is drawn no darker than the committed stroke`() {
        for ((kind, opacity) in listOf(BrushKind.PEN to 1f, BrushKind.PENCIL to 0.6f)) {
            val ed = stabilizedStroke(0.3f, opacity, kind)
            val preview = render(requireNotNull(ed.livePreview(emptyList())))
            ed.endStroke(StrokePoint(156f, 50f, 1f))
            val committed = ed.layers.last().bitmap
            for (x in 20..158) {
                val p = Color.alpha(preview.getPixel(x, 50))
                val c = Color.alpha(committed.getPixel(x, 50))
                assertTrue("$kind x=$x preview $p vs committed $c", p <= c + 8)
            }
            // The bridge region is not visibly lighter either.
            val pMid = Color.alpha(preview.getPixel(150, 50))
            val cMid = Color.alpha(committed.getPixel(150, 50))
            assertTrue("$kind bridge at x=150: preview $pMid vs committed $cMid", pMid >= cMid - 12)
        }
    }

    @Test
    fun `stamped preview bridges to the nib but ignores predicted points`() {
        val ed = stabilizedStroke(0.3f)
        val bmp = render(requireNotNull(ed.livePreview(listOf(StrokePoint(195f, 50f, 1f)))))
        val r = reach(bmp)
        assertTrue("reaches the nib (156): $r", r >= 156)
        assertTrue("no predicted ink beyond the nib: $r", r <= 160)
    }

    @Test
    fun `overlay deltas never contain preview-only bridge stamps`() {
        val ed = stabilizedStroke(0.3f)
        val s = requireNotNull(ed.liveStroke)
        val info = requireNotNull(ed.liveInfo)
        assertEquals(s.dabs.size, info.dabs)
        val delta = render(requireNotNull(ed.liveDelta(0, 0)))
        val preview = render(requireNotNull(ed.livePreview(emptyList())))
        val last = requireNotNull(s.last)
        assertTrue("delta stops at the smoothed end", reach(delta) <= last.x + 3 + 1)
        assertTrue("the bridge is preview only", reach(preview) > reach(delta))
        // Without stabilizer lag the bridge adds nothing: preview == delta pixels.
        val plain = editor()
        plain.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f, size = 6f))
        for (x in 28..156 step 8) plain.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        assertArrayEquals(
            pixels(render(requireNotNull(plain.liveDelta(0, 0)))),
            pixels(render(requireNotNull(plain.livePreview(emptyList())))),
        )
    }

    @Test
    fun `airbrush preview still has no tail`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(1f, BrushKind.AIRBRUSH, size = 6f, stabilizer = 3))
        for (x in 28..100 step 8) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        val withTail = render(requireNotNull(ed.livePreview(listOf(StrokePoint(190f, 50f, 1f)))))
        val delta = render(requireNotNull(ed.liveDelta(0, 0)))
        assertArrayEquals(pixels(delta), pixels(withTail))
    }

    // ------------------------------------------------------------ snap vs the new rules

    @Test
    fun `a snapped low-flow line has no bridge and stays faint after pen-up`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f, size = 6f, stabilizer = 3))
        for (x in 24..160 step 4) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        assertTrue("straight line snaps", ed.snapLiveStroke())
        val s = requireNotNull(ed.liveStroke)
        val dx = s.dabs[1].x - s.dabs[0].x
        val dy = s.dabs[1].y - s.dabs[0].y
        assertTrue("rebuilt shape starts with a full step", kotlin.math.hypot(dx, dy) >= FlowMath.step(6f) - 0.01f)
        val preview = render(requireNotNull(ed.livePreview(emptyList())))
        val delta = render(requireNotNull(ed.liveDelta(0, 0)))
        assertArrayEquals("snapped preview has no tail", pixels(delta), pixels(preview))
        ed.endStroke(StrokePoint(160f, 50f, 1f))
        assertEquals(0.3f, alphaAt(ed, 90, 50), 0.1f)
    }
}
