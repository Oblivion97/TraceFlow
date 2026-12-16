package com.traceflow.feature.canvas

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.traceflow.core.data.ImageIO
import com.traceflow.core.data.ProjectStore
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.ExportFormat
import com.traceflow.core.domain.FloodFill
import com.traceflow.core.domain.ImageMime
import com.traceflow.core.domain.MemoryBudget
import com.traceflow.core.domain.ThumbnailPlan
import com.traceflow.core.domain.TraceOptions
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.Tool
import com.traceflow.core.domain.model.UiMode
import com.traceflow.core.engine.Editor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class EditorUiState(
    val open: Boolean = false,
    val name: String = "",
    val canvasWidth: Int = 0,
    val canvasHeight: Int = 0,
    /** Bottom to top. */
    val layers: List<LayerProps> = emptyList(),
    val activeLayerId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val brush: BrushSettings = BrushSettings(),
    val tool: Tool = Tool.DRAW,
    val showLayers: Boolean = false,
    val fingerDrawing: Boolean = false,
    val isDrawing: Boolean = false,
    val busy: Boolean = false,
    val recentColors: List<Int> = DEFAULT_SWATCHES,
    val revision: Long = 0L,
    /** Small previews per layer id, refreshed shortly after each change. */
    val thumbnails: Map<String, ImageBitmap> = emptyMap(),
    /** A layer is being moved/scaled/rotated; the transform bar replaces the normal chrome. */
    val transforming: Boolean = false,
    /** Bumped when the canvas must repaint without a document change (live transform buttons). */
    val viewTick: Long = 0L,
    /** App settings the editor UI and canvas read (interface mode, S Pen options, …). */
    val settings: AppSettings = AppSettings(),
    val fill: FillOptions = FillOptions(),
    /** The last non-eraser brush, which Lite's single "brush" button returns to. */
    val lastBrush: BrushKind = BrushKind.PEN,
    /** Image shown in the floating reference window, if open (P2-07). */
    val floating: ImageBitmap? = null,
    /** Shown under the drawing's name: whether the latest change is on disk. */
    val saveStatus: SaveStatus = SaveStatus.SAVED,
)

enum class SaveStatus(val label: String) { NEW("Not saved yet"), SAVED("Saved"), EDITED("Edited"), SAVING("Saving…") }

/** Fill bucket options for this session. */
data class FillOptions(
    val tolerance: Int = 15,
    val gapClose: Int = 3,
    val allLayers: Boolean = false,
)

val DEFAULT_SWATCHES =
    listOf(
        Color.BLACK, Color.WHITE, 0xFF7F7F7F.toInt(), 0xFFE53935.toInt(), 0xFFFB8C00.toInt(),
        0xFFFDD835.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFF6D4C41.toInt(),
    )

