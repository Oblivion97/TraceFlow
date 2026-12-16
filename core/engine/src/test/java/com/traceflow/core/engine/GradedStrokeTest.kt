package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * B-02 QA bug 1: inside one pressure → opacity (pencil) stroke the strongest ink wins, so a light pass
 * never takes away ink the same stroke already laid. Committed, live composite and overlay preview agree.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GradedStrokeTest {
    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "Graded").apply { addRasterLayer() }

    private val pencil = BrushSettings(kind = BrushKind.PENCIL, size = 20f, color = Color.BLACK, stabilizer = 0)

    private fun hline(
        y: Float,
        from: Int,
        to: Int,
        pressure: Float,
    ): List<StrokePoint> {
        val xs = if (to >= from) (from..to step 4) else (from downTo to step 4)
        return xs.map { StrokePoint(it.toFloat(), y, pressure) }
    }

    private fun draw(
        ed: Editor,
        pts: List<StrokePoint>,
        commit: Boolean = true,
    ) {
        assertEquals(null, ed.beginStroke(pts.first(), pencil))
        pts.drop(1).forEach(ed::addPoint)
        if (commit) ed.endStroke(pts.last())
    }

    private fun alpha(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y))

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun near(
        what: String,
        expected: Int,
        actual: Int,
        tolerance: Int,
    ) = assertTrue("$what expected $expected ± $tolerance, was $actual", abs(expected - actual) <= tolerance)

    @Test
    fun `a light pass back over a hard pass in the same stroke does not make it paler`() {
        val hardOnly = editor().also { draw(it, hline(50f, 20, 180, 1f)) }
        val ed = editor()
        draw(ed, hline(50f, 20, 180, 1f) + hline(50f, 176, 20, 0.1f))
        val expected = alpha(ink(hardOnly), 100, 50)
        val actual = alpha(ink(ed), 100, 50)
        near("hard pencil", 217, expected, 2)
        assertTrue("hard alone $expected, after a light pass back $actual", actual >= expected - 3)
    }

    @Test
    fun `a light pencil crossing a dark part of the same stroke keeps the dark ink`() {
        val ed = editor(200, 200)
        val across = hline(100f, 20, 180, 1f)
        val down = (100..180 step 4).map { StrokePoint(180f, it.toFloat(), 0.6f) }
        val diagonal = (0..40).map { StrokePoint(180f - it * 4f, 180f - it * 4f, 0.1f) } // crosses (100,100)
        draw(ed, across + down + diagonal)
        val onHardOnly = alpha(ink(ed), 60, 100)
        val atCrossing = alpha(ink(ed), 100, 100)
        assertTrue("hard part $onHardOnly, crossing $atCrossing", atCrossing >= onHardOnly - 3)
    }

    @Test
    fun `a hard pass over a light pass in the same stroke still darkens it`() {
        val ed = editor()
        draw(ed, hline(50f, 20, 180, 0.1f) + hline(50f, 176, 20, 1f))
        near("", 217, alpha(ink(ed), 100, 50), 3)
    }

    @Test
    fun `the live composite and the overlay preview show the same strongest-wins ink as the commit`() {
        val pts = hline(50f, 20, 180, 1f) + hline(50f, 176, 20, 0.1f) + hline(50f, 24, 120, 0.5f)
        val ed = editor()
        draw(ed, pts, commit = false)
        val screen = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(screen))
        val preview = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(preview))
        assertTrue("graded strokes go to the overlay as whole frames", requireNotNull(ed.liveInfo).graded)
        ed.endStroke(null)
        val committed = ink(ed)
        for (x in listOf(30, 60, 100, 140, 170)) {
            for (y in listOf(42, 46, 50, 54, 58)) {
                val c = alpha(committed, x, y)
                assertTrue("live ($x,$y) ${alpha(screen, x, y)} vs $c", abs(alpha(screen, x, y) - c) <= 2)
                assertTrue("preview ($x,$y) ${alpha(preview, x, y)} vs $c", abs(alpha(preview, x, y) - c) <= 2)
            }
        }
        near("", 217, alpha(committed, 100, 50), 3)
    }

    @Test
    fun `strongest-wins keeps the line's colour`() {
        val ed = editor()
        val red = pencil.copy(color = Color.rgb(200, 30, 40))
        ed.beginStroke(StrokePoint(20f, 50f, 0.4f), red)
        for (x in 24..180 step 4) ed.addPoint(StrokePoint(x.toFloat(), 50f, 0.4f))
        ed.endStroke(null)
        val c = ink(ed).getPixel(100, 50)
        near("", 200, Color.red(c), 3)
        near("", 30, Color.green(c), 3)
        near("", 40, Color.blue(c), 3)
    }

    @Test
    fun `a graded stroke never darkens or erases earlier ink around it, committed or live`() {
        val ed = editor(200, 200)
        val pen = BrushSettings(size = 10f, color = Color.BLUE, stabilizer = 0)
        ed.beginStroke(StrokePoint(100f, 20f, 1f), pen)
        for (y in 24..180 step 4) ed.addPoint(StrokePoint(100f, y.toFloat(), 1f))
        ed.endStroke(null)
        val before = ink(ed).getPixel(100, 60)
        draw(ed, hline(100f, 20, 180, 0.1f), commit = false)
        val screen = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(screen))
        near("live: pen line under the pencil", 255, alpha(screen, 100, 100), 0)
        near("live: away from the pencil, untouched", before, screen.getPixel(100, 60), 0)
        near("live: empty paper stays empty", 0, alpha(screen, 30, 150), 0)
        ed.endStroke(null)
        near("committed", 255, alpha(ink(ed), 100, 100), 0)
        near("committed: away from the pencil, untouched", before, ink(ed).getPixel(100, 60), 0)
        near("committed: empty stays empty", 0, alpha(ink(ed), 30, 150), 0)
    }
}
