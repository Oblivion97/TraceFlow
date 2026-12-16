package com.traceflow.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.ColorDot
import com.traceflow.ui.theme.TfColors
import android.graphics.Color as AColor

private val HueStops = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color.hsv(it % 360f, 1f, 1f) }

/** HSV colour editor with recent colours. Returns an opaque ARGB int. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    initial: Int,
    recent: List<Int>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val start = remember(initial) { FloatArray(3).also { AColor.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val current = AColor.HSVToColor(floatArrayOf(hue, sat, value))

    Dialog(onDismissRequest = onDismiss) {
        ChromePanel(shape = RoundedCornerShape(28.dp), modifier = Modifier.width(360.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Colour", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    BeforeAfter(before = initial, after = current)
                }

                SatValSquare(hue, sat, value) { s, v ->
                    sat = s
                    value = v
                }
                HueBar(hue) { hue = it }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        colorToHex(current),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "H ${hue.toInt()}°  S ${(sat * 100).toInt()}%  B ${(value * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = TfColors.TextMuted,
                    )
                }

                if (recent.isNotEmpty()) {
                    Text("Recent", style = MaterialTheme.typography.labelMedium, color = TfColors.TextMuted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recent.forEach { c ->
                            ColorDot(
                                Color(c),
                                30.dp,
                                selected = c == current,
                                modifier =
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            val hsv = FloatArray(3).also { AColor.colorToHSV(c, it) }
                                            hue = hsv[0]
                                            sat = hsv[1]
                                            value = hsv[2]
                                        }
                                        .semantics { contentDescription = "Recent colour ${colorToHex(c)}" },
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TfColors.TextMuted) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onPick(current) },
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = TfColors.Accent,
                                contentColor = TfColors.OnAccent,
                            ),
                    ) { Text("Use colour") }
                }
            }
        }
    }
}

@Composable
private fun BeforeAfter(
    before: Int,
    after: Int,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .semantics { contentDescription = "Old colour ${colorToHex(before)}, new colour ${colorToHex(after)}" },
    ) {
        Box(Modifier.size(width = 36.dp, height = 32.dp).background(Color(before)))
        Box(Modifier.size(width = 36.dp, height = 32.dp).background(Color(after)))
    }
}

/** Runs [onDrag] with the pointer position for the whole press, so a tap and a drag both work. */
private suspend fun PointerInputScope.trackPress(onDrag: (Offset) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        onDrag(down.position)
        down.consume()
        while (true) {
            val event = awaitPointerEvent()
            val c = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            onDrag(c.position)
            c.consume()
        }
    }
}

@Composable
private fun SatValSquare(
    hue: Float,
    sat: Float,
    value: Float,
    onChange: (Float, Float) -> Unit,
) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.25f)
            .clip(RoundedCornerShape(16.dp))
            .semantics { contentDescription = "Saturation and brightness" }
            .pointerInput(Unit) {
                trackPress { p ->
                    onChange(
                        (p.x / size.width).coerceIn(0f, 1f),
                        (1f - p.y / size.height).coerceIn(0f, 1f),
                    )
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        // Keep the thumb fully inside the rounded square so it never gets clipped at the edges.
        val inset = 14.dp.toPx()
        val c =
            Offset(
                (sat * size.width).coerceIn(inset, size.width - inset),
                ((1f - value) * size.height).coerceIn(inset, size.height - inset),
            )
        drawCircle(Color.Black.copy(alpha = 0.35f), radius = 13.dp.toPx(), center = c, style = Stroke(5.dp.toPx()))
        drawCircle(Color.White, radius = 12.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
    }
}

@Composable
private fun HueBar(
    hue: Float,
    onChange: (Float) -> Unit,
) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics { contentDescription = "Hue ${hue.toInt()} degrees" }
            .pointerInput(Unit) { trackPress { p -> onChange((p.x / size.width).coerceIn(0f, 1f) * 359.9f) } },
    ) {
        drawRect(Brush.horizontalGradient(HueStops))
        val x = (hue / 360f) * size.width
        val center = Offset(x.coerceIn(size.height / 2f, size.width - size.height / 2f), size.height / 2f)
        drawCircle(Color.hsv(hue, 1f, 1f), radius = size.height / 2f - 3.dp.toPx(), center = center)
        drawCircle(Color.White, radius = size.height / 2f - 3.dp.toPx(), center = center, style = Stroke(3.dp.toPx()))
    }
}
