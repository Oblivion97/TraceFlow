package com.traceflow.feature.gallery

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.traceflow.core.data.ProjectInfo
import com.traceflow.core.domain.MemoryBudget
import com.traceflow.core.domain.model.CANVAS_PRESETS
import com.traceflow.core.domain.model.CanvasPreset
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.TraceFlowLogo
import com.traceflow.ui.theme.TfColors
import java.io.File

@Composable
fun GalleryScreen(
    vm: GalleryViewModel,
    onOpen: (File) -> Unit,
    onNewCanvas: (Int, Int) -> Unit,
    onTrace: (android.net.Uri) -> Unit,
    onSettings: () -> Unit,
    /** The size chosen in Settings; listed first in New canvas. */
    defaultCanvas: Pair<Int, Int>,
) {
    val projects by vm.projects.collectAsState()
    var showNew by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }

    val pickPhoto =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) onTrace(uri)
        }
    val trace = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize().background(TfColors.Background)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding =
                PaddingValues(
                    start = 24.dp,
                    end = 24.dp,
                    top = insets.calculateTopPadding() + 24.dp,
                    bottom = insets.calculateBottomPadding() + 24.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Header(projects.size, onSettings) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                ActionCards(onTrace = trace, onNew = { showNew = true })
            }
            if (projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyState() }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Recent",
                        style = MaterialTheme.typography.titleMedium,
                        color = TfColors.TextMuted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(projects, key = { it.file.absolutePath }) { p ->
                    ProjectCard(p, vm, onOpen = { onOpen(p.file) })
                }
            }
        }
    }

    if (showNew) {
        NewCanvasDialog(
            defaultCanvas = defaultCanvas,
            layersFor = { vm.budget.maxLayers(it.width, it.height) },
            onPick = { showNew = false; onNewCanvas(it.width, it.height) },
            onDismiss = { showNew = false },
        )
    }
}

@Composable
private fun Header(
    count: Int,
    onSettings: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TraceFlowLogo(48.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text("TraceFlow", style = MaterialTheme.typography.headlineMedium, color = TfColors.Text)
            Text(
                when (count) {
                    0 -> "Your gallery is empty"
                    1 -> "1 drawing"
                    else -> "$count drawings"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TfColors.TextMuted,
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = TfColors.TextMuted) }
    }
}

