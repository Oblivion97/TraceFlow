package com.traceflow.feature.canvas

import android.graphics.Color
import android.graphics.Matrix
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.Editor
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Drawing lagged after a while (owner report 2026-12-17): the front-buffer renderer keeps every frame
 * it is given until the overlay is cleared, and each whole-stroke frame held a copy of the stroke so far
 * (21,000 frames queued after ~90 s on the S26 Ultra). A frame now lets go of its stroke once drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InkFrameTest {
    private fun frame(): InkFrame {
        val ed = Editor(200, 200, "Ink").apply { addRasterLayer() }
        val pencil = BrushSettings(kind = BrushKind.PENCIL, size = 8f, color = Color.BLACK, stabilizer = 0)
        ed.beginStroke(StrokePoint(10f, 10f, 0.5f), pencil)
        for (x in 12..150 step 2) ed.addPoint(StrokePoint(x.toFloat(), 40f, 0.5f))
        return InkFrame(Matrix(), requireNotNull(ed.livePreview(emptyList())) { "a live stroke has a preview" })
    }

    @Test
    fun `a frame holds its stroke until it has been drawn`() {
        assertNotNull(frame().preview)
    }

    @Test
    fun `once drawn a frame keeps no stroke data alive in the renderer's queue`() {
        val f = frame()
        f.drawn()
        assertNull(f.preview)
    }
}
