package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import com.traceflow.core.domain.PaperTexture
import com.traceflow.core.domain.TipShapes
import com.traceflow.core.domain.model.BrushTip
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.roundToInt

/**
 * Shared tip and grain images (B-03). Each tip is rendered once per size bucket, the first time a
 * stamp of that size needs it, as an ALPHA_8 bitmap (the paint supplies the colour). They are never
 * changed after creation, so the main thread and the low-latency overlay's render thread both draw them.
 * Lookups are lock free and allocation free, because they happen for every stamp.
 *
 * Memory: at most 7 tips × (16² + 32² + 64² + 128² + 256²) bytes ≈ 610 KB, plus one 64 KB grain tile,
 * and only for the tips actually used.
 */
internal object TipBitmaps {
    /** Tip image sizes in px. A stamp uses the smallest bucket at least as big as it (scaled down when drawn). */
    val BUCKETS = intArrayOf(16, 32, 64, 128, TipShapes.MAX_SIZE)

    private val tips = AtomicReferenceArray<Bitmap?>(BrushTip.entries.size * BUCKETS.size)

    @Volatile private var grainTile: Bitmap? = null

    fun bucketFor(diameter: Float): Int {
        for (i in BUCKETS.indices) if (diameter <= BUCKETS[i]) return i
        return BUCKETS.size - 1
    }

    /** The [tip]'s image for a stamp of [diameter] px. */
    fun tip(
        tip: BrushTip,
        diameter: Float,
    ): Bitmap {
        val b = bucketFor(diameter)
        val slot = tip.ordinal * BUCKETS.size + b
        tips.get(slot)?.let { return it }
        val made = alpha8(TipShapes.mask(tip, BUCKETS[b]), BUCKETS[b])
        // Two threads may race to make it; both images are identical, keep whichever landed first.
        return if (tips.compareAndSet(slot, null, made)) made else tips.get(slot) ?: made
    }

    /** Whether the image for this bucket exists yet (tests: tips are created lazily). */
    fun isCached(
        tip: BrushTip,
        bucket: Int,
    ): Boolean = tips.get(tip.ordinal * BUCKETS.size + bucket) != null

    /** The paper's valleys ([PaperTexture.holes]) as alpha, one seamless 256 px tile. */
    fun grain(): Bitmap {
        grainTile?.let { return it }
        synchronized(this) {
            grainTile?.let { return it }
            val made = alpha8(PaperTexture.holes(PaperTexture.SIZE), PaperTexture.SIZE)
            grainTile = made
            return made
        }
    }

    /** A repeating shader over the grain tile; its coordinates are the canvas's, so the grain stays on the paper. */
    fun grainShader(): BitmapShader = BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)

    private fun alpha8(
        mask: FloatArray,
        size: Int,
    ): Bitmap {
        val bytes = ByteArray(size * size)
        for (i in mask.indices) bytes[i] = (mask[i] * 255f).roundToInt().coerceIn(0, 255).toByte()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        return bmp
    }
}
