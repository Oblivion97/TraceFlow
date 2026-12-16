package com.traceflow.core.domain.model

/** How a tip's image is turned for each stamp (B-03). */
enum class TipRotation {
    /** Upright; only angle jitter turns it. */
    FIXED,

    /**
     * Turned to the pen: across the way the pen leans when the stroke starts with the pen tilted (and the
     * device reports tilt), otherwise across the direction of travel. Flat and bristle brushes use this,
     * so their broad side meets the paper the way a real flat brush does.
     */
    PEN,
}

/**
 * Seeded per-stamp variation (B-03). Every value comes from the stroke's seed and the stamp's index
 * ([com.traceflow.core.domain.JitterMath]), so the same input always gives the same pixels.
 */
data class BrushJitter(
    /** 0..0.9: each stamp's size varies by up to ± this fraction. */
    val size: Float = 0f,
    /** 0..1: each stamp turns by up to ± this × 180°. 1 = any angle. */
    val angle: Float = 0f,
    /** 0..2: each stamp moves by up to ± this × its diameter, across and along. */
    val position: Float = 0f,
) {
    val isActive: Boolean get() = size > 0f || angle > 0f || position > 0f

    companion object {
        val NONE = BrushJitter()
    }
}

/**
 * The shape of one stamp (B-03). All are generated procedurally ([com.traceflow.core.domain.TipShapes]).
 * [spacing] is the step between stamps as a fraction of their diameter; [jitter] is the tip's own variation
 * (a brush can override it with [BrushSettings.jitter]).
 */
enum class BrushTip(
    val label: String,
    val spacing: Float,
    val rotation: TipRotation,
    val jitter: BrushJitter,
) {
    HARD_ROUND("Hard round", 0.1f, TipRotation.FIXED, BrushJitter.NONE),
    SOFT_ROUND("Soft round", 0.1f, TipRotation.FIXED, BrushJitter.NONE),
    PENCIL("Pencil", 0.1f, TipRotation.FIXED, BrushJitter(size = 0.05f, angle = 1f)),
    CHARCOAL("Charcoal", 0.12f, TipRotation.FIXED, BrushJitter(size = 0.15f, angle = 1f, position = 0.05f)),
    CHALK("Chalk", 0.12f, TipRotation.FIXED, BrushJitter(size = 0.2f, angle = 1f, position = 0.08f)),
    BRISTLE("Bristle", 0.04f, TipRotation.PEN, BrushJitter(angle = 0.02f)),
    FLAT("Flat", 0.05f, TipRotation.PEN, BrushJitter.NONE),
    ;

    /**
     * The classic round stamp: drawn as a circle, and as a solid line at full flow, exactly like the brushes
     * before B-03. Every other tip is always painted as stamps.
     */
    val isRound: Boolean get() = this == HARD_ROUND
}

/**
 * Paper grain (B-03): the paper's tooth, fixed to the canvas. Ink only reaches the raised fibres; the
 * valleys stay lighter by [strength] (0..1, 1 = valleys stay empty). [scale] stretches the texture
 * (1 = one texel per canvas pixel).
 */
data class PaperGrain(
    val strength: Float = 0.6f,
    val scale: Float = 1f,
)
