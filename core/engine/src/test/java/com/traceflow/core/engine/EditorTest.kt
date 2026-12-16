package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.isRedish
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorTest {
    private fun blank(): Editor = Editor(120, 80, "Test").apply { addRasterLayer() }

    @Test
    fun `stroke then undo then redo restores exact pixels`() {
        val ed = blank()
        val layer = ed.layers.single().bitmap
        val empty = pixels(layer)
        stroke(ed, 10f, 10f, 110f, 70f)
        val drawn = pixels(layer)
        assertFalse(drawn.contentEquals(empty))
        assertTrue(countMatching(layer) { isBlueish(it) } > 50)

        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(layer))
        assertTrue(ed.redo())
        assertArrayEquals(drawn, pixels(layer))
    }

    @Test
    fun `undo of the second stroke keeps the first`() {
        val ed = blank()
        val layer = ed.layers.single().bitmap
        stroke(ed, 10f, 10f, 110f, 10f)
        val afterFirst = pixels(layer)
        stroke(ed, 10f, 60f, 110f, 60f, color = Color.RED)
        ed.undo()
        assertArrayEquals(afterFirst, pixels(layer))
    }

    @Test
    fun `eraser removes pixels and undo brings them back`() {
        val ed = blank()
        val layer = ed.layers.single().bitmap
        stroke(ed, 10f, 40f, 110f, 40f, size = 10f)
        val drawn = pixels(layer)
        stroke(ed, 10f, 40f, 110f, 40f, size = 30f, kind = com.traceflow.core.domain.model.BrushKind.ERASER)
        assertTrue(countMatching(layer) { isBlueish(it) } < 5)
        ed.undo()
        assertArrayEquals(drawn, pixels(layer))
    }

    @Test
    fun `merge down combines pixels and is undoable`() {
        val ed = blank()
        val lower = ed.layers.single()
        stroke(ed, 10f, 20f, 110f, 20f)
        val upper = requireNotNull(ed.addRasterLayer())
        stroke(ed, 10f, 60f, 110f, 60f, color = Color.RED)
        val lowerBefore = pixels(lower.bitmap)

        assertEquals(null, ed.mergeDown(upper.props.id))
        assertEquals(1, ed.layers.size)
        assertEquals(lower.props.id, ed.activeLayerId)
        assertTrue(countMatching(lower.bitmap) { isRedish(it) } > 50)

        ed.undo()
        assertEquals(2, ed.layers.size)
        assertArrayEquals(lowerBefore, pixels(lower.bitmap))
        assertEquals(upper.props.id, ed.activeLayerId)

        ed.redo()
        assertEquals(1, ed.layers.size)
        assertTrue(countMatching(lower.bitmap) { isRedish(it) } > 50)
    }

    @Test
    fun `merge down into a locked layer is refused`() {
        val ed = blank()
        val lower = ed.layers.single()
        val upper = requireNotNull(ed.addRasterLayer())
        ed.updateProps(lower.props.id, recordUndo = false) { it.copy(locked = true) }
        assertEquals("The layer below is locked", ed.mergeDown(upper.props.id))
        assertEquals(2, ed.layers.size)
    }

    @Test
    fun `delete is undoable and keeps the layer's pixels`() {
        val ed = blank()
        stroke(ed, 10f, 10f, 110f, 70f)
        val layer = ed.layers.single()
        val drawn = pixels(layer.bitmap)
        assertTrue(ed.removeLayer(layer.props.id))
        assertTrue(ed.layers.isEmpty())
        ed.undo()
        assertEquals(layer.props.id, ed.layers.single().props.id)
        assertEquals(layer.props.id, ed.activeLayerId)
        assertArrayEquals(drawn, pixels(ed.layers.single().bitmap))
        ed.redo()
        assertTrue(ed.layers.isEmpty())
    }

    @Test
    fun `clear is undoable`() {
        val ed = blank()
        stroke(ed, 10f, 10f, 110f, 70f)
        val layer = ed.layers.single()
        val drawn = pixels(layer.bitmap)
        assertEquals(null, ed.clearLayer(layer.props.id))
        assertEquals(0, countMatching(layer.bitmap) { Color.alpha(it) != 0 })
        ed.undo()
        assertArrayEquals(drawn, pixels(layer.bitmap))
    }

    @Test
    fun `move and duplicate are undoable`() {
        val ed = blank()
        val a = ed.layers.single()
        val b = requireNotNull(ed.addRasterLayer())
        ed.moveLayer(b.props.id, -1)
        assertEquals(listOf(b.props.id, a.props.id), ed.layers.map { it.props.id })
        ed.undo()
        assertEquals(listOf(a.props.id, b.props.id), ed.layers.map { it.props.id })

        val copy = requireNotNull(ed.duplicateLayer(a.props.id))
        assertEquals(3, ed.layers.size)
        assertEquals("${a.props.name} copy", copy.props.name)
        ed.undo()
        assertEquals(2, ed.layers.size)
    }

    @Test
    fun `opacity change records a single undo step`() {
        val ed = blank()
        val id = ed.layers.single().props.id
        val before = ed.layers.single().props
        // A slider drag: live updates, then one recorded change.
        ed.updateProps(id, recordUndo = false) { it.copy(opacity = 0.8f) }
        ed.updateProps(id, recordUndo = false) { it.copy(opacity = 0.5f) }
        ed.updateProps(id, recordUndo = true, before = before) { it.copy(opacity = 0.4f) }
        assertEquals(0.4f, ed.layers.single().props.opacity, 0f)
        ed.undo()
        assertEquals(1f, ed.layers.single().props.opacity, 0f)
    }

    @Test
    fun `hidden layers block drawing`() {
        val ed = blank()
        val id = ed.layers.single().props.id
        ed.updateProps(id, recordUndo = false) { it.copy(visible = false) }
        assertEquals("Layer is hidden", stroke(ed, 1f, 1f, 50f, 50f))
    }

    @Test
    fun `layer limit follows the device budget`() {
        val ed = Editor(40, 40, "Small", maxLayers = 3)
        repeat(3) { requireNotNull(ed.addRasterLayer()) }
        assertEquals(null, ed.addRasterLayer())
        assertEquals(null, ed.duplicateLayer(ed.layers.first().props.id))
        ed.removeLayer(ed.layers.last().props.id)
        // A reference needs two slots (itself + the ink layer above): only one is free.
        assertEquals(null, ed.addReferenceLayer(TestPixels.solid(4, 4, Color.RED)))
    }

    @Test
    fun `undo history stays inside its byte budget`() {
        val layerBytes = 100L * 100 * 4
        val ed = Editor(100, 100, "Budget", undoBudgetBytes = layerBytes * 4)
        ed.addRasterLayer()
        repeat(12) { i -> stroke(ed, 0f, i * 8f, 100f, 100f - i * 8f, size = 120f) }
        assertTrue("history ${ed.historyBytes} > budget", ed.historyBytes <= layerBytes * 4)
        assertTrue(ed.canUndo)
    }
}
