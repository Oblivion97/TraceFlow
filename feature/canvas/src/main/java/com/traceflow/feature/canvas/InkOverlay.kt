package com.traceflow.feature.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import androidx.graphics.surface.SurfaceControlCompat
import com.traceflow.core.engine.LivePreview
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * One overlay frame: stroke geometry plus the view transform at the time it was taken.
 * [incremental] frames hold only new segments and are drawn on top of what is already there (every one
 * in order); full frames hold the whole stroke and replace the buffer, and only the newest is kept.
 */
class InkFrame(
    val viewMatrix: Matrix,
    preview: LivePreview,
    val incremental: Boolean = false,
    val clearFirst: Boolean = true,
) {
    /**
     * The stroke geometry, dropped once this frame is on screen. The renderer keeps every frame it was
     * given until the overlay is cleared (it would hand them to its other layer on a commit we never
     * make); a whole-stroke frame copies the stroke so far, so keeping them all grows memory with the
     * square of the stroke's length and makes long strokes lag.
     */
    @Volatile var preview: LivePreview? = preview
        private set

    /** Called on the render thread after drawing: nothing reads this frame again. */
    fun drawn() {
        preview = null
    }
}

/**
 * Low-latency ink (P2-01): a transparent surface above the canvas that draws the stroke in progress
 * straight into the front buffer, skipping the usual queue of frames. It holds nothing else — when a
 * stroke ends the canvas shows the committed pixels and this surface is cleared.
 *
 * Rendering runs on the renderer's own thread, so it only ever sees immutable [InkFrame] copies.
 * If the device can't create the renderer, [ready] stays false and drawing uses the normal path.
 */
@SuppressLint("ViewConstructor")
class InkOverlay(context: Context) : SurfaceView(context) {
    private var renderer: CanvasFrontBufferedRenderer<InkFrame>? = null

    @Volatile private var rendererOk = false

    /** The surface exists right now (it is destroyed while the app is in the background). */
    @Volatile private var surfaceLive = false

    /**
     * Safe to put a stroke on the overlay. Both checks matter: right after the app returns to the
     * foreground the renderer exists but its surface may not be back yet, and a stroke drawn then
     * would only appear on pen-up.
     */
    val ready: Boolean get() = rendererOk && surfaceLive && holder.surface?.isValid == true

    /**
     * Latest frame waiting to be drawn. The pen reports ~240 positions a second; if each one queued a
     * render, a long stroke would build a backlog and the ink would fall further and further behind.
     * Instead only the newest frame waits, and it is drawn as soon as the previous one is on screen.
     */
    private val pending = AtomicReference<InkFrame?>(null)
    private val inFlight = AtomicBoolean(false)

    private val callback =
        object : CanvasFrontBufferedRenderer.Callback<InkFrame> {
            override fun onFrontBufferedLayerRenderComplete(
                frontBufferedLayerSurfaceControl: SurfaceControlCompat,
                transaction: SurfaceControlCompat.Transaction,
            ) {
                // Runs on the renderer's thread; the next submit belongs on the UI thread.
                post {
                    val next = pending.getAndSet(null)
                    if (next == null) {
                        inFlight.set(false)
                        // A frame may have arrived between the read and the flag reset.
                        pending.getAndSet(null)?.let(::submit)
                    } else {
                        submit(next)
                    }
                }
            }

            override fun onDrawFrontBufferedLayer(
                canvas: Canvas,
                bufferWidth: Int,
                bufferHeight: Int,
                param: InkFrame,
            ) {
                // Full frames redraw the whole stroke (so a predicted tail never sticks); incremental
                // frames add to what is already in the front buffer.
                val preview = param.preview ?: return
                if (param.clearFirst) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                val sc = canvas.save()
                canvas.concat(param.viewMatrix)
                canvas.clipRect(0f, 0f, preview.canvasWidth.toFloat(), preview.canvasHeight.toFloat())
                preview.draw(canvas)
                canvas.restoreToCount(sc)
                param.drawn()
            }

            override fun onDrawMultiBufferedLayer(
                canvas: Canvas,
                bufferWidth: Int,
                bufferHeight: Int,
                params: Collection<InkFrame>,
            ) {
                // Committed ink lives in the canvas view, never here.
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
        }

