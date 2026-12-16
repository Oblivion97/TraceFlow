package com.traceflow

import com.traceflow.core.domain.DynamicsMath
import com.traceflow.core.domain.FlowMath
import com.traceflow.core.domain.PressureCurve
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
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * QA (tester) B-02 Dynamics: pure-Kotlin checks of the pressure / speed / taper / tilt maths and of
 * "existing drawings unaffected" (the brushes' default dynamics reproduce the pre-B-02 formulas).
 * JVM only, no device. See docs/qa/B-02.md.
 */
class QaB02DynamicsMathTest {
    private val pressures = (0..20).map { it / 20f }
    private val gammas = PressureCurveKind.entries.map { it.gamma }

    // ------------------------------------------------------------ AC1: three separate pressure curves

    @Test
    fun `every curve hits min at zero and exactly max at full pressure, for every app pressure setting`() {
        val curves =
            listOf(
                DynamicsCurve.ramp(0.1f),
                DynamicsCurve.ramp(0.35f, gamma = 2f),
                DynamicsCurve(min = 0.2f, max = 0.8f, gamma = 0.5f),
            )
        for (c in curves) {
            for (g in gammas) {
                assertEquals(c.min, c.at(0f, g), 1e-6f)
                assertEquals(c.max, c.at(1f, g), 0f)
            }
        }
    }

    @Test
    fun `curves are monotonic and clamp pressure outside 0 to 1`() {
        val c = DynamicsCurve.ramp(0.25f, gamma = 1.4f)
        for (g in gammas) {
            pressures.map { c.at(it, g) }.zipWithNext().forEach { (a, b) -> assertTrue("$a then $b", b >= a) }
        }
        assertEquals(c.at(1f), c.at(1.7f), 0f) // some pens report a little over 1
        assertEquals(c.at(0f), c.at(-0.2f), 0f)
    }

    @Test
    fun `a flat curve ignores pressure`() {
        for (p in pressures) assertEquals(1f, DynamicsCurve.FLAT.at(p, 1.7f), 0f)
        assertTrue(DynamicsCurve.FLAT.isFlat)
        assertFalse(DynamicsCurve.ramp(0.5f).isFlat)
    }

    @Test
    fun `size flow and opacity are independent curves on one brush`() {
        val d =
            BrushDynamics(
                size = DynamicsCurve.ramp(0.1f),
                flow = DynamicsCurve.ramp(0.5f),
                opacity = DynamicsCurve.ramp(0.9f),
            )
        assertEquals(0.1f + 0.9f * 0.5f, d.size.at(0.5f), 1e-5f)
        assertEquals(0.5f + 0.5f * 0.5f, d.flow.at(0.5f), 1e-5f)
        assertEquals(0.9f + 0.1f * 0.5f, d.opacity.at(0.5f), 1e-5f)
    }

    // ------------------------------------------------------------ AC8: existing drawings unaffected

    @Test
    fun `pen pencil and eraser widths match the pre-B-02 pressure formula exactly`() {
        val size = 24f
        val cases =
            listOf(
                Triple(BrushKind.PEN, size, 0.1f),
                Triple(BrushKind.PENCIL, size * 0.6f, 0.35f),
                Triple(BrushKind.ERASER, size, 0.5f),
            )
        for ((kind, base, minRatio) in cases) {
            val curve = BrushDynamics.forKind(kind).size
            for (g in gammas) {
                for (p in pressures) {
                    val old = PressureCurve.width(base, p, minRatio = minRatio, gamma = g)
                    val now = maxOf(0.5f, base * curve.at(p, g))
                    assertEquals("$kind p=$p g=$g", old, now, 1e-3f)
                }
            }
        }
    }

    @Test
    fun `marker has no dynamics at all`() {
        assertEquals(BrushDynamics(), BrushDynamics.forKind(BrushKind.MARKER))
    }

    @Test
    fun `airbrush alpha matches the old 10 + 45 x pressure formula to within float rounding`() {
        // Float rounding at exact .5 boundaries (e.g. p 0.9 gives 50 instead of 51) is one alpha
        // level on a soft dab: invisible, logged as an observation in docs/qa/B-02.md.
        val d = BrushDynamics.forKind(BrushKind.AIRBRUSH)
        for (g in gammas) {
            for (p in pressures) {
                val old = (10 + 45 * p.toDouble().pow(g.toDouble()).toFloat()).roundToInt()
                val now = (BrushDynamics.AIRBRUSH_MAX_ALPHA * d.flow.at(p, g) * d.opacity.at(p, g)).roundToInt()
                assertTrue("p=$p g=$g old $old now $now", abs(old - now) <= 1)
            }
        }
    }

    @Test
    fun `no default brush tapers, so signed-off stroke ends are unchanged`() {
        for (k in BrushKind.entries) assertFalse("$k", BrushDynamics.forKind(k).hasTaper)
    }

    @Test
    fun `switching brush kind never carries the old brush's dynamics`() {
        val pencil = BrushSettings(kind = BrushKind.PENCIL)
        val marker = pencil.copy(kind = BrushKind.MARKER)
        assertEquals(BrushDynamics.forKind(BrushKind.MARKER), marker.effectiveDynamics)
    }

    @Test
    fun `solid brushes at flow 100 stay solid (B-01 low-latency path) and a flow curve or low flow means stamps`() {
        for (k in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.ERASER)) {
            assertFalse("$k", FlowMath.usesStamps(k, 1f, BrushDynamics.forKind(k)))
            assertTrue("$k", FlowMath.usesStamps(k, 0.5f, BrushDynamics.forKind(k)))
        }
        assertTrue(FlowMath.usesStamps(BrushKind.PEN, 1f, BrushDynamics(flow = DynamicsCurve.ramp(0.2f))))
        assertFalse(FlowMath.usesStamps(BrushKind.AIRBRUSH, 0.2f, BrushDynamics.forKind(BrushKind.AIRBRUSH)))
    }

    // ------------------------------------------------------------ AC2: speed thinning

    @Test
    fun `speed factor is 1 when slow, 1 - thinning when fast, and monotonic in between`() {
        assertEquals(1f, DynamicsMath.speedFactor(0f, 0.3f), 0f)
        assertEquals(1f, DynamicsMath.speedFactor(DynamicsMath.SLOW_PX_PER_MS, 0.3f), 0f)
        assertEquals(0.7f, DynamicsMath.speedFactor(DynamicsMath.FAST_PX_PER_MS, 0.3f), 1e-6f)
        assertEquals(0.7f, DynamicsMath.speedFactor(100f, 0.3f), 1e-6f)
        (0..100).map { DynamicsMath.speedFactor(it / 10f, 0.3f) }.zipWithNext()
            .forEach { (a, b) -> assertTrue(b <= a) }
    }

    @Test
    fun `speed thinning never makes a negative width, and zero thinning is exactly neutral`() {
        assertTrue(DynamicsMath.speedFactor(100f, 5f) >= 0f)
        assertEquals(1f, DynamicsMath.speedFactor(100f, 0f), 0f)
        assertEquals(1f, DynamicsMath.speedFactor(100f, -1f), 0f)
    }

    @Test
    fun `measured speed ignores samples with no time step and follows the pen smoothly`() {
        assertEquals(3f, DynamicsMath.nextSpeed(3f, 50f, 0L), 0f)
        assertEquals(3f, DynamicsMath.nextSpeed(3f, 50f, -4L), 0f)
        var s = 0f
        repeat(40) { s = DynamicsMath.nextSpeed(s, 40f, 4L) }
        assertEquals(10f, s, 0.01f)
        // One jittery sample cannot pinch the line by itself.
        val one = DynamicsMath.nextSpeed(0f, 80f, 1L)
        assertTrue(DynamicsMath.speedFactor(one, 0.3f) < 1f)
        assertTrue(DynamicsMath.speedFactor(DynamicsMath.nextSpeed(1f, 4f, 4L), 0.3f) == 1f)
    }

    // ------------------------------------------------------------ AC3: taper

    @Test
    fun `taper is the tip at the end, 1 past its length, and rises monotonically`() {
        assertEquals(0.2f, DynamicsMath.taper(0f, 40f, 0.2f), 1e-6f)
        assertEquals(1f, DynamicsMath.taper(40f, 40f, 0.2f), 0f)
        assertEquals(1f, DynamicsMath.taper(400f, 40f, 0.2f), 0f)
        (0..40).map { DynamicsMath.taper(it.toFloat(), 40f, 0.2f) }.zipWithNext()
            .forEach { (a, b) -> assertTrue("$a then $b", b >= a) }
    }

    @Test
    fun `no taper length, tip 1 or depth 0 is exactly neutral`() {
        assertEquals(1f, DynamicsMath.taper(0f, 0f, 0.2f), 0f)
        assertEquals(1f, DynamicsMath.taper(0f, 40f, 1f), 0f)
        assertEquals(1f, DynamicsMath.taper(0f, 40f, 0.2f, depth = 0f), 0f)
    }

    @Test
    fun `short strokes get a shallower taper, a tap none`() {
        assertEquals(0f, DynamicsMath.taperDepth(0f, 20f, 20f), 0f)
        assertEquals(0.5f, DynamicsMath.taperDepth(20f, 20f, 20f), 1e-6f)
        assertEquals(1f, DynamicsMath.taperDepth(400f, 20f, 20f), 0f)
        assertEquals(1f, DynamicsMath.taperDepth(5f, 0f, 0f), 0f)
    }

    @Test
    fun `re-weighted stamp alpha keeps the pass's tone when a stamp shrinks`() {
        // A stamp at half the radius overlaps half as many neighbours, so it needs 1 - (1 - a)^2.
        val a = 60
        val r = FlowMath.resizedStampAlpha(a, 10f, 5f)
        val before = 1 - (1 - a / 255.0).pow(2.0)
        assertEquals(before, r / 255.0, 0.01)
        assertEquals(255, FlowMath.resizedStampAlpha(255, 10f, 2f))
        assertEquals(a, FlowMath.resizedStampAlpha(a, 10f, 0f))
    }

    // ------------------------------------------------------------ AC4: tilt

    @Test
    fun `no reported tilt is exactly neutral for every gain`() {
        for (gain in listOf(0f, 0.6f, 1.5f, 5f)) {
            assertEquals(1f, DynamicsMath.tiltSizeFactor(0f, gain), 0f)
            assertEquals(1f, DynamicsMath.tiltAspect(0f, gain), 0f)
        }
        assertEquals(0f, StrokePoint(1f, 1f, 1f).tilt, 0f)
        assertEquals(0f, StrokePoint(1f, 1f, 1f).azimuth, 0f)
    }

    @Test
    fun `tilt broadens and flattens monotonically, never to nothing`() {
        val tilts = (0..32).map { it * (PI.toFloat() / 2f) / 32f }
        tilts.map { DynamicsMath.tiltSizeFactor(it, 1.5f) }.zipWithNext().forEach { (a, b) -> assertTrue(b >= a) }
        tilts.map { DynamicsMath.tiltAspect(it, 0.6f) }.zipWithNext().forEach { (a, b) -> assertTrue(b <= a) }
        assertEquals(2.5f, DynamicsMath.tiltSizeFactor((PI / 2).toFloat(), 1.5f), 1e-6f)
        assertTrue(DynamicsMath.tiltAspect((PI / 2).toFloat(), 10f) >= 0.1f - 1e-6f)
        // Ordinary writing angles (up to ~40 degrees from upright) leave the mark alone.
        assertEquals(1f, DynamicsMath.tiltSizeFactor(0.69f, 1.5f), 0f)
    }

    @Test
    fun `pen orientation maps to the canvas direction, including a rotated view`() {
        val up = (-PI / 2).toFloat()
        assertEquals(up, DynamicsMath.canvasAzimuth(0f, 0f), 1e-5f) // pointing up the screen
        assertEquals(0f, DynamicsMath.canvasAzimuth((PI / 2).toFloat(), 0f), 1e-5f) // pointing right
        assertEquals(PI.toFloat(), abs(DynamicsMath.canvasAzimuth((-PI / 2).toFloat(), 0f)), 1e-5f) // left
        // Canvas turned 90 degrees clockwise on screen: "up the screen" is canvas -x (pi).
        assertEquals(PI.toFloat(), abs(DynamicsMath.canvasAzimuth(0f, (PI / 2).toFloat())), 1e-5f)
        for (o in -8..8) {
            for (v in -8..8) {
                val a = DynamicsMath.canvasAzimuth(o * 0.4f, v * 0.8f)
                assertTrue("$a in range", a > -PI.toFloat() - 1e-5f && a <= PI.toFloat() + 1e-5f)
            }
        }
    }

    // ------------------------------------------------------------ non-negotiables (static checks)

    private fun root(): File {
        var d: File? = File("").absoluteFile
        while (d != null && !File(d, "settings.gradle.kts").exists()) d = d.parentFile
        return requireNotNull(d) { "project root not found" }
    }

    @Test
    fun `domain stays pure Kotlin and the manifest imports nothing from android`() {
        val domain = File(root(), "core/domain/src/main")
        val offenders =
            domain.walkTopDown().filter { it.extension == "kt" }
                .filter { f -> f.readLines().any { it.trim().startsWith("import android") } }.toList()
        assertTrue("android imports in domain: $offenders", offenders.isEmpty())
        val manifest = File(root(), "core/data/src/main/java/com/traceflow/core/data/ProjectManifest.kt")
        assertFalse(manifest.readText().contains("import android"))
    }

    @Test
    fun `no double-bang in the B-02 files`() {
        val files =
            listOf(
                "core/domain/src/main/java/com/traceflow/core/domain/DynamicsMath.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/model/BrushDynamics.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/FlowMath.kt",
                "core/engine/src/main/java/com/traceflow/core/engine/BrushEngine.kt",
                "core/engine/src/main/java/com/traceflow/core/engine/Editor.kt",
                "feature/canvas/src/main/java/com/traceflow/feature/canvas/DrawingView.kt",
            )
        for (f in files) assertFalse(f, File(root(), f).readText().contains("!!"))
    }
}
