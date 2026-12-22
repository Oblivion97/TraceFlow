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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.traceflow.core.domain.model.BrushKind
import com.traceflow.core.domain.model.DockSide
import com.traceflow.core.domain.model.Tool
import com.traceflow.core.domain.model.UiMode
import com.traceflow.ui.components.BarDivider
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.components.ColorDot
import com.traceflow.ui.components.ToolButton
import com.traceflow.ui.glass.GlassCircleButton
import com.traceflow.ui.glass.GlassMenuItem
import com.traceflow.ui.glass.Liquid
import com.traceflow.ui.glass.LocalBackdrop
import com.traceflow.ui.glass.MorphPopup
import com.traceflow.ui.glass.PublishScreenBackdrop
import com.traceflow.ui.glass.backdropSource
import com.traceflow.ui.glass.liquidClickable
import com.traceflow.ui.glass.rememberBackdrop
import com.traceflow.ui.theme.TfColors
import java.util.Locale

private val EdgeGap = 12.dp
private val BarSpring =
    spring(
        dampingRatio = 0.75f,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )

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
    var showExport by remember { mutableStateOf(false) }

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
    var inkOverlay by remember { mutableStateOf<InkOverlay?>(null) }

    val accentArgb = TfColors.Accent.toArgb()
    val workspaceArgb = TfColors.Workspace.toArgb()
    val lite = state.settings.uiMode == UiMode.LITE

    var quickAt by remember { mutableStateOf<Offset?>(null) }
    var quickOpen by remember { mutableStateOf(false) }
    val callbacks =
        remember(vm) {
            canvasCallbacks(vm, { drawingView }) { x, y ->
                quickAt = Offset(x, y)
                quickOpen = true
            }
        }

    LaunchedEffect(state.transforming) {
        if (state.transforming) drawingView?.revealTransform()
    }

    val backdrop = rememberBackdrop()
    PublishScreenBackdrop(backdrop)
    Box(Modifier.fillMaxSize()) {
        // The ink surface must stay out of the backdrop: glass panels redraw the backdrop at their own
        // offsets, and a SurfaceView is placed wherever its node was drawn last, so inside it the live
        // ink would jump away from the pen while any glass is on screen.
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> InkOverlay(ctx).also { inkOverlay = it } },
        )
        // The canvas is what the glass chrome bends and blurs; the chrome itself is drawn above it.
        Box(Modifier.fillMaxSize().backdropSource(backdrop)) {
            CanvasHost(state, vm, callbacks, inkOverlay, accentArgb, workspaceArgb) { drawingView = it }
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            quickAt?.let { at -> QuickToolsAnchor(at, quickOpen, state, vm) { quickOpen = false } }
            // Chrome fades away while a stroke is in progress so nothing covers the line.
            val chrome = !state.isDrawing && !state.transforming

            Chrome(chrome, Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding().padding(EdgeGap)) {
                EditorTopBar(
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
                    onExport = { showExport = true },
                )
            }

            EditorSidePanels(state, vm, chrome, lite)

            // Above the canvas, top bar, layer strip and rail, so a tap on any of them closes the panel first.
            DismissOutside(chrome && showBrushSliders) { showBrushSliders = false }

            Chrome(chrome, Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(EdgeGap)) {
                BrushControls(state, vm, showBrushSliders) { showBrushSliders = !showBrushSliders }
            }

            Chrome(chrome, Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(EdgeGap)) {
                var palette by remember { mutableStateOf(false) }
                Box {
                    ColorPuck(
                        color = state.brush.color,
                        onColor = { vm.setColor(it, remember = false) },
                        onColorDone = { vm.setColor(it) },
                        onTap = { palette = true },
                    )
// Tapping the colour morphs it into a glass palette of recent colours.
                    MorphPopup(
                        palette,
                        onDismiss = { palette = false },
                        alignment = Alignment.BottomEnd,
                        collapsed = 68.dp,
                    ) {
                        ColorPalette(
                            colors = state.recentColors,
                            current = state.brush.color,
                            onPick = { vm.setColor(it); palette = false },
                            onMore = { palette = false; showColor = true },
                        )
                    }
                }
            }

            LayersPanelHost(chrome && state.showLayers, state, vm, launchPicker)

            TransformChrome(state.transforming, vm, Modifier.align(Alignment.BottomCenter))

            FloatingWindow(state, vm)

            if (state.busy) {
                ChromePanel(Modifier.align(Alignment.Center)) {
                    CircularProgressIndicator(Modifier.padding(16.dp).size(32.dp), strokeWidth = 3.dp)
                }
            }
        }
    }

    // Dialogs bend the drawing behind them like the rest of the glass.
    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        if (showExport) {
            ExportSheet(
                state = state,
                preview = vm::exportPreview,
                onExport = { format, transparent ->
                    showExport = false
                    vm.export(format, transparent)
                },
                onDismiss = { showExport = false },
            )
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
}

