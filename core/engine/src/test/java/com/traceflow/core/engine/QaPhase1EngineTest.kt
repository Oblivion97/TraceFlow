package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.LayerType
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.countMatching
import com.traceflow.core.engine.TestPixels.isBlueish
import com.traceflow.core.engine.TestPixels.isRedish
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * QA (tester) edge cases for Phase 1 engine tasks: P1-01, P1-03, P1-05, P1-06.
 * Written independently of the engineer's tests; see docs/qa/P1-0x.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaPhase1EngineTest {
    private fun traced(
        w: Int = 200,
        h: Int = 100,
    ): Editor = Editor(w, h, "QA").apply { requireNotNull(addReferenceLayer(solid(400, 200, Color.RED))) }

    private fun refOf(ed: Editor) = ed.layers.first { it.props.type == LayerType.REFERENCE }

    // ------------------------------------------------------------ P1-01

    @Test
    fun `P1-01 undo redo undo again restores exact pixels each time`() {
        val ed = Editor(120, 80, "QA").apply { addRasterLayer() }
        val bmp = ed.layers.single().bitmap
        val empty = pixels(bmp)
        stroke(ed, 5f, 5f, 115f, 75f)
        val drawn = pixels(bmp)
        repeat(3) {
            assertTrue(ed.undo())
            assertArrayEquals(empty, pixels(bmp))
            assertTrue(ed.redo())
            assertArrayEquals(drawn, pixels(bmp))
        }
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(bmp))
    }

    @Test
    fun `P1-01 an empty document refuses to draw and exports plain white`() {
        val ed = Editor(50, 40, "Empty")
        assertEquals("Add a layer first", stroke(ed, 1f, 1f, 40f, 30f))
        assertFalse(ed.undo())
        assertFalse(ed.redo())
        val out = ed.flatten()
        assertEquals(50 * 40, countMatching(out) { it == Color.WHITE })
    }

    @Test
    fun `P1-01 the editor stops at MAX_LAYERS`() {
        val ed = Editor(20, 20, "Max")
        repeat(Editor.MAX_LAYERS) { assertNotNull("layer ${it + 1}", ed.addRasterLayer()) }
        assertNull(ed.addRasterLayer())
        assertNull(ed.duplicateLayer(ed.layers.first().props.id))
        assertNull(ed.addReferenceLayer(solid(4, 4, Color.RED)))
        assertEquals(Editor.MAX_LAYERS, ed.layers.size)
    }

    @Test
    fun `P1-01 a hidden or locked ink layer refuses strokes and leaves pixels alone`() {
        val ed = traced()
        val ink = ed.layers.last()
        ed.updateProps(ink.props.id, recordUndo = true) { it.copy(locked = true) }
        assertEquals("Layer is locked", stroke(ed, 10f, 10f, 190f, 90f))
        ed.updateProps(ink.props.id, recordUndo = true) { it.copy(locked = false, visible = false) }
        assertEquals("Layer is hidden", stroke(ed, 10f, 10f, 190f, 90f))
        assertEquals(0, countMatching(ink.bitmap) { Color.alpha(it) != 0 })
    }

    @Test
    fun `P1-01 reference stays out of export after being moved to the top`() {
        val ed = traced()
        stroke(ed, 10f, 50f, 190f, 50f)
        val refId = refOf(ed).props.id
        ed.moveLayer(refId, +1)
        assertEquals(refId, ed.layers.last().props.id)
        val out = ed.flatten()
        assertEquals(0, countMatching(out) { isRedish(it) })
        assertTrue(countMatching(out) { isBlueish(it) } > 50)
    }

    @Test
    fun `P1-01 a duplicated reference is still a locked, dimmed, excluded reference`() {
        val ed = traced()
        val copy = requireNotNull(ed.duplicateLayer(refOf(ed).props.id))
        assertEquals(LayerType.REFERENCE, copy.props.type)
        assertTrue(copy.props.locked)
        assertTrue(copy.props.excludeFromExport)
        assertEquals(0.35f, copy.props.opacity, 0f)
        assertEquals(0, countMatching(ed.flatten()) { isRedish(it) })
    }

    @Test
    fun `P1-01 deleting the reference and undoing keeps it locked, dimmed and excluded`() {
        val ed = traced()
        val ref = refOf(ed)
        val propsBefore = ref.props
        val pixelsBefore = pixels(ref.bitmap)
        assertTrue(ed.removeLayer(ref.props.id))
        assertTrue(ed.undo())
        val back = refOf(ed)
        assertEquals(0, ed.layers.indexOf(back))
        assertEquals(propsBefore, back.props)
        assertArrayEquals(pixelsBefore, pixels(back.bitmap))
        assertEquals(0, countMatching(ed.flatten()) { isRedish(it) })
    }

    @Test
    fun `P1-01 undoing a reference import then redoing brings both layers back with ink selected`() {
        val ed = Editor(200, 100, "QA")
        ed.addRasterLayer()
        ed.addReferenceLayer(solid(10, 10, Color.RED))
        val ids = ed.layers.map { it.props.id }
        val ink = ed.activeLayerId
        ed.undo()
        ed.redo()
        assertEquals(ids, ed.layers.map { it.props.id })
        assertEquals(ink, ed.activeLayerId)
        assertEquals(LayerType.REFERENCE, ed.layers.first().props.type)
    }

    @Test
    fun `P1-01 merge down and delete survive undo redo undo cycles exactly`() {
        val ed = Editor(80, 60, "QA")
        val lower = requireNotNull(ed.addRasterLayer())
        stroke(ed, 5f, 5f, 75f, 55f, color = Color.GREEN)
        val upper = requireNotNull(ed.addRasterLayer())
        stroke(ed, 5f, 55f, 75f, 5f)
        val lowerPx = pixels(lower.bitmap)
        val upperPx = pixels(upper.bitmap)
        ed.mergeDown(upper.props.id)
        val merged = pixels(lower.bitmap)
        repeat(2) {
            ed.undo()
            assertEquals(2, ed.layers.size)
            assertArrayEquals(lowerPx, pixels(lower.bitmap))
            assertArrayEquals(upperPx, pixels(upper.bitmap))
            ed.redo()
            assertEquals(1, ed.layers.size)
            assertArrayEquals(merged, pixels(lower.bitmap))
        }
        ed.removeLayer(lower.props.id)
        assertTrue(ed.layers.isEmpty())
        assertNull(ed.activeLayerId)
        ed.undo()
        assertEquals(lower.props.id, ed.activeLayerId)
        assertArrayEquals(merged, pixels(lower.bitmap))
    }

    @Test
    fun `P1-01 zero pressure, tiny and huge brushes commit and undo cleanly`() {
        for (size in listOf(1f, 400f)) {
            for (pressure in listOf(0f, 1f)) {
                val ed = Editor(64, 64, "QA").apply { addRasterLayer() }
                val bmp = ed.layers.single().bitmap
                val empty = pixels(bmp)
                val brush = BrushSettings(kind = BrushKind.PEN, size = size, stabilizer = 0)
                assertNull(ed.beginStroke(StrokePoint(-10f, 30f, pressure), brush))
                ed.addPoint(StrokePoint(30f, 30f, pressure))
                ed.addPoint(StrokePoint(80f, 30f, pressure))
                ed.endStroke(StrokePoint(80f, 30f, pressure))
                if (ed.canUndo) {
                    ed.undo()
                    assertArrayEquals("size $size pressure $pressure", empty, pixels(bmp))
                }
            }
        }
    }

    @Test
    fun `P1-01 a stroke entirely off the canvas records nothing`() {
        val ed = Editor(64, 64, "QA").apply { addRasterLayer() }
        val stepsBefore = ed.canUndo
        stroke(ed, -500f, -500f, -400f, -450f)
        // The add-layer step is the only one; undoing it removes the layer.
        assertEquals(stepsBefore, ed.canUndo)
        ed.undo()
        assertTrue(ed.layers.isEmpty())
    }

    @Ignore("QA observation (minor): reference counter is not restored on reopen, see docs/qa/P1-01.md")
    @Test
    fun `P1-01 a reopened document does not reuse an existing reference name`() {
        val ref =
            Layer(
                LayerProps("r", "Reference 1", type = LayerType.REFERENCE, opacity = 0.35f, locked = true),
                Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888),
            )
        val ink = Layer(LayerProps("i", "Layer 1"), Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888))
        val ed = Editor.restore(40, 40, "Reopened", listOf(ref, ink), "i")
        val added = requireNotNull(ed.addReferenceLayer(solid(10, 10, Color.RED)))
        assertNotEquals("Reference 1", added.props.name)
        assertEquals("Layer 2", ed.layers.last().props.name)
    }

    // ------------------------------------------------------------ P1-03

    @Test
    fun `P1-03 undoing paint on an unlocked reference brings back its original`() {
        val ed = traced()
        val ref = refOf(ed)
        val original = requireNotNull(ref.source)
        val transformBefore = ref.props.transform
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        ed.setActive(ref.props.id)
        assertNull(stroke(ed, 10f, 10f, 190f, 90f))
        assertTrue(ed.undo())
        // Undo must be complete: the full-quality original and its placement come back.
        assertTrue("original dropped by the stroke is not restored by undo", ref.source === original)
        assertEquals(transformBefore, ref.props.transform)
    }

    @Test
    fun `P1-03 undoing clear on an unlocked reference brings back its original`() {
        val ed = traced()
        val ref = refOf(ed)
        val original = requireNotNull(ref.source)
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        assertNull(ed.clearLayer(ref.props.id))
        assertTrue(ed.undo())
        assertTrue("original dropped by Clear is not restored by undo", ref.source === original)
    }

    @Test
    fun `P1-03 retest undo redo undo of paint on a reference keeps original and pixels in step`() {
        val ed = traced()
        val ref = refOf(ed)
        val original = requireNotNull(ref.source)
        val t0 = ref.props.transform
        val clean = pixels(ref.bitmap)
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        ed.setActive(ref.props.id)
        assertNull(stroke(ed, 10f, 10f, 190f, 90f))
        val painted = pixels(ref.bitmap)
        repeat(2) {
            assertTrue(ed.undo())
            assertTrue(ref.source === original)
            assertEquals(t0, ref.props.transform)
            assertArrayEquals(clean, pixels(ref.bitmap))
            assertTrue(ed.redo())
            assertNull("redo must detach again so the paint can't be re-rendered away", ref.source)
            assertNull(ref.props.transform)
            assertArrayEquals(painted, pixels(ref.bitmap))
        }
        // After a final undo the next transform re-renders from the full original.
        assertTrue(ed.undo())
        assertNull(ed.beginTransform(ref.props.id))
        assertTrue(ed.transformSession?.source === original)
        ed.cancelTransform()
    }

    @Test
    fun `P1-03 retest undoing a merge onto an unlocked reference restores its original`() {
        val ed = traced()
        val ref = refOf(ed)
        val original = requireNotNull(ref.source)
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        stroke(ed, 10f, 50f, 190f, 50f)
        assertNull(ed.mergeDown(ed.layers.last().props.id))
        assertNull(ref.source)
        assertTrue(ed.undo())
        assertTrue(ref.source === original)
        assertEquals(2, ed.layers.size)
    }

    @Test
    fun `P1-06 retest a detached original is counted in history bytes`() {
        val ed = traced()
        val ref = refOf(ed)
        val srcBytes = requireNotNull(ref.source).allocationByteCount.toLong()
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        ed.setActive(ref.props.id)
        val before = ed.historyBytes
        stroke(ed, 10f, 10f, 20f, 20f)
        val grew = ed.historyBytes - before
        assertTrue("history grew $grew < original $srcBytes", grew >= srcBytes)
    }

    @Test
    fun `P1-03 moving a reference fully off canvas and back loses nothing`() {
        val ed = traced()
        val ref = refOf(ed)
        val first = pixels(ref.bitmap)
        val t0 = requireNotNull(ref.props.transform)
        assertNull(ed.beginTransform(ref.props.id))
        ed.setTransform(t0.translated(5000f, 0f))
        assertTrue(ed.commitTransform())
        assertEquals(0, countMatching(ref.bitmap) { Color.alpha(it) != 0 })
        assertNull(ed.beginTransform(ref.props.id))
        ed.setTransform(t0)
        assertTrue(ed.commitTransform())
        assertArrayEquals(first, pixels(ref.bitmap))
    }

    @Test
    fun `P1-03 export during an open transform ignores the preview and still skips the reference`() {
        val ed = traced()
        stroke(ed, 10f, 50f, 190f, 50f)
        val ref = refOf(ed)
        assertNull(ed.beginTransform(ref.props.id))
        ed.setTransform(requireNotNull(ref.props.transform).scaledAbout(0.5f, 100f, 50f))
        val out = ed.flatten()
        assertEquals(0, countMatching(out) { isRedish(it) })
        assertFalse("undo must wait for the transform", ed.undo())
        ed.cancelTransform()
        assertTrue(ed.canUndo)
    }

    @Test
    fun `P1-03 transforming a raster layer is one undo step and redo matches`() {
        val ed = Editor(100, 100, "QA").apply { addRasterLayer() }
        stroke(ed, 10f, 10f, 40f, 40f)
        val layer = ed.layers.single()
        val before = pixels(layer.bitmap)
        assertNull(ed.beginTransform(layer.props.id))
        ed.flipTransform(horizontal = true)
        assertTrue(ed.commitTransform())
        val after = pixels(layer.bitmap)
        assertFalse(after.contentEquals(before))
        ed.undo()
        assertArrayEquals(before, pixels(layer.bitmap))
        ed.redo()
        assertArrayEquals(after, pixels(layer.bitmap))
        ed.undo()
        assertArrayEquals(before, pixels(layer.bitmap))
    }

    @Test
    fun `P1-03 a hidden layer cannot be transformed`() {
        val ed = traced()
        val ref = refOf(ed)
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(visible = false) }
        assertEquals("Layer is hidden", ed.beginTransform(ref.props.id))
    }

    // ------------------------------------------------------------ P1-05

    @Test
    fun `P1-05 pixel version moves on transform commit, its undo and redo`() {
        val ed = traced()
        val ref = refOf(ed)
        var v = ref.pixelVersion

        fun bumped() = (ref.pixelVersion != v).also { v = ref.pixelVersion }
        ed.beginTransform(ref.props.id)
        ed.flipTransform(horizontal = false)
        ed.commitTransform()
        assertTrue("commit", bumped())
        ed.undo()
        assertTrue("undo", bumped())
        ed.redo()
        assertTrue("redo", bumped())
        ed.beginTransform(ref.props.id)
        ed.flipTransform(horizontal = true)
        ed.cancelTransform()
        assertFalse("cancel must not bump", bumped())
    }

    @Test
    fun `P1-05 pixel version of the lower layer moves when a merge is undone`() {
        val ed = Editor(60, 60, "QA")
        val lower = requireNotNull(ed.addRasterLayer())
        val upper = requireNotNull(ed.addRasterLayer())
        stroke(ed, 5f, 5f, 55f, 55f)
        ed.mergeDown(upper.props.id)
        val v = lower.pixelVersion
        ed.undo()
        assertNotEquals(v, lower.pixelVersion)
    }

    @Test
    fun `P1-05 thumbnails of extreme canvas shapes are never empty`() {
        for ((w, h) in listOf(1 to 1, 1 to 3000, 3000 to 1, 37 to 5)) {
            val ed = Editor(w, h, "QA").apply { addRasterLayer() }
            val t = requireNotNull(ed.layerThumbnail(ed.layers.single().props.id, 128))
            assertTrue("$w x $h -> ${t.width} x ${t.height}", t.width in 1..128 && t.height in 1..128)
        }
    }

    @Test
    fun `P1-05 a reference thumbnail shows the photo without the 35 percent dimming`() {
        val ed = traced()
        val t = requireNotNull(ed.layerThumbnail(refOf(ed).props.id, 64))
        assertEquals(t.width * t.height, countMatching(t) { Color.red(it) > 240 && Color.alpha(it) == 255 })
    }

    // ------------------------------------------------------------ P1-06

    @Test
    fun `P1-06 a deleted reference's original is counted while undo keeps it alive`() {
        val lb = 100L * 100 * 4
        val ed = Editor(100, 100, "QA", maxLayers = 8)
        ed.addRasterLayer()
        // 200x200 original = 4 canvas-sized slots.
        val ref = requireNotNull(ed.addReferenceLayer(solid(200, 200, Color.RED)))
        assertEquals(1 + 1 + 4 + 1, ed.slotsUsed)
        ed.removeLayer(ref.props.id)
        // The deleted layer (pixels + original) is still alive in the undo history, so memory held by
        // layers plus history must still cover all of it; otherwise new layers can be added on top.
        val heldSlots = ed.slotsUsed + ed.historyBytes / lb
        assertTrue("held $heldSlots slots, really alive ${ed.slotsUsed + 1 + 4}", heldSlots >= ed.slotsUsed + 1 + 4)
    }

    @Test
    fun `P1-06 filling every allowed layer keeps history inside its budget`() {
        val lb = 60L * 60 * 4
        val budget = lb * 3
        val ed = Editor(60, 60, "QA", maxLayers = 6, undoBudgetBytes = budget)
        while (ed.addRasterLayer() != null) {
            stroke(ed, 0f, 0f, 60f, 60f, size = 200f)
        }
        assertEquals(6, ed.layers.size)
        val top = ed.layers.last().props.id
        ed.beginTransform(top)
        ed.flipTransform(horizontal = true)
        ed.commitTransform()
        ed.mergeDown(ed.layers.last().props.id)
        // The newest step may exceed the budget on its own; nothing older may stay.
        assertTrue("history ${ed.historyBytes} > ${budget + 3 * lb}", ed.historyBytes <= budget + 3 * lb)
        assertTrue(ed.canUndo)
    }
}
