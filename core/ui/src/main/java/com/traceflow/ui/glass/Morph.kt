package com.traceflow.ui.glass

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.traceflow.ui.theme.TfColors
import kotlinx.coroutines.delay

/**
 * A glass control that morphs open: it starts exactly over its button ([collapsed] across) and grows
 * into a panel on a spring, then shrinks back into the button when closed, like Apple's glass menus.
 * Place it inside the same Box as the button; [alignment] pins the corner it grows from.
 */
@Composable
fun MorphPopup(
    open: Boolean,
    onDismiss: () -> Unit,
    alignment: Alignment,
    collapsed: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) {
            shown = true
            delay(FRAME_MS) // let the collapsed shape draw once, so the growth is visible
            expanded = true
        } else if (shown) {
            expanded = false
            delay(CLOSE_MS)
            shown = false
        }
    }
    if (!shown) return
    val corner by animateDpAsState(if (expanded) 28.dp else collapsed / 2, MorphSpringDp, label = "corner")
    val contentAlpha by animateFloatAsState(if (expanded) 1f else 0f, tween(if (expanded) 220 else 90), label = "fade")
    // The popup window is padded so the soft shadow isn't cut off square; the offset cancels the padding.
    val pad = with(LocalDensity.current) { SHADOW_ROOM.roundToPx() }
    val horizontal = if (alignment == Alignment.TopStart || alignment == Alignment.BottomStart) -pad else pad
    val vertical = if (alignment == Alignment.BottomEnd || alignment == Alignment.BottomStart) pad else -pad
    Popup(
        alignment = alignment,
        offset = IntOffset(horizontal, vertical),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        // A popup is its own window: its glass frosts rather than bending the screen behind.
        CompositionLocalProvider(LocalBackdrop provides null) {
            GlassPanel(
                Modifier
                    .padding(SHADOW_ROOM)
                    .animateContentSize(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)),
                shape = RoundedCornerShape(corner),
            ) {
                if (expanded) {
                    Column(Modifier.alpha(contentAlpha).width(IntrinsicSize.Max).padding(8.dp), content = content)
                } else {
                    Box(Modifier.size(collapsed))
                }
            }
        }
    }
}

private val MorphSpringDp = spring<Dp>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
private val SHADOW_ROOM = 18.dp
private const val FRAME_MS = 16L
private const val CLOSE_MS = 260L

/** A row in a glass menu: icon, label and an optional switch. */
@Composable
fun GlassMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    checked: Boolean? = null,
    color: Color = TfColors.Text,
) {
    Row(
        Modifier
            .clickable(role = if (checked != null) Role.Switch else Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f))
        if (checked != null) {
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = TfColors.Accent),
            )
        }
    }
}
