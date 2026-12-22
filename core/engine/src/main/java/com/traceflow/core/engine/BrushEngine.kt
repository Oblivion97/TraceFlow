package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.traceflow.core.domain.DynamicsMath
import com.traceflow.core.domain.FlowMath
import com.traceflow.core.domain.JitterMath
import com.traceflow.core.domain.TipReach
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PaperGrain
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.domain.model.TipRotation
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A line piece of a stroke. x0==x1 && y0==y1 means a dot. [alpha] is the pressure → opacity strength
 * (255 = full); [base] is the width before taper and [pos] the distance along the stroke, so the end
 * can be tapered once the stroke's length is known.
 */
class Seg(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val w: Float,
    val alpha: Int = OPAQUE_ALPHA,
    val base: Float = w,
    val pos: Float = 0f,
)

/**
 * A round stamp: soft (airbrush) or hard (flow strokes, B-01). [base] is the radius before taper and
 * [pos] the distance along the stroke. [aspect] < 1 flattens it across [angle] (degrees) for a tilted pen.
 * With a tip image (B-03) the image is turned by [angle], flattened by [aspect], and spun by [spin] degrees
 * of seeded jitter inside that outline.
 */
class Dab(
    val x: Float,
    val y: Float,
    val r: Float,
    val alpha: Int,
    val soft: Boolean = true,
    val base: Float = r,
    val pos: Float = 0f,
    val aspect: Float = 1f,
    val angle: Float = 0f,
    val spin: Float = 0f,
)

private const val OPAQUE_ALPHA = 255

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

    /** Pressure, speed, taper and tilt response, resolved once per stroke (B-02). */
    val dynamics: BrushDynamics = brush.effectiveDynamics

    /** Stamp shape (B-03); null = the classic round. The airbrush keeps its own soft dabs. */
    val tip: BrushTip? = brush.tip?.takeIf { brush.kind != BrushKind.AIRBRUSH }

    /** The tip drawn as an image; null for the classic round (drawn as circles, exactly as before). */
    val tipImage: BrushTip? = tip?.takeUnless { it.isRound }

    /** Seeded per-stamp variation (B-03). */
    val jitter: BrushJitter = if (brush.kind == BrushKind.AIRBRUSH) BrushJitter.NONE else brush.effectiveJitter

    /** Step between stamps as a fraction of their diameter. */
    val spacing: Float = tip?.spacing ?: FlowMath.SPACING

    /** Canvas-fixed paper grain (B-03), applied to the whole stroke as a mask. */
    val grain: PaperGrain? = brush.grain?.takeIf { it.strength > 0f && it.scale > 0f }

    /** Painted as hard stamps (low flow, a pressure → flow curve, a tip or jitter) rather than solid segments. */
    val stamped: Boolean = FlowMath.usesStamps(brush.kind, brush.flow, dynamics, tip, jitter)

    /** Jitter seed, from the first point: the same input always gives the same stamps. */
    internal var seed = 0L

    /** Flat and bristle tips: turned to the pen's lean or to the direction of travel. */
    val turned: Boolean = tip?.rotation == TipRotation.PEN

    /**
     * Turned tips follow the pen's lean rather than the direction of travel. Set once the pen reports a lean
     * (at the start or later in the stroke) and kept for the rest of it, so the tip never flips back and forth.
     */
    internal var penAngle = false

    /**
     * A fixed nib angle in radians (B-04, calligraphy and chisel tips): a turned tip without a pen lean holds it
     * instead of following the path. Null = follow the path.
     */
    internal val nibAngle: Float? = dynamics.nibAngle?.takeIf { turned }?.let { it / RAD_TO_DEG }

    /** A turned tip that faces the direction of travel: no pen lean (yet) and no fixed nib. */
    internal val followsPath: Boolean get() = turned && !penAngle && nibAngle == null

    /**
     * A turned tip's first stamp, held back until the direction of travel is known (QA B-03 bug 1): placed by
     * the first movement, or at pen-up for a tap.
     */
    internal var firstPending = false

    /** Direction of travel of the piece being stamped, radians. */
    internal var heading = 0f

    /**
     * Solid segments carry their own pressure → opacity strength. Within the stroke the strongest ink
     * wins (see [drawGraded]): no dark beads where round ends overlap, and a light pass never takes away
     * ink the same stroke already laid.
     */
    val graded: Boolean =
        !eraser && !stamped && brush.kind != BrushKind.AIRBRUSH && !dynamics.opacity.isFlat

    /** Distance travelled along the (smoothed) path so far, in canvas px. */
    var travelled = 0f
        internal set

    /** Smoothed pen speed, canvas px per ms. */
    var speed = 0f
        internal set

    /** Pressure at the first point (a tap's strength). */
    internal var startPressure = 1f

    /**
     * A clean shape from hold-to-snap: drawn at an even width, with no taper, speed or tilt, so a
     * circle doesn't get a thin spot where it started.
     */
    var shaped = false
        internal set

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
        travelled = 0f
        speed = 0f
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

