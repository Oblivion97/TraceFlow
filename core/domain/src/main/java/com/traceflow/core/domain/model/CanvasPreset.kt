package com.traceflow.core.domain.model

data class CanvasPreset(val name: String, val width: Int, val height: Int) {
    val dimensions: String get() = "$width × $height"

    fun matches(
        w: Int,
        h: Int,
    ) = width == w && height == h
}

val CANVAS_PRESETS =
    listOf(
        CanvasPreset("Square", 2048, 2048),
        CanvasPreset("Portrait", 1600, 2400),
        CanvasPreset("Landscape", 2400, 1600),
        CanvasPreset("Phone screen", 1440, 3120),
        CanvasPreset("A4 at 200 dpi", 1654, 2339),
    )
