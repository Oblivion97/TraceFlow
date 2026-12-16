package com.traceflow.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.traceflow.core.domain.MorphMath
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * A glass control that morphs open like a drop of water: the glass stretches out of its button (width
 * leading, height following), swells a touch as the spring overshoots, and settles; closing draws it
 * back into the same button, where it fades into the real button so nothing pops.
 *
 * Smoothness: the panel is laid out once at its final size and the growing shape is only a clip outline
 * on the GPU with a hardware shadow, so a frame costs no re-layout and no blur. Call it inside the Box
 * that holds the button.
 */
@Composable
fun BoxScope.MorphPopup(
    open: Boolean,
    onDismiss: () -> Unit,
    alignment: Alignment,
    @Suppress("UNUSED_PARAMETER") collapsed: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    var anchor by remember { mutableStateOf(Rect.Zero) }
    // An invisible twin of the button that reports where it is.
    Box(Modifier.matchParentSize().onGloballyPositioned { anchor = it.boundsInWindow() })

    var shown by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) {
            shown = true
            progress.animateTo(1f, spring(MorphMath.OPEN_DAMPING, MorphMath.OPEN_STIFFNESS))
        } else if (shown) {
            progress.animateTo(0f, spring(MorphMath.CLOSE_DAMPING, MorphMath.CLOSE_STIFFNESS))
            shown = false
        }
    }
    if (!shown) return

    val top = alignment == Alignment.TopEnd || alignment == Alignment.TopStart || alignment == Alignment.TopCenter
    val end = alignment == Alignment.TopEnd || alignment == Alignment.BottomEnd || alignment == Alignment.CenterEnd
    val placed = remember { PanelPlacement() }
    // The popup is its own window, so the canvas behind it is captured here and drawn through the lens
    // like any glass panel. Only Popup's content loses it (dialogs there stay frosted, as before).
    val backdrop = LocalBackdrop.current
    val glassLayer = rememberGraphicsLayer()
    val cache = remember { EffectCache() }
    val dark = TfColors.isDark
    val fill = if (backdrop != null) TfColors.GlassMenuTint else TfColors.GlassFrost
    val rim = TfColors.GlassRim
    val rimSoft = TfColors.GlassRimSoft
    val shadow = TfColors.GlassShadow
    val density = LocalDensity.current
    val corner = with(density) { 28.dp.toPx() }
    val elevation = with(density) { 18.dp.toPx() }

    Popup(
        popupPositionProvider = WholeWindow,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                    .layout { measurable, constraints ->
                        val panel = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val pos =
                            MorphMath.place(
                                anchor.left, anchor.top, anchor.right, anchor.bottom,
                                panel.width.toFloat(), panel.height.toFloat(),
                                fromTop = top, fromEnd = end,
                                maxW = constraints.maxWidth.toFloat(), maxH = constraints.maxHeight.toFloat(),
                            )
                        placed.x = pos.x
                        placed.y = pos.y
                        layout(
                            constraints.maxWidth,
                            constraints.maxHeight,
                        ) { panel.place(pos.x.roundToInt(), pos.y.roundToInt()) }
                    },
            ) {
                Column(
                    Modifier
                        .graphicsLayer {
                            val p = progress.value
                            val button = placed.buttonIn(anchor)
                            val r = MorphMath.morphRect(button, size.width, size.height, p)
                            val radius = MorphMath.lerp((button[3] - button[1]) / 2f, corner, p.coerceIn(0f, 1f))
                            shape = MorphShape(r, radius)
                            clip = true
                            alpha = MorphMath.bodyAlpha(p)
                            shadowElevation = elevation * p.coerceIn(0f, 1f)
                            ambientShadowColor = shadow
                            spotShadowColor = shadow
                            val s = MorphMath.swell(p)
                            scaleX = s
                            scaleY = s
                            transformOrigin =
                                TransformOrigin(if (end) 1f else 0f, if (top) 0f else 1f)
                        }.drawBehind {
                            val p = progress.value
                            val button = placed.buttonIn(anchor)
                            val r = MorphMath.morphRect(button, size.width, size.height, p)
                            val cr = MorphMath.lerp((button[3] - button[1]) / 2f, corner, p.coerceIn(0f, 1f))
                            val rr = RoundRect(r[0], r[1], r[2], r[3], CornerRadius(cr))
                            val outline = Path().apply { addRoundRect(rr) }
                            // Real glass: the canvas behind, bent and blurred. Drawn at the panel's final size
                            // and only clipped to the growing outline, so the effect isn't rebuilt every frame.
                            if (backdrop != null && backdrop.ready) {
                                clipPath(outline) {
                                    drawBackdrop(
                                        backdrop,
                                        glassLayer,
                                        Offset(placed.x, placed.y),
                                        cache,
                                        corner,
                                        fill,
                                        dark,
                                    )
                                }
                            }
                            drawPath(outline, fill)
                            // Specular rim: bright on top, soft below.
                            drawPath(
                                outline,
                                Brush.verticalGradient(listOf(rim, rimSoft.copy(alpha = 0.15f), rimSoft)),
                                style = Stroke(1.2.dp.toPx()),
                            )
                        }
                        // Taps on the panel itself aren't "outside".
                        .pointerInput(Unit) { detectTapGestures { } }
                        .width(IntrinsicSize.Max)
                        .padding(8.dp)
                        .graphicsLayer {
                            val a = MorphMath.contentAlpha(progress.value)
                            alpha = a
                            translationY = (1f - a) * MorphMath.CONTENT_RISE_DP * density.density * (if (top) -1 else 1)
                        },
                    content = content,
                )
            }
        }
    }
}

/** Where the open panel was placed, so the button's rectangle can be expressed inside it. */
private class PanelPlacement {
    var x = 0f
    var y = 0f

    fun buttonIn(anchor: Rect) = floatArrayOf(anchor.left - x, anchor.top - y, anchor.right - x, anchor.bottom - y)
}

/** The morphing glass outline: a rounded rectangle somewhere inside the panel's bounds. */
private class MorphShape(
    private val r: FloatArray,
    private val corner: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rounded(RoundRect(r[0], r[1], r[2], r[3], CornerRadius(corner)))
}

/** Places the popup over the whole window, so its coordinates are the window's. */
private object WholeWindow : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}

/** A row in a glass menu: icon, label and an optional switch. */
@Composable
fun GlassMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    checked: Boolean? = null,
    color: Color = TfColors.Text,
    iconAlpha: Float = 1f,
) {
    Row(
        Modifier
            .then(
                if (checked != null) {
                    // One switch for TalkBack: label plus on/off.
                    Modifier.liquidToggleable(checked) { onClick() }
                } else {
                    Modifier.liquidClickable(role = Role.Button, onClick = onClick)
                },
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color.copy(alpha = color.alpha * iconAlpha), modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f))
        if (checked != null) {
            Spacer(Modifier.width(12.dp))
            LiquidSwitch(
                checked = checked,
                onCheckedChange = null,
            )
        }
    }
}
