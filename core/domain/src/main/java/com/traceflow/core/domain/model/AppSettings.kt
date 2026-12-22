package com.traceflow.core.domain.model

import com.traceflow.core.domain.BrushPresets

/** App-wide preferences. Pure data so every rule that reads them can be tested on the JVM. */
data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    /** Whether a new editor session starts with finger drawing on (S Pen only by default). */
    val fingerDrawing: Boolean = false,
    /** Seconds after the last edit before the drawing is saved automatically. */
    val autosaveSeconds: Int = 3,
    val defaultCanvasWidth: Int = 2048,
    val defaultCanvasHeight: Int = 2048,
    val stabilizer: Int = 3,
    val pressureCurve: PressureCurveKind = PressureCurveKind.LINEAR,
    /** Last size used per brush, so switching brushes brings each back as you left it. */
    val brushSizes: Map<BrushKind, Float> = DEFAULT_BRUSH_SIZES,
    /** Last flow used per brush (B-01); 1 = full ink, as before. */
    val brushFlows: Map<BrushKind, Float> = emptyMap(),
    val sideButton: SideButtonAction = SideButtonAction.ERASER,
    val hoverPreview: Boolean = true,
    /** Quick tools palette: S Pen button while hovering, or a one-finger long-press. */
    val quickTools: Boolean = true,
    val palmRejection: PalmRejection = PalmRejection.NORMAL,
    val uiMode: UiMode = UiMode.PRO,
    val railSide: DockSide = DockSide.LEFT,
    /** Vertical centre of the tool rail as a fraction of the screen height (0 = top, 1 = bottom). */
    val railOffset: Float = 0.5f,
    /** Edge the layer strip is docked to; null keeps it on the side away from the rail. */
    val stripSide: DockSide? = null,
    /** Vertical centre of the layer strip, same scale as [railOffset]. */
    val stripOffset: Float = 0.5f,
    val holdToSnap: Boolean = true,
    val lowLatencyInk: Boolean = true,
    /** Soft pen-on-paper sound while drawing. */
    val drawingSound: Boolean = true,
    /** The brush in use (B-04), by [BrushPreset.id]; it comes back after a restart. */
    val brushPreset: String = BrushPresets.DEFAULT_ID,
    /** The last drawing (non-eraser) brush, which erasing returns to, also after a restart (QA B-04 O6). */
    val lastDrawingPreset: String = BrushPresets.DEFAULT_ID,
    /**
     * Size, opacity and flow each brush was last used with (B-04), by [BrushPreset.id]. The Classic brushes keep
     * their size and flow in [brushSizes] and [brushFlows] (as before B-04) and only their opacity here.
     */
    val presetMemory: Map<String, BrushMemory> = emptyMap(),
) {
    /** The edge the layer strip actually uses: its own once moved, else the side away from the rail. */
    val stripEdge: DockSide
        get() = stripSide ?: if (railSide == DockSide.LEFT) DockSide.RIGHT else DockSide.LEFT

    fun sizeFor(kind: BrushKind): Float = brushSizes[kind] ?: DEFAULT_BRUSH_SIZES.getValue(kind)

    fun withBrushSize(
        kind: BrushKind,
        size: Float,
    ): AppSettings = copy(brushSizes = brushSizes + (kind to size.coerceIn(1f, 400f)))

    fun flowFor(kind: BrushKind): Float = brushFlows[kind] ?: 1f

    fun withBrushFlow(
        kind: BrushKind,
        flow: Float,
    ): AppSettings = copy(brushFlows = brushFlows + (kind to flow.coerceIn(MIN_FLOW, 1f)))

    /** What [preset] was last used with (its defaults the first time). */
    fun memoryFor(preset: BrushPreset): BrushMemory {
        val saved = presetMemory[preset.id]
        if (!preset.classic) return preset.clamp(saved ?: preset.defaults)
        return preset.clamp(
            BrushMemory(sizeFor(preset.kind), saved?.opacity ?: preset.settings.opacity, flowFor(preset.kind)),
        )
    }

    /** Remembers [memory] for [preset]; a Classic brush also updates its per-kind size and flow. */
    fun withBrushMemory(
        preset: BrushPreset,
        memory: BrushMemory,
    ): AppSettings {
        val m = preset.clamp(memory)
        val next = copy(presetMemory = presetMemory + (preset.id to m))
        return if (preset.classic) next.withBrushSize(preset.kind, m.size).withBrushFlow(preset.kind, m.flow) else next
    }

    /** Clamps values that may come from an older or hand-edited settings file. */
    fun sanitized(): AppSettings =
        copy(
            autosaveSeconds = AUTOSAVE_OPTIONS.minBy { kotlin.math.abs(it - autosaveSeconds) },
            defaultCanvasWidth = defaultCanvasWidth.coerceIn(MIN_CANVAS_SIDE, MAX_CANVAS_SIDE),
            defaultCanvasHeight = defaultCanvasHeight.coerceIn(MIN_CANVAS_SIDE, MAX_CANVAS_SIDE),
            stabilizer = stabilizer.coerceIn(0, 10),
            brushSizes =
                BrushKind.entries.associateWith {
                    (brushSizes[it] ?: DEFAULT_BRUSH_SIZES.getValue(it)).coerceIn(1f, 400f)
                },
            railOffset = railOffset.coerceIn(0f, 1f),
            stripOffset = stripOffset.coerceIn(0f, 1f),
            brushFlows = brushFlows.mapValues { (_, v) -> v.coerceIn(MIN_FLOW, 1f) },
            // Unknown ids (a newer version's brushes) are kept as they are, so going back and forth loses nothing.
            presetMemory = presetMemory.mapValues { (id, m) -> BrushPresets.byId(id)?.clamp(m) ?: m },
        )

    companion object {
        val AUTOSAVE_OPTIONS = listOf(3, 10, 30, 60)
        const val MIN_CANVAS_SIDE = 64
        const val MAX_CANVAS_SIDE = 8192
        const val MIN_FLOW = 0.05f

        val DEFAULT_BRUSH_SIZES: Map<BrushKind, Float> =
            mapOf(
                BrushKind.PEN to 12f,
                BrushKind.PENCIL to 8f,
                BrushKind.MARKER to 24f,
                BrushKind.AIRBRUSH to 60f,
                BrushKind.ERASER to 40f,
            )
    }
}

enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), SYSTEM("Follow system") }

/** How pen pressure maps to stroke width. [gamma] > 1 needs more pressure for a thick line. */
enum class PressureCurveKind(val label: String, val gamma: Float) {
    SOFT("Soft", 0.6f),
    LINEAR("Linear", 1f),
    FIRM("Firm", 1.7f),
}

enum class SideButtonAction(val label: String) { ERASER("Eraser"), EYEDROPPER("Eyedropper"), UNDO("Undo") }

enum class PalmRejection(val label: String, val description: String) {
    STRICT("Strict", "Ignore fingers while the S Pen is near the screen"),
    NORMAL("Normal", "Ignore fingers while the S Pen is drawing"),
    OFF("Off", "A finger touch interrupts the stroke"),
}

/** Lite shows only brush, eraser, undo/redo and layers; Pro shows every tool. */
enum class UiMode(val label: String) { LITE("Lite"), PRO("Pro") }

enum class DockSide { LEFT, RIGHT }