/** Smallest stamp or line width, in px, so a stroke never vanishes at a taper tip. */
private const val MIN_WIDTH = 0.5f

private const val RAD_TO_DEG = (180.0 / PI).toFloat()

/** Tilt (radians) above which the S Pen's lean direction is trusted to turn flat and bristle tips. */
private const val PEN_ANGLE_TILT = 0.2f

/** Turns input points into stroke geometry and renders it. */
class BrushEngine {
    private val linePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val dabPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { style = Paint.Style.FILL }
    private val eraseMode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)

    /** A grained eraser is drawn into its own layer first; this layer then erases. */
    private val erasingLayer = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val grainCutter = GrainCutter()
    private val maxMode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
    private val coverageLayer = Paint()
    private var coverageColor = 0
    private val blurCache = HashMap<Int, BlurMaskFilter>()
    private val oval = RectF()

    fun start(
        stroke: LiveStroke,
        p: StrokePoint,
    ) {
        stroke.last = p
        stroke.startPressure = p.pressure
        stroke.seed = JitterMath.seed(p.x, p.y, p.pressure)
        stroke.penAngle = stroke.turned && p.tilt > PEN_ANGLE_TILT
        stroke.heading = 0f
        stroke.firstPending = false
        if (stroke.stamped && stroke.followsPath) {
            // Which way to turn the first stamp isn't known yet; the first movement places it at this point
            // (a carry of 0 puts a stamp at the segment's start), already facing the path.
            stroke.firstPending = true
            stroke.dabCarry = 0f
            return
        }
        if (stroke.stamped) {
            val d = addStamp(stroke, p.x, p.y, p.pressure, p.tilt, p.azimuth, stroke.travelled)
            // The first stamp is already down; the next one comes a full step later (not on top of it).
            stroke.dabCarry = FlowMath.step(d, stroke.spacing)
            return
        }
        when (stroke.brush.kind) {
            BrushKind.AIRBRUSH -> addDab(stroke, p.x, p.y, p.pressure, p.tilt, stroke.travelled)
            else -> {
                val base = untapered(stroke, p.pressure, p.tilt)
                val w = tapered(stroke, base, stroke.travelled)
                stroke.segs += Seg(p.x, p.y, p.x, p.y, w, segAlpha(stroke, p.pressure), base, stroke.travelled)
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
        if (!stroke.shaped) stroke.speed = DynamicsMath.nextSpeed(stroke.speed, dist, p.time - from.time)
        if (stroke.stamped) {
            stampAlong(stroke, from, p, dist)
            stroke.travelled += dist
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
                        p.tilt,
                        stroke.travelled + t,
                    )
                    t += spacing
                }
                stroke.dabCarry = t - dist
            }
            else -> {
                val pressure = (from.pressure + p.pressure) / 2f
                val pos = stroke.travelled + dist / 2f
                val base = untapered(stroke, pressure, p.tilt)
                val w = tapered(stroke, base, pos)
                stroke.segs += Seg(from.x, from.y, p.x, p.y, w, segAlpha(stroke, pressure), base, pos)
                stroke.grow(from.x, from.y, w / 2f + 2f)
                stroke.grow(p.x, p.y, w / 2f + 2f)
            }
        }
        stroke.travelled += dist
        stroke.last = p
    }

    /**
     * Called when the stroke ends. The end taper is applied now that the stroke's length is known (and
     * short strokes get a shallower taper, so a tap stays a dot). Then a tap at low flow, which is one
     * stamp (or a few stacked ones) whose strength assumes the overlap of a moving stroke, is reweighted
     * to add up to the flow amount.
     */
    fun finish(stroke: LiveStroke) {
        placePendingFirst(stroke)
        applyTaper(stroke)
        if (!stroke.stamped) return
        val first = stroke.dabs.firstOrNull() ?: return
        // A tap that wobbles a pixel or two is still a tap: if every stamp sits within one stamp
        // width of the first, the k stamps together should make one dot of about the flow amount.
        val isTap = stroke.dabs.all { hypot(it.x - first.x, it.y - first.y) < first.r * 2f }
        if (!isTap) return
        val each = FlowMath.tapStampAlpha(stampTarget(stroke, stroke.startPressure), stroke.dabs.size)
        val alpha = (each * 255f).roundToInt().coerceIn(1, 255)
        // Only ever strengthen: a long jittery hold (many stamps) or a tapering flick (tiny stamps) keeps
        // at least its normal stamp strength instead of fading to nothing.
        for (i in stroke.dabs.indices) {
            val d = stroke.dabs[i]
            if (d.alpha < alpha) {
                stroke.dabs[i] = Dab(d.x, d.y, d.r, alpha, soft = false, d.base, d.pos, d.aspect, d.angle, d.spin)
            }
        }
    }

    /** A tap with a turned tip never moved, so its one stamp is placed now, facing the default way. */
    private fun placePendingFirst(stroke: LiveStroke) {
        if (!stroke.firstPending) return
        stroke.firstPending = false
        val p = stroke.last ?: return
        addStamp(stroke, p.x, p.y, stroke.startPressure, p.tilt, p.azimuth, stroke.travelled)
    }

    /**
     * Re-sizes the stroke's ends from their untapered sizes: the start taper (already drawn live) is
     * made shallower for short strokes and the end taper is added. Only the pieces within a taper
     * length of either end are touched.
     */
    private fun applyTaper(stroke: LiveStroke) {
        val dyn = stroke.dynamics
        if (stroke.shaped || !dyn.hasTaper) return
        val inPx = dyn.taperIn * stroke.brush.size
        val outPx = dyn.taperOut * stroke.brush.size
        val total = stroke.travelled
        val depth = DynamicsMath.taperDepth(total, inPx, outPx)
        for (i in stroke.segs.indices) {
            val g = stroke.segs[i]
            if (g.pos >= inPx && total - g.pos >= outPx) continue
            val f = endsFactor(g.pos, total, inPx, outPx, dyn.taperTip, depth)
            val w = max(MIN_WIDTH, g.base * f)
            if (w == g.w) continue
            stroke.segs[i] = Seg(g.x0, g.y0, g.x1, g.y1, w, g.alpha, g.base, g.pos)
            // A short stroke's start can get wider than it was drawn live; the commit must cover it.
            if (w > g.w) {
                stroke.grow(g.x0, g.y0, w / 2f + 2f)
                stroke.grow(g.x1, g.y1, w / 2f + 2f)
            }
        }
        for (i in stroke.dabs.indices) {
            val d = stroke.dabs[i]
            if (d.pos >= inPx && total - d.pos >= outPx) continue
            val f = endsFactor(d.pos, total, inPx, outPx, dyn.taperTip, depth)
            val r = max(MIN_WIDTH / 2f, d.base * f)
            if (r == d.r) continue
            // Hard stamps stay where they were placed, so a resized one overlaps fewer (or more) neighbours;
            // re-weight it so the pass still lays down the same tone, only narrower.
            val alpha = if (d.soft) d.alpha else FlowMath.resizedStampAlpha(d.alpha, d.r, r)
            stroke.dabs[i] = Dab(d.x, d.y, r, alpha, d.soft, d.base, d.pos, d.aspect, d.angle, d.spin)
            if (r > d.r) stroke.grow(d.x, d.y, if (d.soft) r * 1.6f + 2f else r + 2f)
        }
    }

    private fun endsFactor(
        pos: Float,
        total: Float,
        inPx: Float,
        outPx: Float,
        tip: Float,
        depth: Float,
    ): Float = DynamicsMath.taper(pos, inPx, tip, depth) * DynamicsMath.taper(total - pos, outPx, tip, depth)

    /** Hard stamps every [FlowMath.step] along the path, sized by the dynamics, faint by flow. */
    private fun stampAlong(
        stroke: LiveStroke,
        from: StrokePoint,
        to: StrokePoint,
        dist: Float,
    ) {
        stroke.heading = atan2(to.y - from.y, to.x - from.x)
        // Once the pen leans, a turned tip follows it for the rest of the stroke (QA B-03 O2).
        if (stroke.turned && !stroke.penAngle && to.tilt > PEN_ANGLE_TILT) stroke.penAngle = true
        // The held-back first stamp goes down at the segment's start (carry 0), facing this segment.
        stroke.firstPending = false
        var t = stroke.dabCarry
        while (t <= dist) {
            val f = t / dist
            val pressure = from.pressure + (to.pressure - from.pressure) * f
            val d =
                addStamp(
                    stroke,
                    from.x + (to.x - from.x) * f,
                    from.y + (to.y - from.y) * f,
                    pressure,
                    to.tilt,
                    to.azimuth,
                    stroke.travelled + t,
                )
            t += FlowMath.step(d, stroke.spacing)
        }
        // Carry the leftover distance so spacing stays even across input points.
        stroke.dabCarry = t - dist
    }

    /**
     * Adds one hard stamp and returns its diameter before jitter (which sets the spacing, so jitter never
     * bunches or spreads the stamps).
     */
    private fun addStamp(
        stroke: LiveStroke,
        x: Float,
        y: Float,
        pressure: Float,
        tilt: Float,
        azimuth: Float,
        pos: Float,
    ): Float {
        val base = untapered(stroke, pressure, tilt)
        val d = tapered(stroke, base, pos)
        // Turned tips (flat, bristle) get their direction from the pen or the path, not tilt flattening.
        val turned = stroke.turned
        val aspect =
            if (stroke.shaped || turned) 1f else DynamicsMath.tiltAspect(tilt, stroke.dynamics.tiltFlatten)
        val facing = if (stroke.penAngle) azimuth else stroke.nibAngle ?: stroke.heading
        val angle =
            when {
                turned -> facing * RAD_TO_DEG
                aspect < 1f -> azimuth * RAD_TO_DEG
                else -> 0f
            }
        // Stamps overlap over the tip's reach along the path, not its diameter (a flat nib across its edge reaches
        // only its thin side); 1 for every tip that isn't turned, so those are exactly as before (QA B-04 bug 1).
        val reach = if (turned) TipReach.along(stroke.tip, facing - stroke.heading) else 1f
        val a = FlowMath.stampAlpha(stampTarget(stroke, pressure), d * reach, FlowMath.step(d, stroke.spacing))
        val alpha = (a * 255f).roundToInt().coerceIn(1, 255)
        // Seeded jitter: a pure function of the stroke's seed and this stamp's index.
        val j = stroke.jitter
        val i = stroke.dabs.size
        val seed = stroke.seed
        val k = JitterMath.sizeFactor(seed, i, j.size)
        val sx = x + JitterMath.offset(seed, i, JitterMath.X, j.position, d)
        val sy = y + JitterMath.offset(seed, i, JitterMath.Y, j.position, d)
        val spin = JitterMath.angleDegrees(seed, i, j.angle)
        val r = d / 2f * k
        stroke.dabs += Dab(sx, sy, r, alpha, false, base / 2f * k, pos, aspect, angle, spin)
        stroke.grow(sx, sy, r + 2f)
        return d
    }

    private fun addDab(
        stroke: LiveStroke,
        x: Float,
        y: Float,
        pressure: Float,
        tilt: Float,
        pos: Float,
    ) {
        val base = untapered(stroke, pressure, tilt)
        val r = tapered(stroke, base, pos) / 2f
        // The airbrush's pressure → flow curve is its alpha range (10..55 of 255), shaped by the
        // app's pressure setting like every other pressure response.
        val dyn = stroke.dynamics
        val g = stroke.brush.pressureCurve.gamma
        val strength = dyn.flow.at(pressure, g) * dyn.opacity.at(pressure, g)
        val a = (BrushDynamics.AIRBRUSH_MAX_ALPHA * strength).roundToInt().coerceIn(0, 255)
        stroke.dabs += Dab(x, y, r, a, soft = true, base = base / 2f, pos = pos)
        stroke.grow(x, y, r * 1.6f + 2f)
    }

    /** How much of the colour one pass of stamps lays down here: Flow × pressure flow × pressure opacity. */
    private fun stampTarget(
        stroke: LiveStroke,
        pressure: Float,
    ): Float {
        val dyn = stroke.dynamics
        val g = stroke.brush.pressureCurve.gamma
        return (stroke.brush.flow * dyn.flow.at(pressure, g) * dyn.opacity.at(pressure, g)).coerceIn(0f, 1f)
    }

    private fun segAlpha(
        stroke: LiveStroke,
        pressure: Float,
    ): Int {
        if (!stroke.graded) return OPAQUE_ALPHA
        val o = stroke.dynamics.opacity.at(pressure, stroke.brush.pressureCurve.gamma)
        return (o * 255f).roundToInt().coerceIn(1, 255)
    }

    /** Width before taper: the brush's base size through the pressure curve, speed and tilt. */
    private fun untapered(
        stroke: LiveStroke,
        pressure: Float,
        tilt: Float,
    ): Float {
        val b = stroke.brush
        val dyn = stroke.dynamics
        var w = kindBase(b) * dyn.size.at(pressure, b.pressureCurve.gamma)
        if (!stroke.shaped) {
            w *= DynamicsMath.speedFactor(stroke.speed, dyn.speedThinning)
            w *= DynamicsMath.tiltSizeFactor(tilt, dyn.tiltSize)
        }
        return max(MIN_WIDTH, w)
    }

    /** Width with the start taper, which can be drawn live because the start is already known. */
    private fun tapered(
        stroke: LiveStroke,
        base: Float,
        pos: Float,
    ): Float {
        val dyn = stroke.dynamics
        if (stroke.shaped || dyn.taperIn <= 0f) return base
        return max(MIN_WIDTH, base * DynamicsMath.taper(pos, dyn.taperIn * stroke.brush.size, dyn.taperTip))
    }

    private fun kindBase(b: BrushSettings): Float = if (b.kind == BrushKind.PENCIL) b.size * 0.6f else b.size

    /**
     * Draws the stroke's geometry onto [canvas]. Non-eraser strokes are drawn opaque;
     * the caller wraps them in a saveLayerAlpha for opacity. Erasers use DST_OUT.
     *
     * Paper grain (B-03) masks the finished stroke, in canvas coordinates. Inside the caller's opacity layer
     * there is only this stroke, so the mask touches nothing else. A grained eraser gets its own layer.
     */
    fun render(
        canvas: Canvas,
        s: LiveStroke,
    ) {
        val grain = s.grain
        if (grain == null) {
            drawShapes(canvas, s, erase = s.eraser)
            return
        }
        if (!s.eraser) {
            drawShapes(canvas, s, erase = false)
            grainCutter.cut(canvas, s.dirty, grain)
            return
        }
        val sc = canvas.saveLayer(s.dirty, erasingLayer)
        drawShapes(canvas, s, erase = false)
        grainCutter.cut(canvas, s.dirty, grain)
        canvas.restoreToCount(sc)
    }

    /** The stroke's segments and stamps; [erase] draws them with DST_OUT. */
    private fun drawShapes(
        canvas: Canvas,
        s: LiveStroke,
        erase: Boolean,
    ) {
        val color = if (s.eraser) Color.BLACK else (s.brush.color or 0xFF000000.toInt())
        if (s.graded) {
            // Only the caller's opacity layer goes around it; the stroke's colour comes from the filter.
            if (coverageLayer.colorFilter == null || coverageColor != color) {
                coverageLayer.colorFilter = coverageFilter(color, OPAQUE_ALPHA)
                coverageColor = color
            }
            linePaint.xfermode = maxMode
            canvas.drawGraded(s.dirty, coverageLayer) {
                for (g in s.segs) drawGradedSeg(g.x0, g.y0, g.x1, g.y1, g.w, g.alpha, linePaint)
            }
            linePaint.xfermode = null
            return
        }
        linePaint.color = color
        linePaint.xfermode = if (erase) eraseMode else null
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
            dabPaint.xfermode = if (erase) eraseMode else null
            // Erasers draw straight onto the layer (no opacity layer around them), so scale by opacity here.
            val scale = if (s.eraser) s.strokeAlpha / 255f else 1f
            val tip = s.tipImage
            for (d in s.dabs) {
                dabPaint.alpha = (d.alpha * scale).roundToInt().coerceIn(0, 255)
                if (d.soft) {
                    dabPaint.maskFilter = blurFor(d.r)
                    canvas.drawCircle(d.x, d.y, d.r * 0.6f, dabPaint)
                } else if (tip != null) {
                    dabPaint.maskFilter = null
                    canvas.drawTip(TipBitmaps.tip(tip, d.r * 2f), d.x, d.y, d.r, d.aspect, d.angle, d.spin, dabPaint)
                } else {
                    dabPaint.maskFilter = null
                    canvas.drawStamp(d.x, d.y, d.r, d.aspect, d.angle, dabPaint, oval)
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
 * Pressure → opacity strokes (B-02): within one stroke the strongest ink wins, as a pencil going back over
 * its own line never lightens it. Each piece's strength is drawn as a grey level into a black, opaque
 * layer with LIGHTEN, which for opaque pixels is a per-pixel max (anti-aliased edges blend by coverage,
 * so overlapping round ends make no beads). [layer]'s [coverageFilter] then turns grey into the stroke
 * colour's alpha when the layer is composited.
 */
internal inline fun Canvas.drawGraded(
    bounds: RectF,
    layer: Paint,
    pieces: Canvas.() -> Unit,
) {
    val sc = saveLayer(bounds, layer)
    drawColor(Color.BLACK)
    pieces()
    restoreToCount(sc)
}

/** One graded piece: [alpha] as a grey level, drawn with the caller's max-blending [paint]. */
internal fun Canvas.drawGradedSeg(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    w: Float,
    alpha: Int,
    paint: Paint,
) {
    paint.color = Color.rgb(alpha, alpha, alpha)
    paint.strokeWidth = w
    if (x0 == x1 && y0 == y1) drawPoint(x0, y0, paint) else drawLine(x0, y0, x1, y1, paint)
}

/** Maps a grey-level coverage layer to [color] with alpha = grey × [alpha] / 255. */
internal fun coverageFilter(
    color: Int,
    alpha: Int,
): ColorMatrixColorFilter =
    ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                0f, 0f, 0f, 0f, Color.red(color).toFloat(),
                0f, 0f, 0f, 0f, Color.green(color).toFloat(),
                0f, 0f, 0f, 0f, Color.blue(color).toFloat(),
                alpha / 255f, 0f, 0f, 0f, 0f,
            ),
        ),
    )

