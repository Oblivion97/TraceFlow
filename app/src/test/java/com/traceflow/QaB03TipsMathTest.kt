package com.traceflow

import com.traceflow.core.domain.FlowMath
import com.traceflow.core.domain.JitterMath
import com.traceflow.core.domain.PaperTexture
import com.traceflow.core.domain.TipShapes
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * QA (tester) B-03 Tips and paper grain: pure-Kotlin checks of the seeded jitter sequence, the procedural
 * tip and grain images, and "classic brushes unchanged" at the domain level. JVM only, no device.
 * See docs/qa/B-03.md.
 */
class QaB03TipsMathTest {
    // ------------------------------------------------------------ AC3: seeded jitter

    @Test
    fun `the jitter sequence is a pure function of seed, index and channel`() {
        val seed = JitterMath.seed(12.5f, 40f, 0.7f)
        assertEquals(seed, JitterMath.seed(12.5f, 40f, 0.7f))
        val first = (0 until 500).map { JitterMath.unit(seed, it, JitterMath.SIZE) }
        // Ask in a different order, interleaved with other channels and seeds: no hidden state.
        val other = JitterMath.seed(1f, 2f, 3f)
        val again =
            (499 downTo 0).map {
                JitterMath.unit(other, it, JitterMath.ANGLE)
                JitterMath.unit(seed, it, JitterMath.SIZE)
            }.reversed()
        assertEquals(first, again)
    }

    @Test
    fun `jitter values stay in range and are spread out`() {
        val seed = JitterMath.seed(100f, 100f, 1f)
        for (ch in listOf(JitterMath.SIZE, JitterMath.ANGLE, JitterMath.X, JitterMath.Y)) {
            val u = (0 until 4000).map { JitterMath.unit(seed, it, ch) }
            assertTrue(u.all { it >= 0f && it < 1f })
            assertEquals("mean of channel $ch", 0.5, u.average(), 0.03)
            // Ten buckets, each roughly a tenth.
            val hist = IntArray(10).also { h -> u.forEach { h[(it * 10).toInt()]++ } }
            assertTrue("histogram $ch ${hist.toList()}", hist.all { it in 320..480 })
            val s = (0 until 4000).map { JitterMath.signed(seed, it, ch) }
            assertTrue(s.all { it >= -1f && it < 1f })
        }
    }

    @Test
    fun `channels are not copies of each other and neighbouring seeds differ`() {
        val seed = JitterMath.seed(5f, 5f, 0.5f)
        val a = (0 until 200).map { JitterMath.unit(seed, it, JitterMath.X) }
        val b = (0 until 200).map { JitterMath.unit(seed, it, JitterMath.Y) }
        assertNotEquals(a, b)
        // One ulp apart in x is a different stroke.
        assertNotEquals(seed, JitterMath.seed(Math.nextUp(5f), 5f, 0.5f))
        assertNotEquals(seed, JitterMath.seed(5f, 5f, 0.51f))
    }

    @Test
    fun `size, angle and offset respect their limits and are neutral at zero`() {
        val seed = JitterMath.seed(3f, 4f, 1f)
        for (i in 0 until 2000) {
            assertEquals(1f, JitterMath.sizeFactor(seed, i, 0f), 0f)
            assertEquals(0f, JitterMath.angleDegrees(seed, i, 0f), 0f)
            assertEquals(0f, JitterMath.offset(seed, i, JitterMath.X, 0f, 50f), 0f)
            // Negative amounts are treated as none.
            assertEquals(1f, JitterMath.sizeFactor(seed, i, -1f), 0f)
            // Over the maximum: clamped, never a vanishing or negative stamp.
            val k = JitterMath.sizeFactor(seed, i, 5f)
            assertTrue("size factor $k", k >= 0.1f - 1e-6f && k <= 1.9f + 1e-6f)
            val a = JitterMath.angleDegrees(seed, i, 3f)
            assertTrue(abs(a) <= 180f)
            val o = JitterMath.offset(seed, i, JitterMath.Y, 9f, 10f)
            assertTrue(abs(o) <= 20f + 1e-4f)
        }
    }

