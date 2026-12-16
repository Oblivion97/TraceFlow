package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class PaperNoiseTest {
    private fun rms(
        noise: PaperNoise,
        samples: Int = 8_000,
    ): Double {
        val buf = ShortArray(samples)
        noise.render(buf)
        return sqrt(buf.sumOf { it.toDouble() * it } / samples)
    }

    @Test
    fun `a still pen is silent`() {
        val n = PaperNoise()
        n.target = 0f
        val buf = ShortArray(4_000)
        n.render(buf)
        assertTrue(buf.all { it.toInt() == 0 })
    }

    @Test
    fun `moving faster is louder`() {
        val slow =
            PaperNoise(seed = 3).apply {
                speed = 0.3f
                target = PaperNoise.gainFor(0.3f, 0.6f)
            }
        val fast =
            PaperNoise(seed = 3).apply {
                speed = 1.6f
                target = PaperNoise.gainFor(1.6f, 0.6f)
            }
        assertTrue(rms(fast) > rms(slow) * 1.5)
    }

    @Test
    fun `the sound never clips`() {
        val n =
            PaperNoise().apply {
                speed = 3f
                target = 1f
            }
        val buf = ShortArray(44_100)
        n.render(buf)
        val peak = buf.maxOf { abs(it.toInt()) }
        assertTrue("peak $peak", peak < Short.MAX_VALUE * PaperNoise.PEAK + 1)
    }

    @Test
    fun `lifting the pen fades out instead of cutting off`() {
        val n =
            PaperNoise().apply {
                speed = 1f
                target = 1f
            }
        n.render(ShortArray(4_410))
        n.target = 0f
        n.render(ShortArray(441)) // 10 ms later: still audible, fading.
        assertTrue(n.gain > 0.05f)
        n.render(ShortArray(44_100)) // a second later: gone.
        assertEquals(0f, n.gain, 0.001f)
    }

    @Test
    fun `gain follows speed and pressure`() {
        assertEquals(0f, PaperNoise.gainFor(0f, 1f), 0f)
        assertTrue(PaperNoise.gainFor(1f, 1f) > PaperNoise.gainFor(1f, 0.2f))
        assertTrue(PaperNoise.gainFor(1f, 0.5f) > PaperNoise.gainFor(0.2f, 0.5f))
        assertEquals(1f, PaperNoise.gainFor(99f, 1f), 0f)
    }

    @Test
    fun `it crackles - sound comes in bursts, not a steady hiss`() {
        val n =
            PaperNoise(seed = 5).apply {
                speed = 0.4f
                target = 1f
            }
        n.render(ShortArray(2_000)) // let the gain settle
        val buf = ShortArray(8_820)
        n.render(buf)
        // Energy in 1 ms windows: a crackle has quiet gaps and loud spikes.
        val windows = buf.toList().chunked(44).map { w -> w.sumOf { it.toDouble() * it } / w.size }
        val sorted = windows.sorted()
        val quiet = sorted[sorted.size / 10]
        val loud = sorted[sorted.size * 9 / 10]
        assertTrue("loud/quiet ${loud / quiet}", loud > quiet * 4)
    }

    @Test
    fun `slow strokes have gaps between scratches, fast strokes fill them in`() {
        fun quietShare(speed: Float): Double {
            val n =
                PaperNoise(seed = 9).apply {
                    this.speed = speed
                    target = 1f
                }
            n.render(ShortArray(2_000))
            val buf = ShortArray(44_100)
            n.render(buf)
            // Share of 0.5 ms windows in a gap: well below the scratches' own peaks (only hiss left).
            val windows = buf.toList().chunked(22).map { w -> w.maxOf { kotlin.math.abs(it.toInt()) } }
            val loud = windows.sorted()[windows.size * 95 / 100]
            return windows.count { it < loud * 0.2 }.toDouble() / windows.size
        }
        val slow = quietShare(0.05f)
        val fast = quietShare(1.2f)
        assertTrue("slow=$slow fast=$fast", slow > fast + 0.2)
    }
}