/** A hard stamp: a circle, or for a tilted pen an ellipse along [angle] degrees, [aspect] as thick. */
internal fun Canvas.drawStamp(
    x: Float,
    y: Float,
    r: Float,
    aspect: Float,
    angle: Float,
    paint: Paint,
    scratch: RectF,
) {
    if (aspect >= 1f) {
        drawCircle(x, y, r, paint)
        return
    }
    val sc = save()
    rotate(angle, x, y)
    scratch.set(x - r, y - r * aspect, x + r, y + r * aspect)
    drawOval(scratch, paint)
    restoreToCount(sc)
}

/** The unit square a tip image is drawn into, scaled to the stamp. Read only. */
private val UNIT_SQUARE = RectF(-1f, -1f, 1f, 1f)

/**
 * A tip image stamp (B-03): turned by [angle] and flattened across it by [aspect] (the stamp's outline, as for
 * [drawStamp]), with the image spun by [spin] degrees of jitter inside that outline. The paint's colour tints
 * the ALPHA_8 image. Allocation free: it runs for every stamp.
 */
@Suppress("LongParameterList")
internal fun Canvas.drawTip(
    image: Bitmap,
    x: Float,
    y: Float,
    r: Float,
    aspect: Float,
    angle: Float,
    spin: Float,
    paint: Paint,
) {
    val sc = save()
    translate(x, y)
    if (angle != 0f) rotate(angle)
    scale(r, r * aspect)
    if (spin != 0f) rotate(spin)
    drawBitmap(image, null, UNIT_SQUARE, paint)
    restoreToCount(sc)
}

