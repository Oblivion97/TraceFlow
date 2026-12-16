package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** P1-05: thumbnails redraw only when a layer's pixels actually change. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerThumbnailTest {
    @Test
    fun `pixel version changes on stroke, undo, redo, clear and merge`() {
        val ed = Editor(200, 100, "T")
        val a = requireNotNull(ed.addRasterLayer())
        var v = a.pixelVersion

        fun bumped(): Boolean = (a.pixelVersion != v).also { v = a.pixelVersion }

        stroke(ed, 10f, 10f, 190f, 90f)
        assertTrue("stroke", bumped())
        ed.undo()
        assertTrue("undo", bumped())
        ed.redo()
        assertTrue("redo", bumped())
        ed.clearLayer(a.props.id)
        assertTrue("clear", bumped())
        val b = requireNotNull(ed.addRasterLayer())
        stroke(ed, 10f, 50f, 190f, 50f)
        v = a.pixelVersion
        ed.mergeDown(b.props.id)
        assertTrue("merge", bumped())
    }

    @Test
    fun `property changes do not touch the pixel version`() {
        val ed = Editor(50, 50, "T")
        val a = requireNotNull(ed.addRasterLayer())
        val v = a.pixelVersion
        ed.updateProps(a.props.id, recordUndo = true) { it.copy(opacity = 0.3f, name = "X") }
        ed.setActive(a.props.id)
        assertEquals(v, a.pixelVersion)
    }

    @Test
    fun `strokes on one layer leave the other's version alone`() {
        val ed = Editor(50, 50, "T")
        val a = requireNotNull(ed.addRasterLayer())
        requireNotNull(ed.addRasterLayer())
        val v = a.pixelVersion
        stroke(ed, 5f, 5f, 45f, 45f)
        assertEquals(v, a.pixelVersion)
    }

    @Test
    fun `thumbnail keeps the canvas shape and shows the layer's pixels`() {
        val ed = Editor(400, 200, "T")
        val a = requireNotNull(ed.addRasterLayer())
        stroke(ed, 0f, 100f, 400f, 100f, size = 40f)
        val thumb = requireNotNull(ed.layerThumbnail(a.props.id, 64))
        assertEquals(64, thumb.width)
        assertEquals(32, thumb.height)
        assertTrue(countMatching(thumb) { isBlueish(it) } > 20)
        assertTrue("outside the stroke stays transparent", countMatching(thumb) { Color.alpha(it) == 0 } > 500)
    }

    @Test
    fun `thumbnail of an unknown layer is null`() {
        assertNull(Editor(10, 10, "T").layerThumbnail("nope", 32))
    }

    @Test
    fun `a duplicate starts with its own version`() {
        val ed = Editor(50, 50, "T")
        val a = requireNotNull(ed.addRasterLayer())
        stroke(ed, 5f, 5f, 45f, 45f)
        val copy = requireNotNull(ed.duplicateLayer(a.props.id))
        assertNotEquals(a.props.id, copy.props.id)
        assertTrue(countMatching(requireNotNull(ed.layerThumbnail(copy.props.id, 50))) { isBlueish(it) } > 10)
    }
}
