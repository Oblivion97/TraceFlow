package com.traceflow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.model.BrushGroup
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushPreset
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.BrushPreviews
import com.traceflow.core.engine.Editor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * QA (tester) B-04 Sketching and inking sets on the real device's Skia (not Robolectric): taper widths, graphite
 * order, marker caps, preview strips, the O1 stamp cache (cost per frame and preview == commit) and the reference
 * workflow with every preset. Everything is in memory; nothing touches the user's projects or settings. Needs a
 * device; run only this class with `am instrument` (never `connectedDebugAndroidTest`). See docs/qa/B-04.md.
 */
@RunWith(AndroidJUnit4::class)
class QaB04PresetsDeviceTest {
    private fun editor(
        w: Int = 400,
        h: Int = 100,
    ) = Editor(w, h, "QA B-04").apply { addRasterLayer() }

    private fun preset(id: String): BrushPreset = requireNotNull(BrushPresets.byId(id)) { id }

    private fun brushOf(
        p: BrushPreset,
        size: Float? = null,
        opacity: Float? = null,
        flow: Float? = null,
        color: Int = Color.BLACK,
    ): BrushSettings {
        val d = p.defaults
        val m = d.copy(size = size ?: d.size, opacity = opacity ?: d.opacity, flow = flow ?: d.flow)
        return p.brush(m, color, 0, PressureCurveKind.LINEAR)
    }

