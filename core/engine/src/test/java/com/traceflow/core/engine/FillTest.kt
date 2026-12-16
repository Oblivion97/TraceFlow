package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.domain.FloodFill
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** P2-04: fill bucket on a real layer, one undo step, keeps lines on top. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FillTest {
    private fun boxed(): Editor =
        Editor(100, 100, "F").apply {
            addRasterLayer()
            // A closed square outline.
            stroke(this, 20f, 20f, 80f, 20f, color = Color.BLACK, size = 4f)
            stroke(this, 80f, 20f, 80f, 80f, color = Color.BLACK, size = 4f)
            stroke(this, 80f, 80f, 20f, 80f, color = Color.BLACK, size = 4f)
            stroke(this, 20f, 80f, 20f, 20f, color = Color.BLACK, size = 4f)
        }

    @Test
    fun `fill paints inside the outline, keeps the line and is one undo step`() {
        val ed = boxed()
        val layer = ed.layers.single()
        val before = pixels(layer.bitmap)
        val src = requireNotNull(ed.fillSource(allLayers = false))
        val region = FloodFill.region(src, 100, 100, 50, 50, tolerance = 10, gapClose = 0)
        assertEquals(null, ed.applyFill(layer.props.id, region, Color.RED, 1f))

        assertEquals(Color.RED, layer.bitmap.getPixel(50, 50))
        assertEquals(0, Color.alpha(layer.bitmap.getPixel(5, 5)))
        // The outline is still black on top.
        assertTrue(Color.red(layer.bitmap.getPixel(50, 20)) < 60)

        ed.undo()
        assertArrayEquals(before, pixels(layer.bitmap))
    }

    @Test
    fun `sampling all layers fills on the active layer using the reference's shapes`() {
        val ed = Editor(100, 100, "F")
        // Reference: white with a black square in the middle; the fill should stop at the square.
        val ref = solid(100, 100, Color.WHITE)
        for (y in 40 until 60) for (x in 40 until 60) ref.setPixel(x, y, Color.BLACK)
        requireNotNull(ed.addReferenceLayer(ref))
        val ink = ed.layers.last()
        val src = requireNotNull(ed.fillSource(allLayers = true))
        val region = FloodFill.region(src, 100, 100, 5, 5, tolerance = 20, gapClose = 0)
        ed.applyFill(ink.props.id, region, Color.BLUE, 1f)
        assertEquals(Color.BLUE, ink.bitmap.getPixel(5, 5))
        assertEquals(0, Color.alpha(ink.bitmap.getPixel(50, 50)))
    }

    @Test
    fun `filling a locked layer is refused`() {
        val ed = boxed()
        val id = ed.layers.single().props.id
        ed.updateProps(id, recordUndo = false) { it.copy(locked = true) }
        val region = FloodFill.region(requireNotNull(ed.fillSource(false)), 100, 100, 50, 50, 10, 0)
        assertEquals("Layer is locked", ed.applyFill(id, region, Color.RED, 1f))
    }
}
