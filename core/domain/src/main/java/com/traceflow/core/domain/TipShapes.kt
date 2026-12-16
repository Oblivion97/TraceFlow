package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushTip
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Procedural brush tips (B-03). Each [mask] is a square of coverage values (0..1, row by row) drawn in
 * normalised coordinates, so a tip looks the same at every size bucket. Everything stays inside the
 * inscribed circle, so a tip can be turned to any angle without its corners being cut off.
 *
 * The image's x axis is the stamp's angle (the direction of travel for turned tips): flat and bristle
 * tips are long along y, so dragged along x they leave a broad band or parallel streaks.
 */
object TipShapes {
    /** Largest tip image, in px (plan: tip and grain textures ≤ 256 px). */
    const val MAX_SIZE = 256

    /** Smallest tip image, in px. */
    const val MIN_SIZE = 8

    private const val TEXTURE_SEED = 0x7A11L
    private const val BRISTLES = 14

    fun mask(
        tip: BrushTip,
        size: Int,
    ): FloatArray {
        require(size in MIN_SIZE..MAX_SIZE) { "Tip size $size must be $MIN_SIZE..$MAX_SIZE px" }
        val out = FloatArray(size * size)
        val px = 2f / size
        val bristles = if (tip == BrushTip.BRISTLE) bristleLayout() else null
        for (j in 0 until size) {
            val v = (j + 0.5f) * px - 1f
            for (i in 0 until size) {
                val u = (i + 0.5f) * px - 1f
                val a = coverage(tip, u, v, px, bristles)
                // Nothing outside the circle, whatever the shape, so turning a tip never clips it.
                out[j * size + i] = (a * edge(sqrt(u * u + v * v), 1f - px, px)).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun coverage(
        tip: BrushTip,
        u: Float,
        v: Float,
        px: Float,
        bristles: FloatArray?,
    ): Float {
        val r = sqrt(u * u + v * v)
        // Texture coordinates 0..1 for the noise.
        val tu = (u + 1f) / 2f
        val tv = (v + 1f) / 2f
        return when (tip) {
            BrushTip.HARD_ROUND -> edge(r, 1f - px, px)
            BrushTip.SOFT_ROUND -> {
                val t = (1f - r * r).coerceAtLeast(0f)
                t * t
            }
            BrushTip.PENCIL -> {
                // Dense graphite core, a speckled fuzzy rim.
                val body = 1f - smoothstep(0.55f, 0.95f, r)
                val speck = Noise.fbm(tu, tv, 12, 24, TEXTURE_SEED)
                body * (0.45f + 0.55f * smoothstep(0.25f, 0.65f, speck))
            }
            BrushTip.CHARCOAL -> {
                // An irregular blob that breaks up into clumps.
                val rim = 0.72f + 0.22f * Noise.periodic1(angle01(u, v), 9, TEXTURE_SEED + 1)
                val clumps = Noise.fbm(tu, tv, 6, 14, TEXTURE_SEED + 2)
                edge(r, rim, px * 2f) * (0.2f + 0.8f * smoothstep(0.3f, 0.6f, clumps))
            }
            BrushTip.CHALK -> {
                // Rough outline with many holes: chalk only marks where it bites.
                val rim = 0.78f + 0.16f * Noise.periodic1(angle01(u, v), 13, TEXTURE_SEED + 3)
                val bite = Noise.fbm(tu, tv, 10, 22, TEXTURE_SEED + 4)
                edge(r, rim, px) * smoothstep(0.42f, 0.58f, bite)
            }
            BrushTip.BRISTLE -> bristle(u, v, px, requireNotNull(bristles) { "bristle layout" })
            BrushTip.FLAT -> {
                // A narrow band, long along y, with faint streaks across it.
                val across = edge(kotlin.math.abs(u), 0.18f, px)
                val along = edge(kotlin.math.abs(v), 0.9f, px)
                val streak = Noise.periodic1(tv, 24, TEXTURE_SEED + 5)
                across * along * (0.7f + 0.3f * streak)
            }
        }
    }

    /** Bristles in a row along y: (u, v, radius, strength) for each, the same every time. */
    private fun bristleLayout(): FloatArray {
        val out = FloatArray(BRISTLES * 4)
        for (k in 0 until BRISTLES) {
            val slot = -0.82f + 1.64f * (k + 0.5f) / BRISTLES
            out[k * 4] = 0.1f * JitterMath.signed(TEXTURE_SEED, k, JitterMath.X)
            out[k * 4 + 1] = slot + 0.015f * JitterMath.signed(TEXTURE_SEED, k, JitterMath.Y)
            out[k * 4 + 2] = 0.028f + 0.017f * JitterMath.unit(TEXTURE_SEED, k, JitterMath.SIZE)
            out[k * 4 + 3] = 0.55f + 0.45f * JitterMath.unit(TEXTURE_SEED, k, JitterMath.ANGLE)
        }
        return out
    }

    private fun bristle(
        u: Float,
        v: Float,
        px: Float,
        layout: FloatArray,
    ): Float {
        var a = 0f
        var k = 0
        // A bristle is never thinner than about a pixel and a half, so small brushes still show them.
        val minRadius = px * 0.75f
        while (k < layout.size) {
            val du = u - layout[k]
            val dv = v - layout[k + 1]
            a = max(a, layout[k + 3] * edge(sqrt(du * du + dv * dv), max(layout[k + 2], minRadius), px))
            k += 4
        }
        return a
    }

    private fun angle01(
        u: Float,
        v: Float,
    ): Float = ((atan2(v, u) / (2 * PI).toFloat()) + 1f) % 1f

    /** Anti-aliased edge: 1 inside [radius], 0 outside, a [px]-wide ramp between. */
    internal fun edge(
        d: Float,
        radius: Float,
        px: Float,
    ): Float = ((radius - d) / px + 0.5f).coerceIn(0f, 1f)

    internal fun smoothstep(
        e0: Float,
        e1: Float,
        x: Float,
    ): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * Paper grain (B-03): a seamless tile of the paper's tooth. [holes] is how far each texel sits below
 * the raised fibres (0 = a fibre top that always takes ink, 1 = a deep valley), so the engine can mask
 * strokes with it in canvas coordinates. The tile repeats without a seam in both directions.
 */
object PaperTexture {
    const val SIZE = 256
    private const val SEED = 0x6A1AL

    fun holes(size: Int = SIZE): FloatArray {
        require(size in TipShapes.MIN_SIZE..TipShapes.MAX_SIZE) { "Grain size $size must be ≤ ${TipShapes.MAX_SIZE}" }
        val h = FloatArray(size * size)
        // Fibres a few px across, at three scales; the periods divide the tile so it repeats seamlessly.
        val fine = (size / 2).coerceAtLeast(1)
        val mid = (size / 4).coerceAtLeast(1)
        val coarse = (size / 16).coerceAtLeast(1)
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (j in 0 until size) {
            val v = j.toFloat() / size
            for (i in 0 until size) {
                val u = i.toFloat() / size
                val height =
                    0.45f * Noise.periodic2(u, v, mid, SEED) +
                        0.35f * Noise.periodic2(u, v, fine, SEED + 1) +
                        0.2f * Noise.periodic2(u, v, coarse, SEED + 2)
                h[j * size + i] = height
                lo = minOf(lo, height)
                hi = maxOf(hi, height)
            }
        }
        val span = (hi - lo).coerceAtLeast(1e-6f)
        for (k in h.indices) {
            val height = (h[k] - lo) / span
            h[k] = TipShapes.smoothstep(0.35f, 0.75f, 1f - height)
        }
        return h
    }
}

/** Periodic value noise: hashed lattice values, smoothly interpolated, wrapping at the period. */
internal object Noise {
    fun periodic2(
        u: Float,
        v: Float,
        period: Int,
        seed: Long,
    ): Float {
        val x = u * period
        val y = v * period
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = fade(x - x0)
        val fy = fade(y - y0)
        val a = lattice(x0, y0, period, seed)
        val b = lattice(x0 + 1, y0, period, seed)
        val c = lattice(x0, y0 + 1, period, seed)
        val d = lattice(x0 + 1, y0 + 1, period, seed)
        val top = a + (b - a) * fx
        val bottom = c + (d - c) * fx
        return top + (bottom - top) * fy
    }

    fun periodic1(
        u: Float,
        period: Int,
        seed: Long,
    ): Float {
        val x = u * period
        val x0 = floor(x).toInt()
        val f = fade(x - x0)
        val a = lattice(x0, 0, period, seed)
        val b = lattice(x0 + 1, 0, period, seed)
        return a + (b - a) * f
    }

    /** Two octaves, normalised to 0..1. */
    fun fbm(
        u: Float,
        v: Float,
        low: Int,
        high: Int,
        seed: Long,
    ): Float = 0.6f * periodic2(u, v, low, seed) + 0.4f * periodic2(u, v, high, seed + 7)

    private fun lattice(
        x: Int,
        y: Int,
        period: Int,
        seed: Long,
    ): Float {
        val wx = Math.floorMod(x, period)
        val wy = Math.floorMod(y, period)
        return JitterMath.unit(seed, wy * period + wx, 0)
    }

    private fun fade(t: Float): Float = t * t * (3f - 2f * t)
}
