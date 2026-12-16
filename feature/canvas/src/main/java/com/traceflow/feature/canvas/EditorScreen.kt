package com.traceflow.feature.canvas

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.Tool
import com.traceflow.core.domain.model.UiMode
import com.traceflow.ui.components.BarDivider
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.ColorDot
import com.traceflow.ui.components.ToolButton
import com.traceflow.ui.theme.TfColors
import java.util.Locale

private val EdgeGap = 12.dp

/** Below this width (phones in portrait) panels stack instead of sitting side by side. */
private const val COMPACT_WIDTH_DP = 600

@Composable
fun EditorScreen(
    vm: EditorViewModel,
    onSettings: () -> Unit,
) {
    val state by vm.state.collectAsState()
    var showColor by remember { mutableStateOf(false) }
    var showBrushSliders by remember { mutableStateOf(false) }

    val pickFloating =

        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->

            if (uri != null) vm.openFloatingReference(uri)
        }

    val pickReference =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) vm.addReference(uri)
        }
    val launchPicker = {
        pickReference.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    BackHandler { if (state.transforming) vm.cancelTransform() else vm.close() }

    var drawingView by remember { mutableStateOf<DrawingView?>(null) }

    val accentArgb = TfColors.Accent.toArgb()
    val workspaceArgb = TfColors.Workspace.toArgb()
    val lite = state.settings.uiMode == UiMode.LITE

    val callbacks = remember(vm) { canvasCallbacks(vm) { drawingView } }

    LaunchedEffect(state.transforming) {
        if (state.transforming) drawingView?.revealTransform()
    }

    Box(Modifier.fillMaxSize()) {
        CanvasHost(state, vm, callbacks, accentArgb, workspaceArgb) { drawingView = it }

        // Chrome fades away while a stroke is in progress so nothing covers the line.
        val chrome = !state.isDrawing && !state.transforming

        Chrome(chrome, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(EdgeGap)) {
            ChromePanel {
                Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ToolButton(Icons.Rounded.GridView, "Back to gallery", vm::close)
                    BarDivider()
                    ToolButton(Icons.AutoMirrored.Rounded.Undo, "Undo", vm::undo, enabled = state.canUndo)
                    ToolButton(Icons.AutoMirrored.Rounded.Redo, "Redo", vm::redo, enabled = state.canRedo)
                }
            }
        }

        Chrome(chrome, Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(EdgeGap)) {
            TopRightBar(
                state = state,
                vm = vm,
                lite = lite,
                onAddReference = launchPicker,
                onPaste = { drawingView?.let { if (!ImageDrop.paste(it)) vm.onNothingToPaste() } },
                onFit = { drawingView?.fitToScreen() },
                onSettings = onSettings,
                onFloating = {
                    pickFloating.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
        }

        MovableRail(
            visible = chrome,
            side = state.settings.railSide,
            offset = state.settings.railOffset,
            onMoved = vm::moveRail,
        ) { grip ->
            ToolRail(
                kind = state.brush.kind,
                lastDrawingKind = state.lastBrush,
                tool = state.tool,
                lite = lite,
                gripModifier = grip,
                onKind = { vm.setBrushKind(it) },
                onEyedropper = { vm.setTool(if (state.tool == Tool.EYEDROPPER) Tool.DRAW else Tool.EYEDROPPER) },
                onFill = { vm.setTool(if (state.tool == Tool.FILL) Tool.DRAW else Tool.FILL) },
            )
        }

        Chrome(chrome, Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(EdgeGap)) {
            BrushControls(state, vm, showBrushSliders) { showBrushSliders = !showBrushSliders }
        }

        Chrome(chrome, Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(EdgeGap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(EdgeGap)) {
                SwatchStrip(
                    colors = state.recentColors.take(6),
                    current = state.brush.color,
                    onPick = vm::setColor,
                )
                ColorPuck(
                    color = state.brush.color,
                    onColor = { vm.setColor(it, remember = false) },
                    onColorDone = { vm.setColor(it) },
                    onTap = { showColor = true },
                )
            }
        }

        AnimatedVisibility(
            visible = chrome && state.showLayers,
            enter = fadeIn() + slideInHorizontally { it / 4 },
            exit = fadeOut() + slideOutHorizontally { it / 4 },
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    // Leave room for the tool rail when it is docked on the right.
                    .padding(
                        top = 76.dp,
                        end = if (state.settings.railSide == DockSide.RIGHT) EdgeGap + 72.dp else EdgeGap,
                        bottom = 104.dp,
                    ),
        ) {
            LayersPanel(
                state = state,
                onSelect = vm::selectLayer,
                onAdd = vm::addLayer,
                onAddReference = launchPicker,
                onDelete = vm::deleteLayer,
                onMove = vm::moveLayer,
                onToggleVisible = vm::toggleVisible,
                onToggleLock = vm::toggleLocked,
                onOpacity = vm::setLayerOpacity,
                onDuplicate = vm::duplicateLayer,
                onMergeDown = vm::mergeDown,
                onClear = vm::clearLayer,
                onToggleGrayscale = vm::toggleGrayscale,
                onToggleExport = vm::toggleExport,
                onRename = vm::renameLayer,
                onTransform = vm::beginTransform,
                onFloat = vm::openLayerInFloating,
                onClose = vm::toggleLayersPanel,
            )
        }

        TransformChrome(state.transforming, vm, Modifier.align(Alignment.BottomCenter))

        state.floating?.let { img ->
            FloatingReference(img, onSample = vm::sampleFloating, onClose = vm::closeFloating)
        }

        if (state.busy) {
            ChromePanel(Modifier.align(Alignment.Center)) {
                CircularProgressIndicator(Modifier.padding(16.dp).size(32.dp), strokeWidth = 3.dp)
            }
        }
    }

    if (showColor) {
        ColorPickerDialog(
            initial = state.brush.color,
            recent = state.recentColors,
            onPick = { vm.setColor(it); showColor = false },
            onDismiss = { showColor = false },
        )
    }
}

/**
 * Hosts the drawing view and, under it, the low-latency ink overlay. The overlay's surface shows
 * above the window while touches still reach the drawing view, which is on top of the hierarchy.
 */
@Composable
private fun CanvasHost(
    state: EditorUiState,
    vm: EditorViewModel,
    callbacks: DrawingView.Callbacks,
    accentArgb: Int,
    workspaceArgb: Int,
    onCreated: (DrawingView) -> Unit,
) {
    var drawingView by remember { mutableStateOf<DrawingView?>(null) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val frame = FrameLayout(ctx)
            val overlay = InkOverlay(ctx)
            frame.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            val view = DrawingView(ctx, callbacks)
            frame.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            view.inkOverlay = overlay
            drawingView = view
            onCreated(view)
            ctx.findActivity()?.let { activity ->
                ImageDrop.install(activity, view, accentArgb, vm::addReferences, vm::onImportRejected)
            }
            frame
        },
        update = {
            val view = drawingView ?: return@AndroidView
            view.editor = vm.editor
            view.brush = state.brush
            view.tool = state.tool
            view.fingerDrawing = state.fingerDrawing
            view.sideButtonAction = state.settings.sideButton
            view.palmRejection = state.settings.palmRejection
            view.hoverPreview = state.settings.hoverPreview
            view.holdToSnap = state.settings.holdToSnap
            view.lowLatency = state.settings.lowLatencyInk
            view.drawingSound = state.settings.drawingSound
            view.railOnRight = state.settings.railSide == DockSide.RIGHT
            view.workspaceColor = workspaceArgb
            // Reading revision/viewTick here makes document and live-transform changes repaint.
            if (state.revision >= 0 && state.viewTick >= 0) view.invalidate()
        },
    )
}

