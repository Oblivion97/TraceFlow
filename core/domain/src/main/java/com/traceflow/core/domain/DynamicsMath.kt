package com.traceflow.core.domain

import kotlin.math.PI

/**
 * The maths behind brush dynamics (B-02): speed thinning, taper and tilt. All pure and allocation
 * free, because it runs for every dab while the pen is moving.
 */
object DynamicsMath {
    /** Below this pen speed (canvas px per ms) a stroke keeps its full width; handwriting stays here. */
    const val SLOW_PX_PER_MS = 2f

    /** At and above this speed (canvas px per ms) a stroke is thinned by the brush's full amount. */
    const val FAST_PX_PER_MS = 8f

    /** How quickly the measured speed follows the pen (per sample), so one jittery sample can't pinch the line. */
    const val SPEED_FOLLOW = 0.25f

    /** Tilt (radians from upright) below which the pen counts as upright: normal writing angles. */
    const val TILT_START = 0.7f

    /** Tilt (radians) at which the pen counts as fully on its side. */
    const val TILT_FULL = 1.35f

    /**
     * The smoothed pen speed after moving [dist] canvas px in [dtMs] ms, starting from [previous].
     * Samples with no time step (same timestamp, or points without times) leave it unchanged.
     */
    fun nextSpeed(
        previous: Float,
        dist: Float,
        dtMs: Long,
    ): Float {
        if (dtMs <= 0L) return previous
        val raw = dist / dtMs
        return previous + (raw - previous) * SPEED_FOLLOW
    }

    /** Width multiplier for a pen moving at [speed] canvas px per ms: 1 when slow, 1 − [thinning] when fast. */
    fun speedFactor(
        speed: Float,
        thinning: Float,
    ): Float {
        if (thinning <= 0f) return 1f
        val t = smoothstep(SLOW_PX_PER_MS, FAST_PX_PER_MS, speed)
        return 1f - thinning.coerceIn(0f, 1f) * t
    }

    /**
     * Width multiplier [distance] px from a stroke end, for a taper [length] px long ending in a [tip]
     * fraction. [depth] (0..1) weakens the taper for strokes too short to hold it, so a tap stays a dot.
     */
    fun taper(
        distance: Float,
        length: Float,
        tip: Float,
        depth: Float = 1f,
    ): Float {
        if (length <= 0f || distance >= length || depth <= 0f) return 1f
        val x = (distance / length).coerceIn(0f, 1f)
        // Ease-out: the width comes up quickly from the tip, so a taper reads as a point, not a bulb.
        val eased = 1f - (1f - x) * (1f - x)
        return 1f - depth.coerceIn(0f, 1f) * (1f - tip.coerceIn(0f, 1f)) * (1f - eased)
    }

    /**
     * How much of each taper a stroke of [total] px can carry: full once it is as long as both tapers
     * together, nothing for a tap. Without this, a short dash would be all taper and a tap invisible.
     */
    fun taperDepth(
        total: Float,
        taperInPx: Float,
        taperOutPx: Float,
    ): Float {
        val both = taperInPx + taperOutPx
        if (both <= 0f) return 1f
        return (total / both).coerceIn(0f, 1f)
    }

    /** 0 for an upright pen (and for devices that report no tilt), rising to 1 when it lies on its side. */
    fun tiltAmount(tiltRadians: Float): Float = smoothstep(TILT_START, TILT_FULL, tiltRadians)

    /** Size multiplier from tilt: exactly 1 when the pen reports no tilt. */
    fun tiltSizeFactor(
        tiltRadians: Float,
        gain: Float,
    ): Float = if (gain <= 0f) 1f else 1f + gain * tiltAmount(tiltRadians)

    /** Stamp thickness across the pen's direction, as a fraction of its length: 1 = round. */
    fun tiltAspect(
        tiltRadians: Float,
        flatten: Float,
    ): Float = if (flatten <= 0f) 1f else 1f - flatten.coerceIn(0f, 0.9f) * tiltAmount(tiltRadians)

    /**
     * The direction the pen leans, as a canvas angle in radians (atan2 convention, y down).
     * [orientation] is Android's AXIS_ORIENTATION (0 = pen points up the screen, +π/2 = right);
     * [viewRotation] is how far the canvas is rotated on screen, in radians.
     */
    fun canvasAzimuth(
        orientation: Float,
        viewRotation: Float,
    ): Float {
        val a = orientation - (PI / 2).toFloat() - viewRotation
        return wrap(a)
    }

    private fun wrap(a: Float): Float {
        val twoPi = (2 * PI).toFloat()
        var r = a % twoPi
        if (r <= -PI.toFloat()) r += twoPi
        if (r > PI.toFloat()) r -= twoPi
        return r
    }

    private fun smoothstep(
        edge0: Float,
        edge1: Float,
        x: Float,
    ): Float {
        if (x <= edge0) return 0f
        if (x >= edge1) return 1f
        val t = (x - edge0) / (edge1 - edge0)
        return t * t * (3f - 2f * t)
    }
}
