package com.traceflow.feature.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.PuckMath
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.theme.TfColors
import android.graphics.Color as AColor

private val PuckSize = 68.dp
private val PuckTravel = 320.dp

/**
 * A puck is one circle with two values: vertical drag for one, horizontal for the other,
 * tap for the full control. The drag locks to an axis so the values don't fight.
 */
@Composable
private fun PuckGestures(
    onDragStart: () -> Unit,
    onVertical: (dy: Float) -> Unit,
    onHorizontal: (dx: Float) -> Unit,
    onTap: () -> Unit,
    onDragEnd: () -> Unit,
    content: @Composable (dragging: Boolean, axis: PuckMath.Axis) -> Unit,
) {
    val slop = LocalViewConfiguration.current.touchSlop
    var dragging by remember { mutableStateOf(false) }
    var axis by remember { mutableStateOf(PuckMath.Axis.NONE) }
    val start by rememberUpdatedState(onDragStart)
    val vertical by rememberUpdatedState(onVertical)
    val horizontal by rememberUpdatedState(onHorizontal)
    val tap by rememberUpdatedState(onTap)
    val end by rememberUpdatedState(onDragEnd)

    Box(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var locked = PuckMath.Axis.NONE
                while (true) {
                    val event = awaitPointerEvent()
                    val c = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    val dx = c.position.x - down.position.x
                    val dy = c.position.y - down.position.y
                    if (locked == PuckMath.Axis.NONE) {
                        locked = PuckMath.lockAxis(dx, dy, slop)
                        if (locked != PuckMath.Axis.NONE) {
                            axis = locked
                            dragging = true
                            start()
                        }
                    }
                    when (locked) {
                        PuckMath.Axis.VERTICAL -> vertical(dy)
                        PuckMath.Axis.HORIZONTAL -> horizontal(dx)
                        PuckMath.Axis.NONE -> Unit
                    }
                    c.consume()
                }
                if (locked == PuckMath.Axis.NONE) tap() else end()
                dragging = false
                axis = PuckMath.Axis.NONE
            }
        },
    ) { content(dragging, axis) }
}

/** Bubble shown above a puck while dragging, naming the value being changed. */
@Composable
private fun PuckBubble(
    visible: Boolean,
    text: String,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Surface(shape = RoundedCornerShape(10.dp), color = TfColors.PanelHighest, contentColor = TfColors.Text) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** Brush puck: drag up/down for size, left/right for opacity, tap for sliders. */
@Composable
fun BrushPuck(
    size: Float,
    opacity: Float,
    color: Int,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val travel = with(LocalDensity.current) { PuckTravel.toPx() }
    var startSize by remember { mutableFloatStateOf(size) }
    var startOpacity by remember { mutableFloatStateOf(opacity) }
    val current by rememberUpdatedState(size to opacity)

    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        PuckGestures(
            onDragStart = {
                startSize = current.first
                startOpacity = current.second
            },
            onVertical = { dy -> onSize(PuckMath.dragSize(startSize, dy, travel)) },
            onHorizontal = { dx -> onOpacity(PuckMath.dragOpacity(startOpacity, dx, travel)) },
            onTap = onTap,
            onDragEnd = {},
        ) { dragging, axis ->
            Box(contentAlignment = Alignment.BottomCenter) {
                ChromePanel(
                    Modifier
                        .size(PuckSize)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Brush size ${size.toInt()}, opacity ${(opacity * 100).toInt()}%. " +
                                "Drag up or down for size, left or right for opacity."
                            onClick("Open brush settings") { onTap(); true }
                        },
                ) {
                    val paper = TfColors.Paper
                    Canvas(Modifier.size(PuckSize)) {
                        // Preview the dab on a paper disc so dark colours stay readable on dark chrome.
                        val paperR = this.size.minDimension / 2f - 7.dp.toPx()
                        drawCircle(paper, radius = paperR)
                        val maxR = paperR - 4.dp.toPx()
                        val minR = 1.5.dp.toPx()
                        val r = minR + (maxR - minR) * PuckMath.sizeToFraction(size)
                        drawCircle(Color(color).copy(alpha = opacity.coerceIn(0.08f, 1f)), radius = r)
                    }
                }
                val text =
                    when (axis) {
                        PuckMath.Axis.HORIZONTAL -> "Opacity ${(opacity * 100).toInt()}%"
                        else -> "Size ${size.toInt()} px"
                    }
                PuckBubble(dragging, text, Modifier.padding(bottom = PuckSize + 8.dp))
            }
        }
    }
}

/** Colour puck: drag up/down for brightness, left/right for saturation, tap for the colour editor. */
@Composable
fun ColorPuck(
    color: Int,
    onColor: (Int) -> Unit,
    /** The colour the drag ended on; only this one is remembered as a recent colour. */
    onColorDone: (Int) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val travel = with(LocalDensity.current) { PuckTravel.toPx() }
    val hsv = remember { FloatArray(3) }
    val current by rememberUpdatedState(color)

    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        PuckGestures(
            onDragStart = { AColor.colorToHSV(current, hsv) },
            onVertical = { dy ->
                val v = PuckMath.dragUnit(hsv[2], -dy, travel)
                onColor(AColor.HSVToColor(floatArrayOf(hsv[0], hsv[1], v)))
            },
            onHorizontal = { dx ->
                val s = PuckMath.dragUnit(hsv[1], dx, travel)
                onColor(AColor.HSVToColor(floatArrayOf(hsv[0], s, hsv[2])))
            },
            onTap = onTap,
            onDragEnd = { onColorDone(current) },
        ) { dragging, axis ->
            Box(contentAlignment = Alignment.BottomCenter) {
                ChromePanel(
                    Modifier
                        .size(PuckSize)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Colour ${colorToHex(color)}. " +
                                "Drag up or down for brightness, left or right for saturation."
                            onClick("Open colour editor") { onTap(); true }
                        },
                ) {
                    val ring = TfColors.TextMuted.copy(alpha = 0.6f)
                    Canvas(Modifier.size(PuckSize)) {
                        // A light ring with a gap keeps black and dark colours visible on the dark puck.
                        val outer = this.size.minDimension / 2f - 5.dp.toPx()
                        drawCircle(ring, radius = outer, style = Stroke(2.dp.toPx()))
                        drawCircle(Color(color), radius = outer - 5.dp.toPx())
                    }
                }
                val tmp = FloatArray(3).also { AColor.colorToHSV(color, it) }
                val text =
                    when (axis) {
                        PuckMath.Axis.HORIZONTAL -> "Saturation ${(tmp[1] * 100).toInt()}%"
                        else -> "Brightness ${(tmp[2] * 100).toInt()}%"
                    }
                PuckBubble(dragging, text, Modifier.padding(bottom = PuckSize + 8.dp))
            }
        }
    }
}
