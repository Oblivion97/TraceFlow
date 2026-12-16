package com.traceflow.core.domain

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class FlowMathTest {
    @Test
    fun `full flow keeps the classic solid line`() {
        assertFalse(FlowMath.usesStamps(BrushKind.PEN, 1f))
        assertTrue(FlowMath.usesStamps(BrushKind.PEN, 0.4f))
        assertTrue(FlowMath.usesStamps(BrushKind.ERASER, 0.4f))
        assertFalse(FlowMath.usesStamps(BrushKind.AIRBRUSH, 0.4f)) // airbrush has its own dabs
    }

    @Test
    fun `one pass lays down about the flow amount`() {
        for (flow in listOf(0.1f, 0.3f, 0.6f)) {
            val d = 20f
            val step = FlowMath.step(d)
            val a = FlowMath.stampAlpha(flow, d, step)
            val stampsOverAPoint = (d / step).toInt()
            val coverage = 1f - (1f - a).toDouble().pow(stampsOverAPoint.toDouble()).toFloat()
            assertEquals("flow $flow", flow, coverage, 0.02f)
        }
    }

    @Test
    fun `passing again builds the tone up`() {
        assertEquals(0.3f, FlowMath.coverageAfter(0.3f, 1), 1e-5f)
        assertTrue(FlowMath.coverageAfter(0.3f, 2) > FlowMath.coverageAfter(0.3f, 1))
        assertEquals(0.51f, FlowMath.coverageAfter(0.3f, 2), 1e-3f)
    }

    @Test
    fun `thin lines don't explode into thousands of stamps`() {
        assertEquals(FlowMath.MIN_STEP_PX, FlowMath.step(1f), 0f)
        assertEquals(2f, FlowMath.step(20f), 1e-5f)
    }

    @Test
    fun `flow is remembered per brush and clamped`() {
        val s = AppSettings().withBrushFlow(BrushKind.PENCIL, 0.3f).withBrushFlow(BrushKind.PEN, 9f)
        assertEquals(0.3f, s.flowFor(BrushKind.PENCIL), 0f)
        assertEquals(1f, s.flowFor(BrushKind.PEN), 0f)
        assertEquals(1f, s.flowFor(BrushKind.MARKER), 0f) // untouched brushes keep full ink
        assertEquals(AppSettings.MIN_FLOW, AppSettings().withBrushFlow(BrushKind.PEN, 0f).flowFor(BrushKind.PEN), 0f)
    }

    @Test
    fun `stacked tap stamps add up to the flow amount`() {
        assertEquals(0.3f, FlowMath.tapStampAlpha(0.3f, 1), 1e-5f)
        val a = FlowMath.tapStampAlpha(0.3f, 4)
        assertEquals(0.3f, 1f - (1f - a).toDouble().pow(4.0).toFloat(), 1e-4f)
    }
}
