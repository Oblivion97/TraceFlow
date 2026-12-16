package com.traceflow.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.traceflow.ui.theme.TfColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

/**
 * Apple-style switch. The thumb slides on a spring and stretches wider while pressed, then settles
 * like a drop. Pass a null [onCheckedChange] when the whole row toggles it.
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pos by animateFloatAsState(if (checked) 1f else 0f, spring(0.62f, 380f), label = "switchPos")
    val stretch by animateDpAsState(if (pressed) 7.dp else 0.dp, spring(0.55f, 500f), label = "switchStretch")
    val track by animateColorAsState(
        if (checked) TfColors.Accent else TfColors.PanelHighest,
        tween(220),
        label = "switchTrack",
    )
    val toggle =
        if (onCheckedChange == null) {
            Modifier
        } else {
            Modifier.toggleable(checked, source, null, enabled, Role.Switch, onCheckedChange)
        }
    Box(
        modifier
            .size(51.dp, 31.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(track)
            .then(toggle),
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumbW = 27.dp + stretch
        Box(
            Modifier
                .offset {
                    val travel = (51.dp - 4.dp - thumbW).toPx()
                    IntOffset((2.dp.toPx() + travel * pos).roundToInt(), 0)
                }.size(thumbW, 27.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** A segmented control whose selection is a liquid lens sliding between the options. */
@Composable
fun LiquidSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(TfColors.LensFill.copy(alpha = 0.5f)).padding(3.dp)) {
        LensHost(Modifier.fillMaxWidth()) { lens ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                options.forEachIndexed { i, label ->
                    val on = i == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .lensTarget(lens, on)
                            .clip(RoundedCornerShape(13.dp))
                            .liquidClickable(role = Role.RadioButton) { onSelect(i) }
                            .semantics { this.selected = on }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) TfColors.Text else TfColors.TextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A slider whose thumb is a glass bead that swells while you drag it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val dragged by source.collectIsDraggedAsState()
    val pressed by source.collectIsPressedAsState()
    val swell by animateFloatAsState(if (dragged || pressed) 1.3f else 1f, spring(0.5f, 420f), label = "thumb")
    val colors =
        SliderDefaults.colors(
            activeTrackColor = TfColors.Accent,
            inactiveTrackColor = TfColors.PanelHighest,
            activeTickColor = TfColors.OnAccent.copy(alpha = 0.6f),
            inactiveTickColor = TfColors.Accent.copy(alpha = 0.5f),
        )
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = source,
        colors = colors,
        thumb = {
            Box(
                Modifier
                    .size(26.dp)
                    .graphicsLayer {
                        scaleX = swell
                        scaleY = swell
                    }.shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        },
    )
}

/**
 * A glass confirmation dialog (rename, delete…) that grows out of what you tapped. [content] adds
 * anything extra, such as a text field.
 */
@Composable
fun GlassAlert(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    text: String? = null,
    destructive: Boolean = false,
    content: @Composable () -> Unit = {},
) {
    GlassDialog(onDismissRequest = onDismiss, maxWidth = 420.dp) {
        val close = LocalGlassDialogClose.current
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = TfColors.Text)
            if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = TfColors.TextMuted)
            content()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancel", Modifier.weight(1f), filled = false) { close(onDismiss) }
                PillButton(confirmLabel, Modifier.weight(1f), filled = true, danger = destructive) { close(onConfirm) }
            }
        }
    }
}

/** A capsule button, Apple style: filled (accent or red) or plain glass. */
@Composable
fun PillButton(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg =
        when {
            !filled -> TfColors.LensFill
            danger -> TfColors.Danger
            else -> TfColors.Accent
        }
    val fg = if (filled) (if (danger) Color.White else TfColors.OnAccent) else TfColors.Text
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .liquidClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/**
 * Short messages as glass capsules that drop in from the top on a spring and float away, instead of
 * system toasts.
 */
@Composable
fun LiquidToastHost(
    messages: Flow<String>,
    modifier: Modifier = Modifier,
) {
    var text by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(messages) {
        messages.collect { m ->
            text = m
            visible = true
            delay(TOAST_MS)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter =
            fadeIn(tween(140)) +
                slideInVertically(Liquid.jelly()) { -it } +
                scaleIn(Liquid.jelly(), initialScale = 0.7f, transformOrigin = TransformOrigin(0.5f, 0f)),
        exit = fadeOut(tween(200)) + slideOutVertically(tween(240)) { -it / 2 },
        modifier = modifier,
    ) {
        GlassPanel(shape = RoundedCornerShape(percent = 50), elevation = 14.dp) {
            Text(
                text.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = TfColors.Text,
                modifier =
                    Modifier
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        // Announced by TalkBack, like a system toast ("Couldn't save…" matters most).
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private const val TOAST_MS = 2200L
