package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import com.traceflow.core.domain.FillRegion
import com.traceflow.core.domain.Pt
import com.traceflow.core.domain.Shape
import com.traceflow.core.domain.ShapeRecognizer
import com.traceflow.core.domain.Stabilizer
import com.traceflow.core.domain.UndoStack
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.LayerTransform
import com.traceflow.core.domain.model.LayerType
import com.traceflow.core.domain.model.StrokePoint
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A layer's properties plus its pixels (canvas-sized ARGB_8888).
 * [source] is the original image of a reference layer (immutable, never drawn into); the layer's
 * pixels are rendered from it with `props.transform`.
 */
class Layer(var props: LayerProps, val bitmap: Bitmap, var source: Bitmap? = null) {
    /** Bumped whenever [bitmap] changes, so thumbnails know when to redraw. */
    var pixelVersion: Long = 0L
        internal set
}

/**
 * A move/scale/rotate/flip in progress. [source] is what gets transformed: the reference's original
 * image, or a copy of a raster layer's pixels. Nothing is written to the layer until commit.
 */
class TransformSession(
    val layer: Layer,
    val source: Bitmap,
    val start: LayerTransform,
    var current: LayerTransform,
    /** True for raster layers: the result is baked into pixels and the transform is not kept. */
    val bakes: Boolean,
)

/** One undoable action. [bytes] is the pixel memory it keeps alive, so history can be bounded by memory. */
private class Command(val undo: () -> Unit, val redo: () -> Unit, val bytes: Long = 0L)

// The document owns history, so every undoable operation lives here for now; P3-01 (tiled renderer)
// is where it gets split into per-feature collaborators.

/**
 * The open document: layer stack, active layer, live stroke and undo history.
 * Must be used from the main thread only.
 */
