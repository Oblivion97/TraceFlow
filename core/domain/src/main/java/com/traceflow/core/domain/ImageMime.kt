package com.traceflow.core.domain

/** Which dropped or pasted content can become a reference layer. */
object ImageMime {
    /** Vector and animated-only formats Android's ImageDecoder can't turn into a still bitmap. */
    private val unsupported = setOf("image/svg+xml", "image/vnd.adobe.photoshop", "image/x-icon")

    fun isSupported(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase() ?: return false
        return m.startsWith("image/") && m != "image/*" && m !in unsupported
    }

    /** Message shown when nothing in a drop or paste was a usable image. */
    const val UNSUPPORTED_MESSAGE = "Only pictures (PNG, JPEG, WebP, HEIC…) can be added as references"
}
