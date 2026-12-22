package com.traceflow.core.domain

import com.traceflow.core.domain.model.BrushDynamics
import com.traceflow.core.domain.model.BrushGroup
import com.traceflow.core.domain.model.BrushJitter
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushPreset
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.BrushTip
import com.traceflow.core.domain.model.DynamicsCurve
import com.traceflow.core.domain.model.PaperGrain
import kotlin.math.pow

/**
 * The sketching and inking sets (B-04), as data. Our own designs and names. Every brush is a [BrushSettings]
 * combination of the B-01…B-03 engine features; nothing here draws.
 *
 * Taper (owner decision 2026-12-17): the brush pen tapers strongly in and out, the G-pen and inkers lightly,
 * calligraphy out only, and the Classic Pen, Pencil and Marker not at all.
 */
object BrushPresets {
    /** Pixels per millimetre at 300 dpi: technical pen widths are given in mm. */
    const val PX_PER_MM = 11.8f

    const val DEFAULT_ID = "classic-pen"
    const val HARD_ERASER_ID = "eraser-hard"

    /** Graphite grades, hardest to softest. */
    val GRADES = listOf("4H", "2H", "H", "F", "HB", "B", "2B", "3B", "4B", "5B", "6B", "7B", "8B", "9B")

    /** Technical pen widths in mm. */
    val PEN_WIDTHS_MM = listOf("0.1", "0.2", "0.3", "0.5", "0.8")

    val all: List<BrushPreset> by lazy { sketch() + ink() + markers() + erase() + classic() }

    private val byId: Map<String, BrushPreset> by lazy { all.associateBy { it.id } }

    fun byId(id: String?): BrushPreset? = id?.let { byId[it] }

    /** [id]'s brush, or the Classic Pen for an unknown id (a setting written by a newer version). */
    fun orDefault(id: String?): BrushPreset = byId(id) ?: classic(BrushKind.PEN)

    /** The brush the tool rail's [kind] button picks: today's brush of that kind (the Hard eraser for the eraser). */
    fun classic(kind: BrushKind): BrushPreset = all.first { it.classic && it.kind == kind }

    fun group(g: BrushGroup): List<BrushPreset> = all.filter { it.group == g }

    fun graphite(grade: String): BrushPreset = all.first { it.id == "pencil-${grade.lowercase()}" }

    // ------------------------------------------------------------ Sketch

    private fun sketch(): List<BrushPreset> =
        GRADES.mapIndexed { i, grade -> graphite(grade, i / (GRADES.size - 1f)) } + pencils() + dryMedia()

    private fun pencils(): List<BrushPreset> =
        listOf(
            BrushPreset(
                "pencil-mechanical",
                "Mechanical pencil",
                BrushGroup.SKETCH,
                pen(
                    size = 5f,
                    opacity = 0.8f,
                    flow = 0.6f,
                    tip = BrushTip.PENCIL,
                    grain = PaperGrain(strength = 0.6f, scale = 0.8f),
                    // A thin lead barely spreads with pressure and can't be laid on its side.
                    dynamics = BrushDynamics(size = DynamicsCurve.ramp(0.85f), opacity = DynamicsCurve.ramp(0.3f)),
                ),
                minSize = 1f,
                maxSize = 20f,
            ),
            BrushPreset(
                "pencil-blue",
                "Blue sketch pencil",
                BrushGroup.SKETCH,
                pen(
                    size = 7f,
                    opacity = 0.7f,
                    flow = 0.5f,
                    tip = BrushTip.PENCIL,
                    grain = PaperGrain(strength = 0.5f),
                    dynamics = pencilDynamics(sizeMin = 0.5f, opacityMin = 0.2f),
                ),
                minSize = 1f,
                maxSize = 40f,
                color = BLUE_PENCIL,
            ),
        )

