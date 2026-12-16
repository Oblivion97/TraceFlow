package com.traceflow.core.domain

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.PressureCurveKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2-02: per-brush size memory and pressure curves. */
class BrushSettingsTest {
    @Test
    fun `each brush remembers its own size`() {
        val s = AppSettings().withBrushSize(BrushKind.PEN, 30f).withBrushSize(BrushKind.MARKER, 80f)
        assertEquals(30f, s.sizeFor(BrushKind.PEN), 0f)
        assertEquals(80f, s.sizeFor(BrushKind.MARKER), 0f)
        assertEquals(AppSettings.DEFAULT_BRUSH_SIZES.getValue(BrushKind.PENCIL), s.sizeFor(BrushKind.PENCIL), 0f)
    }

    @Test
    fun `remembered sizes are clamped`() {
        assertEquals(400f, AppSettings().withBrushSize(BrushKind.PEN, 5000f).sizeFor(BrushKind.PEN), 0f)
        assertEquals(1f, AppSettings().withBrushSize(BrushKind.PEN, -3f).sizeFor(BrushKind.PEN), 0f)
    }

    @Test
    fun `soft is thicker and firm is thinner than linear at medium pressure`() {
        fun w(c: PressureCurveKind) = PressureCurve.width(10f, 0.5f, gamma = c.gamma)
        assertTrue(w(PressureCurveKind.SOFT) > w(PressureCurveKind.LINEAR))
        assertTrue(w(PressureCurveKind.FIRM) < w(PressureCurveKind.LINEAR))
    }

    @Test
    fun `every curve reaches full width at full pressure and stays monotonic`() {
        for (c in PressureCurveKind.entries) {
            assertEquals(10f, PressureCurve.width(10f, 1f, gamma = c.gamma), 0.001f)
            var last = 0f
            for (i in 0..20) {
                val w = PressureCurve.width(10f, i / 20f, gamma = c.gamma)
                assertTrue("$c not monotonic", w >= last)
                last = w
            }
        }
    }
}
