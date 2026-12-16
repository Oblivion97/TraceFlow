package com.traceflow.core.engine

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.traceflow.core.domain.FlowMath
import com.traceflow.core.domain.PressureCurve
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** A line piece of a stroke. x0==x1 && y0==y1 means a dot. */
class Seg(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val w: Float)

/** A round stamp: soft (airbrush) or hard (flow strokes, B-01). */
class Dab(val x: Float, val y: Float, val r: Float, val alpha: Int, val soft: Boolean = true)

/**
 * The stroke being drawn right now. It is kept as geometry (not pixels) so the screen can
 * preview it cheaply on the GPU; pixels are written once, on pen-up.
 */
class LiveStroke(val layer: Layer, val brush: BrushSettings, val eraser: Boolean) {
    val segs = ArrayList<Seg>()
    val dabs = ArrayList<Dab>()
    val dirty = RectF()
    var last: StrokePoint? = null
    var dabCarry = 0f

    fun isEmpty() = segs.isEmpty() && dabs.isEmpty()

    /** Bumped whenever the geometry is rebuilt rather than extended, so incremental viewers redraw it all. */
    var generation = 0
        private set

    /** Drops all geometry so the stroke can be rebuilt (used when it snaps to a shape). */
    fun clearGeometry() {
        generation++
        segs.clear()
        dabs.clear()
        dirty.setEmpty()
        last = null
        dabCarry = 0f
    }

    /** Alpha (0..255) the whole stroke is composited with, so overlaps never darken. */
    val strokeAlpha: Int
        get() =
            (brush.opacity.coerceIn(0f, 1f) * kindOpacity(brush.kind) * 255f)
                .roundToInt().coerceIn(0, 255)

    internal fun grow(
        x: Float,
        y: Float,
        radius: Float,
    ) {
        val r = RectF(x - radius, y - radius, x + radius, y + radius)
        if (dirty.isEmpty) dirty.set(r) else dirty.union(r)
    }
}

private fun kindOpacity(kind: BrushKind) =
    when (kind) {
        BrushKind.PENCIL -> 0.85f
        BrushKind.MARKER -> 0.6f
        else -> 1f
    }

/** Turns input points into stroke geometry and renders it. */
class BrushEngine {
    private val linePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val dabPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eraseMode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private val blurCache = HashMap<Int, BlurMaskFilter>()

    fun start(
        stroke: LiveStroke,
        p: StrokePoint,
    ) {
        stroke.last = p
        if (FlowMath.usesStamps(stroke.brush.kind, stroke.brush.flow)) {
            addStamp(stroke, p.x, p.y, p.pressure)
            // The first stamp is already down; the next one comes a full step later (not on top of it).
            stroke.dabCarry = FlowMath.step(widthFor(stroke.brush, p.pressure))
            return
        }
        when (stroke.brush.kind) {
            BrushKind.AIRBRUSH -> addDab(stroke, p.x, p.y, p.pressure)
            else -> {
                val w = widthFor(stroke.brush, p.pressure)
                stroke.segs += Seg(p.x, p.y, p.x, p.y, w)
                stroke.grow(p.x, p.y, w / 2f + 2f)
            }
        }
    }

    fun extend(
        stroke: LiveStroke,
        p: StrokePoint,
    ) {
        val from = stroke.last ?: return start(stroke, p)
        val dist = hypot(p.x - from.x, p.y - from.y)
        if (dist < 0.3f) return
        if (FlowMath.usesStamps(stroke.brush.kind, stroke.brush.flow)) {
            stampAlong(stroke, from, p, dist)
            stroke.last = p
            return
        }
        when (stroke.brush.kind) {
            BrushKind.AIRBRUSH -> {
                val spacing = max(1f, stroke.brush.size * 0.12f)
                var t = stroke.dabCarry
                while (t <= dist) {
                    val f = t / dist
                    addDab(
                        stroke,
                        from.x + (p.x - from.x) * f,
                        from.y + (p.y - from.y) * f,
                        from.pressure + (p.pressure - from.pressure) * f,
                    )
                    t += spacing
                }
                stroke.dabCarry = t - dist
            }
            else -> {
                val w = widthFor(stroke.brush, (from.pressure + p.pressure) / 2f)
                stroke.segs += Seg(from.x, from.y, p.x, p.y, w)
                stroke.grow(from.x, from.y, w / 2f + 2f)
                stroke.grow(p.x, p.y, w / 2f + 2f)
            }
        }
        stroke.last = p
    }

