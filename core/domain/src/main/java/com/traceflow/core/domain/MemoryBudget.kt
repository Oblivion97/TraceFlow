package com.traceflow.core.domain

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Decides how big a canvas and how many layers this device can hold without running out of memory.
 *
 * Every layer is a full-canvas ARGB bitmap (4 bytes per pixel). On top of the layers the app needs:
 * - a fixed overhead for the app itself (Compose, textures, decoded images);
 * - an undo budget, a share of the heap that bounds the undo history in bytes;
 * - a few full-size working copies (export flatten, merge before/after, the one-layer save copy).
 *
 * Pure Kotlin so the arithmetic can be unit-tested for any heap size.
 */
class MemoryBudget(val heapBytes: Long) {
    /** Heap left after the fixed app overhead. */
    val availableBytes: Long = (heapBytes - FIXED_OVERHEAD_BYTES).coerceAtLeast(0L)

    /** Max bytes the undo history may hold; older steps are dropped beyond this. */
    val undoBytes: Long = (availableBytes * UNDO_SHARE).toLong()

    fun layerBytes(
        width: Int,
        height: Int,
    ): Long = width.toLong() * height.toLong() * BYTES_PER_PIXEL

    /**
     * Layer slots for a [width] x [height] canvas, capped at [MAX_LAYERS]. 0 means the canvas itself
     * is too big (one bitmap would exceed what Android can draw, or there is no room at all).
     */
    fun maxLayers(
        width: Int,
        height: Int,
    ): Int {
        if (width <= 0 || height <= 0) return 0
        val lb = layerBytes(width, height)
        if (lb > MAX_BITMAP_BYTES) return 0
        val forLayers = availableBytes - undoBytes - WORKING_COPIES * lb
        if (forLayers <= 0) return 0
        return (forLayers / lb).coerceAtMost(MAX_LAYERS.toLong()).toInt()
    }

    /** A canvas is allowed when it leaves room for at least [MIN_LAYERS] layers. */
    fun fits(
        width: Int,
        height: Int,
    ): Boolean = maxLayers(width, height) >= MIN_LAYERS

    /**
     * Shrinks [width] x [height] (keeping its shape) until it [fits]. Returns the size unchanged
     * when it already fits.
     */
    fun largestFitting(
        width: Int,
        height: Int,
    ): Pair<Int, Int> {
        if (fits(width, height)) return width to height
        var lo = 0.0
        var hi = 1.0
        repeat(40) {
            val mid = (lo + hi) / 2
            val w = floor(width * mid).toInt().coerceAtLeast(1)
            val h = floor(height * mid).toInt().coerceAtLeast(1)
            if (fits(w, h)) lo = mid else hi = mid
        }
        return floor(width * lo).toInt().coerceAtLeast(1) to floor(height * lo).toInt().coerceAtLeast(1)
    }

    /** Side of the largest square canvas that [fits]. */
    fun maxSquareSide(): Int {
        val guess = sqrt((MAX_BITMAP_BYTES / BYTES_PER_PIXEL).toDouble()).toInt()
        return largestFitting(guess, guess).first
    }

    /** Bytes the whole document may use at most (layers + working copies + undo), for tests and logs. */
    fun worstCaseBytes(
        width: Int,
        height: Int,
    ): Long {
        val lb = layerBytes(width, height)
        return maxLayers(width, height) * lb + WORKING_COPIES * lb + undoBytes
    }

    companion object {
        /** The budget for this app process (the heap size Android granted, largeHeap included). */
        fun forThisProcess() = MemoryBudget(Runtime.getRuntime().maxMemory())

        const val BYTES_PER_PIXEL = 4L
        const val MAX_LAYERS = 24
        const val MIN_LAYERS = 4
        const val WORKING_COPIES = 3L
        const val UNDO_SHARE = 0.25
        const val FIXED_OVERHEAD_BYTES = 64L * 1024 * 1024

        /** Android refuses to draw a bitmap larger than 100 MB on a hardware canvas. */
        const val MAX_BITMAP_BYTES = 100L * 1024 * 1024
    }
}