/**
 * Cuts the paper's valleys out of what was just drawn (B-03): DST_OUT through a repeating grain tile. The
 * shader lives in the canvas's own coordinates, so the grain is fixed to the paper: the same spot on the
 * drawing gets the same grain whichever stroke covers it, and it moves with the drawing when the view pans,
 * zooms or rotates. One per thread (its paint and shader aren't shared).
 */
internal class GrainCutter {
    // Filtered like the canvas view draws layers, so zoomed live ink shows the grain as the committed layer will.
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private var shader: BitmapShader? = null
    private var scale = 1f
    private val matrix = Matrix()

    fun cut(
        canvas: Canvas,
        bounds: RectF,
        grain: PaperGrain,
    ) {
        val sh =
            shader ?: TipBitmaps.grainShader().also {
                shader = it
                paint.shader = it
            }
        if (grain.scale != scale) {
            scale = grain.scale
            matrix.setScale(scale, scale)
            sh.setLocalMatrix(matrix)
        }
        paint.alpha = (grain.strength.coerceIn(0f, 1f) * 255f).roundToInt()
        canvas.drawRect(bounds, paint)
    }
}

/**
 * Thread-safe snapshot of a live stroke's geometry: plain arrays and its own paints, so it can be
 * drawn on the front-buffer render thread while the main thread keeps extending the real stroke.
 */
