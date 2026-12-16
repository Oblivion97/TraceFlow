package com.traceflow.core.domain

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.SideButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** QA (tester) edge cases for Phase 2 pure logic. See docs/qa/P2-0x.md. */
class QaPhase2DomainTest {
    // ------------------------------------------------------------ P2-01

    @Test
    fun `P2-01 the overlay is used only when every condition holds`() {
        var used = 0
        for (mask in 0 until 32) {
            val b = BooleanArray(5) { (mask shr it) and 1 == 1 }
            val ok = LowLatencyPolicy.eligible(b[0], b[1], b[2], b[3], b[4])
            if (ok) used++
            assertEquals("case $mask", b[0] && b[1] && !b[2] && b[3] && !b[4], ok)
        }
        assertEquals(1, used)
    }

    // ------------------------------------------------------------ P2-02

    @Test
    fun `P2-02 stabilizer and brush sizes are clamped, other brushes untouched`() {
        val s = AppSettings(stabilizer = 42).sanitized()
        assertEquals(10, s.stabilizer)
        assertEquals(0, AppSettings(stabilizer = -3).sanitized().stabilizer)
        val big = AppSettings().withBrushSize(BrushKind.MARKER, 9999f)
        assertEquals(400f, big.sizeFor(BrushKind.MARKER), 0f)
        assertEquals(AppSettings().sizeFor(BrushKind.PEN), big.sizeFor(BrushKind.PEN), 0f)
        assertEquals(1f, AppSettings().withBrushSize(BrushKind.PEN, 0f).sizeFor(BrushKind.PEN), 0f)
    }

    // ------------------------------------------------------------ P2-03

    @Test
    fun `P2-03 tiny, single-point and empty strokes never snap`() {
        assertNull(ShapeRecognizer.recognize(emptyList()))
        assertNull(ShapeRecognizer.recognize(listOf(Pt(5f, 5f))))
        assertNull(ShapeRecognizer.recognize(List(200) { Pt(5f, 5f) }))
        assertNull(ShapeRecognizer.recognize(listOf(Pt(0f, 0f), Pt(1f, 1f), Pt(2f, 0f))))
    }

    @Test
    fun `P2-03 a held still pen at the end of a straight stroke still reads as a line`() {
        val pts = (0..50).map { Pt(it * 6f, 100f + (if (it % 2 == 0) 1f else -1f)) } + List(120) { Pt(300f, 100f) }
        assertEquals("Line", ShapeRecognizer.recognize(pts)?.label)
    }

    // ------------------------------------------------------------ P2-04

