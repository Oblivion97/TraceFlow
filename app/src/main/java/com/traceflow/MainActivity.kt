package com.traceflow

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.traceflow.core.data.SettingsStore
import com.traceflow.core.domain.model.AppSettings
import com.traceflow.feature.canvas.EditorScreen
import com.traceflow.feature.canvas.EditorViewModel
import com.traceflow.feature.gallery.GalleryScreen
import com.traceflow.feature.gallery.GalleryViewModel
import com.traceflow.feature.settings.SettingsScreen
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
    val context = LocalContext.current
    // Settings opens over either screen and returns to it.
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(editorVm) {
        editorVm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    LaunchedEffect(state.open) {
        if (!state.open) galleryVm.refresh()
    }

    when {
        showSettings -> SettingsScreen(settings, onSettingsChange, onBack = { showSettings = false })
        state.open -> EditorScreen(editorVm, onSettings = { showSettings = true })
        else ->
            GalleryScreen(
                vm = galleryVm,
                onOpen = editorVm::open,
                onNewCanvas = { w, h -> editorVm.newCanvas(w, h) },
                onTrace = editorVm::traceFromUri,
                onSettings = { showSettings = true },
                defaultCanvas = settings.defaultCanvasWidth to settings.defaultCanvasHeight,
            )
    }
}