    init {
        // Above the window so the front buffer is visible; transparent everywhere it doesn't draw.
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(
            object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) {
                    surfaceLive = true
                }

                override fun surfaceChanged(
                    h: SurfaceHolder,
                    format: Int,
                    width: Int,
                    height: Int,
                ) {
                    surfaceLive = true
                }

                override fun surfaceDestroyed(h: SurfaceHolder) {
                    surfaceLive = false
                }
            },
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer =
            runCatching { CanvasFrontBufferedRenderer(this, callback) }
                .onFailure { Log.w(TAG, "Low-latency ink unavailable; using the normal path", it) }
                .getOrNull()
        rendererOk = renderer != null
    }

    override fun onDetachedFromWindow() {
        rendererOk = false
        runCatching { renderer?.release(true) }
        renderer = null
        super.onDetachedFromWindow()
    }

    fun draw(frame: InkFrame) {
        if (frame.incremental) {
            // Small and order-dependent: draw every one, never skip.
            render(frame)
            return
        }
        if (inFlight.compareAndSet(false, true)) submit(frame) else pending.set(frame)
    }

    private fun render(frame: InkFrame) {
        val r = renderer ?: return
        runCatching { r.renderFrontBufferedLayer(frame) }.onFailure {
            Log.w(TAG, "Front-buffer render failed; falling back", it)
            rendererOk = false
        }
    }

    private fun submit(frame: InkFrame) {
        inFlight.set(true)
        val r = renderer ?: return inFlight.set(false)
        runCatching { r.renderFrontBufferedLayer(frame) }.onFailure {
            Log.w(TAG, "Front-buffer render failed; falling back", it)
            rendererOk = false
            inFlight.set(false)
        }
    }

    fun clear() {
        pending.set(null)
        runCatching { renderer?.clear() }.onFailure { Log.w(TAG, "Overlay clear failed", it) }
    }

    private companion object {
        const val TAG = "InkOverlay"
    }
}

/** Tracks what the overlay already shows, so each frame sends only the new part of an opaque stroke. */
internal class OverlayDeltas {
    var incremental = false
        private set
    private var segs = 0
    private var dabs = 0
    private var generation = -1

    fun reset(incremental: Boolean) {
        this.incremental = incremental
        segs = 0
        dabs = 0
        generation = -1
    }

    /** The frame to send: what was added since the last one; a rebuilt stroke (snap) is resent whole. */
    fun next(
        ed: com.traceflow.core.engine.Editor,
        viewMatrix: android.graphics.Matrix,
    ): InkFrame? {
        val info = ed.liveInfo ?: return null
        val rebuilt = info.generation != generation
        if (!rebuilt && info.segments == segs && info.dabs == dabs) return null
        val delta = ed.liveDelta(if (rebuilt) 0 else segs, if (rebuilt) 0 else dabs) ?: return null
        segs = info.segments
        dabs = info.dabs
        generation = info.generation
        return InkFrame(android.graphics.Matrix(viewMatrix), delta, incremental = true, clearFirst = rebuilt)
    }
}

/** Where the pen will probably be next frame, in canvas coordinates (shown, never committed). */
internal fun predictedPoints(
    predictor: androidx.input.motionprediction.MotionEventPredictor?,
    pointerId: Int,
    toCanvas: (Float, Float) -> FloatArray,
): List<com.traceflow.core.domain.model.StrokePoint> {
    val p = predictor ?: return emptyList()
    val ev = runCatching { p.predict() }.getOrNull() ?: return emptyList()
    try {
        val i = ev.findPointerIndex(pointerId).takeIf { it >= 0 } ?: 0
        val out = ArrayList<com.traceflow.core.domain.model.StrokePoint>(ev.historySize + 1)
        for (h in 0 until ev.historySize) {
            val c = toCanvas(ev.getHistoricalX(i, h), ev.getHistoricalY(i, h))
            out += com.traceflow.core.domain.model.StrokePoint(c[0], c[1], ev.getHistoricalPressure(i, h))
        }
        val c = toCanvas(ev.getX(i), ev.getY(i))
        out += com.traceflow.core.domain.model.StrokePoint(c[0], c[1], ev.getPressure(i))
        return out
    } finally {
        ev.recycle()
    }
}
