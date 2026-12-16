package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushTip
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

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

    /**
     * Same, with dynamics (B-02): a pressure → flow curve also needs stamps, because a light pass must
     * lay down less ink and build up even at Flow 100 %.
     */
    fun usesStamps(
        kind: BrushKind,
        flow: Float,
        dynamics: BrushDynamics,
    ): Boolean = usesStamps(kind, flow) || (kind != BrushKind.AIRBRUSH && !dynamics.flow.isFlat)

    /**
     * Same, with a tip and jitter (B-03): any tip but the classic hard round, and any jitter, can only be
     * drawn as stamps, even at Flow 100 %.
     */
    fun usesStamps(
        kind: BrushKind,
        flow: Float,
        dynamics: BrushDynamics,
        tip: BrushTip?,
        jitter: BrushJitter,
    ): Boolean =
        usesStamps(kind, flow, dynamics) ||
            (kind != BrushKind.AIRBRUSH && ((tip != null && !tip.isRound) || jitter.isActive))

    /** Step between stamps for a stamp of [diameter] px. */
    fun step(diameter: Float): Float = step(diameter, SPACING)

    /** Step between stamps of [diameter] px for a tip with its own [spacing] (fraction of the diameter). */
    fun step(
        diameter: Float,
        spacing: Float,
    ): Float = max(MIN_STEP_PX, diameter * spacing)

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

    /**
     * Alpha (0..255) for a stamp of [alpha] resized from radius [fromR] to [toR] without moving it: it now
     * overlaps fromR / toR times fewer neighbours, so 1 − (1 − a)^(fromR / toR) keeps the pass's coverage.
     */
    fun resizedStampAlpha(
        alpha: Int,
        fromR: Float,
        toR: Float,
    ): Int {
        if (toR <= 0f || fromR <= 0f || alpha >= 255) return alpha
        val a = alpha.coerceIn(0, 255) / 255.0
        val resized = 1.0 - (1.0 - a).pow((fromR / toR).toDouble())
        return (resized * 255.0).roundToInt().coerceIn(1, 255)
    }

    /** Coverage after [passes] passes at [flow] (each pass composites over the last). */
    fun coverageAfter(
        flow: Float,
        passes: Int,
    ): Float = 1f - (1f - flow.coerceIn(0f, 1f)).toDouble().pow(passes.toDouble()).toFloat()
}
