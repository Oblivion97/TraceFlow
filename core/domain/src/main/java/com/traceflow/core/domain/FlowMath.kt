package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushKind
import kotlin.math.max
import kotlin.math.pow

/**
 * Flow (B-01): how much ink one pass of a brush lays down. Below full flow a stroke is painted as round
 * stamps placed every [SPACING] of the brush's width. Each stamp is faint enough that, where stamps
 * overlap along the path, one pass adds up to about [flow] coverage — so a light pass stays light and
 * passing again builds the tone up, the way a soft pencil does.
 */
object FlowMath {
    /** Distance between stamps, as a fraction of the stamp's diameter. */
    const val SPACING = 0.1f

    /** Smallest stamp step in pixels, so thin lines don't explode into thousands of stamps. */
    const val MIN_STEP_PX = 0.5f

    /** Flow at or above this draws the classic solid line (exactly as before B-01). */
    private const val SOLID = 0.995f

    /** Whether this brush at this flow is painted as stamps (the airbrush always is, its own way). */
    fun usesStamps(
        kind: BrushKind,
        flow: Float,
    ): Boolean = kind != BrushKind.AIRBRUSH && flow < SOLID

    /** Step between stamps for a stamp of [diameter] px. */
    fun step(diameter: Float): Float = max(MIN_STEP_PX, diameter * SPACING)

    /**
     * Opacity (0..1) of one stamp so that one pass — [diameter] / [step] overlapping stamps — covers
     * about [flow]: 1 − (1 − a)^n = flow.
     */
    fun stampAlpha(
        flow: Float,
        diameter: Float,
        step: Float,
    ): Float {
        val f = flow.coerceIn(0f, 1f)
        if (f >= 1f) return 1f
        val n = (diameter / step).coerceAtLeast(1f)
        return 1f - (1f - f).toDouble().pow(1.0 / n).toFloat()
    }

    /** Opacity of each of [stamps] stacked stamps so that together they cover about [flow] (a tap). */
    fun tapStampAlpha(
        flow: Float,
        stamps: Int,
    ): Float = 1f - (1f - flow.coerceIn(0f, 1f)).toDouble().pow(1.0 / stamps.coerceAtLeast(1)).toFloat()

    /** Coverage after [passes] passes at [flow] (each pass composites over the last). */
    fun coverageAfter(
        flow: Float,
        passes: Int,
    ): Float = 1f - (1f - flow.coerceIn(0f, 1f)).toDouble().pow(passes.toDouble()).toFloat()
}
