package com.traceflow.core.data

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.traceflow.core.engine.Editor
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import com.traceflow.core.engine.TestPixels.stroke
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectStoreTest {
    private val store =
        ProjectStore(
            File(ApplicationProvider.getApplicationContext<Context>().filesDir, "projects"),
            // Copies run inline: Robolectric's main thread is busy running the test itself.
            EmptyCoroutineContext,
        )

    @Test
    fun `save then load round-trips all props and pixels`() =
        runTest {
            val ed = Editor(160, 90, "Round trip")
            ed.addReferenceLayer(solid(32, 18, Color.RED))
            stroke(ed, 10f, 10f, 150f, 80f)
            val second = requireNotNull(ed.addRasterLayer())
            stroke(ed, 10f, 80f, 150f, 10f, color = Color.GREEN)
            ed.updateProps(second.props.id, recordUndo = true) {
                it.copy(name = "Shading", opacity = 0.6f, grayscale = true, visible = false, locked = true)
            }

            val file = store.newFile("Round trip")
            store.save(file, store.snapshot(ed))
            val loaded = store.load(file)

            assertEquals(ed.width, loaded.width)
            assertEquals(ed.height, loaded.height)
            assertEquals(ed.activeLayerId, loaded.activeLayerId)
            assertEquals(ed.layers.map { it.props }, loaded.layers.map { it.props })
            ed.layers.zip(loaded.layers).forEach { (a, b) ->
                assertArrayEquals("pixels of ${a.props.name}", pixels(a.bitmap), pixels(b.bitmap))
            }
        }

    @Test
    fun `new file names never collide`() {
        val a = store.newFile("Cat")
        a.writeText("x")
        val b = store.newFile("Cat")
        assertEquals("Cat 2.tflow", b.name)
        a.delete()
    }
}
