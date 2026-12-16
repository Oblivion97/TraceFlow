package com.traceflow.ui.glass

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * A dialog made of frosted glass. A dialog is its own window, so its glass can't bend the screen
 * behind it; instead the window blurs everything behind it (Android 12+), like an Apple sheet.
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false)) {
        BlurBehindWindow()
        // Glass here has no backdrop in this window: it frosts instead of bending.
        CompositionLocalProvider(LocalBackdrop provides null) {
            Box(Modifier.padding(20.dp)) {
                GlassPanel(modifier.widthIn(max = maxWidth), shape = RoundedCornerShape(32.dp), content = content)
            }
        }
    }
}

/** Blurs and gently dims whatever is behind the current dialog window. */
@Composable
fun BlurBehindWindow(radius: Dp = 28.dp) {
    val view = LocalView.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { radius.roundToPx() }
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setDimAmount(DIM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = px }
        }
    }
}

private const val DIM = 0.18f
