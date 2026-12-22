package com.traceflow.core.domain

import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushGroup
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushMemory
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.PressureCurveKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** B-04: the sketching and inking sets as data, and what each brush remembers. */
class BrushPresetsTest {
    private val all = BrushPresets.all

    private fun p(id: String) = requireNotNull(BrushPresets.byId(id)) { id }

    private fun dyn(id: String): BrushDynamics = p(id).settings.effectiveDynamics

    // ------------------------------------------------------------ AC1: coverage and names

    @Test
    fun `the set covers every brush the task lists, with unique ids and plain names`() {
        val ids = all.map { it.id }
        assertEquals("unique ids", ids.size, ids.toSet().size)
        assertEquals("unique names", all.size, all.map { it.name }.toSet().size)
        val wanted =
            BrushPresets.GRADES.map { "pencil-${it.lowercase()}" } +
                listOf(
                    "pencil-mechanical", "pencil-blue", "charcoal-vine", "charcoal-compressed", "chalk", "conte",
                    "fineliner", "techpen-01", "techpen-02", "techpen-03", "techpen-05", "techpen-08", "g-pen",
                    "brush-pen", "ballpoint", "inker-fine", "inker-bold", "calligraphy", "marker-fine",
                    "marker-medium", "marker-bullet", "marker-chisel", "marker-wide", "marker-brush", "eraser-hard",
                    "eraser-soft", "eraser-textured", "classic-pen", "classic-pencil", "classic-marker",
                    "classic-airbrush",
                )
        assertEquals(wanted.toSet(), ids.toSet())
        assertEquals(
            listOf("4H", "2H", "H", "F", "HB", "B", "2B", "3B", "4B", "5B", "6B", "7B", "8B", "9B"),
            BrushPresets.GRADES,
        )
        for (b in all) {
            // Plain English a user reads: letters, digits, spaces and a little punctuation; no ids or underscores.
            assertTrue(b.name, b.name.matches(Regex("[A-Z][A-Za-z0-9 .é-]*")))
            assertTrue(b.name, b.name.length in 3..24)
        }
        for (g in BrushGroup.entries) assertTrue("$g has brushes", BrushPresets.group(g).isNotEmpty())
        assertEquals(listOf("Sketch", "Ink", "Markers", "Erase", "Classic"), BrushGroup.entries.map { it.label })
    }

    @Test
    fun `every brush is a full combination of engine settings, at a default size inside its range`() {
        for (b in all) {
            val s = b.settings
            assertTrue(b.id, s.size in b.minSize..b.maxSize)
            assertTrue(b.id, b.minSize >= 0.5f && b.maxSize <= 400f)
            assertTrue(b.id, s.opacity in 0.01f..1f && s.flow in AppSettings.MIN_FLOW..1f)
            // The user's own choices are not part of a brush.
            assertEquals(b.id, BrushSettings().color, s.color)
            assertEquals(b.id, BrushSettings().stabilizer, s.stabilizer)
            if (!b.classic) assertNotNull("${b.id} spells out its dynamics", s.dynamics)
        }
        assertTrue(BrushPresets.group(BrushGroup.ERASE).all { it.isEraser })
        assertTrue(all.filter { !it.isEraser }.none { it.kind == BrushKind.ERASER })
    }

    @Test
    fun `technical pens are 0_1 to 0_8 mm wide and even whatever the pressure`() {
        val widths = BrushPresets.PEN_WIDTHS_MM.map { p("techpen-${it.replace(".", "")}") }
        assertEquals(
            listOf(
                "Technical pen 0.1",
                "Technical pen 0.2",
                "Technical pen 0.3",
                "Technical pen 0.5",
                "Technical pen 0.8",
            ),
            widths.map {
                it.name
            },
        )
        assertEquals(0.1f * BrushPresets.PX_PER_MM, widths.first().settings.size, 1e-4f)
        assertEquals(0.8f * BrushPresets.PX_PER_MM, widths.last().settings.size, 1e-4f)
        widths.zipWithNext().forEach { (a, b) -> assertTrue(a.settings.size < b.settings.size) }
        widths.forEach {
            val d = it.settings.effectiveDynamics
            assertTrue(d.size.isFlat && d.speedThinning == 0f && !d.hasTaper)
        }
    }

