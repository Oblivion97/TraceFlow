package com.traceflow.feature.canvas

import androidx.compose.animation.AnimatedVisibility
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
import com.traceflow.core.domain.DockArea
import com.traceflow.core.domain.DockMath
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.Tool
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.EraserIcon
import com.traceflow.ui.components.RailDivider
import com.traceflow.ui.components.ToolButton
import com.traceflow.ui.glass.LensHost
import com.traceflow.ui.glass.Liquid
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
    /** The brush button shown as selected; null when the brush in use was picked from the brush list. */
    kind: BrushKind?,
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

/** Room kept clear for the top bar (back button, title, undo/redo) above a side panel. */
internal val TopChromeReserve = 76.dp

/** Room kept clear for the brush and colour pucks below a side panel. */
internal val BottomChromeReserve = 104.dp

/** A side panel's saved edge and height (centre as a fraction of the screen height). */
data class Dock(
    val side: DockSide,
    val offset: Float,
)

private enum class Panel { RAIL, STRIP }

/** Where a panel is drawn, in pixels inside the safe area. */
private data class Slot(
    val side: DockSide,
    val x: Float,
    val top: Float,
)

private fun DockSide.opposite() = if (this == DockSide.LEFT) DockSide.RIGHT else DockSide.LEFT

/** Pixel placement of side panels in an area [width] wide; heights and limits come from [area]. */
private class PanelLayout(
    private val width: Float,
    private val area: DockArea,
) {
    fun top(
        centreY: Float,
        size: IntSize,
    ) = DockMath.panelTop(centreY, size.height.toFloat(), area.height, area.topReserve, area.bottomReserve)

    private fun x(
        side: DockSide,
        size: IntSize,
    ) = if (side == DockSide.LEFT) area.gap else width - area.gap - size.width

    /** A panel alone on [side] at [centreY]. */
    fun slot(
        side: DockSide,
        centreY: Float,
        size: IntSize,
    ) = Slot(side, x(side, size), top(centreY, size))

    /** A panel on [side] at [centreY], fitted around [other]; null when that edge has no room for both. */
    fun place(
        side: DockSide,
        centreY: Float,
        size: IntSize,
        other: Slot,
        otherSize: IntSize,
    ): Slot? {
        if (side != other.side) return slot(side, centreY, size)
        val t =
            DockMath.panelTopBeside(centreY, size.height.toFloat(), other.top, otherSize.height.toFloat(), area)
                ?: return null
        return Slot(side, x(side, size), t)
    }
}

/**
 * The tool rail and the layer strip. Each sits on its saved edge and height and follows the finger
 * while its grip is dragged, always between the top bar and the bottom controls so it never covers
 * them. On release a panel snaps to the nearer edge. Both may share an edge when there is room: one
 * dropped onto the other moves just above or below it, and with no room for both it goes back where
 * it was ([DockMath.panelTopBeside]). Only the panels themselves take touches.
 */
@Composable
fun SidePanels(
    railVisible: Boolean,
    stripVisible: Boolean,
    rail: Dock,
    strip: Dock,
    onRailMoved: (Dock) -> Unit,
    onStripMoved: (Dock) -> Unit,
    railContent: @Composable (gripModifier: Modifier) -> Unit,
    stripContent: @Composable (gripModifier: Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 12.dp.toPx() }
    val topPx = with(density) { TopChromeReserve.toPx() }
    val bottomPx = with(density) { BottomChromeReserve.toPx() }
    val railMoved by rememberUpdatedState(onRailMoved)
    val stripMoved by rememberUpdatedState(onStripMoved)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        var railSize by remember { mutableStateOf(IntSize.Zero) }
        var stripSize by remember { mutableStateOf(IntSize.Zero) }
        var dragging by remember { mutableStateOf<Panel?>(null) }
        var drag by remember { mutableStateOf(Offset.Zero) }

        val layout = PanelLayout(w, DockArea(h, topPx, bottomPx, gapPx))
        // The rail goes where it was saved; the strip fits around it, or takes the other edge if it can't.
        val railSlot = layout.slot(rail.side, rail.offset * h, railSize)
        val stripSlot =
            layout.place(strip.side, strip.offset * h, stripSize, railSlot, railSize)
                ?: layout.slot(strip.side.opposite(), strip.offset * h, stripSize)

        fun shown(
            panel: Panel,
            slot: Slot,
            size: IntSize,
        ): IntOffset {
            if (dragging != panel) return IntOffset(slot.x.roundToInt(), slot.top.roundToInt())
            val x = (drag.x - size.width / 2f).coerceIn(0f, (w - size.width).coerceAtLeast(0f))
            return IntOffset(x.roundToInt(), layout.top(drag.y, size).roundToInt())
        }

        val drop: (Panel) -> Unit = { panel ->
            val isRail = panel == Panel.RAIL
            val size = if (isRail) railSize else stripSize
            val side = if (drag.x < w / 2f) DockSide.LEFT else DockSide.RIGHT
            val (other, otherSize) = if (isRail) stripSlot to stripSize else railSlot to railSize
            val slot = layout.place(side, drag.y, size, other, otherSize)
            // No room for both on that edge: the panel goes back where it was.
            if (slot != null) {
                val dock = Dock(side, (slot.top + size.height / 2f) / h)
                if (isRail) railMoved(dock) else stripMoved(dock)
            }
        }
        val start: (Panel) -> Offset = { panel ->
            val (slot, size) = if (panel == Panel.RAIL) railSlot to railSize else stripSlot to stripSize
            Offset(slot.x + size.width / 2f, slot.top + size.height / 2f)
        }
        // Gestures outlive recompositions, so they read the latest placement, not the first one.
        val dropNow by rememberUpdatedState(drop)
        val startNow by rememberUpdatedState(start)

        fun grip(panel: Panel) =
            Modifier.pointerInput(panel, w, h) {
                detectDragGestures(
                    onDragStart = {
                        drag = startNow(panel)
                        dragging = panel
                    },
                    onDragEnd = {
                        dropNow(panel)
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                    onDrag = { change, amount ->
                        change.consume()
                        val size = if (panel == Panel.RAIL) railSize else stripSize
                        val next = drag + amount
                        // Held to the limits so dragging back moves the panel at once, without a dead zone.
                        drag = Offset(next.x, layout.top(next.y, size) + size.height / 2f)
                    },
                )
            }

        AnimatedVisibility(
            visible = stripVisible,
            enter = Liquid.enter,
            exit = Liquid.exit,
            modifier =
                Modifier
                    .offset { shown(Panel.STRIP, stripSlot, stripSize) }
                    .onSizeChanged { stripSize = it },
        ) {
            stripContent(grip(Panel.STRIP))
        }
        AnimatedVisibility(
            visible = railVisible,
            enter = Liquid.enter,
            exit = Liquid.exit,
            modifier =
                Modifier
                    .offset { shown(Panel.RAIL, railSlot, railSize) }
                    .onSizeChanged { railSize = it },
        ) {
            railContent(grip(Panel.RAIL))
        }
    }
}