@Suppress("LargeClass")
class Editor(
    val width: Int,
    val height: Int,
    var name: String,
    /** Layer slots this device can hold for this canvas size (see MemoryBudget). */
    val maxLayers: Int = MAX_LAYERS,
    undoBudgetBytes: Long = Long.MAX_VALUE,
) {
    companion object {
        const val MAX_LAYERS = 24
        private const val OPAQUE = 255
        const val DEFAULT_REFERENCE_OPACITY = 0.35f

        fun newId(): String = UUID.randomUUID().toString().substring(0, 8)

        /** Rebuilds an editor from saved layers (bottom to top). */
        fun restore(
            width: Int,
            height: Int,
            name: String,
            layers: List<Layer>,
            activeId: String?,
            maxLayers: Int = MAX_LAYERS,
            undoBudgetBytes: Long = Long.MAX_VALUE,
        ): Editor {
            val e = Editor(width, height, name, maxLayers, undoBudgetBytes)
            e._layers.addAll(layers)
            e.activeLayerId = activeId?.takeIf { id -> layers.any { it.props.id == id } }
                ?: layers.lastOrNull()?.props?.id
            e.layerCounter = layers.size
            return e
        }
    }

    private val _layers = mutableListOf<Layer>()
    val layers: List<Layer> get() = _layers

    var activeLayerId: String? = null
        private set
    val activeLayer: Layer? get() = _layers.firstOrNull { it.props.id == activeLayerId }

    private val history = UndoStack<Command>(limit = 100, maxWeight = undoBudgetBytes) { it.bytes }
    val canUndo get() = history.canUndo
    val canRedo get() = history.canRedo

    /** Bumped on every change; the UI and autosave watch it. */
    var revision: Long = 0L
        private set
    var savedRevision: Long = 0L
    val isDirty get() = revision != savedRevision

    private val brushEngine = BrushEngine()
    var liveStroke: LiveStroke? = null
        private set
    private var stabilizer = Stabilizer(0)

    private var layerCounter = 0
    private var referenceCounter = 0

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val copyPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val grayFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    private fun changed() {
        revision++
    }

    private fun newBitmap(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    private fun indexOf(id: String) = _layers.indexOfFirst { it.props.id == id }

    // ---------------------------------------------------------------- layers

    /**
     * Memory slots in use, in canvas-sized bitmaps: one per layer plus whatever reference originals
     * hold (an original can be bigger than the canvas).
     */
    val slotsUsed: Int get() = _layers.size + _layers.sumOf { sourceSlots(it.source) }

    private fun sourceSlots(src: Bitmap?): Int {
        if (src == null) return 0
        val layerPixels = width.toLong() * height
        return ((src.width.toLong() * src.height + layerPixels - 1) / layerPixels).toInt()
    }

    val isFull get() = slotsUsed >= maxLayers

    /** Adds a blank layer above the active one (or on top). Returns null when full. */
    fun addRasterLayer(): Layer? {
        if (isFull) return null
        layerCounter++
        val layer = Layer(LayerProps(id = newId(), name = "Layer $layerCounter"), newBitmap())
        val index = (indexOf(activeLayerId ?: "") + 1).takeIf { it > 0 } ?: _layers.size
        insertWithUndo(index, layer)
        return layer
    }

    /**
     * Trace Mode core: puts [image] (fit-centred) on a new locked, dimmed reference layer at the
     * bottom of the stack, then adds a blank ink layer on top and selects it.
     */
    fun addReferenceLayer(
        image: Bitmap,
        addInkLayerAbove: Boolean = true,
    ): Layer? {
        val needed = 1 + sourceSlots(image) + (if (addInkLayerAbove) 1 else 0)
        if (slotsUsed + needed > maxLayers) return null
        referenceCounter++
        // The original is kept as-is so later transforms re-render from it at full quality.
        val source = if (image.isMutable) image.copy(Bitmap.Config.ARGB_8888, false) else image
        val ref =
            Layer(
                LayerProps(
                    id = newId(),
                    name = "Reference $referenceCounter",
                    type = LayerType.REFERENCE,
                    opacity = DEFAULT_REFERENCE_OPACITY,
                    locked = true,
                    excludeFromExport = true,
                    transform = LayerTransform.fitCenter(source.width, source.height, width, height),
                ),
                newBitmap(),
                source,
            )
        renderFromSource(ref)
        val prevActive = activeLayerId
        _layers.add(0, ref)
        var ink: Layer? = null
        if (addInkLayerAbove) {
            layerCounter++
            ink = Layer(LayerProps(id = newId(), name = "Layer $layerCounter"), newBitmap())
            _layers.add(ink)
            activeLayerId = ink.props.id
        }
        val inkLayer = ink
        history.push(
            Command(
                undo = {
                    _layers.remove(ref)
                    if (inkLayer != null) _layers.remove(inkLayer)
                    activeLayerId = prevActive
                },
                redo = {
                    _layers.add(0, ref)
                    if (inkLayer != null) {
                        _layers.add(inkLayer)
                        activeLayerId = inkLayer.props.id
                    }
                },
            ),
        )
        changed()
        return ref
    }

    private fun insertWithUndo(
        index: Int,
        layer: Layer,
    ) {
        val prevActive = activeLayerId
        _layers.add(index, layer)
        activeLayerId = layer.props.id
        history.push(
            Command(
                undo = { _layers.remove(layer); activeLayerId = prevActive },
                redo = { _layers.add(index.coerceAtMost(_layers.size), layer); activeLayerId = layer.props.id },
            ),
        )
        changed()
    }

    fun removeLayer(id: String): Boolean {
        val index = indexOf(id)
        if (index < 0) return false
        val layer = _layers[index]
        val wasActive = activeLayerId == id
        _layers.removeAt(index)
        if (wasActive) activeLayerId = _layers.getOrNull(index.coerceAtMost(_layers.lastIndex))?.props?.id
        val newActive = activeLayerId
        history.push(
            Command(
                undo = { _layers.add(index, layer); if (wasActive) activeLayerId = id },
                redo = { _layers.remove(layer); if (wasActive) activeLayerId = newActive },
                // The deleted layer's pixels and any reference original stay alive in history.
                bytes = layer.bitmap.allocationByteCount.toLong() + (layer.source?.allocationByteCount ?: 0),
            ),
        )
        changed()
        return true
    }

    /** Moves a layer up (+1) or down (-1) in the stack. */
    fun moveLayer(
        id: String,
        delta: Int,
    ): Boolean {
        val from = indexOf(id)
        if (from < 0) return false
        val to = (from + delta).coerceIn(0, _layers.lastIndex)
        if (to == from) return false
        val layer = _layers.removeAt(from)
        _layers.add(to, layer)
        history.push(
            Command(
                undo = { _layers.remove(layer); _layers.add(from, layer) },
                redo = { _layers.remove(layer); _layers.add(to, layer) },
            ),
        )
        changed()
        return true
    }

    fun duplicateLayer(id: String): Layer? {
        if (isFull) return null
        val index = indexOf(id)
        if (index < 0) return null
        val src = _layers[index]
        val copy =
            Layer(
                src.props.copy(id = newId(), name = "${src.props.name} copy"),
                src.bitmap.copy(Bitmap.Config.ARGB_8888, true),
                // Originals are immutable, so the copy can share it.
                src.source,
            )
        insertWithUndo(index + 1, copy)
        return copy
    }

    /** Draws the layer onto the one below it (with its opacity) and removes it. */
    fun mergeDown(id: String): String? {
        val index = indexOf(id)
        if (index <= 0) return "Nothing below to merge into"
        val upper = _layers[index]
        val lower = _layers[index - 1]
        if (lower.props.locked) return "The layer below is locked"
        val before = lower.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        drawLayerInto(Canvas(lower.bitmap), upper)
        val detached = pixelsEdited(lower)
        val after = lower.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        _layers.removeAt(index)
        val prevActive = activeLayerId
        activeLayerId = lower.props.id
        history.push(
            Command(
                undo = {
                    Canvas(lower.bitmap).drawBitmap(before, 0f, 0f, copyPaint)
                    lower.pixelVersion++
                    _layers.add(index, upper)
                    activeLayerId = prevActive
                },
                redo = {
                    Canvas(lower.bitmap).drawBitmap(after, 0f, 0f, copyPaint)
                    lower.pixelVersion++
                    _layers.remove(upper)
                    activeLayerId = lower.props.id
                },
                bytes =
                    before.allocationByteCount.toLong() +
                        after.allocationByteCount +
                        upper.bitmap.allocationByteCount +
                        (upper.source?.allocationByteCount ?: 0),
            ).detaching(detached),
        )
        changed()
        return null
    }

    fun clearLayer(id: String): String? {
        val layer = _layers.firstOrNull { it.props.id == id } ?: return "No layer"
        if (layer.props.locked) return "Layer is locked"
        val r = Rect(0, 0, width, height)
        val before = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        layer.bitmap.eraseColor(Color.TRANSPARENT)
        val detached = pixelsEdited(layer)
        val after = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        history.push(pixelCommand(layer, r, before, after).detaching(detached))
        changed()
        return null
    }

    fun setActive(id: String) {
        if (indexOf(id) >= 0 && activeLayerId != id) {
            activeLayerId = id
            changed()
        }
    }

    /**
     * Changes layer properties. With [recordUndo] false the change is live-only (slider drag);
     * call again with true and the [before] value when the drag ends.
     */
    fun updateProps(
        id: String,
        recordUndo: Boolean,
        before: LayerProps? = null,
        transform: (LayerProps) -> LayerProps,
    ) {
        val layer = _layers.firstOrNull { it.props.id == id } ?: return
        val old = before ?: layer.props
        val new = transform(layer.props).copy(id = layer.props.id)
        layer.props = new
        if (recordUndo && old != new) {
            history.push(Command(undo = { layer.props = old }, redo = { layer.props = new }))
        }
        changed()
    }

    // ---------------------------------------------------------------- strokes

    /** Returns null on success, or a short reason why drawing is blocked. */
    fun beginStroke(
        p: StrokePoint,
        brush: BrushSettings,
        forceEraser: Boolean = false,
    ): String? {
        if (transformSession != null) return "Finish the transform first"
        val layer = activeLayer ?: return "Add a layer first"
        if (!layer.props.visible) return "Layer is hidden"
        if (layer.props.locked) return "Layer is locked"
        val eraser = forceEraser || brush.kind == BrushKind.ERASER
        // The side-button eraser always erases fully: the current brush's opacity, flow, dynamics, tip, grain
        // and jitter don't apply.
        val effective =
            if (forceEraser) {
                brush.copy(
                    kind = BrushKind.ERASER,
                    opacity = 1f,
                    flow = 1f,
                    dynamics = null,
                    tip = null,
                    grain = null,
                    jitter = null,
                )
            } else {
                brush
            }
        val s = LiveStroke(layer, effective, eraser)
        stabilizer = Stabilizer(brush.stabilizer)
        val sp = stabilizer.add(p)
        brushEngine.start(s, sp)
        liveStroke = s
        rawPoints.clear()
        rawPoints += p
        snap = null
        return null
    }

    fun addPoint(p: StrokePoint) {
        val s = liveStroke ?: return
        val snapped = snap
        if (snapped != null) {
            adjustSnap(s, snapped, p)
            return
        }
        rawPoints += p
        brushEngine.extend(s, stabilizer.add(p))
    }

    // ---------------------------------------------------------------- hold to snap (P2-03)

    private val rawPoints = ArrayList<StrokePoint>()

    /** The shape the live stroke snapped to, the point it scales/rotates about, and where the pen was. */
    private class Snap(val shape: Shape, val pivot: Pt, val hold: Pt, val pressure: Float)

    private var snap: Snap? = null

    /** The live stroke's shape after snapping, for UI feedback ("Circle", …). */
    val snappedShape: Shape? get() = snap?.shape

    /**
     * Turns the live stroke into the clean shape it resembles (the pen has been held still). Returns
     * false when it doesn't look like a shape; the stroke then continues freehand.
     */
    fun snapLiveStroke(): Boolean {
        val s = liveStroke ?: return false
        if (snap != null || s.brush.kind == BrushKind.AIRBRUSH) return false
        val shape = ShapeRecognizer.recognize(rawPoints.map { Pt(it.x, it.y) }) ?: return false
        val first = rawPoints.first()
        val last = rawPoints.last()
        val pressure = rawPoints.map { it.pressure }.average().toFloat()
        val sn = Snap(shape, Pt(first.x, first.y), Pt(last.x, last.y), pressure)
        snap = sn
        rebuild(s, shape, pressure)
        return true
    }

    /** Dragging after a snap scales and rotates the shape about where the stroke started. */
    private fun adjustSnap(
        s: LiveStroke,
        sn: Snap,
        p: StrokePoint,
    ) {
        val d0 = kotlin.math.hypot(sn.hold.x - sn.pivot.x, sn.hold.y - sn.pivot.y)
        if (d0 < 1f) return
        val d1 = kotlin.math.hypot(p.x - sn.pivot.x, p.y - sn.pivot.y)
        val a0 = kotlin.math.atan2(sn.hold.y - sn.pivot.y, sn.hold.x - sn.pivot.x)
        val a1 = kotlin.math.atan2(p.y - sn.pivot.y, p.x - sn.pivot.x)
        rebuild(s, sn.shape.transformed(sn.pivot, d1 / d0, a1 - a0), sn.pressure)
    }

    private fun rebuild(
        s: LiveStroke,
        shape: Shape,
        pressure: Float,
    ) {
        s.clearGeometry()
        s.shaped = true
        val pts = shape.outline()
        brushEngine.start(s, StrokePoint(pts.first().x, pts.first().y, pressure))
        for (q in pts.drop(1)) brushEngine.extend(s, StrokePoint(q.x, q.y, pressure))
    }

    /** Commits the live stroke into the layer's pixels and records undo. */
    fun endStroke(end: StrokePoint?) {
        val s = liveStroke ?: return
        // A snapped shape is already final; the lift point must not add a tail to it.
        if (end != null && snap == null) stabilizer.finish(end).forEach { brushEngine.extend(s, it) }
        brushEngine.finish(s)
        snap = null
        liveStroke = null
        stampCache = null
        if (s.isEmpty()) return
        val r = Rect()
        s.dirty.roundOut(r)
        if (!r.intersect(0, 0, width, height)) return
        val layer = s.layer
        val before = Bitmap.createBitmap(layer.bitmap, r.left, r.top, r.width(), r.height())
        val c = Canvas(layer.bitmap)
        if (s.eraser) {
            brushEngine.render(c, s)
        } else {
            val sc = c.saveLayerAlpha(RectF(r), s.strokeAlpha)
            brushEngine.render(c, s)
            c.restoreToCount(sc)
        }
        val after = Bitmap.createBitmap(layer.bitmap, r.left, r.top, r.width(), r.height())
        val detached = pixelsEdited(layer)
        history.push(pixelCommand(layer, r, before, after).detaching(detached))
        changed()
    }

    fun cancelStroke() {
        liveStroke = null
        stampCache = null
        snap = null
    }

    private fun pixelCommand(
        layer: Layer,
        r: Rect,
        before: Bitmap,
        after: Bitmap,
    ) = Command(
        undo = {
            Canvas(layer.bitmap).drawBitmap(before, r.left.toFloat(), r.top.toFloat(), copyPaint)
            layer.pixelVersion++
        },
        redo = {
            Canvas(layer.bitmap).drawBitmap(after, r.left.toFloat(), r.top.toFloat(), copyPaint)
            layer.pixelVersion++
        },
        bytes = before.allocationByteCount.toLong() + after.allocationByteCount,
    )

    /**
     * Someone painted into the layer directly. A reference re-rendered from its original would lose
     * that work, so the layer stops tracking an original and its pixels become the truth.
     */
    private fun pixelsEdited(layer: Layer): Detached? {
        layer.pixelVersion++
        val src = layer.source ?: return null
        val detached = Detached(layer, src, layer.props.transform)
        detached.apply()
        return detached
    }

    /**
     * A reference that stopped tracking its original because it was painted on. Undoing the paint
     * must bring the original and its placement back, or the next move would work from resampled
     * pixels and the next save would drop the original for good. While only undo history holds the
     * original, its memory is counted there.
     */
    private class Detached(val layer: Layer, val source: Bitmap, val transform: LayerTransform?) {
        fun apply() {
            layer.source = null
            layer.props = layer.props.copy(transform = null)
        }

        fun restore() {
            layer.source = source
            layer.props = layer.props.copy(transform = transform)
        }
    }

    private fun Command.detaching(d: Detached?): Command =
        if (d == null) {
            this
        } else {
            Command(
                undo = {
                    undo()
                    d.restore()
                },
                redo = {
                    redo()
                    d.apply()
                },
                bytes = bytes + d.source.allocationByteCount,
            )
        }

    // ---------------------------------------------------------------- low-latency preview (P2-01)

    /** True when no visible layer sits above the live stroke's layer (nothing would cover it). */
    val liveStrokeOnTop: Boolean
        get() {
            val s = liveStroke ?: return false
            val i = _layers.indexOf(s.layer)
            return i >= 0 && _layers.drop(i + 1).none { it.props.visible }
        }

    /**
     * An immutable copy of the live stroke (plus an optional [predicted] tail) for the low-latency
     * overlay, which draws on its own render thread and must never touch the editor's live data.
     */
    fun livePreview(predicted: List<StrokePoint>): LivePreview? {
        val s = liveStroke ?: return null
        val alpha = (s.strokeAlpha * s.layer.props.opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        // The stabilizer makes the committed line trail the pen. In the preview, bridge from the
        // smoothed end to where the nib really is (then the prediction) so ink stays under the pen;
        // pen-up still commits the smoothed line.
        // Stamped (low-flow) strokes bridge to the real nib but skip the prediction: predicted stamps would
        // be faint ink that appears and then vanishes.
        val ahead = if (s.stamped) emptyList() else predicted
        val tail = if (snap == null) listOfNotNull(rawPoints.lastOrNull()) + ahead else emptyList()
        return LivePreview.of(s, tail, alpha, width, height, cache = stampCacheFor(s))
    }

    /** Stamps already sent to the overlay for the live stroke (O1); see [StampCache]. */
    private var stampCache: StampCache? = null

    /** The live stroke's overlay stamp cache, if it has one (tests). */
    internal val liveStampCache: StampCache? get() = stampCache

    /**
     * Stamped strokes (tips, grain, low flow) keep their stamps in a [StampCache], so a whole-stroke overlay frame
     * costs only what is new. A rebuilt stroke (hold-to-snap) starts a new cache. Erasers never reach the overlay,
     * and the airbrush's soft dabs are drawn their own way, so neither uses one.
     */
    private fun stampCacheFor(s: LiveStroke): StampCache? {
        if (!s.stamped || s.eraser || s.brush.kind == BrushKind.AIRBRUSH) return null
        val c = stampCache
        if (c != null && c.stroke === s && c.generation == s.generation) return c
        return StampCache(width, height, s.tipImage, s, s.generation).also { stampCache = it }
    }

    /** How much of the live stroke exists, so the overlay can send only what is new. */
    class LiveInfo(
        val segments: Int,
        val dabs: Int,
        val generation: Int,
        val alpha: Int,
        /**
         * Pressure → opacity line (B-02): its strongest ink wins across the whole stroke, which needs the
         * whole stroke in one layer, so the overlay must send whole frames rather than deltas.
         */
        val graded: Boolean = false,
        /**
         * Paper grain (B-03) masks the whole stroke at once; piece-by-piece deltas would mask overlaps twice,
         * so the overlay must send whole frames.
         */
        val textured: Boolean = false,
    ) {
        /** The overlay must redraw the whole stroke each frame rather than add deltas. */
        val wholeFrames: Boolean get() = graded || textured
    }

    val liveInfo: LiveInfo?
        get() {
            val s = liveStroke ?: return null
            val alpha = (s.strokeAlpha * s.layer.props.opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
            return LiveInfo(s.segs.size, s.dabs.size, s.generation, alpha, s.graded, s.grain != null)
        }

    /**
     * Only the part of the live stroke added since ([fromSeg], [fromDab]), for incremental drawing on
     * the front buffer: each update is tiny, so every pen position is drawn and nothing queues up.
     */
    fun liveDelta(
        fromSeg: Int,
        fromDab: Int,
    ): LivePreview? {
        val s = liveStroke ?: return null
        return LivePreview.of(s, emptyList(), OPAQUE, width, height, fromSeg, fromDab)
    }

    /** Memory the undo history currently holds, in bytes. */
    val historyBytes: Long get() = history.weight

    // ---------------------------------------------------------------- fill (P2-04)

    /**
     * Pixels the fill bucket reads, as a private copy that may go to a background thread: the active
     * layer alone, or everything visible (references included) when [allLayers] is true.
     */
    fun fillSource(allLayers: Boolean): IntArray? {
        val layer = activeLayer ?: return null
        val src =
            if (allLayers) {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { composite(Canvas(it)) }
            } else {
                layer.bitmap
            }
        return IntArray(width * height).also { src.getPixels(it, 0, width, 0, 0, width, height) }
    }

    /**
     * Paints [region] onto layer [layerId] in [color] as one undo step. Matched pixels are painted
     * over; the rim pixels go under the existing lines so their anti-aliased edges stay intact.
     * Returns a reason when blocked.
     */
    fun applyFill(
        layerId: String,
        region: FillRegion,
        color: Int,
        opacity: Float,
    ): String? {
        if (transformSession != null || liveStroke != null) return "Finish the current action first"
        val layer = _layers.firstOrNull { it.props.id == layerId } ?: return "No layer"
        if (!layer.props.visible) return "Layer is hidden"
        if (layer.props.locked) return "Layer is locked"
        if (region.width != width || region.isEmpty) return null
        val r = Rect(region.left, region.top, region.right, region.bottom)
        val rgb = color and 0x00FFFFFF
        val alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt()
        val core = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        val edge = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        val row = IntArray(r.width())
        val rowEdge = IntArray(r.width())
        for (y in r.top until r.bottom) {
            for (x in r.left until r.right) {
                val i = y * width + x
                row[x - r.left] = if (region.core[i]) (alpha shl 24) or rgb else 0
                rowEdge[x - r.left] = if (region.edge[i]) (alpha shl 24) or rgb else 0
            }
            core.setPixels(row, 0, r.width(), 0, y - r.top, r.width(), 1)
            edge.setPixels(rowEdge, 0, r.width(), 0, y - r.top, r.width(), 1)
        }
        val before = Bitmap.createBitmap(layer.bitmap, r.left, r.top, r.width(), r.height())
        val c = Canvas(layer.bitmap)
        c.drawBitmap(core, r.left.toFloat(), r.top.toFloat(), null)
        c.drawBitmap(edge, r.left.toFloat(), r.top.toFloat(), underPaint)
        core.recycle()
        edge.recycle()
        val after = Bitmap.createBitmap(layer.bitmap, r.left, r.top, r.width(), r.height())
        val detached = pixelsEdited(layer)
        history.push(pixelCommand(layer, r, before, after).detaching(detached))
        changed()
        return null
    }

    private val underPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER) }

    // ---------------------------------------------------------------- transform

    var transformSession: TransformSession? = null
        private set

    private val transformPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun matrixOf(
        t: LayerTransform,
        src: Bitmap,
    ): Matrix {
        val a = t.affine(src.width, src.height)
        return Matrix().apply { setValues(floatArrayOf(a[0], a[1], a[2], a[3], a[4], a[5], 0f, 0f, 1f)) }
    }

    /** Redraws a reference layer's pixels from its original image and transform. */
    private fun renderFromSource(layer: Layer) {
        val src = layer.source ?: return
        val t = layer.props.transform ?: LayerTransform.fitCenter(src.width, src.height, width, height)
        layer.bitmap.eraseColor(Color.TRANSPARENT)
        Canvas(layer.bitmap).drawBitmap(src, matrixOf(t, src), transformPaint)
        layer.pixelVersion++
    }

    /**
     * Starts moving/scaling/rotating/flipping layer [id]. Reference layers may be transformed even
     * though they are locked for drawing; locked raster layers may not. Returns a reason when blocked.
     */
    fun beginTransform(id: String): String? {
        if (liveStroke != null || transformSession != null) return "Finish the current action first"
        val layer = _layers.firstOrNull { it.props.id == id } ?: return "No layer"
        if (!layer.props.visible) return "Layer is hidden"
        val isRef = layer.props.type == LayerType.REFERENCE
        if (!isRef && layer.props.locked) return "Layer is locked"
        if (isRef && layer.source == null) {
            // Projects from before originals were kept: adopt the current pixels as the original.
            layer.source = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            layer.props = layer.props.copy(transform = LayerTransform.identity(width, height))
        }
        val source = if (isRef) requireNotNull(layer.source) else layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val start =
            if (isRef) {
                layer.props.transform ?: LayerTransform.identity(width, height)
            } else {
                LayerTransform.identity(width, height)
            }
        transformSession = TransformSession(layer, source, start, start, bakes = !isRef)
        revision++
        return null
    }

    /** Live update while dragging; nothing is written or recorded until [commitTransform]. */
    fun setTransform(t: LayerTransform) {
        transformSession?.current = t
    }

    fun flipTransform(horizontal: Boolean) {
        val s = transformSession ?: return
        s.current = if (horizontal) s.current.flippedHorizontally() else s.current.flippedVertically()
    }

    /** Back to the original placement: fitted for references, untouched for raster layers. */
    fun resetTransform() {
        val s = transformSession ?: return
        s.current =
            if (s.bakes) {
                LayerTransform.identity(width, height)
            } else {
                LayerTransform.fitCenter(s.source.width, s.source.height, width, height)
            }
    }

    fun cancelTransform() {
        if (transformSession == null) return
        transformSession = null
        revision++
    }

    /** Applies the transform as one undoable step. Returns false when nothing changed. */
    fun commitTransform(): Boolean {
        val s = transformSession ?: return false
        transformSession = null
        if (s.current == s.start) {
            revision++
            return false
        }
        val layer = s.layer
        if (s.bakes) {
            val before = s.source
            layer.bitmap.eraseColor(Color.TRANSPARENT)
            Canvas(layer.bitmap).drawBitmap(before, matrixOf(s.current, before), transformPaint)
            layer.pixelVersion++
            val after = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            history.push(pixelCommand(layer, Rect(0, 0, width, height), before, after))
        } else {
            val old = layer.props
            val new = old.copy(transform = s.current)
            layer.props = new
            renderFromSource(layer)
            history.push(
                Command(
                    undo = { layer.props = layer.props.copy(transform = old.transform); renderFromSource(layer) },
                    redo = { layer.props = layer.props.copy(transform = new.transform); renderFromSource(layer) },
                ),
            )
        }
        changed()
        return true
    }

    // ---------------------------------------------------------------- history

    fun undo(): Boolean {
        if (liveStroke != null || transformSession != null) return false
        val c = history.popUndo() ?: return false
        c.undo()
        changed()
        return true
    }

    fun redo(): Boolean {
        if (liveStroke != null || transformSession != null) return false
        val c = history.popRedo() ?: return false
        c.redo()
        changed()
        return true
    }

    // ---------------------------------------------------------------- rendering

    private fun applyLayerPaint(p: LayerProps) {
        layerPaint.alpha = (p.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
        layerPaint.colorFilter = if (p.grayscale) grayFilter else null
    }

    private fun drawLayerInto(
        canvas: Canvas,
        layer: Layer,
    ) {
        applyLayerPaint(layer.props)
        canvas.drawBitmap(layer.bitmap, 0f, 0f, layerPaint)
    }

    /**
     * Draws all visible layers bottom to top in canvas coordinates.
     * With [forExport], layers marked "exclude from export" (references) are skipped
     * and the live stroke is not drawn.
     */
    fun composite(
        canvas: Canvas,
        forExport: Boolean = false,
        /** False while the live stroke is shown on the low-latency overlay instead. */
        drawLive: Boolean = true,
    ) {
        val live = if (forExport || !drawLive) null else liveStroke
        val w = width.toFloat()
        val h = height.toFloat()
        for (layer in _layers) {
            val p = layer.props
            if (!p.visible) continue
            if (forExport && p.excludeFromExport) continue
            val session = transformSession
            if (!forExport && session != null && session.layer === layer) {
                applyLayerPaint(p)
                val sc = canvas.save()
                canvas.concat(matrixOf(session.current, session.source))
                canvas.drawBitmap(session.source, 0f, 0f, layerPaint)
                canvas.restoreToCount(sc)
            } else if (live != null && live.layer === layer) {
                applyLayerPaint(p)
                val sc = canvas.saveLayer(0f, 0f, w, h, layerPaint)
                canvas.drawBitmap(layer.bitmap, 0f, 0f, bitmapPaint)
                if (live.eraser) {
                    brushEngine.render(canvas, live)
                } else {
                    val s2 = canvas.saveLayerAlpha(0f, 0f, w, h, live.strokeAlpha)
                    brushEngine.render(canvas, live)
                    canvas.restoreToCount(s2)
                }
                canvas.restoreToCount(sc)
            } else {
                drawLayerInto(canvas, layer)
            }
        }
    }

    /** Flattened image for export. [background] null = transparent. */
    fun flatten(background: Int? = Color.WHITE): Bitmap {
        val out = newBitmap()
        val c = Canvas(out)
        if (background != null) c.drawColor(background)
        composite(c, forExport = true)
        return out
    }

    /** Small preview for the gallery, including reference layers. */
    fun thumbnail(maxSide: Int = 512): Bitmap {
        val s = min(1f, maxSide.toFloat() / maxOf(width, height))
        val tw = (width * s).roundToInt().coerceAtLeast(1)
        val th = (height * s).roundToInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.scale(s, s)
        composite(c, forExport = false)
        return out
    }

    /**
     * The layer's own pixels (no opacity or grayscale) scaled to fit [maxSide], for the layers panel.
     * Cheap enough for the main thread: the scale-down samples only the output pixels.
     */
    fun layerThumbnail(
        id: String,
        maxSide: Int,
    ): Bitmap? {
        val layer = _layers.firstOrNull { it.props.id == id } ?: return null
        val s = min(1f, maxSide.toFloat() / maxOf(width, height))
        val out =
            Bitmap.createBitmap(
                (width * s).roundToInt().coerceAtLeast(1),
                (height * s).roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        val c = Canvas(out)
        c.scale(s, s)
        c.drawBitmap(layer.bitmap, 0f, 0f, bitmapPaint)
        return out
    }

    /** Colour of everything visible (references included) at a canvas point. */
    fun sampleColor(
        x: Float,
        y: Float,
    ): Int {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.translate(-x, -y)
        composite(c, forExport = false)
        return bmp.getPixel(0, 0) or 0xFF000000.toInt()
    }

    fun markSaved() {
        savedRevision = revision
    }
}
