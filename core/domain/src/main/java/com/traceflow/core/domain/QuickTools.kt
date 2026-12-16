package com.traceflow.core.domain

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * The quick-tools palette that opens where the pen or finger is (UI-01 stage 4): a side-button press
 * while the S Pen hovers, or a one-finger long-press that hasn't moved.
 */
object QuickTools {
    const val LONG_PRESS_MS = 450L

    /**
     * Opens on a side-button click in the air: pressed while hovering and released while still hovering,
     * with no touch in between. Holding the button and touching down erases instead, and a button still
     * held from an erase stroke never counts.
     */
    fun opensOnHoverClick(
        enabled: Boolean,
        hovering: Boolean,
        pressedInAir: Boolean,
        touchedSincePress: Boolean,
    ): Boolean = enabled && hovering && pressedInAir && !touchedSincePress

    /** How recently the pen must have been near for a still finger to count as a resting palm. */
    const val PEN_NEAR_MS = 1000L

    /** A still finger opens quick tools only when the pen isn't hovering or just lifted (a resting palm). */
    fun longPressAllowed(
        penHovering: Boolean,
        msSincePen: Long?,
    ): Boolean = !penHovering && (msSincePen == null || msSincePen > PEN_NEAR_MS)

    /** A finger held still (within [slopPx]) for [LONG_PRESS_MS] with one finger opens it. */
    fun opensOnLongPress(
        enabled: Boolean,
        fingerDrawing: Boolean,
        pointers: Int,
        heldMs: Long,
        movedPx: Float,
        slopPx: Float,
    ): Boolean = enabled && !fingerDrawing && pointers == 1 && heldMs >= LONG_PRESS_MS && movedPx <= slopPx

    /** Distance moved since the finger went down. */
    fun moved(
        dx: Float,
        dy: Float,
    ): Float = hypot(dx, dy)
}

/** Brush size on a perceptual slider: most of the travel goes to small sizes, where precision matters. */
object BrushSizeScale {
    const val MIN = 1f
    const val MAX = 400f

    fun toSlider(size: Float): Float = sqrt(((size.coerceIn(MIN, MAX) - MIN) / (MAX - MIN)))

    fun fromSlider(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return MIN + (MAX - MIN) * c * c
    }
}
