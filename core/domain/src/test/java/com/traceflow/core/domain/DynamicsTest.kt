package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.DynamicsCurve
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow

/** B-02: pressure curves, speed thinning, taper and tilt maths. */
class DynamicsTest {
    private val pressures = (0..20).map { it / 20f }

    // ------------------------------------------------------------ curves

    @Test
    fun `a flat curve ignores pressure`() {
        for (p in pressures) assertEquals(1f, DynamicsCurve.FLAT.at(p), 0f)
        assertTrue(DynamicsCurve.FLAT.isFlat)
    }

    @Test
    fun `a ramp runs from its minimum at no pressure to 1 at full pressure, rising all the way`() {
        val c = DynamicsCurve.ramp(0.3f)
        assertEquals(0.3f, c.at(0f), 1e-6f)
        assertEquals(1f, c.at(1f), 0f)
        pressures.zipWithNext().forEach { (a, b) -> assertTrue("rises at $a", c.at(b) > c.at(a)) }
        // Out-of-range pressure is clamped.
        assertEquals(0.3f, c.at(-1f), 1e-6f)
        assertEquals(1f, c.at(3f), 0f)
    }

    @Test
    fun `gamma and the app's Soft and Firm setting shape the middle, never the ends`() {
        val c = DynamicsCurve.ramp(0f, gamma = 2f)
        assertEquals(0.25f, c.at(0.5f), 1e-6f)
        val firm = c.at(0.5f, PressureCurveKind.FIRM.gamma)
        val soft = c.at(0.5f, PressureCurveKind.SOFT.gamma)
        assertTrue("firm needs more pressure: $firm < $soft", firm < soft)
        assertEquals(1f, c.at(1f, PressureCurveKind.FIRM.gamma), 0f)
        assertEquals(0f, c.at(0f, PressureCurveKind.SOFT.gamma), 0f)
    }

    @Test
    fun `the pen's size curve is exactly the width it always had`() {
        val size = BrushDynamics.forKind(BrushKind.PEN).size
        for (k in PressureCurveKind.entries) {
            for (p in pressures) {
                val old = PressureCurve.width(12f, p, minRatio = 0.1f, gamma = k.gamma)
                assertEquals("p=$p $k", old, (12f * size.at(p, k.gamma)).coerceAtLeast(0.5f), 0f)
            }
        }
    }

    @Test
    fun `size, flow and opacity are separate curves per brush`() {
        val pen = BrushDynamics.forKind(BrushKind.PEN)
        assertFalse("pen size follows pressure", pen.size.isFlat)
        assertTrue("pen flow is flat (solid, low-latency line)", pen.flow.isFlat)
        assertTrue("pen opacity is flat", pen.opacity.isFlat)

        val pencil = BrushDynamics.forKind(BrushKind.PENCIL)
        assertFalse(pencil.size.isFlat)
        assertFalse("pencil pales with a light touch", pencil.opacity.isFlat)
        assertTrue(pencil.flow.isFlat)
        assertTrue("light pencil is paler", pencil.opacity.at(0.2f) < pencil.opacity.at(1f))

        val air = BrushDynamics.forKind(BrushKind.AIRBRUSH)
        assertTrue(air.size.isFlat)
        assertFalse("airbrush pressure sets its flow", air.flow.isFlat)

        assertTrue(
            BrushDynamics.forKind(BrushKind.MARKER).let { it.size.isFlat && it.flow.isFlat && it.opacity.isFlat },
        )
        assertEquals(0.5f, BrushDynamics.forKind(BrushKind.ERASER).size.at(0f), 1e-6f)
    }

    @Test
    fun `the airbrush flow curve is its old 10 + 45 x pressure alpha`() {
        val flow = BrushDynamics.forKind(BrushKind.AIRBRUSH).flow
        for (p in pressures) {
            assertEquals("p=$p", 10f + 45f * p, BrushDynamics.AIRBRUSH_MAX_ALPHA * flow.at(p), 1e-3f)
        }
    }

