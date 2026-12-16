package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** P2-01: the overlay draws an independent copy of the live stroke, with an optional predicted tail. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LivePreviewTest {
    private fun drawing(): Editor =
        Editor(200, 100, "L").apply {
            addRasterLayer()
            beginStroke(StrokePoint(10f, 50f, 1f), BrushSettings(size = 6f, color = Color.BLUE, stabilizer = 0))
            for (i in 1..10) addPoint(StrokePoint(10f + i * 8f, 50f, 1f))
        }

    private fun render(p: LivePreview): Bitmap =
        Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { p.draw(Canvas(it)) }

    @Test
    fun `preview shows the live stroke and the predicted tail`() {
        val ed = drawing()
        val plain = render(requireNotNull(ed.livePreview(emptyList())))
        assertTrue(isBlueish(plain.getPixel(50, 50)))
        assertEquals(0, Color.alpha(plain.getPixel(150, 50)))

        val predicted = render(requireNotNull(ed.livePreview(listOf(StrokePoint(160f, 50f, 1f)))))
        assertTrue("predicted tail drawn", isBlueish(predicted.getPixel(150, 50)))
    }

    @Test
    fun `the copy is unaffected by later strokes`() {
        val ed = drawing()
        val preview = requireNotNull(ed.livePreview(emptyList()))
        ed.addPoint(StrokePoint(190f, 50f, 1f))
        ed.endStroke(null)
        assertEquals(0, Color.alpha(render(preview).getPixel(185, 50)))
    }

    @Test
    fun `nothing to preview without a live stroke`() {
        assertNull(Editor(10, 10, "L").livePreview(emptyList()))
    }

    @Test
    fun `the main composite can leave the live stroke to the overlay`() {
        val ed = drawing()
        val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(bmp), drawLive = false)
        assertEquals(0, countMatching(bmp) { isBlueish(it) })
        ed.composite(Canvas(bmp), drawLive = true)
        assertTrue(countMatching(bmp) { isBlueish(it) } > 20)
    }

    @Test
    fun `stroke is on top only when no visible layer covers it`() {
        val ed = drawing()
        assertTrue(ed.liveStrokeOnTop)
        val e2 = Editor(50, 50, "L")
        val bottom = requireNotNull(e2.addRasterLayer())
        requireNotNull(e2.addRasterLayer())
        e2.setActive(bottom.props.id)
        e2.beginStroke(StrokePoint(5f, 5f, 1f), BrushSettings(stabilizer = 0))
        assertTrue(!e2.liveStrokeOnTop)
    }

    @Test
    fun `preview reaches the pen even when the stabilizer trails behind`() {
        val ed = Editor(200, 100, "L")
        ed.addRasterLayer()
        // Heavy smoothing: the committed line lags well behind the pen.
        ed.beginStroke(StrokePoint(10f, 50f, 1f), BrushSettings(size = 6f, color = Color.BLUE, stabilizer = 10))
        for (i in 1..6) ed.addPoint(StrokePoint(10f + i * 30f, 50f, 1f))
        val bmp = render(requireNotNull(ed.livePreview(emptyList())))
        assertTrue("ink under the pen at x=185", TestPixels.isBlueish(bmp.getPixel(185, 50)))
    }

    @Test
    fun `deltas contain only the new part, and a snap is resent whole`() {
        val ed = drawing()
        val first = requireNotNull(ed.liveInfo)
        ed.addPoint(StrokePoint(150f, 50f, 1f))
        ed.addPoint(StrokePoint(170f, 50f, 1f))
        val delta = render(requireNotNull(ed.liveDelta(first.segments, first.dabs)))
        assertEquals("old part not in the delta", 0, Color.alpha(delta.getPixel(40, 50)))
        assertTrue("new part in the delta", TestPixels.isBlueish(delta.getPixel(160, 50)))
        assertEquals(255, first.alpha)
        val before = requireNotNull(ed.liveInfo).generation
        // A straight stroke snaps to a line: geometry is rebuilt, so the generation changes.
        assertTrue(ed.snapLiveStroke())
        assertTrue(requireNotNull(ed.liveInfo).generation != before)
    }
}
