package com.traceflow.core.engine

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

/** QA round 4 for B-01: tap reweighting now only strengthens stamps (`max(normal, tapStampAlpha)`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaB01Round4Test {
    private fun editor() = Editor(200, 100, "QA B-01 r4").apply { addRasterLayer() }

    private fun brush(
        flow: Float,
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        opacity: Float = 1f,
    ) = BrushSettings(kind = kind, size = size, color = Color.BLACK, opacity = opacity, flow = flow)

    private fun peak(ed: Editor) = pixels(ed.layers.last().bitmap).maxOf { Color.alpha(it) } / 255f

    private fun alphaAt(
        ed: Editor,
        x: Int,
        y: Int,
    ) = Color.alpha(ed.layers.last().bitmap.getPixel(x, y)) / 255f

    /** Pen resting at (100,50) with [samples] jitter samples alternating x = 100 + [wobble] / 100. */
    private fun hold(
        ed: Editor,
        b: BrushSettings,
        samples: Int,
        wobble: Float = 1.5f,
    ): List<Int> {
        ed.beginStroke(StrokePoint(100f, 50f, 1f), b)
        repeat(samples) { i -> ed.addPoint(StrokePoint(if (i % 2 == 0) 100f + wobble else 100f, 50f, 1f)) }
        val alphas = requireNotNull(ed.liveStroke).dabs.map { it.alpha }
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        return alphas
    }

    @Test
    fun `a still tap and a short wobble give about the flow at several sizes`() {
        for (size in listOf(4f, 8f, 20f, 60f)) {
            for (samples in listOf(0, 1, 2)) {
                val ed = editor()
                hold(ed, brush(0.3f, size = size), samples, wobble = size / 8f)
                assertEquals("size $size samples $samples", 0.3f, peak(ed), 0.06f)
            }
        }
    }

    /**
     * Holding the pen with jitter must never be fainter than a tap and must only build up with time. 8-bit
     * rounding near the crossover from tap alpha to normal alpha dips size 20 by ~4/255, hence 0.03 slack.
     */
    @Test
    fun `a jittery held dot never drops below the flow and only darkens with hold time`() {
        for (size in listOf(4f, 20f)) {
            val curve =
                listOf(0, 2, 4, 8, 16, 30, 60, 150, 300).map { n ->
                    n to peak(editor().also { hold(it, brush(0.3f, size = size), n) })
                }
            assertTrue("size $size curve $curve", curve.all { it.second >= 0.3f - 0.06f })
            val rising = curve.zipWithNext().all { (a, b) -> b.second >= a.second - 0.03f }
            assertTrue("size $size monotonic $curve", rising)
            println("QA r4 held dot size $size: $curve")
        }
    }

    @Test
    fun `no tap stamp is ever fainter than the normal stamp alpha`() {
        for (size in listOf(4f, 20f)) {
            val normal = (FlowMath.stampAlpha(0.3f, size, FlowMath.step(size)) * 255f).roundToInt()
            for (n in listOf(0, 3, 10, 60, 300)) {
                val alphas = hold(editor(), brush(0.3f, size = size), n)
                assertTrue("size $size n $n: ${alphas.distinct()} < $normal", alphas.all { it >= normal })
            }
        }
    }

    @Test
    fun `a held jittery eraser removes at least flow times opacity and never more than everything`() {
        for ((flow, opacity) in listOf(0.3f to 1f, 0.5f to 0.5f)) {
            for (n in listOf(0, 4, 60)) {
                val ed = editor()
                ed.beginStroke(StrokePoint(40f, 50f, 1f), brush(1f))
                for (x in 41..160) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
                ed.endStroke(StrokePoint(160f, 50f, 1f))
                hold(ed, brush(flow, BrushKind.ERASER, opacity = opacity), n)
                val left = (95..110).minOf { alphaAt(ed, it, 50) }
                assertTrue("flow $flow opacity $opacity n $n left $left", left <= 1f - flow * opacity + 0.06f)
                assertTrue("eraser never touches far ink", alphaAt(ed, 50, 50) > 0.99f)
            }
        }
    }

    @Test
    fun `held dot undo redo undo is pixel exact`() {
        val ed = editor()
        hold(ed, brush(1f), 0)
        val base = pixels(ed.layers.last().bitmap)
        hold(ed, brush(0.3f, size = 4f), 60)
        val held = pixels(ed.layers.last().bitmap)
        assertTrue(ed.undo())
        assertArrayEquals(base, pixels(ed.layers.last().bitmap))
        assertTrue(ed.redo())
        assertArrayEquals(held, pixels(ed.layers.last().bitmap))
        assertTrue(ed.undo())
        assertArrayEquals(base, pixels(ed.layers.last().bitmap))
    }

    @Test
    fun `full flow and airbrush held dots are not touched by tap reweighting`() {
        val solid = editor().also { hold(it, brush(1f), 60) }
        assertEquals(1f, peak(solid), 0.01f)
        val ed = editor()
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f, BrushKind.AIRBRUSH, size = 30f))
        repeat(60) { i -> ed.addPoint(StrokePoint(if (i % 2 == 0) 101.5f else 100f, 50f, 1f)) }
        val before = requireNotNull(ed.liveStroke).dabs.map { it.alpha }
        val live = requireNotNull(ed.liveStroke)
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        assertEquals("airbrush dabs unchanged by finish", before, live.dabs.map { it.alpha })
    }
}
