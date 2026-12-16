package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRulesTest {
    @Test
    fun `search matches every word, any case, any order`() {
        assertTrue(TextSearch.matches("Portrait study", ""))
        assertTrue(TextSearch.matches("Portrait study", "  "))
        assertTrue(TextSearch.matches("Portrait study", "PORT"))
        assertTrue(TextSearch.matches("Portrait study", "study portrait"))
        assertFalse(TextSearch.matches("Portrait study", "portrait cat"))
    }

    @Test
    fun `jpeg never exports transparent`() {
        assertTrue(ExportFormat.PNG.transparent(true))
        assertFalse(ExportFormat.PNG.transparent(false))
        assertFalse(ExportFormat.JPEG.transparent(true))
        assertEquals("image/jpeg", ExportFormat.JPEG.mime)
        assertEquals("png", ExportFormat.PNG.extension)
    }

    @Test
    fun `tracing starts at the reference layer's 35 percent`() {
        assertEquals(0.35f, TraceOptions().opacity, 0f)
        assertFalse(TraceOptions().grayscale)
    }

    @Test
    fun `wheel hue goes clockwise from the right`() {
        assertEquals(0f, ColorWheelMath.hueAt(10f, 0f), 1e-3f)
        assertEquals(90f, ColorWheelMath.hueAt(0f, 10f), 1e-3f) // screen y points down
        assertEquals(180f, ColorWheelMath.hueAt(-10f, 0f), 1e-3f)
        assertEquals(270f, ColorWheelMath.hueAt(0f, -10f), 1e-3f)
    }

    @Test
    fun `ring hit test`() {
        assertTrue(ColorWheelMath.onRing(0f, 90f, 80f, 100f))
        assertFalse(ColorWheelMath.onRing(0f, 50f, 80f, 100f))
        assertFalse(ColorWheelMath.onRing(0f, 120f, 80f, 100f))
    }

    @Test
    fun `hex parsing`() {
        assertEquals(0xFFE0532F.toInt(), ColorWheelMath.parseHex("#E0532F"))
        assertEquals(0xFFE0532F.toInt(), ColorWheelMath.parseHex("e0532f"))
        assertEquals(0xFFFFAA00.toInt(), ColorWheelMath.parseHex("#fa0"))
        assertNull(ColorWheelMath.parseHex("#12345"))
        assertNull(ColorWheelMath.parseHex("#GGGGGG"))
        assertNull(ColorWheelMath.parseHex(""))
    }
}
