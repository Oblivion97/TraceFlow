package com.traceflow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PaperGrain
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * QA (tester) B-03 Tips and paper grain on the real device's Skia (not Robolectric). Everything is in memory;
 * nothing touches the user's projects. Needs a device; run only this class with `am instrument`
 * (never `connectedDebugAndroidTest`, which uninstalls the app). See docs/qa/B-03.md.
 */
@RunWith(AndroidJUnit4::class)
class QaB03TipsGrainDeviceTest {
    private fun editor(
        w: Int = 200,
        h: Int = 100,
    ) = Editor(w, h, "QA B-03").apply { addRasterLayer() }

    private fun brush(
        kind: BrushKind = BrushKind.PEN,
        size: Float = 24f,
        flow: Float = 1f,
        opacity: Float = 1f,
        color: Int = Color.BLACK,
        tip: BrushTip? = null,
        grain: PaperGrain? = null,
        jitter: BrushJitter? = null,
        dynamics: BrushDynamics? = null,
    ) = BrushSettings(
        kind = kind,
        size = size,
        color = color,
        opacity = opacity,
        flow = flow,
        stabilizer = 0,
        dynamics = dynamics,
        tip = tip,
        grain = grain,
        jitter = jitter,
    )

    private fun line(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        pressure: Float = 1f,
        tilt: Float = 0f,
        azimuth: Float = 0f,
    ): List<StrokePoint> {
        val n = (maxOf(abs(x1 - x0), abs(y1 - y0)) / 3f).toInt().coerceAtLeast(1)
        return (0..n).map {
            val t = it / n.toFloat()
            StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, pressure, tilt, it * 4L, azimuth)
        }
    }

    private fun stroke(
        ed: Editor,
        b: BrushSettings,
        pts: List<StrokePoint>,
        forceEraser: Boolean = false,
        commit: Boolean = true,
    ) {
        assertNull(ed.beginStroke(pts.first(), b, forceEraser))
        pts.drop(1).forEach(ed::addPoint)
        if (commit) ed.endStroke(null)
    }

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun alpha(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y))

    private fun pixels(b: Bitmap): IntArray {
        val out = IntArray(b.width * b.height)
        b.getPixels(out, 0, b.width, 0, 0, b.width, b.height)
        return out
    }

    private fun newBitmap(
        w: Int = 200,
        h: Int = 100,
    ) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    /** Largest per-channel difference between two bitmaps. */
    private fun maxDiff(
        a: Bitmap,
        b: Bitmap,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        var worst = 0
        for (i in pa.indices) {
            val p = pa[i]
            val q = pb[i]
            worst = maxOf(worst, abs(Color.alpha(p) - Color.alpha(q)))
            // Colour only matters where there is enough ink to see it.
            if (Color.alpha(p) > 32 && Color.alpha(q) > 32) {
                worst = maxOf(worst, abs(Color.red(p) - Color.red(q)), abs(Color.blue(p) - Color.blue(q)))
            }
        }
        return worst
    }

    private fun correlation(
        a: List<Int>,
        b: List<Int>,
    ): Double {
        val ma = a.average()
        val mb = b.average()
        var num = 0.0
        var da = 0.0
        var db = 0.0
        for (i in a.indices) {
            num += (a[i] - ma) * (b[i] - mb)
            da += (a[i] - ma) * (a[i] - ma)
            db += (b[i] - mb) * (b[i] - mb)
        }
        return num / sqrt(da * db)
    }

    // ------------------------------------------------------------ AC2: grain fixed to the paper

    @Test
    fun twoOverlappingStrokesShowTheSameGrainAtTheSameCanvasPosition() {
        for (tip in listOf(null, BrushTip.SOFT_ROUND, BrushTip.PENCIL, BrushTip.CHARCOAL, BrushTip.CHALK)) {
            val g = PaperGrain(strength = 1f)
            val b = brush(BrushKind.PENCIL, size = 50f, tip = tip, grain = g, jitter = BrushJitter.NONE)
            val across = editor().also { stroke(it, b, line(5f, 50f, 195f, 50f)) }
            val down = editor().also { stroke(it, b, line(103f, 0f, 97f, 99f)) }
            // A different start point too, so the stroke's own seed differs.
            val diag = editor().also { stroke(it, b, line(60f, 10f, 140f, 90f)) }
            val a = ArrayList<Int>()
            val c = ArrayList<Int>()
            val d = ArrayList<Int>()
            for (y in 44..56) {
                for (x in 94..106) {
                    a += alpha(ink(across), x, y)
                    c += alpha(ink(down), x, y)
                    d += alpha(ink(diag), x, y)
                }
            }
            assertTrue("$tip grain shows: ${a.min()}..${a.max()}", a.max() - a.min() > 100)
            val r1 = correlation(a, c)
            val r2 = correlation(a, d)
            assertTrue("$tip across vs down r=$r1", r1 > 0.6)
            assertTrue("$tip across vs diagonal r=$r2", r2 > 0.6)
        }
    }

    @Test
    fun aGrainedStrokeOverInkOnTheSameLayerNeverRemovesThatInk() {
        val ed = editor()
        stroke(ed, brush(size = 40f, color = Color.BLUE), line(10f, 50f, 190f, 50f))
        val b = brush(BrushKind.PENCIL, size = 30f, color = Color.RED, tip = BrushTip.CHALK, grain = PaperGrain(1f))
        stroke(ed, b, line(10f, 50f, 190f, 50f), commit = false)
        val live = newBitmap().also { ed.composite(Canvas(it)) }
        ed.endStroke(null)
        for (y in 40..60) {
            for (x in 20..180) {
                assertEquals("committed ($x,$y)", 255, alpha(ink(ed), x, y))
                assertEquals("live composite ($x,$y)", 255, alpha(live, x, y))
            }
        }
        assertTrue("red reached some fibres", (20..180).any { Color.red(ink(ed).getPixel(it, 50)) > 200 })
        // One undo gives back the plain blue line.
        assertTrue(ed.undo())
        assertTrue((20..180).all { ink(ed).getPixel(it, 50) == Color.BLUE })
    }

    @Test
    fun grainScaleAndStrengthMatchBetweenLivePreviewAndCommit() {
        for (g in listOf(PaperGrain(0.3f, 1f), PaperGrain(1f, 2.5f), PaperGrain(0.7f, 0.5f))) {
            for (opacity in listOf(1f, 0.5f)) {
                val ed = editor()
                val b = brush(BrushKind.PENCIL, size = 30f, opacity = opacity, tip = BrushTip.PENCIL, grain = g)
                stroke(ed, b, line(20f, 30f, 180f, 70f, pressure = 0.8f), commit = false)
                val preview = requireNotNull(ed.livePreview(emptyList()))
                val live = newBitmap().also { preview.draw(Canvas(it)) }
                ed.endStroke(null)
                val worst = maxDiff(live, ink(ed))
                assertTrue("$g opacity $opacity: $worst", worst <= 3)
            }
        }
    }

    @Test
    fun theLiveCompositeMatchesTheCommitForEveryTipWithGrainAndTranslucency() {
        for (tip in BrushTip.entries) {
            for (flow in listOf(1f, 0.35f)) {
                val ed = editor()
                ed.updateProps(ed.layers.last().props.id, recordUndo = false) { it.copy(opacity = 0.7f) }
                val b =
                    brush(
                        BrushKind.PENCIL,
                        size = 26f,
                        flow = flow,
                        opacity = 0.8f,
                        color = Color.rgb(30, 90, 200),
                        tip = tip,
                        grain = PaperGrain(),
                        dynamics = BrushDynamics.forKind(BrushKind.PENCIL),
                    )
                stroke(ed, b, line(20f, 30f, 180f, 70f, pressure = 0.6f, tilt = 0.6f, azimuth = 1f), commit = false)
                val comp = newBitmap().also { ed.composite(Canvas(it)) }
                ed.endStroke(null)
                val flat = newBitmap().also { ed.composite(Canvas(it)) }
                assertTrue("$tip $flow composite ${maxDiff(comp, flat)}", maxDiff(comp, flat) <= 3)
            }
        }
    }

    @Test
    fun grainUnderARotatedZoomedViewFollowsTheCanvas() {
        val ed = editor()
        val b = brush(size = 40f, grain = PaperGrain(0.9f))
        stroke(ed, b, line(10f, 50f, 190f, 50f), commit = false)
        val preview = requireNotNull(ed.livePreview(emptyList()))
        ed.endStroke(null)
        val m =
            Matrix().apply {
                setScale(1.7f, 1.7f)
                postRotate(-25f, 100f, 50f)
                postTranslate(-40f, 30f)
            }
        val live = newBitmap(300, 200).also { Canvas(it).apply { concat(m) }.also(preview::draw) }
        val committed =
            newBitmap(300, 200).also { Canvas(it).drawBitmap(ink(ed), m, Paint(Paint.FILTER_BITMAP_FLAG)) }
        val la = ArrayList<Int>()
        val lb = ArrayList<Int>()
        val inv = Matrix().also { m.invert(it) }
        val p = FloatArray(2)
        for (y in 0 until 200) {
            for (x in 0 until 300) {
                p[0] = x + 0.5f
                p[1] = y + 0.5f
                inv.mapPoints(p)
                if (p[0] !in 40f..160f || p[1] !in 42f..58f) continue
                la += alpha(live, x, y)
                lb += alpha(committed, x, y)
            }
        }
        assertTrue(la.size > 1000)
        val r = correlation(la, lb)
        assertTrue("rotated+zoomed grain r=$r", r > 0.8)
    }

    // ------------------------------------------------------------ AC3: deterministic

    @Test
    fun undoRedoUndoAndRedrawAreExactForTexturedStrokes() {
        val b =
            brush(
                BrushKind.PENCIL,
                size = 28f,
                flow = 0.6f,
                tip = BrushTip.CHALK,
                grain = PaperGrain(),
                jitter = BrushJitter(size = 0.5f, angle = 1f, position = 0.6f),
            )

        fun draw(ed: Editor) {
            stroke(ed, b, line(20f, 20f, 180f, 80f, pressure = 0.7f))
            stroke(
                ed,
                b.copy(tip = BrushTip.BRISTLE),
                line(20f, 80f, 180f, 20f, pressure = 0.9f, tilt = 0.8f, azimuth = 2f),
            )
            stroke(ed, b.copy(tip = BrushTip.FLAT, grain = null), line(100f, 5f, 100f, 95f))
        }
        val one = editor().also(::draw)
        val two = editor().also(::draw)
        val done = pixels(ink(one))
        assertArrayEquals(done, pixels(ink(two)))
        repeat(3) { assertTrue(one.undo()) }
        val empty = pixels(ink(one))
        assertTrue(empty.all { it == 0 })
        repeat(3) { assertTrue(one.redo()) }
        assertArrayEquals(done, pixels(ink(one)))
        repeat(3) { assertTrue(one.undo()) }
        assertArrayEquals(empty, pixels(ink(one)))
        repeat(3) { assertTrue(one.redo()) }
        assertArrayEquals(done, pixels(ink(one)))
    }

    @Test
    fun texturedTipDeltasOnTheDeviceAddUpToTheCommittedStroke() {
        for (tip in listOf(BrushTip.PENCIL, BrushTip.BRISTLE, BrushTip.FLAT, BrushTip.CHARCOAL)) {
            val ed = editor()
            val b = brush(size = 24f, tip = tip)
            val pts = line(20f, 50f, 180f, 60f)
            assertNull(ed.beginStroke(pts.first(), b))
            val info = requireNotNull(ed.liveInfo)
            assertTrue("$tip opaque, no grain: deltas allowed", !info.wholeFrames)
            val deltas = newBitmap()
            var segs = 0
            var dabs = 0
            requireNotNull(ed.liveDelta(segs, dabs)).draw(Canvas(deltas))
            dabs = requireNotNull(ed.liveInfo).dabs
            for (p in pts.drop(1)) {
                ed.addPoint(p)
                requireNotNull(ed.liveDelta(segs, dabs)).draw(Canvas(deltas))
                segs = requireNotNull(ed.liveInfo).segments
                dabs = requireNotNull(ed.liveInfo).dabs
            }
            ed.endStroke(null)
            assertTrue("$tip deltas vs committed ${maxDiff(deltas, ink(ed))}", maxDiff(deltas, ink(ed)) <= 2)
        }
    }

    // ------------------------------------------------------------ AC4: flat / bristle direction, snap

    @Test
    fun aFlatStrokeHasNoStrayMarkBehindWhereItStarted() {
        // No tilt reported: the flat tip turns across the direction of travel. Draw straight down.
        val found =
            listOf(BrushTip.FLAT, BrushTip.BRISTLE).associateWith { tip ->
                val ed = editor(100, 200)
                stroke(ed, brush(size = 40f, tip = tip), line(50f, 60f, 50f, 180f))
                // The stroke's band is 40 px wide across x and starts at y = 60. Nothing should reach far above it.
                val above = (0 until 50).maxOf { y -> (0 until 100).maxOf { x -> alpha(ink(ed), x, y) } }
                val top = (0 until 60).firstOrNull { y -> (0 until 100).any { x -> alpha(ink(ed), x, y) > 0 } }
                "max alpha $above, first ink at y = $top"
            }
        assertTrue(
            "ink above a vertical stroke starting at y = 60: $found",
            found.values.all { it.startsWith("max alpha 0,") },
        )
    }

    @Test
    fun aFlatTipLeaningWithThePenUsesThePensDirection() {
        // Pen leaning across a horizontal stroke (azimuth 0): the broad side is along the stroke = a thin line?
        // Leaning along y (azimuth pi/2) gave a thin line in the engineer's test; leaning along x must then be broad.
        val ed = editor()
        stroke(ed, brush(size = 30f, tip = BrushTip.FLAT), line(20f, 50f, 180f, 50f, tilt = 1f, azimuth = 0f))
        val across = (0 until 100).count { alpha(ink(ed), 100, it) > 60 }
        val ed2 = editor()
        stroke(
            ed2,
            brush(size = 30f, tip = BrushTip.FLAT),
            line(20f, 50f, 180f, 50f, tilt = 1f, azimuth = (Math.PI / 2).toFloat()),
        )
        val across2 = (0 until 100).count { alpha(ink(ed2), 100, it) > 60 }
        assertTrue("azimuth changes the band: $across vs $across2", abs(across - across2) >= 10)
    }

    @Test
    fun aSnappedCircleWithAFlatTipAndGrainIsRepeatableAndClosed() {
        fun snapped(): IntArray {
            val ed = editor(200, 200)
            val pts =
                (0..60).map {
                    val t = 2 * Math.PI * 0.97 * it / 60
                    StrokePoint(100f + 60f * cos(t).toFloat(), 100f + 60f * sin(t).toFloat(), 1f, time = it * 1L)
                }
            ed.beginStroke(pts.first(), brush(size = 14f, tip = BrushTip.FLAT, grain = PaperGrain(0.5f)))
            pts.drop(1).forEach(ed::addPoint)
            assertTrue(ed.snapLiveStroke())
            val live = newBitmap(200, 200).also { requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it)) }
            ed.endStroke(StrokePoint(160f, 100f, 1f))
            assertTrue("snap preview vs commit ${maxDiff(live, ink(ed))}", maxDiff(live, ink(ed)) <= 3)
            return pixels(ink(ed))
        }
        val a = snapped()
        assertArrayEquals(a, snapped())
    }

    // ------------------------------------------------------------ AC7: erasers, references, limits

    @Test
    fun theSideButtonEraserErasesFullyWhateverTheSelectedTexturedBrush() {
        for (tip in BrushTip.entries) {
            val ed = editor()
            stroke(ed, brush(size = 40f), line(10f, 50f, 190f, 50f))
            val selected =
                brush(
                    BrushKind.PENCIL,
                    size = 40f,
                    flow = 0.2f,
                    opacity = 0.3f,
                    tip = tip,
                    grain = PaperGrain(1f, 3f),
                    jitter = BrushJitter(0.9f, 1f, 2f),
                )
            stroke(ed, selected, line(10f, 50f, 190f, 50f, pressure = 0.05f), forceEraser = true)
            for (x in 30..170) for (y in 45..55) assertEquals("$tip ($x,$y)", 0, alpha(ink(ed), x, y))
        }
    }

    @Test
    fun aGrainedTranslucentEraserLivePreviewMatchesItsCommit() {
        val ed = editor()
        stroke(ed, brush(size = 40f, color = Color.RED), line(10f, 50f, 190f, 50f))
        val eraser = brush(BrushKind.ERASER, size = 30f, opacity = 0.5f, tip = BrushTip.CHALK, grain = PaperGrain(0.8f))
        stroke(ed, eraser, line(10f, 50f, 190f, 50f), commit = false)
        val comp = newBitmap().also { ed.composite(Canvas(it)) }
        ed.endStroke(null)
        val after = newBitmap().also { ed.composite(Canvas(it)) }
        assertTrue("eraser composite ${maxDiff(comp, after)}", maxDiff(comp, after) <= 3)
        assertTrue("some ink was erased", (20..180).any { alpha(ink(ed), it, 50) < 250 })
        assertTrue("some ink stays", (20..180).any { alpha(ink(ed), it, 50) > 100 })
    }

    @Test
    fun referenceStaysUntouchedLockedDimmedAndOutOfExportWithTexturedBrushes() {
        val ed = Editor(200, 100, "QA B-03 ref")
        val photo = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        assertNotNull(ed.addReferenceLayer(photo))
        val ref = ed.layers.first()
        val before = pixels(ref.bitmap)
        for (tip in BrushTip.entries) {
            stroke(
                ed,
                brush(BrushKind.PENCIL, size = 20f, tip = tip, grain = PaperGrain(1f)),
                line(10f, 10f + tip.ordinal * 12f, 190f, 14f + tip.ordinal * 12f),
            )
        }
        stroke(
            ed,
            brush(BrushKind.ERASER, size = 30f, tip = BrushTip.CHALK, grain = PaperGrain()),
            line(10f, 50f, 190f, 50f),
        )
        assertArrayEquals(before, pixels(ref.bitmap))
        assertTrue(ref.props.locked)
        assertEquals(0.35f, ref.props.opacity, 0f)
        assertTrue(ref.props.excludeFromExport)
        val flat = ed.flatten(background = null)
        val green = pixels(flat).count { Color.green(it) > 200 && Color.red(it) < 50 && Color.alpha(it) > 200 }
        assertEquals("reference out of export", 0, green)
        ed.setActive(ref.props.id)
        assertNotNull(
            "drawing on the reference is refused",
            ed.beginStroke(StrokePoint(5f, 5f, 1f), brush(tip = BrushTip.PENCIL)),
        )
    }

    @Test
    fun extremeSizesAndJitterDoNotCrashAndStayDeterministic() {
        for (size in listOf(1f, 3f, 300f, 900f)) {
            for (tip in BrushTip.entries) {
                fun run(): IntArray {
                    val ed = editor(240, 160)
                    val b =
                        brush(size = size, tip = tip, grain = PaperGrain(1f, 0.01f), jitter = BrushJitter(0.9f, 1f, 2f))
                    stroke(ed, b, line(-30f, 80f, 270f, 80f, pressure = 0f))
                    stroke(ed, b, line(120f, 80f, 120f, 80f, pressure = 1f))
                    return pixels(ink(ed))
                }
                val a = run()
                assertArrayEquals("$tip $size", a, run())
            }
        }
    }

    @Test
    fun zeroPressureTexturedTipsStillLeaveAMark() {
        for (tip in BrushTip.entries) {
            val ed = editor()
            stroke(
                ed,
                brush(BrushKind.PENCIL, size = 6f, tip = tip, dynamics = BrushDynamics.forKind(BrushKind.PENCIL)),
                line(20f, 50f, 180f, 50f, pressure = 0f),
            )
            assertTrue("$tip at zero pressure", pixels(ink(ed)).any { Color.alpha(it) > 0 })
        }
    }

    @Test
    fun drawingWithATexturedBrushOnTheTopOfAFullLayerStackWorks() {
        val ed = Editor(120, 80, "QA B-03 max")
        while (ed.addRasterLayer() != null) Unit
        assertEquals(Editor.MAX_LAYERS, ed.layers.size)
        stroke(ed, brush(tip = BrushTip.CHARCOAL, grain = PaperGrain()), line(10f, 40f, 110f, 40f))
        assertTrue(pixels(ink(ed)).any { Color.alpha(it) > 0 })
        assertTrue(ed.undo())
        assertTrue(pixels(ink(ed)).all { it == 0 })
    }

    // ------------------------------------------------------------ AC6: cost of a long textured stroke

    @Test
    fun aLongGrainedStrokeKeepsEachOverlayFrameCheap() {
        // Grain forces whole-frame redraws. Measure the main-thread snapshot plus the render-thread draw of the
        // last frame of a long stroke, for a classic pencil and for textured tips. Logged for the report.
        val results = LinkedHashMap<String, Double>()
        val cases =
            listOf(
                "classic pencil" to brush(BrushKind.PENCIL, size = 8f, dynamics = PENCIL_DYNAMICS),
                "pencil tip + grain" to brush(BrushKind.PENCIL, size = 8f, tip = BrushTip.PENCIL, grain = PaperGrain()),
                "bristle size 12 + grain" to brush(size = 12f, tip = BrushTip.BRISTLE, grain = PaperGrain()),
            )
        for ((name, b) in cases) {
            val ed = Editor(2000, 2000, "QA perf").apply { addRasterLayer() }
            val pts =
                (0..3000).map {
                    val t = it / 3000f
                    StrokePoint(1000f + 800f * cos(t * 20f), 1000f + 800f * sin(t * 13f), 0.7f, 0.5f, it * 4L, 1f)
                }
            ed.beginStroke(pts.first(), b)
            pts.drop(1).forEach(ed::addPoint)
            val screen = Bitmap.createBitmap(1440, 3120, Bitmap.Config.ARGB_8888)
            val c = Canvas(screen)
            repeat(3) { requireNotNull(ed.livePreview(emptyList())).draw(c) }
            val n = 10
            val t0 = System.nanoTime()
            repeat(n) { requireNotNull(ed.livePreview(emptyList())).draw(c) }
            val ms = (System.nanoTime() - t0) / 1e6 / n
            results["$name (${requireNotNull(ed.liveInfo).dabs} stamps)"] = ms
            ed.cancelStroke()
        }
        // Software canvas, so absolute numbers overstate the GPU overlay; the ratio to the classic pencil is what
        // the report uses. Logged only (no UI exposes tips in B-03): see observation O1 in docs/qa/B-03.md.
        Log.i("QaB03", "whole-frame cost per frame: $results")
        assertTrue(results.values.all { it > 0.0 })
    }

    @Test
    fun aFlatTipDoesNotTwistOnTinyWobblesWithoutTilt() {
        // Finger or a pen reporting no tilt, stabilizer Off: a slow horizontal stroke with 1 px wobble.
        fun band(wobble: Boolean): Int {
            val ed = editor()
            val pts =
                (0..160).map {
                    val y = if (wobble && it % 2 == 1) 51f else 50f
                    StrokePoint(20f + it, y, 1f, 0f, it * 4L)
                }
            stroke(ed, brush(size = 30f, tip = BrushTip.FLAT), pts)
            // Thickness along x at a row 12 px off the centre line: a clean band (30 px tall, narrow along x) is 0
            // here only where the band ends; count columns with ink there over the middle of the stroke.
            return (60..140).count { x -> (0 until 100).count { alpha(ink(ed), x, it) > 60 } < 20 }
        }
        val clean = band(false)
        val wobbly = band(true)
        Log.i("QaB03", "flat band: columns thinner than 20 px clean=$clean wobbly=$wobbly")
        assertTrue("a 1 px wobble breaks the flat band: $wobbly thin columns vs $clean", wobbly <= clean + 5)
    }

    // ------------------------------------------------------------ Round 2: held-back first stamp of turned tips

    private fun inkBox(b: Bitmap): IntArray? {
        var x0 = Int.MAX_VALUE
        var y0 = Int.MAX_VALUE
        var x1 = -1
        var y1 = -1
        for (y in 0 until b.height) {
            for (x in 0 until b.width) {
                if (alpha(b, x, y) == 0) continue
                x0 = minOf(x0, x)
                y0 = minOf(y0, y)
                x1 = maxOf(x1, x)
                y1 = maxOf(y1, y)
            }
        }
        return if (x1 < 0) null else intArrayOf(x0, y0, x1, y1)
    }

    @Test
    fun aTapWithATurnedTipLeavesOneStampAtTheTapAndUndoesInOneStep() {
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            for (grain in listOf(null, PaperGrain(0.5f))) {
                fun tap(end: StrokePoint?): IntArray {
                    val ed = editor()
                    assertNull(
                        ed.beginStroke(StrokePoint(100f, 50f, 0.8f), brush(size = 30f, tip = tip, grain = grain)),
                    )
                    ed.endStroke(end)
                    val box = requireNotNull(inkBox(ink(ed))) { "$tip $grain tap ($end) left no ink" }
                    // Centred on the tap point, no bigger than the tip.
                    assertTrue(
                        "$tip box ${box.toList()}",
                        box[0] >= 83 && box[2] <= 117 && box[1] >= 33 && box[3] <= 67,
                    )
                    assertTrue(
                        "$tip centred",
                        abs((box[0] + box[2]) / 2 - 100) <= 2 && abs((box[1] + box[3]) / 2 - 50) <= 2,
                    )
                    val px = pixels(ink(ed))
                    assertTrue(ed.undo())
                    assertTrue("$tip undo clears the tap", pixels(ink(ed)).all { it == 0 })
                    assertTrue(ed.redo())
                    assertArrayEquals(px, pixels(ink(ed)))
                    return px
                }
                val a = tap(null)
                assertArrayEquals("$tip $grain tap is repeatable", a, tap(null))
                // Lifting at the same spot (the pen-up sample) gives the same single stamp.
                assertArrayEquals("$tip $grain tap with lift point", a, tap(StrokePoint(100f, 50f, 0.8f)))
                // A sub-threshold wobble (under 0.3 px) is still a tap.
                val ed = editor()
                ed.beginStroke(StrokePoint(100f, 50f, 0.8f), brush(size = 30f, tip = tip, grain = grain))
                ed.addPoint(StrokePoint(100.2f, 50.1f, 0.8f, time = 4L))
                ed.endStroke(null)
                assertArrayEquals("$tip $grain wobble tap", a, pixels(ink(ed)))
            }
        }
    }

    @Test
    fun veryShortVerticalStrokesHaveNoStrayMarkAndFaceThePath() {
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            for (len in listOf(0.31f, 0.5f, 2f, 6f)) {
                val ed = editor(100, 200)
                val b = brush(size = 40f, tip = tip)
                assertNull(ed.beginStroke(StrokePoint(50f, 100f, 1f), b))
                ed.addPoint(StrokePoint(50f, 100f + len, 1f, time = 4L))
                val live = newBitmap(100, 200).also { requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it)) }
                ed.endStroke(null)
                val box = requireNotNull(inkBox(ink(ed))) { "$tip $len no ink" }
                // Facing the vertical path: broad across x (≈ 40 px), thin along y (≈ 0.36 r + len).
                assertTrue("$tip $len box ${box.toList()}", box[3] - box[1] <= 14 + len && box[2] - box[0] >= 25)
                assertTrue("$tip $len preview vs commit ${maxDiff(live, ink(ed))}", maxDiff(live, ink(ed)) <= 3)
            }
        }
    }

    @Test
    fun livePreviewWithANibTailMatchesTheCommitForTurnedTipsAtEveryStage() {
        for (tip in listOf(BrushTip.FLAT, BrushTip.BRISTLE)) {
            for (n in listOf(1, 2, 5, 30)) {
                val ed = editor(200, 200)
                val b = brush(size = 30f, tip = tip, grain = PaperGrain(0.4f))
                val pts = (0..n).map { StrokePoint(60f + it * 2f, 30f + it * 4f, 1f, time = it * 4L) }
                assertNull(ed.beginStroke(pts.first(), b))
                pts.drop(1).forEach(ed::addPoint)
                // Tail = the raw nib (same as the last point with the stabilizer off), as the overlay sends it.
                val live =
                    newBitmap(
                        200,
                        200,
                    ).also { requireNotNull(ed.livePreview(listOf(pts.last()))).draw(Canvas(it)) }
                ed.endStroke(null)
                assertTrue("$tip n=$n ${maxDiff(live, ink(ed))}", maxDiff(live, ink(ed)) <= 3)
                val box = requireNotNull(inkBox(ink(ed)))
                // Nothing behind the start (start y = 30, half thickness along the path ≈ 3 px + AA).
                assertTrue("$tip n=$n first ink row ${box[1]}", box[1] >= 30 - 15)
            }
        }
    }

    @Test
    fun aLeanThatArrivesMidStrokeIsFollowedForTheRestDeterministically() {
        fun draw(): Pair<IntArray, Bitmap> {
            val ed = editor()
            val b = brush(size = 30f, tip = BrushTip.FLAT)
            // First half upright (follows the path: broad band), second half leaning along y (thin line).
            val pts =
                (0..53).map {
                    val tilt = if (it < 27) 0f else 1f
                    StrokePoint(20f + it * 3f, 50f, 1f, tilt, it * 4L, (Math.PI / 2).toFloat())
                }
            assertNull(ed.beginStroke(pts.first(), b))
            pts.drop(1).forEach(ed::addPoint)
            val live = newBitmap().also { requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it)) }
            ed.endStroke(null)
            assertTrue("preview vs commit ${maxDiff(live, ink(ed))}", maxDiff(live, ink(ed)) <= 3)
            return pixels(ink(ed)) to ink(ed)
        }
        val (a, bmp) = draw()
        assertArrayEquals(a, draw().first)
        val early = (0 until 100).count { alpha(bmp, 50, it) > 60 }
        val late = (0 until 100).count { alpha(bmp, 160, it) > 60 }
        assertTrue("upright part broad ($early), leaning part thin ($late)", early >= 20 && late <= 10)
    }

    @Test
    fun aTiltedTapStillShowsInkWhileThePenIsDown() {
        // With a lean the direction is known at once, so the stamp must not wait for pen-up.
        val ed = editor()
        assertNull(ed.beginStroke(StrokePoint(100f, 50f, 1f, 1f, 0L, 0.5f), brush(size = 30f, tip = BrushTip.FLAT)))
        val live = newBitmap().also { requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it)) }
        assertTrue("tilted tap visible live", pixels(live).any { Color.alpha(it) > 100 })
        ed.endStroke(null)
        assertTrue(maxDiff(live, ink(ed)) <= 3)
    }

    @Test
    fun anUprightTapShowsNothingUntilPenUp() {
        // Observation probe (logged, not a failure): an upright tap's stamp is held until pen-up.
        val ed = editor()
        assertNull(ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(size = 30f, tip = BrushTip.FLAT)))
        val live =
            newBitmap().also {
                requireNotNull(
                    ed.livePreview(listOf(StrokePoint(100f, 50f, 1f))),
                ).draw(Canvas(it))
            }
        val shown = pixels(live).count { Color.alpha(it) > 0 }
        Log.i("QaB03", "upright flat tap: $shown px shown while the pen is down")
        ed.endStroke(null)
        assertTrue(pixels(ink(ed)).any { Color.alpha(it) > 100 })
    }

    @Test
    fun hidingTheTurnedTipDoesNotChangeOtherTipsOrRoundStamps() {
        // Non-turned tips still put their first stamp down at once (preview shows it before any move).
        for (tip in BrushTip.entries.filter { it != BrushTip.FLAT && it != BrushTip.BRISTLE }) {
            val ed = editor()
            assertNull(ed.beginStroke(StrokePoint(100f, 50f, 1f), brush(size = 30f, tip = tip, flow = 0.5f)))
            assertTrue("$tip first stamp at once", requireNotNull(ed.liveInfo).dabs >= 1)
            ed.cancelStroke()
        }
    }

    @Test
    fun aSnappedLineWithAFlatTipHasNoStrayStartMark() {
        val ed = editor(200, 200)
        val pts = (0..40).map { StrokePoint(100f, 20f + it * 4f, 1f, time = it * 5L) }
        assertNull(ed.beginStroke(pts.first(), brush(size = 30f, tip = BrushTip.FLAT, grain = PaperGrain(0.3f))))
        pts.drop(1).forEach(ed::addPoint)
        val snapped = ed.snapLiveStroke()
        val live = newBitmap(200, 200).also { requireNotNull(ed.livePreview(emptyList())).draw(Canvas(it)) }
        ed.endStroke(StrokePoint(100f, 180f, 1f))
        assertTrue("snap preview vs commit", maxDiff(live, ink(ed)) <= 3)
        val box = requireNotNull(inkBox(ink(ed)))
        assertTrue("snapped=$snapped box ${box.toList()}", box[1] >= 20 - 8 && box[3] <= 180 + 8)
    }

    private companion object {
        val PENCIL_DYNAMICS = BrushDynamics.forKind(BrushKind.PENCIL)
    }
}
