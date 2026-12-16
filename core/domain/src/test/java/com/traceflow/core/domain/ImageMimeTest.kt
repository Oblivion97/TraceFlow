package com.traceflow.core.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageMimeTest {
    @Test
    fun `common photo formats are accepted`() {
        listOf("image/png", "image/jpeg", "image/webp", "image/heic", "image/heif", "image/gif", "IMAGE/PNG ")
            .forEach { assertTrue(it, ImageMime.isSupported(it)) }
    }

    @Test
    fun `non-images and undecodable images are refused`() {
        listOf(null, "", "text/plain", "application/pdf", "video/mp4", "image/svg+xml", "image/*")
            .forEach { assertFalse(it.toString(), ImageMime.isSupported(it)) }
    }
}
