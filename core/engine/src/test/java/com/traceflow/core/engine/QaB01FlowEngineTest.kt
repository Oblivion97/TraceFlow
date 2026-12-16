package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** QA (tester) checks for B-01 flow stamps: pixels, overlay deltas, snap, eraser, references, bounds. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaB01FlowEngineTest {
    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "QA B-01").apply { addRasterLayer() }

    private fun brush(
        flow: Float,
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        opacity: Float = 1f,
        color: Int = Color.BLACK,
        stabilizer: Int = 0,
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = color,
        opacity = opacity,
        flow = flow,
        stabilizer = stabilizer,
    )

    private fun line(
        ed: Editor,
        b: BrushSettings,
        y: Float = 50f,
        x0: Int = 20,
        x1: Int = 180,
        pressure: Float = 1f,
        forceEraser: Boolean = false,
    ) {
        assertEquals(null, ed.beginStroke(StrokePoint(x0.toFloat(), y, pressure), b, forceEraser))
        for (x in x0 + 5..x1 step 5) ed.addPoint(StrokePoint(x.toFloat(), y, pressure))
        ed.endStroke(StrokePoint(x1.toFloat(), y, pressure))
    }

    private fun alphaAt(
        ed: Editor,
        x: Int,
        y: Int,
    ) = Color.alpha(ed.layers.last().bitmap.getPixel(x, y)) / 255f

    private fun draw(
        p: LivePreview,
        into: Bitmap,
    ) = p.draw(Canvas(into))

    private fun maxAlphaDiff(
        a: Bitmap,
        b: Bitmap,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        var worst = 0
        for (i in pa.indices) worst = maxOf(worst, abs(Color.alpha(pa[i]) - Color.alpha(pb[i])))
        return worst
    }

    // ------------------------------------------------------------ full flow is unchanged

    @Test
    fun `at full flow every brush still draws solid segments, never stamps`() {
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.ERASER)) {
            val ed = editor()
            ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(1f, kind))
            for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
            val s = requireNotNull(ed.liveStroke)
            assertTrue("$kind uses segments", s.segs.isNotEmpty())
            assertTrue("$kind has no stamps", s.dabs.isEmpty())
            ed.cancelStroke()
        }
    }

    @Test
    fun `airbrush ignores flow - pixels identical at flow 0_3 and 1`() {
        val a = editor()
        line(a, brush(1f, BrushKind.AIRBRUSH, size = 30f))
        val b = editor()
        line(b, brush(0.3f, BrushKind.AIRBRUSH, size = 30f))
        assertArrayEquals(pixels(a.layers.last().bitmap), pixels(b.layers.last().bitmap))
    }

    // ------------------------------------------------------------ overlay and preview

    @Test
    fun `incremental overlay deltas add up to the same pixels as one whole redraw`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f))
        val deltas = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        var sentDabs = 0
        for (x in 23..180 step 3) {
            ed.addPoint(StrokePoint(x.toFloat(), 50f + (x % 7), 0.4f + (x % 5) / 10f))
            val info = requireNotNull(ed.liveInfo)
            assertEquals("pen at opacity 1 goes incremental", 255, info.alpha)
            draw(requireNotNull(ed.liveDelta(0, sentDabs)), deltas)
            sentDabs = info.dabs
        }
        val whole = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        draw(requireNotNull(ed.livePreview(emptyList())), whole)
        assertTrue("deltas vs whole: ${maxAlphaDiff(deltas, whole)}", maxAlphaDiff(deltas, whole) <= 2)
    }

    @Test
    fun `translucent low-flow preview matches the committed stroke`() {
        val ed = editor()
        val b = brush(0.3f, BrushKind.PENCIL, opacity = 0.5f)
        ed.beginStroke(StrokePoint(20f, 50f, 1f), b)
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        draw(requireNotNull(ed.livePreview(emptyList())), live)
        ed.endStroke(null)
        val committed = ed.layers.last().bitmap
        assertTrue("preview vs commit: ${maxAlphaDiff(live, committed)}", maxAlphaDiff(live, committed) <= 3)
        // Opacity caps the stroke: pencil 0.85 * 0.5 * flow 0.3 ~ 0.13.
        assertEquals(0.85f * 0.5f * 0.3f, alphaAt(ed, 100, 50), 0.05f)
    }

    @Test
    fun `stamped strokes draw no predicted tail, solid ones still do`() {
        val predicted = listOf(StrokePoint(195f, 50f, 1f))
        for ((flow, expectInk) in listOf(1f to true, 0.3f to false)) {
            val ed = editor()
            ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(flow, size = 6f))
            for (x in 25..120 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
            val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
            draw(requireNotNull(ed.livePreview(predicted)), bmp)
            assertEquals("flow $flow tail at x=160", expectInk, Color.alpha(bmp.getPixel(160, 50)) > 0)
        }
    }

    /**
     * With the stabilizer on (default 3), the solid preview bridges from the smoothed end to the nib.
     * Stamped strokes drop that bridge too, so ink trails behind the S Pen: perceived latency rises.
     */
    @Test
    fun `low-flow live ink reaches the nib like full-flow ink does (stabilizer on)`() {
        fun reach(flow: Float): Int {
            val ed = editor()
            ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(flow, size = 6f, stabilizer = 3))
            for (x in 28..160 step 8) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
            val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
            draw(requireNotNull(ed.livePreview(emptyList())), bmp)
            return (199 downTo 0).first { Color.alpha(bmp.getPixel(it, 50)) > 0 }
        }
        val solid = reach(1f)
        val stamped = reach(0.3f)
        // The last raw pen position is x=156 (size 6, so ink reaches ~158).
        assertTrue("solid ink reaches the nib at 156: $solid", solid >= 156)
        assertTrue("stamped ink ends at $stamped, nib at 156 (solid reaches $solid)", stamped >= solid - 2)
    }

    // ------------------------------------------------------------ taps, ends, sizes, pressure

    /** A tap (pen down/up without moving) with Flow 30% should leave a dot of about 30%, not nearly nothing. */
    @Test
    fun `a tap at low flow leaves a visible dot of about the flow amount`() {
        val ed = editor()
        ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(0.3f))
        ed.endStroke(StrokePoint(100f, 50f, 1f))
        assertEquals("tap at 30% flow", 0.3f, alphaAt(ed, 100, 50), 0.1f)
    }

    @Test
    fun `the start of a low-flow stroke is no darker than its end (no doubled first stamp)`() {
        val ed = editor()
        line(ed, brush(0.3f))
        // Symmetric points 2.5 px inside each end: pixel centres sit at +0.5, so x=22 and x=177
        // (centres 22.5 and 177.5) are equally far from the ends at 20 and 180.
        val start = alphaAt(ed, 22, 50)
        val end = alphaAt(ed, 177, 50)
        assertEquals("start $start vs end $end", end, start, 0.02f)
    }

    @Test
    fun `size 1 pen at low flow is a fainter but unbroken line`() {
        val solid = editor()
        line(solid, brush(1f, size = 1f))
        val low = editor()
        line(low, brush(0.5f, size = 1f))

        fun column(ed: Editor) = (45..55).sumOf { Color.alpha(ed.layers.last().bitmap.getPixel(100, it)) }
        val ratio = column(low).toFloat() / column(solid)
        assertTrue("size-1 coverage ratio at 50% flow: $ratio", ratio in 0.3f..0.75f)
        // No gaps along the line.
        val bmp = low.layers.last().bitmap
        for (x in 30..170) assertTrue("gap at $x", (48..52).any { Color.alpha(bmp.getPixel(x, it)) > 0 })
    }

    @Test
    fun `zero pressure still draws a faint line and never crashes`() {
        val ed = editor()
        line(ed, brush(0.3f, BrushKind.PENCIL, size = 8f), pressure = 0f)
        assertTrue((45..55).any { alphaAt(ed, 100, it) > 0f })
    }

    @Test
    fun `huge brush at low flow covers about the flow amount and stays within stamp bounds`() {
        val ed = Editor(1200, 600, "Big").apply { addRasterLayer() }
        val b = brush(0.3f, size = 400f)
        ed.beginStroke(StrokePoint(200f, 300f, 1f), b)
        for (x in 210..1000 step 10) ed.addPoint(StrokePoint(x.toFloat(), 300f, 1f))
        val stamps = requireNotNull(ed.liveStroke).dabs.size
        // Step = 40 px over 800 px: about 21 stamps.
        assertTrue("stamps for 800 px at size 400: $stamps", stamps in 18..25)
        ed.endStroke(StrokePoint(1000f, 300f, 1f))
        assertEquals(0.3f, Color.alpha(ed.layers.last().bitmap.getPixel(600, 300)) / 255f, 0.08f)
    }

    @Test
    fun `stamp count for a long thin stroke is bounded by two per pixel`() {
        val ed = Editor(4000, 200, "Long").apply { addRasterLayer() }
        ed.beginStroke(StrokePoint(0f, 100f, 1f), brush(0.3f, BrushKind.PENCIL, size = 8f))
        for (x in 4..4000 step 4) ed.addPoint(StrokePoint(x.toFloat(), 100f, 1f))
        val stamps = requireNotNull(ed.liveStroke).dabs.size
        assertTrue("stamps for 4000 px: $stamps", stamps <= 2 * 4000 + 2)
        ed.cancelStroke()
    }

    @Test
    fun `flow just below and at the solid threshold look nearly the same`() {
        val a = editor()
        line(a, brush(0.99f))
        val b = editor()
        line(b, brush(1f))
        assertEquals(alphaAt(b, 100, 50), alphaAt(a, 100, 50), 0.03f)
    }

    // ------------------------------------------------------------ snap

    @Test
    fun `a snapped shape at low flow is rebuilt from stamps, resent whole, and committed faint`() {
        val ed = editor(200, 200)
        val pts =
            (0..60).map {
                val t = 2 * Math.PI * 0.97 * it / 60
                val wobble = if (it % 2 == 0) 3f else -3f
                StrokePoint(100f + (60f + wobble) * cos(t).toFloat(), 100f + (60f + wobble) * sin(t).toFloat(), 1f)
            }
        ed.beginStroke(pts.first(), brush(0.3f, size = 6f))
        pts.drop(1).forEach(ed::addPoint)
        val genBefore = requireNotNull(ed.liveInfo).generation
        assertTrue(ed.snapLiveStroke())
        val info = requireNotNull(ed.liveInfo)
        assertTrue("generation bumps so the overlay resends the whole stroke", info.generation != genBefore)
        val s = requireNotNull(ed.liveStroke)
        assertTrue("snapped shape is stamps", s.segs.isEmpty() && s.dabs.isNotEmpty() && s.dabs.none { it.soft })
        // Whole resend after the rebuild equals the full preview.
        val delta = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        draw(requireNotNull(ed.liveDelta(0, 0)), delta)
        val whole = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        draw(requireNotNull(ed.livePreview(emptyList())), whole)
        assertTrue(maxAlphaDiff(delta, whole) <= 2)
        ed.endStroke(StrokePoint(160f, 100f, 1f))
        val x = (100 + 60 * cos(Math.PI / 4)).toInt()
        val y = (100 + 60 * sin(Math.PI / 4)).toInt()
        val a = (y - 2..y + 2).maxOf { Color.alpha(ed.layers.last().bitmap.getPixel(x, it)) } / 255f
        assertEquals("snapped circle at 30% flow", 0.3f, a, 0.1f)
        assertTrue(ed.undo())
        assertTrue(pixels(ed.layers.last().bitmap).all { Color.alpha(it) == 0 })
    }

    // ------------------------------------------------------------ eraser

    /**
     * Opacity caps one stroke for every brush, the eraser included. At flow 1 eraser opacity matters
     * (segments use it); below full flow the stamps ignore it, so a 30%-opacity eraser erases like 100%.
     */
    @Test
    fun `a low-flow eraser respects its opacity`() {
        fun remaining(opacity: Float): Float {
            val ed = editor()
            line(ed, brush(1f))
            line(ed, brush(0.5f, BrushKind.ERASER, opacity = opacity))
            return alphaAt(ed, 100, 50)
        }
        val faint = remaining(0.3f)
        val full = remaining(1f)
        assertTrue("flow 0.5: opacity 30% leaves $faint, opacity 100% leaves $full", faint > full + 0.1f)
    }

    /** The S Pen side button (forceEraser) forces opacity 1 so it erases fully; it must not inherit low flow. */
    @Test
    fun `side-button eraser erases fully even when the current brush has low flow`() {
        val ed = editor()
        line(ed, brush(1f))
        line(ed, brush(0.3f, BrushKind.PENCIL), forceEraser = true)
        assertEquals("ink left after side-button erase", 0f, alphaAt(ed, 100, 50), 0.05f)
    }

    // ------------------------------------------------------------ reference layers, undo, export

    @Test
    fun `low-flow strokes are still blocked on a locked reference layer and export skips the reference`() {
        val ed = Editor(200, 100, "Ref")
        val ref = requireNotNull(ed.addReferenceLayer(solid(40, 20, Color.RED)))
        ed.setActive(ref.props.id)
        val before = pixels(ref.bitmap)
        assertEquals("Layer is locked", ed.beginStroke(StrokePoint(20f, 50f, 1f), brush(0.3f)))
        assertArrayEquals(before, pixels(ref.bitmap))
        val ink = ed.layers.last { it !== ref }
        ed.setActive(ink.props.id)
        line(ed, brush(0.3f, color = Color.BLUE))
        val out = ed.flatten(background = null)
        // The reference is red everywhere; export must show only the faint blue stroke.
        assertEquals(0, Color.alpha(out.getPixel(5, 5)))
        val c = out.getPixel(100, 50)
        assertEquals(0, Color.red(c))
        assertEquals(0.3f, Color.alpha(c) / 255f, 0.08f)
        assertTrue(ref.props.locked && ref.props.excludeFromExport)
        assertEquals(0.35f, ref.props.opacity, 0.001f)
    }

    @Test
    fun `undo redo undo of flow strokes is pixel exact`() {
        val ed = editor()
        val empty = pixels(ed.layers.last().bitmap)
        line(ed, brush(0.3f, color = Color.RED))
        val once = pixels(ed.layers.last().bitmap)
        line(ed, brush(0.3f, color = Color.RED), y = 55f)
        val twice = pixels(ed.layers.last().bitmap)
        assertTrue(ed.undo())
        assertArrayEquals(once, pixels(ed.layers.last().bitmap))
        assertTrue(ed.redo())
        assertArrayEquals(twice, pixels(ed.layers.last().bitmap))
        assertTrue(ed.undo())
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(ed.layers.last().bitmap))
    }

    @Test
    fun `the live composite during a low-flow stroke matches the committed layer`() {
        val ed = editor()
        val b = brush(0.4f, BrushKind.MARKER, opacity = 0.7f, color = Color.BLUE)
        ed.beginStroke(StrokePoint(20f, 50f, 1f), b)
        for (x in 25..180 step 5) ed.addPoint(StrokePoint(x.toFloat(), 50f, 1f))
        val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(live))
        ed.endStroke(null)
        val done = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(done))
        assertNotNull(done)
        assertTrue(maxAlphaDiff(live, done) <= 2)
    }
}
