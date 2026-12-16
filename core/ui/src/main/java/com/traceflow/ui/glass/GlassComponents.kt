package com.traceflow.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.LensMath
import com.traceflow.ui.theme.TfColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Apple-like springs: lively, settle quickly, a touch of overshoot. */
val SpringLively = spring<Float>(dampingRatio = Liquid.JELLY_DAMPING, stiffness = Liquid.JELLY_STIFFNESS)
val SpringSoft = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)

/** A soft aurora that drifts slowly behind the interface, giving the glass colour to bend. */
@Composable
fun GlassAurora(
    modifier: Modifier = Modifier,
    animate: Boolean = false,
) {
    val bg = TfColors.Background
    val blobs = TfColors.Aurora
    val alpha = if (TfColors.isDark) 0.55f else 0.8f
    // Still by default: a constantly moving background would redraw every glass panel every frame.
    val t =
        if (animate) {
            val anim by rememberInfiniteTransition(label = "aurora").animateFloat(
                0f,
                (2 * PI).toFloat(),
                infiniteRepeatable(tween(AURORA_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "t",
            )
            anim
        } else {
            STILL_PHASE
        }
    Canvas(modifier.fillMaxSize().background(bg)) {
        val w = size.width
        val h = size.height
        val spots =
            listOf(
                Triple(Offset(w * (0.05f + 0.18f * sin(t)), h * (0.05f + 0.1f * cos(t))), w * 0.85f, 0),
                Triple(Offset(w * (0.95f - 0.2f * sin(t * 1.3f)), h * (0.38f + 0.08f * cos(t))), w * 0.8f, 1),
                Triple(Offset(w * (0.25f + 0.15f * cos(t * 0.8f)), h * (0.92f - 0.12f * sin(t))), w * 0.9f, 2),
                Triple(Offset(w * (0.8f + 0.1f * cos(t * 1.7f)), h * (0.72f + 0.06f * sin(t))), w * 0.5f, 3),
            )
        for ((c, r, i) in spots) {
            val col = blobs[i % blobs.size].copy(alpha = if (i == 3) alpha * 0.6f else alpha)
            drawCircle(Brush.radialGradient(listOf(col, col.copy(alpha = 0f)), center = c, radius = r), r, c)
        }
    }
}

private const val AURORA_MS = 40_000
private const val STILL_PHASE = 0.9f

/** A glass panel that holds [content]; icons and text inside take the theme's text colour. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(percent = 50),
    elevation: Dp = 12.dp,
    tint: Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides TfColors.Text) {
        Box(modifier.liquidGlass(shape, elevation, tint), content = content)
    }
}

/** A round glass button; squishes on press and springs back. */
@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = TfColors.Text,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Glass swells under the finger and springs back with a wobble, like Apple's glass controls.
    val scale by animateFloatAsState(
        if (pressed) Liquid.PRESS_SCALE else 1f,
        if (pressed) Liquid.flow() else spring(dampingRatio = 0.38f, stiffness = 420f),
        label = "press",
    )
    GlassPanel(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }.pointerInput(Unit) {
                detectTapGestures(onPress = { pressInteraction(source) { tryAwaitRelease() } }, onTap = { onClick() })
            },
        shape = CircleShape,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.align(Alignment.Center).size(22.dp))
    }
}

private suspend fun pressInteraction(
    source: MutableInteractionSource,
    await: suspend () -> Boolean,
) {
    val press = androidx.compose.foundation.interaction.PressInteraction.Press(Offset.Zero)
    source.emit(press)
    if (await()) {
        source.emit(androidx.compose.foundation.interaction.PressInteraction.Release(press))
    } else {
        source.emit(androidx.compose.foundation.interaction.PressInteraction.Cancel(press))
    }
}

/** One item in a [LensBar]. */
data class LensItem(val icon: ImageVector, val label: String, val enabled: Boolean = true)

/**
 * A glass capsule of items with a liquid lens marking the selected one. Tapping springs the lens over;
 * dragging along the bar slides it under the finger, stretching with speed, and on release it settles
 * on the nearest item.
 */
@Composable
fun LensBar(
    items: List<LensItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemSize: Dp = 52.dp,
    showLabels: Boolean = false,
) {
    val density = LocalDensity.current
    val itemPx = with(density) { itemSize.toPx() }
    val select by rememberUpdatedState(onSelect)
    val x = remember { Animatable(selected * itemPx) }
    val stretch = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val selIndex = selected.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    LaunchedEffect(selIndex) {
        launch { x.animateTo(selIndex * itemPx, SpringLively) }
        launch {
            stretch.snapTo(LensMath.STRETCH_ON_TAP)
            stretch.animateTo(1f, SpringLively)
        }
    }
    val lensFill = TfColors.LensFill
    // A soft highlight; a full-strength rim colour makes the lens read as a grey ball in dark mode.
    val rim = TfColors.GlassRimSoft
    GlassPanel(modifier, shape = RoundedCornerShape(percent = 50)) {
        Box(
            Modifier
                .padding(6.dp)
                .pointerInput(items.size) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val i = LensMath.nearest(x.value, itemPx, items.size)
                            scope.launch { x.animateTo(i * itemPx, SpringLively) }
                            scope.launch { stretch.animateTo(1f, SpringLively) }
                            if (items[i].enabled) select(i)
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val target = (change.position.x - itemPx / 2).coerceIn(0f, (items.size - 1) * itemPx)
                        scope.launch { x.snapTo(target) }
                        scope.launch { stretch.snapTo(LensMath.stretchFor(dragAmount / density.density)) }
                    }
                },
        ) {
            // The lens, under the icons.
            Box(
                Modifier
                    .size(itemSize)
                    .graphicsLayer {
                        translationX = x.value
                        scaleX = stretch.value
                        scaleY = 2f - stretch.value.coerceAtMost(1.4f)
                    }.clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(rim, lensFill),
                            center = Offset(itemPx * 0.35f, itemPx * 0.25f),
                            radius = itemPx,
                        ),
                    ),
            )
            Row {
                items.forEachIndexed { i, item ->
                    val on = i == selIndex
                    val color =
                        when {
                            !item.enabled -> TfColors.TextMuted.copy(alpha = 0.35f)
                            on -> TfColors.Accent
                            else -> TfColors.Text
                        }
                    Box(
                        Modifier
                            .size(itemSize)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = on
                            }.pointerInput(i, item.enabled) { detectTapGestures { if (item.enabled) select(i) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showLabels) {
                            androidx.compose.foundation.layout.Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(item.icon, null, tint = color, modifier = Modifier.size(20.dp))
                                Text(
                                    item.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Icon(item.icon, null, tint = color, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }
}

/** An Apple-style large title. */
@Composable
fun LargeTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, style = MaterialTheme.typography.displaySmall, color = TfColors.Text, maxLines = 1)
}
