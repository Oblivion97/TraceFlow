package com.traceflow.feature.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.BrushPresets
import com.traceflow.core.domain.FloodFill
import com.traceflow.core.domain.PressureCurve
import com.traceflow.core.domain.PuckMath
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.BrushGroup
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.VerticalSlider
import com.traceflow.ui.glass.LiquidSlider
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * The brush panel opened from the brush puck (P2-02): size and opacity, stabilizer 0–10 and the
 * pressure curve. Size is remembered per brush; stabilizer and curve are global settings. Its header names the
 * brush in use and opens the brush list (B-04) in place of the sliders.
 */
@Composable
fun BrushPanel(
    size: Float,
    opacity: Float,
    flow: Float,
    stabilizer: Int,
    curve: PressureCurveKind,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onFlow: (Float) -> Unit,
    onStabilizer: (Int) -> Unit,
    onCurve: (PressureCurveKind) -> Unit,
    brushes: BrushListState = BrushListState(),
    onPickBrush: (String) -> Unit = {},
    onOpenBrushes: () -> Unit = {},
) {
    var showList by rememberSaveable { mutableStateOf(false) }
    ChromePanel(shape = RoundedCornerShape(24.dp)) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BrushHeader(brushes.currentName, showList) {
                showList = !showList
                if (showList) onOpenBrushes()
            }
            if (showList) {
                BrushList(brushes, onPickBrush)
            } else {
                BrushSliders(size, opacity, flow, stabilizer, curve, onSize, onOpacity, onFlow, onStabilizer, onCurve)
            }
        }
    }
}

/** What the brush list shows: every brush by group, the one in use, and the preview strips made so far. */
data class BrushListState(
    val current: String = BrushPresets.DEFAULT_ID,
    val previews: Map<String, ImageBitmap> = emptyMap(),
) {
    val currentName: String get() = BrushPresets.orDefault(current).name
}

/** The brush in use, as a button that opens and closes the brush list. */
@Composable
private fun BrushHeader(
    name: String,
    open: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (open) TfColors.AccentSoft else TfColors.PanelHigh)
            .semantics {
                contentDescription = if (open) "Close the brush list" else "Brush: $name. Open the brush list"
            }
            .liquidClickable(role = Role.Button, onClick = onToggle)
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(name, style = MaterialTheme.typography.labelLarge, color = TfColors.Text)
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = TfColors.TextMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The brushes grouped Sketch / Ink / Markers / Erase / Classic, each with its preview stroke. */
@Composable
private fun BrushList(
    state: BrushListState,
    onPick: (String) -> Unit,
) {
    LazyColumn(
        Modifier.width(BRUSH_LIST_WIDTH).height(BRUSH_LIST_HEIGHT),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (group in BrushGroup.entries) {
            item(key = "group-${group.name}") {
                Text(
                    group.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = TfColors.TextMuted,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                )
            }
            items(BrushPresets.group(group), key = { it.id }) { p ->
                BrushRow(p.name, state.previews[p.id], p.id == state.current) { onPick(p.id) }
            }
        }
    }
}

@Composable
private fun BrushRow(
    name: String,
    preview: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) TfColors.AccentSoft else TfColors.PanelHigh.copy(alpha = 0.5f))
            .then(if (selected) Modifier.border(1.dp, TfColors.Accent.copy(alpha = 0.7f), shape) else Modifier)
            .semantics {
                this.selected = selected
                contentDescription = name
            }
            .liquidClickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The stroke this brush really paints, in the panel's text colour.
        val strip = Modifier.size(width = PREVIEW_WIDTH, height = PREVIEW_HEIGHT)
        if (preview != null) {
            Image(preview, contentDescription = null, modifier = strip, colorFilter = ColorFilter.tint(TfColors.Text))
        } else {
            Spacer(strip)
        }
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            color = TfColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val BRUSH_LIST_WIDTH = 360.dp
private val BRUSH_LIST_HEIGHT = 320.dp

// Half the preview's pixel size (240 × 56), so it is sharp at about 2× density.
private val PREVIEW_WIDTH = 120.dp
private val PREVIEW_HEIGHT = 28.dp

@Composable
private fun BrushSliders(
    size: Float,
    opacity: Float,
    flow: Float,
    stabilizer: Int,
    curve: PressureCurveKind,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onFlow: (Float) -> Unit,
    onStabilizer: (Int) -> Unit,
    onCurve: (PressureCurveKind) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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
        // Flow: ink per pass. Low flow builds up gradually, like a soft pencil (B-01).
        VerticalSlider(
            value = (flow - AppSettings.MIN_FLOW) / (1f - AppSettings.MIN_FLOW),
            onChange = { onFlow(AppSettings.MIN_FLOW + it * (1f - AppSettings.MIN_FLOW)) },
            label = "Flow",
            valueText = "${(flow * 100).toInt()}%",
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
            LiquidSlider(
                value = stabilizer.toFloat(),
                onValueChange = { onStabilizer(it.roundToInt()) },
                valueRange = 0f..10f,
                steps = 9,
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
            .liquidClickable(role = Role.RadioButton, onClick = onClick)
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
    LiquidSlider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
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
                .liquidClickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
