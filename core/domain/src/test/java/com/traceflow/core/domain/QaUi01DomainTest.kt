package com.traceflow.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA (tester) edge cases for UI-01 pure rules. See docs/qa/UI-01.md. */
class QaUi01DomainTest {
    // ------------------------------------------------------------ hex field

    @Test
    fun `hex field accepts spaces, lower case and the short form`() {
        assertEquals(0xFF112233.toInt(), ColorWheelMath.parseHex("  #112233 "))
        assertEquals(0xFFAABBCC.toInt(), ColorWheelMath.parseHex("abc"))
        assertEquals(0xFF000000.toInt(), ColorWheelMath.parseHex("#000"))
        assertEquals(0xFFFFFFFF.toInt(), ColorWheelMath.parseHex("#FFFFFF"))
    }

    @Test
    fun `hex field rejects signed numbers`() {
        // HexField keeps up to 7 characters, so "#-12345" and "#+12345" can be typed.
        // toLongOrNull(16) accepts a leading sign, turning them into colours.
        assertNull("'+12345' is not a colour", ColorWheelMath.parseHex("+12345"))
        assertNull("'-12345' is not a colour", ColorWheelMath.parseHex("#-12345"))
    }

    @Test
    fun `hex field rejects wrong lengths and junk`() {
        assertNull(ColorWheelMath.parseHex("#1234"))
        assertNull(ColorWheelMath.parseHex("#1234567"))
        assertNull(ColorWheelMath.parseHex("#"))
        assertNull(ColorWheelMath.parseHex("#12 456"))
    }

    // ------------------------------------------------------------ wheel

    @Test
    fun `wheel hue at the exact centre is a number, not NaN`() {
        val h = ColorWheelMath.hueAt(0f, 0f)
        assertFalse(h.isNaN())
        assertTrue(h in 0f..360f)
    }

    @Test
    fun `wheel hue never returns 360 or a negative angle`() {
        for (deg in 0 until 3600) {
            val a = Math.toRadians(deg / 10.0)
            val h = ColorWheelMath.hueAt(kotlin.math.cos(a).toFloat() * 100f, kotlin.math.sin(a).toFloat() * 100f)
            assertTrue("hue $h at $deg", h >= 0f && h < 360f)
        }
    }

    @Test
    fun `ring edges are inclusive`() {
        assertTrue(ColorWheelMath.onRing(80f, 0f, 80f, 100f))
        assertTrue(ColorWheelMath.onRing(0f, -100f, 80f, 100f))
    }

    // ------------------------------------------------------------ search

    @Test
    fun `search handles tabs, accents and punctuation`() {
        assertTrue(TextSearch.matches("Café sketch", "CAFÉ"))
        assertTrue(TextSearch.matches("Trace 2", "trace\t2"))
        assertTrue(TextSearch.matches("Portrait (final)", "(final"))
        assertFalse(TextSearch.matches("", "a"))
        assertTrue(TextSearch.matches("", ""))
    }

    // ------------------------------------------------------------ export / trace rules

    @Test
    fun `export formats are exactly PNG and JPG with matching extensions`() {
        assertEquals(listOf(ExportFormat.PNG, ExportFormat.JPEG), ExportFormat.entries.toList())
        assertEquals("jpg", ExportFormat.JPEG.extension)
        assertEquals("image/png", ExportFormat.PNG.mime)
        assertTrue(ExportFormat.JPEG_QUALITY in 80..100)
    }

    @Test
    fun `trace defaults keep the reference rule (35 percent, colour)`() {
        val o = TraceOptions()
        assertEquals(0.35f, o.opacity, 0f)
        assertEquals(TraceOptions.DEFAULT_OPACITY, o.opacity, 0f)
        assertFalse(o.grayscale)
    }

    // ------------------------------------------------------------ quick tools

    @Test
    fun `quick tools brush scale matches the puck's size scale`() {
        assertEquals(PuckMath.MIN_SIZE, BrushSizeScale.MIN, 0f)
        assertEquals(PuckMath.MAX_SIZE, BrushSizeScale.MAX, 0f)
        for (s in listOf(1f, 2f, 9f, 50f, 222f, 400f)) {
            assertEquals(PuckMath.sizeToFraction(s), BrushSizeScale.toSlider(s), 1e-5f)
        }
    }

    @Test
    fun `quick tools size slider clamps out-of-range input`() {
        assertEquals(0f, BrushSizeScale.toSlider(0f), 0f)
        assertEquals(0f, BrushSizeScale.toSlider(-5f), 0f)
        assertEquals(1f, BrushSizeScale.toSlider(9999f), 0f)
        assertEquals(1f, BrushSizeScale.fromSlider(-1f), 0f)
        assertEquals(400f, BrushSizeScale.fromSlider(2f), 0f)
    }

    @Test
    fun `hover button needs a fresh click each time`() {
        // Rule changed after this report: quick tools open on a click in the air (press, then release
        // while hovering, no touch between). A press alone, however long it's held, never opens them.
        var opens = 0
        repeat(20) {
            if (QuickTools.opensOnHoverClick(
                    true,
                    hovering = true,
                    pressedInAir = false,
                    touchedSincePress = false,
                )
            ) {
                opens++
            }
        }
        if (QuickTools.opensOnHoverClick(true, hovering = true, pressedInAir = true, touchedSincePress = false)) opens++
        assertEquals(1, opens)
    }

