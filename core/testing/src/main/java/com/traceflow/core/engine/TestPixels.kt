package com.traceflow.core.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.BrushSettings
import com.traceflow.core.domain.model.StrokePoint

/** Helpers shared by the Robolectric engine tests. */
object TestPixels {
    fun pixels(b: Bitmap): IntArray =
        IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    fun solid(
        w: Int,
        h: Int,
        color: Int,
    ): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    fun countMatching(
        b: Bitmap,
        predicate: (Int) -> Boolean,
    ): Int = pixels(b).count(predicate)

    /** Draws a straight pen stroke on the active layer and commits it. Returns the block reason, if any. */
    fun stroke(
        ed: Editor,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        color: Int = Color.BLUE,
        size: Float = 6f,
        kind: BrushKind = BrushKind.PEN,
    ): String? {
        // Stabilizer 0 keeps the geometry predictable.
        val brush = BrushSettings(kind = kind, size = size, color = color, opacity = 1f, stabilizer = 0)
        val reason = ed.beginStroke(StrokePoint(x0, y0, 1f), brush)
        if (reason != null) return reason
        val steps = 8
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            ed.addPoint(StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 1f))
        }
        ed.endStroke(StrokePoint(x1, y1, 1f))
        return null
    }

    fun isBlueish(c: Int) = Color.blue(c) > 200 && Color.red(c) < 80 && Color.green(c) < 80 && Color.alpha(c) > 200

    fun isRedish(c: Int) = Color.red(c) > 120 && Color.blue(c) < Color.red(c) - 40 && Color.alpha(c) > 0
}