    /**
     * Called when the stroke ends. A tap at low flow is one stamp (or a few stacked ones), whose
     * strength assumes the overlap of a moving stroke; alone it would be nearly invisible, so the
     * tap's stamps are reweighted to add up to the flow amount.
     */
    fun finish(stroke: LiveStroke) {
        if (!FlowMath.usesStamps(stroke.brush.kind, stroke.brush.flow)) return
        val first = stroke.dabs.firstOrNull() ?: return
        // A tap that wobbles a pixel or two is still a tap: if every stamp sits within one stamp
        // width of the first, the k stamps together should make one dot of about the flow amount.
        val isTap = stroke.dabs.all { hypot(it.x - first.x, it.y - first.y) < first.r * 2f }
        if (!isTap) return
        val each = FlowMath.tapStampAlpha(stroke.brush.flow, stroke.dabs.size)
        val alpha = (each * 255f).roundToInt().coerceIn(1, 255)
        // Only ever strengthen: a long jittery hold (many stamps) or a tapering flick (tiny stamps) keeps
        // at least its normal stamp strength instead of fading to nothing.
        for (i in stroke.dabs.indices) {
            val d = stroke.dabs[i]
            if (d.alpha < alpha) stroke.dabs[i] = Dab(d.x, d.y, d.r, alpha, soft = false)
        }
    }

    /** Hard round stamps every [FlowMath.step] along the path, sized by pressure, faint by flow. */
    private fun stampAlong(
        stroke: LiveStroke,
        from: StrokePoint,
        to: StrokePoint,
        dist: Float,
    ) {
        var t = stroke.dabCarry
        while (t <= dist) {
            val f = t / dist
            val pressure = from.pressure + (to.pressure - from.pressure) * f
            addStamp(stroke, from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f, pressure)
            t += FlowMath.step(widthFor(stroke.brush, pressure))
        }
        // Carry the leftover distance so spacing stays even across input points.
        stroke.dabCarry = t - dist
    }

    private fun addStamp(
        stroke: LiveStroke,
        x: Float,
        y: Float,
        pressure: Float,
    ) {
        val d = widthFor(stroke.brush, pressure)
        val a = FlowMath.stampAlpha(stroke.brush.flow, d, FlowMath.step(d))
        stroke.dabs += Dab(x, y, d / 2f, (a * 255f).roundToInt().coerceIn(1, 255), soft = false)
        stroke.grow(x, y, d / 2f + 2f)
    }

    private fun addDab(
        stroke: LiveStroke,
        x: Float,
        y: Float,
        pressure: Float,
    ) {
        val r = stroke.brush.size / 2f
        // The pressure curve shapes airbrush flow the same way it shapes line width.
        val p = pressure.coerceIn(0f, 1f).toDouble().pow(stroke.brush.pressureCurve.gamma.toDouble()).toFloat()
        val a = (10 + 45 * p).roundToInt()
        stroke.dabs += Dab(x, y, r, a)
        stroke.grow(x, y, r * 1.6f + 2f)
    }

    private fun widthFor(
        b: BrushSettings,
        pressure: Float,
    ): Float {
        val g = b.pressureCurve.gamma
        return when (b.kind) {
            BrushKind.PEN -> PressureCurve.width(b.size, pressure, minRatio = 0.1f, gamma = g)
            BrushKind.PENCIL -> PressureCurve.width(b.size * 0.6f, pressure, minRatio = 0.35f, gamma = g)
            BrushKind.MARKER -> b.size
            BrushKind.ERASER -> PressureCurve.width(b.size, pressure, minRatio = 0.5f, gamma = g)
            BrushKind.AIRBRUSH -> b.size
        }
    }

