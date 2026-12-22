package com.traceflow

import com.traceflow.core.data.SettingsCodec
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.PresetPreview
import com.traceflow.core.domain.TipReach
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushGroup
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushMemory
import com.traceflow.core.domain.model.BrushPreset
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.TipRotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * QA (tester) B-04 Sketching and inking sets: pure-Kotlin checks of the preset data, the taper decision, the
 * graphite and marker parameters, per-brush memory and its settings round trip. JVM only, no device.
 * See docs/qa/B-04.md.
 */
class QaB04PresetsMathTest {
    private fun p(id: String): BrushPreset = requireNotNull(BrushPresets.byId(id)) { "missing preset $id" }

    private fun named(name: String): BrushPreset =
        requireNotNull(BrushPresets.all.firstOrNull { it.name == name }) { "no brush called \"$name\"" }

    // ------------------------------------------------------------ AC1: coverage, data, purity

    @Test
    fun `every brush the acceptance criteria list exists under a plain-English name in the right group`() {
        val grades = listOf("4H", "2H", "H", "F", "HB", "B") + (2..9).map { "${it}B" }
        for (g in grades) assertEquals(BrushGroup.SKETCH, named("Pencil $g").group)
        val sketch = listOf("Mechanical pencil", "Blue sketch pencil", "Vine charcoal", "Compressed charcoal")
        for (n in sketch) assertEquals(n, BrushGroup.SKETCH, named(n).group)
        // Chalk / conté.
        assertTrue(BrushPresets.group(BrushGroup.SKETCH).any { it.name.contains("Chalk") })
        assertTrue(BrushPresets.group(BrushGroup.SKETCH).any { it.name.contains("Cont") })
        val ink = listOf("Fineliner", "G-pen", "Brush pen", "Ballpoint")
        for (n in ink) assertEquals(n, BrushGroup.INK, named(n).group)
        for (mm in listOf("0.1", "0.8")) assertEquals(BrushGroup.INK, named("Technical pen $mm").group)
        assertTrue("inkers", BrushPresets.group(BrushGroup.INK).count { it.name.startsWith("Inker") } >= 1)
        assertTrue("calligraphy", BrushPresets.group(BrushGroup.INK).any { it.name.contains("Calligraphy") })
        assertTrue("a markers set", BrushPresets.group(BrushGroup.MARKERS).size >= 3)
        for (n in listOf("Hard eraser", "Soft eraser", "Textured eraser")) {
            assertEquals(n, BrushGroup.ERASE, named(n).group)
            assertEquals(n, BrushKind.ERASER, named(n).kind)
        }
        val classic = BrushPresets.group(BrushGroup.CLASSIC)
        assertEquals(
            listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH),
            classic.map { it.kind },
        )
        // Only erasers erase; ids are unique; names are unique and contain no ids or underscores.
        assertEquals(BrushPresets.all.size, BrushPresets.all.map { it.id }.toSet().size)
        assertEquals(BrushPresets.all.size, BrushPresets.all.map { it.name }.toSet().size)
        assertTrue(BrushPresets.all.none { it.name.contains('_') || it.name == it.id })
        assertTrue(BrushPresets.all.filter { it.group != BrushGroup.ERASE }.none { it.isEraser })
    }

    @Test
    fun `the Classic brushes are exactly the pre-B-04 brushes - nothing added to them`() {
        for (kind in BrushKind.entries) {
            val c = BrushPresets.classic(kind)
            assertTrue(c.classic)
            val size = AppSettings.DEFAULT_BRUSH_SIZES.getValue(kind)
            assertEquals(kind.name, BrushSettings(kind = kind, size = size), c.settings)
            // In the user's colour, stabilizer and curve, it is today's brush with those values.
            val drawn = c.brush(c.defaults, 0xFF123456.toInt(), 7, PressureCurveKind.FIRM)
            assertEquals(
                BrushSettings(kind, size, 0xFF123456.toInt(), stabilizer = 7, pressureCurve = PressureCurveKind.FIRM),
                drawn,
            )
            assertNull(drawn.dynamics)
            assertNull(drawn.tip)
            assertNull(drawn.grain)
            assertNull(drawn.jitter)
        }
        // The default brush is still today's default pen.
        assertEquals(BrushPresets.classic(BrushKind.PEN), BrushPresets.orDefault(AppSettings().brushPreset))
        assertEquals(BrushPresets.classic(BrushKind.PEN), BrushPresets.orDefault("brush-from-a-newer-version"))
        assertEquals(BrushPresets.classic(BrushKind.PEN), BrushPresets.orDefault(null))
    }

    @Test
    fun `the domain stays pure Kotlin - no android imports in core domain or ProjectManifest`() {
        val root =
            generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val domain = File(root, "core/domain/src/main")
        val files = domain.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("found the domain sources", files.any { it.name == "BrushPresets.kt" })
        val offenders = files.filter { f -> f.readLines().any { it.trimStart().startsWith("import android") } }
        assertEquals(emptyList<File>(), offenders)
        val manifest = root.walkTopDown().first { it.name == "ProjectManifest.kt" && "main" in it.path }
        assertFalse(manifest.readText().contains("import android"))
    }

    @Test
    fun `no preset carries a user choice - colour, stabilizer and curve come from the user`() {
        for (b in BrushPresets.all) {
            val drawn = b.brush(b.defaults, 0xFFAA0000.toInt(), 9, PressureCurveKind.SOFT)
            assertEquals(b.id, 9, drawn.stabilizer)
            assertEquals(b.id, PressureCurveKind.SOFT, drawn.pressureCurve)
            assertEquals(b.id, b.color ?: 0xFFAA0000.toInt(), b.color ?: drawn.color)
            assertEquals(b.id, 0xFFAA0000.toInt(), drawn.color)
            // Every default is a valid brush: inside its size range, opacity and flow in range.
            assertTrue(b.id, b.settings.size in b.minSize..b.maxSize)
            assertTrue(b.id, b.settings.opacity in 0.01f..1f && b.settings.flow in AppSettings.MIN_FLOW..1f)
        }
    }

    // ------------------------------------------------------------ AC2: taper as the owner decided

    @Test
    fun `taper - brush pen strongest in and out, G-pen and inkers light, calligraphy out only, Classic none`() {
        val bp = p("brush-pen").settings.effectiveDynamics
        assertTrue(bp.taperIn > 0f && bp.taperOut > 0f)
        for (id in listOf("g-pen", "inker-fine", "inker-bold")) {
            val d = p(id).settings.effectiveDynamics
            assertTrue("$id tapers in", d.taperIn > 0f)
            assertTrue("$id tapers out", d.taperOut > 0f)
            assertTrue("$id lighter in than the brush pen", d.taperIn < bp.taperIn)
            assertTrue("$id lighter out than the brush pen", d.taperOut < bp.taperOut)
            assertTrue("$id keeps a thicker tip", d.taperTip > bp.taperTip)
        }
        val cal = p("calligraphy").settings.effectiveDynamics
        assertEquals("calligraphy does not taper in", 0f, cal.taperIn, 0f)
        assertTrue("calligraphy tapers out", cal.taperOut > 0f)
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH)) {
            assertFalse(kind.name, BrushPresets.classic(kind).settings.effectiveDynamics.hasTaper)
        }
        // Which other brushes taper (owner decision lists brush pen, G-pen, inkers, calligraphy).
        val tapered = BrushPresets.all.filter { it.settings.effectiveDynamics.hasTaper }.map { it.id }.toSet()
        println("QA B-04 tapered brushes: $tapered")
        val decided = setOf("brush-pen", "g-pen", "inker-fine", "inker-bold", "calligraphy")
        assertTrue("decided brushes all taper", tapered.containsAll(decided))
        // Pencils, technical pens, fineliner, ballpoint and erasers don't taper.
        for (id in listOf("pencil-hb", "techpen-03", "fineliner", "ballpoint", "eraser-soft", "chalk")) {
            assertFalse(id, id in tapered)
        }
    }

    // ------------------------------------------------------------ AC3: graphite parameters

    @Test
    fun `graphite grades step towards darker - opacity times flow and size rise, grain bite falls`() {
        val grades = BrushPresets.GRADES.map { BrushPresets.graphite(it).settings }
        assertEquals(14, grades.size)
        grades.zipWithNext().forEach { (a, b) ->
            assertTrue("opacity", b.opacity >= a.opacity)
            assertTrue("ink per pass", b.opacity * b.flow > a.opacity * a.flow)
            assertTrue("size", b.size > a.size)
            assertTrue("grain bite", requireNotNull(b.grain).strength < requireNotNull(a.grain).strength)
        }
    }

    // ------------------------------------------------------------ AC4: markers

    @Test
    fun `markers lay down part of their ink per pass and are capped below full opacity`() {
        val markers = BrushPresets.group(BrushGroup.MARKERS)
        for (m in markers) {
            assertTrue("${m.id} flow < 1 so it builds up", m.settings.flow < 1f)
            assertTrue("${m.id} opacity < 1 so it has a cap", m.settings.opacity < 1f)
            assertTrue("${m.id} reaches its cap: flow < opacity would never build to the cap", m.settings.flow > 0f)
        }
    }

    // ------------------------------------------------------------ AC6: per-preset memory survives restart

    @Test
    fun `every brush's memory and the current brush survive the settings file round trip`() {
        var s = AppSettings()
        BrushPresets.all.forEachIndexed { i, b ->
            val m = BrushMemory(b.minSize + (b.maxSize - b.minSize) * 0.37f, 0.2f + i * 0.01f, 0.3f + i * 0.01f)
            s = s.withBrushMemory(b, m)
        }
        s = s.copy(brushPreset = "pencil-6b")
        val back = SettingsCodec.decode(SettingsCodec.encode(s))
        assertEquals("pencil-6b", back.brushPreset)
        for (b in BrushPresets.all) {
            val want = s.memoryFor(b)
            val got = back.memoryFor(b)
            assertEquals(b.id, want.size, got.size, 1e-4f)
            assertEquals(b.id, want.opacity, got.opacity, 1e-4f)
            assertEquals(b.id, want.flow, got.flow, 1e-4f)
        }
    }

    @Test
    fun `memory is per brush - changing one brush never changes another, even of the same kind`() {
        val pen = BrushPresets.classic(BrushKind.PEN)
        val g = p("g-pen")
        val fine = p("fineliner")
        val s0 = AppSettings()
        val s1 = s0.withBrushMemory(g, BrushMemory(40f, 0.5f, 0.6f))
        assertEquals(s0.memoryFor(pen), s1.memoryFor(pen))
        assertEquals(s0.memoryFor(fine), s1.memoryFor(fine))
        assertEquals(BrushMemory(40f, 0.5f, 0.6f), s1.memoryFor(g))
        // A Classic brush still writes the per-kind maps older versions read; a preset of the same kind does not.
        val s2 = s1.withBrushMemory(pen, BrushMemory(33f, 0.4f, 0.7f))
        assertEquals(33f, s2.sizeFor(BrushKind.PEN), 0f)
        assertEquals(BrushMemory(40f, 0.5f, 0.6f), s2.memoryFor(g))
        val s3 = s2.withBrushMemory(fine, BrushMemory(9f, 1f, 1f))
        assertEquals(33f, s3.sizeFor(BrushKind.PEN), 0f)
        assertEquals(BrushMemory(33f, 0.4f, 0.7f), s3.memoryFor(pen))
    }

    @Test
    fun `memory out of range is clamped to the brush's own range, and bad numbers fall back to its defaults`() {
        val t = p("techpen-01")
        val s = AppSettings().withBrushMemory(t, BrushMemory(500f, 7f, -3f))
        val m = s.memoryFor(t)
        assertEquals(t.maxSize, m.size, 0f)
        assertEquals(1f, m.opacity, 0f)
        assertEquals(AppSettings.MIN_FLOW, m.flow, 0f)
        val nan = t.clamp(BrushMemory(Float.NaN, Float.NaN, Float.NaN))
        assertEquals(t.defaults, nan)
        val inf = t.clamp(BrushMemory(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY))
        assertEquals(t.maxSize, inf.size, 0f)
        assertEquals(BrushPreset.MIN_OPACITY, inf.opacity, 0f)
        assertEquals(1f, inf.flow, 0f)
    }

    @Test
    fun `corrupt or newer settings never stop the app - the brush falls back to the Classic pen`() {
        for (raw in listOf(
            null,
            "",
            "{",
            """{"brushPreset":42}""",
            """{"brushPreset":null,"presetMemory":"oops"}""",
            """{"brushPreset":"laser-pen-v9","presetMemory":{"laser-pen-v9":{"size":3,"opacity":1,"flow":1}}}""",
        )) {
            val s = SettingsCodec.decode(raw)
            val b = BrushPresets.orDefault(s.brushPreset)
            assertNotNull(raw.toString(), b)
            if (raw?.contains("laser") == true) {
                assertEquals("laser-pen-v9", s.brushPreset)
                // The newer brush's memory is kept for when the user goes back to the newer version.
                assertEquals(BrushMemory(3f, 1f, 1f), s.presetMemory["laser-pen-v9"])
                // And it re-encodes without loss.
                assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
            }
            val known = BrushPresets.byId(s.brushPreset)
            assertEquals(raw.toString(), known?.id ?: BrushPresets.DEFAULT_ID, b.id)
        }
    }

    // ------------------------------------------------------------ AC5: preview stroke definition

    @Test
    fun `the preview stroke is deterministic, inside the strip, and covers light to full pressure`() {
        val a = PresetPreview.stroke()
        assertEquals(a, PresetPreview.stroke())
        assertTrue(a.all { it.x in 0f..PresetPreview.WIDTH.toFloat() && it.y in 0f..PresetPreview.HEIGHT.toFloat() })
        assertTrue(a.minOf { it.pressure } < 0.4f)
        assertEquals(1f, a.maxOf { it.pressure }, 0.01f)
        // Time increases, so speed-dependent brushes draw the same every time.
        a.zipWithNext().forEach { (x, y) -> assertTrue(y.time > x.time) }
        // Every brush fits the strip: widest preview brush at most the strip height.
        for (b in BrushPresets.all) assertTrue(b.id, PresetPreview.brush(b).size <= PresetPreview.HEIGHT)
    }

    // ------------------------------------------------------------ round 2

    @Test
    fun `round 2 - the last drawing brush survives the settings round trip, and old settings default to the pen`() {
        val s = AppSettings().copy(brushPreset = "eraser-soft", lastDrawingPreset = "g-pen")
        val back = SettingsCodec.decode(SettingsCodec.encode(s))
        assertEquals("eraser-soft", back.brushPreset)
        assertEquals("g-pen", back.lastDrawingPreset)
        val old = SettingsCodec.decode("""{"brushPreset":"eraser-hard"}""")
        assertEquals(BrushPresets.DEFAULT_ID, old.lastDrawingPreset)
    }

    @Test
    fun `round 2 - tip reach is 1 for every tip that isn't turned, so those brushes are untouched`() {
        for (tip in listOf<BrushTip?>(null) + BrushTip.entries) {
            val turned = tip?.rotation == TipRotation.PEN
            for (a in listOf(0f, 0.4f, 1.2f, 1.5708f, 3f, -2f)) {
                val r = TipReach.along(tip, a)
                assertTrue("$tip $a: $r", r > 0f && r <= 1f)
                if (!turned) assertEquals("$tip $a", 1f, r, 0f)
            }
        }
        // The flat nib: thin across its edge, long along it; symmetric and repeatable.
        val across = TipReach.along(BrushTip.FLAT, 0f)
        val along = TipReach.along(BrushTip.FLAT, 1.5708f)
        println("QA B-04 flat reach across $across along $along")
        assertTrue("flat across $across < along $along", across < along * 0.6f)
        assertEquals(across, TipReach.along(BrushTip.FLAT, 3.14159f), 1e-3f)
        assertEquals(across, TipReach.along(BrushTip.FLAT, 0f), 0f)
    }
}
