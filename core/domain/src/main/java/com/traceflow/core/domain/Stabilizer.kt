package com.traceflow.core.domain

import com.traceflow.core.domain.model.StrokePoint

/**
 * Smooths jittery pen input with an exponential moving average ("lazy" brush).
 *
 * Strength 0 passes points through unchanged; 10 trails far behind the pen.
 * Call [finish] on pen-up so the stroke catches up to where the pen lifted.
 */
class Stabilizer(strength: Int) {
    /** Fraction of the gap to the raw point covered per sample, in (0, 1]. */
    val follow: Float = 1f / (1f + strength.coerceIn(0, 10) * 0.6f)

    private var last: StrokePoint? = null

    fun reset() {
        last = null
    }

    fun add(raw: StrokePoint): StrokePoint {
        val prev = last
        if (prev == null) {
            last = raw
            return raw
        }
        val smoothed =
            StrokePoint(
                x = prev.x + (raw.x - prev.x) * follow,
                y = prev.y + (raw.y - prev.y) * follow,
                pressure = prev.pressure + (raw.pressure - prev.pressure) * follow,
                tilt = raw.tilt,
                time = raw.time,
                azimuth = raw.azimuth,
            )
        last = smoothed
        return smoothed
    }

    /**
     * Points that close the gap between the smoothed position and [end].
     * Returns an empty list when nothing is pending or the gap is tiny.
     */
    fun finish(
        end: StrokePoint,
        steps: Int = 6,
    ): List<StrokePoint> {
        val from = last ?: return emptyList()
        val dx = end.x - from.x
        val dy = end.y - from.y
        if (dx * dx + dy * dy < 0.25f) return emptyList()
        val out = ArrayList<StrokePoint>(steps)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            out +=
                StrokePoint(
                    x = from.x + dx * t,
                    y = from.y + dy * t,
                    pressure = from.pressure + (end.pressure - from.pressure) * t,
                    tilt = end.tilt,
                    time = end.time,
                    azimuth = end.azimuth,
                )
        }
        last = end
        return out
    }
}
