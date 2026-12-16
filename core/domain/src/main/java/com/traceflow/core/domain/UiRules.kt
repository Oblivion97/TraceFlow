package com.traceflow.core.domain

import kotlin.math.atan2
import kotlin.math.hypot

/** Gallery search: every word of the query must appear in the name, ignoring case. */
object TextSearch {
    fun matches(
        name: String,
        query: String,
    ): Boolean {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val n = name.lowercase()
        return words.all { it in n }
    }
}

/** Image formats the export sheet offers. JPEG has no transparency, so it always gets a background. */
enum class ExportFormat(val label: String, val extension: String, val mime: String) {
    PNG("PNG", "png", "image/png"),
    JPEG("JPG", "jpg", "image/jpeg"),
    ;

    /** Whether the exported image keeps a transparent background. */
    fun transparent(requested: Boolean): Boolean = this == PNG && requested

    companion object {
        const val JPEG_QUALITY = 95
    }
}

/** How a photo becomes a reference when tracing starts. Defaults follow the reference-layer rule (35 %). */
data class TraceOptions(
    val opacity: Float = DEFAULT_OPACITY,
    val grayscale: Boolean = false,
) {
    companion object {
        const val DEFAULT_OPACITY = 0.35f
    }
}

/** Geometry of the colour wheel: a hue ring around a saturation/brightness square. */
object ColorWheelMath {
    /** Hue (0..360°) at point ([x], [y]) relative to the wheel centre; 0° is to the right, clockwise. */
    fun hueAt(
        x: Float,
        y: Float,
    ): Float {
        val deg = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()
        return (deg + 360f) % 360f
    }

    /** True when the point lies on the ring between [inner] and [outer] radius. */
    fun onRing(
        x: Float,
        y: Float,
        inner: Float,
        outer: Float,
    ): Boolean = hypot(x, y) in inner..outer

    /** Parses "#RRGGBB", "RRGGBB" or "#RGB"; null if it isn't a colour. Returns opaque ARGB. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        val full =
            when (t.length) {
                3 -> t.map { "$it$it" }.joinToString("")
                6 -> t
                else -> return null
            }
        // Only hex digits: toLongOrNull would also accept a leading "+" or "-".
        if (!full.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
        val v = full.toLong(16)
        return (0xFF000000 or v).toInt()
    }
}