/** Owns the open [Editor] and turns UI intents into editor calls. */
class EditorViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProjectStore(app)
    private val budget = MemoryBudget.forThisProcess()
    private val settingsStore = SettingsStore.get(app)
    private val settings: AppSettings get() = settingsStore.current

    var editor: Editor? = null
        private set
    private var file: File? = null

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    private var previousKind = BrushKind.PEN
    private var propsBeforeDrag: LayerProps? = null

    init {
        // Settings can change in the Settings screen while a drawing is open; apply them live.
        viewModelScope.launch {
            settingsStore.settings.collect { s ->
                _state.update {
                    it.copy(
                        settings = s,
                        brush = it.brush.copy(stabilizer = s.stabilizer, pressureCurve = s.pressureCurve),
                    )
                }
            }
        }
    }

    private fun sayLayerLimit(ed: Editor) =
        say("Layer limit reached (${ed.maxLayers} at this canvas size on this device)")

    private fun say(msg: String) {
        _messages.tryEmit(msg)
    }

    /** Copies editor state into the UI state. Call after every editor change. */
    private fun sync() {
        val ed = editor
        _state.update { s ->
            if (ed == null) {
                s.copy(open = false, layers = emptyList(), activeLayerId = null, canUndo = false, canRedo = false)
            } else {
                s.copy(
                    open = true,
                    name = ed.name,
                    saveStatus =
                        when {
                            s.saveStatus == SaveStatus.SAVING -> SaveStatus.SAVING
                            ed.isDirty -> SaveStatus.EDITED
                            // Never claim "Saved" before the file is on disk (a brand-new drawing).
                            file?.exists() != true -> SaveStatus.NEW
                            else -> SaveStatus.SAVED
                        },
                    canvasWidth = ed.width,
                    canvasHeight = ed.height,
                    layers = ed.layers.map { it.props },
                    activeLayerId = ed.activeLayerId,
                    canUndo = ed.canUndo,
                    canRedo = ed.canRedo,
                    revision = ed.revision,
                    transforming = ed.transformSession != null,
                )
            }
        }
    }

    private val autosaver = Autosaver(viewModelScope, { settings.autosaveSeconds * 1_000L }) { save(quiet = true) }

    private fun scheduleAutosave() = autosaver.schedule()

    private fun afterEdit() {
        sync()
        scheduleAutosave()
        scheduleThumbnails()
    }

    // ------------------------------------------------------------ thumbnails

    private val thumbVersions = HashMap<String, Long>()
    private var thumbJob: Job? = null

    /** Debounced so a burst of edits costs one refresh; well under the 300 ms the panel promises. */
    private fun scheduleThumbnails(delayMs: Long = THUMB_DELAY_MS) {
        thumbJob?.cancel()
        thumbJob =
            viewModelScope.launch {
                delay(delayMs)
                refreshThumbnails()
            }
    }

    private fun refreshThumbnails() {
        val ed = editor ?: return
        val current = ed.layers.map { it.props.id to it.pixelVersion }
        val stale = ThumbnailPlan.stale(current, thumbVersions)
        val removed = ThumbnailPlan.removed(current, thumbVersions)
        if (stale.isEmpty() && removed.isEmpty()) return
        val thumbs = _state.value.thumbnails.toMutableMap()
        removed.forEach { id ->
            thumbs.remove(id)
            thumbVersions.remove(id)
        }
        for (id in stale) {
            val layer = ed.layers.firstOrNull { it.props.id == id } ?: continue
            val bmp = ed.layerThumbnail(id, THUMB_SIDE_PX) ?: continue
            thumbs[id] = bmp.asImageBitmap()
            thumbVersions[id] = layer.pixelVersion
        }
        _state.update { it.copy(thumbnails = thumbs) }
    }

    // ------------------------------------------------------------ open / close

    fun newCanvas(
        width: Int,
        height: Int,
        name: String = "Drawing",
    ) {
        if (!budget.fits(width, height)) {
            say("That canvas is too big for this device")
            return
        }
        val ed = newEditor(width, height, name)
        ed.addRasterLayer()
        attach(ed, store.newFile(name))
    }

    /** One-tap Trace Mode: new canvas shaped like the photo, photo as reference, ink layer on top. */
    fun traceFromUri(
        uri: Uri,
        options: TraceOptions = TraceOptions(),
    ) {
        viewModelScope.launch {
            setBusy(true)
            try {
                closeInternal()
                val image = ImageIO.decode(getApplication(), uri, MAX_TRACE_SIDE)
                val s = MAX_TRACE_SIDE.toFloat() / max(image.width, image.height)
                // Shrink the canvas (keeping the photo's shape) if this device can't hold it.
                val (w, h) =
                    budget.largestFitting(
                        (image.width * s).roundToInt().coerceAtLeast(1),
                        (image.height * s).roundToInt().coerceAtLeast(1),
                    )
                val ed = newEditor(w, h, "Trace")
                ed.addReferenceLayer(image)?.let { ref ->
                    // Set up before tracing; not an edit the user should have to undo.
                    ref.props = ref.props.copy(opacity = options.opacity, grayscale = options.grayscale)
                }
                attach(ed, store.newFile("Trace"))
            } catch (t: Throwable) {
                say("Couldn't open that image: ${t.message}")
            } finally {
                setBusy(false)
            }
        }
    }

    fun open(f: File) {
        viewModelScope.launch {
            setBusy(true)
            try {
                closeInternal()
                attach(store.load(f, budget), f)
            } catch (t: Throwable) {
                say("Couldn't open ${f.nameWithoutExtension}: ${t.message}")
            } finally {
                setBusy(false)
            }
        }
    }

    private fun newEditor(
        w: Int,
        h: Int,
        name: String,
    ) = Editor(w, h, name, maxLayers = budget.maxLayers(w, h), undoBudgetBytes = budget.undoBytes)

    private fun attach(
        ed: Editor,
        f: File,
    ) {
        ed.name = f.nameWithoutExtension
        ed.markSaved()
        editor = ed
        file = f
        thumbVersions.clear()
        val s = settings
        _state.update {
            it.copy(
                tool = Tool.DRAW,
                showLayers = false,
                isDrawing = false,
                thumbnails = emptyMap(),
                fingerDrawing = s.fingerDrawing,
                brush = it.brush.copy(size = s.sizeFor(it.brush.kind), flow = s.flowFor(it.brush.kind)),
            )
        }
        sync()
        scheduleThumbnails(delayMs = 0)
    }

    /** Saves and returns to the gallery. */
    fun close() {
        viewModelScope.launch {
            closeInternal()
            sync()
        }
    }

    private suspend fun closeInternal() {
        autosaver.cancelPending()
        rememberBrushSize()
        if (editor != null) save(quiet = true)
        editor = null
        file = null
    }

    private fun setBusy(b: Boolean) = _state.update { it.copy(busy = b) }

    // ------------------------------------------------------------ save / export

    fun saveNow() {
        viewModelScope.launch { save(quiet = false) }
    }

    private suspend fun save(quiet: Boolean) {
        val ed = editor ?: return
        val f = file ?: return
        if (!ed.isDirty && f.exists()) {
            if (!quiet) say("Saved")
            return
        }
        val rev = ed.revision
        _state.update { it.copy(saveStatus = SaveStatus.SAVING) }
        try {
            store.save(f, store.snapshot(ed))
            if (ed.revision == rev) ed.markSaved()
            if (!quiet) say("Saved")
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Log.e(TAG, "Save failed: ${f.name}", t)
            say("Couldn't save — your last saved version is safe. ${t.message ?: t.javaClass.simpleName}")
        } finally {
            _state.update {
                it.copy(
                    saveStatus =
                        when {
                            ed.isDirty -> SaveStatus.EDITED
                            !f.exists() -> SaveStatus.NEW
                            else -> SaveStatus.SAVED
                        },
                )
            }
        }
    }

    fun exportPng(transparent: Boolean) = export(ExportFormat.PNG, transparent)

    /** Exports what will be exported: reference layers stay out unless "Include in export" is on. */
    fun export(
        format: ExportFormat,
        transparent: Boolean,
    ) {
        val ed = editor ?: return
        viewModelScope.launch {
            setBusy(true)
            try {
                val bmp = ed.flatten(if (format.transparent(transparent)) null else Color.WHITE)
                ImageIO.export(getApplication(), bmp, ed.name, format)
                say("Exported ${format.label} to Pictures/TraceFlow")
            } catch (t: Throwable) {
                say("Export failed: ${t.message}")
            } finally {
                setBusy(false)
            }
        }
    }

    /** A small picture of exactly what [export] will produce, for the export sheet. */
    fun exportPreview(transparent: Boolean): ImageBitmap? {
        val ed = editor ?: return null
        val full = ed.flatten(if (transparent) null else Color.WHITE)
        val s = EXPORT_PREVIEW_SIDE.toFloat() / maxOf(full.width, full.height)
        if (s >= 1f) return full.asImageBitmap()
        val small =
            Bitmap.createScaledBitmap(
                full,
                (full.width * s).roundToInt().coerceAtLeast(1),
                (full.height * s).roundToInt().coerceAtLeast(1),
                true,
            )
        full.recycle()
        return small.asImageBitmap()
    }

    // ------------------------------------------------------------ layers

    fun addLayer() {
        val ed = editor ?: return
        if (ed.addRasterLayer() == null) sayLayerLimit(ed)
        afterEdit()
    }

    /** Adds a reference image to the current canvas: own layer at the bottom + ink layer on top. */
    fun addReference(uri: Uri) = addReferences(listOf(uri))

    /** Dropped or pasted images: each becomes its own reference layer, in order, until the budget is full. */
    fun addReferences(uris: List<Uri>) {
        val ed = editor ?: return
        if (ed.transformSession != null) return say("Finish the transform first")
        viewModelScope.launch {
            setBusy(true)
            try {
                for (uri in uris) {
                    try {
                        val image = ImageIO.decode(getApplication(), uri, max(ed.width, ed.height))
                        if (ed.addReferenceLayer(image) == null) {
                            sayLayerLimit(ed)
                            break
                        }
                    } catch (t: Throwable) {
                        say("Couldn't open that image: ${t.message}")
                    }
                }
                afterEdit()
            } finally {
                setBusy(false)
            }
        }
    }

    fun onImportRejected() = say(ImageMime.UNSUPPORTED_MESSAGE)

    fun onNothingToPaste() = say("Copy a picture first, then paste it here")

    fun selectLayer(id: String) {
        editor?.setActive(id)
        sync()
    }

    fun deleteLayer(id: String) {
        editor?.removeLayer(id)
        afterEdit()
    }

    fun moveLayer(
        id: String,
        up: Boolean,
    ) {
        editor?.moveLayer(id, if (up) 1 else -1)
        afterEdit()
    }

    fun duplicateLayer(id: String) {
        val ed = editor ?: return
        if (ed.duplicateLayer(id) == null) sayLayerLimit(ed)
        afterEdit()
    }

    fun mergeDown(id: String) {
        editor?.mergeDown(id)?.let(::say)
        afterEdit()
    }

    fun clearLayer(id: String) {
        editor?.clearLayer(id)?.let(::say)
        afterEdit()
    }

    fun toggleVisible(id: String) = editProps(id) { it.copy(visible = !it.visible) }

    fun toggleLocked(id: String) = editProps(id) { it.copy(locked = !it.locked) }

    fun toggleGrayscale(id: String) = editProps(id) { it.copy(grayscale = !it.grayscale) }

    fun toggleExport(id: String) = editProps(id) { it.copy(excludeFromExport = !it.excludeFromExport) }

    fun renameLayer(
        id: String,
        name: String,
    ) = editProps(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    private fun editProps(
        id: String,
        t: (LayerProps) -> LayerProps,
    ) {
        editor?.updateProps(id, recordUndo = true, transform = t)
        afterEdit()
    }

    /** Live while dragging; [finished] records one undo step for the whole drag. */
    fun setLayerOpacity(
        id: String,
        value: Float,
        finished: Boolean,
    ) {
        val ed = editor ?: return
        val current = ed.layers.firstOrNull { it.props.id == id }?.props ?: return
        if (propsBeforeDrag?.id != id) propsBeforeDrag = current
        ed.updateProps(
            id,
            recordUndo = finished,
            before = propsBeforeDrag,
        ) { it.copy(opacity = value.coerceIn(0f, 1f)) }
        if (finished) {
            propsBeforeDrag = null
            afterEdit()
        } else {
            sync()
        }
    }

    // ------------------------------------------------------------ fill

    fun setFillOptions(transform: (FillOptions) -> FillOptions) = _state.update { it.copy(fill = transform(it.fill)) }

    /**
     * Fill bucket tap. The pixel copy is taken on the main thread, the flood fill runs in the
     * background, and the result is applied on the main thread only if nothing changed meanwhile.
     */
    fun fillAt(
        x: Float,
        y: Float,
    ) {
        val ed = editor ?: return
        val layerId = ed.activeLayerId ?: return say("Select a layer first")
        val target = ed.layers.firstOrNull { it.props.id == layerId } ?: return
        if (target.props.locked) return say("Layer is locked")
        if (!target.props.visible) return say("Layer is hidden")
        val opts = _state.value.fill
        val brush = _state.value.brush
        val source = ed.fillSource(opts.allLayers) ?: return
        val revision = ed.revision
        viewModelScope.launch {
            setBusy(true)
            try {
                val region =
                    withContext(Dispatchers.Default) {
                        FloodFill.region(
                            source,
                            ed.width,
                            ed.height,
                            x.toInt().coerceIn(0, ed.width - 1),
                            y.toInt().coerceIn(0, ed.height - 1),
                            opts.tolerance,
                            opts.gapClose,
                        )
                    }
                // A stroke or undo while computing would make the fill land on stale pixels; skip it.
                if (editor !== ed || ed.revision != revision) return@launch say("Canvas changed; tap again to fill")
                ed.applyFill(layerId, region, brush.color, brush.opacity)?.let(::say)
                afterEdit()
            } finally {
                setBusy(false)
            }
        }
    }

    // ------------------------------------------------------------ floating reference (P2-07)

    /** Pixels behind the floating window, kept for colour picking. Read-only, main thread. */
    private var floatingPixels: Bitmap? = null

    fun openFloatingReference(uri: Uri) {
        viewModelScope.launch {
            try {
                showFloating(ImageIO.decode(getApplication(), uri, FLOATING_MAX_SIDE))
            } catch (t: Throwable) {
                say("Couldn't open that image: ${t.message}")
            }
        }
    }

    /** Shows a layer (a reference's original, when it has one) in the floating window. */
    fun openLayerInFloating(id: String) {
        val layer = editor?.layers?.firstOrNull { it.props.id == id } ?: return
        showFloating(layer.source ?: layer.bitmap.copy(Bitmap.Config.ARGB_8888, false))
    }

    private fun showFloating(bmp: Bitmap) {
        floatingPixels = bmp
        _state.update { it.copy(floating = bmp.asImageBitmap()) }
    }

    fun closeFloating() {
        floatingPixels = null
        _state.update { it.copy(floating = null) }
    }

    fun sampleFloating(
        x: Int,
        y: Int,
    ) {
        val bmp = floatingPixels ?: return
        if (x !in 0 until bmp.width || y !in 0 until bmp.height) return
        val c = bmp.getPixel(x, y)
        // Transparent areas pick white (the paper), not invisible black.
        setColor(if (Color.alpha(c) < 16) Color.WHITE else c)
    }

    // ------------------------------------------------------------ rail

    fun moveRail(
        side: DockSide,
        offset: Float,
    ) = settingsStore.update {
        // Pin the strip to its current edge first, so moving the rail never drags the strip across too.
        it.copy(railSide = side, railOffset = offset, stripSide = it.stripEdge)
    }

    fun moveStrip(
        side: DockSide,
        offset: Float,
    ) = settingsStore.update { it.copy(stripSide = side, stripOffset = offset) }

    // ------------------------------------------------------------ transform

    /** Starts moving/scaling/rotating the given layer (the active one by default). */
    fun beginTransform(id: String? = null) {
        val ed = editor ?: return
        val target = id ?: ed.activeLayerId ?: return say("Select a layer first")
        ed.beginTransform(target)?.let(::say) ?: run {
            ed.setActive(target)
            _state.update { it.copy(showLayers = false, tool = Tool.DRAW) }
        }
        sync()
    }

    fun flipTransform(horizontal: Boolean) {
        editor?.flipTransform(horizontal)
        repaint()
    }

    fun resetTransform() {
        editor?.resetTransform()
        repaint()
    }

    fun commitTransform() {
        val ed = editor ?: return
        if (ed.commitTransform()) afterEdit() else sync()
    }

    fun cancelTransform() {
        editor?.cancelTransform()
        sync()
    }

    private fun repaint() = _state.update { it.copy(viewTick = it.viewTick + 1) }

    // ------------------------------------------------------------ history

    fun undo() {
        if (editor?.undo() == true) afterEdit()
    }

    fun redo() {
        if (editor?.redo() == true) afterEdit()
    }

    // ------------------------------------------------------------ brush & tools

    fun setBrushKind(kind: BrushKind) {
        rememberBrushSize()
        _state.update {
            if (it.brush.kind != BrushKind.ERASER) previousKind = it.brush.kind
            // Each brush comes back at the size it was last used with.
            it.copy(
                brush = it.brush.copy(kind = kind, size = settings.sizeFor(kind), flow = settings.flowFor(kind)),
                tool = Tool.DRAW,
                lastBrush = if (kind == BrushKind.ERASER) it.lastBrush else kind,
            )
        }
    }

    /** Stores the current brush's size so it is restored next time that brush is picked. */
    private fun rememberBrushSize() {
        val b = _state.value.brush
        settingsStore.update { it.withBrushSize(b.kind, b.size).withBrushFlow(b.kind, b.flow) }
    }

    fun toggleEraser() {
        val k = _state.value.brush.kind
        setBrushKind(if (k == BrushKind.ERASER) previousKind else BrushKind.ERASER)
    }

    fun setBrushSize(size: Float) = _state.update { it.copy(brush = it.brush.copy(size = size.coerceIn(1f, 400f))) }

    /** Ink per pass (B-01); remembered per brush like size. */
    fun setBrushFlow(f: Float) =
        _state.update { it.copy(brush = it.brush.copy(flow = f.coerceIn(AppSettings.MIN_FLOW, 1f))) }

    fun setBrushOpacity(o: Float) = _state.update { it.copy(brush = it.brush.copy(opacity = o.coerceIn(0.01f, 1f))) }

    fun setStabilizer(level: Int) = settingsStore.update { it.copy(stabilizer = level) }

    fun setPressureCurve(curve: PressureCurveKind) = settingsStore.update { it.copy(pressureCurve = curve) }

    fun toggleUiMode() =
        settingsStore.update { it.copy(uiMode = if (it.uiMode == UiMode.LITE) UiMode.PRO else UiMode.LITE) }

    /**
     * Sets the brush colour. [remember] adds it to the recent colours; live previews (a colour-puck
     * drag) pass false so only the colour you settle on is kept. Picking a colour leaves the
     * eyedropper and the eraser, but keeps the fill bucket selected.
     */
    fun setColor(
        color: Int,
        remember: Boolean = true,
    ) {
        // Leaving the eraser: keep its size for next time, and bring the brush back at its own size.
        val leavingEraser = _state.value.brush.kind == BrushKind.ERASER
        if (leavingEraser) rememberBrushSize()
        _state.update { s ->
            val c = color or 0xFF000000.toInt()
            val recent =
                if (remember) (listOf(c) + s.recentColors.filter { it != c }).take(MAX_RECENT) else s.recentColors
            val kind = if (leavingEraser) previousKind else s.brush.kind
            val size = if (leavingEraser) settings.sizeFor(kind) else s.brush.size
            val flow = if (leavingEraser) settings.flowFor(kind) else s.brush.flow
            val tool = if (s.tool == Tool.EYEDROPPER) Tool.DRAW else s.tool
            s.copy(
                brush = s.brush.copy(color = c, kind = kind, size = size, flow = flow),
                recentColors = recent,
                tool = tool,
            )
        }
    }

    fun setTool(tool: Tool) = _state.update { it.copy(tool = tool) }

    fun toggleLayersPanel() = _state.update { it.copy(showLayers = !it.showLayers) }

    fun toggleFingerDrawing() = _state.update { it.copy(fingerDrawing = !it.fingerDrawing) }

    // ------------------------------------------------------------ canvas callbacks

    fun onStrokeStart() = _state.update { it.copy(isDrawing = true) }

    fun onStrokeEnd() {
        _state.update { it.copy(isDrawing = false) }
        afterEdit()
    }

    fun onBlocked(reason: String) = say(reason)

    override fun onCleared() {
        super.onCleared()
        // Best effort: the activity also saves in onStop.
    }

    companion object {
        private const val MAX_TRACE_SIDE = 2560
        private const val MAX_RECENT = 10
        private const val FLOATING_MAX_SIDE = 2048
        private const val THUMB_DELAY_MS = 120L
        private const val EXPORT_PREVIEW_SIDE = 720
        private const val TAG = "EditorViewModel"
        private const val THUMB_SIDE_PX = 128
    }
}
