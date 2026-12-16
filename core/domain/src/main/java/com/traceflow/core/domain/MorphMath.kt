package com.traceflow.core.domain

import kotlin.math.pow

/**
 * The liquid morph: a glass button growing into a panel and shrinking back. [progress] runs 0 (the
 * button) to 1 (the open panel) on a spring, so it briefly goes past 1 — the water-like overshoot.
 */
object MorphMath {
    // Slower, softer springs: water settles, it doesn't snap.
    const val OPEN_DAMPING = 0.6f
    const val OPEN_STIFFNESS = 190f
    const val CLOSE_DAMPING = 0.86f
    const val CLOSE_STIFFNESS = 240f

    /** How much of the spring's overshoot past "open" shows as a swell (0..1). */
    private const val OVERSHOOT_SWELL = 0.6f
    private const val BODY_FADE = 0.16f

    /** How far (dp) the content drifts in from as it fades in. */
    const val CONTENT_RISE_DP = 10f

    /** Gap kept between a panel and the screen edge. */
    private const val EDGE = 8f
    private const val HEIGHT_LAG = 1.6f
    private const val FADE_FROM = 0.45f

    fun lerp(
        a: Float,
        b: Float,
        t: Float,
    ): Float = a + (b - a) * t

    /** Width leads the growth. */
    fun widthProgress(p: Float): Float = p

    /** Height follows a little behind, so the drop stretches sideways first, then fills down. */
    fun heightProgress(p: Float): Float = if (p <= 1f) p.coerceAtLeast(0f).pow(HEIGHT_LAG) else p

    /** Content fades in once the shape has mostly grown, and is gone well before it closes. */
    fun contentAlpha(p: Float): Float = ((p - FADE_FROM) / (1f - FADE_FROM)).coerceIn(0f, 1f)

    /**
     * Top-left of a [w]×[h] panel grown from the anchor's corner (top or bottom, start or end), kept on
     * screen with a small margin.
     */
    @Suppress("LongParameterList")
    fun place(
        anchorLeft: Float,
        anchorTop: Float,
        anchorRight: Float,
        anchorBottom: Float,
        w: Float,
        h: Float,
        fromTop: Boolean,
        fromEnd: Boolean,
        maxW: Float,
        maxH: Float,
    ): Pt {
        val x = if (fromEnd) anchorRight - w else anchorLeft
        val y = if (fromTop) anchorTop else anchorBottom - h
        return Pt(clampInto(x, w, maxW), clampInto(y, h, maxH))
    }

    private fun clampInto(
        v: Float,
        size: Float,
        max: Float,
    ): Float {
        val hi = max - size - EDGE
        return if (hi < EDGE) ((max - size) / 2f).coerceAtLeast(0f) else v.coerceIn(EDGE, hi)
    }

    /**
     * The glass shape at [p]: a rectangle (left, top, right, bottom) inside the open panel ([w]×[h]),
     * grown from the button's rectangle (in panel coordinates). Width leads, height follows.
     */
    fun morphRect(
        button: FloatArray,
        w: Float,
        h: Float,
        p: Float,
    ): FloatArray {
        val wp = widthProgress(p.coerceIn(0f, 1f))
        val hp = heightProgress(p.coerceIn(0f, 1f))
        return floatArrayOf(
            lerp(button[0], 0f, wp),
            lerp(button[1], 0f, hp),
            lerp(button[2], w, wp),
            lerp(button[3], h, hp),
        )
    }

    /** The spring's overshoot past open, shown as a gentle swell instead of a bigger rectangle. */
    fun swell(p: Float): Float = 1f + (p - 1f).coerceAtLeast(0f) * OVERSHOOT_SWELL

    /**
     * The glass itself fades in over the button as it starts and fades out as it lands back, so the
     * real button takes over without a visible bubble.
     */
    fun bodyAlpha(p: Float): Float {
        val t = (p / BODY_FADE).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