    private fun ring(
        w: Int,
        h: Int,
        gapPx: Int,
    ): IntArray {
        val px = IntArray(w * h)
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 3f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val d = kotlin.math.hypot(x - cx, y - cy)
                val inGap = x > cx && y >= cy.toInt() && y < cy.toInt() + gapPx
                if (abs(d - r) <= 1.5f && !inGap) px[y * w + x] = 0xFF000000.toInt()
            }
        }
        return px
    }

    @Test
    fun `P2-04 one px gap closing seals a 2 px gap but zero gap leaks`() {
        val px = ring(120, 120, 2)
        val sealed = FloodFill.region(px, 120, 120, 60, 60, 0, 1)
        assertFalse(sealed.isFilled(2, 2))
        val leaked = FloodFill.region(px, 120, 120, 60, 60, 0, 0)
        assertTrue(leaked.isFilled(2, 2))
    }

    @Test
    fun `P2-04 a tap on the canvas corner and tolerance 100 behave`() {
        val px = ring(80, 60, 3)
        val outside = FloodFill.region(px, 80, 60, 0, 0, 0, 3)
        assertTrue(outside.isFilled(79, 59))
        assertFalse(outside.isFilled(40, 30))
        val all = FloodFill.region(px, 80, 60, 40, 30, 100, 0)
        assertEquals(0, all.left)
        assertEquals(80, all.right)
        assertTrue(all.isFilled(40, 30 - 20))
    }

    @Test
    fun `P2-04 a tap right next to a line with a large gap setting still fills`() {
        val px = ring(120, 120, 0)
        // Just inside the ring line (radius 40): closer than the 10 px gap to the line.
        val region = FloodFill.region(px, 120, 120, 60, 60 - 37, 0, 10)
        assertFalse(region.isEmpty)
        assertTrue(region.isFilled(60, 60))
        assertFalse(region.isFilled(2, 2))
    }

    @Test
    fun `P2-04 gap closing still fills into the corners of a sharp triangle`() {
        val w = 200
        val h = 120
        val px = IntArray(w * h)

        // Long thin triangle: apex at the left, base on the right.
        fun line(
            x0: Float,
            y0: Float,
            x1: Float,
            y1: Float,
        ) {
            val n = 800
            for (i in 0..n) {
                val x = (x0 + (x1 - x0) * i / n).toInt()
                val y = (y0 + (y1 - y0) * i / n).toInt()
                for (dx in -1..1) for (dy in -1..1) px[(y + dy) * w + x + dx] = 0xFF000000.toInt()
            }
        }
        line(10f, 60f, 190f, 20f)
        line(10f, 60f, 190f, 100f)
        line(190f, 20f, 190f, 100f)
        val interior = FloodFill.region(px, w, h, 150, 60, 0, 0)
        val withGap = FloodFill.region(px, w, h, 150, 60, 0, 3)
        var missed = 0
        var total = 0
        for (i in 0 until w * h) {
            if (interior.core[i]) {
                total++
                if (!withGap.core[i]) missed++
            }
        }
        // Gap closing (the default is 3) may lose a sliver in the apex, but not a visible chunk.
        assertTrue("gap 3 left $missed of $total interior pixels unfilled", missed <= total / 50)
    }

    // ------------------------------------------------------------ P2-05

    @Test
    fun `P2-05 the eraser end wins over any side button action`() {
        for (a in SideButtonAction.entries) {
            assertEquals(PenIntent.ERASE, PenRules.intentFor(eraserTip = true, sideButtonHeld = true, action = a))
        }
    }

    @Test
    fun `P2-05 strict palm window edges`() {
        val w = PenRules.STRICT_WINDOW_MS
        assertTrue(PenRules.ignoreFinger(PalmRejection.STRICT, false, w - 1))
        assertFalse(PenRules.ignoreFinger(PalmRejection.STRICT, false, w))
        assertFalse(PenRules.ignoreFinger(PalmRejection.STRICT, false, null))
        assertFalse(PenRules.ignoreFinger(PalmRejection.NORMAL, false, 0))
        assertFalse(PenRules.ignoreFinger(PalmRejection.OFF, true, 0))
    }

    // ------------------------------------------------------------ P2-06

    @Test
    fun `P2-06 the rail snaps to the nearer side and stays reachable`() {
        assertEquals(DockSide.RIGHT, DockMath.snap(0.5f, 0.5f).first)
        assertEquals(DockSide.LEFT, DockMath.snap(0.4999f, 0.5f).first)
        assertEquals(DockMath.MIN_OFFSET, DockMath.snap(-3f, -1f).second, 0f)
        assertEquals(DockMath.MAX_OFFSET, DockMath.snap(9f, 7f).second, 0f)
        assertEquals(DockSide.RIGHT, DockMath.snap(9f, 7f).first)
    }

    // ------------------------------------------------------------ P2-07

    @Test
    fun `P2-07 taps map to the right pixel at max zoom and outside the image are ignored`() {
        val v = PipViewport(300f, 200f)
        // 1x1 image fills the centre square.
        assertEquals(0 to 0, PipMath.imagePixel(150f, 100f, v, 1, 1))
        assertNull(PipMath.imagePixel(10f, 100f, v, 1, 1))
        // Tall image letterboxed left/right; a tap in the bar is outside.
        assertNull(PipMath.imagePixel(5f, 100f, v, 100, 400))
        // At max zoom the centre still maps to the image centre.
        val z = v.copy(zoom = PipMath.MAX_ZOOM)
        val (ix, iy) = requireNotNull(PipMath.imagePixel(150f, 100f, z, 400, 300))
        assertTrue("centre maps to $ix,$iy", abs(ix - 200) <= 1 && abs(iy - 150) <= 1)
        assertNull(PipMath.imagePixel(150f, 100f, v.copy(zoom = 0f), 400, 300))
        assertNull(PipMath.imagePixel(150f, 100f, v, 0, 300))
        assertEquals(0f, PipMath.clampPan(500f, 300f, 1f), 0f)
    }

    @Test
    fun `P2-07 retest rotating to landscape brings a low window back on screen`() {
        // Portrait 412x890 dp-ish (px at density 1), window moved low; then landscape 890x380.
        val f = PipFrame(60f, 600f, 340f, 280f)
        val after = PipMath.keepOnScreen(f, 890f, 380f, 180f, 150f)
        assertTrue(after.y >= 0f && after.y + after.height <= 380f)
        assertTrue(after.x >= 0f && after.x + after.width <= 890f)
        assertTrue(after.height >= 150f)
    }

    @Test
    fun `P2-07 retest resizing never throws and always stays on screen`() {
        val rnd = java.util.Random(7)
        repeat(20_000) {
            val sw = listOf(0f, 1f, 100f, 179f, 412f, 890f, 2000f)[rnd.nextInt(7)]
            val sh = listOf(0f, 1f, 120f, 149f, 380f, 890f)[rnd.nextInt(6)]
            val f =
                PipFrame(
                    rnd.nextFloat() * 1500f - 200f,
                    rnd.nextFloat() * 1500f - 200f,
                    rnd.nextFloat() * 900f,
                    rnd.nextFloat() * 900f,
                )
            val dx = rnd.nextFloat() * 2000f - 1000f
            val dy = rnd.nextFloat() * 2000f - 1000f
            val kept = PipMath.keepOnScreen(f, sw, sh, 180f, 150f)
            val r = PipMath.resized(kept, dx, dy, sw, sh, 180f, 150f)
            for (g in listOf(kept, r)) {
                assertTrue("$g on $sw x $sh", g.x >= 0f && g.y >= 0f)
                assertTrue("$g on $sw x $sh", g.x + g.width <= sw + 0.01f && g.y + g.height <= sh + 0.01f)
                assertTrue("$g min size on $sw x $sh", g.width >= minOf(180f, sw) - 0.01f)
                assertTrue("$g min size on $sw x $sh", g.height >= minOf(150f, sh) - 0.01f)
            }
        }
    }

    // ------------------------------------------------------------ P2-08

    @Test
    fun `P2-08 autosave and canvas values from an old or hand-edited file are snapped to valid choices`() {
        val s = AppSettings(autosaveSeconds = 45, defaultCanvasWidth = 1, defaultCanvasHeight = 99999).sanitized()
        assertTrue(s.autosaveSeconds in AppSettings.AUTOSAVE_OPTIONS)
        assertEquals(AppSettings.MIN_CANVAS_SIDE, s.defaultCanvasWidth)
        assertEquals(AppSettings.MAX_CANVAS_SIDE, s.defaultCanvasHeight)
        assertEquals(3, AppSettings(autosaveSeconds = -10).sanitized().autosaveSeconds)
        assertEquals(60, AppSettings(autosaveSeconds = Int.MAX_VALUE).sanitized().autosaveSeconds)
    }
}
