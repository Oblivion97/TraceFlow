package com.traceflow.core.data

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PaperGrain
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

/** B-03: strokes drawn with tips, jitter and paper grain save and reload pixel for pixel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TipsAndGrainDataTest {
    private val store =
        ProjectStore(
            File(ApplicationProvider.getApplicationContext<Context>().filesDir, "projects"),
            EmptyCoroutineContext,
        )

    @Test
    fun `a layer drawn with every tip and paper grain reloads pixel for pixel`() =
        runTest {
            val ed = Editor(220, 160, "Tips save")
            ed.addReferenceLayer(solid(44, 32, Color.RED))
            for ((i, tip) in BrushTip.entries.withIndex()) {
                val b =
                    BrushSettings(
                        kind = BrushKind.PENCIL,
                        size = 16f,
                        color = Color.rgb(20 * i, 40, 200 - 20 * i),
                        flow = if (i % 2 == 0) 1f else 0.5f,
                        stabilizer = 2,
                        tip = tip,
                        grain = if (i % 3 == 0) null else PaperGrain(strength = 0.3f + i * 0.1f),
                    )
                val y = 15f + i * 20f
                ed.beginStroke(StrokePoint(10f, y, 0.6f, tilt = 0.5f, time = 0L, azimuth = 0.3f), b)
                for (x in 14..200 step 4) ed.addPoint(
                    StrokePoint(x.toFloat(), y + (x % 6), 0.4f + (x % 7) / 10f, 0.5f, x.toLong(), 0.3f),
                )
                ed.endStroke(StrokePoint(200f, y, 0.5f))
            }
            val ink = ed.layers.last().bitmap
            assertTrue("partial alpha exists", pixels(ink).any { Color.alpha(it) in 1..200 })

            val file = store.newFile("Tips save")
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