    @Test
    fun `long press boundary values`() {
        assertTrue(QuickTools.opensOnLongPress(true, false, 1, QuickTools.LONG_PRESS_MS, 20f, 20f))
        assertFalse(QuickTools.opensOnLongPress(true, false, 1, QuickTools.LONG_PRESS_MS - 1, 0f, 20f))
        assertFalse(QuickTools.opensOnLongPress(false, false, 1, 10_000, 0f, 20f))
        assertFalse(QuickTools.opensOnLongPress(true, false, 0, 10_000, 0f, 20f))
        assertEquals(5f, QuickTools.moved(3f, 4f), 0f)
    }

    // ------------------------------------------------------------ morph

    @Test
    fun `morph stays the button when the closing spring undershoots below zero`() {
        val button = floatArrayOf(250f, 10f, 296f, 56f)
        assertTrue(MorphMath.morphRect(button, 300f, 500f, -0.08f).contentEquals(button))
        assertEquals(0f, MorphMath.bodyAlpha(-0.08f), 0f)
        assertEquals(0f, MorphMath.contentAlpha(-0.08f), 0f)
        assertEquals(1f, MorphMath.swell(-0.08f), 0f)
        assertEquals(0f, MorphMath.heightProgress(-0.08f), 0f)
    }

    @Test
    fun `a panel bigger than the screen is centred, never pushed off the top-left`() {
        val p = MorphMath.place(0f, 0f, 40f, 40f, 2000f, 3000f, true, false, 1080f, 2340f)
        assertEquals(0f, p.x, 0f)
        assertEquals(0f, p.y, 0f)
        val q = MorphMath.place(0f, 0f, 40f, 40f, 1075f, 400f, true, false, 1080f, 2340f)
        assertTrue(q.x >= 0f && q.x + 1075f <= 1080f)
    }

    @Test
    fun `a panel grown from a bottom-left touch point opens upward and stays on screen`() {
        // Quick tools: a one-pixel anchor near the bottom-left corner.
        val p = MorphMath.place(30f, 2300f, 31f, 2301f, 600f, 500f, fromTop = false, fromEnd = false, 1080f, 2340f)
        assertTrue(p.y + 500f <= 2340f - 8f)
        assertTrue(p.x >= 8f)
    }

    @Test
    fun `content alpha only rises while opening`() {
        var last = -1f
        var p = 0f
        while (p <= 1.2f) {
            val a = MorphMath.contentAlpha(p)
            assertTrue(a >= last)
            last = a
            p += 0.01f
        }
    }

    // ------------------------------------------------------------ glass light (battery)

    @Test
    fun `a phone lying still does not move the light`() {
        // The light is read by every glass panel's draw; each new value redraws them all. Sensor
        // noise on a still phone (~0.0005 rad) must not produce a new light position every event,
        // otherwise the glass redraws at sensor rate (~50 Hz) forever while idle.
        val still = GlassMath.lightFromTilt(pitch = 0.1f, roll = 0.05f)
        val jitter = GlassMath.lightFromTilt(pitch = 0.1005f, roll = 0.0495f)
        val next = GlassMath.smooth(still, jitter)
        assertEquals("tiny jitter should be ignored (dead band)", still, next)
    }

    @Test
    fun `light stays on screen at extreme tilt`() {
        for (pitch in listOf(-3.2f, -1f, 0f, 1f, 3.2f)) {
            for (roll in listOf(-3.2f, -1f, 0f, 1f, 3.2f)) {
                val l = GlassMath.lightFromTilt(pitch, roll)
                assertTrue(l.x in 0f..1f && l.y in 0f..1f)
            }
        }
    }

    @Test
    fun `lens on a tiny control never has a negative band`() {
        val l = GlassMath.lens(0f, 0f, 3f)
        assertTrue(l.band >= 0f && l.strength >= 0f)
        val big = GlassMath.lens(4000f, 4000f, 3.5f)
        assertEquals(16f * 3.5f, big.band, 1e-3f)
        assertTrue(big.strength <= 18f * 3.5f)
    }

    // ------------------------------------------------------------ retest 2026-12-17

    @Test
    fun `retest - the light still follows a slow, steady tilt (dead band never sticks)`() {
        var light = Pt(0.5f, 0.35f)
        var target = light
        // Tilt slowly: each sensor event moves the target less than the dead band.
        repeat(400) {
            target = Pt((target.x + 0.001f).coerceAtMost(0.9f), target.y)
            light = GlassMath.smooth(light, target)
        }
        assertEquals(0.9f, target.x, 1e-4f)
        assertEquals("light lags but keeps up", 0.9f, light.x, 0.03f)
    }

    @Test
    fun `retest - hex field rejects non-ASCII digits`() {
        assertNull(ColorWheelMath.parseHex("\u0661\u0662\u0663\u0664\u0665\u0666"))
        assertNull(ColorWheelMath.parseHex("#\uFF21\uFF22\uFF23"))
        assertEquals(0xFF0A0B0C.toInt(), ColorWheelMath.parseHex("#0a0B0c"))
    }

    @Test
    fun `retest - long press is allowed only after the pen has been away over a second`() {
        assertFalse(QuickTools.longPressAllowed(penHovering = false, msSincePen = QuickTools.PEN_NEAR_MS))
        assertTrue(QuickTools.longPressAllowed(penHovering = false, msSincePen = QuickTools.PEN_NEAR_MS + 1))
        assertFalse(QuickTools.longPressAllowed(penHovering = true, msSincePen = null))
    }

    @Test
    fun `retest - a click in the air after a touch never counts`() {
        fun click(
            hovering: Boolean,
            touched: Boolean,
        ) = QuickTools.opensOnHoverClick(true, hovering, pressedInAir = true, touchedSincePress = touched)
        assertFalse(click(hovering = true, touched = true))
        assertFalse(click(hovering = false, touched = false))
    }
}