    // ------------------------------------------------------------ AC1: tips

    @Test
    fun `every tip is generated procedurally at every allowed size, deterministically, inside its circle`() {
        for (tip in BrushTip.entries) {
            for (size in listOf(TipShapes.MIN_SIZE, 16, 33, 64, 128, TipShapes.MAX_SIZE)) {
                val m = TipShapes.mask(tip, size)
                assertEquals(size * size, m.size)
                assertTrue("$tip $size in 0..1", m.all { it in 0f..1f })
                assertTrue("$tip $size draws something", m.any { it > 0.5f })
                assertArrayEquals("$tip $size deterministic", m, TipShapes.mask(tip, size), 0f)
                // Corners (outside the inscribed circle) are empty, so turning never clips.
                assertEquals("$tip $size ink outside its circle", 0f, outsideCircle(m, size), 0f)
            }
        }
    }

    /** The most ink found outside a tip's inscribed circle (plus a pixel of anti-aliasing). */
    private fun outsideCircle(
        m: FloatArray,
        size: Int,
    ): Float {
        var worst = 0f
        for (k in m.indices) {
            val u = (k % size + 0.5f) / size * 2f - 1f
            val v = (k / size + 0.5f) / size * 2f - 1f
            if (sqrt(u * u + v * v) > 1f + 2f / size) worst = maxOf(worst, m[k])
        }
        return worst
    }

    @Test
    fun `tips larger than 256 px or smaller than the minimum are refused`() {
        for (bad in listOf(0, TipShapes.MIN_SIZE - 1, TipShapes.MAX_SIZE + 1, 4096)) {
            val r = runCatching { TipShapes.mask(BrushTip.PENCIL, bad) }
            assertTrue("size $bad refused", r.isFailure)
        }
        assertEquals(256, TipShapes.MAX_SIZE)
    }

