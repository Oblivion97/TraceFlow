package com.traceflow.core.engine

import android.graphics.Color
import com.traceflow.core.domain.FloodFill
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.countMatching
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
import kotlin.math.cos
import kotlin.math.sin

/** QA (tester) edge cases for Phase 2 engine behaviour. See docs/qa/P2-0x.md. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaPhase2EngineTest {
    private val pen = BrushSettings(size = 4f, color = Color.BLUE, stabilizer = 0)

    private fun loop(
        ed: Editor,
        brush: BrushSettings = pen,
    ) {
        val pts =
            (0..60).map {
                val t = 2 * Math.PI * 0.97 * it / 60
                StrokePoint(100f + 60f * cos(t).toFloat(), 100f + 60f * sin(t).toFloat(), 1f)
            }
        assertNull(ed.beginStroke(pts.first(), brush))
        pts.drop(1).forEach(ed::addPoint)
    }

    // ------------------------------------------------------------ P2-01

    @Test
    fun `P2-01 on-top detection ignores hidden layers above and counts a visible reference above`() {
        val ed = Editor(100, 100, "QA")
        val low = requireNotNull(ed.addRasterLayer())
        val high = requireNotNull(ed.addRasterLayer())
        ed.setActive(low.props.id)
        ed.beginStroke(StrokePoint(10f, 10f, 1f), pen)
        assertFalse(ed.liveStrokeOnTop)
        ed.cancelStroke()
        ed.updateProps(high.props.id, recordUndo = false) { it.copy(visible = false) }
        ed.beginStroke(StrokePoint(10f, 10f, 1f), pen)
        assertTrue(ed.liveStrokeOnTop)
        ed.cancelStroke()
        assertNull(ed.livePreview(emptyList()))
        assertNull(ed.liveInfo)

        // A reference moved above the ink layer would cover the overlay stroke.
        val traced = Editor(100, 100, "QA").apply { addReferenceLayer(solid(50, 50, Color.RED)) }
        traced.moveLayer(traced.layers.first().props.id, +1)
        traced.setActive(traced.layers.first().props.id)
        traced.beginStroke(StrokePoint(10f, 10f, 1f), pen)
        assertFalse(traced.liveStrokeOnTop)
    }

    @Test
    fun `P2-01 preview alpha includes layer opacity and brush opacity`() {
        val ed = Editor(100, 100, "QA")
        val layer = requireNotNull(ed.addRasterLayer())
        ed.updateProps(layer.props.id, recordUndo = false) { it.copy(opacity = 0.5f) }
        ed.beginStroke(StrokePoint(10f, 10f, 1f), pen.copy(opacity = 0.5f))
        ed.addPoint(StrokePoint(50f, 50f, 1f))
        val info = requireNotNull(ed.liveInfo)
        assertTrue("alpha ${info.alpha}", info.alpha in 60..70)
        ed.cancelStroke()
    }

    // ------------------------------------------------------------ P2-03

    @Test
    fun `P2-03 snapped shape survives undo redo undo exactly`() {
        val ed = Editor(200, 200, "QA").apply { addRasterLayer() }
        val bmp = ed.layers.single().bitmap
        val empty = pixels(bmp)
        loop(ed)
        assertTrue(ed.snapLiveStroke())
        assertFalse("a second snap in the same stroke is a no-op", ed.snapLiveStroke())
        ed.endStroke(StrokePoint(160f, 100f, 1f))
        val shape = pixels(bmp)
        ed.undo()
        assertArrayEquals(empty, pixels(bmp))
        ed.redo()
        assertArrayEquals(shape, pixels(bmp))
        ed.undo()
        assertArrayEquals(empty, pixels(bmp))
    }

    @Test
    fun `P2-03 airbrush never snaps, cancelling a snapped stroke leaves nothing`() {
        val ed = Editor(200, 200, "QA").apply { addRasterLayer() }
        loop(ed, pen.copy(kind = BrushKind.AIRBRUSH))
        assertFalse(ed.snapLiveStroke())
        ed.cancelStroke()
        loop(ed)
        assertTrue(ed.snapLiveStroke())
        ed.cancelStroke()
        assertNull(ed.snappedShape)
        assertEquals(0, countMatching(ed.layers.single().bitmap) { Color.alpha(it) != 0 })
        // Only the add-layer step is in history.
        ed.undo()
        assertTrue(ed.layers.isEmpty())
    }

    @Test
    fun `P2-03 a pen held still right after touching down does not snap`() {
        val ed = Editor(200, 200, "QA").apply { addRasterLayer() }
        ed.beginStroke(StrokePoint(50f, 50f, 1f), pen)
        repeat(100) { ed.addPoint(StrokePoint(50f, 50f, 1f)) }
        assertFalse(ed.snapLiveStroke())
        ed.endStroke(StrokePoint(50f, 50f, 1f))
    }

    // ------------------------------------------------------------ P2-04

    @Test
    fun `P2-04 fill is refused during a stroke and on hidden or locked layers`() {
        val ed = Editor(60, 60, "QA")
        val layer = requireNotNull(ed.addRasterLayer())
        val region = FloodFill.region(requireNotNull(ed.fillSource(false)), 60, 60, 5, 5, 0, 0)
        ed.beginStroke(StrokePoint(1f, 1f, 1f), pen)
        assertNotNull(ed.applyFill(layer.props.id, region, Color.RED, 1f))
        ed.cancelStroke()
        ed.updateProps(layer.props.id, recordUndo = false) { it.copy(visible = false) }
        assertEquals("Layer is hidden", ed.applyFill(layer.props.id, region, Color.RED, 1f))
        ed.updateProps(layer.props.id, recordUndo = false) { it.copy(visible = true, locked = true) }
        assertEquals("Layer is locked", ed.applyFill(layer.props.id, region, Color.RED, 1f))
        assertEquals(0, countMatching(layer.bitmap) { Color.alpha(it) != 0 })
    }

    @Test
    fun `P2-04 filling an unlocked reference is undoable with its original back`() {
        val ed = Editor(100, 50, "QA").apply { addReferenceLayer(solid(200, 100, Color.RED)) }
        val ref = ed.layers.first()
        val original = requireNotNull(ref.source)
        ed.updateProps(ref.props.id, recordUndo = true) { it.copy(locked = false) }
        val before = pixels(ref.bitmap)
        val region = FloodFill.region(requireNotNull(ed.fillSource(false)), 100, 50, 0, 0, 0, 0)
        ed.setActive(ref.props.id)
        assertNull(ed.applyFill(ref.props.id, region, Color.GREEN, 1f))
        assertNull(ref.source)
        ed.undo()
        assertArrayEquals(before, pixels(ref.bitmap))
        assertTrue(ref.source === original)
    }

    @Test
    fun `P2-04 all-layers sampling sees the ink layer's lines but the fill lands on the active layer only`() {
        val ed = Editor(120, 120, "QA")
        val lines = requireNotNull(ed.addRasterLayer())
        val pts =
            (0..64).map {
                val a = it * Math.PI / 32
                60f + 40f * cos(a).toFloat() to 60f + 40f * sin(a).toFloat()
            }
        assertNull(ed.beginStroke(StrokePoint(pts[0].first, pts[0].second, 1f), pen))
        pts.drop(1).forEach { ed.addPoint(StrokePoint(it.first, it.second, 1f)) }
        ed.endStroke(null)
        val colour = requireNotNull(ed.addRasterLayer())
        val linesBefore = pixels(lines.bitmap)
        val region = FloodFill.region(requireNotNull(ed.fillSource(true)), 120, 120, 60, 60, 10, 0)
        assertNull(ed.applyFill(colour.props.id, region, Color.RED, 1f))
        assertArrayEquals(linesBefore, pixels(lines.bitmap))
        assertEquals(0, Color.alpha(colour.bitmap.getPixel(5, 5)))
        assertEquals(Color.RED, colour.bitmap.getPixel(60, 60))
    }

    @Test
    fun `P2-04 eraser strokes through the fill work and stroke helper still blocks hidden layers`() {
        val ed = Editor(60, 60, "QA").apply { addRasterLayer() }
        val region = FloodFill.region(requireNotNull(ed.fillSource(false)), 60, 60, 5, 5, 0, 0)
        assertNull(ed.applyFill(ed.layers.single().props.id, region, Color.RED, 1f))
        stroke(ed, 0f, 30f, 60f, 30f, kind = BrushKind.ERASER, size = 10f)
        assertEquals(0, Color.alpha(ed.layers.single().bitmap.getPixel(30, 30)))
    }
}
