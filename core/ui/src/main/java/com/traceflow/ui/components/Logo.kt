package com.traceflow.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The TraceFlow mark, matching the launcher icon: a dimmed reference sheet, the ink sheet on top of
 * it, and a stroke traced across both, on the brand gradient tile.
 */
@Composable
fun TraceFlowLogo(
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size).semantics { contentDescription = "TraceFlow" }) {
        val s = this.size.minDimension
        val corner = CornerRadius(s * 0.28f)
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFFFF7A4D), Color(0xFFFF4D6D)), Offset.Zero, Offset(s, s)),
            cornerRadius = corner,
            size = Size(s, s),
        )
        val sheet = Size(s * 0.46f, s * 0.54f)
        val sheetCorner = CornerRadius(s * 0.07f)
        // Reference sheet, behind and to the right.
        drawRoundRect(
            color = Color.White.copy(alpha = 0.38f),
            topLeft = Offset(s * 0.33f, s * 0.17f),
            size = sheet,
            cornerRadius = sheetCorner,
        )
        // Ink sheet in front.
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(s * 0.21f, s * 0.29f),
            size = sheet,
            cornerRadius = sheetCorner,
        )
        // The traced stroke, crossing out of the ink sheet onto the reference.
        val stroke =
            Path().apply {
                moveTo(s * 0.27f, s * 0.70f)
                cubicTo(s * 0.36f, s * 0.44f, s * 0.48f, s * 0.70f, s * 0.57f, s * 0.48f)
                cubicTo(s * 0.62f, s * 0.36f, s * 0.70f, s * 0.31f, s * 0.78f, s * 0.33f)
            }
        drawPath(
            stroke,
            color = Color(0xFF1A0E09),
            style = Stroke(width = s * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
