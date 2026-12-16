package com.traceflow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.DynamicsCurve
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.Editor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * QA (tester) B-02 Dynamics on the real device's Skia (not Robolectric): pressure, speed, taper, tilt,
 * and the guarantees around them. Everything is in memory; nothing touches the user's projects.
 * Needs a device: `./gradlew :app:connectedDebugAndroidTest`. See docs/qa/B-02.md.
 */
@RunWith(AndroidJUnit4::class)
class QaB02DynamicsDeviceTest {
    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "QA B-02").apply { addRasterLayer() }

    private fun brush(
        kind: BrushKind = BrushKind.PEN,
        size: Float = 20f,
        flow: Float = 1f,
        opacity: Float = 1f,
        color: Int = Color.BLACK,
        dynamics: BrushDynamics? = null,
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = color,
        opacity = opacity,
        flow = flow,
        stabilizer = 0,
        dynamics = dynamics,
    )

    private fun stroke(
        ed: Editor,
        b: BrushSettings,
        pts: List<StrokePoint>,
        forceEraser: Boolean = false,
    ) {
        assertNull(ed.beginStroke(pts.first(), b, forceEraser))
        pts.drop(1).forEach(ed::addPoint)
        ed.endStroke(pts.last())
    }

    private fun hline(
        y: Float,
        x0: Int = 20,
        x1: Int = 180,
        step: Int = 4,
        pressure: (Int) -> Float = { 1f },
        msPerPoint: Long = 0L,
        tilt: Float = 0f,
    ): List<StrokePoint> {
        val xs = if (x1 >= x0) (x0..x1 step step).toList() else (x0 downTo x1 step step).toList()
        return xs.mapIndexed { i, x -> StrokePoint(x.toFloat(), y, pressure(x), tilt, 1000L + i * msPerPoint) }
    }

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun alpha(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y))

    private fun widthAt(
        b: Bitmap,
        x: Int,
    ) = (0 until b.height).count { Color.alpha(b.getPixel(x, it)) >= 128 }

    private fun pixels(b: Bitmap): IntArray {
        val out = IntArray(b.width * b.height)
        b.getPixels(out, 0, b.width, 0, 0, b.width, b.height)
        return out
    }

    // ------------------------------------------------------------ AC5: light is paler than hard

    @Test
    fun lightPencilStrokeIsVisiblyPalerThanAHardOne() {
        val light = editor().also { stroke(it, brush(BrushKind.PENCIL), hline(50f, pressure = { 0.15f })) }
        val hard = editor().also { stroke(it, brush(BrushKind.PENCIL), hline(50f, pressure = { 1f })) }
        val a = alpha(ink(light), 100, 50)
        val b = alpha(ink(hard), 100, 50)
        assertTrue("light $a vs hard $b", a < b * 0.6f)
        assertTrue("light still visible: $a", a >= 40)
    }

    @Test
    fun zeroPressurePencilAndTinyBrushStillLeaveAMark() {
        val ed = editor()
        stroke(ed, brush(BrushKind.PENCIL, size = 1f), hline(50f, pressure = { 0f }))
        assertTrue(pixels(ink(ed)).any { Color.alpha(it) > 0 })
    }

    @Test
    fun hugeBrushWithTaperDoesNotCrashAndStaysInsideTheCanvas() {
        val ed = editor(300, 200)
        val dyn = BrushDynamics(size = DynamicsCurve.ramp(0.1f), taperIn = 3f, taperOut = 3f, speedThinning = 1f)
        stroke(ed, brush(size = 900f, dynamics = dyn), hline(100f, 0, 299, step = 7, msPerPoint = 1L))
        assertTrue(pixels(ink(ed)).any { Color.alpha(it) > 0 })
    }

    // ------------------------------------------------------------ pressure → opacity must never remove ink

    @Test
    fun aLightPassOverAHardPassInTheSameStrokeDoesNotMakeItPaler() {
        // Shading back and forth in one pencil stroke: hard to the right, then lightly back to the left
        // over the same line. Ink already laid in this stroke must not get lighter.
        val hardOnly = editor().also { stroke(it, brush(BrushKind.PENCIL), hline(50f, 20, 180, pressure = { 1f })) }
        val ed = editor()
        val there = hline(50f, 20, 180, pressure = { 1f })
        val back = hline(50f, 176, 20, pressure = { 0.1f })
        stroke(ed, brush(BrushKind.PENCIL), there + back)
        val expected = alpha(ink(hardOnly), 100, 50)
        val actual = alpha(ink(ed), 100, 50)
        assertTrue("hard pass alone $expected, after a light pass back over it $actual", actual >= expected - 3)
    }

    @Test
    fun aLightPencilCrossingADarkPartOfTheSameStrokeKeepsTheDarkInk() {
        // A loop: hard across, then a light return that crosses the hard part at x 100.
        val ed = editor(200, 200)
        val across = hline(100f, 20, 180, pressure = { 1f })
        val down = (100..180 step 4).map { StrokePoint(180f, it.toFloat(), 0.6f) }
        val diagonal = (0..40).map { StrokePoint(180f - it * 4f, 180f - it * 4f, 0.1f) } // crosses (100,100)
        stroke(ed, brush(BrushKind.PENCIL), across + down + diagonal)
        val onHardOnly = alpha(ink(ed), 60, 100)
        val atCrossing = alpha(ink(ed), 100, 100)
        assertTrue("hard part $onHardOnly, crossing $atCrossing", atCrossing >= onHardOnly - 3)
    }

    @Test
    fun aGradedPencilStrokeNeverErasesEarlierInkOnTheSameLayer() {
        val ed = editor(200, 200)
        stroke(ed, brush(), (20..180 step 4).map { StrokePoint(100f, it.toFloat(), 1f) }) // opaque pen, vertical
        assertEquals(255, alpha(ink(ed), 100, 100))
        stroke(ed, brush(BrushKind.PENCIL, color = Color.RED), hline(100f, pressure = { 0.1f }))
        assertEquals("committed", 255, alpha(ink(ed), 100, 100))
        // And while it is still being drawn (normal, non-overlay path).
        val ed2 = editor(200, 200)
        stroke(ed2, brush(), (20..180 step 4).map { StrokePoint(100f, it.toFloat(), 1f) })
        val pts = hline(100f, pressure = { 0.1f })
        assertNull(ed2.beginStroke(pts.first(), brush(BrushKind.PENCIL, color = Color.RED)))
        pts.drop(1).forEach(ed2::addPoint)
        val screen = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        ed2.composite(Canvas(screen))
        assertEquals("live composite", 255, alpha(screen, 100, 100))
        ed2.endStroke(pts.last())
    }

    // ------------------------------------------------------------ AC2: speed

    @Test
    fun aFastPenFlickIsThinnerThanASlowStroke() {
        val slow = editor().also { stroke(it, brush(), hline(50f, step = 4, msPerPoint = 4L)) } // 1 px/ms
        val fast = editor().also { stroke(it, brush(), hline(50f, step = 12, msPerPoint = 1L)) } // 12 px/ms
        assertTrue(widthAt(ink(fast), 150) <= widthAt(ink(slow), 150) - 3)
    }

    // ------------------------------------------------------------ AC3: taper pixel widths

    @Test
    fun taperInAndOutThinBothEndsOnDevice() {
        val dyn = BrushDynamics(taperIn = 2f, taperOut = 2f, taperTip = 0.1f)
        val ed = editor().also { stroke(it, brush(dynamics = dyn), hline(50f)) }
        val mid = widthAt(ink(ed), 100)
        assertTrue("mid $mid", mid >= 18)
        assertTrue("start ${widthAt(ink(ed), 22)}", widthAt(ink(ed), 22) <= mid / 2)
        assertTrue("end ${widthAt(ink(ed), 178)}", widthAt(ink(ed), 178) <= mid / 2)
    }

    // ------------------------------------------------------------ AC4: tilt

    @Test
    fun noReportedTiltGivesIdenticalPixelsToNoTiltDynamics() {
        val noTilt = BrushDynamics.forKind(BrushKind.PENCIL).copy(tiltSize = 0f, tiltFlatten = 0f)
        for (flow in listOf(1f, 0.4f)) {
            val a = editor().also { stroke(it, brush(BrushKind.PENCIL, flow = flow), hline(50f, pressure = { 0.5f })) }
            val b =
                editor().also {
                    stroke(it, brush(BrushKind.PENCIL, flow = flow, dynamics = noTilt), hline(50f, pressure = { 0.5f }))
                }
            assertArrayEquals("flow $flow", pixels(ink(b)), pixels(ink(a)))
        }
    }

    @Test
    fun aPencilOnItsSideDrawsBroader() {
        val upright = editor().also { stroke(it, brush(BrushKind.PENCIL), hline(50f, tilt = 0f)) }
        val side = editor().also { stroke(it, brush(BrushKind.PENCIL), hline(50f, tilt = 1.5f)) }
        assertTrue(widthAt(ink(side), 100) > widthAt(ink(upright), 100) * 1.5f)
    }

    // ------------------------------------------------------------ AC6 / AC8: determinism, undo, guarantees

    @Test
    fun undoRedoUndoIsExactWithDynamicsStrokes() {
        val ed = editor()
        val empty = pixels(ink(ed))
        stroke(ed, brush(BrushKind.PENCIL), hline(40f, pressure = { (it % 10) / 10f }, msPerPoint = 2L, tilt = 1.2f))
        stroke(ed, brush(flow = 0.3f), hline(60f, step = 9, msPerPoint = 1L))
        val drawn = pixels(ink(ed))
        assertTrue(ed.undo())
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(ink(ed)))
        assertTrue(ed.redo())
        assertTrue(ed.redo())
        assertArrayEquals(drawn, pixels(ink(ed)))
        assertTrue(ed.undo())
        assertTrue(ed.undo())
        assertArrayEquals(empty, pixels(ink(ed)))
    }

    @Test
    fun theSideButtonEraserErasesALightPencilStrokeFully() {
        val ed = editor()
        stroke(ed, brush(BrushKind.PENCIL, size = 30f), hline(50f, pressure = { 0.5f }))
        val translucent = brush(BrushKind.PENCIL, size = 30f, flow = 0.2f, opacity = 0.3f)
        stroke(ed, translucent, hline(50f, pressure = { 0.05f }), forceEraser = true)
        assertEquals(0, alpha(ink(ed), 100, 50))
    }

    @Test
    fun drawingOnTheTopLayerOfAFullStackWorks() {
        val ed = Editor(120, 60, "Full")
        while (ed.addRasterLayer() != null) Unit
        assertTrue(ed.isFull)
        stroke(ed, brush(BrushKind.PENCIL), hline(30f, 10, 110, pressure = { 0.3f }))
        assertTrue(alpha(ed.layers.last().bitmap, 60, 30) > 0)
    }

    @Test
    fun referenceStaysUntouchedLockedAndOutOfExport() {
        val ed = Editor(200, 100, "Ref")
        val img = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        assertNotNull(ed.addReferenceLayer(img))
        val ref = ed.layers.first()
        val before = pixels(ref.bitmap)
        stroke(ed, brush(BrushKind.PENCIL), hline(50f, pressure = { 0.3f }, tilt = 1.3f))
        assertArrayEquals(before, pixels(ref.bitmap))
        assertTrue(ref.props.locked)
        val flat = ed.flatten(background = null)
        assertEquals(0, Color.alpha(flat.getPixel(5, 5)))
        assertTrue(Color.alpha(flat.getPixel(100, 50)) > 0)
        ed.setActive(ref.props.id)
        assertNotNull(ed.beginStroke(StrokePoint(10f, 10f, 1f), brush(BrushKind.PENCIL)))
    }

    @Test
    fun aSnappedLightPencilCircleIsEvenInTone() {
        val ed = editor(200, 200)
        val pts =
            (0..60).map {
                val t = 2 * Math.PI * 0.97 * it / 60
                val x = 100f + 60f * kotlin.math.cos(t).toFloat()
                val y = 100f + 60f * kotlin.math.sin(t).toFloat()
                StrokePoint(x, y, 0.3f, time = it.toLong())
            }
        assertNull(ed.beginStroke(pts.first(), brush(BrushKind.PENCIL, size = 10f)))
        pts.drop(1).forEach(ed::addPoint)
        assertTrue(ed.snapLiveStroke())
        ed.endStroke(pts.last())
        val right = alpha(ink(ed), 160, 100)
        val left = alpha(ink(ed), 40, 100)
        assertTrue("$right vs $left", right > 0 && abs(right - left) <= 3)
    }

    // ------------------------------------------------------------ round 2: strongest-wins graded strokes

    private fun maxAlphaDiff(
        a: Bitmap,
        b: Bitmap,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        return pa.indices.maxOf { abs(Color.alpha(pa[it]) - Color.alpha(pb[it])) }
    }

    private fun wavy(): List<StrokePoint> =
        hline(50f, pressure = { 0.15f + (it % 23) / 30f }, msPerPoint = 3L) +
            hline(52f, 176, 20, pressure = { 0.1f }, msPerPoint = 3L)

    @Test
    fun round2GradedOverlayFrameMatchesTheCommittedPixels() {
        // The overlay draws whole LivePreview frames for graded strokes; on device Skia they must match the commit.
        val ed = editor()
        val pts = wavy()
        assertNull(ed.beginStroke(pts.first(), brush(BrushKind.PENCIL, color = Color.RED, opacity = 0.7f)))
        pts.drop(1).forEach(ed::addPoint)
        val info = requireNotNull(ed.liveInfo)
        assertTrue("pencil is graded", info.graded)
        val live = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
        ed.endStroke(null)
        val worst = maxAlphaDiff(live, ink(ed))
        assertTrue("overlay vs committed alpha: $worst", worst <= 3)
        val c = ink(ed).getPixel(100, 50)
        assertEquals("colour stays red", Color.RED and 0xFFFFFF, c and 0xFFFFFF)
    }

    @Test
    fun round2LiveCompositeOnAHalfOpacityLayerMatchesTheCommittedComposite() {
        val ed = editor()
        val id = requireNotNull(ed.activeLayerId)
        ed.updateProps(id, recordUndo = false) { it.copy(opacity = 0.5f) }
        stroke(ed, brush(), (20..80 step 4).map { StrokePoint(100f, it.toFloat(), 1f) }) // earlier ink under it
        val pts = wavy()
        assertNull(ed.beginStroke(pts.first(), brush(BrushKind.PENCIL)))
        pts.drop(1).forEach(ed::addPoint)
        val during = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(during))
        ed.endStroke(null)
        val after = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        ed.composite(Canvas(after))
        val worst = maxAlphaDiff(during, after)
        assertTrue("live composite vs committed composite: $worst", worst <= 3)
        assertEquals("earlier ink kept (half-opacity layer)", 128, alpha(after, 100, 50), 2)
    }

    private fun assertEquals(
        message: String,
        expected: Int,
        actual: Int,
        tolerance: Int,
    ) = assertTrue("$message: expected $expected, was $actual", abs(expected - actual) <= tolerance)

    @Test
    fun round2OnlySolidPressureOpacityStrokesAreGraded() {
        fun graded(b: BrushSettings): Boolean {
            val ed = editor()
            assertNull(ed.beginStroke(StrokePoint(20f, 50f, 0.5f), b))
            ed.addPoint(StrokePoint(40f, 50f, 0.5f))
            return requireNotNull(ed.liveInfo).graded.also { ed.endStroke(null) }
        }
        val opacityCurve = BrushDynamics(opacity = DynamicsCurve.ramp(0.2f))
        assertTrue(graded(brush(BrushKind.PENCIL)))
        assertTrue(!graded(brush(BrushKind.PENCIL, flow = 0.5f)))
        assertTrue(!graded(brush(BrushKind.PEN)))
        assertTrue(!graded(brush(BrushKind.MARKER)))
        assertTrue(!graded(brush(BrushKind.AIRBRUSH, dynamics = opacityCurve)))
        assertTrue(!graded(brush(BrushKind.ERASER, dynamics = opacityCurve)))
    }

    @Test
    fun round2AnAirbrushWithAnOpacityCurveStillPaints() {
        val dyn = BrushDynamics.forKind(BrushKind.AIRBRUSH).copy(opacity = DynamicsCurve.ramp(0.2f))
        val ed = editor().also { stroke(it, brush(BrushKind.AIRBRUSH, size = 30f, dynamics = dyn), hline(50f)) }
        assertTrue(alpha(ink(ed), 100, 50) > 0)
    }

    @Test
    fun round2AGradedPencilTapIsAVisibleDot() {
        val ed = editor()
        stroke(ed, brush(BrushKind.PENCIL), listOf(StrokePoint(100f, 50f, 0.2f), StrokePoint(100f, 50f, 0.2f)))
        assertTrue(alpha(ink(ed), 100, 50) > 40)
    }

    @Test
    fun round2AHardPassOverALightPassStillDarkens() {
        val ed = editor()
        stroke(ed, brush(BrushKind.PENCIL), hline(50f, 20, 180, pressure = { 0.1f }) + hline(50f, 176, 20))
        assertEquals("hard wins", 217, alpha(ink(ed), 100, 50), 3)
    }
}
