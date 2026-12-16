package com.traceflow.core.domain

import com.traceflow.core.domain.model.LayerTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** QA (tester) edge cases for P1-02, P1-03, P1-06 and P1-10 pure logic. See docs/qa/. */
class QaPhase1DomainTest {
    // ------------------------------------------------------------ P1-02

    @Test
    fun `P1-02 the domain module has no Android classes on its classpath`() {
        for (name in listOf("android.graphics.Bitmap", "android.content.Context", "android.util.Log")) {
            try {
                Class.forName(name)
                fail("$name is reachable from :core:domain")
            } catch (expected: ClassNotFoundException) {
                // pure Kotlin/JVM, as required
            }
        }
    }

    // ------------------------------------------------------------ P1-03

    @Test
    fun `P1-03 a two-finger move of a small fitted image keeps its size`() {
        // A 32 px sticker or a 1 px image fitted on a 2048 canvas needs a scale above MAX_SCALE.
        for (side in listOf(1, 32)) {
            val fit = LayerTransform.fitCenter(side, side, 2048, 2048)
            // TransformController.pinched always calls scaledAbout, even for a pure move (factor 1).
            val moved = fit.translated(10f, 0f).scaledAbout(1f, 1034f, 1024f)
            assertEquals("${side}px image jumped in size on a plain move", fit.scale, moved.scale, fit.scale * 1e-4f)
        }
    }

    @Test
    fun `P1-03 retest an out-of-range fitted scale can shrink and grow back but not beyond`() {
        val fit = LayerTransform.fitCenter(32, 32, 2048, 2048)
        assertEquals(64f, fit.scale, 1e-3f)
        assertEquals(64f, fit.scaledAbout(3f, 0f, 0f).scale, 1e-3f)
        val half = fit.scaledAbout(0.5f, 1024f, 1024f)
        assertEquals(32f, half.scale, 1e-3f)
        // From a gesture that starts at 32 the limit is MAX_SCALE again.
        assertEquals(LayerTransform.MAX_SCALE, half.scaledAbout(2f, 1024f, 1024f).scale, 1e-3f)
        val normal = LayerTransform(10f, 10f, 1f)
        assertEquals(LayerTransform.MAX_SCALE, normal.scaledAbout(1000f, 0f, 0f).scale, 1e-3f)
        assertEquals(LayerTransform.MIN_SCALE, normal.scaledAbout(1e-6f, 0f, 0f).scale, 1e-6f)
    }

    @Test
    fun `P1-03 rotation stays normalised after many turns`() {
        var t = LayerTransform(50f, 50f, 1f)
        repeat(100) { t = t.rotatedAbout(37f, 50f, 50f) }
        assertTrue(t.rotation > -180f && t.rotation <= 180f)
        assertEquals(LayerTransform.normalize(3700f), t.rotation, 1e-2f)
    }

    @Test
    fun `P1-03 double flip in both axes is the identity picture`() {
        val t = LayerTransform(100f, 80f, 2f, rotation = 30f)
        val back = t.flippedHorizontally().flippedVertically().flippedHorizontally().flippedVertically()
        val a = t.affine(40, 20)
        val b = back.affine(40, 20)
        for (i in a.indices) assertEquals(a[i], b[i], 1e-3f)
    }

    // ------------------------------------------------------------ P1-06

    @Test
    fun `P1-06 trace a photo always leaves room for the reference, its original and the ink layer`() {
        val mb = 1024L * 1024
        val photos = listOf(2560 to 1920, 1920 to 2560, 2560 to 2560, 2560 to 1440, 2560 to 640)
        for (heap in listOf(192L, 256L, 384L, 512L, 1024L)) {
            val budget = MemoryBudget(heap * mb)
            for ((pw, ph) in photos) {
                val (w, h) = budget.largestFitting(pw, ph)
                val layerPixels = w.toLong() * h
                // Same rule as Editor.sourceSlots: the original is kept at the decoded photo size.
                val originalSlots = ((pw.toLong() * ph + layerPixels - 1) / layerPixels).toInt()
                val needed = 1 + originalSlots + 1
                assertTrue(
                    "heap ${heap}MB photo ${pw}x$ph canvas ${w}x$h needs $needed of ${budget.maxLayers(w, h)}",
                    needed <= budget.maxLayers(w, h),
                )
            }
        }
    }

    @Test
    fun `P1-06 every canvas preset that fits keeps its worst case inside the heap`() {
        val mb = 1024L * 1024
        for (heap in listOf(256L, 512L, 1024L)) {
            val budget = MemoryBudget(heap * mb)
            for (p in com.traceflow.core.domain.model.CANVAS_PRESETS) {
                if (!budget.fits(p.width, p.height)) continue
                assertTrue(budget.worstCaseBytes(p.width, p.height) <= heap * mb)
                assertTrue(budget.maxLayers(p.width, p.height) in MemoryBudget.MIN_LAYERS..MemoryBudget.MAX_LAYERS)
            }
        }
    }

    // ------------------------------------------------------------ P1-10

    @Test
    fun `P1-10 a perfectly diagonal drag still locks to one axis`() {
        assertEquals(PuckMath.Axis.VERTICAL, PuckMath.lockAxis(20f, 20f, 8f))
        assertEquals(PuckMath.Axis.VERTICAL, PuckMath.lockAxis(-20f, 20f, 8f))
        assertEquals(PuckMath.Axis.HORIZONTAL, PuckMath.lockAxis(-21f, 20f, 8f))
        assertEquals(PuckMath.Axis.NONE, PuckMath.lockAxis(7.9f, -7.9f, 8f))
    }

    @Test
    fun `P1-10 size and opacity stay in range for any drag`() {
        for (dy in listOf(-1e6f, -1000f, 0f, 1000f, 1e6f)) {
            val s = PuckMath.dragSize(12f, dy, 320f)
            assertTrue("size $s for dy $dy", s in PuckMath.MIN_SIZE..PuckMath.MAX_SIZE)
        }
        for (dx in listOf(-1e6f, -100f, 0f, 100f, 1e6f)) {
            val o = PuckMath.dragOpacity(0.5f, dx, 320f)
            assertTrue("opacity $o for dx $dx", o in PuckMath.MIN_OPACITY..1f)
        }
        assertEquals(12f, PuckMath.dragSize(12f, -50f, 0f), 0f)
        assertEquals(PuckMath.MAX_SIZE, PuckMath.fractionToSize(PuckMath.sizeToFraction(PuckMath.MAX_SIZE)), 1e-3f)
        assertEquals(PuckMath.MIN_SIZE, PuckMath.fractionToSize(PuckMath.sizeToFraction(0f)), 1e-3f)
    }
}
