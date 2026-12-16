package com.traceflow.core.domain

/**
 * Seeded jitter (B-03). Each stamp's variation is a pure function of the stroke's seed, the stamp's index
 * and the channel (size, angle, x, y): no random-number state to carry, so rebuilding a stroke (hold to
 * snap), redrawing it, or drawing the same input again gives exactly the same stamps. Allocation free.
 */
object JitterMath {
    const val SIZE = 0
    const val ANGLE = 1
    const val X = 2
    const val Y = 3
    private const val CHANNELS = 4

    private const val GOLDEN = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15
    private const val MIX1 = -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9
    private const val MIX2 = -0x6b2fb644ecceee15L // 0x94D049BB133111EB
    private const val UNIT_BITS = 24
    private const val UNIT = 1f / (1 shl UNIT_BITS)

    /** The stroke's seed, from its first point: the same start always gives the same jitter. */
    fun seed(
        x: Float,
        y: Float,
        pressure: Float,
    ): Long {
        var h = mix(x.toRawBits().toLong())
        h = mix(h xor y.toRawBits().toLong())
        return mix(h xor pressure.toRawBits().toLong())
    }

    /** A value in [0, 1) for stamp [index] on [channel]. */
    fun unit(
        seed: Long,
        index: Int,
        channel: Int,
    ): Float {
        val n = index.toLong() * CHANNELS + channel + 1
        val z = mix(seed + n * GOLDEN)
        return (z ushr (Long.SIZE_BITS - UNIT_BITS)).toInt() * UNIT
    }

    /** A value in [-1, 1) for stamp [index] on [channel]. */
    fun signed(
        seed: Long,
        index: Int,
        channel: Int,
    ): Float = unit(seed, index, channel) * 2f - 1f

    /** Size multiplier: 1 ± [amount] (clamped to 0..0.9 so a stamp never vanishes). */
    fun sizeFactor(
        seed: Long,
        index: Int,
        amount: Float,
    ): Float = if (amount <= 0f) 1f else 1f + amount.coerceIn(0f, 0.9f) * signed(seed, index, SIZE)

    /** Extra turn in degrees: ± [amount] × 180°. */
    fun angleDegrees(
        seed: Long,
        index: Int,
        amount: Float,
    ): Float = if (amount <= 0f) 0f else amount.coerceIn(0f, 1f) * HALF_TURN * signed(seed, index, ANGLE)

    /** Offset in px on [channel] ([X] or [Y]): ± [amount] × [diameter]. */
    fun offset(
        seed: Long,
        index: Int,
        channel: Int,
        amount: Float,
        diameter: Float,
    ): Float = if (amount <= 0f) 0f else amount.coerceIn(0f, 2f) * diameter * signed(seed, index, channel)

    private const val HALF_TURN = 180f

    /** SplitMix64's finaliser: every input bit affects every output bit. */
    private fun mix(v: Long): Long {
        var z = v
        z = (z xor (z ushr 30)) * MIX1
        z = (z xor (z ushr 27)) * MIX2
        return z xor (z ushr 31)
    }
}
