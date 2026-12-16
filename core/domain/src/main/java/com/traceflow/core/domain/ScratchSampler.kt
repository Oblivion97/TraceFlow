package com.traceflow.core.domain

import kotlin.math.exp
import kotlin.math.floor
import kotlin.random.Random

/** Anything that can produce the drawing sound sample by sample. */
interface ScratchSource {
    /** Loudness to move towards, 0..1. */
    var target: Float

    /** Pen speed in dp per millisecond. */
    var speed: Float

    /** Current smoothed loudness. */
    val gain: Float

    fun render(
        out: ShortArray,
        count: Int = out.size,
    )

    /** A new stroke begins; sources may vary their texture. */
    fun onStrokeStart() {}
}

/**
 * Plays a recorded stylus-scratch loop ([bed], 16-bit mono) so drawing sounds like a real nib:
 * loudness follows speed and pressure, faster strokes play the texture slightly faster (brighter
 * and denser), and every stroke starts at a random point so the loop never audibly repeats.
 * Pure Kotlin so it can be tested; the Android side only streams [render]'s output.
 */
class ScratchSampler(
    private val bed: ShortArray,
    private val sampleRate: Int = 44_100,
    seed: Long = 1L,
) : ScratchSource {
    init {
        require(bed.size > MIN_BED) { "scratch recording too short" }
    }

    private val random = Random(seed)

    override var target: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    override var speed: Float = 0f
        set(value) {
            field = value.coerceAtLeast(0f)
        }

    override var gain: Float = 0f
        private set

    /** Fractional read position in [bed]. */
    var position: Double = 0.0
        private set

    private var rate = 1f
    private val attack = smoothing(ATTACK_MS)
    private val release = smoothing(RELEASE_MS)
    private val rateGlide = smoothing(RATE_GLIDE_MS)

    private fun smoothing(ms: Double) = (1.0 - exp(-1000.0 / (ms * sampleRate))).toFloat()

    override fun onStrokeStart() {
        position = random.nextDouble() * bed.size
    }

    /** Playback rate for a pen speed: 1.0 when slow, up to [MAX_RATE] when fast. */
    fun rateFor(speedDpPerMs: Float): Float =
        MIN_RATE + (MAX_RATE - MIN_RATE) * (speedDpPerMs / PaperNoise.FULL_SPEED_DP_PER_MS).coerceIn(0f, 1f)

    override fun render(
        out: ShortArray,
        count: Int,
    ) {
        val targetRate = rateFor(speed)
        val n = bed.size
        for (i in 0 until count) {
            gain += (target - gain) * (if (target > gain) attack else release)
            rate += (targetRate - rate) * rateGlide
            // Linear interpolation between neighbouring samples, wrapping around the loop.
            val p = floor(position).toInt()
            val f = (position - p).toFloat()
            val a = bed[p % n]
            val b = bed[(p + 1) % n]
            val v = (a + (b - a) * f) * gain
            out[i] = v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            position += rate
            if (position >= n) position -= n
        }
    }

    companion object {
        private const val MIN_BED = 1_000
        private const val ATTACK_MS = 10.0
        private const val RELEASE_MS = 80.0
        private const val RATE_GLIDE_MS = 40.0
        const val MIN_RATE = 1.0f
        const val MAX_RATE = 1.3f
    }
}