    private fun dryMedia(): List<BrushPreset> =
        listOf(
            BrushPreset(
                "charcoal-vine",
                "Vine charcoal",
                BrushGroup.SKETCH,
                pen(
                    size = 22f,
                    opacity = 0.75f,
                    flow = 0.45f,
                    tip = BrushTip.CHARCOAL,
                    grain = PaperGrain(strength = 0.75f, scale = 1.6f),
                    dynamics = pencilDynamics(sizeMin = 0.5f, opacityMin = 0.3f, tiltSize = 1.2f, flatten = 0.5f),
                ),
                minSize = 2f,
                maxSize = 120f,
            ),
            BrushPreset(
                "charcoal-compressed",
                "Compressed charcoal",
                BrushGroup.SKETCH,
                pen(
                    size = 26f,
                    opacity = 1f,
                    flow = 0.8f,
                    tip = BrushTip.CHARCOAL,
                    grain = PaperGrain(strength = 0.45f, scale = 1.4f),
                    dynamics = pencilDynamics(sizeMin = 0.6f, opacityMin = 0.45f, tiltSize = 1f, flatten = 0.5f),
                ),
                minSize = 2f,
                maxSize = 120f,
            ),
            BrushPreset(
                "chalk",
                "Chalk",
                BrushGroup.SKETCH,
                pen(
                    size = 30f,
                    opacity = 0.9f,
                    flow = 0.6f,
                    tip = BrushTip.CHALK,
                    grain = PaperGrain(strength = 0.7f, scale = 2.2f),
                    dynamics = pencilDynamics(sizeMin = 0.6f, opacityMin = 0.4f, tiltSize = 1.2f, flatten = 0.5f),
                ),
                minSize = 2f,
                maxSize = 160f,
            ),
            BrushPreset(
                "conte",
                "Conté crayon",
                BrushGroup.SKETCH,
                pen(
                    size = 16f,
                    opacity = 1f,
                    flow = 0.8f,
                    tip = BrushTip.CHALK,
                    grain = PaperGrain(strength = 0.55f, scale = 1.4f),
                    jitter = BrushJitter(size = 0.1f, angle = 1f, position = 0.03f),
                    // A square stick: on its side it makes a broad, flat band.
                    dynamics = pencilDynamics(sizeMin = 0.7f, opacityMin = 0.5f, tiltSize = 1.5f, flatten = 0.7f),
                ),
                minSize = 2f,
                maxSize = 100f,
            ),
        )

    /**
     * A graphite grade at softness [t] (0 = 4H, 1 = 9B). Hardness is grain bite and maximum darkness: a hard
     * lead stays light and leaves more of the paper's tooth showing; a soft one goes darker, wider and fills more
     * of the tooth.
     */
    private fun graphite(
        grade: String,
        t: Float,
    ): BrushPreset =
        BrushPreset(
            "pencil-${grade.lowercase()}",
            "Pencil $grade",
            BrushGroup.SKETCH,
            // Size, darkness and flow step by the same ratio from grade to grade (we see tone on a ratio scale), so
            // neighbouring grades differ as clearly at the hard end as at the soft end.
            pen(
                size = ratioLerp(3.5f, 13f, t),
                opacity = ratioLerp(0.55f, 1f, t),
                flow = ratioLerp(0.7f, 1f, t),
                tip = BrushTip.PENCIL,
                // Same paper for every grade, so only the bite changes from grade to grade.
                grain = PaperGrain(strength = lerp(0.7f, 0.25f, t)),
                dynamics = pencilDynamics(sizeMin = lerp(0.6f, 0.4f, t), opacityMin = 0.3f),
            ),
            minSize = 1f,
            maxSize = 60f,
        )

    // ------------------------------------------------------------ Ink

    private fun ink(): List<BrushPreset> = pens() + nibs()

    private fun pens(): List<BrushPreset> =
        listOf(
            BrushPreset(
                "fineliner",
                "Fineliner",
                BrushGroup.INK,
                pen(size = 4.5f, dynamics = BrushDynamics(size = DynamicsCurve.ramp(0.85f))),
                minSize = 1f,
                maxSize = 30f,
            ),
        ) +
            PEN_WIDTHS_MM.map { mm ->
                BrushPreset(
                    "techpen-${mm.replace(".", "")}",
                    "Technical pen $mm",
                    BrushGroup.INK,
                    // An even line whatever the pressure or speed.
                    pen(size = mm.toFloat() * PX_PER_MM, dynamics = BrushDynamics()),
                    minSize = MIN_TECH,
                    maxSize = 30f,
                )
            }

