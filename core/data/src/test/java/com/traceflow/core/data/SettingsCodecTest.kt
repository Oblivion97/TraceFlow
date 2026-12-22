package com.traceflow.core.data

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushMemory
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
                brushPreset = "eraser-soft",
                lastDrawingPreset = "pencil-2b",
                presetMemory =
                    mapOf(
                        "pencil-2b" to BrushMemory(14f, 0.7f, 0.5f),
                        "classic-pen" to BrushMemory(33f, 0.4f, 1f),
                    ),
            )
        assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
    }

    @Test
    fun `B-04 settings written before brush presets load with the Classic pen and keep the old brush sizes`() {
        val s = SettingsCodec.decode("""{"brushSizes":{"PEN":33.0},"brushFlows":{"PENCIL":0.3}}""")
        assertEquals("classic-pen", s.brushPreset)
        assertEquals(emptyMap<String, BrushMemory>(), s.presetMemory)
        assertEquals(33f, s.sizeFor(BrushKind.PEN), 0f)
        assertEquals(0.3f, s.flowFor(BrushKind.PENCIL), 1e-6f)
    }

    @Test
    fun `B-04 brush memory with missing or wild values is dropped or clamped, unknown brushes kept`() {
        val s =
            SettingsCodec.decode(
                """{"brushPreset":"chalk","presetMemory":{"chalk":{"size":9000,"opacity":-1,"flow":0.5},""" +
                    """"pencil-2b":{"size":10},"future":{"size":1,"opacity":1,"flow":1}}}""",
            )
        assertEquals("chalk", s.brushPreset)
        assertEquals(BrushMemory(160f, 0.01f, 0.5f), s.presetMemory["chalk"])
        assertEquals(null, s.presetMemory["pencil-2b"])
        assertEquals(BrushMemory(1f, 1f, 1f), s.presetMemory["future"])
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
