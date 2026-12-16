package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MorphMathTest {
    /** Places a panel on a 1080 × 2340 screen. */
    private fun place(
        anchor: List<Float>,
        w: Float,
        h: Float,
        top: Boolean,
    ) = MorphMath.place(
        anchor[0],
        anchor[1],
        anchor[2],
        anchor[3],
        w,
        h,
        fromTop = top,
        fromEnd = true,
        maxW = 1080f,
        maxH = 2340f,
    )

    @Test
    fun `closed it is exactly the button, open it is the panel`() {
        assertEquals(46f, MorphMath.lerp(46f, 300f, MorphMath.widthProgress(0f)), 0f)
        assertEquals(46f, MorphMath.lerp(46f, 500f, MorphMath.heightProgress(0f)), 0f)
        assertEquals(300f, MorphMath.lerp(46f, 300f, MorphMath.widthProgress(1f)), 1e-3f)
        assertEquals(500f, MorphMath.lerp(46f, 500f, MorphMath.heightProgress(1f)), 1e-3f)
    }

    @Test
    fun `it stretches sideways first, and overshoots past open on the spring`() {
        assertTrue(MorphMath.heightProgress(0.5f) < MorphMath.widthProgress(0.5f))
        assertTrue(MorphMath.lerp(46f, 300f, MorphMath.widthProgress(1.05f)) > 300f)
    }

    @Test
    fun `content appears only once the shape has grown`() {
        assertEquals(0f, MorphMath.contentAlpha(0f), 0f)
        assertEquals(0f, MorphMath.contentAlpha(0.4f), 0f)
        assertEquals(1f, MorphMath.contentAlpha(1f), 0f)
        assertEquals(1f, MorphMath.contentAlpha(1.08f), 0f)
    }

    @Test
    fun `grows from the button's corner and stays on screen`() {
        // A ••• button at the top right of a 1080 × 2340 screen.
        val p = place(listOf(980f, 100f, 1060f, 180f), 46f, 46f, top = true)
        assertEquals(1014f, p.x, 0f) // right edges line up
        assertEquals(100f, p.y, 0f) // top edges line up
        val big = place(listOf(980f, 100f, 1060f, 180f), 700f, 900f, top = true)
        assertEquals(360f, big.x, 0f)
        // Growing up from a bottom-right button.
        val up = place(listOf(900f, 2100f, 1060f, 2260f), 600f, 400f, top = false)
        assertEquals(1860f, up.y, 0f)
        // Never off the top or left.
        val clamp = place(listOf(0f, 0f, 40f, 40f), 300f, 300f, top = true)
        assertTrue(clamp.x >= 8f && clamp.y >= 8f)
    }

    @Test
    fun `the shape starts as the button and ends as the whole panel`() {
        val button = floatArrayOf(250f, 0f, 296f, 46f)
        assertTrue(MorphMath.morphRect(button, 300f, 500f, 0f).contentEquals(button))
        assertTrue(MorphMath.morphRect(button, 300f, 500f, 1f).contentEquals(floatArrayOf(0f, 0f, 300f, 500f)))
        // Overshoot never pushes the rectangle outside the panel; it swells instead.
        assertTrue(MorphMath.morphRect(button, 300f, 500f, 1.1f).contentEquals(floatArrayOf(0f, 0f, 300f, 500f)))
        assertTrue(MorphMath.swell(1.1f) > 1f)
        assertEquals(1f, MorphMath.swell(0.7f), 0f)
    }

    @Test
    fun `the glass fades into the button at both ends, so no bubble is left behind`() {
        assertEquals(0f, MorphMath.bodyAlpha(0f), 0f)
        assertTrue(MorphMath.bodyAlpha(0.05f) in 0.01f..0.99f)
        assertEquals(1f, MorphMath.bodyAlpha(0.5f), 0f)
    }
}
