package com.traceflow.feature.canvas

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** QA (tester) checks for B-01 Flow through the real view model: per-brush memory and persistence. */
@RunWith(RobolectricTestRunner::class)
class QaB01FlowViewModelTest {
    private lateinit var app: Application
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        SettingsStore.get(app).update { AppSettings() }
        vm = EditorViewModel(app)
        vm.newCanvas(256, 256)
        ShadowLooper.idleMainLooper()
    }

    private val brush get() = vm.state.value.brush
    private val stored get() = SettingsStore.get(app).current

    @Test
    fun `a fresh install draws at full flow`() {
        for (k in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.ERASER)) {
            vm.setBrushKind(k)
            assertEquals("$k", 1f, brush.flow, 0f)
        }
    }

    @Test
    fun `each brush comes back at its own flow`() {
        vm.setBrushKind(BrushKind.PENCIL)
        vm.setBrushFlow(0.3f)
        vm.setBrushKind(BrushKind.PEN)
        assertEquals(1f, brush.flow, 0f)
        vm.setBrushFlow(0.6f)
        vm.setBrushKind(BrushKind.PENCIL)
        assertEquals(0.3f, brush.flow, 1e-6f)
        vm.setBrushKind(BrushKind.PEN)
        assertEquals(0.6f, brush.flow, 1e-6f)
        assertEquals(0.3f, stored.flowFor(BrushKind.PENCIL), 1e-6f)
    }

    @Test
    fun `flow slider is clamped to 5 to 100 percent`() {
        vm.setBrushFlow(0f)
        assertEquals(AppSettings.MIN_FLOW, brush.flow, 0f)
        vm.setBrushFlow(3f)
        assertEquals(1f, brush.flow, 0f)
    }

    @Test
    fun `eraser keeps its own flow and picking a colour returns the brush at the brush's flow`() {
        vm.setBrushKind(BrushKind.PENCIL)
        vm.setBrushFlow(0.25f)
        vm.toggleEraser()
        assertEquals(1f, brush.flow, 0f)
        vm.setBrushFlow(0.5f)
        vm.setColor(Color.RED)
        assertEquals(BrushKind.PENCIL, brush.kind)
        assertEquals(0.25f, brush.flow, 1e-6f)
        vm.toggleEraser()
        assertEquals(0.5f, brush.flow, 1e-6f)
    }

    @Test
    fun `flow set without switching brushes survives closing the drawing`() {
        vm.setBrushKind(BrushKind.MARKER)
        vm.setBrushFlow(0.4f)
        vm.close()
        ShadowLooper.idleMainLooper()
        assertEquals(0.4f, stored.flowFor(BrushKind.MARKER), 1e-6f)
        val again = EditorViewModel(app)
        again.newCanvas(128, 128)
        ShadowLooper.idleMainLooper()
        again.setBrushKind(BrushKind.MARKER)
        assertEquals(0.4f, again.state.value.brush.flow, 1e-6f)
    }

    @Test
    fun `changing stabilizer in settings does not reset the brush's flow`() {
        vm.setBrushKind(BrushKind.PENCIL)
        vm.setBrushFlow(0.2f)
        vm.setStabilizer(6)
        ShadowLooper.idleMainLooper()
        assertEquals(0.2f, brush.flow, 1e-6f)
    }
}
