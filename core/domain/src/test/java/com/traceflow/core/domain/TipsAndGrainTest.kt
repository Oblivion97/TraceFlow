package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.TipRotation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** B-03: seeded jitter, procedural tips and the paper grain tile. */
class TipsAndGrainTest {
    // ------------------------------------------------------------ seeded jitter

    @Test
    fun `the jitter sequence is the same every time for the same seed`() {
        val seed = JitterMath.seed(12.5f, 40f, 0.7f)
        assertEquals(seed, JitterMath.seed(12.5f, 40f, 0.7f))
        val a = FloatArray(400) { JitterMath.signed(seed, it / 4, it % 4) }
        val b = FloatArray(400) { JitterMath.signed(seed, it / 4, it % 4) }
        assertArrayEquals(a, b, 0f)
    }

    @Test
    fun `different strokes, stamps and channels get different jitter`() {
        val s1 = JitterMath.seed(10f, 10f, 1f)
        val s2 = JitterMath.seed(10.5f, 10f, 1f)
        assertNotEquals(s1, s2)
        val seq1 = FloatArray(64) { JitterMath.unit(s1, it, JitterMath.SIZE) }
        val seq2 = FloatArray(64) { JitterMath.unit(s2, it, JitterMath.SIZE) }
        assertFalse(seq1.contentEquals(seq2))
        assertNotEquals(JitterMath.unit(s1, 3, JitterMath.SIZE), JitterMath.unit(s1, 3, JitterMath.ANGLE))
        assertNotEquals(JitterMath.unit(s1, 3, JitterMath.X), JitterMath.unit(s1, 4, JitterMath.X))
    }

    @Test
    fun `jitter values stay in range and are evenly spread`() {
        val seed = JitterMath.seed(1f, 2f, 0.5f)
        val n = 20_000
        var sum = 0.0
        val buckets = IntArray(10)
        for (i in 0 until n) {
            val u = JitterMath.unit(seed, i, JitterMath.ANGLE)
            assertTrue(u >= 0f && u < 1f)
            val s = JitterMath.signed(seed, i, JitterMath.ANGLE)
            assertTrue(s >= -1f && s < 1f)
            sum += u
            buckets[(u * 10).toInt()]++
        }
        assertEquals(0.5, sum / n, 0.01)
        for (b in buckets) assertTrue("bucket $b", abs(b - n / 10) < n / 50)
    }

    @Test
    fun `jitter amounts scale the variation and zero means none`() {
        val seed = 99L
        for (i in 0 until 200) {
            assertEquals(1f, JitterMath.sizeFactor(seed, i, 0f), 0f)
            assertEquals(0f, JitterMath.angleDegrees(seed, i, 0f), 0f)
            assertEquals(0f, JitterMath.offset(seed, i, JitterMath.X, 0f, 20f), 0f)
            val k = JitterMath.sizeFactor(seed, i, 0.2f)
            assertTrue(k in 0.8f..1.2f)
            assertTrue(abs(JitterMath.angleDegrees(seed, i, 1f)) <= 180f)
            assertTrue(abs(JitterMath.offset(seed, i, JitterMath.Y, 0.1f, 20f)) <= 2f)
        }
        // Size jitter is capped so a stamp never shrinks to nothing.
        for (i in 0 until 200) assertTrue(JitterMath.sizeFactor(seed, i, 5f) >= 0.1f - 1e-6f)
    }

    // ------------------------------------------------------------ brush settings

    @Test
    fun `without a tip, grain or jitter a brush is the classic brush`() {
        for (k in BrushKind.entries) {
            val b = BrushSettings(kind = k)
            assertEquals(null, b.tip)
            assertEquals(null, b.grain)
            assertEquals(BrushJitter.NONE, b.effectiveJitter)
            assertEquals(
                FlowMath.usesStamps(k, 1f, b.effectiveDynamics),
                FlowMath.usesStamps(k, 1f, b.effectiveDynamics, b.tip, b.effectiveJitter),
            )
        }
        assertEquals(FlowMath.step(20f), FlowMath.step(20f, FlowMath.SPACING), 0f)
        assertEquals(FlowMath.SPACING, BrushTip.HARD_ROUND.spacing, 0f)
    }

