package com.traceflow.core.domain

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.roundToInt

/** QA (tester) checks for B-01 flow maths and per-brush flow memory. */
class QaB01FlowMathTest {
    private fun onePass(
        flow: Float,
        d: Float,
        quantize: Boolean,
    ): Float {
        val step = FlowMath.step(d)
        var a = FlowMath.stampAlpha(flow, d, step)
        // The engine stores stamp alpha as 1..255.
        if (quantize) a = (a * 255f).roundToInt().coerceIn(1, 255) / 255f
        val n = (d / step).coerceAtLeast(1f)
        return 1f - (1f - a).toDouble().pow(n.toDouble()).toFloat()
    }

    @Test
    fun `solid threshold - 0_995 and up is solid, below is stamped, airbrush never stamped`() {
        assertFalse(FlowMath.usesStamps(BrushKind.PENCIL, 0.995f))
        assertTrue(FlowMath.usesStamps(BrushKind.PENCIL, 0.994f))
        assertTrue(FlowMath.usesStamps(BrushKind.MARKER, AppSettings.MIN_FLOW))
        for (f in listOf(0f, 0.05f, 0.5f, 1f)) assertFalse(FlowMath.usesStamps(BrushKind.AIRBRUSH, f))
    }

    @Test
    fun `one pass is about the flow for every size from 1 to 400 px`() {
        for (d in listOf(1f, 2f, 4.8f, 5f, 12f, 60f, 400f)) {
            for (flow in listOf(0.1f, 0.3f, 0.7f, 0.99f)) {
                assertEquals("d=$d flow=$flow", flow, onePass(flow, d, quantize = false), 0.01f)
            }
        }
    }

    @Test
    fun `8-bit stamp alpha keeps one pass within 25 percent of flow even at minimum flow`() {
        for (d in listOf(1f, 12f, 400f)) {
            for (flow in listOf(AppSettings.MIN_FLOW, 0.1f, 0.3f)) {
                val got = onePass(flow, d, quantize = true)
                assertEquals("d=$d flow=$flow got=$got", flow, got, flow * 0.25f)
            }
        }
    }

    @Test
    fun `stamp alpha stays in 0 to 1 for out-of-range input`() {
        for (f in listOf(-1f, 0f, 1f, 2f)) {
            val a = FlowMath.stampAlpha(f, 10f, 1f)
            assertTrue("flow $f -> $a", a in 0f..1f)
        }
        assertEquals(1f, FlowMath.stampAlpha(1f, 10f, 1f), 0f)
        // A stamp narrower than its step: one stamp per spot, so it carries the whole flow.
        assertEquals(0.3f, FlowMath.stampAlpha(0.3f, 0.1f, FlowMath.step(0.1f)), 1e-5f)
    }

    @Test
    fun `step never drops below the floor, so stamps per pixel are bounded`() {
        for (d in listOf(0f, 0.01f, 0.1f, 1f, 4.99f)) assertEquals(FlowMath.MIN_STEP_PX, FlowMath.step(d), 0f)
        assertEquals(40f, FlowMath.step(400f), 1e-4f)
    }

    @Test
    fun `build-up approaches full coverage and never exceeds it`() {
        var prev = 0f
        for (n in 1..50) {
            val c = FlowMath.coverageAfter(0.05f, n)
            assertTrue(c > prev && c <= 1f)
            prev = c
        }
        assertEquals(1f, FlowMath.coverageAfter(1f, 1), 0f)
    }

    @Test
    fun `old settings without flows give full flow for every brush`() {
        val s = AppSettings().sanitized()
        for (k in BrushKind.entries) assertEquals(1f, s.flowFor(k), 0f)
    }

    @Test
    fun `sanitized clamps hand-edited flows`() {
        val s =
            AppSettings(brushFlows = mapOf(BrushKind.PEN to -3f, BrushKind.PENCIL to 7f, BrushKind.MARKER to 0.4f))
                .sanitized()
        assertEquals(AppSettings.MIN_FLOW, s.flowFor(BrushKind.PEN), 0f)
        assertEquals(1f, s.flowFor(BrushKind.PENCIL), 0f)
        assertEquals(0.4f, s.flowFor(BrushKind.MARKER), 0f)
    }

    @Test
    fun `NaN flow from a broken file never turns a brush into stamps`() {
        val s = AppSettings(brushFlows = mapOf(BrushKind.PEN to Float.NaN)).sanitized()
        // Either clamped to a real value or treated as solid; never a NaN stamp alpha.
        val f = s.flowFor(BrushKind.PEN)
        assertTrue("flow $f", f.isNaN() && !FlowMath.usesStamps(BrushKind.PEN, f) || f in AppSettings.MIN_FLOW..1f)
    }

    @Test
    fun `flow memory is per brush and independent of size memory`() {
        val s =
            AppSettings()
                .withBrushSize(BrushKind.PENCIL, 30f)
                .withBrushFlow(BrushKind.PENCIL, 0.2f)
                .withBrushFlow(BrushKind.ERASER, 0.5f)
        assertEquals(30f, s.sizeFor(BrushKind.PENCIL), 0f)
        assertEquals(0.2f, s.flowFor(BrushKind.PENCIL), 0f)
        assertEquals(0.5f, s.flowFor(BrushKind.ERASER), 0f)
        assertEquals(1f, s.flowFor(BrushKind.PEN), 0f)
        assertEquals(s, s.sanitized().let { s.copy(brushSizes = it.brushSizes) })
    }
}