    private fun nibs(): List<BrushPreset> =
        listOf(
            BrushPreset(
                "g-pen",
                "G-pen",
                BrushGroup.INK,
                pen(
                    size = 9f,
                    // A flexible dip nib: hairlines at a light touch, swelling under pressure, a light taper.
                    dynamics =
                        BrushDynamics(
                            size = DynamicsCurve.ramp(0.1f, gamma = 1.6f),
                            speedThinning = 0.2f,
                            taperIn = 0.8f,
                            taperOut = 1.5f,
                            taperTip = 0.3f,
                        ),
                ),
                minSize = 1f,
                maxSize = 60f,
            ),
            BrushPreset(
                "brush-pen",
                "Brush pen",
                BrushGroup.INK,
                pen(
                    size = 20f,
                    // Thin entry, full belly, thin flick.
                    dynamics =
                        BrushDynamics(
                            size = DynamicsCurve.ramp(0.08f, gamma = 1.2f),
                            speedThinning = 0.5f,
                            taperIn = 2.5f,
                            taperOut = 4f,
                            taperTip = 0.06f,
                        ),
                ),
                minSize = 2f,
                maxSize = 120f,
            ),
            BrushPreset(
                "ballpoint",
                "Ballpoint",
                BrushGroup.INK,
                // Low flow: a light touch gives a faint line that darkens with pressure and going over it.
                pen(
                    size = 3.5f,
                    opacity = 0.95f,
                    flow = 0.45f,
                    dynamics = BrushDynamics(size = DynamicsCurve.ramp(0.75f), flow = DynamicsCurve.ramp(0.5f)),
                ),
                minSize = 1f,
                maxSize = 20f,
            ),
            inker("inker-fine", "Inker fine", size = 6f, sizeMin = 0.3f),
            inker("inker-bold", "Inker bold", size = 16f, sizeMin = 0.35f),
            BrushPreset(
                "calligraphy",
                "Calligraphy nib",
                BrushGroup.INK,
                pen(
                    size = 24f,
                    tip = BrushTip.FLAT,
                    // Held at 45° unless the S Pen reports a lean; tapers out only, like a lifted nib.
                    dynamics =
                        BrushDynamics(
                            size = DynamicsCurve.ramp(0.6f),
                            taperOut = 1.5f,
                            taperTip = 0.3f,
                            nibAngle = 45f,
                        ),
                ),
                minSize = 4f,
                maxSize = 120f,
            ),
        )

    private fun inker(
        id: String,
        name: String,
        size: Float,
        sizeMin: Float,
    ) = BrushPreset(
        id,
        name,
        BrushGroup.INK,
        pen(
            size = size,
            dynamics =
                BrushDynamics(
                    size = DynamicsCurve.ramp(sizeMin),
                    speedThinning = 0.15f,
                    taperIn = 1f,
                    taperOut = 1.5f,
                    taperTip = 0.35f,
                ),
        ),
        minSize = 1f,
        maxSize = 80f,
    )

    // ------------------------------------------------------------ Markers

    /**
     * Markers lay down part of their ink per pass (flow below 100 %), so going back over the colour within a
     * stroke darkens it, but never past the marker's opacity, which caps the stroke.
     */
    private fun markers(): List<BrushPreset> =
        listOf(
            marker("marker-fine", "Fine marker", pen(size = 5f, opacity = 0.85f, flow = 0.7f), 1f, 30f),
            marker("marker-medium", "Medium marker", pen(size = 12f, opacity = 0.8f, flow = 0.65f), 2f, 60f),
            marker(
                "marker-bullet",
                "Bullet marker",
                pen(size = 20f, opacity = 0.75f, flow = 0.6f, dynamics = BrushDynamics(DynamicsCurve.ramp(0.85f))),
                2f,
                80f,
            ),
            marker(
                "marker-chisel",
                "Chisel marker",
                pen(size = 28f, opacity = 0.75f, flow = 0.6f, tip = BrushTip.FLAT, dynamics = nib(30f)),
                4f,
                120f,
            ),
            marker(
                "marker-wide",
                "Wide marker",
                pen(size = 56f, opacity = 0.7f, flow = 0.55f, tip = BrushTip.FLAT, dynamics = nib(0f)),
                8f,
                200f,
            ),
            marker(
                "marker-brush",
                "Brush-tip marker",
                pen(
                    size = 18f,
                    opacity = 0.75f,
                    flow = 0.6f,
                    dynamics =
                        BrushDynamics(
                            size = DynamicsCurve.ramp(0.15f),
                            taperIn = 1f,
                            taperOut = 2f,
                            taperTip = 0.3f,
                        ),
                ),
                2f,
                100f,
            ),
        )

    private fun marker(
        id: String,
        name: String,
        settings: BrushSettings,
        minSize: Float,
        maxSize: Float,
    ) = BrushPreset(id, name, BrushGroup.MARKERS, settings, minSize, maxSize)