    @Test
    fun `the Classic brushes are exactly today's, and the rail picks them`() {
        for (kind in BrushKind.entries) {
            val c = BrushPresets.classic(kind)
            assertTrue(c.classic)
            assertEquals(BrushSettings(kind = kind, size = AppSettings.DEFAULT_BRUSH_SIZES.getValue(kind)), c.settings)
            assertEquals(1f, c.minSize, 0f)
            assertEquals(400f, c.maxSize, 0f)
        }
        assertEquals("eraser-hard", BrushPresets.classic(BrushKind.ERASER).id)
        assertEquals(4, BrushPresets.group(BrushGroup.CLASSIC).size)
        assertSame(BrushPresets.classic(BrushKind.PEN), BrushPresets.orDefault("brush-from-the-future"))
        assertSame(BrushPresets.classic(BrushKind.PEN), BrushPresets.orDefault(null))
        assertNull(BrushPresets.byId("nope"))
    }

    // ------------------------------------------------------------ AC2: taper per the owner decision

    @Test
    fun `taper - brush pen strong in and out, G-pen and inkers light, calligraphy out only, Classic none`() {
        val bp = dyn("brush-pen")
        assertTrue(bp.taperIn >= 2f && bp.taperOut >= 2f && bp.taperTip <= 0.1f)
        for (id in listOf("g-pen", "inker-fine", "inker-bold")) {
            val d = dyn(id)
            assertTrue("$id tapers both ends", d.taperIn > 0f && d.taperOut > 0f)
            assertTrue("$id lightly", d.taperIn <= 1.5f && d.taperOut <= 1.5f && d.taperTip >= 0.25f)
            assertTrue("$id lighter than the brush pen", d.taperIn < bp.taperIn && d.taperOut < bp.taperOut)
        }
        val cal = dyn("calligraphy")
        assertEquals(0f, cal.taperIn, 0f)
        assertTrue(cal.taperOut > 0f)
        for (kind in listOf(BrushKind.PEN, BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH)) {
            assertFalse("$kind", BrushPresets.classic(kind).settings.effectiveDynamics.hasTaper)
        }
        // The calligraphy nib is a flat tip held at an angle (the pen's lean wins when the S Pen reports one).
        assertEquals(BrushTip.FLAT, p("calligraphy").settings.tip)
        assertEquals(45f, cal.nibAngle)
        assertNull("no nib unless asked", BrushDynamics().nibAngle)
    }

    // ------------------------------------------------------------ AC3, AC4: grades and markers

    @Test
    fun `harder graphite grades are lighter, bite the grain more and are thinner`() {
        val grades = BrushPresets.GRADES.map { BrushPresets.graphite(it) }
        assertEquals("Pencil HB", BrushPresets.graphite("HB").name)
        grades.zipWithNext().forEach { (hard, soft) ->
            assertTrue("${hard.name} lighter", hard.settings.opacity < soft.settings.opacity)
            assertTrue("${hard.name} builds slower", hard.settings.flow < soft.settings.flow)
            assertTrue("${hard.name} thinner", hard.settings.size < soft.settings.size)
            val hb = requireNotNull(hard.settings.grain).strength
            val sb = requireNotNull(soft.settings.grain).strength
            assertTrue("${hard.name} bites more", hb > sb)
        }
        assertTrue(grades.all { it.settings.tip == BrushTip.PENCIL })
        assertEquals(1f, grades.last().settings.opacity, 1e-6f)
    }

    @Test
    fun `markers build up within a stroke up to their opacity, and the ballpoint is low flow`() {
        val markers = BrushPresets.group(BrushGroup.MARKERS)
        assertEquals(
            listOf("Fine marker", "Medium marker", "Bullet marker", "Chisel marker", "Wide marker", "Brush-tip marker"),
            markers.map { it.name },
        )
        markers.forEach { assertTrue(it.id, it.settings.opacity < 1f && it.settings.flow < 1f) }
        assertTrue(p("marker-chisel").settings.tip == BrushTip.FLAT && dyn("marker-chisel").nibAngle != null)
        assertTrue(p("ballpoint").settings.flow <= 0.5f)
        assertEquals(0xFF5B9BD5.toInt(), p("pencil-blue").color)
        assertTrue(all.filter { it.id != "pencil-blue" }.all { it.color == null })
    }

