package com.traceflow.core.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesises a nib on paper. Real pencil sound is not a smooth hiss: it is a crackle of tiny
 * scratches, one each time the tip catches a fibre, so their rate follows the distance travelled.
 * Each scratch is a short noise burst; the bursts ring through two resonances (a bright "paper" band
 * and a lower "table" body) over a faint continuous hiss.
 *
 * Pure Kotlin (no audio APIs) so it can be tested; the Android side only streams [render]'s output.
 */
class PaperNoise(
    private val sampleRate: Int = 44_100,
    seed: Long = 1L,
) : ScratchSource {
    private val random = Random(seed)

    /** Loudness to move towards, 0..1. Set from pen motion with [gainFor]. */
    override var target: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    /** Pen speed in dp per millisecond; sets how often the nib "catches" the paper. */
    override var speed: Float = 0f
        set(value) {
            field = value.coerceAtLeast(0f)
        }

    /** Current smoothed loudness; exposed so the player can pause when it has faded out. */
    override var gain: Float = 0f
        private set

    private val attack = smoothing(ATTACK_MS)
    private val release = smoothing(RELEASE_MS)

    // Scratch bursts: an envelope that jumps up on each catch and decays within a millisecond or two.
    private var burst = 0f
    private val burstDecay = exp(-1000.0 / (BURST_MS * sampleRate)).toFloat()
    private var untilNextCatch = 0f

    private val paper = Resonator(PAPER_HZ, PAPER_Q)
    private val body = Resonator(BODY_HZ, BODY_Q)

    // Faint hiss so the sound never turns into separate clicks at slow speeds.
    private val hissHp = coefficient(HISS_HIGH_PASS_HZ)
    private var hissLow = 0f

    private fun coefficient(hz: Double) = (1.0 - exp(-2.0 * PI * hz / sampleRate)).toFloat()

    private fun smoothing(ms: Double) = (1.0 - exp(-1000.0 / (ms * sampleRate))).toFloat()

    /** Two-pole band-pass (RBJ cookbook, constant peak gain). */
    private inner class Resonator(
        hz: Double,
        q: Double,
    ) {
        private val b0: Float
        private val b2: Float
        private val a1: Float
        private val a2: Float
        private var x1 = 0f
        private var x2 = 0f
        private var y1 = 0f
        private var y2 = 0f

        init {
            val w = 2 * PI * hz / sampleRate
            val alpha = sin(w) / (2 * q)
            val a0 = 1 + alpha
            b0 = (alpha / a0).toFloat()
            b2 = (-alpha / a0).toFloat()
            a1 = (-2 * cos(w) / a0).toFloat()
            a2 = ((1 - alpha) / a0).toFloat()
        }

        fun process(x: Float): Float {
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    /** Fills [out] with 16-bit mono samples. */
    override fun render(
        out: ShortArray,
        count: Int,
    ) {
        // Catches per sample: one per CATCH_DP of travel.
        val catchesPerSample = speed * 1000f / CATCH_DP / sampleRate
        for (i in 0 until count) {
            val k = if (target > gain) attack else release
            gain += (target - gain) * k

            untilNextCatch -= catchesPerSample
            if (untilNextCatch <= 0f && catchesPerSample > 0f) {
                // Irregular spacing and strength: fibres are not evenly spaced.
                burst = maxOf(burst, 0.35f + 0.65f * random.nextFloat())
                untilNextCatch += 0.4f + 1.2f * random.nextFloat()
            }
            burst *= burstDecay

            val white = random.nextFloat() * 2f - 1f
            val excitation = white * burst
            hissLow += (white - hissLow) * hissHp
            val hiss = (white - hissLow) * HISS_LEVEL

            val scratch = paper.process(excitation) * PAPER_MIX + body.process(excitation) * BODY_MIX
            val sample = (scratch + hiss) * gain * PEAK
            out[i] = (sample.coerceIn(-PEAK, PEAK) * Short.MAX_VALUE).toInt().toShort()
        }
    }

    companion object {
        private const val ATTACK_MS = 8.0
        private const val RELEASE_MS = 60.0
        private const val BURST_MS = 1.2
        private const val CATCH_DP = 0.35f
        private const val PAPER_HZ = 3_400.0
        private const val PAPER_Q = 1.1
        private const val BODY_HZ = 900.0
        private const val BODY_Q = 0.9
        private const val PAPER_MIX = 1.6f
        private const val BODY_MIX = 0.9f
        private const val HISS_HIGH_PASS_HZ = 2_000.0
        private const val HISS_LEVEL = 0.06f

        /** Headroom: the loudest scratch stays well below full scale. */
        const val PEAK = 0.55f

        /** Pen speed (dp per millisecond) at which the sound reaches full loudness. */
        const val FULL_SPEED_DP_PER_MS = 1.6f

        /** Loudness for a pen moving at [speedDpPerMs] with [pressure] 0..1. */
        fun gainFor(
            speedDpPerMs: Float,
            pressure: Float,
        ): Float {
            val speed = (speedDpPerMs / FULL_SPEED_DP_PER_MS).coerceIn(0f, 1f).pow(0.6f)
            return speed * (0.35f + 0.65f * pressure.coerceIn(0f, 1f))
        }
    }
}
