package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.traceflow.core.domain.PresetPreview
import com.traceflow.core.domain.model.BrushPreset

/**
 * Preview strips for the brush list (B-04): each brush draws [PresetPreview]'s stroke through the real engine, in
 * a small private document of its own (never the open drawing), so the picture is exactly what the brush paints.
 * Any thread: nothing here is shared with the open drawing, and the tip and grain images it reads are immutable.
 */
object BrushPreviews {
    /**
     * [preset]'s preview: black ink on transparent. An eraser's preview shows what it removes from solid ink, drawn
     * the same way, so erasers are as easy to tell apart as brushes.
     */
    fun render(
        preset: BrushPreset,
        width: Int = PresetPreview.WIDTH,
        height: Int = PresetPreview.HEIGHT,
    ): Bitmap {
        val ed = Editor(width, height, "Preview")
        val layer = requireNotNull(ed.addRasterLayer()) { "a preview canvas always has room for one layer" }
        if (preset.isEraser) layer.bitmap.eraseColor(Color.BLACK)
        val pts = PresetPreview.stroke(width, height)
        val reason = ed.beginStroke(pts.first(), PresetPreview.brush(preset, height))
        check(reason == null) { "preview stroke refused: $reason" }
        for (p in pts.drop(1)) ed.addPoint(p)
        ed.endStroke(pts.last())
        val ink = layer.bitmap
        if (!preset.isEraser) return ink
        // What was erased becomes the ink.
        val px = IntArray(width * height)
        ink.getPixels(px, 0, width, 0, 0, width, height)
        for (i in px.indices) px[i] = Color.argb(OPAQUE - Color.alpha(px[i]), 0, 0, 0)
        return Bitmap.createBitmap(px, width, height, Bitmap.Config.ARGB_8888)
    }

    private const val OPAQUE = 255
}
