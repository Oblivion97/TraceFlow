package com.traceflow.core.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/** The liquid selection lens: where it settles and how much it stretches while moving. */
object LensMath {
    /** Brief stretch when the lens is sent to a tapped item. */
    const val STRETCH_ON_TAP = 1.25f
    private const val MAX_STRETCH = 1.4f

    /** Pixels the drag moves per event at which the lens reaches full stretch (in dp). */
    private const val FULL_STRETCH_DP = 18f

    /** Index of the item whose slot is nearest lens position [x] (slots are [itemPx] wide). */
    fun nearest(
        x: Float,
        itemPx: Float,
        count: Int,
    ): Int {
        if (count <= 0 || itemPx <= 0f) return 0
        return (x / itemPx).roundToInt().coerceIn(0, count - 1)
    }

    /** Horizontal stretch for a drag step of [dpPerEvent]: faster drags stretch the lens more. */
    fun stretchFor(dpPerEvent: Float): Float =
        1f + (MAX_STRETCH - 1f) * (abs(dpPerEvent) / FULL_STRETCH_DP).coerceIn(0f, 1f)
}
