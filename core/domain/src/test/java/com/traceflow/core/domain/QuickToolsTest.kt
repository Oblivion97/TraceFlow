package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickToolsTest {
    @Test
    fun `a side-button click in the air opens it, pressing to erase never does`() {
        assertTrue(
            QuickTools.opensOnHoverClick(
                enabled = true,
                hovering = true,
                pressedInAir = true,
                touchedSincePress = false,
            ),
        )
        assertFalse(
            QuickTools.opensOnHoverClick(
                enabled = true,
                hovering = true,
                pressedInAir = true,
                touchedSincePress = true,
            ),
        )
        assertFalse(
            QuickTools.opensOnHoverClick(
                enabled = true,
                hovering = true,
                pressedInAir = false,
                touchedSincePress = false,
            ),
        )
        assertFalse(
            QuickTools.opensOnHoverClick(
                enabled = true,
                hovering = false,
                pressedInAir = true,
                touchedSincePress = false,
            ),
        )
        assertFalse(
            QuickTools.opensOnHoverClick(
                enabled = false,
                hovering = true,
                pressedInAir = true,
                touchedSincePress = false,
            ),
        )
    }

    @Test
    fun `a still finger near the pen is a resting palm, not a long-press`() {
        assertTrue(QuickTools.longPressAllowed(penHovering = false, msSincePen = null))
        assertTrue(QuickTools.longPressAllowed(penHovering = false, msSincePen = 5000))
        assertFalse(QuickTools.longPressAllowed(penHovering = true, msSincePen = 0))
        assertFalse(QuickTools.longPressAllowed(penHovering = false, msSincePen = 300))
    }

    @Test
    fun `long press needs one still finger, long enough, and finger drawing off`() {
        fun lp(
            fingerDrawing: Boolean = false,
            pointers: Int = 1,
            ms: Long = 500,
            moved: Float = 2f,
        ) = QuickTools.opensOnLongPress(true, fingerDrawing, pointers, ms, moved, slopPx = 20f)
        assertTrue(lp())
        assertFalse(lp(fingerDrawing = true))
        assertFalse(lp(pointers = 2))
        assertFalse(lp(ms = 300))
        assertFalse(lp(moved = 40f))
    }

    @Test
    fun `size scale is perceptual and round-trips`() {
        assertEquals(0f, BrushSizeScale.toSlider(1f), 1e-5f)
        assertEquals(1f, BrushSizeScale.toSlider(400f), 1e-5f)
        assertTrue(BrushSizeScale.toSlider(20f) > 0.2f) // small sizes get a big share of the slider
        for (s in listOf(1f, 6f, 40f, 150f, 400f)) {
            assertEquals(s, BrushSizeScale.fromSlider(BrushSizeScale.toSlider(s)), 0.01f)
        }
    }
}
