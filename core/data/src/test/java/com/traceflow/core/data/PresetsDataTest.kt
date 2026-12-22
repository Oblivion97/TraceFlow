package com.traceflow.core.data

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.model.PressureCurveKind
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

/** B-04: a drawing made with every brush in the sets saves and reloads pixel for pixel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresetsDataTest {
    private val store =
        ProjectStore(
            File(ApplicationProvider.getApplicationContext<Context>().filesDir, "projects"),
            EmptyCoroutineContext,
        )

    @Test
    fun `strokes from every brush reload pixel for pixel, with the reference still out of the export`() =
        runTest {
            val ed = Editor(300, 240, "Presets save")
            ed.addReferenceLayer(solid(60, 48, Color.RED))
            for ((i, p) in BrushPresets.all.withIndex()) {
                val b = p.brush(p.defaults, Color.rgb(5 * i, 60, 220 - 4 * i), 2, PressureCurveKind.LINEAR)
                val y = 6f + (i % 30) * 5f
                ed.beginStroke(StrokePoint(10f, y, 0.4f, tilt = 0.4f, time = 0L, azimuth = 0.5f), b)
                for (x in 14..290 step 4) {
                    ed.addPoint(StrokePoint(x.toFloat(), y + (x % 5), 0.3f + (x % 7) / 10f, 0.4f, x.toLong(), 0.5f))
                }
                ed.endStroke(StrokePoint(290f, y, 0.4f))
            }
            val ink = ed.layers.last().bitmap
            assertTrue("partial alpha exists", pixels(ink).any { Color.alpha(it) in 1..200 })

            val file = store.newFile("Presets save")
            store.save(file, store.snapshot(ed))
            val loaded = store.load(file)
            assertEquals(ed.layers.map { it.props }, loaded.layers.map { it.props })
            ed.layers.zip(loaded.layers).forEach { (a, b) ->
                assertArrayEquals("pixels of ${a.props.name}", pixels(a.bitmap), pixels(b.bitmap))
            }
            // The strokes stay above y = 200; below, only the (full-canvas) reference could show.
            assertEquals(
                "reference excluded from export",
                0,
                Color.alpha(loaded.flatten(background = null).getPixel(295, 235)),
            )
        }
}
