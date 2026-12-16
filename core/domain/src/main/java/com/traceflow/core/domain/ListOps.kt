package com.traceflow.core.domain

import kotlin.math.pow

/** Small immutable list helpers used by the layer stack. Index 0 = bottom layer. */

fun <T> List<T>.moved(
    from: Int,
    to: Int,
): List<T> {
    require(from in indices) { "from $from out of range 0..$lastIndex" }
    val target = to.coerceIn(0, lastIndex)
    if (from == target) return this
    val out = toMutableList()
    val item = out.removeAt(from)
    out.add(target, item)
    return out
}

fun <T> List<T>.inserted(
    index: Int,
    item: T,
): List<T> {
    val out = toMutableList()
    out.add(index.coerceIn(0, size), item)
    return out
}

fun <T> List<T>.removedAt(index: Int): List<T> {
    require(index in indices) { "index $index out of range" }
    return toMutableList().also { it.removeAt(index) }
}

/** Maps pen pressure to stroke width. */
object PressureCurve {
    /**
     * @param base width at full pressure
     * @param pressure raw 0..1 (values outside are clamped)
     * @param minRatio width at zero pressure as a fraction of [base]
     * @param gamma >1 = softer start, <1 = firmer start
     */
    fun width(
        base: Float,
        pressure: Float,
        minRatio: Float = 0.15f,
        gamma: Float = 1f,
    ): Float {
        val p = pressure.coerceIn(0f, 1f).toDouble().pow(gamma.toDouble()).toFloat()
        val ratio = minRatio + (1f - minRatio) * p
        return (base * ratio).coerceAtLeast(0.5f)
    }
}
