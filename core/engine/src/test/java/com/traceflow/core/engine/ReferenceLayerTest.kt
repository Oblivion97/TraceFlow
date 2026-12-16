package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.domain.model.LayerType
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.isRedish
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The non-negotiable workflow: a photo on its own locked, dimmed, non-exported layer with an ink
 * layer above it. Every change touching layers, rendering, save/load or export must keep this green.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReferenceLayerTest {
    private fun traced(): Editor =
        Editor(200, 100, "Trace").apply {
            assertNotNull(addReferenceLayer(solid(400, 200, Color.RED)))
        }

    @Test
    fun `reference import puts the image at the bottom, locked, 35 percent, excluded`() {
        val ed = traced()
        val ref = ed.layers.first().props
        assertEquals(LayerType.REFERENCE, ref.type)
        assertTrue(ref.locked)
        assertEquals(Editor.DEFAULT_REFERENCE_OPACITY, ref.opacity, 0f)
        assertEquals(0.35f, ref.opacity, 0f)
        assertTrue(ref.excludeFromExport)
        assertEquals("Reference 1", ref.name)
    }

    @Test
    fun `an ink layer is added above the reference and selected`() {
        val ed = traced()
        assertEquals(2, ed.layers.size)
        val ink = ed.layers.last().props
        assertEquals(LayerType.RASTER, ink.type)
        assertEquals(ink.id, ed.activeLayerId)
        assertTrue(!ink.locked && ink.visible)
    }

    @Test
    fun `reference pixels hold the fitted image`() {
        val ed = traced()
        // 400x200 fits a 200x100 canvas exactly, so the whole layer is red.
        val ref = ed.layers.first().bitmap
        assertEquals(ref.width * ref.height, countMatching(ref) { isRedish(it) })
    }

    @Test
    fun `flatten output has no reference pixels`() {
        val ed = traced()
        stroke(ed, 20f, 50f, 180f, 50f)
        val out = ed.flatten()
        assertEquals(0, countMatching(out) { isRedish(it) })
        assertTrue("the ink stroke must be exported", countMatching(out) { isBlueish(it) } > 50)
    }

    @Test
    fun `transparent export also skips the reference`() {
        val ed = traced()
        val out = ed.flatten(background = null)
        assertEquals(0, countMatching(out) { Color.alpha(it) != 0 })
    }

    @Test
    fun `including the reference in export brings it back`() {
        val ed = traced()
        val refId = ed.layers.first().props.id
        ed.updateProps(refId, recordUndo = true) { it.copy(excludeFromExport = false) }
        val out = ed.flatten()
        assertTrue(countMatching(out) { isRedish(it) } > 0)
    }

    @Test
    fun `drawing on the reference is blocked because it is locked`() {
        val ed = traced()
        ed.setActive(ed.layers.first().props.id)
        assertEquals("Layer is locked", stroke(ed, 10f, 10f, 50f, 50f))
    }

    @Test
    fun `strokes never land on the reference`() {
        val ed = traced()
        val before = TestPixels.pixels(ed.layers.first().bitmap)
        stroke(ed, 10f, 10f, 190f, 90f)
        assertTrue(before.contentEquals(TestPixels.pixels(ed.layers.first().bitmap)))
    }

    @Test
    fun `undoing a reference import removes both layers in one step`() {
        val ed = Editor(200, 100, "D")
        ed.addRasterLayer()
        val first = ed.activeLayerId
        ed.addReferenceLayer(solid(10, 10, Color.RED))
        assertEquals(3, ed.layers.size)
        ed.undo()
        assertEquals(1, ed.layers.size)
        assertEquals(first, ed.activeLayerId)
    }
}
