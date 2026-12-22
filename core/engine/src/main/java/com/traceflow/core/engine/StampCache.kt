package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.traceflow.core.domain.model.BrushTip
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The live stroke's stamps, already drawn, for the low-latency overlay (B-04, QA B-03 O1).
 *
 * Grained and translucent stamped strokes must be redrawn whole every overlay frame (the grain and the stroke's
 * opacity apply to the stroke as one), and redrawing every stamp made each frame cost O(stroke length): 5–9× a
 * classic pencil on long strokes. Instead, each stamp is drawn once into a coverage cache (the stroke alone, in
 * black, without grain or opacity), and a frame draws the cache tinted, the few stamps bridging to the nib, then
 * the grain and opacity over all of it. Per frame that is the new stamps plus one bitmap per touched tile.
 *
 * The cache is made of [TILE] px tiles over the canvas, created only where the stroke goes, so a GPU upload per
 * frame is only the tiles a new stamp touched. Tiles are ARGB_8888 (an ALPHA_8 cache drifted from the committed
 * pixels by up to 16/255 on faint strokes) with an [APRON] of extra pixels round them: small stamps near a tile
 * edge are drawn whole, never clipped, because the rasteriser anti-aliases clipped small shapes slightly
 * differently and the seams showed.
 *
 * Memory is bounded on every canvas without ever going back to whole-stroke frames (QA B-04 O1): the cache picks a
 * [scale] per canvas so that tiles over the whole canvas fit [BUDGET_BYTES]. Every canvas preset and trace canvas
 * (up to 2560 px) is cached at full resolution, at most about 34 MB, inside the editor's reserve for full-size
 * working copies. Bigger custom canvases are cached at ½ or ¼ resolution: their live ink is that much softer
 * until pen-up, but at the zoom that shows such a canvas whole it is still finer than the screen.
 *
 * Threads: the main thread [feed]s new stamps (copies, since the stroke's own stamps don't change while the pen is
 * down) into a lock-free queue; whoever draws (the overlay's render thread) takes them from the queue and owns the
 * tiles. A frame that is skipped or replaced loses nothing: its stamps stay queued until the next frame draws.
 */
class StampCache internal constructor(
    private val width: Int,
    private val height: Int,
    /** Tip image of the stroke's stamps; null = round stamps. */
    private val tip: BrushTip?,
    /** The stroke and geometry generation this cache belongs to (main thread only). */
    internal val stroke: LiveStroke,
    internal val generation: Int,
) {
    // ------------------------------------------------------------ main thread

    private val queue = ConcurrentLinkedQueue<FloatArray>()
    private var sent = 0

    /** Stamps copied by the last [feed] (tests: main-thread work per frame). */
    var lastFed = 0
        private set

    /** Queues the stamps the stroke gained since the last call. */
    internal fun feed() {
        val dabs = stroke.dabs
        val n = dabs.size
        lastFed = (n - sent).coerceAtLeast(0)
        if (n <= sent) return
        val out = FloatArray((n - sent) * FIELDS)
        var k = 0
        for (i in sent until n) {
            val d = dabs[i]
            out[k++] = d.x
            out[k++] = d.y
            out[k++] = d.r
            out[k++] = d.alpha.toFloat()
            out[k++] = d.aspect
            out[k++] = d.angle
            out[k++] = d.spin
        }
        queue.add(out)
        sent = n
    }

    // ------------------------------------------------------------ drawing thread

    private class Tile(val bitmap: Bitmap, val canvas: Canvas, val src: Rect, val dst: RectF)

    /** Canvas px per cache px: 1 (full resolution) unless the canvas is too big for the budget. */
    val scale: Int = scaleFor(width, height)

    /** Canvas px each tile shows. */
    private val cell = TILE * scale

    private val cols = ceil(width / cell.toFloat()).toInt().coerceAtLeast(1)
    private val rows = ceil(height / cell.toFloat()).toInt().coerceAtLeast(1)
    private val tiles = arrayOfNulls<Tile>(cols * rows)
    private var used = 0
    private val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.BLACK }
    private val oval = RectF()

    /** Canvas-space bounds of everything in the cache; left > right while empty. */
    private val bounds = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)

    /** Stamps rasterised by the last frame (tests: drawing-thread work per frame). */
    @Volatile var lastDrawn = 0
        private set

    /** Tiles in use (tests: memory). */
    val tileCount: Int get() = synchronized(this) { used }

    /** Draws every queued stamp into the tiles. Call with this object's lock held. */
    private fun take() {
        var drawn = 0
        while (true) {
            val chunk = queue.poll() ?: break
            var i = 0
            while (i < chunk.size) {
                rasterise(chunk, i)
                drawn++
                i += FIELDS
            }
        }
        lastDrawn = drawn
    }

    private fun rasterise(
        c: FloatArray,
        i: Int,
    ) {
        val x = c[i]
        val y = c[i + 1]
        val r = c[i + 2]
        val reach = r + PAD
        val left = max(0f, x - reach)
        val top = max(0f, y - reach)
        val right = min(width.toFloat(), x + reach)
        val bottom = min(height.toFloat(), y + reach)
        if (left >= right || top >= bottom) return
        bounds.union(left, top, right, bottom)
        stampPaint.alpha = c[i + 3].toInt()
        val image = tip?.let { TipBitmaps.tip(it, r * 2f) }
        val lastCol = min(cols - 1, floor(right).toInt() / cell)
        val lastRow = min(rows - 1, floor(bottom).toInt() / cell)
        for (ty in floor(top).toInt() / cell..lastRow) {
            for (tx in floor(left).toInt() / cell..lastCol) {
                val canvas = tile(tx, ty).canvas
                if (image != null) {
                    canvas.drawTip(image, x, y, r, c[i + 4], c[i + 5], c[i + 6], stampPaint)
                } else {
                    canvas.drawStamp(x, y, r, c[i + 4], c[i + 5], stampPaint, oval)
                }
            }
        }
    }

    private fun tile(
        tx: Int,
        ty: Int,
    ): Tile {
        val slot = ty * cols + tx
        tiles[slot]?.let { return it }
        // The tile shows its own square; its bitmap reaches APRON cache px further (never past the canvas, whose
        // edges clip the committed layer the same way). In canvas px, all of these are multiples of the scale.
        val apron = APRON * scale
        val cx0 = tx * cell
        val cy0 = ty * cell
        val cx1 = min(width, cx0 + cell)
        val cy1 = min(height, cy0 + cell)
        val bx0 = max(0, cx0 - apron)
        val by0 = max(0, cy0 - apron)
        val bx1 = min(width, cx1 + apron)
        val by1 = min(height, cy1 + apron)
        val bmp = Bitmap.createBitmap(up(bx1 - bx0), up(by1 - by0), Bitmap.Config.ARGB_8888)
        // Tile canvases work in canvas coordinates, like the committed layer.
        val canvas =
            Canvas(bmp).apply {
                if (scale > 1) scale(1f / scale, 1f / scale)
                translate(-bx0.toFloat(), -by0.toFloat())
            }
        val src = Rect((cx0 - bx0) / scale, (cy0 - by0) / scale, up(cx1 - bx0), up(cy1 - by0))
        // At a scale above 1 the last cache px of an edge tile can reach past the canvas; the overlay clips there.
        val dst =
            RectF(
                cx0.toFloat(),
                cy0.toFloat(),
                (bx0 + src.right * scale).toFloat(),
                (by0 + src.bottom * scale).toFloat(),
            )
        val t = Tile(bmp, canvas, src, dst)
        tiles[slot] = t
        used++
        return t
    }

    /**
     * Rasterises the stamps queued since the last frame and returns the cache's canvas bounds in [out]; false when
     * nothing is cached yet. Drawing thread only.
     */
    internal fun prepare(out: RectF): Boolean =
        synchronized(this) {
            take()
            if (bounds.left >= bounds.right) return false
            out.set(bounds)
            true
        }

    /** Draws the cached coverage onto [canvas]; [tint] colours the black tiles. Drawing thread only. */
    internal fun drawTiles(
        canvas: Canvas,
        tint: Paint,
    ) = synchronized(this) {
        for (t in tiles) {
            if (t != null) canvas.drawBitmap(t.bitmap, t.src, t.dst, tint)
        }
    }

    /** Canvas px to cache px, rounded up. */
    private fun up(canvasPx: Int): Int = (canvasPx + scale - 1) / scale

    companion object {
        /** Tile side in cache px. */
        const val TILE = 256

        /**
         * Extra pixels round each tile, so stamps up to this radius near a tile edge are drawn unclipped (the
         * rasteriser takes a different, slightly different anti-aliasing path for small shapes it has to clip).
         */
        const val APRON = 20

        /** Most the tiles may take if a stroke covers the whole canvas. */
        const val BUDGET_BYTES = 40L * 1024 * 1024

        /** One tile's bytes at most: (256 + 2 × 20)² px × 4 bytes, about 342 KB. */
        const val TILE_BYTES = (TILE + 2L * APRON) * (TILE + 2L * APRON) * 4L

        /**
         * Canvas px per cache px for a [width] × [height] canvas: the smallest power of two whose tiles over the
         * whole canvas fit [BUDGET_BYTES]. 1 for every canvas up to about 2750 px square.
         */
        fun scaleFor(
            width: Int,
            height: Int,
        ): Int {
            var s = 1
            while (s < MAX_SCALE) {
                val cell = TILE.toLong() * s
                val tiles = ((width + cell - 1) / cell) * ((height + cell - 1) / cell)
                if (tiles * TILE_BYTES <= BUDGET_BYTES) break
                s *= 2
            }
            return s
        }

        /** 8192 px canvases fit at ¼; the cap only guards against absurd sizes. */
        private const val MAX_SCALE = 16

        /** x, y, radius, alpha, aspect, angle, spin. */
        private const val FIELDS = 7

        /** Anti-aliasing and filtering reach past a stamp's radius. */
        private const val PAD = 2f
    }
}