    @Test
    fun `a pressure flow curve makes a brush stamp even at full flow, never the airbrush`() {
        val withFlow = BrushDynamics(flow = DynamicsCurve.ramp(0.2f))
        assertTrue(FlowMath.usesStamps(BrushKind.PEN, 1f, withFlow))
        assertFalse(FlowMath.usesStamps(BrushKind.PEN, 1f, BrushDynamics()))
        assertFalse(FlowMath.usesStamps(BrushKind.AIRBRUSH, 1f, withFlow))
        assertTrue(FlowMath.usesStamps(BrushKind.PENCIL, 0.3f, BrushDynamics()))
        for (k in BrushKind.entries) {
            assertFalse("$k default at full flow keeps its line", FlowMath.usesStamps(k, 1f, BrushDynamics.forKind(k)))
        }
    }

    @Test
    fun `switching brush kind switches to that brush's dynamics unless overridden`() {
        val pen = BrushSettings(kind = BrushKind.PEN)
        assertEquals(BrushDynamics.forKind(BrushKind.PENCIL), pen.copy(kind = BrushKind.PENCIL).effectiveDynamics)
        val custom = BrushDynamics(taperIn = 2f)
        assertEquals(custom, pen.copy(dynamics = custom, kind = BrushKind.MARKER).effectiveDynamics)
    }

    // ------------------------------------------------------------ speed

    @Test
    fun `speed follows the pen smoothly and ignores samples without a time step`() {
        assertEquals(1.5f, DynamicsMath.nextSpeed(1.5f, 40f, 0L), 0f)
        assertEquals(1.5f, DynamicsMath.nextSpeed(1.5f, 40f, -3L), 0f)
        var s = 0f
        repeat(40) { s = DynamicsMath.nextSpeed(s, 20f, 4L) } // 5 px/ms
        assertEquals(5f, s, 0.01f)
        // One jittery sample moves it only part of the way.
        val jump = DynamicsMath.nextSpeed(1f, 100f, 4L)
        assertTrue(jump in 1f..25f)
        assertEquals(1f + (25f - 1f) * DynamicsMath.SPEED_FOLLOW, jump, 1e-4f)
    }

    @Test
    fun `fast flicks get thinner, slow strokes and handwriting keep their width`() {
        val thin = 0.3f
        assertEquals(1f, DynamicsMath.speedFactor(0f, thin), 0f)
        assertEquals(1f, DynamicsMath.speedFactor(DynamicsMath.SLOW_PX_PER_MS, thin), 0f)
        assertEquals(0.7f, DynamicsMath.speedFactor(DynamicsMath.FAST_PX_PER_MS, thin), 1e-6f)
        assertEquals(0.7f, DynamicsMath.speedFactor(50f, thin), 1e-6f)
        val speeds = (0..40).map { it * 0.25f }
        speeds.zipWithNext().forEach { (a, b) ->
            assertTrue(
                "never wider when faster",
                DynamicsMath.speedFactor(b, thin) <= DynamicsMath.speedFactor(a, thin),
            )
        }
        assertEquals("no thinning set", 1f, DynamicsMath.speedFactor(50f, 0f), 0f)
    }

    // ------------------------------------------------------------ taper

    @Test
    fun `taper runs from the tip width at the end to full width one taper length in`() {
        assertEquals(0.2f, DynamicsMath.taper(0f, 30f, 0.2f), 1e-6f)
        assertEquals(1f, DynamicsMath.taper(30f, 30f, 0.2f), 0f)
        assertEquals(1f, DynamicsMath.taper(100f, 30f, 0.2f), 0f)
        val d = (0..30).map { it.toFloat() }
        d.zipWithNext().forEach {
                (a, b) ->
            assertTrue(DynamicsMath.taper(b, 30f, 0.2f) > DynamicsMath.taper(a, 30f, 0.2f))
        }
        assertEquals("no taper", 1f, DynamicsMath.taper(0f, 0f, 0.2f), 0f)
    }

