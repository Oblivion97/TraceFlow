package com.traceflow.core.domain

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Maths behind the brush and colour "pucks": a single circle you drag vertically for one value
 * and horizontally for another. Kept pure so the feel can be unit-tested.
 */
object PuckMath {
    const val MIN_SIZE = 1f
    const val MAX_SIZE = 400f
    const val MIN_OPACITY = 0.01f

    enum class Axis { NONE, HORIZONTAL, VERTICAL }

    /**
     * Brush size uses a quadratic curve so the small sizes people use most get most of the travel.
     */
    fun sizeToFraction(size: Float): Float = sqrt(((size - MIN_SIZE) / (MAX_SIZE - MIN_SIZE)).coerceIn(0f, 1f))

    fun fractionToSize(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return MIN_SIZE + f * f * (MAX_SIZE - MIN_SIZE)
    }

    /**
     * Once a drag passes [slop] it locks to its dominant axis, so a vertical size drag
     * never nudges opacity by accident.
     */
    fun lockAxis(
        dx: Float,
        dy: Float,
        slop: Float,
    ): Axis =
        when {
            abs(dx) < slop && abs(dy) < slop -> Axis.NONE
            abs(dy) >= abs(dx) -> Axis.VERTICAL
            else -> Axis.HORIZONTAL
        }

    /** Dragging up (negative [dy]) grows the brush; [travel] pixels cover the full range. */
    fun dragSize(
        startSize: Float,
        dy: Float,
        travel: Float,
    ): Float {
        if (travel <= 0f) return startSize
        return fractionToSize(sizeToFraction(startSize) - dy / travel)
    }

    /** Dragging right raises opacity; never reaches zero so the brush can't become invisible. */
    fun dragOpacity(
        startOpacity: Float,
        dx: Float,
        travel: Float,
    ): Float {
        if (travel <= 0f) return startOpacity
        return (startOpacity + dx / travel).coerceIn(MIN_OPACITY, 1f)
    }

    /** Generic 0..1 drag used for saturation (right = more) and brightness (pass -dy: up = brighter). */
    fun dragUnit(
        start: Float,
        delta: Float,
        travel: Float,
    ): Float {
        if (travel <= 0f) return start
        return (start + delta / travel).coerceIn(0f, 1f)
    }
}