/**
 * Hosts the drawing view and hands it the low-latency ink overlay, which lives beneath it outside the
 * glass backdrop. The overlay's surface shows above the window while touches still reach the drawing
 * view, which is on top of the hierarchy.
 */
@Composable
private fun CanvasHost(
    state: EditorUiState,
    vm: EditorViewModel,
    callbacks: DrawingView.Callbacks,
    inkOverlay: InkOverlay?,
    accentArgb: Int,
    workspaceArgb: Int,
    onCreated: (DrawingView) -> Unit,
) {
    var drawingView by remember { mutableStateOf<DrawingView?>(null) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val frame = FrameLayout(ctx)
            val view = DrawingView(ctx, callbacks)
            frame.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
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
            view.inkOverlay = inkOverlay
            view.brush = state.brush
            view.tool = state.tool
            view.fingerDrawing = state.fingerDrawing
            view.sideButtonAction = state.settings.sideButton
            view.palmRejection = state.settings.palmRejection
            view.hoverPreview = state.settings.hoverPreview
            view.quickTools = state.settings.quickTools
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
    onQuickTools: (Float, Float) -> Unit,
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

    override fun onQuickTools(
        x: Float,
        y: Float,
    ) = onQuickTools(x, y)
}

/**
 * Apple-style top bar: back, a title capsule (drawing, active layer, save status), undo/redo, and a
 * ••• button that morphs into the glass menu.
 */
@Composable
private fun EditorTopBar(
    state: EditorUiState,
    vm: EditorViewModel,
    lite: Boolean,
    onAddReference: () -> Unit,
    onPaste: () -> Unit,
    onFit: () -> Unit,
    onSettings: () -> Unit,
    onFloating: () -> Unit,
    onExport: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassCircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back to gallery", vm::close)
        // The title takes what it needs (ellipsized when long); the rest pushes undo/redo and ••• right.
        Box(Modifier.weight(1f)) { TitleCapsule(state) }
        ChromePanel {
            Row(Modifier.padding(1.dp)) {
                ToolButton(Icons.AutoMirrored.Rounded.Undo, "Undo", vm::undo, enabled = state.canUndo)
                ToolButton(Icons.AutoMirrored.Rounded.Redo, "Redo", vm::redo, enabled = state.canRedo)
            }
        }
        var menu by remember { mutableStateOf(false) }
        Box {
            GlassCircleButton(Icons.Rounded.MoreHoriz, "More", { menu = true })
            MorphPopup(menu, onDismiss = { menu = false }, alignment = Alignment.TopEnd, collapsed = 46.dp) {
                val close: (() -> Unit) -> Unit = { action ->
                    menu = false
                    action()
                }
                if (!lite) {
                    GlassMenuItem("Add reference image", Icons.Rounded.AddPhotoAlternate, { close(onAddReference) })
                    GlassMenuItem(
                        "Move, scale or rotate layer",
                        Icons.Rounded.OpenWith,
                        { close { vm.beginTransform() } },
                    )
                }
                GlassMenuItem("Paste image", Icons.Rounded.ContentPaste, { close(onPaste) })
                GlassMenuItem("Floating reference…", Icons.Rounded.PictureInPictureAlt, { close(onFloating) })
                GlassMenuItem("Save", Icons.Rounded.Save, { close(vm::saveNow) })
                GlassMenuItem("Export…", Icons.Rounded.FileDownload, { close(onExport) })
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TfColors.Hairline)
                GlassMenuItem("Fit canvas to screen", Icons.Rounded.ZoomOutMap, { close(onFit) })
                GlassMenuItem(
                    "Finger drawing",
                    Icons.Rounded.TouchApp,
                    vm::toggleFingerDrawing,
                    checked = state.fingerDrawing,
                )
                GlassMenuItem("Lite interface", Icons.Rounded.SpaceDashboard, vm::toggleUiMode, checked = lite)
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = TfColors.Hairline)
                GlassMenuItem("Settings", Icons.Rounded.Settings, { close(onSettings) })
            }
        }
    }
}

