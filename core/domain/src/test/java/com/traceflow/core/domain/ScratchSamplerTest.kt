package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.math.sqrt

class ScratchSamplerTest {
    /** A loud test "recording": a 1 kHz tone, 0.5 s. */
    private val bed = ShortArray(22_050) { (sin(2 * Math.PI * 1000 * it / 44_100.0) * 20_000).toInt().toShort() }

    private fun rms(s: ScratchSampler): Double {
        val buf = ShortArray(8_000)
        s.render(buf)
        return sqrt(buf.sumOf { it.toDouble() * it } / buf.size)
    }

    @Test
    fun `silent until the pen moves`() {
        val s = ScratchSampler(bed)
        val buf = ShortArray(4_000)
        s.render(buf)
        assertTrue(buf.all { it.toInt() == 0 })
    }

    @Test
    fun `louder when drawing faster or harder`() {
        val slow = ScratchSampler(bed).apply { target = PaperNoise.gainFor(0.3f, 0.5f) }
        val fast = ScratchSampler(bed).apply { target = PaperNoise.gainFor(1.6f, 0.5f) }
        assertTrue(rms(fast) > rms(slow) * 1.5)
    }

    @Test
    fun `plays faster on fast strokes, within limits`() {
        val s = ScratchSampler(bed)
        assertEquals(ScratchSampler.MIN_RATE, s.rateFor(0f), 0f)
        assertEquals(ScratchSampler.MAX_RATE, s.rateFor(10f), 0f)
        assertTrue(s.rateFor(0.8f) in ScratchSampler.MIN_RATE..ScratchSampler.MAX_RATE)
    }

    @Test
    fun `loops forever without running off the recording`() {
        val s =
            ScratchSampler(bed).apply {
                target = 1f
                speed = 5f
            }
        val buf = ShortArray(4_096)
        repeat(100) { s.render(buf) } // ~400 000 samples, many times the recording length
        assertTrue(s.position in 0.0..bed.size.toDouble())
    }

    @Test
    fun `each stroke starts somewhere new`() {
        val s = ScratchSampler(bed, seed = 4)
        s.onStrokeStart()
        val a = s.position
        s.onStrokeStart()
        assertTrue(a != s.position)
    }

    @Test
    fun `fades out after the pen lifts`() {
        val s = ScratchSampler(bed).apply { target = 1f }
        s.render(ShortArray(4_410))
        s.target = 0f
        s.render(ShortArray(44_100))
        assertEquals(0f, s.gain, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects a recording that is too short`() {
        ScratchSampler(ShortArray(10))
    }
}