/** The two big entry points. Side by side on tablets; stacked on phones so titles never wrap. */
@Composable
private fun ActionCards(
    onTrace: () -> Unit,
    onNew: () -> Unit,
) {
    BoxWithConstraints {
        val trace: @Composable (Modifier) -> Unit = { m ->
            ActionCard(
                title = "Trace a photo",
                subtitle = "Draw over any picture",
                icon = Icons.Rounded.AddPhotoAlternate,
                accent = true,
                onClick = onTrace,
                modifier = m,
            )
        }
        val blank: @Composable (Modifier) -> Unit = { m ->
            ActionCard(
                title = "New canvas",
                subtitle = "Start from a blank page",
                icon = Icons.Rounded.Add,
                accent = false,
                onClick = onNew,
                modifier = m,
            )
        }
        if (maxWidth < 600.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                trace(Modifier.fillMaxWidth())
                blank(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                trace(Modifier.weight(1f))
                blank(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val bg =
        if (accent) {
            Brush.linearGradient(listOf(TfColors.Accent, Color(0xFFFF5A6E)))
        } else {
            Brush.linearGradient(listOf(TfColors.PanelHigh, TfColors.Panel))
        }
    val fg = if (accent) TfColors.OnAccent else TfColors.Text
    Row(
        modifier
            .heightIn(min = 88.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (accent) Color.Transparent else TfColors.Hairline, shape)
            .clickable(onClick = onClick)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (accent) Color.White.copy(alpha = 0.25f) else TfColors.PanelHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            // One line each: a title broken over two lines reads as two separate labels.
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = fg.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TraceFlowLogo(88.dp)
        Spacer(Modifier.height(20.dp))
        Text("No drawings yet", style = MaterialTheme.typography.titleLarge, color = TfColors.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Trace a photo to draw over a picture,\nor start a new canvas from scratch.",
            style = MaterialTheme.typography.bodyMedium,
            color = TfColors.TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ProjectCard(
    p: ProjectInfo,
    vm: GalleryViewModel,
    onOpen: () -> Unit,
) {
    val thumb by produceState<android.graphics.Bitmap?>(null, p.file, p.modified) { value = vm.thumbnail(p) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.8f)
                .clip(shape)
                .background(TfColors.Paper)
                .border(1.dp, TfColors.Hairline, shape)
                .clickable(onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            thumb?.let {
                Image(
                    it.asImageBitmap(),
                    contentDescription = p.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    p.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    color = TfColors.Text,
                )
                Text(
                    "Edited ${DateUtils.getRelativeTimeSpanString(
                        p.modified,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                    )}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TfColors.TextMuted,
                    maxLines = 1,
                )
            }
            Box {
                IconButton(onClick = {
                    menu = true
                }) { Icon(Icons.Rounded.MoreHoriz, "Options for ${p.name}", tint = TfColors.TextMuted) }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = TfColors.PanelHigh,
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; renaming = true },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = TfColors.Danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = TfColors.Danger) },
                        onClick = { menu = false; confirmDelete = true },
                    )
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            containerColor = TfColors.PanelHigh,
            title = { Text("Rename") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { renaming = false; vm.rename(p.file, text) }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = TfColors.PanelHigh,
            title = { Text("Delete “${p.name}”?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; vm.delete(p.file) },
                ) { Text("Delete", color = TfColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NewCanvasDialog(
    defaultCanvas: Pair<Int, Int>,
    layersFor: (CanvasPreset) -> Int,
    onPick: (CanvasPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        ChromePanel(shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("New canvas", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Pick a size. You can trace or add reference images later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TfColors.TextMuted,
                )
                Spacer(Modifier.height(20.dp))
                // Two rows keep each tile large enough to read on a phone and a tablet.
                // The default size comes first; a custom default from an older version is offered too.
                val (dw, dh) = defaultCanvas
                val presets =
                    (CANVAS_PRESETS.filter { it.matches(dw, dh) }.ifEmpty { listOf(CanvasPreset("Default", dw, dh)) }) +
                        CANVAS_PRESETS.filterNot { it.matches(dw, dh) }
                presets.chunked(3).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        row.forEach { preset ->
                            PresetTile(preset, layersFor(preset), Modifier.weight(1f)) { onPick(preset) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TfColors.TextMuted) }
                }
            }
        }
    }
}

/**
 * A tile that draws the preset's real proportions so people can see the shape they're picking.
 * Sizes this device can't hold (fewer than MemoryBudget.MIN_LAYERS layers) are shown but disabled.
 */
@Composable
private fun PresetTile(
    preset: CanvasPreset,
    maxLayers: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val fits = maxLayers >= MemoryBudget.MIN_LAYERS
    Column(
        modifier
            .clip(shape)
            .background(TfColors.PanelHigh)
            .clickable(enabled = fits, onClick = onClick)
            .alpha(if (fits) 1f else 0.45f)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val paper = TfColors.Paper
        Canvas(Modifier.fillMaxWidth().height(88.dp)) {
            val ratio = preset.width.toFloat() / preset.height
            val maxW = size.width * 0.8f
            val maxH = size.height * 0.9f
            val (w, h) = if (ratio > maxW / maxH) maxW to maxW / ratio else maxH * ratio to maxH
            val topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f)
            drawRoundRect(paper, topLeft, Size(w, h), CornerRadius(4.dp.toPx()))
        }
        Spacer(Modifier.height(10.dp))
        Text(preset.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(preset.dimensions, style = MaterialTheme.typography.labelSmall, color = TfColors.TextMuted)
        Text(
            if (fits) "Up to $maxLayers layers" else "Too big for this device",
            style = MaterialTheme.typography.labelSmall,
            color = if (fits) TfColors.Teal else TfColors.Danger,
        )
    }
}
