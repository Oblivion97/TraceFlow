package com.traceflow.core.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

/**
 * Numbers behind the Liquid Glass look, kept here so they can be tested without a device.
 * Light positions are points on the screen in 0..1 on both axes.
 */
object GlassMath {
    /** How far the phone must tilt (radians) to move the light from the centre to an edge. */
    private const val FULL_TILT = 0.6f
    private const val SMOOTHING = 0.18f

    /** Movements smaller than this are sensor noise on a still phone; ignoring them lets the glass rest. */
    const val DEAD_BAND = 0.004f

    /**
     * Light position from the phone's tilt: tilting right moves the light right, tilting the top away
     * moves it up, as if the light were above and slightly in front of you.
     */
    fun lightFromTilt(
        pitch: Float,
        roll: Float,
    ): Pt =
        Pt(
            x = (0.5f + 0.5f * (roll / FULL_TILT)).coerceIn(0f, 1f),
            y = (0.35f + 0.5f * (pitch / FULL_TILT)).coerceIn(0f, 1f),
        )

    /** Eases [prev] toward [target] so sensor jitter doesn't make the highlights shimmer. */
    fun smooth(
        prev: Pt,
        target: Pt,
    ): Pt {
        if (abs(target.x - prev.x) < DEAD_BAND && abs(target.y - prev.y) < DEAD_BAND) return prev
        return Pt(prev.x + (target.x - prev.x) * SMOOTHING, prev.y + (target.y - prev.y) * SMOOTHING)
    }

    /** Angle (degrees) from a panel's centre to the light, 0 = light straight above. */
    fun rimAngle(
        centreX: Float,
        centreY: Float,
        light: Pt,
    ): Float = (atan2(light.y - centreY, light.x - centreX) * 180f / PI.toFloat()) + 90f

    /**
     * Lens parameters for a panel [w] × [h] px: how deep into the glass the rim bends light ([band])
     * and how far it shifts what's behind ([strength]). Small controls bend less, so icons stay crisp.
     */
    fun lens(
        w: Float,
        h: Float,
        density: Float,
    ): Lens {
        val band = min(16f * density, min(w, h) * 0.26f)
        val strength = min(18f * density, 3f * density + band * 0.8f)
        return Lens(band, strength)
    }

    data class Lens(val band: Float, val strength: Float)
}