    // ------------------------------------------------------------ memory

    @Test
    fun `each brush remembers its own size, opacity and flow, clamped to its range`() {
        val g = p("pencil-2b")
        var s = AppSettings()
        assertEquals(g.defaults, s.memoryFor(g))
        s = s.withBrushMemory(g, BrushMemory(size = 20f, opacity = 0.5f, flow = 0.3f))
        assertEquals(BrushMemory(20f, 0.5f, 0.3f), s.memoryFor(g))
        // Other brushes are untouched.
        assertEquals(p("chalk").defaults, s.memoryFor(p("chalk")))
        s = s.withBrushMemory(g, BrushMemory(size = 900f, opacity = 0f, flow = 0f))
        assertEquals(BrushMemory(g.maxSize, 0.01f, AppSettings.MIN_FLOW), s.memoryFor(g))
        val nan = AppSettings(presetMemory = mapOf(g.id to BrushMemory(Float.NaN, Float.NaN, Float.NaN))).sanitized()
        assertEquals(g.defaults, nan.memoryFor(g))
    }

    @Test
    fun `the Classic brushes keep their size and flow in the per-kind memory they always used`() {
        val pen = BrushPresets.classic(BrushKind.PEN)
        val old = AppSettings().withBrushSize(BrushKind.PEN, 33f).withBrushFlow(BrushKind.PEN, 0.4f)
        assertEquals(BrushMemory(33f, 1f, 0.4f), old.memoryFor(pen))
        val next = old.withBrushMemory(pen, BrushMemory(18f, 0.6f, 0.7f))
        assertEquals(18f, next.sizeFor(BrushKind.PEN), 0f)
        assertEquals(0.7f, next.flowFor(BrushKind.PEN), 1e-6f)
        assertEquals(BrushMemory(18f, 0.6f, 0.7f), next.memoryFor(pen))
        // Setting the old way still shows up.
        assertEquals(50f, next.withBrushSize(BrushKind.PEN, 50f).memoryFor(pen).size, 0f)
    }

    @Test
    fun `memory for a brush this version doesn't know is kept, and the current brush defaults to the Classic pen`() {
        val s = AppSettings(presetMemory = mapOf("future-brush" to BrushMemory(5000f, 3f, -1f))).sanitized()
        assertEquals(BrushMemory(5000f, 3f, -1f), s.presetMemory["future-brush"])
        assertEquals("classic-pen", AppSettings().brushPreset)
    }

    @Test
    fun `a preset becomes a brush in the user's colour, stabilizer and pressure curve`() {
        val b = p("brush-pen").brush(BrushMemory(30f, 0.8f, 0.9f), 0xFF112233.toInt(), 7, PressureCurveKind.FIRM)
        assertEquals(30f, b.size, 0f)
        assertEquals(0.8f, b.opacity, 0f)
        assertEquals(0.9f, b.flow, 0f)
        assertEquals(0xFF112233.toInt(), b.color)
        assertEquals(7, b.stabilizer)
        assertEquals(PressureCurveKind.FIRM, b.pressureCurve)
        assertEquals(p("brush-pen").settings.dynamics, b.dynamics)
    }

    // ------------------------------------------------------------ AC5: the preview stroke

    @Test
    fun `the preview stroke is the same every time, inside the strip, light then hard then lifting`() {
        val a = PresetPreview.stroke()
        assertEquals(a, PresetPreview.stroke())
        assertTrue(a.size > 50)
        assertTrue(a.all { it.x in 0f..PresetPreview.WIDTH.toFloat() && it.y in 0f..PresetPreview.HEIGHT.toFloat() })
        assertTrue(a.first().pressure < 0.5f && a.last().pressure < 0.5f)
        assertEquals(1f, a.maxOf { it.pressure }, 0.01f)
        a.zipWithNext().forEach { (p0, p1) -> assertTrue(p1.time > p0.time) }
        // Wide brushes are drawn smaller so they fit the strip.
        assertTrue(PresetPreview.brush(p("marker-wide")).size < PresetPreview.HEIGHT / 2f)
        assertEquals(p("fineliner").settings.size, PresetPreview.brush(p("fineliner")).size, 0f)
    }
}
