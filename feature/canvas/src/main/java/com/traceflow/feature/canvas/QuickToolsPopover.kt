package com.traceflow.feature.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.BrushSizeScale
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.Tool
import com.traceflow.ui.components.ColorDot
import com.traceflow.ui.components.ToolButton
import com.traceflow.ui.glass.LensHost
import com.traceflow.ui.glass.LiquidSlider
import com.traceflow.ui.glass.MorphPopup
import com.traceflow.ui.glass.lensTarget
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * Quick tools: a glass palette that grows out of the point where the pen hovered (side button) or the
 * finger long-pressed, with brushes, recent colours, size, undo/redo and the eyedropper. It opens toward
 * the roomier side of the screen and shrinks back into the same point.
 */
@Composable
fun QuickToolsAnchor(
    at: Offset,
    open: Boolean,
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upper = at.y < constraints.maxHeight / 2f
        val left = at.x < constraints.maxWidth / 2f
        val grow =
            when {
                upper && left -> Alignment.TopStart
                upper -> Alignment.TopEnd
                left -> Alignment.BottomStart
                else -> Alignment.BottomEnd
            }
        // A one-pixel anchor at the touch point; the palette grows out of it.
        Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.size(1.dp)) {
            MorphPopup(open, onDismiss = onDismiss, alignment = grow, collapsed = 1.dp) {
                QuickToolsContent(state, vm, onDismiss)
            }
        }
    }
}

@Composable
private fun QuickToolsContent(
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val drawing = state.tool == Tool.DRAW
        LensHost { lens ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                BrushKind.entries.forEach { k ->
                    val on = drawing && state.brush.kind == k
                    ToolButton(
                        k.icon(),
                        k.label,
                        { vm.setBrushKind(k) },
                        Modifier.lensTarget(lens, on),
                        selected = on,
                        bubble = false,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            state.recentColors.take(QUICK_COLOURS).forEach { c ->
                ColorDot(
                    Color(c),
                    32.dp,
                    selected = c == state.brush.color,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .liquidClickable { vm.setColor(c) }
                            .semantics { contentDescription = "Use colour ${colorToHex(c)}" },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${state.brush.size.roundToInt()} px",
                style = MaterialTheme.typography.labelLarge,
                color = TfColors.Text,
                modifier = Modifier.width(56.dp),
            )
            LiquidSlider(
                value = BrushSizeScale.toSlider(state.brush.size),
                onValueChange = { vm.setBrushSize(BrushSizeScale.fromSlider(it)) },
                modifier = Modifier.width(200.dp).semantics { contentDescription = "Brush size" },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ToolButton(Icons.AutoMirrored.Rounded.Undo, "Undo", vm::undo, enabled = state.canUndo)
            ToolButton(Icons.AutoMirrored.Rounded.Redo, "Redo", vm::redo, enabled = state.canRedo)
            ToolButton(
                Icons.Rounded.Colorize,
                "Pick a colour from the canvas",
                {
                    vm.setTool(Tool.EYEDROPPER)
                    onDismiss()
                },
                selected = state.tool == Tool.EYEDROPPER,
            )
        }
    }
}

private const val QUICK_COLOURS = 6