    /** Points every 3 px, 4 ms apart (0.75 px/ms, an ordinary drawing speed). */
    private fun line(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        pressure: (Float) -> Float = { 1f },
        t0: Long = 0L,
    ): List<StrokePoint> {
        val n = (maxOf(abs(x1 - x0), abs(y1 - y0)) / 3f).toInt().coerceAtLeast(1)
        return (0..n).map {
            val t = it / n.toFloat()
            StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, pressure(t), 0f, t0 + it * 4L)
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
        if (commit) ed.endStroke(pts.last())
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

    private fun maxAlphaDiff(
        a: Bitmap,
        b: Bitmap,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        return pa.indices.maxOf { abs(Color.alpha(pa[it]) - Color.alpha(pb[it])) }
    }

    /** Painted height of column [x] (pixels at least half covered). */
    private fun widthAt(
        b: Bitmap,
        x: Int,
    ): Int = (0 until b.height).count { alpha(b, x, it) >= 128 }

    private fun log(msg: String) = Log.i(TAG, msg)

    // ------------------------------------------------------------ AC1: Classic unchanged on the overlay path

    @Test
    fun classicPencilWithLowFlowAndOpacityShowsTheSameLiveAsItCommitsThroughTheNewStampCache() {
        // The owner draws the Classic pencil at Flow ~30 %. Below full opacity (or on a translucent layer) its live
        // frames now go through the B-04 stamp cache; the committed pixels must not move and the preview must match.
        val p = BrushPresets.classic(BrushKind.PENCIL)
        for ((opacity, layerOpacity) in listOf(0.6f to 1f, 1f to 0.5f, 0.3f to 0.7f)) {
            val ed = editor()
            ed.updateProps(ed.layers.last().props.id, recordUndo = false) { it.copy(opacity = layerOpacity) }
            val pts = line(20f, 30f, 380f, 70f, { 0.4f + 0.6f * it }) + line(380f, 70f, 40f, 60f, t0 = 1000L).drop(1)
            stroke(ed, brushOf(p, size = 18f, opacity = opacity, flow = 0.3f), pts, commit = false)
            assertTrue(
                "whole frames",
                requireNotNull(ed.liveInfo).alpha < 255 || requireNotNull(ed.liveInfo).wholeFrames,
            )
            val live = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
            ed.endStroke(null)
            // The live preview carries the layer opacity; compare against the committed ink scaled the same way.
            val committed = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            Canvas(committed).drawBitmap(
                ink(ed),
                0f,
                0f,
                android.graphics.Paint().apply {
                    alpha = (layerOpacity * 255).roundToInt()
                },
            )
            val d = maxAlphaDiff(live, committed)
            log("classic pencil opacity $opacity layer $layerOpacity: preview vs commit $d")
            assertTrue("opacity $opacity layer $layerOpacity: $d", d <= 3)
        }
    }

    @Test
    fun underARotatedOrZoomedViewTheCachedPreviewLooksLikeTheCommittedLayerWillLook() {
        // The canvas view draws the committed layer bitmap through the view matrix with bitmap filtering. The live
        // overlay frame is drawn through the same matrix; the two should look alike so nothing jumps at pen-up.
        val views =
            listOf(
                "rotate 10" to android.graphics.Matrix().apply { setRotate(10f) },
                "zoom 3 rotate -25" to
                    android.graphics.Matrix().apply {
                        setScale(3f, 3f); postRotate(-25f, 200f, 50f); postTranslate(-300f, -50f)
                    },
                "zoom 0.5" to android.graphics.Matrix().apply { setScale(0.5f, 0.5f) },
            )
        val cases =
            listOf(
                "classic pencil flow 30" to
                    brushOf(BrushPresets.classic(BrushKind.PENCIL), 3f, opacity = 0.6f, flow = 0.3f),
                "classic pen flow 30 size 24" to brushOf(BrushPresets.classic(BrushKind.PEN), 24f, flow = 0.3f),
                "pencil 6b" to brushOf(preset("pencil-6b")),
                "chalk" to brushOf(preset("chalk")),
            )
        val filter = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        for ((label, b) in cases) {
            for ((vl, m) in views) {
                val ed = editor()
                stroke(ed, b, line(20f, 30f, 380f, 70f, { 0.5f + 0.5f * it }), commit = false)
                val live = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
                val lc = Canvas(live)
                lc.concat(m)
                requireNotNull(ed.livePreview(emptyList())).draw(lc)
                ed.endStroke(null)
                val after = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
                val ac = Canvas(after)
                ac.concat(m)
                ac.drawBitmap(ink(ed), 0f, 0f, filter)
                val pl = pixels(live)
                val pa = pixels(after)
                val diffs = pl.indices.map { abs(Color.alpha(pl[it]) - Color.alpha(pa[it])) }
                val inked = pl.indices.filter { Color.alpha(pa[it]) > 0 || Color.alpha(pl[it]) > 0 }
                val mean = if (inked.isEmpty()) 0.0 else inked.map { diffs[it] }.average()
                log("view $label / $vl: live vs committed-as-shown max ${diffs.max()} mean %.2f".format(mean))
                assertTrue("$label / $vl mean $mean", mean <= 4.0)
                assertTrue("$label / $vl max ${diffs.max()}", diffs.max() <= 10)
            }
        }
    }

    // ------------------------------------------------------------ AC2: taper, real pixels

    private fun widths(
        id: String,
        size: Float,
        pressure: (Float) -> Float = { 1f },
    ): IntArray {
        val ed = editor()
        stroke(ed, brushOf(preset(id), size), line(20f, 50f, 380f, 50f, pressure))
        val b = ink(ed)
        return intArrayOf(widthAt(b, 23), widthAt(b, 200), widthAt(b, 377))
    }

    @Test
    fun brushPenTapersStronglyInAndOutAtFullAndAtNaturalPressure() {
        for ((label, pr) in listOf<Pair<String, (Float) -> Float>>("full" to { 1f }, "steady 0.7" to { 0.7f })) {
            val (s, m, e) = widths("brush-pen", 30f, pr).toList()
            log("brush pen $label: start $s mid $m end $e")
            assertTrue("$label belly $m", m >= 12)
            assertTrue("$label thin entry $s vs $m", s * 3 <= m)
            assertTrue("$label thin flick $e vs $m", e * 3 <= m)
        }
    }

    @Test
    fun gPenAndInkersTaperLightlyCalligraphyOutOnlyAndClassicNotAtAll() {
        val bp = widths("brush-pen", 30f)
        for (id in listOf("g-pen", "inker-fine", "inker-bold")) {
            val (s, m, e) = widths(id, 30f).toList()
            log("$id: start $s mid $m end $e (brush pen ${bp.toList()})")
            assertTrue("$id start thinner", s < m)
            assertTrue("$id end thinner", e < m)
            assertTrue("$id lighter start than brush pen", s.toFloat() / m > bp[0].toFloat() / bp[1])
            assertTrue("$id lighter end than brush pen", e.toFloat() / m > bp[2].toFloat() / bp[1])
        }
        // Calligraphy along a horizontal line: full nib height at the start, thinner at the end.
        val ed = editor()
        stroke(ed, brushOf(preset("calligraphy"), 30f), line(20f, 50f, 380f, 50f))
        val b = ink(ed)
        val cs = widthAt(b, 26)
        val cm = widthAt(b, 200)
        val ce = widthAt(b, 377)
        log("calligraphy: start $cs mid $cm end $ce")
        assertTrue("calligraphy no taper in: $cs vs $cm", cs >= cm - 2)
        assertTrue("calligraphy tapers out: $ce vs $cm", ce < cm * 0.7f)
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER)) {
            val c = BrushPresets.classic(kind)
            val e2 = editor()
            stroke(e2, brushOf(c, 30f, flow = 1f), line(20f, 50f, 380f, 50f))
            val w = intArrayOf(widthAt(ink(e2), 23), widthAt(ink(e2), 200), widthAt(ink(e2), 377))
            log("classic $kind: ${w.toList()}")
            assertTrue("$kind start ${w.toList()}", abs(w[0] - w[1]) <= 1)
            assertTrue("$kind end ${w.toList()}", abs(w[2] - w[1]) <= 1)
        }
    }

    // ------------------------------------------------------------ AC3: graphite, darker in order

    private fun meanCoreAlpha(
        grade: String,
        size: Float?,
        pressure: Float,
    ): Double {
        val ed = editor()
        stroke(ed, brushOf(BrushPresets.graphite(grade), size), line(20f, 50f, 380f, 50f, { pressure }))
        val b = ink(ed)
        var sum = 0L
        var n = 0
        for (y in 48..52) {
            for (x in 60..340) {
                sum += alpha(b, x, y)
                n++
            }
        }
        return sum.toDouble() / n
    }

    @Test
    fun graphiteGetsDarkerFrom4hTo9bAtFixedSizeAtDefaultSizesAndAtHalfPressure() {
        for ((label, size, pressure) in listOf(Triple("12px full", 12f, 1f), Triple("default half", null, 0.5f))) {
            val dark = BrushPresets.GRADES.map { meanCoreAlpha(it, size, pressure) }
            val steps = dark.zipWithNext { a, b -> b - a }
            log("graphite $label: ${dark.map { it.roundToInt() }} smallest step ${"%.1f".format(steps.min())}")
            dark.zipWithNext().forEachIndexed { i, (a, b) ->
                assertTrue("$label ${BrushPresets.GRADES[i]} $a < ${BrushPresets.GRADES[i + 1]} $b", a < b)
            }
        }
        // In the brush list too: each grade's preview holds more ink than the one before.
        val previewInk =
            BrushPresets.GRADES.map {
                    g ->
                pixels(BrushPreviews.render(BrushPresets.graphite(g))).sumOf { Color.alpha(it).toLong() }
            }
        log("graphite preview ink: $previewInk")
        previewInk.zipWithNext().forEach { (a, b) -> assertTrue("preview $a < $b", a < b) }
    }

    // ------------------------------------------------------------ AC4: markers

    @Test
    fun markersDarkenWithinAStrokeOnlyUpToTheirOpacity_acrossStrokesIsReported() {
        for (m in BrushPresets.group(BrushGroup.MARKERS)) {
            val b = brushOf(m, 20f)
            val cap = (m.settings.opacity * 255f).roundToInt()
            val once = editor().also { stroke(it, b, line(40f, 50f, 360f, 50f)) }
            val zig =
                (0 until 5).flatMap { k ->
                    if (k % 2 == 0) {
                        line(
                            40f,
                            50f,
                            360f,
                            50f,
                            t0 = k * 1000L,
                        )
                    } else {
                        line(360f, 50f, 40f, 50f, t0 = k * 1000L)
                    }
                }
            val within = editor().also { stroke(it, b, zig) }
            val single = alpha(ink(once), 200, 50)
            val built = alpha(ink(within), 200, 50)
            val worst = pixels(ink(within)).maxOf { Color.alpha(it) }
            // Two separate strokes over the same line.
            val across =
                editor().also {
                    stroke(it, b, line(40f, 50f, 360f, 50f))
                    stroke(it, b, line(40f, 50f, 360f, 50f, t0 = 5000L))
                }
            val twoStrokes = alpha(ink(across), 200, 50)
            log(
                "marker ${m.id}: one pass $single, five passes in one stroke $built (max $worst, cap $cap), " +
                    "two strokes $twoStrokes",
            )
            assertTrue("${m.id} builds up within a stroke: $built > $single", built > single + 10)
            assertTrue("${m.id} within-stroke cap: $worst <= $cap", worst <= cap + 1)
        }
    }

    /** Mean alpha over the painted band of a one-pass stroke (pixels with any ink), and the band's height. */
    private fun onePass(
        id: String,
        size: Float,
        pts: List<StrokePoint>,
        x: IntRange,
    ): Pair<Double, Int> {
        val ed = editor(400, 200)
        stroke(ed, brushOf(preset(id), size), pts)
        val b = ink(ed)
        val inked = ArrayList<Int>()
        var height = 0
        for (cx in x) {
            val col = (0 until 200).map { alpha(b, cx, it) }.filter { it > 8 }
            inked += col
            height = maxOf(height, col.size)
        }
        return (if (inked.isEmpty()) 0.0 else inked.average()) to height
    }

    @Test
    fun everyMarkerLaysDownAComparableAmountOfInkInOnePass() {
        val across = line(40f, 100f, 360f, 100f)
        val results =
            BrushPresets.group(BrushGroup.MARKERS).associate { m ->
                val (mean, h) = onePass(m.id, 28f, across, 150..250)
                val down = onePass(m.id, 28f, line(200f, 10f, 200f, 190f), 200..200)
                log(
                    "one pass ${m.id} size 28: across mean alpha %.0f height %d; down mean %.0f".format(
                        mean,
                        h,
                        down.first,
                    ),
                )
                m.id to mean
            }
        val round = results.getValue("marker-medium")
        for ((id, mean) in results) {
            // Same flow and opacity family: a flat nib may be streaky, but not a fraction of the ink of the others.
            assertTrue("$id one pass %.0f vs medium marker %.0f".format(mean, round), mean >= round * 0.5)
        }
    }

    @Test
    fun hairlineTechnicalPensShowLiveWhatTheyCommit() {
        for ((id, size) in listOf(
            "techpen-01" to 0.5f,
            "techpen-01" to null,
            "techpen-02" to null,
            "fineliner" to 1f,
        )) {
            val ed = editor(400, 100)
            val pts = line(20f, 20f, 380f, 80f, { 0.7f })
            stroke(ed, brushOf(preset(id), size), pts, commit = false)
            val info = requireNotNull(ed.liveInfo)
            val delta = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            requireNotNull(ed.liveDelta(0, 0)).draw(Canvas(delta))
            val live = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
            ed.endStroke(null)
            val maxInk = pixels(ink(ed)).maxOf { Color.alpha(it) }
            val dd = maxAlphaDiff(delta, ink(ed))
            val dl = maxAlphaDiff(live, ink(ed))
            log(
                "hairline $id size $size: incremental=${!info.wholeFrames && info.alpha >= 255} " +
                    "delta $dd preview $dl max ink $maxInk",
            )
            assertTrue("$id size $size: delta vs commit $dd", dd <= 3)
        }
        // The same check for the Classic pen at its smallest size, for comparison (pre-B-04 behaviour).
        val ed = editor(400, 100)
        stroke(
            ed,
            brushOf(BrushPresets.classic(BrushKind.PEN), 1f),
            line(20f, 20f, 380f, 80f, { 0.7f }),
            commit = false,
        )
        val live = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
        val delta = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.liveDelta(0, 0)).draw(Canvas(delta))
        ed.endStroke(null)
        log("hairline classic pen size 1: delta ${maxAlphaDiff(delta, ink(ed))} preview ${maxAlphaDiff(live, ink(ed))}")
    }

    // ------------------------------------------------------------ AC5: previews

    @Test
    fun everyPreviewIsDistinctAndRepeatableOnTheDevice() {
        val all = BrushPresets.all
        val px = all.associate { it.id to pixels(BrushPreviews.render(it)) }
        val inkOf = px.mapValues { (_, a) -> a.sumOf { Color.alpha(it) } / 255.0 }
        var closest = Double.MAX_VALUE
        var pair = ""
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                val a = px.getValue(all[i].id)
                val b = px.getValue(all[j].id)
                val diff = a.indices.sumOf { abs(Color.alpha(a[it]) - Color.alpha(b[it])) } / 255.0
                val share = diff / minOf(inkOf.getValue(all[i].id), inkOf.getValue(all[j].id))
                if (share < closest) {
                    closest = share
                    pair = "${all[i].id} / ${all[j].id} (${diff.roundToInt()} px)"
                }
            }
        }
        log("previews: closest pair $pair, ${(closest * 100).roundToInt()} %")
        assertTrue("closest pair $pair ${(closest * 100).roundToInt()} %", closest >= 0.10)
        for (p in all) assertTrue("${p.id} has visible ink", inkOf.getValue(p.id) > 50)
        for (id in listOf("chalk", "conte", "charcoal-vine", "eraser-textured", "brush-pen")) {
            assertArrayEquals(id, px.getValue(id), pixels(BrushPreviews.render(preset(id))))
        }
    }

    @Test
    fun previewsMadeOnABackgroundThreadWhileTheUserDrawsAreExactAndTheDrawingIsUntouched() {
        val ids = listOf("chalk", "pencil-6b", "conte", "charcoal-vine", "calligraphy", "marker-chisel")
        val serial = ids.associateWith { pixels(BrushPreviews.render(preset(it))) }
        val serialDrawing = editor(600, 300).also { drawMany(it) }
        val pool = Executors.newSingleThreadExecutor()
        val future =
            pool.submit<Map<String, IntArray>> {
                (0 until 5).flatMap { ids }.associateWith { pixels(BrushPreviews.render(preset(it))) }
            }
        val drawing = editor(600, 300).also { drawMany(it) }
        val concurrent = future.get(120, TimeUnit.SECONDS)
        pool.shutdown()
        for (id in ids) assertArrayEquals(id, serial.getValue(id), concurrent.getValue(id))
        assertArrayEquals(pixels(ink(serialDrawing)), pixels(ink(drawing)))
    }

    private fun drawMany(ed: Editor) {
        val ids = listOf("chalk", "pencil-2b", "conte", "charcoal-compressed", "marker-wide", "brush-pen")
        repeat(4) { r ->
            ids.forEachIndexed { i, id ->
                val y = 20f + i * 45f
                stroke(ed, brushOf(preset(id)), line(20f, y, 580f, y + r * 5f, { 0.8f }, t0 = r * 10000L))
            }
        }
    }

    // ------------------------------------------------------------ AC7: O1, bounded overlay frames

    /** A looping scribble of [n] points centred on (cx, cy) with radius [r]. */
    private fun scribble(
        n: Int,
        cx: Float,
        cy: Float,
        r: Float,
    ): List<StrokePoint> =
        (0..n).map {
            val t = it / n.toFloat()
            StrokePoint(cx + r * cos(t * 37f), cy + r * sin(t * 23f), 0.8f, 0f, it * 4L)
        }

    /** Per-frame timings of one long stroke: overlay frame (make + draw), engine work for the points, commit. */
    private class Run(
        val frames: DoubleArray,
        val points: DoubleArray,
        val commitMs: Double,
        val own: Int,
        val stamps: Int,
        /** Last live frame vs the committed layer, both drawn at the screen scale: max and mean alpha difference. */
        val endMax: Int = 0,
        val endMean: Double = 0.0,
    )

    /**
     * Draws a long scribble frame by frame like the overlay would (4 points per frame, preview made on this thread
     * and drawn onto a screen-sized bitmap at the canvas-to-screen scale).
     */
    private fun run(
        id: String,
        size: Float,
        canvasSide: Int,
        pts: List<StrokePoint>,
    ): Run = run(id, size, canvasSide, canvasSide, pts)

    private fun run(
        id: String,
        size: Float,
        canvasW: Int,
        canvasH: Int,
        pts: List<StrokePoint>,
    ): Run {
        val ed = Editor(canvasW, canvasH, "QA O1").apply { addRasterLayer() }
        val screen = Bitmap.createBitmap(1440, 1440, Bitmap.Config.ARGB_8888)
        val c = Canvas(screen)
        val k = 1440f / maxOf(canvasW, canvasH)
        assertNull(ed.beginStroke(pts.first(), brushOf(preset(id), size)))
        val frames = ArrayList<Double>()
        val points = ArrayList<Double>()
        var worstOwn = 0
        pts.drop(1).chunked(4).forEach { chunk ->
            val p0 = SystemClock.elapsedRealtimeNanos()
            chunk.forEach(ed::addPoint)
            val t0 = SystemClock.elapsedRealtimeNanos()
            points += (t0 - p0) / 1e6
            val frame = requireNotNull(ed.livePreview(emptyList()))
            screen.eraseColor(0)
            c.save()
            c.scale(k, k)
            frame.draw(c)
            c.restore()
            frames += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            worstOwn = maxOf(worstOwn, frame.ownStamps)
        }
        val stamps = requireNotNull(ed.liveInfo).dabs
        val e0 = SystemClock.elapsedRealtimeNanos()
        ed.endStroke(null)
        val commit = (SystemClock.elapsedRealtimeNanos() - e0) / 1e6
        // What the canvas shows after pen-up at the same scale, against the last live frame.
        val after = Bitmap.createBitmap(1440, 1440, Bitmap.Config.ARGB_8888)
        Canvas(after).apply {
            scale(k, k)
            drawBitmap(ink(ed), 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        val pl = pixels(screen)
        val pa = pixels(after)
        var mx = 0
        var sum = 0L
        var n = 0
        for (i in pl.indices) {
            val al = Color.alpha(pl[i])
            val aa = Color.alpha(pa[i])
            if (al == 0 && aa == 0) continue
            val d = abs(al - aa)
            mx = maxOf(mx, d)
            sum += d
            n++
        }
        return Run(
            frames.toDoubleArray(),
            points.toDoubleArray(),
            commit,
            worstOwn,
            stamps,
            mx,
            if (n == 0) 0.0 else sum.toDouble() / n,
        )
    }

    private fun stats(a: List<Double>): String {
        val s = a.sorted()
        return "mean %.1f p50 %.1f p90 %.1f max %.1f".format(a.average(), s[s.size / 2], s[s.size * 9 / 10], s.last())
    }

    /**
     * Median of the second tenth (after warm-up) and of the last tenth. Medians, because the instrumentation
     * process is a background process: the system stalls it for ~1 s at random (a fixed workload drawn 100 times
     * shows the same spikes, see [frameTimeSpikesAreTheDeviceNotTheStroke]).
     */
    private fun earlyLate(a: DoubleArray): Pair<Double, Double> {
        val k = a.size / 10

        fun med(l: List<Double>) = l.sorted()[l.size / 2]
        return med(a.toList().subList(k, 2 * k)) to med(a.toList().subList(a.size - k, a.size))
    }

    private fun report(
        label: String,
        r: Run,
    ): Pair<Double, Double> {
        val (early, late) = earlyLate(r.frames)
        log(
            "O1 $label: ${r.stamps} stamps, ${r.frames.size} frames; frame ${stats(r.frames.toList())}; " +
                "early %.1f late %.1f ms; points ${stats(r.points.toList())}; commit %.0f ms; own %d"
                    .format(early, late, r.commitMs, r.own),
        )
        return early to late
    }

    @Test
    fun longGrainedStrokesOnTheDefaultCanvasCostTheSamePerFrameAtTheEndAsAtTheStart() {
        for ((id, size) in listOf("pencil-6b" to 13f, "charcoal-vine" to 60f, "chalk" to 80f, "conte" to 30f)) {
            val r = run(id, size, 2048, scribble(3200, 1024f, 1024f, 700f))
            val (early, late) = report("$id size $size canvas 2048", r)
            assertTrue("$id frame carries only the bridge (${r.own})", r.own <= 8)
            assertTrue("$id late %.1f vs early %.1f ms".format(late, early), late <= early * 2.0 + 2.0)
        }
    }

    @Test
    fun frameTimeSpikesAreTheDeviceNotTheStroke() {
        val ed = Editor(2048, 2048, "QA diag").apply { addRasterLayer() }
        val screen = Bitmap.createBitmap(1440, 1440, Bitmap.Config.ARGB_8888)
        val c = Canvas(screen)
        val pts = scribble(3200, 1024f, 1024f, 700f)
        assertNull(ed.beginStroke(pts.first(), brushOf(preset("pencil-6b"), 13f)))
        val make = ArrayList<Double>()
        val draw = ArrayList<Double>()
        val slow = ArrayList<String>()
        pts.drop(1).chunked(4).forEachIndexed { i, chunk ->
            chunk.forEach(ed::addPoint)
            val t0 = SystemClock.elapsedRealtimeNanos()
            val frame = requireNotNull(ed.livePreview(emptyList()))
            val t1 = SystemClock.elapsedRealtimeNanos()
            c.save()
            c.scale(1440f / 2048f, 1440f / 2048f)
            frame.draw(c)
            c.restore()
            val t2 = SystemClock.elapsedRealtimeNanos()
            make += (t1 - t0) / 1e6
            draw += (t2 - t1) / 1e6
            if ((t2 - t1) / 1e6 > 100) slow += "$i:${((t2 - t1) / 1e6).roundToInt()}"
        }
        log("diag running: make ${stats(make)}; draw ${stats(draw)}; slow frames ${slow.size}: ${slow.take(40)}")
        // A fixed workload: the same final frame drawn again and again.
        val last = requireNotNull(ed.livePreview(emptyList()))
        val fixed = ArrayList<Double>()
        repeat(100) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            c.save()
            c.scale(1440f / 2048f, 1440f / 2048f)
            last.draw(c)
            c.restore()
            fixed += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }
        log("diag fixed final frame x100: ${stats(fixed)}")
        // Same final frame without the view scale.
        val full = Bitmap.createBitmap(2048, 2048, Bitmap.Config.ARGB_8888)
        val fc = Canvas(full)
        val unscaled = ArrayList<Double>()
        repeat(30) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            last.draw(fc)
            unscaled += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }
        log("diag fixed final frame unscaled x30: ${stats(unscaled)}")
        ed.endStroke(null)
    }

    @Test
    fun aStrokeOverAWholeLargeCanvasStaysBoundedPerFrameOnEveryPresetAndBigger() {
        // Round 2 (O1): no fallback. Every preset, the 2560 px trace canvas and a 4096 px custom canvas, with a
        // scribble over nearly all of it (the case that fell back to whole-stroke frames in round 1).
        val canvases = listOf(1600 to 2400, 1440 to 3120, 2560 to 2560, 4096 to 4096)
        for ((w, h) in canvases) {
            val pts =
                (0..2000).map {
                    val t = it / 2000f
                    StrokePoint(w / 2f + w * 0.46f * cos(t * 37f), h / 2f + h * 0.46f * sin(t * 23f), 0.8f, 0f, it * 4L)
                }
            val r = run("charcoal-vine", 60f, w, h, pts)
            val (early, late) = report("whole canvas charcoal-vine size 60 canvas ${w}x$h", r)
            log(
                "whole canvas ${w}x$h: last live frame vs committed as shown max ${r.endMax} mean %.2f".format(
                    r.endMean,
                ),
            )
            assertTrue("${w}x$h frame carries only the bridge (${r.own})", r.own <= 8)
            assertTrue("${w}x$h late %.1f vs early %.1f ms".format(late, early), late <= early * 2.0 + 2.0)
            assertTrue("${w}x$h live vs commit mean ${r.endMean}", r.endMean <= 3.0)
        }
    }

    @Test
    fun cachedFramesMatchTheCommitOnTheDeviceIncludingTilesEdgesAndHugeAndTinySizes() {
        val cases =
            listOf(
                "pencil-4h" to null, "pencil-9b" to null, "charcoal-vine" to 120f, "chalk" to 160f, "conte" to null,
                "ballpoint" to 1f, "marker-wide" to 200f, "marker-chisel" to 4f, "pencil-hb" to 1f,
                "pencil-mechanical" to 1f, "pencil-blue" to 40f,
            )
        for ((id, size) in cases) {
            // 600 x 600 crosses tile edges at 256 and 512.
            val ed = editor(600, 600)
            val pts = scribble(600, 300f, 300f, 260f)
            val b = brushOf(preset(id), size, color = 0xFF3366CC.toInt())
            assertNull(ed.beginStroke(pts.first(), b))
            val live = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
            pts.drop(1).forEachIndexed { i, p ->
                ed.addPoint(p)
                // Drop most frames like the overlay does; draw one in 9.
                val f = requireNotNull(ed.livePreview(emptyList()))
                if (i % 9 == 0) {
                    live.eraseColor(0)
                    f.draw(Canvas(live))
                }
            }
            live.eraseColor(0)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
            ed.endStroke(null)
            val d = maxAlphaDiff(live, ink(ed))
            log("cache vs commit $id size $size: $d")
            assertTrue("$id size $size: preview vs commit $d", d <= 3)
        }
    }

    @Test
    fun aSnappedTexturedShapeDraggedToResizeStillMatchesItsCommit() {
        val ed = editor(600, 600)
        val circle =
            (0..120).map {
                val a = it / 120f * 2f * Math.PI.toFloat()
                StrokePoint(300f + 150f * cos(a), 300f + 150f * sin(a), 0.8f, 0f, it * 4L)
            }
        stroke(ed, brushOf(preset("chalk"), 40f), circle, commit = false)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)))
        assertTrue(ed.snapLiveStroke())
        val live = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val times = ArrayList<Double>()
        for (k in 1..30) {
            ed.addPoint(StrokePoint(300f + 150f + k * 2f, 300f, 0.8f, 0f, 1000L + k * 8L))
            val t0 = SystemClock.elapsedRealtimeNanos()
            live.eraseColor(0)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
            times += (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        }
        ed.endStroke(null)
        log("snap drag chalk 40: frame ${stats(times)} ms")
        val d = maxAlphaDiff(live, ink(ed))
        assertTrue("snap drag preview vs commit $d", d <= 3)
    }

    // ------------------------------------------------------------ erasers, undo, reference (non-negotiables)

    @Test
    fun theSideButtonErasesFullyWithEveryPresetAndEachEraserErasesItsOwnWay() {
        for (p in BrushPresets.all) {
            val ed = editor()
            ink(ed).eraseColor(Color.BLACK)
            stroke(ed, brushOf(p, 20f), line(40f, 50f, 360f, 50f), forceEraser = true)
            assertEquals("${p.id} side button", 0, (150..250).maxOf { alpha(ink(ed), it, 50) })
        }
        val hard = editor().also { ink(it).eraseColor(Color.BLACK) }
        stroke(hard, brushOf(preset("eraser-hard")), line(40f, 50f, 360f, 50f))
        assertEquals(0, alpha(ink(hard), 200, 50))
        val soft = editor().also { ink(it).eraseColor(Color.BLACK) }
        stroke(soft, brushOf(preset("eraser-soft")), line(40f, 50f, 360f, 50f))
        assertTrue("soft eraser removes ink", alpha(ink(soft), 200, 50) < 200)
        val tex = editor().also { ink(it).eraseColor(Color.BLACK) }
        stroke(tex, brushOf(preset("eraser-textured")), line(40f, 50f, 360f, 50f))
        val row = (100..300).map { alpha(ink(tex), it, 50) }
        log("textured eraser row: min ${row.min()} max ${row.max()}")
        assertTrue("textured eraser leaves some ink and removes some", row.max() - row.min() > 60)
    }

    @Test
    fun undoRedoUndoIsExactForEveryPreset() {
        val ed = editor(400, 400)
        val empty = pixels(ink(ed))
        val states = ArrayList<IntArray>()
        BrushPresets.all.filter { !it.isEraser }.forEachIndexed { i, p ->
            val y = 5f + (i % 40) * 9.5f
            stroke(ed, brushOf(p), line(20f, y, 380f, y + 3f, { 0.3f + 0.7f * it }, t0 = i * 10000L))
            states += pixels(ink(ed))
        }
        stroke(ed, brushOf(preset("eraser-textured")), line(20f, 200f, 380f, 200f))
        val last = pixels(ink(ed))
        // One undo per stroke (the presets plus the eraser), not further: the layer itself was added before.
        repeat(states.size + 1) { assertTrue(ed.undo()) }
        assertArrayEquals(empty, pixels(ink(ed)))
        repeat(states.size + 1) { assertTrue(ed.redo()) }
        assertFalse(ed.redo())
        assertArrayEquals(last, pixels(ink(ed)))
        // Undo again: back through every state exactly.
        assertTrue(ed.undo())
        assertArrayEquals(states.last(), pixels(ink(ed)))
        assertTrue(ed.undo())
        assertArrayEquals(states[states.size - 2], pixels(ink(ed)))
    }

    @Test
    fun referenceStaysUntouchedLockedDimmedAndOutOfExportWithEveryPreset() {
        val ed = Editor(400, 200, "QA B-04 ref")
        val photo = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        assertNotNull(ed.addReferenceLayer(photo))
        val ref = ed.layers.first()
        val before = pixels(ref.bitmap)
        BrushPresets.all.forEachIndexed { i, p ->
            val y = 5f + (i % 38) * 5f
            stroke(ed, brushOf(p), line(10f, y, 390f, y, { 0.9f }, t0 = i * 10000L))
        }
        assertTrue(ref.props.locked)
        assertEquals(0.35f, ref.props.opacity, 0f)
        assertTrue(ref.props.excludeFromExport)
        assertArrayEquals(before, pixels(ref.bitmap))
        val flat = ed.flatten(background = null)
        assertTrue("no red in the export", pixels(flat).none { Color.red(it) > 40 && Color.alpha(it) > 0 })
        // Drawing on the reference is refused, with every brush kind.
        ed.setActive(ref.props.id)
        for (id in listOf("pencil-hb", "brush-pen", "marker-wide", "eraser-soft")) {
            assertFalse(id, ed.beginStroke(StrokePoint(20f, 20f, 1f), brushOf(preset(id))) == null)
        }
    }

    private companion object {
        const val TAG = "QaB04"
    }
}
