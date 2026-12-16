package com.traceflow.core.domain

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The window's size and the current zoom/pan of the image inside it. */
data class PipViewport(
    val width: Float,
    val height: Float,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    val isValid: Boolean get() = width > 0f && height > 0f && zoom > 0f
}

/** The floating window's frame on screen, in pixels. */
data class PipFrame(val x: Float, val y: Float, val width: Float, val height: Float)

/**
 * Geometry of the floating reference window (P2-07). The image is fitted and centred in the window,
 * then zoomed about the window centre by [zoom] and moved by ([panX], [panY]) — exactly how the
 * window draws it, so a tap can be mapped back to the image pixel under the finger.
 */

object PipMath {
    /**
     * Keeps the window fully on a screen of [screenW] × [screenH]: shrinks it if the screen got smaller
     * (rotation, split screen), then moves it back inside. The minimum size gives way on a tiny screen,
     * so the bounds are never empty.
     */
    fun keepOnScreen(
        f: PipFrame,
        screenW: Float,
        screenH: Float,
        minW: Float,
        minH: Float,
    ): PipFrame {
        val w = f.width.coerceIn(min(minW, screenW), max(min(minW, screenW), screenW))
        val h = f.height.coerceIn(min(minH, screenH), max(min(minH, screenH), screenH))
        return PipFrame(
            x = f.x.coerceIn(0f, max(0f, screenW - w)),
            y = f.y.coerceIn(0f, max(0f, screenH - h)),
            width = w,
            height = h,
        )
    }

    /** The frame after dragging the resize grip by ([dx], [dy]), never past the screen edge. */
    fun resized(
        f: PipFrame,
        dx: Float,
        dy: Float,
        screenW: Float,
        screenH: Float,
        minW: Float,
        minH: Float,
    ): PipFrame {
        val loW = min(minW, screenW)
        val loH = min(minH, screenH)
        return keepOnScreen(
            f.copy(
                width = (f.width + dx).coerceIn(loW, max(loW, screenW - f.x)),
                height = (f.height + dy).coerceIn(loH, max(loH, screenH - f.y)),
            ),
            screenW,
            screenH,
            minW,
            minH,
        )
    }

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 12f

    /** Image pixel under view point ([x], [y]), or null when the tap is outside the image. */
    fun imagePixel(
        x: Float,
        y: Float,
        view: PipViewport,
        imageW: Int,
        imageH: Int,
    ): Pair<Int, Int>? {
        if (!view.isValid || imageW <= 0 || imageH <= 0) return null
        val viewW = view.width
        val viewH = view.height
        val zoom = view.zoom
        val panX = view.panX
        val panY = view.panY
        val fit = min(viewW / imageW, viewH / imageH)
        val left = (viewW - imageW * fit) / 2f
        val top = (viewH - imageH * fit) / 2f
        // Undo the zoom-about-centre and the pan.
        val ux = viewW / 2f + (x - panX - viewW / 2f) / zoom
        val uy = viewH / 2f + (y - panY - viewH / 2f) / zoom
        val ix = floor((ux - left) / fit).toInt()
        val iy = floor((uy - top) / fit).toInt()
        return if (ix in 0 until imageW && iy in 0 until imageH) ix to iy else null
    }

    /**
     * Keeps a pan from sliding the zoomed image completely out of the window: at most the part of
     * the zoomed image that overflows the window may move off-screen.
     */
    fun clampPan(
        pan: Float,
        view: Float,
        zoom: Float,
    ): Float {
        val limit = view * (zoom - 1f) / 2f
        return pan.coerceIn(-limit, limit)
    }
}
