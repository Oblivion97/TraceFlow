package com.traceflow.feature.gallery

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.traceflow.core.data.ImageIO
import com.traceflow.core.data.ProjectInfo
import com.traceflow.core.domain.MemoryBudget
import com.traceflow.core.domain.TextSearch
import com.traceflow.core.domain.TraceOptions
import com.traceflow.core.domain.model.CANVAS_PRESETS
import com.traceflow.core.domain.model.CanvasPreset
import com.traceflow.ui.components.TraceFlowLogo
import com.traceflow.ui.glass.GlassAlert
import com.traceflow.ui.glass.GlassAurora
import com.traceflow.ui.glass.GlassCircleButton
import com.traceflow.ui.glass.GlassDialog
import com.traceflow.ui.glass.GlassMenuItem
import com.traceflow.ui.glass.GlassPanel
import com.traceflow.ui.glass.LargeTitle
import com.traceflow.ui.glass.LiquidSlider
import com.traceflow.ui.glass.LiquidSwitch
import com.traceflow.ui.glass.LocalBackdrop
import com.traceflow.ui.glass.LocalGlassDialogClose
import com.traceflow.ui.glass.MorphPopup
import com.traceflow.ui.glass.PublishScreenBackdrop
import com.traceflow.ui.glass.backdropSource
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.glass.liquidToggleable
import com.traceflow.ui.glass.rememberBackdrop
import com.traceflow.ui.theme.TfColors
import java.io.File
import kotlin.math.roundToInt

@Composable
fun GalleryScreen(
    vm: GalleryViewModel,
    onOpen: (File) -> Unit,
    onNewCanvas: (Int, Int) -> Unit,
    onTrace: (android.net.Uri, TraceOptions) -> Unit,
    onSettings: () -> Unit,
    /** The size chosen in Settings; listed first in New canvas. */
    defaultCanvas: Pair<Int, Int>,
) {
    val all by vm.projects.collectAsState()
    var query by remember { mutableStateOf("") }
    val projects = remember(all, query) { all.filter { TextSearch.matches(it.name, query) } }
    var showNew by remember { mutableStateOf(false) }
    var tracing by remember { mutableStateOf<android.net.Uri?>(null) }
    LaunchedEffect(Unit) { vm.refresh() }

    val pickPhoto =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            // A set-up step first: how visible the photo is, and whether it's grey.
            if (uri != null) tracing = uri
        }
    val trace = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val aurora = rememberBackdrop()
    PublishScreenBackdrop(aurora)
    Box(Modifier.fillMaxSize()) {
        // The aurora is what the glass tiles bend; the list scrolls over it.
        GlassAurora(Modifier.fillMaxSize().backdropSource(aurora))
        CompositionLocalProvider(LocalBackdrop provides aurora) {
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
                item(span = { GridItemSpan(maxLineSpan) }) { Header(all.size, onSettings) }
                if (all.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { SearchCapsule(query) { query = it } }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ActionCards(onTrace = trace, onNew = { showNew = true })
                }
                if (all.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { EmptyState() }
                } else if (projects.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "No drawings match “$query”",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TfColors.TextMuted,
                        )
                    }
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "Recent",
                            style = MaterialTheme.typography.titleLarge,
                            color = TfColors.Text,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(projects, key = { it.file.absolutePath }) { p ->
                        ProjectCard(p, vm, onOpen = { onOpen(p.file) })
                    }
                }
            }
        }
    }

    // Dialogs bend the aurora behind them like the rest of the glass.
    CompositionLocalProvider(LocalBackdrop provides aurora) {
        tracing?.let { uri ->
            TraceSetupSheet(
                uri = uri,
                onStart = { options ->
                    tracing = null
                    onTrace(uri, options)
                },
                onDismiss = { tracing = null },
            )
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
}

@Composable
private fun Header(
    count: Int,
    onSettings: () -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TraceFlowLogo(36.dp)
            Spacer(Modifier.weight(1f))
            GlassCircleButton(Icons.Rounded.Settings, "Settings", onSettings)
        }
        Spacer(Modifier.height(10.dp))
        LargeTitle("Library")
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
}