    /**
     * Draws the stroke's geometry onto [canvas]. Non-eraser strokes are drawn opaque;
     * the caller wraps them in a saveLayerAlpha for opacity. Erasers use DST_OUT.
     */
    fun render(
        canvas: Canvas,
        s: LiveStroke,
    ) {
        val color = if (s.eraser) Color.BLACK else (s.brush.color or 0xFF000000.toInt())
        linePaint.color = color
        linePaint.xfermode = if (s.eraser) eraseMode else null
        if (s.eraser) linePaint.alpha = s.strokeAlpha
        for (g in s.segs) {
            linePaint.strokeWidth = g.w
            if (g.x0 == g.x1 && g.y0 == g.y1) {
                canvas.drawPoint(g.x0, g.y0, linePaint)
            } else {
                canvas.drawLine(g.x0, g.y0, g.x1, g.y1, linePaint)
            }
        }
        if (s.dabs.isNotEmpty()) {
            dabPaint.color = color
            dabPaint.xfermode = if (s.eraser) eraseMode else null
            // Erasers draw straight onto the layer (no opacity layer around them), so scale by opacity here.
            val scale = if (s.eraser) s.strokeAlpha / 255f else 1f
            for (d in s.dabs) {
                dabPaint.alpha = (d.alpha * scale).roundToInt().coerceIn(0, 255)
                if (d.soft) {
                    dabPaint.maskFilter = blurFor(d.r)
                    canvas.drawCircle(d.x, d.y, d.r * 0.6f, dabPaint)
                } else {
                    dabPaint.maskFilter = null
                    canvas.drawCircle(d.x, d.y, d.r, dabPaint)
                }
            }
            dabPaint.maskFilter = null
        }
        linePaint.xfermode = null
    }

    private fun blurFor(r: Float): BlurMaskFilter {
        val key = max(1, (r * 0.6f).roundToInt())
        return blurCache.getOrPut(key) { BlurMaskFilter(key.toFloat(), BlurMaskFilter.Blur.NORMAL) }
    }
}

/**
 * Thread-safe snapshot of a live stroke's geometry: plain arrays and its own paints, so it can be
 * drawn on the front-buffer render thread while the main thread keeps extending the real stroke.
 */
