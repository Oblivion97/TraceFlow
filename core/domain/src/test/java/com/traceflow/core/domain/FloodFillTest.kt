package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FloodFillTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    /** A 3 px black ring of radius 60 on white, with an opening [gapPx] wide at the right. */
    private fun ring(
        size: Int = 200,
        gapPx: Int = 3,
    ): IntArray {
        val px = IntArray(size * size) { white }
        val c = size / 2f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val d = hypot(x + 0.5f - c, y + 0.5f - c)
                if (d < 58.5f || d > 61.5f) continue
                // Leave an opening centred on the +x axis that is gapPx wide.
                val inGap = x > c && kotlin.math.abs(y + 0.5f - c) < gapPx / 2f
                if (!inGap) px[y * size + x] = black
            }
        }
        return px
    }

    @Test
    fun `fill inside a closed ring stays inside`() {
        val px = ring(gapPx = 0)
        val r = FloodFill.region(px, 200, 200, 100, 100, tolerance = 10, gapClose = 0)
        assertTrue(r.isFilled(100, 100))
        assertFalse(r.isFilled(5, 5))
    }

    @Test
    fun `without gap closing a 3 px opening leaks`() {
        val px = ring(gapPx = 3)
        val r = FloodFill.region(px, 200, 200, 100, 100, tolerance = 10, gapClose = 0)
        assertTrue("expected the fill to leak out", r.isFilled(5, 5))
    }

    @Test
    fun `gap closing seals a circle with a 3 px gap`() {
        val px = ring(gapPx = 3)
        for (gap in 2..10) {
            val r = FloodFill.region(px, 200, 200, 100, 100, tolerance = 10, gapClose = gap)
            assertTrue("gap $gap: centre", r.isFilled(100, 100))
            assertFalse("gap $gap: leaked to the corner", r.isFilled(5, 5))
            assertFalse("gap $gap: leaked outside", r.isFilled(190, 100))
            // The fill still reaches the ring after closing: a point just inside the line is filled.
            assertTrue("gap $gap: near the edge", r.isFilled(100, 100 - 57))
        }
    }

    @Test
    fun `the rim under the line is included so no halo remains`() {
        val px = ring(gapPx = 0)
        val r = FloodFill.region(px, 200, 200, 100, 100, tolerance = 10, gapClose = 0)
        // The innermost line pixels are part of the fill (painted under the line).
        val c = 100f
        var rimPixels = 0
        for (y in 0 until 200) {
            for (x in 0 until 200) {
                val d = hypot(x + 0.5f - c, y + 0.5f - c)
                if (px[y * 200 + x] == black && d < 60f && r.isFilled(x, y)) rimPixels++
            }
        }
        assertTrue(rimPixels > 100)
        // ...but never the outer side of the line.
        assertFalse(r.isFilled(100, 100 - 61))
    }

    @Test
    fun `tolerance decides how different a colour may be`() {
        val w = 10
        val px = IntArray(w * w) { if (it % w < 5) white else 0xFFF0F0F0.toInt() }
        assertFalse(FloodFill.region(px, w, w, 0, 0, tolerance = 0, gapClose = 0).isFilled(9, 9))
        assertTrue(FloodFill.region(px, w, w, 0, 0, tolerance = 10, gapClose = 0).isFilled(9, 9))
    }

    @Test
    fun `transparent pixels match each other whatever their rgb`() {
        val px = IntArray(4) { if (it == 0) 0x00FF0000 else 0x0000FF00 }
        val r = FloodFill.region(px, 2, 2, 0, 0, tolerance = 0, gapClose = 0)
        assertTrue(r.isFilled(1, 1))
    }

    @Test
    fun `tapping right next to a line still fills`() {
        val px = ring(gapPx = 0)
        // 2 px inside the line: closer than the gap size, so the fill falls back to a smaller gap.
        val r = FloodFill.region(px, 200, 200, 100, 100 - 56, tolerance = 10, gapClose = 6)
        assertTrue(r.isFilled(100, 100))
        assertFalse(r.isFilled(5, 5))
    }

    @Test
    fun `bounds cover exactly the filled pixels`() {
        val w = 20
        val px = IntArray(w * w) { white }
        // A black box from (5,5) to (14,14) inclusive with a white inside.
        for (y in 5..14) {
            for (x in 5..14) {
                val onBorder = x == 5 || x == 14 || y == 5 || y == 14
                if (onBorder) px[y * w + x] = black
            }
        }
        val r = FloodFill.region(px, w, w, 10, 10, tolerance = 0, gapClose = 0)
        assertEquals(5, r.left)
        assertEquals(5, r.top)
        assertEquals(15, r.right)
        assertEquals(15, r.bottom)
    }
}
