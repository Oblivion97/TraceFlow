package com.traceflow.feature.canvas

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushMemory
import com.traceflow.core.domain.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** B-04: picking brushes from the list, what each remembers, and the tool rail alongside. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresetViewModelTest {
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

    private val state get() = vm.state.value
    private val brush get() = state.brush
    private val stored get() = SettingsStore.get(app).current

    @Test
    fun `a fresh start draws with the Classic pen, exactly as before`() {
        assertEquals("classic-pen", state.preset)
        assertEquals(BrushKind.PEN, brush.kind)
        assertEquals(12f, brush.size, 0f)
        assertNull(brush.tip)
        assertNull(brush.dynamics)
        assertEquals(BrushKind.PEN, state.railKind)
    }

    @Test
    fun `picking a brush from the list draws with it, and the rail shows no Classic brush selected`() {
        vm.selectPreset("brush-pen")
        val p = BrushPresets.orDefault("brush-pen")
        assertEquals("brush-pen", state.preset)
        assertEquals(p.settings.dynamics, brush.dynamics)
        assertEquals(p.settings.size, brush.size, 0f)
        assertEquals(Tool.DRAW, state.tool)
        assertNull(state.railKind)
        assertEquals("brush-pen", stored.brushPreset)
        // The Classic brushes stay one tap away on the rail.
        vm.setBrushKind(BrushKind.PENCIL)
        assertEquals("classic-pencil", state.preset)
        assertEquals(BrushKind.PENCIL, state.railKind)
        assertNull(brush.tip)
        vm.selectPreset("not-a-brush")
        assertEquals("classic-pencil", state.preset)
    }

    @Test
    fun `each brush comes back at its own size, opacity and flow`() {
        vm.selectPreset("pencil-2b")
        vm.setBrushSize(22f)
        vm.setBrushOpacity(0.5f)
        vm.setBrushFlow(0.3f)
        vm.selectPreset("chalk")
        assertEquals(BrushPresets.orDefault("chalk").defaults, BrushMemory(brush.size, brush.opacity, brush.flow))
        vm.setBrushOpacity(0.7f)
        vm.selectPreset("pencil-2b")
        assertEquals(BrushMemory(22f, 0.5f, 0.3f), BrushMemory(brush.size, brush.opacity, brush.flow))
        vm.selectPreset("chalk")
        assertEquals(0.7f, brush.opacity, 1e-6f)
        // Classic brushes keep their opacity too, now.
        vm.setBrushKind(BrushKind.MARKER)
        vm.setBrushOpacity(0.4f)
        vm.setBrushKind(BrushKind.PEN)
        assertEquals(1f, brush.opacity, 0f)
        vm.setBrushKind(BrushKind.MARKER)
        assertEquals(0.4f, brush.opacity, 1e-6f)
    }

    @Test
    fun `size stays inside the brush's range`() {
        vm.selectPreset("techpen-03")
        vm.setBrushSize(300f)
        assertEquals(30f, brush.size, 0f)
        vm.setBrushKind(BrushKind.PEN)
        vm.setBrushSize(300f)
        assertEquals(300f, brush.size, 0f)
    }

    @Test
    fun `the brush in use and its settings survive closing and reopening the app`() {
        vm.selectPreset("marker-chisel")
        vm.setBrushSize(40f)
        vm.setBrushOpacity(0.6f)
        vm.setBrushFlow(0.45f)
        vm.close()
        ShadowLooper.idleMainLooper()
        // A new process: the settings come back from disk.
        val reread = com.traceflow.core.data.SettingsCodec.decode(com.traceflow.core.data.SettingsCodec.encode(stored))
        SettingsStore.get(app).update { reread }
        val again = EditorViewModel(app)
        again.newCanvas(128, 128)
        ShadowLooper.idleMainLooper()
        assertEquals("marker-chisel", again.state.value.preset)
        val b = again.state.value.brush
        assertEquals(BrushMemory(40f, 0.6f, 0.45f), BrushMemory(b.size, b.opacity, b.flow))
        assertEquals(BrushPresets.orDefault("marker-chisel").settings.tip, b.tip)
    }

    /** Closes the drawing, reloads the settings as a new process would, and opens a new view model. */
    private fun restart(): EditorViewModel {
        vm.close()
        ShadowLooper.idleMainLooper()
        val reread = com.traceflow.core.data.SettingsCodec.decode(com.traceflow.core.data.SettingsCodec.encode(stored))
        SettingsStore.get(app).update { reread }
        return EditorViewModel(app).also {
            it.newCanvas(128, 128)
            ShadowLooper.idleMainLooper()
        }
    }

    @Test
    fun `QA O6 - after a restart with an eraser selected, erasing returns to the drawing brush used before`() {
        vm.selectPreset("pencil-6b")
        vm.selectPreset("eraser-soft")
        var again = restart()
        assertEquals("eraser-soft", again.state.value.preset)
        again.toggleEraser()
        assertEquals("pencil-6b", again.state.value.preset)
        // Lite's brush button, and picking a colour, likewise.
        again.toggleEraser()
        vm = again
        again = restart()
        again.selectLastBrush()
        assertEquals("pencil-6b", again.state.value.preset)
        again.toggleEraser()
        vm = again
        again = restart()
        again.setColor(Color.RED)
        assertEquals("pencil-6b", again.state.value.preset)
    }

    @Test
    fun `QA O7 - the blue sketch pencil comes back blue after a restart`() {
        vm.selectPreset("pencil-blue")
        val again = restart()
        assertEquals("pencil-blue", again.state.value.preset)
        assertEquals(BrushPresets.orDefault("pencil-blue").color, again.state.value.brush.color)
    }

    @Test
    fun `erasing and coming back returns to the brush that was in use, as it was`() {
        vm.selectPreset("charcoal-vine")
        vm.setBrushSize(50f)
        vm.toggleEraser()
        assertEquals(BrushPresets.HARD_ERASER_ID, state.preset)
        assertEquals(BrushKind.ERASER, state.railKind)
        vm.toggleEraser()
        assertEquals("charcoal-vine", state.preset)
        assertEquals(50f, brush.size, 0f)
        // A soft eraser picked from the list becomes the rail's eraser.
        vm.selectPreset("eraser-soft")
        assertEquals(BrushKind.ERASER, state.railKind)
        vm.setColor(Color.RED)
        assertEquals("charcoal-vine", state.preset)
        assertEquals(Color.RED, brush.color)
        vm.setBrushKind(BrushKind.ERASER)
        assertEquals("eraser-soft", state.preset)
    }

    @Test
    fun `Lite's brush button goes back to the last drawing brush`() {
        vm.selectPreset("g-pen")
        vm.setBrushKind(BrushKind.ERASER)
        vm.selectLastBrush()
        assertEquals("g-pen", state.preset)
        assertEquals("g-pen", state.lastPreset)
    }

    @Test
    fun `the blue sketch pencil picks up its blue, which leaves the previous colour a tap away`() {
        vm.setColor(Color.RED)
        vm.selectPreset("pencil-blue")
        val blue = requireNotNull(BrushPresets.orDefault("pencil-blue").color)
        assertEquals(blue, brush.color)
        assertEquals(listOf(blue, Color.RED), state.recentColors.take(2))
        // Changing colour on it, erasing and coming back keeps the colour chosen.
        vm.setColor(Color.GREEN)
        vm.toggleEraser()
        vm.toggleEraser()
        assertEquals(Color.GREEN, brush.color)
        // Other brushes keep the colour in use.
        vm.selectPreset("fineliner")
        assertEquals(Color.GREEN, brush.color)
    }

    @Test
    fun `the brush list's previews are made once, for every brush`() {
        vm.loadBrushPreviews()
        // Made on a background dispatcher; wait for it.
        val deadline = System.currentTimeMillis() + 60_000
        while (state.brushPreviews.isEmpty() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        assertEquals(BrushPresets.all.map { it.id }.toSet(), state.brushPreviews.keys)
        val first = state.brushPreviews
        vm.loadBrushPreviews()
        ShadowLooper.idleMainLooper()
        assertTrue(first === state.brushPreviews)
    }
}