class LivePreview private constructor(
    /** x0, y0, x1, y1, width per segment. */
    private val segs: FloatArray,
    /** x, y, radius, alpha, soft (1/0) per stamp. */
    private val dabs: FloatArray,
    private val color: Int,
    private val alpha: Int,
    val canvasWidth: Int,
    val canvasHeight: Int,
) {
    private val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = this@LivePreview.color
        }
    private val dab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@LivePreview.color }

    // Stroke bounds in canvas coordinates, padded by the widest segment or dab.
    private var boundsLeft = Float.MAX_VALUE
    private var boundsTop = Float.MAX_VALUE
    private var boundsRight = -Float.MAX_VALUE
    private var boundsBottom = -Float.MAX_VALUE

    init {
        var i = 0
        while (i < segs.size) {
            val pad = segs[i + 4] / 2f + 2f
            include(segs[i], segs[i + 1], pad)
            include(segs[i + 2], segs[i + 3], pad)
            i += 5
        }
        i = 0
        while (i < dabs.size) {
            include(dabs[i], dabs[i + 1], dabs[i + 2] * 1.6f + 2f)
            i += DAB_FIELDS
        }
        if (boundsLeft > boundsRight) {
            boundsLeft = 0f
            boundsTop = 0f
            boundsRight = 0f
            boundsBottom = 0f
        }
    }

    private fun include(
        x: Float,
        y: Float,
        pad: Float,
    ) {
        boundsLeft = minOf(boundsLeft, x - pad)
        boundsTop = minOf(boundsTop, y - pad)
        boundsRight = maxOf(boundsRight, x + pad)
        boundsBottom = maxOf(boundsBottom, y + pad)
    }

    fun draw(canvas: Canvas) {
        // Opaque strokes need no offscreen layer: allocating one per frame (canvas-sized) was the
        // biggest cost of low-latency ink. Translucent strokes get one only as big as the stroke.
        val sc =
            if (alpha >= OPAQUE) {
                canvas.save()
            } else {
                canvas.saveLayerAlpha(boundsLeft, boundsTop, boundsRight, boundsBottom, alpha)
            }
        var i = 0
        while (i < segs.size) {
            line.strokeWidth = segs[i + 4]
            if (segs[i] == segs[i + 2] && segs[i + 1] == segs[i + 3]) {
                canvas.drawPoint(segs[i], segs[i + 1], line)
            } else {
                canvas.drawLine(segs[i], segs[i + 1], segs[i + 2], segs[i + 3], line)
            }
            i += 5
        }
        i = 0
        while (i < dabs.size) {
            val r = dabs[i + 2]
            dab.alpha = dabs[i + 3].toInt()
            if (dabs[i + 4] > 0f) {
                dab.maskFilter = BlurMaskFilter(max(1f, r * 0.6f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawCircle(dabs[i], dabs[i + 1], r * 0.6f, dab)
            } else {
                dab.maskFilter = null
                canvas.drawCircle(dabs[i], dabs[i + 1], r, dab)
            }
            i += DAB_FIELDS
        }
        canvas.restoreToCount(sc)
    }

    companion object {
        private const val OPAQUE = 255
        private const val DAB_FIELDS = 5

        /** Stamps from the stroke's last point through [tail], spaced and faint like the stroke's own. */
        private fun stampTail(
            s: LiveStroke,
            tail: List<StrokePoint>,
        ): FloatArray {
            var from = s.last ?: return FloatArray(0)
            if (tail.isEmpty()) return FloatArray(0)
            val last = s.dabs.lastOrNull { !it.soft }
            val diameter = last?.let { it.r * 2f } ?: s.brush.size
            val step = FlowMath.step(diameter)
            val alpha = last?.alpha?.toFloat() ?: (FlowMath.stampAlpha(s.brush.flow, diameter, step) * 255f)
            val out = ArrayList<Float>()
            var carry = step
            for (p in tail) {
                val dist = kotlin.math.hypot(p.x - from.x, p.y - from.y)
                var t = carry
                while (t <= dist) {
                    val f = t / dist
                    out += listOf(from.x + (p.x - from.x) * f, from.y + (p.y - from.y) * f, diameter / 2f, alpha, 0f)
                    t += step
                }
                carry = t - dist
                from = p
            }
            return out.toFloatArray()
        }

        internal fun of(
            s: LiveStroke,
            tail: List<StrokePoint>,
            alpha: Int,
            w: Int,
            h: Int,
            fromSeg: Int = 0,
            fromDab: Int = 0,
        ): LivePreview {
            // Stamped strokes (airbrush, flow < 1) get no predicted tail: a faint tail would add ink.
            val stamped = s.brush.kind == BrushKind.AIRBRUSH || FlowMath.usesStamps(s.brush.kind, s.brush.flow)
            val drawTail = !stamped && s.last != null && tail.isNotEmpty()
            val firstSeg = fromSeg.coerceIn(0, s.segs.size)
            val firstDab = fromDab.coerceIn(0, s.dabs.size)
            val n = (s.segs.size - firstSeg) + if (drawTail) tail.size else 0
            val segs = FloatArray(n * 5)
            var k = 0
            for (idx in firstSeg until s.segs.size) {
                val g = s.segs[idx]
                segs[k++] = g.x0
                segs[k++] = g.y0
                segs[k++] = g.x1
                segs[k++] = g.y1
                segs[k++] = g.w
            }
            if (drawTail) {
                // Predicted points continue from the last real one at the current width.
                var from = requireNotNull(s.last) { "drawTail implies a last point" }
                val width = s.segs.lastOrNull()?.w ?: s.brush.size
                for (p in tail) {
                    segs[k++] = from.x
                    segs[k++] = from.y
                    segs[k++] = p.x
                    segs[k++] = p.y
                    segs[k++] = width
                    from = p
                }
            }
            // Stamped strokes: bridge from the smoothed end to the nib (and the prediction) with stamps of the
            // same strength, so low-flow ink stays under the pen like full-flow ink does. Preview only.
            val tailStamps = if (stamped && s.brush.kind != BrushKind.AIRBRUSH) stampTail(s, tail) else FloatArray(0)
            val dabs = FloatArray((s.dabs.size - firstDab) * DAB_FIELDS + tailStamps.size)
            var d = 0
            for (idx in firstDab until s.dabs.size) {
                val b = s.dabs[idx]
                dabs[d++] = b.x
                dabs[d++] = b.y
                dabs[d++] = b.r
                dabs[d++] = b.alpha.toFloat()
                dabs[d++] = if (b.soft) 1f else 0f
            }
            tailStamps.copyInto(dabs, d)
            return LivePreview(segs, dabs, s.brush.color or 0xFF000000.toInt(), alpha, w, h)
        }
    }
}
