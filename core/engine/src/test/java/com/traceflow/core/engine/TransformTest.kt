package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.traceflow.core.domain.model.LayerTransform
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.isRedish
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** P1-03: move/scale/rotate/flip reference and raster layers, undoable, saved, full quality. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransformTest {
    /** Left half red, right half blue: makes moves and flips visible in pixels. */
    private fun twoTone(
        w: Int,
        h: Int,
    ): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawRect(0f, 0f, w / 2f, h.toFloat(), Paint().apply { color = Color.RED })
        c.drawRect(w / 2f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.BLUE })
        return b
    }

    private fun traced(): Editor = Editor(200, 100, "T").apply { requireNotNull(addReferenceLayer(twoTone(200, 100))) }

    private fun pixelAt(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = b.getPixel(x, y)

    @Test
    fun `a new reference keeps its original and a fitted transform`() {
        val ed = traced()
        val ref = ed.layers.first()
        assertNotNull(ref.source)
        assertEquals(LayerTransform.fitCenter(200, 100, 200, 100), ref.props.transform)
    }

    @Test
    fun `locked reference can be transformed but a locked raster layer cannot`() {
        val ed = traced()
        assertNull(ed.beginTransform(ed.layers.first().props.id))
        ed.cancelTransform()
        val ink = ed.layers.last()
        ed.updateProps(ink.props.id, recordUndo = false) { it.copy(locked = true) }
        assertEquals("Layer is locked", ed.beginTransform(ink.props.id))
    }

    @Test
    fun `moving a reference re-renders it and is one undo step`() {
        val ed = traced()
        val ref = ed.layers.first()
        val original = pixels(ref.bitmap)
        assertTrue(isRedish(pixelAt(ref.bitmap, 10, 50)))

        ed.beginTransform(ref.props.id)
        ed.setTransform(requireNotNull(ed.transformSession).current.translated(100f, 0f))
        assertTrue(ed.commitTransform())

        // The red half now covers the right side; the left side is empty.
        assertTrue(isRedish(pixelAt(ref.bitmap, 150, 50)))
        assertEquals(0, Color.alpha(pixelAt(ref.bitmap, 10, 50)))
        assertEquals(100f, requireNotNull(ref.props.transform).centerX - 100f, 0.01f)

        ed.undo()
        assertArrayEquals(original, pixels(ref.bitmap))
        ed.redo()
        assertTrue(isRedish(pixelAt(ref.bitmap, 150, 50)))
    }

    @Test
    fun `shrinking then restoring a reference keeps full quality`() {
        val ed = traced()
        val ref = ed.layers.first()
        val original = pixels(ref.bitmap)
        val fitted = requireNotNull(ref.props.transform)

        ed.beginTransform(ref.props.id)
        ed.setTransform(fitted.scaledAbout(0.05f, 100f, 50f))
        ed.commitTransform()
        ed.beginTransform(ref.props.id)
        ed.setTransform(fitted)
        ed.commitTransform()

        // Re-rendered from the original, not from the 5% copy: pixel-identical to the first render.
        assertArrayEquals(original, pixels(ref.bitmap))
    }

    @Test
    fun `horizontal flip swaps the halves`() {
        val ed = traced()
        val ref = ed.layers.first()
        ed.beginTransform(ref.props.id)
        ed.flipTransform(horizontal = true)
        ed.commitTransform()
        assertTrue(isBlueish(pixelAt(ref.bitmap, 10, 50)))
        assertTrue(isRedish(pixelAt(ref.bitmap, 190, 50)))
    }

    @Test
    fun `reset puts a reference back to its fitted placement`() {
        val ed = traced()
        val ref = ed.layers.first()
        ed.beginTransform(ref.props.id)
        ed.setTransform(requireNotNull(ed.transformSession).current.rotatedAbout(45f, 100f, 50f))
        ed.resetTransform()
        assertFalse("reset to the start changes nothing", ed.commitTransform())
    }

    @Test
    fun `cancel leaves pixels and history alone`() {
        val ed = traced()
        val ref = ed.layers.first()
        val before = pixels(ref.bitmap)
        val undoable = ed.canUndo
        ed.beginTransform(ref.props.id)
        ed.setTransform(requireNotNull(ed.transformSession).current.translated(50f, 0f))
        ed.cancelTransform()
        assertArrayEquals(before, pixels(ref.bitmap))
        assertEquals(undoable, ed.canUndo)
        assertNull(ed.transformSession)
    }

    @Test
    fun `transforming a raster layer bakes the pixels and undo restores them exactly`() {
        val ed = Editor(200, 100, "T")
        val ink = requireNotNull(ed.addRasterLayer())
        stroke(ed, 10f, 20f, 90f, 20f, size = 8f)
        val drawn = pixels(ink.bitmap)

        assertNull(ed.beginTransform(ink.props.id))
        ed.setTransform(LayerTransform.identity(200, 100).translated(0f, 50f))
        assertTrue(ed.commitTransform())
        assertTrue(countMatching(ink.bitmap) { isBlueish(it) } > 50)
        assertEquals(0, Color.alpha(ink.bitmap.getPixel(50, 20)))
        assertTrue(isBlueish(ink.bitmap.getPixel(50, 70)))
        assertNull("raster layers don't keep a transform", ink.props.transform)

        ed.undo()
        assertArrayEquals(drawn, pixels(ink.bitmap))
    }

    @Test
    fun `drawing is blocked while a transform is open`() {
        val ed = traced()
        ed.beginTransform(ed.layers.first().props.id)
        assertEquals("Finish the transform first", stroke(ed, 1f, 1f, 50f, 50f))
        assertFalse(ed.undo())
    }

    @Test
    fun `painting into an unlocked reference drops its original so the paint is never lost`() {
        val ed = traced()
        val ref = ed.layers.first()
        ed.updateProps(ref.props.id, recordUndo = false) { it.copy(locked = false) }
        ed.setActive(ref.props.id)
        stroke(ed, 10f, 90f, 190f, 90f, color = Color.GREEN)
        assertNull(ref.source)
        assertNull(ref.props.transform)
        // A later transform adopts the painted pixels as the new original.
        assertNull(ed.beginTransform(ref.props.id))
        assertNotNull(ref.source)
        ed.cancelTransform()
    }

    @Test
    fun `references from the original count against the layer budget`() {
        val ed = Editor(100, 100, "T", maxLayers = 3)
        // The reference (1) + its original (1) + ink (1) fill all three slots.
        assertNotNull(ed.addReferenceLayer(solid(100, 100, Color.RED)))
        assertEquals(3, ed.slotsUsed)
        assertTrue(ed.isFull)
    }
}
