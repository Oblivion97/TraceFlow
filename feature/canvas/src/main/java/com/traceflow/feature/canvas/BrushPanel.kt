package com.traceflow.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.FloodFill
import com.traceflow.core.domain.PressureCurve
import com.traceflow.core.domain.PuckMath
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.VerticalSlider
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * The brush panel opened from the brush puck (P2-02): size and opacity, stabilizer 0–10 and the
 * pressure curve. Size is remembered per brush; stabilizer and curve are global settings.
 */
@Composable
fun BrushPanel(
    size: Float,
    opacity: Float,
    stabilizer: Int,
    curve: PressureCurveKind,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onStabilizer: (Int) -> Unit,
    onCurve: (PressureCurveKind) -> Unit,
) {
    ChromePanel(shape = RoundedCornerShape(24.dp)) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VerticalSlider(
                value = PuckMath.sizeToFraction(size),
                onChange = { onSize(PuckMath.fractionToSize(it)) },
                label = "Size",
                valueText = "${size.toInt()}",
            )
            VerticalSlider(
                value = (opacity - PuckMath.MIN_OPACITY) / (1f - PuckMath.MIN_OPACITY),
                onChange = { onOpacity(PuckMath.MIN_OPACITY + it * (1f - PuckMath.MIN_OPACITY)) },
                label = "Opacity",
                valueText = "${(opacity * 100).toInt()}%",
            )
            Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Stabilizer",
                        style = MaterialTheme.typography.labelLarge,
                        color = TfColors.Text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (stabilizer == 0) "Off" else "$stabilizer",
                        style = MaterialTheme.typography.labelLarge,
                        color = TfColors.TextMuted,
                    )
                }
                Slider(
                    value = stabilizer.toFloat(),
                    onValueChange = { onStabilizer(it.roundToInt()) },
                    valueRange = 0f..10f,
                    steps = 9,
                    colors =
                        SliderDefaults.colors(
                            thumbColor = TfColors.Accent,
                            activeTrackColor = TfColors.Accent,
                            inactiveTrackColor = TfColors.PanelHighest,
                        ),
                    modifier = Modifier.semantics { contentDescription = "Stabilizer $stabilizer of 10" },
                )
                Text("Pressure", style = MaterialTheme.typography.labelLarge, color = TfColors.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PressureCurveKind.entries.forEach { c ->
                        CurveChip(c, c == curve, Modifier.weight(1f)) { onCurve(c) }
                    }
                }
            }
        }
    }
}

/** A tiny graph of pressure (x) against width (y) so the difference between curves is visible. */
@Composable
private fun CurveChip(
    curve: PressureCurveKind,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) TfColors.Accent else TfColors.PanelHigh
    val fg = if (selected) TfColors.OnAccent else TfColors.Text
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(width = 34.dp, height = 24.dp)) {
            val path = Path()
            for (i in 0..20) {
                val p = i / 20f
                val w = PressureCurve.width(1f, p, minRatio = 0f, gamma = curve.gamma)
                val pt = Offset(p * size.width, size.height - w * size.height)
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(path, fg, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(4.dp))
        Text(curve.label, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

/** Fill bucket options (P2-04), shown from the brush puck while the fill tool is active. */
@Composable
fun FillPanel(
    options: FillOptions,
    onChange: ((FillOptions) -> FillOptions) -> Unit,
) {
    ChromePanel(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.width(260.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LabeledStepSlider(
                "Tolerance",
                options.tolerance,
                0..FloodFill.MAX_TOLERANCE,
                "${options.tolerance}%",
            ) { v ->
                onChange { it.copy(tolerance = v) }
            }
            LabeledStepSlider(
                "Close gaps",
                options.gapClose,
                0..FloodFill.MAX_GAP,
                if (options.gapClose == 0) "Off" else "${options.gapClose} px",
            ) { v -> onChange { it.copy(gapClose = v) } }
            Text("Look at", style = MaterialTheme.typography.labelLarge, color = TfColors.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("This layer", !options.allLayers) { onChange { it.copy(allLayers = false) } }
                Pill("All layers", options.allLayers) { onChange { it.copy(allLayers = true) } }
            }
        }
    }
}

@Composable
private fun LabeledStepSlider(
    label: String,
    value: Int,
    range: IntRange,
    valueText: String,
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = TfColors.Text, modifier = Modifier.weight(1f))
        Text(valueText, style = MaterialTheme.typography.labelLarge, color = TfColors.TextMuted)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        colors =
            SliderDefaults.colors(
                thumbColor = TfColors.Accent,
                activeTrackColor = TfColors.Accent,
                inactiveTrackColor = TfColors.PanelHighest,
            ),
        modifier = Modifier.semantics { contentDescription = "$label $valueText" },
    )
}

@Composable
private fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) TfColors.OnAccent else TfColors.Text,
        modifier =
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) TfColors.Accent else TfColors.PanelHigh)
                .semantics { this.selected = selected }
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