/** The drawing's name, with the active layer and whether the latest change is saved. */
@Composable
private fun TitleCapsule(
    state: EditorUiState,
    modifier: Modifier = Modifier,
) {
    val layer = state.layers.firstOrNull { it.id == state.activeLayerId }?.name
    ChromePanel(modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                state.name,
                style = MaterialTheme.typography.titleSmall,
                color = TfColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(layer, state.saveStatus.label).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = TfColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Recent colours in a glass palette, plus the full colour picker. */
@Composable
private fun ColorPalette(
    colors: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
    onMore: () -> Unit,
) {
    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.take(PALETTE_SIZE).chunked(PALETTE_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { c ->
                    ColorDot(
                        color = Color(c),
                        size = 36.dp,
                        selected = c == current,
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .liquidClickable { onPick(c) }
                                .semantics { contentDescription = "Use colour ${colorToHex(c)}" },
                    )
                }
            }
        }
        GlassMenuItem("More colours…", Icons.Rounded.Palette, onMore)
    }
}

/** Live layer thumbnails, top layer first; tap to switch, the button opens the full Layers panel. */
@Composable
private fun LayerStrip(
    state: EditorUiState,
    gripModifier: Modifier,
    onSelect: (String) -> Unit,
    onOpenPanel: () -> Unit,
) {
    // The whole strip is the grip: a drag moves it, a tap still selects a layer.
    ChromePanel(gripModifier, shape = RoundedCornerShape(24.dp)) {
        Column(
            Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.layers.asReversed().take(STRIP_LAYERS).forEach { l ->
                val active = l.id == state.activeLayerId
                val thumbShape = RoundedCornerShape(10.dp)
                Box(
                    Modifier
                        .size(width = 38.dp, height = 48.dp)
                        .clip(thumbShape)
                        .background(TfColors.Paper)
                        .border(
                            if (active) 2.dp else 0.5.dp,
                            if (active) TfColors.Accent else TfColors.Hairline,
                            thumbShape,
                        )
                        .liquidClickable { onSelect(l.id) }
                        .semantics { contentDescription = l.name + if (active) ", selected" else "" },
                ) {
                    state.thumbnails[l.id]?.let {
                        Image(
                            it,
                            null,
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
            if (state.layers.size > STRIP_LAYERS) {
                Text(
                    "+${state.layers.size - STRIP_LAYERS}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TfColors.TextMuted,
                )
            }
            ToolButton(Icons.Rounded.Layers, "Layers", onOpenPanel, size = 40.dp)
        }
    }
}

private const val STRIP_LAYERS = 5
private const val PALETTE_SIZE = 10
private const val PALETTE_COLUMNS = 5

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
        AnimatedVisibility(showPanel && fill, enter = Liquid.enter, exit = Liquid.exit) {
            FillPanel(state.fill, vm::setFillOptions)
        }
        AnimatedVisibility(showPanel && !fill, enter = Liquid.enter, exit = Liquid.exit) {
            BrushPanel(
                size = state.brush.size,
                opacity = state.brush.opacity,
                flow = state.brush.flow,
                stabilizer = state.brush.stabilizer,
                curve = state.brush.pressureCurve,
                onSize = vm::setBrushSize,
                onOpacity = vm::setBrushOpacity,
                onFlow = vm::setBrushFlow,
                onStabilizer = vm::setStabilizer,
                onCurve = vm::setPressureCurve,
                brushes = BrushListState(state.preset, state.brushPreviews),
                onPickBrush = { vm.selectPreset(it) },
                onOpenBrushes = vm::loadBrushPreviews,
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

/** The tool rail and the live layer strip; either can be dragged to any edge and height. */
@Composable
private fun EditorSidePanels(
    state: EditorUiState,
    vm: EditorViewModel,
    chrome: Boolean,
    lite: Boolean,
) {
    SidePanels(
        railVisible = chrome,
        stripVisible = chrome && !state.showLayers,
        rail = Dock(state.settings.railSide, state.settings.railOffset),
        strip = Dock(state.settings.stripEdge, state.settings.stripOffset),
        onRailMoved = { vm.moveRail(it.side, it.offset) },
        onStripMoved = { vm.moveStrip(it.side, it.offset) },
        railContent = { grip ->
            ToolRail(
                kind = state.railKind,
                lastDrawingKind = state.lastBrush,
                tool = state.tool,
                lite = lite,
                gripModifier = grip,
                // Lite's single brush button goes back to the last drawing brush, whichever it was.
                onKind = { if (lite && it != BrushKind.ERASER) vm.selectLastBrush() else vm.setBrushKind(it) },
                onEyedropper = { vm.setTool(if (state.tool == Tool.EYEDROPPER) Tool.DRAW else Tool.EYEDROPPER) },
                onFill = { vm.setTool(if (state.tool == Tool.FILL) Tool.DRAW else Tool.FILL) },
            )
        },
        stripContent = { grip ->
            LayerStrip(state, grip, onSelect = vm::selectLayer, onOpenPanel = vm::toggleLayersPanel)
        },
    )
}

/** The full layers panel, docked top-right and clear of the tool rail. */
@Composable
private fun BoxScope.LayersPanelHost(
    visible: Boolean,
    state: EditorUiState,
    vm: EditorViewModel,
    onAddReference: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = Liquid.enter,
        exit = Liquid.exit,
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
            onAddReference = onAddReference,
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
        // Springs up into place, like a glass sheet.
        enter = fadeIn() + slideInVertically(BarSpring) { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 3 },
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
            // Done: the accent gradient capsule, the one bright thing in the bar.
            Row(
                Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Brush.horizontalGradient(listOf(TfColors.Accent, TfColors.AccentEnd)))
                    .liquidClickable(onClick = onDone)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Check, null, tint = TfColors.OnAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Done", style = MaterialTheme.typography.labelLarge, color = TfColors.OnAccent)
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
    AnimatedVisibility(visible = visible, enter = Liquid.enter, exit = Liquid.exit, modifier = modifier) { content() }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/** Used by previews and the colour dot. */
fun colorToHex(c: Int) = String.format(Locale.ROOT, "#%06X", 0xFFFFFF and c)

/** The floating reference window swells open from where you tapped and shrinks away when closed. */
@Composable
private fun FloatingWindow(
    state: EditorUiState,
    vm: EditorViewModel,
) {
    var last by remember { mutableStateOf(state.floating) }
    if (state.floating != null) last = state.floating
    AnimatedVisibility(state.floating != null, enter = Liquid.enter, exit = Liquid.exit) {
        last?.let { img -> FloatingReference(img, onSample = vm::sampleFloating, onClose = vm::closeFloating) }
    }
}
