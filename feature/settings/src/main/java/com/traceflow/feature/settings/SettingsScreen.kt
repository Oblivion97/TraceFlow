package com.traceflow.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.core.domain.model.CANVAS_PRESETS
import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.PressureCurveKind
import com.traceflow.core.domain.model.SideButtonAction
import com.traceflow.core.domain.model.ThemeMode
import com.traceflow.core.domain.model.UiMode
import com.traceflow.ui.glass.GlassAurora
import com.traceflow.ui.glass.GlassCircleButton
import com.traceflow.ui.glass.GlassPanel
import com.traceflow.ui.glass.LargeTitle
import com.traceflow.ui.glass.LiquidSegmented
import com.traceflow.ui.glass.LiquidSlider
import com.traceflow.ui.glass.LiquidSwitch
import com.traceflow.ui.glass.LocalBackdrop
import com.traceflow.ui.glass.PublishScreenBackdrop
import com.traceflow.ui.glass.backdropSource
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.glass.liquidToggleable
import com.traceflow.ui.glass.rememberBackdrop
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * App settings. Every change applies at once (no Save button); the store persists it and the
 * editor reads the same store, so an open drawing picks changes up immediately.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val aurora = rememberBackdrop()
    PublishScreenBackdrop(aurora)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        GlassAurora(Modifier.fillMaxSize().backdropSource(aurora))
        CompositionLocalProvider(LocalBackdrop provides aurora) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = insets.calculateTopPadding() + 12.dp,
                        bottom = insets.calculateBottomPadding() + 32.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column {
                        GlassCircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                        Spacer(Modifier.height(12.dp))
                        LargeTitle("Settings", Modifier.padding(start = 4.dp))
                    }
                }
                item { AppearanceSection(settings, onChange) }
                item { DrawingSection(settings, onChange) }
                item { PenSection(settings, onChange) }
                item { FilesSection(settings, onChange) }
            }
        }
    }
}

@Composable
private fun AppearanceSection(
    s: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    Section("Appearance") {
        Choice("Theme", ThemeMode.entries, s.theme, { it.label }) { v -> onChange { it.copy(theme = v) } }
        Choice(
            "Interface",
            UiMode.entries,
            s.uiMode,
            { it.label },
            hint = "Lite shows only brush, eraser, undo/redo and layers.",
        ) { v -> onChange { it.copy(uiMode = v) } }
    }
}

@Composable
private fun DrawingSection(
    s: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    Section("Drawing") {
        Toggle("Draw with a finger", "Off: fingers pan and zoom; only the S Pen draws.", s.fingerDrawing) { v ->
            onChange { it.copy(fingerDrawing = v) }
        }
        StepSlider(
            "Stabilizer",
            s.stabilizer,
            0..10,
            "Smooths wobbly lines; higher trails further behind the pen.",
        ) { v ->
            onChange { it.copy(stabilizer = v) }
        }
        Choice("Pressure", PressureCurveKind.entries, s.pressureCurve, {
            it.label
        }, hint = "Firm needs a harder press for thick lines.") {
                v ->
            onChange { it.copy(pressureCurve = v) }
        }
        Toggle(
            "Hold to snap shapes",
            "Hold the pen still at the end of a stroke to turn it into a line, circle, ellipse, rectangle or arc.",
            s.holdToSnap,
        ) {
                v ->
            onChange { it.copy(holdToSnap = v) }
        }
        Toggle(
            "Drawing sound",
            "A soft pen-on-paper sound that follows how fast you draw.",
            s.drawingSound,
        ) { v ->
            onChange { it.copy(drawingSound = v) }
        }
        Toggle(
            "Low-latency ink",
            "Draws the stroke straight to the screen. Turn off if lines flicker.",
            s.lowLatencyInk,
        ) { v ->
            onChange { it.copy(lowLatencyInk = v) }
        }
    }
}

@Composable
private fun PenSection(
    s: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    Section("S Pen") {
        Choice("Side button", SideButtonAction.entries, s.sideButton, {
            it.label
        }, hint = "Hold the button while touching the screen.") {
                v ->
            onChange { it.copy(sideButton = v) }
        }
        Toggle("Hover preview", "Show the brush outline while the pen hovers.", s.hoverPreview) { v ->
            onChange { it.copy(hoverPreview = v) }
        }
        Toggle(
            "Quick tools",
            "Hover the S Pen and press its button, or long-press with a finger, for brushes and colours right there.",
            s.quickTools,
        ) { v -> onChange { it.copy(quickTools = v) } }
        Choice(
            "Palm rejection",
            PalmRejection.entries,
            s.palmRejection,
            { it.label },
            hint = s.palmRejection.description,
        ) { v -> onChange { it.copy(palmRejection = v) } }
    }
}

@Composable
private fun FilesSection(
    s: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    Section("Files") {
        Choice(
            "Autosave",
            AppSettings.AUTOSAVE_OPTIONS,
            s.autosaveSeconds,
            { if (it < 60) "$it s" else "${it / 60} min" },
            hint = "How long after your last change the drawing is saved.",
        ) { v -> onChange { it.copy(autosaveSeconds = v) } }
        val current = CANVAS_PRESETS.firstOrNull { it.matches(s.defaultCanvasWidth, s.defaultCanvasHeight) }
        Choice(
            "Default canvas",
            CANVAS_PRESETS,
            current,
            { it.name },
            hint = "${s.defaultCanvasWidth} × ${s.defaultCanvasHeight}. Listed first in New canvas.",
        ) { p -> onChange { it.copy(defaultCanvasWidth = p.width, defaultCanvasHeight = p.height) } }
    }
}

// ------------------------------------------------------------ building blocks

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = TfColors.TextMuted,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp, top = 8.dp),
        )
        // Inset grouped glass, like iOS settings.
        GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), elevation = 8.dp) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun RowLabel(
    title: String,
    hint: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = TfColors.Text)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = TfColors.TextMuted)
    }
}

@Composable
private fun Toggle(
    title: String,
    hint: String?,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .liquidToggleable(checked) { onChecked(it) }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLabel(title, hint, Modifier.weight(1f).padding(end = 16.dp))
        LiquidSwitch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

/** A row of pill options; the selected one uses the accent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    hint: String? = null,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        RowLabel(title, hint)
        Spacer(Modifier.padding(top = 10.dp))
        // A few options: Apple-style segmented control with a sliding lens. Many: wrapping pills.
        if (options.size <= SEGMENTED_MAX) {
            LiquidSegmented(
                options.map(label),
                options.indexOf(selected),
                { onSelect(options[it]) },
                Modifier.fillMaxWidth(),
            )
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                val on = option == selected
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) TfColors.OnAccent else TfColors.Text,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) TfColors.Accent else TfColors.PanelHigh)
                            .semantics { this.selected = on }
                            .liquidClickable(role = Role.RadioButton) { onSelect(option) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun StepSlider(
    title: String,
    value: Int,
    range: IntRange,
    hint: String?,
    onChange: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(title, hint, Modifier.weight(1f))
            Text("$value", style = MaterialTheme.typography.titleMedium, color = TfColors.Text)
        }
        LiquidSlider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = range.last - range.first - 1,
        )
    }
}

private const val SEGMENTED_MAX = 4