class LivePreview private constructor(
    /** x0, y0, x1, y1, width, alpha per segment. */
    private val segs: FloatArray,
    /** x, y, radius, alpha, soft (1/0), aspect, angle, spin per stamp. */
    private val dabs: FloatArray,
    private val style: Style,
    val canvasWidth: Int,
    val canvasHeight: Int,
    /**
     * Stamps already sent to the overlay (B-04, O1). When set, [dabs] holds only the stamps bridging to the nib, and
     * the stroke's own stamps are drawn from the cache, so a frame costs the new stamps rather than the whole stroke.
     */
    private val cache: StampCache? = null,
) {
    /** How the stroke looks, apart from its geometry. */
    internal class Style(
        val color: Int,
        val alpha: Int,
        /** Segments carry their own alpha; the strongest wins (see [LiveStroke.graded]). */
        val graded: Boolean,
        /** Tip image for hard stamps (B-03); null = circles. */
        val tip: BrushTip?,
        /** Canvas-fixed grain over the whole stroke (B-03). */
        val grain: PaperGrain?,
    )

    private val color = style.color
    private val alpha = style.alpha

    private val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = this@LivePreview.color
            if (this@LivePreview.style.graded) xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        }

    /** Graded strokes: one layer that both tints the coverage and applies the stroke's opacity. */
    private val coverageLayer =
        if (style.graded) Paint().also { it.colorFilter = coverageFilter(this.color, this.alpha) } else null
    private val layerBounds = RectF()
    private val grainBounds = RectF()
    private val dab = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = this@LivePreview.color }
    private val oval = RectF()

    /** Stamps this frame carries itself: the whole stroke, or with a [cache] only the bridge to the nib (tests). */
    val ownStamps: Int get() = dabs.size / DAB_FIELDS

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
            i += SEG_FIELDS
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
        val grain = style.grain
        if (cache != null) {
            drawCached(canvas, cache, grain)
            return
        }
        if (grain == null) {
            drawStroke(canvas)
            return
        }
        // The whole stroke in its own layer, so the grain cuts only the stroke (as on commit).
        grainBounds.set(boundsLeft, boundsTop, boundsRight, boundsBottom)
        val sc = canvas.saveLayer(grainBounds, null)
        drawStroke(canvas)
        CUTTERS.get()?.cut(canvas, grainBounds, grain)
        canvas.restoreToCount(sc)
    }

    /**
     * The stroke from its [StampCache] (O1): new stamps go into the cache, then the cached coverage, tinted, plus
     * the bridge to the nib, all inside one layer that takes the grain and the stroke's opacity, as on commit.
     */
    private fun drawCached(
        canvas: Canvas,
        cache: StampCache,
        grain: PaperGrain?,
    ) {
        val bounds = grainBounds
        val cached = cache.prepare(bounds)
        if (dabs.isNotEmpty()) {
            if (cached) {
                bounds.union(boundsLeft, boundsTop, boundsRight, boundsBottom)
            } else {
                bounds.set(boundsLeft, boundsTop, boundsRight, boundsBottom)
            }
        } else if (!cached) {
            return
        }
        val sc =
            if (grain == null && alpha >= OPAQUE) {
                canvas.save()
            } else {
                canvas.saveLayerAlpha(bounds, alpha)
            }
        if (cached) cache.drawTiles(canvas, tint)
        drawDabs(canvas)
        if (grain != null) CUTTERS.get()?.cut(canvas, bounds, grain)
        canvas.restoreToCount(sc)
    }

    /** Colours the cache's alpha tiles. */
    private val tint =
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(this@LivePreview.color, PorterDuff.Mode.SRC_IN)
        }

    private fun drawStroke(canvas: Canvas) {
        if (coverageLayer != null) {
            layerBounds.set(boundsLeft, boundsTop, boundsRight, boundsBottom)
            canvas.drawGraded(layerBounds, coverageLayer) {
                var j = 0
                while (j < segs.size) {
                    drawGradedSeg(
                        segs[j],
                        segs[j + 1],
                        segs[j + 2],
                        segs[j + 3],
                        segs[j + 4],
                        segs[j + 5].toInt(),
                        line,
                    )
                    j += SEG_FIELDS
                }
            }
            return
        }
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
            i += SEG_FIELDS
        }
        drawDabs(canvas)
        canvas.restoreToCount(sc)
    }

    private fun drawDabs(canvas: Canvas) {
        val tip = style.tip
        var i = 0
        while (i < dabs.size) {
            val r = dabs[i + 2]
            dab.alpha = dabs[i + 3].toInt()
            if (dabs[i + 4] > 0f) {
                dab.maskFilter = BlurMaskFilter(max(1f, r * 0.6f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawCircle(dabs[i], dabs[i + 1], r * 0.6f, dab)
            } else if (tip != null) {
                dab.maskFilter = null
                val image = TipBitmaps.tip(tip, r * 2f)
                canvas.drawTip(image, dabs[i], dabs[i + 1], r, dabs[i + 5], dabs[i + 6], dabs[i + 7], dab)
            } else {
                dab.maskFilter = null
                canvas.drawStamp(dabs[i], dabs[i + 1], r, dabs[i + 5], dabs[i + 6], dab, oval)
            }
            i += DAB_FIELDS
        }
    }

    companion object {
        private const val OPAQUE = 255
        private const val SEG_FIELDS = 6
        private const val DAB_FIELDS = 8

        /** Same as [BrushEngine.extend]'s smallest move, in canvas px. */
        private const val MIN_MOVE = 0.3f

        /** One grain cutter per drawing thread (main for tests and the normal path, the overlay's render thread). */
        private val CUTTERS = ThreadLocal.withInitial { GrainCutter() }

        /** Stamps from the stroke's last point through [tail], spaced and faint like the stroke's own. */
        private fun stampTail(
            s: LiveStroke,
            tail: List<StrokePoint>,
        ): FloatArray {
            var from = s.last ?: return FloatArray(0)
            if (tail.isEmpty()) return FloatArray(0)
            val last = s.dabs.lastOrNull { !it.soft }
            val diameter = last?.let { it.r * 2f } ?: s.brush.size
            val step = FlowMath.step(diameter, s.spacing)
            val alpha = last?.alpha?.toFloat() ?: (FlowMath.stampAlpha(s.brush.flow, diameter, step) * 255f)
            val aspect = last?.aspect ?: 1f
            val lastAngle = last?.angle ?: 0f
            // A turned tip following the path faces each bridge segment (also before its first real stamp).
            val facePath = s.followsPath
            val spin = last?.spin ?: 0f
            val out = ArrayList<Float>()
            // A held-back first stamp (turned tip, pen not moved far yet) is shown at the start of the bridge.
            var carry = if (s.firstPending) 0f else step
            for (p in tail) {
                val dist = kotlin.math.hypot(p.x - from.x, p.y - from.y)
                // No direction yet: don't guess one (that was the stray start mark).
                if (facePath && dist < MIN_MOVE) continue
                val angle = if (facePath) atan2(p.y - from.y, p.x - from.x) * RAD_TO_DEG else lastAngle
                var t = carry
                while (t <= dist) {
                    val f = t / dist
                    out +=
                        listOf(
                            from.x + (p.x - from.x) * f,
                            from.y + (p.y - from.y) * f,
                            diameter / 2f,
                            alpha,
                            0f,
                            aspect,
                            angle,
                            spin,
                        )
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
            cache: StampCache? = null,
        ): LivePreview {
            // Stamped strokes (airbrush, flow < 1) get no predicted tail: a faint tail would add ink.
            val stamped = s.brush.kind == BrushKind.AIRBRUSH || s.stamped
            val drawTail = !stamped && s.last != null && tail.isNotEmpty()
            val firstSeg = fromSeg.coerceIn(0, s.segs.size)
            // With a cache the stroke's stamps travel through it; this frame carries only the bridge to the nib.
            cache?.feed()
            val firstDab = if (cache != null) s.dabs.size else fromDab.coerceIn(0, s.dabs.size)
            val n = (s.segs.size - firstSeg) + if (drawTail) tail.size else 0
            val segs = FloatArray(n * SEG_FIELDS)
            var k = 0
            for (idx in firstSeg until s.segs.size) {
                val g = s.segs[idx]
                segs[k++] = g.x0
                segs[k++] = g.y0
                segs[k++] = g.x1
                segs[k++] = g.y1
                segs[k++] = g.w
                segs[k++] = g.alpha.toFloat()
            }
            if (drawTail) {
                // Predicted points continue from the last real one at the current width and strength.
                var from = requireNotNull(s.last) { "drawTail implies a last point" }
                val lastSeg = s.segs.lastOrNull()
                val width = lastSeg?.w ?: s.brush.size
                val segAlpha = (lastSeg?.alpha ?: OPAQUE).toFloat()
                for (p in tail) {
                    segs[k++] = from.x
                    segs[k++] = from.y
                    segs[k++] = p.x
                    segs[k++] = p.y
                    segs[k++] = width
                    segs[k++] = segAlpha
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
                dabs[d++] = b.aspect
                dabs[d++] = b.angle
                dabs[d++] = b.spin
            }
            tailStamps.copyInto(dabs, d)
            val style = Style(s.brush.color or 0xFF000000.toInt(), alpha, s.graded, s.tipImage, s.grain)
            return LivePreview(segs, dabs, style, w, h, cache)
        }
    }
}
