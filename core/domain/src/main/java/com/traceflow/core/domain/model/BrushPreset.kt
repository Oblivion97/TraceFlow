package com.traceflow.core.domain.model

/** The groups the brush list is sorted into (B-04). B-06 adds Paint, Airbrush and more. */
enum class BrushGroup(val label: String) {
    SKETCH("Sketch"),
    INK("Ink"),
    MARKERS("Markers"),
    ERASE("Erase"),
    CLASSIC("Classic"),
}

/** What a brush remembers between uses (B-04): the size, opacity and flow it was last used with. */
data class BrushMemory(
    val size: Float,
    val opacity: Float,
    val flow: Float,
)

/**
 * A named brush (B-04): a [BrushSettings] combination of kind, tip, grain, jitter, dynamics (with taper),
 * flow and opacity, plus the size range it is designed for. The colour, stabilizer and pressure curve are the
 * user's, so they are not part of a preset (except [color], a colour the brush switches to when picked).
 */
data class BrushPreset(
    /** Stable id, stored in settings; never shown. */
    val id: String,
    /** The plain-English name the user sees. */
    val name: String,
    val group: BrushGroup,
    /** The brush at its default size, opacity and flow. */
    val settings: BrushSettings,
    val minSize: Float = MIN_SIZE,
    val maxSize: Float = MAX_SIZE,
    /** A colour the brush switches to when it is picked (the blue sketch pencil); null keeps the current one. */
    val color: Int? = null,
    /** One of today's brushes, kept exactly as they were (Classic Pen, Pencil, Marker, Airbrush, Hard eraser). */
    val classic: Boolean = false,
) {
    init {
        require(minSize in MIN_SIZE..maxSize && maxSize <= MAX_SIZE) { "$id: bad size range $minSize..$maxSize" }
        require(settings.size in minSize..maxSize) { "$id: default size ${settings.size} outside $minSize..$maxSize" }
    }

    val kind: BrushKind get() = settings.kind
    val isEraser: Boolean get() = settings.kind == BrushKind.ERASER

    /** The size, opacity and flow the brush starts with. */
    val defaults: BrushMemory get() = BrushMemory(settings.size, settings.opacity, settings.flow)

    /** [m] kept within this brush's size range and the app's opacity and flow limits; bad numbers fall back. */
    fun clamp(m: BrushMemory): BrushMemory =
        BrushMemory(
            size = if (m.size.isNaN()) settings.size else m.size.coerceIn(minSize, maxSize),
            opacity = if (m.opacity.isNaN()) settings.opacity else m.opacity.coerceIn(MIN_OPACITY, 1f),
            flow = if (m.flow.isNaN()) settings.flow else m.flow.coerceIn(AppSettings.MIN_FLOW, 1f),
        )

    /** The brush to draw with: this preset at [memory], in the user's [color], stabilizer and pressure curve. */
    fun brush(
        memory: BrushMemory,
        color: Int,
        stabilizer: Int,
        curve: PressureCurveKind,
    ): BrushSettings {
        val m = clamp(memory)
        return settings.copy(
            size = m.size,
            opacity = m.opacity,
            flow = m.flow,
            color = color,
            stabilizer = stabilizer,
            pressureCurve = curve,
        )
    }

    companion object {
        /** The app-wide size limits (the size slider's range). */
        const val MIN_SIZE = 0.5f
        const val MAX_SIZE = 400f
        const val MIN_OPACITY = 0.01f
    }
}
