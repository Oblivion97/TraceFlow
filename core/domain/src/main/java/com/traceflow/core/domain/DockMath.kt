package com.traceflow.core.domain

import com.traceflow.core.domain.model.DockSide

/**
 * The strip of screen side panels live in: [height] tall, with [topReserve] kept clear for the top bar,
 * [bottomReserve] for the bottom controls, and [gap] between two panels on one edge. All in pixels.
 */
data class DockArea(
    val height: Float,
    val topReserve: Float,
    val bottomReserve: Float,
    val gap: Float,
)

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

    /**
     * Top edge of a side panel centred at [centreY], kept between the top bar ([topReserve]) and the
     * bottom controls ([bottomReserve]) so dragging it never covers them. A panel taller than that gap
     * is centred in it instead. All values are pixels within the area of height [areaHeight].
     */
    fun panelTop(
        centreY: Float,
        panelHeight: Float,
        areaHeight: Float,
        topReserve: Float,
        bottomReserve: Float,
    ): Float {
        val lowest = areaHeight - bottomReserve - panelHeight
        if (lowest < topReserve) return (topReserve + lowest) / 2f
        return (centreY - panelHeight / 2f).coerceIn(topReserve, lowest)
    }

    /**
     * Top edge for a panel placed at [centreY] on an edge that already holds another panel
     * ([otherTop], [otherHeight]): where it was put if that's clear of the other one, otherwise the
     * nearest clear spot just above or below it, still between the top bar and the bottom controls.
     * Null when there is no room for both on this edge. [otherTop] and [otherHeight] are pixels in [area].
     */
    fun panelTopBeside(
        centreY: Float,
        panelHeight: Float,
        otherTop: Float,
        otherHeight: Float,
        area: DockArea,
    ): Float? {
        val lowest = area.height - area.bottomReserve - panelHeight
        if (lowest < area.topReserve) return null
        val wanted = panelTop(centreY, panelHeight, area.height, area.topReserve, area.bottomReserve)
        val gap = area.gap
        val clear = wanted + panelHeight + gap <= otherTop || wanted >= otherTop + otherHeight + gap
        if (clear) return wanted
        return listOf(otherTop - gap - panelHeight, otherTop + otherHeight + gap)
            .filter { it in area.topReserve..lowest }
            .minByOrNull { kotlin.math.abs(it - wanted) }
    }
}