/** The two big entry points, as glass tiles side by side. */
@Composable
private fun ActionCards(
    onTrace: () -> Unit,
    onNew: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ActionCard(
            "Trace a photo",
            "Draw over any picture",
            Icons.Rounded.AddPhotoAlternate,
            true,
            onTrace,
            Modifier.weight(1f),
        )
        ActionCard("New canvas", "Start from a blank page", Icons.Rounded.Add, false, onNew, Modifier.weight(1f))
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
    val iconBg =
        if (accent) {
            Brush.linearGradient(listOf(TfColors.Accent, TfColors.AccentEnd))
        } else {
            Brush.linearGradient(listOf(TfColors.LensFill, TfColors.LensFill))
        }
    GlassPanel(modifier.heightIn(min = 120.dp), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.fillMaxWidth().liquidClickable(onClick = onClick).padding(16.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(iconBg), contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    null,
                    tint = if (accent) TfColors.OnAccent else TfColors.Text,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            // One line each: a title broken over two lines reads as two separate labels.
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = TfColors.Text,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = TfColors.TextMuted,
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
    val shape = RoundedCornerShape(22.dp)

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.8f)
                .shadow(10.dp, shape, ambientColor = TfColors.GlassShadow, spotColor = TfColors.GlassShadow)
                .clip(shape)
                .background(TfColors.Paper)
                .liquidClickable(onClick = onOpen),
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
                MorphPopup(menu, onDismiss = { menu = false }, alignment = Alignment.BottomEnd, collapsed = 48.dp) {
                    GlassMenuItem("Rename", Icons.Rounded.Edit, {
                        menu = false
                        renaming = true
                    })
                    GlassMenuItem("Delete", Icons.Rounded.Delete, {
                        menu = false
                        confirmDelete = true
                    }, color = TfColors.Danger)
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(p.name) }
        GlassAlert(
            title = "Rename",
            onDismiss = { renaming = false },
            confirmLabel = "Rename",
            onConfirm = {
                renaming = false
                vm.rename(p.file, text)
            },
        ) { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) }
    }
    if (confirmDelete) {
        GlassAlert(
            title = "Delete “${p.name}”?",
            text = "This can't be undone.",
            onDismiss = { confirmDelete = false },
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                vm.delete(p.file)
            },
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
    GlassDialog(onDismissRequest = onDismiss) {
        val close = LocalGlassDialogClose.current
        run {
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
                            PresetTile(preset, layersFor(preset), Modifier.weight(1f)) { close { onPick(preset) } }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { close(onDismiss) }) { Text("Cancel", color = TfColors.TextMuted) }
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
            .background(TfColors.LensFill)
            .liquidClickable(enabled = fits, onClick = onClick)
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

/** Glass search field that filters drawings by name. */
@Composable
private fun SearchCapsule(
    query: String,
    onQuery: (String) -> Unit,
) {
    GlassPanel(Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(percent = 50), elevation = 6.dp) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = TfColors.TextMuted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Search drawings", style = MaterialTheme.typography.bodyLarge, color = TfColors.TextMuted)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = TfColors.Text),
                    cursorBrush = SolidColor(TfColors.Accent),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search drawings" },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQuery("") },
                ) { Icon(Icons.Rounded.Close, "Clear search", tint = TfColors.TextMuted) }
            }
        }
    }
}

/**
 * Set-up before tracing: see the photo as it will look as a reference, choose how visible it is and
 * whether it's grey. The reference rules don't change: locked, not exported, opacity adjustable later.
 */
@Composable
private fun TraceSetupSheet(
    uri: android.net.Uri,
    onStart: (TraceOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // null while loading; a failure is shown instead of a blank preview and a dead button.
    val loaded by produceState<Result<android.graphics.Bitmap>?>(null, uri) {
        value = runCatching { ImageIO.decode(context, uri, PREVIEW_SIDE) }
    }
    val preview = loaded?.getOrNull()
    var opacity by remember { mutableFloatStateOf(TraceOptions.DEFAULT_OPACITY) }
    var grayscale by remember { mutableStateOf(false) }
    GlassDialog(onDismissRequest = onDismiss) {
        val close = LocalGlassDialogClose.current
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Set up your reference", style = MaterialTheme.typography.titleLarge, color = TfColors.Text)
            val ratio = preview?.let { it.width.toFloat() / it.height } ?: 0.8f
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TfColors.Paper),
            ) {
                if (loaded?.isFailure == true) {
                    Text(
                        "Couldn't open this photo. Try another one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TfColors.Danger,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                }
                preview?.let {
                    val gray = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                    Image(
                        it.asImageBitmap(),
                        contentDescription = "Your photo as a reference",
                        contentScale = ContentScale.Fit,
                        alpha = opacity,
                        colorFilter = if (grayscale) gray else null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Visibility",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TfColors.Text,
                    modifier = Modifier.width(96.dp),
                )
                LiquidSlider(
                    value = opacity,
                    onValueChange = { opacity = it },
                    valueRange = 0.1f..1f,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Reference visibility" },
                )
                Text(
                    "${(opacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = TfColors.TextMuted,
                )
            }
            Row(
                Modifier.liquidToggleable(grayscale) { grayscale = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Grayscale", style = MaterialTheme.typography.bodyLarge, color = TfColors.Text)
                    Text(
                        "Easier to see your lines over a colourful photo",
                        style = MaterialTheme.typography.bodySmall,
                        color = TfColors.TextMuted,
                    )
                }
                LiquidSwitch(checked = grayscale, onCheckedChange = null)
            }
            Text(
                "The photo stays locked and isn't exported. You can change all of this later in Layers.",
                style = MaterialTheme.typography.bodySmall,
                color = TfColors.TextMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    onClick = { close(onDismiss) },
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel", color = TfColors.TextMuted) }
                Button(
                    onClick = { close { onStart(TraceOptions(opacity, grayscale)) } },
                    enabled = preview != null,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = TfColors.Accent,
                            contentColor = TfColors.OnAccent,
                        ),
                    modifier = Modifier.weight(1.4f),
                ) { Text("Start tracing") }
            }
        }
    }
}

private const val PREVIEW_SIDE = 1024