/** Routes canvas input events to the view model. [view] is read lazily: it exists only after layout. */
private fun canvasCallbacks(
    vm: EditorViewModel,
    view: () -> DrawingView?,
) = object : DrawingView.Callbacks {
    override fun onStrokeStart() = vm.onStrokeStart()

    override fun onStrokeEnd() = vm.onStrokeEnd()

    override fun onUndoGesture() = vm.undo()

    override fun onRedoGesture() = vm.redo()

    override fun onColorSampled(color: Int) = vm.setColor(color)

    override fun onBlocked(reason: String) = vm.onBlocked(reason)

    override fun onPasteShortcut() {
        view()?.let { if (!ImageDrop.paste(it)) vm.onNothingToPaste() }
    }

    override fun onFillAt(
        x: Float,
        y: Float,
    ) = vm.fillAt(x, y)
}

/** Reference, transform (Pro only), layers and the More menu. */
@Composable
private fun TopRightBar(
    state: EditorUiState,
    vm: EditorViewModel,
    lite: Boolean,
    onAddReference: () -> Unit,
    onPaste: () -> Unit,
    onFit: () -> Unit,
    onSettings: () -> Unit,
    onFloating: () -> Unit,
) {
    ChromePanel {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!lite) {
                ToolButton(Icons.Rounded.AddPhotoAlternate, "Add reference image", onAddReference)
                ToolButton(Icons.Rounded.OpenWith, "Move, scale or rotate layer", { vm.beginTransform() })
            }
            ToolButton(Icons.Rounded.Layers, "Layers", vm::toggleLayersPanel, selected = state.showLayers)
            OverflowMenu(
                fingerDrawing = state.fingerDrawing,
                onPaste = onPaste,
                onSave = vm::saveNow,
                onExport = vm::exportPng,
                onFit = onFit,
                onToggleFinger = vm::toggleFingerDrawing,
                lite = lite,
                onToggleLite = vm::toggleUiMode,
                onSettings = onSettings,
                onFloating = onFloating,
            )
        }
    }
}

