package com.traceflow.core.domain.model

/** What a layer holds. More types (VECTOR, TEXT, GROUP) arrive in later phases. */
enum class LayerType { RASTER, REFERENCE }

/**
 * Everything about a layer except its pixels. Pure Kotlin so it can be unit-tested
 * and serialised without Android.
 */
data class LayerProps(
    val id: String,
    val name: String,
    val type: LayerType = LayerType.RASTER,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    /** Reference layers default to true so exported art comes out without the photo. */
    val excludeFromExport: Boolean = false,
    /** Show this layer in grayscale (useful for colour reference photos). */
    val grayscale: Boolean = false,
    /**
     * Where the original image sits, for layers that keep one (references). Null for plain raster
     * layers, whose transforms are baked into their pixels.
     */
    val transform: LayerTransform? = null,
)

enum class BrushKind(val label: String) {
    PEN("Pen"),
    PENCIL("Pencil"),
    MARKER("Marker"),
    AIRBRUSH("Airbrush"),
    ERASER("Eraser"),
}

data class BrushSettings(
    val kind: BrushKind = BrushKind.PEN,
    /** Diameter in canvas pixels at full pressure. */
    val size: Float = 12f,
    /** ARGB colour; alpha is ignored (use [opacity]). */
    val color: Int = 0xFF000000.toInt(),
    /** 0..1, applied to the whole stroke so overlaps don't darken. */
    val opacity: Float = 1f,
    /**
     * 0..1, how much ink one pass lays down (B-01). Below 1 the stroke is painted as stamps, so a light
     * pass stays light and going over it again builds the tone up; [opacity] still caps one stroke.
     */
    val flow: Float = 1f,
    /** 0 = raw input, 10 = heaviest smoothing. */
    val stabilizer: Int = 3,
    val pressureCurve: PressureCurveKind = PressureCurveKind.LINEAR,
)

/** One sampled input point in canvas coordinates. */
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val tilt: Float = 0f,
    val time: Long = 0L,
)

enum class Tool { DRAW, EYEDROPPER, FILL }
