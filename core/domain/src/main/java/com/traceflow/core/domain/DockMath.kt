package com.traceflow.core.domain

import com.traceflow.core.domain.model.DockSide

/** Where a dragged tool rail settles (P2-06): the nearer side edge, at the height it was dropped. */
object DockMath {
    const val MIN_OFFSET = 0.15f
    const val MAX_OFFSET = 0.85f

    /** [xFraction] and [yFraction] are the rail centre as fractions of the screen size. */
    fun snap(
        xFraction: Float,
        yFraction: Float,
    ): Pair<DockSide, Float> {
        val side = if (xFraction < 0.5f) DockSide.LEFT else DockSide.RIGHT
        return side to yFraction.coerceIn(MIN_OFFSET, MAX_OFFSET)
    }
}
