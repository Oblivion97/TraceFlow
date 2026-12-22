package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.TipRotation
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How far a turned tip (flat, bristle) reaches along the path, as a fraction of its diameter (QA B-04 bug 1).
 *
 * Low-flow stamps are made faint enough that the stamps overlapping one spot add up to the flow
 * ([FlowMath.stampAlpha]). That count is the tip's reach along the path divided by the step. A round stamp
 * reaches its whole diameter; a flat nib dragged across its edge reaches only its thin side, so far fewer stamps
 * overlap and, calibrated as round, the stroke got a fifth of its ink. Tips that are not turned (round, pencil,
 * charcoal, chalk) reach their diameter in every direction, so for them nothing changes.
 *
 * The reach is measured from the tip's own image ([TipShapes.mask]) along its two axes (per row and column, the
 * inked length relative to its strongest value, so the tip's texture doesn't count), and in between it follows
 * the ellipse through both. Pure and allocation free after the first call.
 */
object TipReach {
    /** Image size the reach is measured at. */
    private const val SIZE = 64

    /** A row or column counts when its strongest value reaches this. */
    private const val INKED = 0.05f

    /** Never less than this fraction, so a stamp's strength stays finite for any tip. */
    private const val MIN_REACH = 0.02f

    /** Reach along the image's x and y axes, per tip ordinal; 1 for tips that aren't turned. */
    private val axes: FloatArray by lazy {
        val out = FloatArray(BrushTip.entries.size * 2) { 1f }
        for (tip in BrushTip.entries) {
            if (tip.rotation != TipRotation.PEN) continue
            val m = TipShapes.mask(tip, SIZE)
            out[tip.ordinal * 2] = reach(m, alongX = true)
            out[tip.ordinal * 2 + 1] = reach(m, alongX = false)
        }
        out
    }

    /**
     * Fraction of [tip]'s diameter it covers along a path running at [relative] radians from the tip's image x axis
     * (0 = the stamp faces the path). 1 for no tip and for tips that aren't turned.
     */
    fun along(
        tip: BrushTip?,
        relative: Float,
    ): Float {
        if (tip == null || tip.rotation != TipRotation.PEN) return 1f
        val ex = axes[tip.ordinal * 2]
        val ey = axes[tip.ordinal * 2 + 1]
        val c = cos(relative) / ex
        val s = sin(relative) / ey
        return (1f / sqrt(c * c + s * s)).coerceIn(MIN_REACH, 1f)
    }

    /** Mean inked length of the image's rows ([alongX]) or columns, relative to the image side. */
    private fun reach(
        m: FloatArray,
        alongX: Boolean,
    ): Float {
        var total = 0f
        var lines = 0
        for (line in 0 until SIZE) {
            var sum = 0f
            var peak = 0f
            for (k in 0 until SIZE) {
                val v = if (alongX) m[line * SIZE + k] else m[k * SIZE + line]
                sum += v
                if (v > peak) peak = v
            }
            if (peak < INKED) continue
            total += sum / peak
            lines++
        }
        if (lines == 0) return 1f
        return (total / lines / SIZE).coerceIn(MIN_REACH, 1f)
    }
}
