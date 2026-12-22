package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushPreset
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.StrokePoint
import kotlin.math.PI
import kotlin.math.sin

/**
 * The preview stroke shown next to each brush in the list (B-04): the same gentle S-curve for every brush, pressed
 * lightly at the start, hard in the middle and lifting at the end, so size, pressure, taper, tip and grain all
 * show. Deterministic: the same brush always gives the same picture.
 */
object PresetPreview {
    const val WIDTH = 240
    const val HEIGHT = 56

    /** Canvas px the preview pen moves per ms: an ordinary drawing speed (a little below speed thinning). */
    private const val PX_PER_MS = 1f

    /** Distance between preview samples, in px. */
    private const val STEP_PX = 2f

    /** The preview path in a [width] × [height] canvas. */
    fun stroke(
        width: Int = WIDTH,
        height: Int = HEIGHT,
    ): List<StrokePoint> {
        val margin = height * MARGIN
        val x0 = margin
        val x1 = width - margin
        val mid = height / 2f
        val amp = height * AMPLITUDE
        val n = ((x1 - x0) / STEP_PX).toInt().coerceAtLeast(2)
        return (0..n).map { i ->
            val t = i / n.toFloat()
            val x = x0 + (x1 - x0) * t
            StrokePoint(
                x = x,
                y = mid - amp * sin(t * 2f * PI.toFloat()),
                pressure = pressureAt(t),
                time = ((x - x0) / PX_PER_MS).toLong(),
            )
        }
    }

    /** Light start, full middle, lifting end. */
    fun pressureAt(t: Float): Float = (START + (1f - START) * sin(t * PI.toFloat()).coerceAtLeast(0f)).coerceIn(0f, 1f)

    /**
     * The brush the preview draws with: [preset] at its default size (capped so the widest brushes still fit the
     * strip), opacity and flow, in black, with no stabilizer, on the linear pressure curve.
     */
    fun brush(
        preset: BrushPreset,
        height: Int = HEIGHT,
    ): BrushSettings =
        preset.settings.copy(
            size = preset.settings.size.coerceAtMost(height * MAX_SIZE),
            color = BLACK,
            stabilizer = 0,
            pressureCurve = PressureCurveKind.LINEAR,
        )

    private const val MARGIN = 0.4f
    private const val AMPLITUDE = 0.18f
    private const val START = 0.3f
    private const val MAX_SIZE = 0.42f
    private const val BLACK = 0xFF000000.toInt()
}
