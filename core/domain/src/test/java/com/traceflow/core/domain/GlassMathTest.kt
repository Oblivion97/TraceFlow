package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMathTest {
    @Test
    fun `a level phone lights the glass from above centre`() {
        val p = GlassMath.lightFromTilt(0f, 0f)
        assertEquals(0.5f, p.x, 1e-4f)
        assertEquals(0.35f, p.y, 1e-4f)
    }

    @Test
    fun `tilting right moves the light right and stays on screen`() {
        assertTrue(GlassMath.lightFromTilt(0f, 0.3f).x > 0.5f)
        assertEquals(1f, GlassMath.lightFromTilt(0f, 5f).x, 0f)
        assertEquals(0f, GlassMath.lightFromTilt(-5f, 0f).y, 0f)
    }

    @Test
    fun `smoothing moves part of the way, never overshoots`() {
        val s = GlassMath.smooth(Pt(0f, 0f), Pt(1f, 1f))
        assertTrue(s.x > 0f && s.x < 1f)
        var p = Pt(0f, 0f)
        repeat(200) { p = GlassMath.smooth(p, Pt(1f, 1f)) }
        // It settles within the dead band rather than creeping on forever.
        assertEquals(1f, p.x, GlassMath.DEAD_BAND)
    }

    @Test
    fun `rim faces the light`() {
        assertEquals(0f, GlassMath.rimAngle(0.5f, 0.5f, Pt(0.5f, 0f)), 1e-3f) // light above
        assertEquals(90f, GlassMath.rimAngle(0.5f, 0.5f, Pt(1f, 0.5f)), 1e-3f) // light to the right
    }

    @Test
    fun `small controls bend less than big panels`() {
        val d = 3f
        val chip = GlassMath.lens(40f * d, 40f * d, d)
        val bar = GlassMath.lens(300f * d, 64f * d, d)
        val sheet = GlassMath.lens(380f * d, 700f * d, d)
        assertTrue(chip.strength <= bar.strength)
        assertEquals(16f * d, sheet.band, 1e-3f)
        assertTrue(sheet.strength <= 18f * d)
        assertTrue(chip.band <= 40f * d * 0.26f + 1e-3f)
    }
}