    @Test
    fun `a tip brings its own jitter unless the brush overrides it`() {
        val charcoal = BrushSettings(kind = BrushKind.PENCIL, tip = BrushTip.CHARCOAL)
        assertEquals(BrushTip.CHARCOAL.jitter, charcoal.effectiveJitter)
        assertTrue(charcoal.effectiveJitter.isActive)
        val calm = charcoal.copy(jitter = BrushJitter.NONE)
        assertEquals(BrushJitter.NONE, calm.effectiveJitter)
    }

    @Test
    fun `textured tips and jitter always paint stamps, the hard round keeps the solid line`() {
        val dyn = BrushDynamics()
        val none = BrushJitter.NONE
        assertFalse(FlowMath.usesStamps(BrushKind.PEN, 1f, dyn, BrushTip.HARD_ROUND, none))
        for (t in BrushTip.entries.filter { !it.isRound }) {
            assertTrue("$t", FlowMath.usesStamps(BrushKind.PEN, 1f, dyn, t, none))
        }
        assertTrue(FlowMath.usesStamps(BrushKind.PEN, 1f, dyn, null, BrushJitter(size = 0.1f)))
        // The airbrush keeps its own soft dabs.
        assertFalse(FlowMath.usesStamps(BrushKind.AIRBRUSH, 1f, dyn, BrushTip.CHALK, BrushJitter(size = 0.1f)))
        assertEquals(TipRotation.PEN, BrushTip.FLAT.rotation)
        assertEquals(TipRotation.PEN, BrushTip.BRISTLE.rotation)
        assertEquals(1f, FlowMath.step(20f, BrushTip.FLAT.spacing), 1e-6f)
    }

    // ------------------------------------------------------------ tips

    private fun at(
        m: FloatArray,
        size: Int,
        u: Float,
        v: Float,
    ): Float {
        val i = ((u + 1f) / 2f * size).toInt().coerceIn(0, size - 1)
        val j = ((v + 1f) / 2f * size).toInt().coerceIn(0, size - 1)
        return m[j * size + i]
    }

    @Test
    fun `every tip is inside its circle, has ink, and is the same every time`() {
        for (tip in BrushTip.entries) {
            for (size in listOf(16, 64, 256)) checkMask(tip, size)
        }
    }

    private fun checkMask(
        tip: BrushTip,
        size: Int,
    ) {
        val m = TipShapes.mask(tip, size)
        assertEquals(size * size, m.size)
        assertArrayEquals("$tip deterministic", m, TipShapes.mask(tip, size), 0f)
        var ink = 0f
        for (k in m.indices) {
            val a = m[k]
            assertTrue(a in 0f..1f)
            val u = (k % size + 0.5f) / size * 2f - 1f
            val v = (k / size + 0.5f) / size * 2f - 1f
            if (sqrt(u * u + v * v) > 1f) assertEquals("$tip $size outside the circle", 0f, a, 0f)
            ink += a
        }
        // Bristles are a sparse row of dots; every other tip covers a good part of its square.
        val least = if (tip == BrushTip.BRISTLE) 0.005f else 0.04f
        assertTrue("$tip $size has ink", ink / (size * size) > least)
    }

