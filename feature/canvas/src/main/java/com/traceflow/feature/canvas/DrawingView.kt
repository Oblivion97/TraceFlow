package com.traceflow.feature.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.input.motionprediction.MotionEventPredictor
import com.traceflow.core.domain.DynamicsMath
import com.traceflow.core.domain.LowLatencyPolicy
import com.traceflow.core.domain.PenIntent
import com.traceflow.core.domain.PenRules
import com.traceflow.core.domain.QuickTools
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.SideButtonAction
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.domain.model.Tool
import com.traceflow.core.engine.Editor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The drawing surface.
 *
 * - S Pen (or finger, when finger drawing is on) draws on the active layer.
 * - S Pen side button held, or the pen's eraser end, erases.
 * - One finger pans; two fingers pan, pinch-zoom and rotate.
 * - Two-finger tap = undo, three-finger tap = redo.
 * - Hovering the S Pen shows the brush outline.
 * - While a layer transform is open, touches move/scale/rotate that layer instead (TransformController).
 */
@SuppressLint("ViewConstructor")
class DrawingView(context: Context, private val callbacks: Callbacks) : View(context) {
    interface Callbacks {
        fun onStrokeStart()

        fun onStrokeEnd()

        fun onUndoGesture()

        fun onRedoGesture()

        fun onColorSampled(color: Int)

        fun onBlocked(reason: String)

        fun onPasteShortcut()

        /** The fill bucket was tapped at canvas coordinates ([x], [y]). */
        fun onFillAt(
            x: Float,
            y: Float,
        )

        /** Open the quick-tools palette at view coordinates ([x], [y]). */
        fun onQuickTools(
            x: Float,
            y: Float,
        ) {}
    }

    var editor: Editor? = null
        set(value) {
            if (field !== value) {
                field = value
                needsFit = true
                if (width > 0) fitToScreen()
                invalidate()
            }
        }
    var brush = BrushSettings()
    var tool = Tool.DRAW
    var fingerDrawing = false
    var sideButtonAction = SideButtonAction.ERASER
    var palmRejection = PalmRejection.NORMAL
    var hoverPreview = true

    /** The tool rail sits on the right; fitting leaves room on that side instead. */
    var railOnRight = false

    /** Time the S Pen was last hovering or touching, for Strict palm rejection. */
    private var lastPenNear = Long.MIN_VALUE

    private val viewMatrix = Matrix()
    private val inverse = Matrix()
    private val pt = FloatArray(2)
    private var needsFit = true