    @Test
    fun `short strokes get a shallower taper and a tap none`() {
        assertEquals(0f, DynamicsMath.taperDepth(0f, 20f, 20f), 0f)
        assertEquals(0.5f, DynamicsMath.taperDepth(20f, 20f, 20f), 1e-6f)
        assertEquals(1f, DynamicsMath.taperDepth(200f, 20f, 20f), 0f)
        assertEquals(1f, DynamicsMath.taper(0f, 30f, 0.2f, depth = 0f), 0f)
        assertEquals(0.6f, DynamicsMath.taper(0f, 30f, 0.2f, depth = 0.5f), 1e-6f)
    }

    // ------------------------------------------------------------ tilt

    @Test
    fun `no reported tilt changes nothing`() {
        assertEquals(1f, DynamicsMath.tiltSizeFactor(0f, 1.5f), 0f)
        assertEquals(1f, DynamicsMath.tiltAspect(0f, 0.6f), 0f)
        assertEquals(0f, DynamicsMath.tiltAmount(0f), 0f)
    }

    @Test
    fun `a pen at a normal writing angle counts as upright, one on its side broadens and flattens`() {
        assertEquals(1f, DynamicsMath.tiltSizeFactor(0.6f, 1.5f), 0f)
        assertEquals(2.5f, DynamicsMath.tiltSizeFactor((PI / 2).toFloat(), 1.5f), 1e-6f)
        assertEquals(0.4f, DynamicsMath.tiltAspect((PI / 2).toFloat(), 0.6f), 1e-6f)
        val tilts = (0..30).map { it * 0.05f }
        tilts.zipWithNext().forEach { (a, b) ->
            assertTrue(DynamicsMath.tiltSizeFactor(b, 1f) >= DynamicsMath.tiltSizeFactor(a, 1f))
        }
        assertEquals("tilt ignored without gain", 1f, DynamicsMath.tiltSizeFactor(1.5f, 0f), 0f)
    }

    @Test
    fun `pen orientation becomes a canvas direction, following the canvas rotation`() {
        assertEquals("pointing right", 0f, DynamicsMath.canvasAzimuth((PI / 2).toFloat(), 0f), 1e-6f)
        assertEquals("pointing up", (-PI / 2).toFloat(), DynamicsMath.canvasAzimuth(0f, 0f), 1e-6f)
        // Canvas turned 90° clockwise on screen: pointing right on screen is pointing up the canvas.
        assertEquals((-PI / 2).toFloat(), DynamicsMath.canvasAzimuth((PI / 2).toFloat(), (PI / 2).toFloat()), 1e-6f)
        for (o in listOf(-3f, -1f, 0f, 2f, 3.1f)) {
            val a = DynamicsMath.canvasAzimuth(o, 2.5f)
            assertTrue("$a in range", a > -PI && a <= PI)
        }
    }

    @Test
    fun `the stabilizer keeps tilt and direction`() {
        val s = Stabilizer(5)
        s.add(StrokePoint(0f, 0f, 1f, tilt = 1f, azimuth = 0.5f))
        val p = s.add(StrokePoint(10f, 0f, 1f, tilt = 1.2f, azimuth = 0.7f))
        assertEquals(1.2f, p.tilt, 0f)
        assertEquals(0.7f, p.azimuth, 0f)
        val tail = s.finish(StrokePoint(30f, 0f, 1f, tilt = 1.3f, azimuth = 0.9f))
        assertTrue(tail.all { it.azimuth == 0.9f && it.tilt == 1.3f })
    }

    // ------------------------------------------------------------ stamps resized by taper

    @Test
    fun `a stamp resized in place keeps the pass's coverage`() {
        val a = 40
        assertEquals(a, FlowMath.resizedStampAlpha(a, 5f, 5f))
        assertEquals(255, FlowMath.resizedStampAlpha(255, 10f, 2f))
        val smaller = FlowMath.resizedStampAlpha(a, 10f, 5f)
        // Half the radius: half as many overlaps, so each must cover as much as two did.
        val expected = 1.0 - (1.0 - a / 255.0).pow(2.0)
        assertEquals(expected, smaller / 255.0, 1.0 / 255)
        assertTrue(FlowMath.resizedStampAlpha(a, 5f, 10f) < a)
    }
}
