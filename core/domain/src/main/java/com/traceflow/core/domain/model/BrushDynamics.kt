package com.traceflow.core.domain.model

import kotlin.math.pow

/**
 * How one property of a dab responds to pen pressure (B-02): [min] at no pressure, [max] at full
 * pressure, shaped by [gamma] (> 1 needs more pressure before it rises). A flat curve (min == max)
 * ignores pressure entirely, so it costs nothing per dab.
 */
data class DynamicsCurve(
    val min: Float = 1f,
    val max: Float = 1f,
    val gamma: Float = 1f,
) {
    val isFlat: Boolean get() = min == max

    /**
     * The curve's value at [pressure] (clamped to 0..1). [userGamma] is the app-wide Soft / Linear /
     * Firm setting, which shapes every pressure response the same way.
     */
    fun at(
        pressure: Float,
        userGamma: Float = 1f,
    ): Float {
        if (isFlat) return max
        val g = (gamma * userGamma).toDouble()
        val p = pressure.coerceIn(0f, 1f)
        // Exact ends, so full pressure always gives exactly [max] whatever the gamma.
        val shaped = if (p >= 1f) 1f else p.toDouble().pow(g).toFloat()
        return min + (max - min) * shaped
    }

    companion object {
        /** Ignores pressure. */
        val FLAT = DynamicsCurve()

        /** Rises from [min] at no pressure to 1 at full pressure. */
        fun ramp(
            min: Float,
            gamma: Float = 1f,
        ) = DynamicsCurve(min = min, max = 1f, gamma = gamma)
    }
}

/**
 * Dynamics (B-02): how the pen drives each dab. Pressure has three separate curves; speed thins fast
 * flicks; taper thins the start and end; tilt broadens and flattens the mark where the pen reports it.
 * Every effect here is neutral at its default, so a brush only changes where it opts in.
 */
data class BrushDynamics(
    /** Pressure → dab size (multiplies the brush size). */
    val size: DynamicsCurve = DynamicsCurve.FLAT,
    /**
     * Pressure → flow (multiplies the Flow slider): how much each pass builds up. A non-flat flow curve
     * makes the brush paint in stamps even at Flow 100 %, so light passes stay light and build.
     */
    val flow: DynamicsCurve = DynamicsCurve.FLAT,
    /**
     * Pressure → opacity: how strong the mark is at that point. On a solid line it does not build up
     * within the stroke (the newest part wins); on stamped strokes it scales each pass with flow.
     */
    val opacity: DynamicsCurve = DynamicsCurve.FLAT,
    /** 0..1: how much a fast stroke thins (0.3 = down to 70 % of its width at flick speed). */
    val speedThinning: Float = 0f,
    /** Taper at the start, as a length in multiples of the brush size; 0 = none. */
    val taperIn: Float = 0f,
    /** Taper at the end, as a length in multiples of the brush size; 0 = none. Applied on pen-up. */
    val taperOut: Float = 0f,
    /** Width at the very tip of a taper, as a fraction of the full width. */
    val taperTip: Float = 0.2f,
    /** How much a pen laid on its side broadens the mark (1 = up to twice as wide). 0 = tilt ignored. */
    val tiltSize: Float = 0f,
    /** How flat stamps get on their side, along the pen's direction (0.6 = 40 % as thick). 0 = round. */
    val tiltFlatten: Float = 0f,
    /**
     * A fixed nib (B-04): turned tips (flat, bristle) without a pen lean hold this angle, in degrees, instead
     * of turning with the direction of travel, so strokes along the nib's edge are thin and across it thick
     * (calligraphy, chisel markers). Same convention as the direction of travel: 0 = a horizontal stroke meets
     * the full width. When the pen reports a lean, the lean wins. Null = follow the path (B-03).
     */
    val nibAngle: Float? = null,
) {
    val hasTaper: Boolean get() = taperIn > 0f || taperOut > 0f

    companion object {
        /**
         * The brushes' own dynamics. Pen and Marker keep their solid, low-latency line; the Pen thins on
         * fast flicks. The Pencil pales with a light touch and broadens on its side. Airbrush's curve is the
         * 10 + 45 × pressure alpha it always had. Taper is off for these five (their look and their
         * stroke-end behaviour were signed off in B-01); the B-04 presets (brush pen, G-pen, …) turn it on.
         */
        fun forKind(kind: BrushKind): BrushDynamics =
            when (kind) {
                BrushKind.PEN -> PEN
                BrushKind.PENCIL -> PENCIL
                BrushKind.MARKER -> MARKER
                BrushKind.AIRBRUSH -> AIRBRUSH
                BrushKind.ERASER -> ERASER
            }

        private val PEN =
            BrushDynamics(
                size = DynamicsCurve.ramp(0.1f),
                speedThinning = 0.3f,
            )
        private val PENCIL =
            BrushDynamics(
                size = DynamicsCurve.ramp(0.35f),
                opacity = DynamicsCurve.ramp(0.35f),
                tiltSize = 1.5f,
                tiltFlatten = 0.6f,
            )
        private val MARKER = BrushDynamics()
        private val AIRBRUSH =
            BrushDynamics(
                flow = DynamicsCurve.ramp(AIRBRUSH_MIN_ALPHA / AIRBRUSH_MAX_ALPHA),
                tiltSize = 0.6f,
            )
        private val ERASER = BrushDynamics(size = DynamicsCurve.ramp(0.5f))

        /** Airbrush dab alpha (0..255) at no and at full pressure. */
        const val AIRBRUSH_MIN_ALPHA = 10f
        const val AIRBRUSH_MAX_ALPHA = 55f
    }
}
