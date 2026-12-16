package com.traceflow.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Popup menus over the canvas are real glass: more see-through than the frosted fallback, but tinted
 * more than side panels so menu text stays readable over a busy drawing.
 */
class GlassMenuTintTest {
    @Test
    fun `menu glass sits between panel glass and frost in both themes`() {
        for (p in listOf(DarkPalette, LightPalette)) {
            val menu = p.GlassMenuTint.alpha
            assertTrue("menu tint must show the canvas through it", menu < p.GlassFrost.alpha)
            assertTrue("menu tint must be stronger than panel glass", menu > p.GlassTint.alpha)
        }
    }
}
