package com.traceflow.core.data

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.DynamicsCurve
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

/** B-02: strokes drawn with dynamics save and reload pixel for pixel; the reference stays out of export. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DynamicsDataTest {
    private val store =
        ProjectStore(
            File(ApplicationProvider.getApplicationContext<Context>().filesDir, "projects"),
            EmptyCoroutineContext,
        )

    @Test
    fun `a layer drawn with pressure, speed, taper and tilt reloads pixel for pixel`() =
        runTest {
            val ed = Editor(160, 90, "Dynamics save")
            ed.addReferenceLayer(solid(32, 18, Color.RED))
            val pencil = BrushSettings(kind = BrushKind.PENCIL, size = 14f, color = Color.BLUE, stabilizer = 2)
            val brushPen =
                BrushSettings(
                    kind = BrushKind.PEN,
                    size = 10f,
                    color = Color.BLACK,
                    flow = 0.4f,
                    stabilizer = 0,
                    dynamics =
                        BrushDynamics(
                            size = DynamicsCurve.ramp(0.2f),
                            speedThinning = 0.5f,
                            taperIn = 2f,
                            taperOut = 2f,
                        ),
                )
            var t = 0L
            for ((i, b) in listOf(pencil, brushPen).withIndex()) {
                val y = 30f + i * 30f
                ed.beginStroke(StrokePoint(10f, y, 0.3f, tilt = 1.3f, time = t, azimuth = 0.4f), b)
                for (x in 14..150 step 4) {
                    t += if (x < 80) 5L else 1L
                    ed.addPoint(StrokePoint(x.toFloat(), y + (x % 5), 0.2f + (x % 9) / 10f, 1.3f, t, 0.4f))
                }
                ed.endStroke(StrokePoint(150f, y, 0.4f, 1.3f, t, 0.4f))
            }
            val ink = ed.layers.last().bitmap
            assertTrue("partial alpha exists", pixels(ink).any { Color.alpha(it) in 1..200 })

            val file = store.newFile("Dynamics save")
            store.save(file, store.snapshot(ed))
            val loaded = store.load(file)
            assertEquals(ed.layers.map { it.props }, loaded.layers.map { it.props })
            ed.layers.zip(loaded.layers).forEach { (a, b) ->
                assertArrayEquals("pixels of ${a.props.name}", pixels(a.bitmap), pixels(b.bitmap))
            }
            assertEquals(
                "reference excluded from export",
                0,
                Color.alpha(loaded.flatten(background = null).getPixel(2, 2)),
            )
        }
}
