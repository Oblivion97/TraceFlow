package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipMathTest {
    @Test
    fun `without zoom a tap maps through the fitted image`() {
        // 200x100 image in a 400x400 window: scale 2, image occupies y 100..300.
        assertEquals(0 to 0, PipMath.imagePixel(0.5f, 100.5f, PipViewport(400f, 400f, 1f, 0f, 0f), 200, 100))
        assertEquals(100 to 50, PipMath.imagePixel(200f, 200f, PipViewport(400f, 400f, 1f, 0f, 0f), 200, 100))
        assertEquals(199 to 99, PipMath.imagePixel(399f, 299f, PipViewport(400f, 400f, 1f, 0f, 0f), 200, 100))
    }

    @Test
    fun `taps on the letterbox are outside the image`() {
        assertNull(PipMath.imagePixel(200f, 50f, PipViewport(400f, 400f, 1f, 0f, 0f), 200, 100))
    }

    @Test
    fun `zoom keeps the window centre on the same pixel`() {
        assertEquals(100 to 50, PipMath.imagePixel(200f, 200f, PipViewport(400f, 400f, 4f, 0f, 0f), 200, 100))
        // At 2x zoom the window's left edge shows the image a quarter of the way in.
        assertEquals(50 to 50, PipMath.imagePixel(0f, 200f, PipViewport(400f, 400f, 2f, 0f, 0f), 200, 100))
    }

    @Test
    fun `pan shifts what is under the finger`() {
        // Panned right by 100 px at 1x: the window centre now shows the pixel 50 image px to the left.
        assertEquals(50 to 50, PipMath.imagePixel(200f, 200f, PipViewport(400f, 400f, 1f, 100f, 0f), 200, 100))
    }

    @Test
    fun `pan is limited to the overflow of the zoomed image`() {
        assertEquals(0f, PipMath.clampPan(50f, 400f, 1f), 0f)
        assertEquals(200f, PipMath.clampPan(999f, 400f, 2f), 0f)
        assertEquals(-200f, PipMath.clampPan(-999f, 400f, 2f), 0f)
    }

    @Test
    fun `a window left off a shrunken screen comes back fully visible`() {
        // Placed on a 1440 px wide screen, then the screen rotates / splits to 700 × 900.
        val f = PipMath.keepOnScreen(PipFrame(900f, 1500f, 800f, 600f), 700f, 900f, 360f, 300f)
        assertEquals(PipFrame(0f, 300f, 700f, 600f), f)
    }

    @Test
    fun `resizing near the edge on a small screen never throws and stays on screen`() {
        // Window at the right edge of a screen narrower than the minimum width.
        val f = PipFrame(150f, 100f, 300f, 200f)
        val r = PipMath.resized(f, 80f, 40f, 300f, 400f, 360f, 300f)
        assertTrue(r.x >= 0f && r.x + r.width <= 300f && r.y >= 0f && r.y + r.height <= 400f)
    }

    @Test
    fun `resizing stops at the screen edge and at the minimum size`() {
        val f = PipFrame(100f, 100f, 400f, 300f)
        assertEquals(900f, PipMath.resized(f, 5000f, 0f, 1000f, 1000f, 360f, 300f).width, 0f)
        assertEquals(360f, PipMath.resized(f, -5000f, 0f, 1000f, 1000f, 360f, 300f).width, 0f)
    }
}
