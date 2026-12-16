package com.traceflow.core.domain.model

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where an image sits on the canvas: its centre, uniform scale (image px -> canvas px), rotation in
 * degrees (clockwise, as on screen) and mirroring in the image's own axes.
 *
 * Reference layers keep the original image plus this transform, so every move re-renders from the
 * original at full quality instead of resampling an already-resampled layer.
 */
data class LayerTransform(
    val centerX: Float,
    val centerY: Float,
    val scale: Float,
    val rotation: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
) {
    /**
     * The 2x3 affine matrix mapping image pixels (u, v) of a [srcW] x [srcH] image to canvas
     * coordinates, as `[a, b, tx, c, d, ty]` with x = a*u + b*v + tx and y = c*u + d*v + ty
     * (the same order as android.graphics.Matrix values).
     */
    fun affine(
        srcW: Int,
        srcH: Int,
    ): FloatArray {
        val rad = Math.toRadians(rotation.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        val sx = scale * (if (flipH) -1f else 1f)
        val sy = scale * (if (flipV) -1f else 1f)
        val a = cos * sx
        val b = -sin * sy
        val c = sin * sx
        val d = cos * sy
        val hw = srcW / 2f
        val hh = srcH / 2f
        return floatArrayOf(a, b, centerX - (a * hw + b * hh), c, d, centerY - (c * hw + d * hh))
    }

    /** Canvas position of image pixel (u, v). */
    fun map(
        srcW: Int,
        srcH: Int,
        u: Float,
        v: Float,
    ): Pair<Float, Float> {
        val m = affine(srcW, srcH)
        return (m[0] * u + m[1] * v + m[2]) to (m[3] * u + m[4] * v + m[5])
    }

    /** The image's corners on the canvas: top-left, top-right, bottom-right, bottom-left (in image terms). */
    fun corners(
        srcW: Int,
        srcH: Int,
    ): List<Pair<Float, Float>> =
        listOf(
            map(srcW, srcH, 0f, 0f),
            map(srcW, srcH, srcW.toFloat(), 0f),
            map(srcW, srcH, srcW.toFloat(), srcH.toFloat()),
            map(srcW, srcH, 0f, srcH.toFloat()),
        )

    fun translated(
        dx: Float,
        dy: Float,
    ) = copy(centerX = centerX + dx, centerY = centerY + dy)

    /** Scales by [factor] around canvas point ([px], [py]), which stays where it is. */
    fun scaledAbout(
        factor: Float,
        px: Float,
        py: Float,
    ): LayerTransform {
        // A tiny image fitted to the canvas can already sit beyond the limits; keep it there rather
        // than snapping it on the next touch, but never let a gesture push it further out.
        val newScale = (scale * factor).coerceIn(min(MIN_SCALE, scale), max(MAX_SCALE, scale))
        val k = newScale / scale
        return copy(centerX = px + (centerX - px) * k, centerY = py + (centerY - py) * k, scale = newScale)
    }

    /** Rotates by [degrees] around canvas point ([px], [py]), which stays where it is. */
    fun rotatedAbout(
        degrees: Float,
        px: Float,
        py: Float,
    ): LayerTransform {
        val rad = Math.toRadians(degrees.toDouble())
        val cos = cos(rad).toFloat()
        val sin = sin(rad).toFloat()
        val dx = centerX - px
        val dy = centerY - py
        return copy(
            centerX = px + dx * cos - dy * sin,
            centerY = py + dx * sin + dy * cos,
            rotation = normalize(rotation + degrees),
        )
    }

    /** Mirrors left-right as seen on screen, keeping the image where it is. */
    fun flippedHorizontally(): LayerTransform = mirrored(screenHorizontal = true)

    /** Mirrors top-bottom as seen on screen, keeping the image where it is. */
    fun flippedVertically(): LayerTransform = mirrored(screenHorizontal = false)

    /*
     * A screen-axis mirror of a rotated image equals mirroring the image's own axis and negating the
     * rotation. Which own axis depends on the image's orientation, but both choices give the same
     * picture once the rotation is negated, so flipping the image's x axis is always correct for a
     * horizontal screen flip (and y for vertical).
     */
    private fun mirrored(screenHorizontal: Boolean): LayerTransform =
        if (screenHorizontal) {
            copy(flipH = !flipH, rotation = normalize(-rotation))
        } else {
            copy(flipV = !flipV, rotation = normalize(-rotation))
        }

    companion object {
        const val MIN_SCALE = 0.01f
        const val MAX_SCALE = 50f

        /** Image fitted inside the canvas and centred, the way a reference is first placed. */
        fun fitCenter(
            srcW: Int,
            srcH: Int,
            canvasW: Int,
            canvasH: Int,
        ) = LayerTransform(
            centerX = canvasW / 2f,
            centerY = canvasH / 2f,
            scale = min(canvasW.toFloat() / srcW, canvasH.toFloat() / srcH),
        )

        /** A canvas-sized layer exactly where it is. */
        fun identity(
            canvasW: Int,
            canvasH: Int,
        ) = LayerTransform(canvasW / 2f, canvasH / 2f, 1f)

        /** Keeps rotation in (-180, 180] so saved values stay readable. */
        fun normalize(deg: Float): Float {
            var d = deg % 360f
            if (d <= -180f) d += 360f
            if (d > 180f) d -= 360f
            return d
        }
    }
}
