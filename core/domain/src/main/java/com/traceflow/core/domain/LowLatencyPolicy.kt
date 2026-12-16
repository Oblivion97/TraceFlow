package com.traceflow.core.domain

/**
 * Whether a stroke may be drawn on the low-latency front-buffer overlay (P2-01).
 *
 * The overlay sits on top of everything and only knows the stroke itself, so it can only show
 * strokes whose final look doesn't depend on what lies above or below them.
 */
object LowLatencyPolicy {
    fun eligible(
        enabled: Boolean,
        overlayReady: Boolean,
        eraser: Boolean,
        /** No visible layer above the one being drawn on (it would cover the stroke). */
        topmostVisible: Boolean,
        grayscaleLayer: Boolean,
    ): Boolean = enabled && overlayReady && !eraser && topmostVisible && !grayscaleLayer
}
