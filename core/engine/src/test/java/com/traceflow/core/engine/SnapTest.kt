package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.pixels
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

/** P2-03: hold to snap turns the live stroke into a shape; undo removes it in one step. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SnapTest {
    private val brush = BrushSettings(size = 4f, color = Color.BLUE, stabilizer = 0)

    private fun roughCircle(ed: Editor) {
        val pts =
            (0..60).map {
                val t = 2 * Math.PI * 0.97 * it / 60
                val wobble = if (it % 2 == 0) 3f else -3f
                StrokePoint(100f + (60f + wobble) * cos(t).toFloat(), 100f + (60f + wobble) * sin(t).toFloat(), 1f)
            }
        ed.beginStroke(pts.first(), brush)
        pts.drop(1).forEach(ed::addPoint)
    }

    @Test
    fun `holding turns a rough loop into a circle, committed as one undo step`() {
        val ed = Editor(200, 200, "S").apply { addRasterLayer() }
        val layer = ed.layers.single()
        val empty = pixels(layer.bitmap)
        roughCircle(ed)
        assertTrue(ed.snapLiveStroke())
        assertEquals("Circle", ed.snappedShape?.label)
        ed.endStroke(StrokePoint(160f, 100f, 1f))

        // Ink lies on the ideal circle (radius ~60): the point at angle 45° is painted.
        val x = (100 + 60 * cos(Math.PI / 4)).toInt()
        val y = (100 + 60 * sin(Math.PI / 4)).toInt()
        assertTrue(countMatching(layer.bitmap) { isBlueish(it) } > 100)
        assertTrue(isBlueish(layer.bitmap.getPixel(x, y)) || isBlueish(layer.bitmap.getPixel(x + 1, y)))

        ed.undo()
        assertArrayEquals("one step removes the whole shape", empty, pixels(layer.bitmap))
        // The next step back is adding the layer, so nothing of the shape was left in history.
        ed.undo()
        assertTrue(ed.layers.isEmpty())
    }

    @Test
    fun `dragging after the snap scales the shape about the start`() {
        val ed = Editor(300, 300, "S").apply { addRasterLayer() }
        ed.beginStroke(StrokePoint(50f, 150f, 1f), brush)
        for (i in 1..20) ed.addPoint(StrokePoint(50f + i * 5f, 150f + (if (i % 2 == 0) 1f else -1f), 1f))
        assertTrue(ed.snapLiveStroke())
        assertEquals("Line", ed.snappedShape?.label)
        // Hold point was (150, ~150); drag to (250, 150): the line doubles in length.
        ed.addPoint(StrokePoint(250f, 150f, 1f))
        ed.endStroke(StrokePoint(250f, 150f, 1f))
        val bmp = ed.layers.single().bitmap
        assertTrue(isBlueish(bmp.getPixel(240, 150)))
    }

    @Test
    fun `a scribble does not snap and keeps drawing freehand`() {
        val ed = Editor(200, 200, "S").apply { addRasterLayer() }
        ed.beginStroke(StrokePoint(0f, 0f, 1f), brush)
        for (i in 1..40) ed.addPoint(StrokePoint(i * 4f, if (i % 2 == 0) 0f else 60f, 1f))
        assertFalse(ed.snapLiveStroke())
        ed.endStroke(null)
        assertTrue(ed.canUndo)
    }
}
