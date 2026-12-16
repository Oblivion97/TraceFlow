package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** B-01: flow lays down part of the ink per pass and builds up on repeated passes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlowStrokeTest {
    private fun editor() = Editor(200, 100, "Flow").apply { addRasterLayer() }

    private fun pass(
        ed: Editor,
        flow: Float,
        kind: BrushKind = BrushKind.PEN,
        y: Float = 50f,
    ) {
        val brush =
            BrushSettings(kind = kind, size = 20f, color = Color.BLACK, opacity = 1f, flow = flow, stabilizer = 0)
        requireNotNull(ed.beginStroke(StrokePoint(20f, y, 1f), brush) == null) { "stroke blocked" }
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), y, 1f))
        ed.endStroke(StrokePoint(180f, y, 1f))
    }

    private fun alphaAt(
        ed: Editor,
        x: Int,
        y: Int,
    ) = Color.alpha(ed.layers.last().bitmap.getPixel(x, y)) / 255f

    @Test
    fun `full flow is a solid line, as before`() {
        val ed = editor()
        pass(ed, 1f)
        assertEquals(1f, alphaAt(ed, 100, 50), 0.01f)
    }

    @Test
    fun `low flow lays down about that much ink in one pass`() {
        val ed = editor()
        pass(ed, 0.3f)
        val a = alphaAt(ed, 100, 50)
        assertEquals("one pass at 30% flow", 0.3f, a, 0.08f)
    }

    @Test
    fun `passing again builds the tone up`() {
        val ed = editor()
        pass(ed, 0.3f)
        val once = alphaAt(ed, 100, 50)
        pass(ed, 0.3f)
        val twice = alphaAt(ed, 100, 50)
        assertTrue("second pass darker: $once -> $twice", twice > once + 0.1f)
        assertEquals(0.51f, twice, 0.1f)
    }

    @Test
    fun `a low-flow eraser removes part of the ink`() {
        val ed = editor()
        pass(ed, 1f)
        pass(ed, 0.3f, kind = BrushKind.ERASER)
        val a = alphaAt(ed, 100, 50)
        assertTrue("partly erased: $a", a in 0.55f..0.85f)
    }

    @Test
    fun `a flow stroke is still one undo step`() {
        val ed = editor()
        pass(ed, 0.3f)
        assertTrue(ed.undo())
        assertEquals(0f, alphaAt(ed, 100, 50), 0f)
    }

    @Test
    fun `the live preview matches the committed stroke`() {
        val ed = editor()
        val brush =
            BrushSettings(
                kind = BrushKind.PEN,
                size = 20f,
                color = Color.BLACK,
                opacity = 1f,
                flow = 0.3f,
                stabilizer = 0,
            )
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush)
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        val preview = requireNotNull(ed.livePreview(emptyList()))
        val bmp = android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888)
        preview.draw(android.graphics.Canvas(bmp))
        val live = Color.alpha(bmp.getPixel(100, 50)) / 255f
        ed.endStroke(StrokePoint(180f, 50f, 1f))
        assertEquals(alphaAt(ed, 100, 50), live, 0.06f)
    }
}