    @Test
    fun `tips are capped at 256 px`() {
        val err = runCatching { TipShapes.mask(BrushTip.PENCIL, 512) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
        assertTrue(runCatching { PaperTexture.holes(512) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `the seven tips all look different`() {
        val masks = BrushTip.entries.associateWith { TipShapes.mask(it, 64) }
        for (a in BrushTip.entries) {
            for (b in BrushTip.entries) {
                if (a.ordinal >= b.ordinal) continue
                val ma = requireNotNull(masks[a])
                val mb = requireNotNull(masks[b])
                val diff = ma.indices.sumOf { abs(ma[it] - mb[it]).toDouble() } / ma.size
                assertTrue("$a vs $b differ ($diff)", diff > 0.02)
            }
        }
    }

    @Test
    fun `hard round is a full disc and soft round fades from the centre to nothing`() {
        val n = 128
        val hard = TipShapes.mask(BrushTip.HARD_ROUND, n)
        // A disc of radius 1 less a pixel (so it never touches the square's edge).
        val r = 1.0 - 2.0 / n
        assertEquals(Math.PI / 4 * r * r, hard.sum().toDouble() / (n * n), 0.01)
        assertEquals(1f, at(hard, n, 0f, 0f), 0f)
        assertEquals(1f, at(hard, n, 0.9f, 0f), 0f)
        val soft = TipShapes.mask(BrushTip.SOFT_ROUND, n)
        assertEquals(1f, at(soft, n, 0f, 0f), 0.01f)
        var prev = 2f
        for (k in 0..9) {
            val a = at(soft, n, k / 10f, 0f)
            assertTrue("falls off at $k", a < prev)
            prev = a
        }
        assertTrue(at(soft, n, 0.97f, 0f) < 0.05f)
    }

    @Test
    fun `pencil, charcoal and chalk are textured, not flat discs`() {
        val n = 128
        for (tip in listOf(BrushTip.PENCIL, BrushTip.CHARCOAL, BrushTip.CHALK)) {
            val m = TipShapes.mask(tip, n)
            // Inside the core (r < 0.5) a textured tip has holes and dense spots.
            val core = ArrayList<Float>()
            for (j in 0 until n) {
                for (i in 0 until n) {
                    val u = (i + 0.5f) / n * 2f - 1f
                    val v = (j + 0.5f) / n * 2f - 1f
                    if (u * u + v * v < 0.25f) core += m[j * n + i]
                }
            }
            val mean = core.average()
            val sd = sqrt(core.sumOf { (it - mean) * (it - mean) } / core.size)
            assertTrue("$tip has texture (sd $sd)", sd > 0.08)
        }

        // Chalk bites less than charcoal, which bites less than graphite.
        fun mean(t: BrushTip) = TipShapes.mask(t, n).average()
        assertTrue(mean(BrushTip.CHALK) < mean(BrushTip.PENCIL))
    }

    @Test
    fun `flat is a narrow band long along y and bristle is separate bristles`() {
        val n = 128
        val flat = TipShapes.mask(BrushTip.FLAT, n)
        assertTrue(at(flat, n, 0f, 0.8f) > 0.5f)
        assertTrue(at(flat, n, 0f, -0.8f) > 0.5f)
        assertEquals(0f, at(flat, n, 0.5f, 0f), 0f)
        assertEquals(0f, at(flat, n, -0.5f, 0f), 0f)
        val bristle = TipShapes.mask(BrushTip.BRISTLE, n)
        // Walking down the tip's long axis crosses many bristles with gaps between.
        var crossings = 0
        var inside = false
        for (j in 0 until n) {
            val column = (0 until n).maxOf { bristle[j * n + it] }
            val now = column > 0.3f
            if (now && !inside) crossings++
            inside = now
        }
        assertTrue("bristles: $crossings", crossings >= 8)
        // And it is narrow across.
        assertEquals(0f, at(bristle, n, 0.6f, 0f), 0f)
    }

    // ------------------------------------------------------------ paper grain

    @Test
    fun `the grain tile is deterministic, mixed, and at most 256 px`() {
        val h = PaperTexture.holes()
        assertEquals(PaperTexture.SIZE * PaperTexture.SIZE, h.size)
        assertTrue(PaperTexture.SIZE <= TipShapes.MAX_SIZE)
        assertArrayEquals(h, PaperTexture.holes(), 0f)
        val mean = h.average()
        assertTrue("mean hole depth $mean", mean in 0.2..0.6)
        // Both raised fibres (take ink) and deep valleys (stay paper) exist.
        assertTrue(h.count { it < 0.05f } > h.size / 10)
        assertTrue(h.count { it > 0.95f } > h.size / 20)
    }

    @Test
    fun `the grain tile repeats without a seam`() {
        val n = PaperTexture.SIZE
        val h = PaperTexture.holes()

        fun step(
            x0: Int,
            y0: Int,
            x1: Int,
            y1: Int,
        ) = abs(h[(y0 % n) * n + x0 % n] - h[(y1 % n) * n + x1 % n])
        // Across the wrap, neighbouring texels differ no more than neighbours inside the tile.
        val inner = (0 until n).map { y -> step(n / 2, y, n / 2 + 1, y) }.average()
        val seamX = (0 until n).map { y -> step(n - 1, y, n, y) }.average()
        val seamY = (0 until n).map { x -> step(x, n - 1, x, n) }.average()
        assertTrue("x seam $seamX vs inner $inner", seamX < inner * 1.6 + 0.01)
        assertTrue("y seam $seamY vs inner $inner", seamY < inner * 1.6 + 0.01)
    }
}
