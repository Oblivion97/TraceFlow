package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.PaperTexture
import com.traceflow.core.domain.TipReach
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushPreset
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.StrokePoint
import com.traceflow.core.engine.TestPixels.pixels
import com.traceflow.core.engine.TestPixels.solid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/** B-04: the sketching and inking sets in real pixels — taper, graphite grades, markers, erasers, previews. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresetStrokeTest {
    private val holes = PaperTexture.holes()

    private fun editor(
        w: Int = 400,
        h: Int = 100,
    ) = Editor(w, h, "Presets").apply { addRasterLayer() }

    private fun ink(ed: Editor) = ed.layers.last().bitmap

    private fun preset(id: String) = requireNotNull(BrushPresets.byId(id)) { id }

    /** [p] as the app draws with it, in black, stabilizer off, optionally at another size. */
    private fun brushOf(
        p: BrushPreset,
        size: Float? = null,
    ): BrushSettings {
        val m = p.defaults.let { if (size != null) it.copy(size = size) else it }
        return p.brush(m, Color.BLACK, 0, PressureCurveKind.LINEAR)
    }

    /** A stroke through [pts], 2 ms apart (slow, so speed thinning stays out of it). */
    private fun stroke(
        ed: Editor,
        b: BrushSettings,
        pts: List<Pair<Float, Float>>,
        pressure: Float = 1f,
        tilt: Float = 0f,
        azimuth: Float = 0f,
        commit: Boolean = true,
        forceEraser: Boolean = false,
    ) {
        fun pt(
            i: Int,
            p: Pair<Float, Float>,
        ) = StrokePoint(p.first, p.second, pressure, tilt, 1000L + i * 2L, azimuth)
        assertEquals(null, ed.beginStroke(pt(0, pts.first()), b, forceEraser))
        pts.forEachIndexed { i, p -> if (i > 0) ed.addPoint(pt(i, p)) }
        if (commit) ed.endStroke(pt(pts.size - 1, pts.last()))
    }

    /** Points every 3 px from (x0, y0) to (x1, y1). */
    private fun line(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
    ): List<Pair<Float, Float>> {
        val n = (maxOf(abs(x1 - x0), abs(y1 - y0)) / 3f).toInt().coerceAtLeast(1)
        return (0..n).map { x0 + (x1 - x0) * it / n to y0 + (y1 - y0) * it / n }
    }

    private fun alpha(
        b: Bitmap,
        x: Int,
        y: Int,
    ) = Color.alpha(b.getPixel(x, y))

    /** Painted height of column [x] (pixels at least half covered). */
    private fun widthAt(
        b: Bitmap,
        x: Int,
    ): Int = (0 until b.height).count { alpha(b, x, it) >= 128 }

    private fun maxAlphaDiff(
        a: Bitmap,
        b: Bitmap,
    ): Int {
        val pa = pixels(a)
        val pb = pixels(b)
        return pa.indices.maxOf { abs(Color.alpha(pa[it]) - Color.alpha(pb[it])) }
    }

    private fun inked(b: Bitmap) = pixels(b).count { Color.alpha(it) > 40 }

    // ------------------------------------------------------------ AC1: the set, Classic exactly as before

    @Test
    fun `the Classic brushes and the Hard eraser draw exactly like today's brushes`() {
        for (kind in BrushKind.entries) {
            val p = BrushPresets.classic(kind)
            val size = AppSettings.DEFAULT_BRUSH_SIZES.getValue(kind)
            assertEquals(BrushSettings(kind = kind, size = size), p.settings)
            for ((pressure, flow) in listOf(1f to 1f, 0.4f to 0.35f)) {
                val today = BrushSettings(kind = kind, size = size, color = Color.BLACK, flow = flow, stabilizer = 0)
                val viaPreset = p.brush(p.defaults.copy(flow = flow), Color.BLACK, 0, PressureCurveKind.LINEAR)
                val a = editor().also { if (kind == BrushKind.ERASER) ink(it).eraseColor(Color.BLACK) }
                val b = editor().also { if (kind == BrushKind.ERASER) ink(it).eraseColor(Color.BLACK) }
                stroke(a, today, line(30f, 30f, 370f, 70f), pressure)
                stroke(b, viaPreset, line(30f, 30f, 370f, 70f), pressure)
                assertArrayEquals("$kind $pressure $flow", pixels(ink(a)), pixels(ink(b)))
            }
        }
    }

    // ------------------------------------------------------------ AC2: taper

    private fun taperWidths(
        p: BrushPreset,
        size: Float = 30f,
    ): Triple<Int, Int, Int> {
        val ed = editor()
        stroke(ed, brushOf(p, size), line(20f, 50f, 380f, 50f))
        return Triple(widthAt(ink(ed), 22), widthAt(ink(ed), 200), widthAt(ink(ed), 378))
    }

    @Test
    fun `a brush-pen stroke starts and ends thin, with a full belly`() {
        val (start, mid, end) = taperWidths(preset("brush-pen"))
        assertTrue("belly $mid", mid >= 28)
        assertTrue("thin entry $start vs $mid", start * 4 <= mid)
        assertTrue("thin flick $end vs $mid", end * 4 <= mid)
        // At the default size too, and the width rises steadily into the stroke.
        val ed = editor()
        stroke(ed, brushOf(preset("brush-pen")), line(20f, 50f, 380f, 50f))
        val b = ink(ed)
        assertTrue(widthAt(b, 22) * 3 <= widthAt(b, 200))
        assertTrue(widthAt(b, 378) * 3 <= widthAt(b, 200))
        val rising = (22..70 step 6).map { widthAt(b, it) }
        rising.zipWithNext().forEach { (x, y) -> assertTrue("rising $rising", y >= x) }
    }

    @Test
    fun `the G-pen and inkers taper lightly - thinner ends, but nothing like the brush pen`() {
        val (bpStart, bpMid, bpEnd) = taperWidths(preset("brush-pen"))
        for (id in listOf("g-pen", "inker-fine", "inker-bold")) {
            val (start, mid, end) = taperWidths(preset(id))
            assertTrue("$id start $start < $mid", start < mid)
            assertTrue("$id end $end < $mid", end < mid)
            assertTrue("$id lighter start than the brush pen", start.toFloat() / mid > bpStart.toFloat() / bpMid)
            assertTrue("$id lighter end than the brush pen", end.toFloat() / mid > bpEnd.toFloat() / bpMid)
        }
    }

    @Test
    fun `the Classic pen, pencil and marker stay untapered`() {
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER)) {
            val p = BrushPresets.classic(kind)
            assertFalse(p.settings.effectiveDynamics.hasTaper)
            val (start, mid, end) = taperWidths(p)
            assertTrue("$kind start $start ~ $mid", abs(start - mid) <= 1)
            assertTrue("$kind end $end ~ $mid", abs(end - mid) <= 1)
        }
    }

    @Test
    fun `calligraphy tapers out only, and its nib holds its angle`() {
        val p = preset("calligraphy")
        val b = brushOf(p, 30f)
        val ed = editor()
        stroke(ed, b, line(20f, 50f, 380f, 50f), commit = false)
        val s = requireNotNull(ed.liveStroke)
        ed.endStroke(null)
        val first = s.dabs.first()
        val last = s.dabs.last()
        assertEquals("full width at the start", first.base, first.r, 1e-4f)
        assertTrue("thin at the end: ${last.r} of ${last.base}", last.r <= last.base * 0.45f)
        assertTrue(s.dabs.all { it.angle == 45f })
    }

    @Test
    fun `a calligraphy nib is thin along its edge and broad across it, and follows the pen's lean`() {
        val b = brushOf(preset("calligraphy"), 30f)

        fun area(
            up: Boolean,
            tilt: Float = 0f,
            azimuth: Float = 0f,
        ): Int {
            val ed = editor(260, 140)
            // "/" climbs to the right; "\" falls to the right.
            val pts = if (up) line(80f, 110f, 180f, 30f) else line(80f, 30f, 180f, 110f)
            stroke(ed, b, pts, tilt = tilt, azimuth = azimuth)
            return inked(ink(ed))
        }
        val along = area(up = true)
        val across = area(up = false)
        assertTrue("along the nib $along vs across $across", across > along * 2)
        // With the pen leaning (its edge now runs "\"), the thick and thin directions swap.
        val lean = -(PI / 4).toFloat()
        val leanAlong = area(up = false, tilt = 0.8f, azimuth = lean)
        val leanAcross = area(up = true, tilt = 0.8f, azimuth = lean)
        assertTrue("leaning: along $leanAlong vs across $leanAcross", leanAcross > leanAlong * 2)
    }

    // ------------------------------------------------------------ AC3: graphite grades

    /** Mean alpha over the core of a 12 px horizontal line, and how much the paper's valleys stay lighter. */
    private fun graphite(grade: String): Pair<Double, Double> {
        val ed = editor()
        stroke(ed, brushOf(BrushPresets.graphite(grade), 12f), line(20f, 50f, 380f, 50f))
        val b = ink(ed)
        val core = ArrayList<Int>()
        val valleys = ArrayList<Int>()
        val tops = ArrayList<Int>()
        for (y in 47..53) {
            for (x in 60..340) {
                val a = alpha(b, x, y)
                core += a
                val h = holes[(y % PaperTexture.SIZE) * PaperTexture.SIZE + x % PaperTexture.SIZE]
                if (h > 0.6f) valleys += a
                if (h < 0.15f) tops += a
            }
        }
        val bite = 1.0 - valleys.average() / tops.average()
        return core.average() to bite
    }

    @Test
    fun `graphite grades get darker from 4H to 9B and harder grades bite the grain more`() {
        val results = BrushPresets.GRADES.map { it to graphite(it) }
        val darkness = results.map { it.second.first }
        val bite = results.map { it.second.second }
        val shown = darkness.map { it.roundToInt() }
        println("B-04 graphite darkness $shown bite ${bite.map { (it * 100).roundToInt() }}")
        darkness.zipWithNext().forEachIndexed { i, (a, b) ->
            assertTrue("${results[i].first} $a < ${results[i + 1].first} $b ($darkness)", a < b)
        }
        bite.zipWithNext().forEachIndexed { i, (a, b) ->
            assertTrue("${results[i].first} bite $a > ${results[i + 1].first} $b ($bite)", a > b)
        }
        // A real spread, not rounding: 9B is well over twice as dark as 4H.
        assertTrue("spread $darkness", darkness.last() > darkness.first() * 2)
    }

    // ------------------------------------------------------------ AC4: markers

    @Test
    fun `going back over a marker darkens it, but never past the marker's opacity`() {
        for (p in BrushPresets.all.filter { it.group == com.traceflow.core.domain.model.BrushGroup.MARKERS }) {
            val b = brushOf(p, 20f)
            val once = editor().also { stroke(it, b, line(40f, 50f, 360f, 50f)) }
            // One stroke: right, back left, and right again over the same line.
            val back =
                line(40f, 50f, 360f, 50f) + line(360f, 50f, 40f, 50f).drop(1) + line(40f, 50f, 360f, 50f).drop(1)
            val thrice = editor().also { stroke(it, b, back) }
            val cap = (p.settings.opacity * 255f).roundToInt()
            val single = alpha(ink(once), 200, 50)
            val built = alpha(ink(thrice), 200, 50)
            assertTrue("${p.id}: overlap $built darker than one pass $single", built > single + 10)
            val worst = pixels(ink(thrice)).maxOf { Color.alpha(it) }
            assertTrue("${p.id}: $worst within opacity $cap", worst <= cap + 1)
        }
    }

    /** Mean alpha of the inked pixels in rows/columns [band] after one pass of [id] at [size] along [pts]. */
    private fun onePass(
        id: String,
        size: Float,
        pts: List<Pair<Float, Float>>,
        across: Boolean,
    ): Double {
        val ed = editor(400, 200)
        stroke(ed, brushOf(preset(id), size), pts)
        val b = ink(ed)
        val values =
            if (across) {
                (150..250).flatMap { x -> (0 until 200).map { alpha(b, x, it) } }
            } else {
                (50..150).flatMap { y -> (0 until 400).map { alpha(b, it, y) } }
            }
        return values.filter { it > 0 }.average()
    }

    @Test
    fun `QA bug 1 - flat-nib markers lay down as much ink per pass as the round markers`() {
        val across = line(40f, 100f, 360f, 100f)
        val down = line(200f, 10f, 200f, 190f)
        val medium = onePass("marker-medium", 28f, across, across = true)
        for (id in listOf("marker-chisel", "marker-wide", "marker-fine", "marker-bullet", "marker-brush")) {
            val a = onePass(id, 28f, across, across = true)
            val d = onePass(id, 28f, down, across = false)
            // Before the fix: chisel 22 and wide 17 against medium 108 (device numbers, QA B-04).
            assertTrue("$id across $a vs medium $medium", a >= medium * 0.6)
            assertTrue("$id down $d vs medium $medium", d >= medium * 0.6)
        }
        // A flat tip at low flow lays down about its flow, whichever way it faces the path.
        for (angle in listOf(0f, 45f, 90f)) {
            val p = preset("marker-wide")
            val b =
                p.brush(
                    p.defaults.copy(size = 40f, flow = 0.5f, opacity = 1f),
                    Color.BLACK,
                    0,
                    PressureCurveKind.LINEAR,
                )
                    .copy(dynamics = com.traceflow.core.domain.model.BrushDynamics(nibAngle = angle))
            val ed = editor(400, 200)
            stroke(ed, b, line(40f, 100f, 360f, 100f))
            val peak = (150..250).maxOf { x -> alpha(ink(ed), x, 100) }
            assertTrue("nib $angle: centre $peak ~ half", peak in 100..175)
        }
    }

    @Test
    fun `QA bug 1 - the fix leaves round and textured tips and full-flow flat nibs untouched`() {
        for (tip in BrushTip.entries.filter { it.rotation == com.traceflow.core.domain.model.TipRotation.FIXED }) {
            for (angle in listOf(0f, 0.7f, 2f)) assertEquals("$tip", 1f, TipReach.along(tip, angle), 0f)
        }
        assertEquals(1f, TipReach.along(null, 1f), 0f)
        val thin = TipReach.along(BrushTip.FLAT, 0f)
        val long = TipReach.along(BrushTip.FLAT, (PI / 2).toFloat())
        assertTrue("flat across its edge $thin", thin < 0.4f)
        assertTrue("flat along its edge $long", long > 0.6f && long > thin * 3)
        // Calligraphy runs at Flow 100 %: every stamp stays fully opaque, as before.
        val ed = editor()
        stroke(ed, brushOf(preset("calligraphy")), line(20f, 50f, 380f, 50f), commit = false)
        assertTrue("calligraphy opaque", requireNotNull(ed.liveStroke).dabs.all { it.alpha == 255 })
        ed.endStroke(null)
    }

    // ------------------------------------------------------------ erasers

    @Test
    fun `hard, soft and textured erasers each erase their own way, and the side button still erases fully`() {
        fun erased(
            p: BrushPreset,
            force: Boolean = false,
        ): Bitmap {
            val ed = editor()
            ink(ed).eraseColor(Color.BLACK)
            val b = brushOf(p, if (force) 20f else 40f)
            stroke(ed, b, line(40f, 50f, 360f, 50f), forceEraser = force)
            return ink(ed)
        }
        val hard = erased(preset(BrushPresets.HARD_ERASER_ID))
        val soft = erased(preset("eraser-soft"))
        val textured = erased(preset("eraser-textured"))
        assertEquals("hard erases fully", 0, alpha(hard, 200, 50))
        // Soft: the edge fades over many pixels; hard: a crisp edge.
        val softEdge = (20..49).count { alpha(soft, 200, it) in 20..235 }
        val hardEdge = (20..49).count { alpha(hard, 200, it) in 20..235 }
        assertTrue("soft edge $softEdge vs hard $hardEdge", softEdge >= hardEdge + 4)
        // Textured: ink stays in the paper's valleys.
        val valleysLeft =
            (45..55).sumOf { y ->
                (100..300).count { x ->
                    holes[(y % PaperTexture.SIZE) * PaperTexture.SIZE + x] > 0.7f && alpha(textured, x, y) > 60
                }
            }
        assertTrue("valleys keep ink: $valleysLeft", valleysLeft > 20)
        assertTrue(alpha(textured, 200, 50) < 255)
        // The side-button eraser erases fully whatever brush is selected.
        for (p in BrushPresets.all) {
            val side = erased(p, force = true)
            assertEquals("${p.id} side button", 0, (195..205).maxOf { alpha(side, it, 50) })
        }
    }

    // ------------------------------------------------------------ AC5: previews

    @Test
    fun `every brush has its own preview, drawn the same way every time`() {
        val previews = BrushPresets.all.associate { it.id to pixels(BrushPreviews.render(it)) }
        // Faint brushes (4H) are faint here too: that is what they draw.
        for ((id, px) in previews) assertTrue("$id has ink", px.count { Color.alpha(it) > 10 } > 100)
        val ids = previews.keys.toList()
        val ink = previews.mapValues { (_, px) -> px.sumOf { Color.alpha(it) } / 255.0 }
        var closest = Double.MAX_VALUE
        var closestPair = ""
        val alike = ArrayList<String>()
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val a = previews.getValue(ids[i])
                val b = previews.getValue(ids[j])
                // Ink that differs, in fully-inked pixels: a change of width, tone, texture or shape all count. It
                // must be a clear share of the fainter preview's own ink, and never just a few pixels.
                val differing = a.indices.sumOf { abs(Color.alpha(a[it]) - Color.alpha(b[it])) } / 255.0
                val share = differing / minOf(ink.getValue(ids[i]), ink.getValue(ids[j]))
                if (share < closest) {
                    closest = share
                    closestPair = "${ids[i]} / ${ids[j]} (${differing.toInt()} px)"
                }
                if (share < MIN_DIFFERENT_SHARE || differing < MIN_DIFFERENT_PX) {
                    alike += "${ids[i]} / ${ids[j]} (${differing.toInt()} px, ${(share * 100).toInt()} %)"
                }
            }
        }
        assertTrue("these look alike: $alike", alike.isEmpty())
        println("B-04 previews: closest pair $closestPair, ${(closest * 100).toInt()} % of its ink")
        val again = BrushPreviews.render(preset("chalk"))
        assertArrayEquals(previews.getValue("chalk"), pixels(again))
    }

    // ------------------------------------------------------------ AC7: O1, bounded overlay frames

    /** A long looping scribble over a big canvas. */
    private fun scribble(n: Int): List<StrokePoint> =
        (0..n).map {
            val t = it / n.toFloat()
            StrokePoint(
                600f + 500f * kotlin.math.cos(t * 20f),
                600f + 500f * kotlin.math.sin(t * 13f),
                0.8f,
                0f,
                it * 4L,
            )
        }

    @Test
    fun `a long grained stroke's overlay frames cost only the new stamps, not the whole stroke`() {
        for (id in listOf("pencil-6b", "charcoal-vine", "marker-chisel")) {
            val ed = Editor(1200, 1200, "O1").apply { addRasterLayer() }
            val pts = scribble(3000)
            ed.beginStroke(pts.first(), brushOf(preset(id), 12f))
            // Frames are drawn (that is what fills the cache) onto a 1 px probe; only the last one onto a full screen.
            val probe = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            var previous = 0
            var worstFrame = 0
            pts.drop(1).chunked(4).forEach { chunk ->
                chunk.forEach(ed::addPoint)
                val frame = requireNotNull(ed.livePreview(emptyList()))
                frame.draw(probe)
                val cache = requireNotNull(ed.liveStampCache) { "$id uses the stamp cache" }
                val now = requireNotNull(ed.liveInfo).dabs
                // Main thread: copies only the new stamps; the frame itself holds at most the bridge to the nib.
                assertEquals(now - previous, cache.lastFed)
                assertTrue("$id frame carries ${frame.ownStamps}", frame.ownStamps <= MAX_BRIDGE)
                // Drawing thread: rasterises only the new stamps.
                assertEquals(now - previous, cache.lastDrawn)
                worstFrame = maxOf(worstFrame, cache.lastDrawn)
                previous = now
            }
            val tiles = ed.liveStampCache?.tileCount
            println("B-04 O1 $id: $previous stamps, worst frame $worstFrame new stamps, $tiles tiles")
            assertTrue("$id: the stroke is long ($previous stamps)", previous > 50 * worstFrame)
            // And the last frame still shows exactly what pen-up commits.
            val screen = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(screen))
            ed.endStroke(null)
            assertTrue("$id preview vs commit ${maxAlphaDiff(screen, ink(ed))}", maxAlphaDiff(screen, ink(ed)) <= 3)
        }
    }

    @Test
    fun `the cached live preview matches the committed stroke at every stage, even when frames are skipped`() {
        val cases =
            listOf(
                "pencil-2b", "pencil-4h", "pencil-mechanical", "pencil-blue", "charcoal-compressed", "chalk", "conte",
                "ballpoint", "marker-fine", "marker-wide", "calligraphy", "marker-brush",
            ).map { it to null } + listOf("marker-medium" to 60f, "marker-bullet" to 33f, "ballpoint" to 1f)
        for ((id, size) in cases) {
            val ed = editor()
            val pts = line(20f, 30f, 380f, 70f) + line(380f, 70f, 60f, 60f).drop(1)
            val p = preset(id)
            val b = brushOf(p, size)
            stroke(ed, b, pts.take(2), pressure = 0.8f, commit = false)
            val live = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            pts.drop(2).forEachIndexed { i, p ->
                ed.addPoint(StrokePoint(p.first, p.second, 0.8f, 0f, 2000L + i * 2L))
                // The overlay only draws the newest frame; frames in between are dropped.
                val frame = requireNotNull(ed.livePreview(emptyList()))
                if (i % 7 != 0) return@forEachIndexed
                live.eraseColor(0)
                frame.draw(Canvas(live))
                if (i % 35 == 0) {
                    // Mid-stroke, the frame equals the stroke so far drawn whole.
                    val whole = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
                    ed.composite(Canvas(whole))
                    assertTrue("$id at $i: ${maxAlphaDiff(live, whole)}", maxAlphaDiff(live, whole) <= 3)
                }
            }
            live.eraseColor(0)
            requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
            val whole = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
            ed.composite(Canvas(whole))
            assertTrue("$id: preview vs live composite", maxAlphaDiff(live, whole) <= 3)
            ed.endStroke(null)
            // The end taper is added on pen-up (B-02), so only untapered brushes match their commit to the last px.
            if (p.settings.effectiveDynamics.taperOut == 0f) {
                assertTrue("$id: preview vs commit ${maxAlphaDiff(live, ink(ed))}", maxAlphaDiff(live, ink(ed)) <= 3)
            }
        }
    }

    /** A scribble sweeping every row of a [side] px canvas, left to right and back. */
    private fun sweep(
        side: Int,
        n: Int,
    ): List<StrokePoint> =
        (0..n).map {
            val t = it / n.toFloat()
            val row = (t * 10f).toInt().coerceAtMost(9)
            val f = t * 10f - row
            val x = if (row % 2 == 0) 40f + f * (side - 80f) else side - 40f - f * (side - 80f)
            StrokePoint(x, 40f + row * (side - 80f) / 9f, 0.8f, 0f, it * 4L)
        }

    /**
     * Draws [pts] with [id] on a [side] px canvas, a frame every 40 points (onto a 1 px probe), and checks every
     * frame rasterises only its new stamps and carries none itself. Returns the editor (stroke still live), the
     * cache and the worst frame.
     */
    private fun boundedFrames(
        side: Int,
        id: String,
        size: Float,
        pts: List<StrokePoint>,
    ): Triple<Editor, StampCache, Int> {
        val ed = Editor(side, side, "Big").apply { addRasterLayer() }
        ed.beginStroke(pts.first(), brushOf(preset(id), size))
        val probe = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        var previous = 0
        var worst = 0
        pts.drop(1).chunked(40).forEach { chunk ->
            chunk.forEach(ed::addPoint)
            val frame = requireNotNull(ed.livePreview(emptyList()))
            frame.draw(probe)
            val cache = requireNotNull(ed.liveStampCache) { "every stroke keeps its cache, however big" }
            val now = requireNotNull(ed.liveInfo).dabs
            assertEquals(now - previous, cache.lastFed)
            assertEquals(now - previous, cache.lastDrawn)
            assertTrue(frame.ownStamps <= MAX_BRIDGE)
            worst = maxOf(worst, cache.lastDrawn)
            previous = now
        }
        val cache = requireNotNull(ed.liveStampCache)
        assertTrue("tiles ${cache.tileCount}", cache.tileCount * StampCache.TILE_BYTES <= StampCache.BUDGET_BYTES)
        assertTrue("long stroke $previous vs worst frame $worst", previous > 20 * worst)
        return Triple(ed, cache, worst)
    }

    @Test
    fun `QA O1 - the cache scale keeps every canvas preset at full resolution and huge canvases within budget`() {
        assertEquals(1, StampCache.scaleFor(2560, 2560))
        for (p in com.traceflow.core.domain.model.CANVAS_PRESETS) {
            assertEquals(p.name, 1, StampCache.scaleFor(p.width, p.height))
        }
        assertEquals(2, StampCache.scaleFor(4096, 4096))
        assertEquals(4, StampCache.scaleFor(8192, 8192))
        for (side in listOf(1, 300, 2560, 2800, 4096, 6000, 8192)) {
            for (other in listOf(side, side / 2 + 1, 64)) {
                val s = StampCache.scaleFor(side, other)
                val cell = StampCache.TILE.toLong() * s
                val tiles = ((side + cell - 1) / cell) * ((other + cell - 1) / cell)
                assertTrue("$side x $other at $s", tiles * StampCache.TILE_BYTES <= StampCache.BUDGET_BYTES)
            }
        }
    }

    @Test
    fun `QA O1 - a stroke over a whole 2560 px trace canvas stays bounded per frame and matches its commit`() {
        val side = 2560
        val (ed, cache, _) = boundedFrames(side, "charcoal-vine", 60f, sweep(side, 2000))
        assertEquals(1, cache.scale)
        assertTrue("covers most of the canvas: ${cache.tileCount} tiles", cache.tileCount >= 90)
        val screen = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(screen))
        ed.endStroke(null)
        assertTrue("preview vs commit", maxAlphaDiff(screen, ink(ed)) <= 3)
    }

    @Test
    fun `QA O1 - a canvas too big for full-resolution tiles is cached at a coarser scale, still bounded`() {
        val side = 3000
        val (ed, cache, _) = boundedFrames(side, "pencil-6b", 40f, sweep(side, 1500))
        assertEquals(2, cache.scale)
        val screen = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(screen))
        ed.endStroke(null)
        // Half resolution: softer than the commit pixel for pixel, but the same ink in the same places.
        val a = pixels(screen)
        val b = pixels(ink(ed))
        val inkA = a.sumOf { Color.alpha(it).toLong() }
        val inkB = b.sumOf { Color.alpha(it).toLong() }
        assertTrue("total ink $inkA vs $inkB", abs(inkA - inkB) < inkB / 20)
        val meanDiff = a.indices.sumOf { abs(Color.alpha(a[it]) - Color.alpha(b[it])).toLong() } / a.size.toDouble()
        assertTrue("mean diff $meanDiff", meanDiff < 3.0)
    }

    @Test
    fun `a snapped stroke starts a fresh cache and still matches its commit`() {
        val ed = editor(300, 300)
        val circle =
            (0..90).map {
                val a = it / 90f * 2f * PI.toFloat()
                150f + 80f * kotlin.math.cos(a) to 150f + 80f * kotlin.math.sin(a)
            }
        stroke(ed, brushOf(preset("pencil-hb")), circle, commit = false)
        val live = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        requireNotNull(ed.livePreview(emptyList())).draw(Canvas(live))
        val before = ed.liveStampCache
        assertTrue(ed.snapLiveStroke())
        val frame = requireNotNull(ed.livePreview(emptyList()))
        assertNotNull(ed.liveStampCache)
        assertTrue("a new cache after the snap", before !== ed.liveStampCache)
        live.eraseColor(0)
        frame.draw(Canvas(live))
        ed.endStroke(null)
        assertTrue("snap ${maxAlphaDiff(live, ink(ed))}", maxAlphaDiff(live, ink(ed)) <= 3)
    }

    @Test
    fun `solid ink presets keep the incremental low-latency path`() {
        for (id in listOf("fineliner", "techpen-03", "g-pen", "brush-pen", "inker-bold")) {
            val ed = editor()
            stroke(ed, brushOf(preset(id)), line(20f, 50f, 200f, 50f), commit = false)
            val info = requireNotNull(ed.liveInfo)
            assertEquals("$id opaque", 255, info.alpha)
            assertFalse("$id deltas", info.wholeFrames)
            ed.endStroke(null)
        }
    }

    // ------------------------------------------------------------ AC8: undo, reference

    @Test
    fun `preset strokes undo and redo exactly`() {
        val ed = editor()
        val ids = listOf("brush-pen", "pencil-6b", "marker-chisel", "calligraphy", "charcoal-vine", "ballpoint")
        ids.forEachIndexed { i, id -> stroke(ed, brushOf(preset(id)), line(20f, 10f + i * 15f, 380f, 15f + i * 15f)) }
        val done = pixels(ink(ed))
        repeat(ids.size) { assertTrue(ed.undo()) }
        assertEquals(0, pixels(ink(ed)).count { Color.alpha(it) != 0 })
        repeat(ids.size) { assertTrue(ed.redo()) }
        assertArrayEquals(done, pixels(ink(ed)))
    }

    @Test
    fun `presets never touch the reference, which stays locked, dimmed and out of the export`() {
        val ed = Editor(400, 100, "Ref")
        ed.addReferenceLayer(solid(80, 20, Color.RED))
        val ref = ed.layers.first()
        val refBefore = pixels(ref.bitmap)
        for ((i, p) in BrushPresets.all.filter { !it.isEraser }.withIndex()) {
            val y = 5f + (i % 18) * 5f
            stroke(ed, brushOf(p), line(20f, y, 380f, y))
        }
        stroke(ed, brushOf(preset("eraser-textured")), line(20f, 50f, 380f, 50f))
        assertTrue(ref.props.locked)
        assertEquals(0.35f, ref.props.opacity, 0f)
        assertTrue(ref.props.excludeFromExport)
        assertArrayEquals(refBefore, pixels(ref.bitmap))
        val flat = ed.flatten(background = null)
        assertEquals("reference excluded", 0, Color.red(flat.getPixel(2, 2)))
        ed.setActive(ref.props.id)
        assertFalse(ed.beginStroke(StrokePoint(10f, 10f, 1f), brushOf(preset("pencil-2b"))) == null)
    }

    private companion object {
        /** Ink (in fully-inked pixels) that must differ between any two brushes' previews, at least... */
        const val MIN_DIFFERENT_PX = 10.0

        /** ...and as a share of the fainter preview's ink. */
        const val MIN_DIFFERENT_SHARE = 0.15

        /** Stamps bridging the smoothed end to the nib (none with the stabilizer off). */
        const val MAX_BRIDGE = 4
    }
}