    @Test
    fun `flat and bristle are long across x so dragged along x they make a broad band`() {
        val size = 64
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            val m = TipShapes.mask(tip, size)
            // Rows with ink = extent along y; columns with ink = extent along x.
            val alongY = (0 until size).count { j -> (0 until size).any { m[j * size + it] > 0.3f } }
            val alongX = (0 until size).count { i -> (0 until size).any { m[it * size + i] > 0.3f } }
            assertTrue("$tip: rows $alongY vs cols $alongX", alongY > alongX * 2)
        }
    }

    // ------------------------------------------------------------ AC2: grain tile

    @Test
    fun `the paper grain tile is seamless, 256 px, deterministic, and has both fibres and valleys`() {
        val h = PaperTexture.holes()
        val n = PaperTexture.SIZE
        assertEquals(256, n)
        assertArrayEquals(h, PaperTexture.holes(), 0f)
        assertTrue(h.all { it in 0f..1f })
        assertTrue("fibre tops", h.count { it < 0.05f } > n * n / 20)
        assertTrue("valleys", h.count { it > 0.95f } > n * n / 20)
        // Seams: the jump across the wrap is no bigger than a typical jump inside the tile.
        var inside = 0f
        var seam = 0f
        for (j in 0 until n) {
            inside = maxOf(inside, abs(h[j * n + n / 2] - h[j * n + n / 2 - 1]))
            seam = maxOf(seam, abs(h[j * n] - h[j * n + n - 1]))
        }
        for (i in 0 until n) seam = maxOf(seam, abs(h[i] - h[(n - 1) * n + i]))
        assertTrue("seam $seam vs inside $inside", seam <= inside * 1.5f + 0.02f)
    }

    // ------------------------------------------------------------ AC5: classic brushes unchanged

    @Test
    fun `a brush with no tip, grain or jitter is exactly the classic brush`() {
        val b = BrushSettings()
        assertNull(b.tip)
        assertNull(b.grain)
        assertNull(b.jitter)
        assertEquals(BrushJitter.NONE, b.effectiveJitter)
        assertFalse(BrushJitter.NONE.isActive)
        for (kind in BrushKind.entries) {
            for (flow in listOf(1f, 0.5f, 0.1f)) {
                val dyn = BrushDynamics.forKind(kind)
                assertEquals(
                    "$kind $flow",
                    FlowMath.usesStamps(kind, flow, dyn),
                    FlowMath.usesStamps(kind, flow, dyn, null, BrushJitter.NONE),
                )
                assertEquals(
                    "$kind $flow hard round",
                    FlowMath.usesStamps(kind, flow, dyn),
                    FlowMath.usesStamps(kind, flow, dyn, BrushTip.HARD_ROUND, BrushJitter.NONE),
                )
            }
            assertEquals(FlowMath.step(24f), FlowMath.step(24f, FlowMath.SPACING), 0f)
        }
        // Any other tip, or any jitter, needs stamps; the airbrush keeps its own dabs.
        for (tip in BrushTip.entries.filter { !it.isRound }) {
            assertTrue(
                FlowMath.usesStamps(BrushKind.PEN, 1f, BrushDynamics.forKind(BrushKind.PEN), tip, BrushJitter.NONE),
            )
        }
        assertTrue(
            FlowMath.usesStamps(
                BrushKind.PEN,
                1f,
                BrushDynamics.forKind(BrushKind.PEN),
                null,
                BrushJitter(size = 0.1f),
            ),
        )
    }

    @Test
    fun `a brush's own jitter overrides its tip's, and the tip's applies otherwise`() {
        assertEquals(BrushTip.CHALK.jitter, BrushSettings(tip = BrushTip.CHALK).effectiveJitter)
        val own = BrushJitter(position = 0.3f)
        assertEquals(own, BrushSettings(tip = BrushTip.CHALK, jitter = own).effectiveJitter)
        assertEquals(BrushJitter.NONE, BrushSettings(tip = BrushTip.CHALK, jitter = BrushJitter.NONE).effectiveJitter)
        // Tip names a user could see are plain English.
        assertEquals(
            listOf("Hard round", "Soft round", "Pencil", "Charcoal", "Chalk", "Bristle", "Flat"),
            BrushTip.entries.map { it.label },
        )
    }

    // ------------------------------------------------------------ non-negotiables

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
                .filter { f ->
                    f.readLines().map { it.trim() }.filterNot { it.startsWith("*") || it.startsWith("//") }
                        .any { it.startsWith("import android") || ANDROID_REF.containsMatchIn(it) }
                }
                .toList()
        assertTrue("android in domain: $offenders", offenders.isEmpty())
        val manifest = File(root(), "core/data/src/main/java/com/traceflow/core/data/ProjectManifest.kt")
        assertFalse(manifest.readText().contains("import android"))
    }

    @Test
    fun `no double-bang in the B-03 files`() {
        val files =
            listOf(
                "core/domain/src/main/java/com/traceflow/core/domain/JitterMath.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/TipShapes.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/model/BrushTip.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/model/Models.kt",
                "core/domain/src/main/java/com/traceflow/core/domain/FlowMath.kt",
                "core/engine/src/main/java/com/traceflow/core/engine/TipBitmaps.kt",
                "core/engine/src/main/java/com/traceflow/core/engine/BrushEngine.kt",
                "core/engine/src/main/java/com/traceflow/core/engine/Editor.kt",
                "feature/canvas/src/main/java/com/traceflow/feature/canvas/DrawingView.kt",
            )
        for (f in files) assertFalse(f, File(root(), f).readText().contains("!!"))
    }

    @Test
    fun `the InkFrame lag fix is still in place`() {
        val path = "feature/canvas/src/main/java/com/traceflow/feature/canvas/InkOverlay.kt"
        val overlay = File(root(), path).readText()
        assertTrue("InkFrame still drops its preview", Regex("preview\\s*=\\s*null").containsMatchIn(overlay))
    }

    private companion object {
        val ANDROID_REF = Regex("\\bandroid\\.[a-z]+\\.")
    }
}
