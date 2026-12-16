package com.traceflow.feature.canvas

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import com.traceflow.core.domain.model.LayerTransform
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TransformSession
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Touch handling and on-canvas handles while a layer is being transformed.
 *
 * - Drag inside the box (or anywhere away from a handle): move.
 * - Drag a corner: scale uniformly around the centre.
 * - Drag the round handle above the top edge: rotate around the centre.
 * - Two fingers: move, pinch-scale and rotate together around the fingers.
 *
 * Works in canvas coordinates so the result is independent of the current zoom.
 */
class TransformController(density: Float, private val accent: Int) {
    private enum class Grip { NONE, MOVE, SCALE, ROTATE, PINCH }

    private val handleRadius = 9f * density
    private val hitRadius = 30f * density
    private val rotateOffset = 40f * density

    private var grip = Grip.NONE
    private var start: LayerTransform? = null
    private var startX = 0f
    private var startY = 0f
    private var pinchMidX = 0f
    private var pinchMidY = 0f
    private var pinchDist = 1f
    private var pinchAngle = 0f

    private val inverse = Matrix()
    private val pts = FloatArray(2)

    private val boxPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = accent
        }
    private val shadowPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f * density
            color = 0x55000000
        }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val handleStroke = Paint(boxPaint)

    // ------------------------------------------------------------ coordinates

    private fun toCanvas(
        view: Matrix,
        x: Float,
        y: Float,
    ): Pair<Float, Float> {
        view.invert(inverse)
        pts[0] = x
        pts[1] = y
        inverse.mapPoints(pts)
        return pts[0] to pts[1]
    }

    private fun toView(
        view: Matrix,
        x: Float,
        y: Float,
    ): Pair<Float, Float> {
        pts[0] = x
        pts[1] = y
        view.mapPoints(pts)
        return pts[0] to pts[1]
    }

    private class Handles(
        val corners: List<Pair<Float, Float>>,
        val rotate: Pair<Float, Float>,
        val topMid: Pair<Float, Float>,
    )

    /** Handle positions in view coordinates. */
    private fun handles(
        view: Matrix,
        s: TransformSession,
    ): Handles {
        val corners = s.current.corners(s.source.width, s.source.height).map { (x, y) -> toView(view, x, y) }
        val (cx, cy) = toView(view, s.current.centerX, s.current.centerY)
        val topMid = ((corners[0].first + corners[1].first) / 2f) to ((corners[0].second + corners[1].second) / 2f)
        // Outward from the centre through the top edge, a fixed distance on screen.
        val dx = topMid.first - cx
        val dy = topMid.second - cy
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val rotate = (topMid.first + dx / len * rotateOffset) to (topMid.second + dy / len * rotateOffset)
        return Handles(corners, rotate, topMid)
    }

    // ------------------------------------------------------------ touch

    /** Returns true when the event was handled (always, while a transform is open). */
    fun onTouch(
        e: MotionEvent,
        ed: Editor,
        view: Matrix,
    ): Boolean {
        val s = ed.transformSession ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = s.current
                val (x, y) = toCanvas(view, e.x, e.y)
                startX = x
                startY = y
                val h = handles(view, s)
                grip =
                    when {
                        hypot(e.x - h.rotate.first, e.y - h.rotate.second) < hitRadius -> Grip.ROTATE
                        h.corners.any { (hx, hy) -> hypot(e.x - hx, e.y - hy) < hitRadius } -> Grip.SCALE
                        else -> Grip.MOVE
                    }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount >= 2) beginPinch(e, s, view, skip = -1)
            MotionEvent.ACTION_MOVE -> {
                val t = start ?: return true
                val next =
                    when (grip) {
                        Grip.MOVE -> {
                            val (x, y) = toCanvas(view, e.x, e.y)
                            t.translated(x - startX, y - startY)
                        }
                        Grip.SCALE -> {
                            val (x, y) = toCanvas(view, e.x, e.y)
                            val from = hypot(startX - t.centerX, startY - t.centerY).coerceAtLeast(1f)
                            t.scaledAbout(hypot(x - t.centerX, y - t.centerY) / from, t.centerX, t.centerY)
                        }
                        Grip.ROTATE -> {
                            val (x, y) = toCanvas(view, e.x, e.y)
                            val a0 = angle(startX - t.centerX, startY - t.centerY)
                            val a1 = angle(x - t.centerX, y - t.centerY)
                            t.rotatedAbout(a1 - a0, t.centerX, t.centerY)
                        }
                        Grip.PINCH -> if (e.pointerCount >= 2) pinched(e, t, view) else null
                        Grip.NONE -> null
                    }
                next?.let(ed::setTransform)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val remaining = e.pointerCount - 1
                if (remaining >= 2) {
                    beginPinch(e, s, view, skip = e.actionIndex)
                } else if (remaining == 1) {
                    // Carry on as a one-finger move from where the other finger is now.
                    val keep = if (e.actionIndex == 0) 1 else 0
                    start = s.current
                    val (x, y) = toCanvas(view, e.getX(keep), e.getY(keep))
                    startX = x
                    startY = y
                    grip = Grip.MOVE
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                grip = Grip.NONE
                start = null
            }
        }
        return true
    }

    private fun angle(
        dx: Float,
        dy: Float,
    ) = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

    private fun pointers(
        e: MotionEvent,
        skip: Int,
    ): Pair<Int, Int>? {
        val idx = (0 until e.pointerCount).filter { it != skip }
        return if (idx.size >= 2) idx[0] to idx[1] else null
    }

    private fun beginPinch(
        e: MotionEvent,
        s: TransformSession,
        view: Matrix,
        skip: Int,
    ) {
        val (a, b) = pointers(e, skip) ?: return
        val (ax, ay) = toCanvas(view, e.getX(a), e.getY(a))
        val (bx, by) = toCanvas(view, e.getX(b), e.getY(b))
        start = s.current
        grip = Grip.PINCH
        pinchMidX = (ax + bx) / 2f
        pinchMidY = (ay + by) / 2f
        pinchDist = hypot(bx - ax, by - ay).coerceAtLeast(1f)
        pinchAngle = angle(bx - ax, by - ay)
    }

    private fun pinched(
        e: MotionEvent,
        t: LayerTransform,
        view: Matrix,
    ): LayerTransform {
        val (ax, ay) = toCanvas(view, e.getX(0), e.getY(0))
        val (bx, by) = toCanvas(view, e.getX(1), e.getY(1))
        val midX = (ax + bx) / 2f
        val midY = (ay + by) / 2f
        val dist = hypot(bx - ax, by - ay).coerceAtLeast(1f)
        return t.translated(midX - pinchMidX, midY - pinchMidY)
            .scaledAbout(dist / pinchDist, midX, midY)
            .rotatedAbout(angle(bx - ax, by - ay) - pinchAngle, midX, midY)
    }

    // ------------------------------------------------------------ drawing

    /** Draws the bounding box and handles in view coordinates (call after restoring the view matrix). */
    fun draw(
        canvas: Canvas,
        ed: Editor,
        view: Matrix,
    ) {
        val s = ed.transformSession ?: return
        val h = handles(view, s)
        val path =
            Path().apply {
                moveTo(h.corners[0].first, h.corners[0].second)
                for (i in 1..3) lineTo(h.corners[i].first, h.corners[i].second)
                close()
                moveTo(h.topMid.first, h.topMid.second)
                lineTo(h.rotate.first, h.rotate.second)
            }
        canvas.drawPath(path, shadowPaint)
        canvas.drawPath(path, boxPaint)
        for ((x, y) in h.corners + h.rotate) {
            canvas.drawCircle(x, y, handleRadius, handleFill)
            canvas.drawCircle(x, y, handleRadius, handleStroke)
        }
    }
}