/** The brush puck plus, when tapped, the brush panel (or fill options while the fill tool is on). */
@Composable
private fun BrushControls(
    state: EditorUiState,
    vm: EditorViewModel,
    showPanel: Boolean,
    onTogglePanel: () -> Unit,
) {
    // On a phone the panel can't fit beside the puck without covering the colour controls, so it
    // opens above it instead.
    val compact = LocalConfiguration.current.screenWidthDp < COMPACT_WIDTH_DP
    val puck: @Composable () -> Unit = {
        BrushPuck(
            size = state.brush.size,
            opacity = state.brush.opacity,
            color = state.brush.color,
            onSize = vm::setBrushSize,
            onOpacity = vm::setBrushOpacity,
            onTap = onTogglePanel,
        )
    }
    val panels: @Composable () -> Unit = {
        val fill = state.tool == Tool.FILL
        AnimatedVisibility(showPanel && fill, enter = fadeIn(), exit = fadeOut()) {
            FillPanel(state.fill, vm::setFillOptions)
        }
        AnimatedVisibility(showPanel && !fill, enter = fadeIn(), exit = fadeOut()) {
            BrushPanel(
                size = state.brush.size,
                opacity = state.brush.opacity,
                stabilizer = state.brush.stabilizer,
                curve = state.brush.pressureCurve,
                onSize = vm::setBrushSize,
                onOpacity = vm::setBrushOpacity,
                onStabilizer = vm::setStabilizer,
                onCurve = vm::setPressureCurve,
            )
        }
    }
    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(EdgeGap)) {
            panels()
            puck()
        }
    } else {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(EdgeGap)) {
            puck()
            panels()
        }
    }
}

