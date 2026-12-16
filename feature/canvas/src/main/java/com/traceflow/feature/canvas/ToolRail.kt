package com.traceflow.feature.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.ModeEdit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.DockMath
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.Tool
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.EraserIcon
import com.traceflow.ui.components.RailDivider
import com.traceflow.ui.components.ToolButton
import com.traceflow.ui.glass.LensHost
import com.traceflow.ui.glass.lensTarget
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

fun BrushKind.icon(): ImageVector =
    when (this) {
        BrushKind.PEN -> Icons.Rounded.Draw
        BrushKind.PENCIL -> Icons.Rounded.ModeEdit
        BrushKind.MARKER -> Icons.Rounded.BorderColor
        BrushKind.AIRBRUSH -> Icons.Rounded.BlurOn
        BrushKind.ERASER -> EraserIcon
    }

/**
 * The tool rail (P2-06). Pro shows every brush, the fill bucket and the eyedropper; Lite shows only
 * "brush" (the last drawing brush) and the eraser. The grip at the top drags the rail to either edge.
 */
@Composable
fun ToolRail(
    kind: BrushKind,
    lastDrawingKind: BrushKind,
    tool: Tool,
    lite: Boolean,
    gripModifier: Modifier,
    onKind: (BrushKind) -> Unit,
    onEyedropper: () -> Unit,
    onFill: () -> Unit,
) {
    ChromePanel(shape = RoundedCornerShape(28.dp)) {
        // The liquid lens springs to the selected tool.
        LensHost { lens ->
            Column(
                Modifier.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    gripModifier
                        .size(width = 44.dp, height = 20.dp)
                        .semantics { contentDescription = "Drag to move the toolbar" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.DragHandle, null, tint = TfColors.TextMuted, modifier = Modifier.size(18.dp))
                }
                val drawing = tool == Tool.DRAW
                if (lite) {
                    val brushOn = drawing && kind != BrushKind.ERASER
                    val eraserOn = drawing && kind == BrushKind.ERASER
                    ToolButton(
                        lastDrawingKind.icon(),
                        "Brush",
                        { onKind(lastDrawingKind) },
                        Modifier.lensTarget(lens, brushOn),
                        selected = brushOn,
                        bubble = false,
                    )
                    ToolButton(
                        EraserIcon,
                        "Eraser",
                        { onKind(BrushKind.ERASER) },
                        Modifier.lensTarget(lens, eraserOn),
                        selected = eraserOn,
                        bubble = false,
                    )
                } else {
                    BrushKind.entries.forEach { k ->
                        val on = drawing && kind == k
                        ToolButton(
                            k.icon(),
                            k.label,
                            { onKind(k) },
                            Modifier.lensTarget(lens, on),
                            selected = on,
                            bubble = false,
                        )
                    }
                    RailDivider()
                    val fillOn = tool == Tool.FILL
                    val pickOn = tool == Tool.EYEDROPPER
                    ToolButton(
                        Icons.Rounded.FormatColorFill,
                        "Fill",
                        onFill,
                        Modifier.lensTarget(lens, fillOn),
                        selected = fillOn,
                        bubble = false,
                    )
                    ToolButton(
                        Icons.Rounded.Colorize,
                        "Eyedropper",
                        onEyedropper,
                        Modifier.lensTarget(lens, pickOn),
                        selected = pickOn,
                        bubble = false,
                    )
                }
            }
        }
    }
}

/**
 * Places the rail on its saved edge and height, follows the finger while the grip is dragged and
 * snaps to the nearer edge on release ([DockMath]). Only the rail itself takes touches.
 */
@Composable
fun MovableRail(
    visible: Boolean,
    side: DockSide,
    offset: Float,
    onMoved: (DockSide, Float) -> Unit,
    content: @Composable (gripModifier: Modifier) -> Unit,
) {
    val gapPx = with(LocalDensity.current) { 12.dp.toPx() }
    val moved by rememberUpdatedState(onMoved)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        var size by remember { mutableStateOf(IntSize.Zero) }
        var drag by remember { mutableStateOf<Offset?>(null) }
        val centre =
            drag ?: Offset(
                if (side == DockSide.LEFT) gapPx + size.width / 2f else w - gapPx - size.width / 2f,
                offset * h,
            )
        val x = (centre.x - size.width / 2f).coerceIn(0f, (w - size.width).coerceAtLeast(0f))
        val y = (centre.y - size.height / 2f).coerceIn(0f, (h - size.height).coerceAtLeast(0f))
        val grip =
            Modifier.pointerInput(w, h) {
                detectDragGestures(
                    onDragStart = { drag = centre },
                    onDragEnd = {
                        drag?.let { c ->
                            val (s, o) = DockMath.snap(c.x / w, c.y / h)
                            moved(s, o)
                        }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                    onDrag = { change, amount ->
                        change.consume()
                        drag = (drag ?: centre) + amount
                    },
                )
            }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier =
                Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .onSizeChanged { size = it },
        ) {
            content(grip)
        }
    }
}
