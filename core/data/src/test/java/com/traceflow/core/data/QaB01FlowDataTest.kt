package com.traceflow.core.data

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.coroutines.EmptyCoroutineContext

/** QA (tester) checks for B-01: flow settings migration and save/reload of layers drawn with flow. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaB01FlowDataTest {
    private val store =
        ProjectStore(
            File(ApplicationProvider.getApplicationContext<Context>().filesDir, "projects"),
            EmptyCoroutineContext,
        )

    @Test
    fun `settings written before B-01 (no brushFlows) load with full flow and keep everything else`() {
        val old = """{"theme":"LIGHT","stabilizer":5,"brushSizes":{"PENCIL":14.0},"sideButton":"UNDO"}"""
        val s = SettingsCodec.decode(old)
        for (k in BrushKind.entries) assertEquals("$k", 1f, s.flowFor(k), 0f)
        assertEquals(5, s.stabilizer)
        assertEquals(14f, s.sizeFor(BrushKind.PENCIL), 0f)
    }

    @Test
    fun `stored flows are clamped and unknown brushes dropped`() {
        val s = SettingsCodec.decode("""{"brushFlows":{"PEN":0.0,"PENCIL":3.5,"CHARCOAL":0.2,"MARKER":0.4}}""")
        assertEquals(AppSettings.MIN_FLOW, s.flowFor(BrushKind.PEN), 0f)
        assertEquals(1f, s.flowFor(BrushKind.PENCIL), 0f)
        assertEquals(0.4f, s.flowFor(BrushKind.MARKER), 0f)
        assertEquals(setOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER), s.brushFlows.keys)
    }

    @Test
    fun `every brush's flow round-trips through the settings file`() {
        var s = AppSettings()
        BrushKind.entries.forEachIndexed { i, k -> s = s.withBrushFlow(k, 0.1f + i * 0.15f) }
        assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
    }

    @Test
    fun `a layer drawn with low flow saves and reloads pixel for pixel, reference unchanged`() =
        runTest {
            val ed = Editor(160, 90, "Flow save")
            ed.addReferenceLayer(solid(32, 18, Color.RED))
            val brush =
                BrushSettings(
                    kind = BrushKind.PENCIL,
                    size = 14f,
                    color = Color.rgb(30, 140, 220),
                    opacity = 0.8f,
                    flow = 0.25f,
                    stabilizer = 0,
                )
            for (pass in 0 until 3) {
                ed.beginStroke(StrokePoint(10f, 45f, 0.6f), brush)
                for (x in 15..150 step 5) ed.addPoint(StrokePoint(x.toFloat(), 45f + pass * 3, 0.6f + pass * 0.1f))
                ed.endStroke(StrokePoint(150f, 45f, 0.8f))
            }
            val ink = ed.layers.last().bitmap
            assertTrue("partial alpha exists", pixels(ink).any { Color.alpha(it) in 1..200 })

            val file = store.newFile("Flow save")
            store.save(file, store.snapshot(ed))
            val loaded = store.load(file)
            assertEquals(ed.layers.map { it.props }, loaded.layers.map { it.props })
            ed.layers.zip(loaded.layers).forEach { (a, b) ->
                assertArrayEquals("pixels of ${a.props.name}", pixels(a.bitmap), pixels(b.bitmap))
            }
            val flat = loaded.flatten(background = null)
            assertEquals("reference excluded from export", 0, Color.alpha(flat.getPixel(2, 2)))
        }
}
