package com.traceflow.core.data

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.SideButtonAction
import com.traceflow.core.domain.model.ThemeMode
import com.traceflow.core.domain.model.UiMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCodecTest {
    @Test
    fun `every setting round-trips`() {
        val s =
            AppSettings(
                theme = ThemeMode.LIGHT,
                fingerDrawing = true,
                autosaveSeconds = 30,
                defaultCanvasWidth = 1600,
                defaultCanvasHeight = 2400,
                stabilizer = 7,
                pressureCurve = PressureCurveKind.FIRM,
                brushSizes = AppSettings.DEFAULT_BRUSH_SIZES + (BrushKind.PEN to 33f),
                brushFlows = mapOf(BrushKind.PENCIL to 0.3f),
                sideButton = SideButtonAction.UNDO,
                hoverPreview = false,
                quickTools = false,
                palmRejection = PalmRejection.STRICT,
                uiMode = UiMode.LITE,
                railSide = DockSide.RIGHT,
                railOffset = 0.3f,
                stripSide = DockSide.LEFT,
                stripOffset = 0.7f,
                holdToSnap = false,
                lowLatencyInk = false,
                drawingSound = false,
            )
        assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
    }

    @Test
    fun `missing or broken settings fall back to defaults`() {
        assertEquals(AppSettings(), SettingsCodec.decode(null))
        assertEquals(AppSettings(), SettingsCodec.decode("not json"))
        assertEquals(AppSettings(), SettingsCodec.decode("{}"))
    }

    @Test
    fun `unknown enum names and extra keys are ignored`() {
        val s = SettingsCodec.decode("""{"theme":"NEON","sideButton":"LASER","uiMode":"LITE","future":1}""")
        assertEquals(ThemeMode.DARK, s.theme)
        assertEquals(SideButtonAction.ERASER, s.sideButton)
        assertEquals(UiMode.LITE, s.uiMode)
    }

    @Test
    fun `out of range values are clamped`() {
        val s =
            SettingsCodec.decode(
                """{"stabilizer":99,"autosaveSeconds":7,"railOffset":4.0,"stripOffset":-2.0,""" +
                    """"brushSizes":{"PEN":9000}}""",
            )
        assertEquals(10, s.stabilizer)
        assertEquals(10, s.autosaveSeconds)
        assertEquals(1f, s.railOffset, 0f)
        assertEquals(0f, s.stripOffset, 0f)
        assertEquals(400f, s.sizeFor(BrushKind.PEN), 0f)
        assertEquals(AppSettings.DEFAULT_BRUSH_SIZES.getValue(BrushKind.MARKER), s.sizeFor(BrushKind.MARKER), 0f)
    }
}
