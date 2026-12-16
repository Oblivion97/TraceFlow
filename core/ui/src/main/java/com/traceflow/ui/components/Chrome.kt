package com.traceflow.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.traceflow.ui.glass.GlassPanel
import com.traceflow.ui.glass.liquidPress
import com.traceflow.ui.theme.TfColors

/** Floating Liquid Glass panel used for every piece of chrome. */
@Composable
fun ChromePanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(percent = 50),
    content: @Composable () -> Unit,
) {
    GlassPanel(modifier, shape) { content() }
}

/** Round icon button with a clear "selected" state (accent fill), like a tool rail. */
@Composable
fun ToolButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    bubble: Boolean = true,
) {
    // Selected tools sit in a glass lens, like Apple's selection; the icon takes the accent.
    // In a LensHost the liquid lens marks the selection, so the button draws no bubble of its own.
    val lens by animateColorAsState(if (selected && bubble) TfColors.LensFill else Color.Transparent, label = "toolBg")
    val fg =
        when {
            !enabled -> TfColors.TextMuted.copy(alpha = 0.35f)
            selected -> TfColors.Accent
            else -> TfColors.Text
        }
    val bg = lens
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .liquidPress(source)
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (selected) stateDescription = "Selected" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = fg, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun RailDivider() {
    HorizontalDivider(
        modifier = Modifier.width(24.dp).padding(vertical = 4.dp),
        color = TfColors.Hairline,
    )
}

@Composable
fun BarDivider() {
    VerticalDivider(
        modifier = Modifier.height(24.dp).padding(horizontal = 4.dp),
        color = TfColors.Hairline,
    )
}

/**
 * Tall slider that fills from the bottom; touch anywhere on it to jump there.
 * [value] is 0..1.
 */
@Composable
fun VerticalSlider(
    value: Float,
    onChange: (Float) -> Unit,
    label: String,
    valueText: String,
    modifier: Modifier = Modifier,
    onFinished: () -> Unit = {},
    height: Dp = 180.dp,
) {
    val change by rememberUpdatedState(onChange)
    val finished by rememberUpdatedState(onFinished)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(valueText, style = MaterialTheme.typography.labelMedium, color = TfColors.Text)
        Box(
            Modifier
                .padding(vertical = 8.dp)
                .width(36.dp)
                .height(height)
                .clip(RoundedCornerShape(18.dp))
                .background(TfColors.PanelHighest)
                .semantics { contentDescription = "$label $valueText" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()

                        fun set(y: Float) = change((1f - y / size.height).coerceIn(0f, 1f))
                        set(down.position.y)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            set(c.position.y)
                            c.consume()
                        }
                        finished()
                    }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(TfColors.Accent.copy(alpha = 0.85f)),
            )
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = TfColors.TextMuted)
    }
}

/** Grey-and-white checks that show transparency, the way every art app does. */
fun Modifier.checkerboard(cell: Dp = 6.dp): Modifier =
    drawBehind {
        val c = cell.toPx()
        drawRect(Color(0xFFFFFFFF))
        val cols = (size.width / c).toInt() + 1
        val rows = (size.height / c).toInt() + 1
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                if ((x + y) % 2 == 0) {
                    drawRect(Color(0xFFD9D9DC), topLeft = Offset(x * c, y * c), size = Size(c, c))
                }
            }
        }
    }

/** A small circle preview of a colour with a hairline ring so white and black both read. */
@Composable
fun ColorDot(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    // Theme colours are read here, in composition; draw lambdas can't read composition locals.
    val accent = TfColors.Accent
    val ring = TfColors.Stroke
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        drawCircle(color, radius = r)
        drawCircle(ring, radius = r, style = Stroke(1.dp.toPx()))
        if (selected) {
            drawCircle(accent, radius = r - 2.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
    }
}

/** Material has no eraser glyph, so draw one in the same 24-unit grid. */
val EraserIcon: ImageVector by lazy {
    ImageVector.Builder("Eraser", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(7f, 21f)
            lineTo(3.4f, 17.4f)
            curveTo(2.6f, 16.6f, 2.6f, 15.4f, 3.4f, 14.6f)
            lineTo(13.6f, 4.4f)
            curveTo(14.4f, 3.6f, 15.6f, 3.6f, 16.4f, 4.4f)
            lineTo(20.6f, 8.6f)
            curveTo(21.4f, 9.4f, 21.4f, 10.6f, 20.6f, 11.4f)
            lineTo(11f, 21f)
            close()
            moveTo(22f, 21f)
            lineTo(7f, 21f)
            moveTo(5f, 11f)
            lineTo(14f, 20f)
        }
    }.build()
}
