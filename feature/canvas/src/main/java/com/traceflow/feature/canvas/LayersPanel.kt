package com.traceflow.feature.canvas

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.model.LayerProps
import com.traceflow.core.domain.model.LayerType
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.checkerboard
import com.traceflow.ui.theme.TfColors

@Composable
fun LayersPanel(
    state: EditorUiState,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    onAddReference: () -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onToggleVisible: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onOpacity: (String, Float, Boolean) -> Unit,
    onDuplicate: (String) -> Unit,
    onMergeDown: (String) -> Unit,
    onClear: (String) -> Unit,
    onToggleGrayscale: (String) -> Unit,
    onToggleExport: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onTransform: (String) -> Unit,
    onFloat: (String) -> Unit,
    onClose: () -> Unit,
) {
    var renaming by remember { mutableStateOf<LayerProps?>(null) }

    ChromePanel(shape = RoundedCornerShape(24.dp), modifier = Modifier.width(320.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 18.dp, end = 6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Layers", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${state.layers.size} ${if (state.layers.size == 1) "layer" else "layers"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TfColors.TextMuted,
                    )
                }
                IconButton(onClick = onAddReference) { Icon(Icons.Rounded.AddPhotoAlternate, "Add reference layer") }
                IconButton(onClick = onAdd) { Icon(Icons.Rounded.Add, "Add layer") }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close layers") }
            }
            HorizontalDivider(Modifier.padding(top = 6.dp), color = TfColors.Hairline)
            // Top of the stack is shown first, like every art app.
            LazyColumn(
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(state.layers.asReversed(), key = { it.id }) { layer ->
                    LayerRow(
                        layer = layer,
                        thumbnail = state.thumbnails[layer.id],
                        active = layer.id == state.activeLayerId,
                        onSelect = { onSelect(layer.id) },
                        onToggleVisible = { onToggleVisible(layer.id) },
                        onToggleLock = { onToggleLock(layer.id) },
                        onOpacity = { v, done -> onOpacity(layer.id, v, done) },
                        onUp = { onMove(layer.id, true) },
                        onDown = { onMove(layer.id, false) },
                        onDelete = { onDelete(layer.id) },
                        onDuplicate = { onDuplicate(layer.id) },
                        onMergeDown = { onMergeDown(layer.id) },
                        onClear = { onClear(layer.id) },
                        onToggleGrayscale = { onToggleGrayscale(layer.id) },
                        onToggleExport = { onToggleExport(layer.id) },
                        onRename = { renaming = layer },
                        onTransform = { onTransform(layer.id) },
                        onFloat = { onFloat(layer.id) },
                    )
                }
            }
        }
    }

    renaming?.let { layer ->
        var text by remember(layer.id) { mutableStateOf(layer.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = TfColors.GlassFrost,
            shape = RoundedCornerShape(30.dp),
            title = { Text("Rename layer") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(layer.id, text); renaming = null }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LayerRow(
    layer: LayerProps,
    thumbnail: ImageBitmap?,
    active: Boolean,
    onSelect: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onOpacity: (Float, Boolean) -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onMergeDown: () -> Unit,
    onClear: () -> Unit,
    onToggleGrayscale: () -> Unit,
    onToggleExport: () -> Unit,
    onRename: () -> Unit,
    onTransform: () -> Unit,
    onFloat: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var sliderValue by remember(layer.id, layer.opacity) { mutableStateOf(layer.opacity) }
    val bg by animateColorAsState(
        if (active) TfColors.AccentSoft else TfColors.PanelHigh.copy(alpha = 0.5f),
        label = "rowBg",
    )
    val shape = RoundedCornerShape(16.dp)
    val isRef = layer.type == LayerType.REFERENCE
    val dim = if (layer.visible) 1f else 0.45f

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .then(if (active) Modifier.border(1.dp, TfColors.Accent.copy(alpha = 0.7f), shape) else Modifier)
            .clickable(onClick = onSelect)
            .animateContentSize()
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LayerTile(thumbnail, isRef, dim)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    layer.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TfColors.Text.copy(alpha = dim),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isRef) Tag("Reference", TfColors.Teal)
                    Text(
                        buildList {
                            add("${(layer.opacity * 100).toInt()}%")
                            if (layer.excludeFromExport) add("not exported")
                            if (layer.grayscale) add("gray")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = TfColors.TextMuted,
                    )
                }
            }
            SmallIcon(
                if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                if (layer.locked) "Unlock" else "Lock",
                tint = if (layer.locked) TfColors.Accent else TfColors.TextMuted,
                onClick = onToggleLock,
            )
            SmallIcon(
                if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                if (layer.visible) "Hide layer" else "Show layer",
                tint = if (layer.visible) TfColors.Text else TfColors.TextMuted,
                onClick = onToggleVisible,
            )
            Box {
                SmallIcon(Icons.Rounded.MoreVert, "Layer options", TfColors.TextMuted) { menu = true }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = TfColors.GlassFrost,
                ) {
                    LayerMenuItem("Move up", Icons.Rounded.KeyboardArrowUp) { menu = false; onUp() }
                    LayerMenuItem("Move down", Icons.Rounded.KeyboardArrowDown) { menu = false; onDown() }
                    LayerMenuItem("Move, scale or rotate", Icons.Rounded.OpenWith) { menu = false; onTransform() }
                    LayerMenuItem(
                        "Open in floating window",
                        Icons.Rounded.PictureInPictureAlt,
                    ) { menu = false; onFloat() }
                    LayerMenuItem("Rename", Icons.Rounded.Edit) { menu = false; onRename() }
                    LayerMenuItem("Duplicate", Icons.Rounded.ContentCopy) { menu = false; onDuplicate() }
                    LayerMenuItem("Merge down", null) { menu = false; onMergeDown() }
                    LayerMenuItem("Clear", null) { menu = false; onClear() }
                    LayerMenuItem(if (layer.grayscale) "Show in colour" else "Show in grayscale", null) {
                        menu = false
                        onToggleGrayscale()
                    }
                    LayerMenuItem(if (layer.excludeFromExport) "Include in export" else "Exclude from export", null) {
                        menu = false
                        onToggleExport()
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TfColors.Hairline)
                    DropdownMenuItem(
                        text = { Text("Delete", color = TfColors.Danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = TfColors.Danger) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
        if (active) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 2.dp, end = 10.dp, top = 2.dp),
            ) {
                Text("Opacity", style = MaterialTheme.typography.labelMedium, color = TfColors.TextMuted)
                Slider(
                    value = sliderValue,
                    onValueChange = {
                        sliderValue = it
                        onOpacity(it, false)
                    },
                    onValueChangeFinished = { onOpacity(sliderValue, true) },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = TfColors.Accent,
                            activeTrackColor = TfColors.Accent,
                            inactiveTrackColor = TfColors.PanelHighest,
                        ),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(
                    "${(sliderValue * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.width(36.dp),
                )
            }
        }
    }
}

/** Live preview of the layer's pixels over a checkerboard; an icon shows until the first one is ready. */
@Composable
private fun LayerTile(
    thumbnail: ImageBitmap?,
    isReference: Boolean,
    alpha: Float,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(44.dp)
            .clip(shape)
            .checkerboard(5.dp)
            .border(1.dp, TfColors.Hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnail != null) {
            Image(
                thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alpha = alpha,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                if (isReference) Icons.Rounded.Image else Icons.Rounded.Brush,
                contentDescription = null,
                tint = Color(0xFF55575E).copy(alpha = alpha),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun Tag(
    text: String,
    color: Color,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier =
            Modifier
                .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun SmallIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun LayerMenuItem(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text) },
        // Keep labels aligned when an item has no icon.
        leadingIcon = { if (icon != null) Icon(icon, null) else Spacer(Modifier.size(24.dp)) },
        onClick = onClick,
    )
}