/** The hint and the flip/reset/cancel/Done bar shown while a layer is being transformed. */
@Composable
private fun TransformChrome(
    visible: Boolean,
    vm: EditorViewModel,
    modifier: Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.safeDrawingPadding(),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Above the bar, so it never covers the rotate handle at the top of the layer.
            ChromePanel {
                Text(
                    "Drag to move · corners to scale · top handle or two fingers to rotate",
                    style = MaterialTheme.typography.labelLarge,
                    color = TfColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            TransformBar(
                onFlipH = { vm.flipTransform(horizontal = true) },
                onFlipV = { vm.flipTransform(horizontal = false) },
                onReset = vm::resetTransform,
                onCancel = vm::cancelTransform,
                onDone = vm::commitTransform,
            )
            Spacer(Modifier.height(EdgeGap))
        }
    }
}

@Composable
private fun TransformBar(
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    ChromePanel {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ToolButton(Icons.Rounded.Flip, "Flip horizontally", onFlipH)
            ToolButton(Icons.Rounded.Flip, "Flip vertically", onFlipV, modifier = Modifier.rotate(90f))
            ToolButton(Icons.Rounded.RestartAlt, "Reset position", onReset)
            BarDivider()
            ToolButton(Icons.Rounded.Close, "Cancel transform", onCancel)
            Spacer(Modifier.width(4.dp))
            Button(
                onClick = onDone,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = TfColors.Accent,
                        contentColor = TfColors.OnAccent,
                    ),
            ) {
                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Done")
            }
        }
    }
}

@Composable
private fun Chrome(
    visible: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) { content() }
}

@Composable
private fun SwatchStrip(
    colors: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
) {
    ChromePanel {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            colors.forEach { c ->
                ColorDot(
                    color = Color(c),
                    size = 28.dp,
                    selected = c == current,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable { onPick(c) }
                            .semantics { contentDescription = "Use colour ${colorToHex(c)}" },
                )
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    fingerDrawing: Boolean,
    onPaste: () -> Unit,
    onSave: () -> Unit,
    onExport: (Boolean) -> Unit,
    onFit: () -> Unit,
    onToggleFinger: () -> Unit,
    lite: Boolean,
    onToggleLite: () -> Unit,
    onSettings: () -> Unit,
    onFloating: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ToolButton(Icons.Rounded.MoreHoriz, "More", { open = true }, selected = open)
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = TfColors.PanelHigh,
        ) {
            MenuItem("Paste image", Icons.Rounded.ContentPaste) { open = false; onPaste() }
            MenuItem("Floating reference…", Icons.Rounded.PictureInPictureAlt) { open = false; onFloating() }
            MenuItem("Save", Icons.Rounded.Save) { open = false; onSave() }
            MenuItem("Export PNG", Icons.Rounded.FileDownload) { open = false; onExport(false) }
            MenuItem("Export PNG (transparent)", Icons.Rounded.FileDownload) { open = false; onExport(true) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TfColors.Hairline)
            MenuItem("Fit canvas to screen", Icons.Rounded.ZoomOutMap) { open = false; onFit() }
            DropdownMenuItem(
                text = { Text("Finger drawing") },
                leadingIcon = { Icon(Icons.Rounded.TouchApp, null) },
                trailingIcon = {
                    Switch(
                        checked = fingerDrawing,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedTrackColor = TfColors.Accent),
                    )
                },
                onClick = onToggleFinger,
            )
            DropdownMenuItem(
                text = { Text("Lite interface") },
                leadingIcon = { Icon(Icons.Rounded.SpaceDashboard, null) },
                trailingIcon = {
                    Switch(
                        checked = lite,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedTrackColor = TfColors.Accent),
                    )
                },
                onClick = onToggleLite,
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TfColors.Hairline)
            MenuItem("Settings", Icons.Rounded.Settings) { open = false; onSettings() }
        }
    }
}

@Composable
private fun MenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, null) },
        onClick = onClick,
    )
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/** Used by previews and the colour dot. */
fun colorToHex(c: Int) = String.format(Locale.ROOT, "#%06X", 0xFFFFFF and c)
