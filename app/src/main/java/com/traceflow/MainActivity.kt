package com.traceflow

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.feature.canvas.EditorScreen
import com.traceflow.feature.canvas.EditorViewModel
import com.traceflow.feature.gallery.GalleryScreen
import com.traceflow.feature.gallery.GalleryViewModel
import com.traceflow.feature.settings.SettingsScreen
import com.traceflow.ui.glass.Liquid
import com.traceflow.ui.glass.LiquidToastHost
import com.traceflow.ui.glass.LocalBackdrop
import com.traceflow.ui.glass.LocalLastTouch
import com.traceflow.ui.glass.LocalScreenBackdrop
import com.traceflow.ui.glass.ScreenBackdrop
import com.traceflow.ui.glass.rememberLastTouch
import com.traceflow.ui.glass.trackTouches
import com.traceflow.ui.theme.TraceFlowTheme
import com.traceflow.ui.theme.isDarkTheme

class MainActivity : ComponentActivity() {
    private val editorVm: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        val settingsStore = SettingsStore.get(this)
        setContent {
            val settings by settingsStore.settings.collectAsState()
            val dark = isDarkTheme(settings.theme)
            // System-bar icons follow the app theme, not the system one.
            LaunchedEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style =
                    if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            TraceFlowTheme(settings.theme) {
                TraceFlowApp(editorVm, settings, settingsStore::update)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onStop() {
        super.onStop()
        editorVm.saveNow()
    }

    /** "Share → TraceFlow" from Gallery opens the photo in Trace Mode. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (intent.type?.startsWith("image/") != true) return
        val uri: Uri? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        uri?.let(editorVm::traceFromUri)
    }
}

@Composable
fun TraceFlowApp(
    editorVm: EditorViewModel,
    settings: AppSettings,
    onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
    galleryVm: GalleryViewModel = viewModel(),
) {
    val state by editorVm.state.collectAsState()
    // Settings opens over either screen and returns to it.
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.open) {
        if (!state.open) galleryVm.refresh()
    }

    val lastTouch = rememberLastTouch()
    val screenBackdrop = remember { ScreenBackdrop() }
    val screen =
        when {
            showSettings -> Screen.SETTINGS
            state.open -> Screen.EDITOR
            else -> Screen.GALLERY
        }
    CompositionLocalProvider(LocalLastTouch provides lastTouch, LocalScreenBackdrop provides screenBackdrop) {
        BoxWithConstraints(Modifier.fillMaxSize().trackTouches(lastTouch)) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            // Each screen swells out of what you tapped (a drawing, Settings…) like water, the old one recedes.
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    val touch = lastTouch.value
                    val origin =
                        if (touch == null) {
                            TransformOrigin.Center
                        } else {
                            TransformOrigin((touch.x / w).coerceIn(0f, 1f), (touch.y / h).coerceIn(0f, 1f))
                        }
                    val grow = scaleIn(Liquid.flow(), initialScale = 0.82f, transformOrigin = origin)
                    val enter = fadeIn(tween(180)) + grow
                    val exit = fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 0.96f)
                    enter togetherWith exit
                },
                label = "screens",
                modifier = Modifier.fillMaxSize(),
            ) { target ->
                when (target) {
                    Screen.SETTINGS -> SettingsScreen(settings, onSettingsChange, onBack = { showSettings = false })
                    Screen.EDITOR -> EditorScreen(editorVm, onSettings = { showSettings = true })
                    Screen.GALLERY ->
                        GalleryScreen(
                            vm = galleryVm,
                            onOpen = editorVm::open,
                            onNewCanvas = { cw, ch -> editorVm.newCanvas(cw, ch) },
                            onTrace = editorVm::traceFromUri,
                            onSettings = { showSettings = true },
                            defaultCanvas = settings.defaultCanvasWidth to settings.defaultCanvasHeight,
                        )
                }
            }
            // Messages ("Saved", "Exported…") drop in as glass capsules at the top.
            // They bend the screen behind them, whichever screen is showing.
            CompositionLocalProvider(LocalBackdrop provides screenBackdrop.current) {
                LiquidToastHost(
                    editorVm.messages,
                    Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 8.dp),
                )
            }
        }
    }
}

private enum class Screen { GALLERY, EDITOR, SETTINGS }
