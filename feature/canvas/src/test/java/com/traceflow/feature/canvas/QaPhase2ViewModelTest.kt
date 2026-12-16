package com.traceflow.feature.canvas

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.Tool
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** QA (tester) checks for P2-02 brush memory and P2-08 live settings through the real view model. */
@RunWith(RobolectricTestRunner::class)
class QaPhase2ViewModelTest {
    private lateinit var app: Application
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        // The store is a process-wide singleton; start every test from defaults.
        SettingsStore.get(app).update { AppSettings() }
        vm = EditorViewModel(app)
        vm.newCanvas(256, 256)
        ShadowLooper.idleMainLooper()
    }

    private val brush get() = vm.state.value.brush

    @Test
    fun `P2-02 each brush comes back at its own size`() {
        vm.setBrushKind(BrushKind.PEN)
        vm.setBrushSize(20f)
        vm.setBrushKind(BrushKind.MARKER)
        vm.setBrushSize(90f)
        vm.setBrushKind(BrushKind.PEN)
        assertEquals(20f, brush.size, 0f)
        vm.setBrushKind(BrushKind.MARKER)
        assertEquals(90f, brush.size, 0f)
    }

    @Test
    fun `P2-02 picking a colour while erasing returns to the brush at the brush's own size`() {
        vm.setBrushKind(BrushKind.PEN)
        vm.setBrushSize(10f)
        vm.toggleEraser()
        assertEquals(BrushKind.ERASER, brush.kind)
        vm.setBrushSize(150f)
        // Tap a swatch / drag the colour puck / sample with the eyedropper: all call setColor.
        vm.setColor(Color.RED)
        assertEquals(BrushKind.PEN, brush.kind)
        assertEquals("pen came back at the eraser's size", 10f, brush.size, 0f)
        // And the eraser's size is remembered, the pen's is not overwritten.
        vm.setBrushKind(BrushKind.ERASER)
        assertEquals(150f, brush.size, 0f)
        vm.setBrushKind(BrushKind.PEN)
        assertEquals(10f, brush.size, 0f)
    }

    @Test
    fun `P2-02 retest dragging the colour puck from the eraser keeps both sizes`() {
        vm.setBrushKind(BrushKind.MARKER)
        vm.setBrushSize(33f)
        vm.toggleEraser()
        vm.setBrushSize(120f)
        // A colour-puck drag: many live previews, then the final colour.
        repeat(5) { vm.setColor(Color.rgb(10 * it, 0, 0), remember = false) }
        vm.setColor(Color.BLUE)
        assertEquals(BrushKind.MARKER, brush.kind)
        assertEquals(33f, brush.size, 0f)
        vm.toggleEraser()
        assertEquals(120f, brush.size, 0f)
        vm.toggleEraser()
        assertEquals(BrushKind.MARKER, brush.kind)
        assertEquals(33f, brush.size, 0f)
    }

    @Test
    fun `P2-08 settings changed elsewhere reach the open drawing`() {
        SettingsStore.get(app).update { it.copy(stabilizer = 9, pressureCurve = PressureCurveKind.FIRM) }
        ShadowLooper.idleMainLooper()
        assertEquals(9, brush.stabilizer)
        assertEquals(PressureCurveKind.FIRM, brush.pressureCurve)
        vm.setStabilizer(99)
        ShadowLooper.idleMainLooper()
        assertEquals(10, brush.stabilizer)
    }

    @Test
    fun `P2-06 switching to Lite with the fill tool selected leaves a way back to drawing`() {
        vm.setTool(Tool.FILL)
        vm.toggleUiMode()
        ShadowLooper.idleMainLooper()
        // Lite's "Brush" button calls setBrushKind(lastBrush).
        vm.setBrushKind(vm.state.value.lastBrush)
        assertEquals(Tool.DRAW, vm.state.value.tool)
        vm.toggleUiMode()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `autosave still happens during long continuous drawing`() =
        runTest {
            var saves = 0
            val a = Autosaver(this, { 60_000 }) { saves++ }
            // A stroke every 20 s for 10 minutes, the "1 min" setting.
            repeat(30) {
                a.schedule()
                advanceTimeBy(20_000)
                runCurrent()
            }
            assertTrue("no autosave in 10 minutes of drawing", saves > 0)
        }
}