    var workspaceColor = Color.rgb(0x17, 0x18, 0x1B)
    private val paperPaint = Paint().apply { color = Color.WHITE }
    private val hoverPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * resources.displayMetrics.density
            color = Color.argb(200, 90, 90, 90)
        }
    private val hoverInnerPaint = Paint(hoverPaint).apply { color = Color.argb(200, 255, 255, 255) }

    init {
        // Focusable so keyboard shortcuts reach the canvas.
        isFocusable = true
        isFocusableInTouchMode = true
    }

    private val transformController = TransformController(resources.displayMetrics.density, Color.rgb(0xFF, 0x7A, 0x4D))

    /** IGNORE swallows a whole gesture (palm, or a side-button undo press). */
    private enum class Mode { NONE, DRAW, PAN, TRANSFORM, SAMPLE, FILL, IGNORE }

    private var mode = Mode.NONE
    private var drawPointerId = -1
    private var maxPointers = 0
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // Gesture state
    private val startMatrix = Matrix()
    private var startMidX = 0f
    private var startMidY = 0f
    private var startDist = 1f
    private var startAngle = 0f
    private var lastPanX = 0f
    private var lastPanY = 0f

    private var hoverX = 0f
    private var hoverY = 0f
    private var hovering = false

    // ------------------------------------------------------------ view transform

    /**
     * Fits the canvas inside the area the floating chrome leaves free (tool rail on the left, bars
     * top and bottom), so no edge hides under a toolbar. [roomy] adds extra space around it, used
     * when a transform starts so its handles are reachable.
     */
    fun fitToScreen(roomy: Boolean = false) {
        val ed = editor ?: return
        if (width == 0 || height == 0) return
        val d = resources.displayMetrics.density
        val extra = if (roomy) 48f * d else 0f
        val railSide = CHROME_SIDE_DP * d + extra
        val plainSide = CHROME_EDGE_DP * d + extra
        val left = if (railOnRight) plainSide else railSide
        val right = if (railOnRight) railSide else plainSide
        val top = CHROME_TOP_DP * d + extra
        val bottom = CHROME_BOTTOM_DP * d + extra
        val availW = (width - left - right).coerceAtLeast(width * 0.3f)
        val availH = (height - top - bottom).coerceAtLeast(height * 0.3f)
        val s = min(availW / ed.width, availH / ed.height)
        viewMatrix.reset()
        viewMatrix.postScale(s, s)
        val freeLeft = if (availW == width * 0.3f) (width - availW) / 2f else left
        val freeTop = if (availH == height * 0.3f) (height - availH) / 2f else top
        viewMatrix.postTranslate(freeLeft + (availW - ed.width * s) / 2f, freeTop + (availH - ed.height * s) / 2f)
        needsFit = false
        invalidate()
    }

    /** Zooms out to fit when the layer being transformed reaches past the visible area. */
    fun revealTransform() {
        val s = editor?.transformSession ?: return
        val pts =
            s.current.corners(
                s.source.width,
                s.source.height,
            ).flatMap { listOf(it.first, it.second) }.toFloatArray()
        viewMatrix.mapPoints(pts)
        val margin = 24f * resources.displayMetrics.density
        val offscreen =
            pts.toList().chunked(2).any { (x, y) ->
                x < margin || y < margin || x > width - margin || y > height - margin
            }
        if (offscreen) fitToScreen(roomy = true)
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (needsFit || oldw == 0) fitToScreen()
    }

    private fun currentScale(): Float {
        val v = FloatArray(9)
        viewMatrix.getValues(v)
        return sqrt(v[Matrix.MSCALE_X] * v[Matrix.MSCALE_X] + v[Matrix.MSKEW_Y] * v[Matrix.MSKEW_Y])
    }

    private fun toCanvas(
        x: Float,
        y: Float,
    ): FloatArray {
        viewMatrix.invert(inverse)
        pt[0] = x
        pt[1] = y
        inverse.mapPoints(pt)
        return pt
    }

    // ------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(workspaceColor)
        val ed = editor ?: return
        val sc = canvas.save()
        canvas.concat(viewMatrix)
        canvas.drawRect(0f, 0f, ed.width.toFloat(), ed.height.toFloat(), paperPaint)
        canvas.clipRect(0f, 0f, ed.width.toFloat(), ed.height.toFloat())
        ed.composite(canvas, drawLive = !overlayStroke)
        canvas.restoreToCount(sc)

        if (ed.transformSession != null) {
            transformController.draw(canvas, ed, viewMatrix)
            return
        }

        if (hoverPreview && hovering && mode == Mode.NONE) {
            val r = (brush.size / 2f * currentScale()).coerceAtLeast(2f)
            canvas.drawCircle(hoverX, hoverY, r, hoverPaint)
            canvas.drawCircle(hoverX, hoverY, r + hoverPaint.strokeWidth, hoverInnerPaint)
        }
    }

    // ------------------------------------------------------------ input

    private fun isPen(
        e: MotionEvent,
        index: Int,
    ): Boolean {
        val t = e.getToolType(index)
        return t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
    }

    private fun point(
        e: MotionEvent,
        index: Int,
        pen: Boolean,
        h: Int = -1,
    ): StrokePoint {
        val x = if (h < 0) e.getX(index) else e.getHistoricalX(index, h)
        val y = if (h < 0) e.getY(index) else e.getHistoricalY(index, h)
        val pressure =
            if (!pen) {
                1f
            } else if (h < 0) {
                e.getPressure(index)
            } else {
                e.getHistoricalPressure(index, h)
            }
        // Tilt and orientation (B-02) are 0 on pens that don't report them, which leaves dynamics unchanged.
        val tilt = if (!pen) 0f else axis(e, MotionEvent.AXIS_TILT, index, h)
        val azimuth =
            if (tilt <= 0f) {
                0f
            } else {
                DynamicsMath.canvasAzimuth(axis(e, MotionEvent.AXIS_ORIENTATION, index, h), viewRotation())
            }
        val time = if (h < 0) e.eventTime else e.getHistoricalEventTime(h)
        val c = toCanvas(x, y)
        return StrokePoint(c[0], c[1], pressure, tilt, time, azimuth)
    }

    private fun axis(
        e: MotionEvent,
        axis: Int,
        index: Int,
        h: Int,
    ): Float = if (h < 0) e.getAxisValue(axis, index) else e.getHistoricalAxisValue(axis, index, h)

    /** How far the canvas is rotated on screen, radians. */
    private fun viewRotation(): Float {
        viewMatrix.getValues(matrixValues)
        return atan2(matrixValues[Matrix.MSKEW_Y], matrixValues[Matrix.MSCALE_X])
    }

    private val matrixValues = FloatArray(9)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val ed = editor ?: return false
        predictor?.record(e)
        // While a layer is being transformed, every touch (pen or finger) moves the layer, not the view.
        if (ed.transformSession != null) {
            mode = Mode.NONE
            transformController.onTouch(e, ed, viewMatrix)
            invalidate()
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> onDown(e, ed)
            MotionEvent.ACTION_POINTER_DOWN -> onPointerDown(e, ed)
            MotionEvent.ACTION_MOVE -> onMove(e, ed)
            MotionEvent.ACTION_POINTER_UP -> onPointerUp(e)
            MotionEvent.ACTION_UP -> onUp(e, ed)
            MotionEvent.ACTION_CANCEL -> onCancel(ed)
        }
        return true
    }

    private fun onDown(
        e: MotionEvent,
        ed: Editor,
    ) {
        hovering = false
        maxPointers = 1
        downTime = e.eventTime
        downX = e.x
        downY = e.y
        moved = false
        val pen = isPen(e, 0)
        if (pen) {
            lastPenNear = e.eventTime
            quick.penTouched(buttonHeld = (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0)
        } else if (PenRules.ignoreFinger(palmRejection, penDrawing = false, msSincePenNear = msSincePen(e))) {
            mode = Mode.IGNORE
            return
        }
        val intent =
            if (pen) {
                PenRules.intentFor(
                    eraserTip = e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER,
                    sideButtonHeld = (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0,
                    action = sideButtonAction,
                )
            } else {
                PenIntent.DRAW
            }
        when {
            !pen && !fingerDrawing -> {
                mode = Mode.PAN
                lastPanX = e.x
                lastPanY = e.y
                // Held still long enough, this finger opens quick tools instead of panning.
                quick.fingerDown(e.x, e.y)
            }
            intent == PenIntent.UNDO -> {
                callbacks.onUndoGesture()
                mode = Mode.IGNORE
            }
            intent == PenIntent.SAMPLE || tool == Tool.EYEDROPPER -> mode = Mode.SAMPLE
            intent == PenIntent.DRAW && tool == Tool.FILL -> mode = Mode.FILL
            else -> startStroke(e, ed, pen, forceEraser = intent == PenIntent.ERASE)
        }
        invalidate()
    }

    private fun msSincePen(e: MotionEvent): Long? = msSincePen(e.eventTime)

    private fun msSincePen(now: Long): Long? =
        if (lastPenNear == Long.MIN_VALUE) {
            null
        } else {
            (now - lastPenNear).coerceAtLeast(
                0L,
            )
        }

    private fun startStroke(
        e: MotionEvent,
        ed: Editor,
        pen: Boolean,
        forceEraser: Boolean,
    ) {
        val reason = ed.beginStroke(point(e, 0, pen), brush, forceEraser = forceEraser)
        if (reason != null) {
            mode = Mode.NONE
            callbacks.onBlocked(reason)
        } else {
            mode = Mode.DRAW
            drawPointerId = e.getPointerId(0)
            callbacks.onStrokeStart()
            restartHold(e.x, e.y)
            soundStart(e)
            beginOverlay(e, ed, pen)
        }
    }

    private fun onPointerDown(
        e: MotionEvent,
        ed: Editor,
    ) {
        quick.cancelLongPress()
        maxPointers = maxOf(maxPointers, e.pointerCount)
        if (mode == Mode.IGNORE) return
        // Palm/finger touches while the pen is drawing are ignored, unless palm rejection is off.
        val fingerWhilePenDraws = mode == Mode.DRAW && penIsDrawing(e) && !isPen(e, e.actionIndex)
        if (fingerWhilePenDraws && PenRules.ignoreFinger(palmRejection, penDrawing = true, msSincePenNear = 0)) return
        if (mode == Mode.DRAW) {
            ed.cancelStroke()
            callbacks.onStrokeEnd()
            endOverlay(immediately = true)
            strokeSound.lift()
        }
        if (e.pointerCount >= 2) startTransform(e)
    }

    private fun onMove(
        e: MotionEvent,
        ed: Editor,
    ) {
        if (!moved && hypot(e.x - downX, e.y - downY) > touchSlop) {
            moved = true
            quick.cancelLongPress()
        }
        when (mode) {
            Mode.DRAW -> {
                val i = e.findPointerIndex(drawPointerId)
                if (i < 0) return
                val pen = isPen(e, i)
                for (h in 0 until e.historySize) ed.addPoint(point(e, i, pen, h))
                ed.addPoint(point(e, i, pen))
                soundMove(e, i)
                // Any real movement restarts the hold timer; staying still for HOLD_MS snaps the shape.
                if (ed.snappedShape == null && hypot(e.getX(i) - holdX, e.getY(i) - holdY) > holdSlop) {
                    restartHold(e.getX(i), e.getY(i))
                }
                // On the overlay path only the stroke is redrawn; the full canvas waits for pen-up.
                if (overlayStroke) pushOverlay(ed, predict = true) else invalidate()
            }
            Mode.PAN -> {
                viewMatrix.postTranslate(e.x - lastPanX, e.y - lastPanY)
                lastPanX = e.x
                lastPanY = e.y
                invalidate()
            }
            Mode.TRANSFORM -> if (e.pointerCount >= 2) updateTransform(e)
            else -> Unit
        }
    }

    private fun onPointerUp(e: MotionEvent) {
        if (mode == Mode.TRANSFORM) {
            if (e.pointerCount - 1 >= 2) startTransform(e, skipIndex = e.actionIndex) else mode = Mode.NONE
        } else if (mode == Mode.DRAW && e.getPointerId(e.actionIndex) == drawPointerId) {
            finishStroke(e, e.actionIndex)
        }
    }

    private fun onUp(
        e: MotionEvent,
        ed: Editor,
    ) {
        quick.cancelLongPress()
        when (mode) {
            Mode.DRAW -> {
                val i = e.findPointerIndex(drawPointerId)
                finishStroke(e, if (i >= 0) i else 0)
            }
            Mode.SAMPLE -> sampleAt(e.x, e.y, ed)
            Mode.FILL -> fillAt(e.x, e.y, ed)
            else -> Unit
        }
        if (isPen(e, 0)) lastPenNear = e.eventTime
        // Taps that were ignored as a palm never count as undo/redo gestures.
        val quickTap = mode != Mode.IGNORE && e.eventTime - downTime < TAP_TIMEOUT_MS && !moved
        if (quickTap && maxPointers == 2) callbacks.onUndoGesture()
        if (quickTap && maxPointers == 3) callbacks.onRedoGesture()
        mode = Mode.NONE
        drawPointerId = -1
        invalidate()
    }

    private fun sampleAt(
        x: Float,
        y: Float,
        ed: Editor,
    ) {
        val c = toCanvas(x, y)
        if (c[0] in 0f..ed.width.toFloat() && c[1] in 0f..ed.height.toFloat()) {
            callbacks.onColorSampled(ed.sampleColor(c[0], c[1]))
        }
    }

    // ------------------------------------------------------------ drawing sound

    private val strokeSound = StrokeSound(PaperSound(context), resources.displayMetrics.density)
    var drawingSound: Boolean
        get() = strokeSound.enabled
        set(value) {
            strokeSound.enabled = value
        }

    private fun soundStart(e: MotionEvent) = strokeSound.start(e.x, e.y, e.eventTime)

    private fun soundMove(
        e: MotionEvent,
        index: Int,
    ) = strokeSound.move(
        e.getX(index),
        e.getY(index),
        e.eventTime,
        if (isPen(e, index)) e.getPressure(index) else FINGER_PRESSURE,
    )

    override fun onDetachedFromWindow() {
        strokeSound.release()
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------ low-latency ink (P2-01)

    /** Front-buffer overlay sharing this view's bounds; null on devices or layouts without it. */
    var inkOverlay: InkOverlay? = null
    var lowLatency = true

    /** The live stroke is being shown by [inkOverlay] instead of this view. */
    private var overlayStroke = false
    private var overlayToken = 0
    private var predictor: MotionEventPredictor? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        predictor = runCatching { MotionEventPredictor.newInstance(this) }.getOrNull()
    }

    private fun beginOverlay(
        e: MotionEvent,
        ed: Editor,
        pen: Boolean,
    ) {
        val overlay = inkOverlay
        val stroke = ed.liveStroke
        overlayStroke =
            stroke != null &&
            LowLatencyPolicy.eligible(
                enabled = lowLatency,
                overlayReady = overlay?.ready == true,
                eraser = stroke.eraser,
                topmostVisible = ed.liveStrokeOnTop,
                grayscaleLayer = stroke.layer.props.grayscale,
            )
        if (!overlayStroke) return
        overlayToken++
        val info = ed.liveInfo
        // Opaque strokes are drawn piece by piece; translucent ones need whole-stroke redraws.
        // A graded (pressure → opacity) line needs the whole stroke in one layer for its strongest ink to win,
        // and paper grain (B-03) masks the whole stroke once.
        deltas.reset(incremental = info != null && info.alpha >= OPAQUE && !info.wholeFrames)
        // Deliver pen samples as they arrive instead of batched per frame (API 30+).
        if (pen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) requestUnbufferedDispatch(e)
        pushOverlay(ed, predict = false)
    }

    private fun pushOverlay(
        ed: Editor,
        predict: Boolean,
    ) {
        val overlay = inkOverlay ?: return
        if (!overlay.ready) {
            // The renderer gave up mid-stroke: finish on the normal path.
            overlayStroke = false
            invalidate()
            return
        }
        if (deltas.incremental) {
            deltas.next(ed, viewMatrix)?.let(overlay::draw)
            return
        }
        val predicted = if (predict) predictedPoints(predictor, drawPointerId, ::toCanvas) else emptyList()
        val preview = ed.livePreview(predicted) ?: return
        overlay.draw(InkFrame(Matrix(viewMatrix), preview))
    }

    private val deltas = OverlayDeltas()

    /**
     * Stops using the overlay. After a committed stroke the overlay is cleared two frames later, once
     * this view has drawn the same pixels, so the line never blinks; a newer stroke cancels the clear.
     */
    private fun endOverlay(immediately: Boolean) {
        if (!overlayStroke) return
        overlayStroke = false
        val overlay = inkOverlay ?: return
        if (immediately) {
            overlay.clear()
            return
        }
        val token = overlayToken
        postOnAnimation { postOnAnimation { if (token == overlayToken && !overlayStroke) overlay.clear() } }
    }

    // ------------------------------------------------------------ hold to snap (P2-03)

    var holdToSnap = true
    private var holdX = 0f
    private var holdY = 0f
    private val holdSlop = 6f * resources.displayMetrics.density
    private val holdRunnable = Runnable { trySnap() }

    private fun restartHold(
        x: Float,
        y: Float,
    ) {
        holdX = x
        holdY = y
        removeCallbacks(holdRunnable)
        if (holdToSnap) postDelayed(holdRunnable, HOLD_MS)
    }

    private fun trySnap() {
        val ed = editor ?: return
        if (mode != Mode.DRAW || !holdToSnap) return
        if (ed.snapLiveStroke()) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            if (overlayStroke) pushOverlay(ed, predict = false) else invalidate()
        }
    }

    private fun fillAt(
        x: Float,
        y: Float,
        ed: Editor,
    ) {
        val c = toCanvas(x, y)
        if (c[0] in 0f..ed.width.toFloat() && c[1] in 0f..ed.height.toFloat()) callbacks.onFillAt(c[0], c[1])
    }

    private fun onCancel(ed: Editor) {
        removeCallbacks(holdRunnable)
        quick.cancelLongPress()
        strokeSound.lift()
        if (mode == Mode.DRAW) {
            ed.cancelStroke()
            callbacks.onStrokeEnd()
        }
        endOverlay(immediately = true)
        mode = Mode.NONE
        invalidate()
    }

    private fun finishStroke(
        e: MotionEvent,
        index: Int,
    ) {
        val ed = editor ?: return
        removeCallbacks(holdRunnable)
        strokeSound.lift()
        ed.endStroke(point(e, index, isPen(e, index)))
        mode = Mode.NONE
        drawPointerId = -1
        callbacks.onStrokeEnd()
        endOverlay(immediately = false)
        invalidate()
    }

    private fun penIsDrawing(e: MotionEvent) = isPen(e, e.findPointerIndex(drawPointerId).coerceAtLeast(0))

    private fun angleOf(
        dx: Float,
        dy: Float,
    ) = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

    private fun startTransform(
        e: MotionEvent,
        skipIndex: Int = -1,
    ) {
        val idx = (0 until e.pointerCount).filter { it != skipIndex }.take(2)
        if (idx.size < 2) return
        val (a, b) = idx
        mode = Mode.TRANSFORM
        startMatrix.set(viewMatrix)
        startMidX = (e.getX(a) + e.getX(b)) / 2f
        startMidY = (e.getY(a) + e.getY(b)) / 2f
        startDist = hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b)).coerceAtLeast(1f)
        startAngle = angleOf(e.getX(b) - e.getX(a), e.getY(b) - e.getY(a))
    }

    private fun updateTransform(e: MotionEvent) {
        val midX = (e.getX(0) + e.getX(1)) / 2f
        val midY = (e.getY(0) + e.getY(1)) / 2f
        val dist = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)).coerceAtLeast(1f)
        val angle =
            Math.toDegrees(
                atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble()),
            ).toFloat()
        if (hypot(midX - startMidX, midY - startMidY) > touchSlop || abs(dist - startDist) > touchSlop) {
            moved = true
        }

        viewMatrix.set(startMatrix)
        viewMatrix.postTranslate(midX - startMidX, midY - startMidY)
        val scale = (dist / startDist).coerceIn(0.05f, 40f)
        viewMatrix.postScale(scale, scale, midX, midY)
        viewMatrix.postRotate(angle - startAngle, midX, midY)

        // Keep zoom within sensible bounds.
        val s = currentScale()
        if (s < MIN_SCALE) viewMatrix.postScale(MIN_SCALE / s, MIN_SCALE / s, midX, midY)
        if (s > MAX_SCALE) viewMatrix.postScale(MAX_SCALE / s, MAX_SCALE / s, midX, midY)
        invalidate()
    }

    // Ctrl+V from a keyboard (DeX, Book Cover Keyboard) pastes an image as a reference.
    override fun onKeyShortcut(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (keyCode == KeyEvent.KEYCODE_V && event.isCtrlPressed) {
            callbacks.onPasteShortcut()
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (!isPen(e, 0)) return super.onHoverEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                lastPenNear = e.eventTime
                hovering = true
                hoverX = e.x
                hoverY = e.y
                quick.hover(e, hovering)
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                lastPenNear = e.eventTime
                hovering = false
                quick.penLeft()
            }
        }
        invalidate()
        return true
    }

    // ------------------------------------------------------------ quick tools (UI-01 stage 4)

    private val quick =
        QuickToolsGestures(this) { x, y -> callbacks.onQuickTools(x, y) }.apply {
            onLongPressFired = { mode = Mode.IGNORE } // the rest of this touch doesn't pan
            penNear = { hovering || !QuickTools.longPressAllowed(false, msSincePen(SystemClock.uptimeMillis())) }
        }
    var quickTools: Boolean
        get() = quick.enabled
        set(value) {
            quick.enabled = value
        }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        val button =
            e.actionMasked == MotionEvent.ACTION_BUTTON_PRESS ||
                e.actionMasked == MotionEvent.ACTION_BUTTON_RELEASE
        if (button && isPen(e, 0)) {
            quick.hover(e, hovering)
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    companion object {
        // Space the floating chrome takes, in dp (EditorScreen: 12 dp gaps, 56 dp rail, 52 dp bars, 68 dp pucks).
        private const val CHROME_SIDE_DP = 84f
        private const val CHROME_EDGE_DP = 24f
        private const val CHROME_TOP_DP = 76f
        private const val CHROME_BOTTOM_DP = 96f
        private const val TAP_TIMEOUT_MS = 250L
        private const val HOLD_MS = 500L
        private const val OPAQUE = 255
        private const val FINGER_PRESSURE = 0.6f
        private const val MIN_SCALE = 0.05f
        private const val MAX_SCALE = 40f
    }
}
