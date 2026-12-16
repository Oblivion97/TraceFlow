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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** QA round 3 for B-01: the "wobbly tap" reweighting in `BrushEngine.finish` and what it could break. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaB01Round3Test {
    private fun editor() = Editor(200, 100, "QA B-01 r3").apply { addRasterLayer() }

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

    private fun alphaAt(
        ed: Editor,
        x: Int,
        y: Int,
    ) = Color.alpha(ed.layers.last().bitmap.getPixel(x, y)) / 255f

    private fun maxAlpha(bmp: Bitmap) = pixels(bmp).maxOf { Color.alpha(it) } / 255f

    private fun maxAlpha(ed: Editor) = maxAlpha(ed.layers.last().bitmap)

    /** A straight stroke along y = 50 from x0 to x0 + length, points every px, pressure from p0 to p1. */
    private fun stroke(
        ed: Editor,
        b: BrushSettings,
        x0: Float,
        length: Float,
        p0: Float = 1f,
        p1: Float = p0,
    ) {
        assertEquals(null, ed.beginStroke(StrokePoint(x0, 50f, p0), b))
        val n = length.roundToInt().coerceAtLeast(1)
        for (i in 1..n) {
            val f = i / n.toFloat()
            ed.addPoint(StrokePoint(x0 + length * f, 50f, p0 + (p1 - p0) * f))
        }
        ed.endStroke(StrokePoint(x0 + length, 50f, p1))
    }

    // ------------------------------------------------------------ the fix itself

    @Test
    fun `wobbly taps of many sizes and wobbles all give about the flow`() {
        val cases = listOf(20f to 2.5f, 20f to 4f, 20f to 15f, 4f to 1f, 4f to 3f, 8f to 1.5f, 100f to 30f)
        for ((size, wobble) in cases) {
            val ed = editor()
            stroke(ed, brush(0.3f, size = size), 100f, wobble)
            assertEquals("size $size wobble $wobble", 0.3f, maxAlpha(ed), 0.06f)
        }
    }

    /**
     * A pen resting on a dot jitters by a pixel; every jitter adds path, so stamps keep coming (0.5 px apart
     * for brushes under 5 px). Each of k stamps gets 1 − (1 − flow)^(1/k); from k ≈ 80 that rounds to 1/255,
     * and 8-bit source-over never accumulates 1/255 steps, so the whole dot drops to 1/255.
     */
    @Test
    fun `a dot held with a little jitter stays at about the flow`() {
        val results =
            listOf(4f to 60, 20f to 60, 20f to 150).map { (size, samples) ->
                val ed = editor()
                ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f, size = size))
                // About 0.25-0.6 s of S Pen samples while the nib rests and wobbles by 1-2 px.
                repeat(samples) { i -> ed.addPoint(StrokePoint(if (i % 2 == 0) 101.5f else 100f, 50f, 1f)) }
                val k = requireNotNull(ed.liveStroke).dabs.size
                ed.endStroke(StrokePoint(100f, 50f, 1f))
                Triple(size, k, maxAlpha(ed))
            }
        assertTrue("size/stamps/peak (want ~0.3): $results", results.all { it.third >= 0.22f })
    }

    // ------------------------------------------------------------ short strokes around one diameter

    /**
     * A stroke just under one diameter is now a "tap"; just over it is a normal stroke. With equal pressure
     * the tap rule gives k ≤ diameter/step stamps alpha ≥ the normal stamp alpha, so tone must not jump.
     */
    @Test
    fun `short strokes either side of one diameter have the same tone`() {
        val peaks =
            listOf(10f, 17f, 19f, 19.9f, 20.1f, 21f, 23f, 30f).map { len ->
                val ed = editor()
                stroke(ed, brush(0.3f), 80f, len)
                len to maxAlpha(ed)
            }
        for ((len, a) in peaks) assertEquals("length $len peaks $peaks", 0.3f, a, 0.05f)
        val under = peaks.first { it.first == 19.9f }.second
        val over = peaks.first { it.first == 20.1f }.second
        assertEquals("no jump at one diameter: $peaks", under, over, 0.03f)
    }

    @Test
    fun `a short stroke just under one diameter has its normal shape (ends as light as a long stroke)`() {
        fun endTone(len: Float): Float {
            val ed = editor()
            stroke(ed, brush(0.3f), 80f, len)
            // 2.5 px inside the end cap, on the centre line.
            return alphaAt(ed, (80f + len + 9.5f - 2.5f).toInt(), 50)
        }
        assertEquals(endTone(60f), endTone(19f), 0.04f)
    }

    /**
     * The tap test uses only the first stamp's radius. A quick hatching flick that starts heavy and lifts
     * off (pressure 1 → 0.05, 18 px, size 20) passes it, so all its stamps — including the many tiny ones in
     * the tapering tail — are reweighted for k-fold overlap. The tail then nearly disappears, while the
     * same flick 4 px longer (not a "tap") keeps it.
     */
    @Test
    fun `a tapering flick just under one diameter keeps its tail`() {
        fun tail(len: Float): Float {
            val ed = editor()
            stroke(ed, brush(0.3f), 60f, len, p0 = 1f, p1 = 0.05f)
            // Peak tone in the last 3 px of the path (centre line), where the stamps are tiny.
            val end = (60f + len).toInt()
            return (end - 3..end).maxOf { alphaAt(ed, it, 50) }
        }
        val under = tail(18f)
        val over = tail(22f)
        assertTrue("tail of an 18 px flick $under vs 22 px flick $over", under >= over * 0.7f)
    }

    /**
     * Mirror case: the S Pen's first sample is often light (pressure ramps up). The tap radius then comes
     * from a tiny first stamp, so a 4 px wobble at normal pressure is not a tap and fades like bug 6.
     */
    @Test
    fun `a tap that starts with a light touch still gives about the flow`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(100f, 50f, 0.05f), brush(0.3f))
        ed.addPoint(StrokePoint(101f, 50f, 0.3f))
        ed.addPoint(StrokePoint(102f, 50f, 0.5f))
        ed.addPoint(StrokePoint(104f, 50f, 0.5f))
        ed.endStroke(StrokePoint(104f, 50f, 0.5f))
        assertEquals("light-touch tap peak", 0.3f, maxAlpha(ed), 0.1f)
    }

    // ------------------------------------------------------------ unchanged paths

    @Test
    fun `full flow and airbrush wobble taps are untouched`() {
        val ed = editor()
        stroke(ed, brush(1f), 100f, 3f)
        val s = editor()
        s.beginStroke(StrokePoint(100f, 50f, 1f), brush(1f))
        s.addPoint(StrokePoint(103f, 50f, 1f))
        assertTrue("full flow still segments", requireNotNull(s.liveStroke).dabs.isEmpty())
        s.cancelStroke()
        assertEquals(1f, alphaAt(ed, 101, 50), 0.01f)

        fun air(flow: Float): IntArray {
            val e = editor()
            stroke(e, brush(flow, BrushKind.AIRBRUSH, size = 30f), 100f, 3f)
            return pixels(e.layers.last().bitmap)
        }
        assertArrayEquals(air(1f), air(0.3f))
    }

    @Test
    fun `long low-flow strokes keep the normal stamp alpha`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f))
        for (x in 21..180) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        val before = requireNotNull(ed.liveStroke).dabs.map { it.alpha }
        ed.endStroke(StrokePoint(180f, 50f, 1f))
        val expected = (FlowMath.stampAlpha(0.3f, 20f, FlowMath.step(20f)) * 255f).roundToInt()
        assertTrue("all stamps normal: ${before.distinct()}", before.all { it == expected })
        assertEquals(0.3f, alphaAt(ed, 100, 50), 0.05f)
    }

    @Test
    fun `a low-flow eraser wobble tap removes flow times opacity`() {
        for ((flow, opacity) in listOf(0.3f to 1f, 0.5f to 0.5f)) {
            val ed = editor()
            stroke(ed, brush(1f), 40f, 120f)
            stroke(ed, brush(flow, BrushKind.ERASER, opacity = opacity), 100f, 3f)
            val left = (95..110).minOf { alphaAt(ed, it, 50) }
            assertEquals("eraser flow $flow opacity $opacity", 1f - flow * opacity, left, 0.06f)
        }
    }

    @Test
    fun `a wobble tap with the stabilizer on still gives about the flow`() {
        val ed = editor()
        stroke(ed, brush(0.3f, stabilizer = 3), 100f, 4f)
        assertEquals(0.3f, maxAlpha(ed), 0.06f)
    }

    @Test
    fun `wobble tap undo redo undo is pixel exact`() {
        val ed = editor()
        stroke(ed, brush(1f), 40f, 120f)
        val base = pixels(ed.layers.last().bitmap)
        stroke(ed, brush(0.3f), 100f, 3f)
        val tapped = pixels(ed.layers.last().bitmap)
        assertTrue(ed.undo())
        assertArrayEquals(base, pixels(ed.layers.last().bitmap))
        assertTrue(ed.redo())
        assertArrayEquals(tapped, pixels(ed.layers.last().bitmap))
        assertTrue(ed.undo())
        assertArrayEquals(base, pixels(ed.layers.last().bitmap))
    }

    @Test
    fun `a snapped low-flow shape keeps normal stamps`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f, size = 6f))
        for (x in 24..160 step 4) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        assertTrue(ed.snapLiveStroke())
        ed.endStroke(StrokePoint(160f, 50f, 1f))
        assertEquals(0.3f, alphaAt(ed, 90, 50), 0.08f)
    }

    /** The overlay shows the un-reweighted stamps until pen-up; it must never be darker than the result. */
    @Test
    fun `the live preview of a wobble tap is never darker than the committed dot`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f))
        ed.addPoint(StrokePoint(103f, 50f, 1f))
        val preview =
            Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also {
                requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it))
            }
        ed.endStroke(StrokePoint(103f, 50f, 1f))
        assertTrue("preview ${maxAlpha(preview)} vs committed ${maxAlpha(ed)}", maxAlpha(preview) <= maxAlpha(ed))
    }
}