    // ------------------------------------------------------------ Erase

    private fun erase(): List<BrushPreset> =
        listOf(
            // Today's eraser, exactly: the rail's eraser button and the Classic set use it.
            BrushPreset(
                HARD_ERASER_ID,
                "Hard eraser",
                BrushGroup.ERASE,
                BrushSettings(kind = BrushKind.ERASER, size = AppSizes.ERASER),
                minSize = 1f,
                classic = true,
            ),
            BrushPreset(
                "eraser-soft",
                "Soft eraser",
                BrushGroup.ERASE,
                BrushSettings(
                    kind = BrushKind.ERASER,
                    size = 60f,
                    flow = 0.5f,
                    tip = BrushTip.SOFT_ROUND,
                    dynamics = BrushDynamics(size = DynamicsCurve.ramp(0.5f)),
                ),
                minSize = 2f,
            ),
            BrushPreset(
                "eraser-textured",
                "Textured eraser",
                BrushGroup.ERASE,
                BrushSettings(
                    kind = BrushKind.ERASER,
                    size = 40f,
                    flow = 0.8f,
                    tip = BrushTip.CHALK,
                    grain = PaperGrain(strength = 0.6f, scale = 1.4f),
                    dynamics = BrushDynamics(size = DynamicsCurve.ramp(0.5f)),
                ),
                minSize = 2f,
            ),
        )

    // ------------------------------------------------------------ Classic

    /** Today's brushes, exactly: no tip, grain, jitter, taper or dynamics override. */
    private fun classic(): List<BrushPreset> =
        listOf(
            classic("classic-pen", "Classic pen", BrushKind.PEN, AppSizes.PEN),
            classic("classic-pencil", "Classic pencil", BrushKind.PENCIL, AppSizes.PENCIL),
            classic("classic-marker", "Classic marker", BrushKind.MARKER, AppSizes.MARKER),
            classic("classic-airbrush", "Classic airbrush", BrushKind.AIRBRUSH, AppSizes.AIRBRUSH),
        )

    private fun classic(
        id: String,
        name: String,
        kind: BrushKind,
        size: Float,
    ) = BrushPreset(id, name, BrushGroup.CLASSIC, BrushSettings(kind = kind, size = size), 1f, classic = true)

    /** Narrowest technical pen size, so 0.1 mm (1.2 px) fits its own range. */
    private const val MIN_TECH = 0.5f

    /** Non-photo blue: construction lines that stay out of the way of the ink. */
    private const val BLUE_PENCIL = 0xFF5B9BD5.toInt()

    /** The classic brushes' default sizes ([com.traceflow.core.domain.model.AppSettings.DEFAULT_BRUSH_SIZES]). */
    private object AppSizes {
        const val PEN = 12f
        const val PENCIL = 8f
        const val MARKER = 24f
        const val AIRBRUSH = 60f
        const val ERASER = 40f
    }
}

// ------------------------------------------------------------ helpers

/** A drawing brush on the Pen kind, which adds nothing of its own (no opacity factor or size scaling). */
@Suppress("LongParameterList")
private fun pen(
    size: Float,
    opacity: Float = 1f,
    flow: Float = 1f,
    tip: BrushTip? = null,
    grain: PaperGrain? = null,
    jitter: BrushJitter? = null,
    dynamics: BrushDynamics = BrushDynamics(),
) = BrushSettings(
    kind = BrushKind.PEN,
    size = size,
    opacity = opacity,
    flow = flow,
    dynamics = dynamics,
    tip = tip,
    grain = grain,
    jitter = jitter,
)

private fun pencilDynamics(
    sizeMin: Float,
    opacityMin: Float,
    tiltSize: Float = 1.5f,
    flatten: Float = 0.6f,
) = BrushDynamics(
    size = DynamicsCurve.ramp(sizeMin),
    opacity = DynamicsCurve.ramp(opacityMin),
    tiltSize = tiltSize,
    tiltFlatten = flatten,
)

private fun lerp(
    a: Float,
    b: Float,
    t: Float,
) = a + (b - a) * t

/** From [a] to [b] (both > 0) in equal ratios. */
private fun ratioLerp(
    a: Float,
    b: Float,
    t: Float,
) = a * (b / a).toDouble().pow(t.toDouble()).toFloat()

private fun nib(angle: Float) = BrushDynamics(nibAngle = angle)
