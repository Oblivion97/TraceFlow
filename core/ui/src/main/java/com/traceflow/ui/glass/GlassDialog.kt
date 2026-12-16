package com.traceflow.ui.glass

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.traceflow.core.domain.MorphMath
import com.traceflow.ui.theme.TfColors
import kotlinx.coroutines.launch

/**
 * Closes the current glass dialog the liquid way: it shrinks back into where it came from, then [then]
 * runs. Use it for a dialog's own buttons (Cancel, Done…), so they animate like tapping outside does.
 */
val LocalGlassDialogClose = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

/**
 * A dialog made of glass that grows out of the point you touched, like a drop, and shrinks back into it
 * when it closes. A dialog is its own window: the screen behind it is dimmed and blurred (Android 12+),
 * and the panel itself bends the screen's [LocalBackdrop] like any glass, lined up by screen position.
 * Without a backdrop (or where the device turns window blur off) it frosts instead.
 */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val touch = LocalLastTouch.current.value
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismissRequest)
    var closing by remember { mutableStateOf(false) }
    val close: (() -> Unit) -> Unit = { then ->
        if (!closing) {
            closing = true
            scope.launch {
                progress.animateTo(0f, spring(MorphMath.CLOSE_DAMPING, MorphMath.CLOSE_STIFFNESS))
                then()
            }
        }
    }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(MorphMath.OPEN_DAMPING, MorphMath.OPEN_STIFFNESS)) }
    val outer = LocalBackdrop.current

    Dialog({ close { dismiss() } }, DialogProperties(usePlatformDefaultWidth = false)) {
        // Fixed blur: changing window attributes every frame would make the window stutter.
        BlurBehindWindow()
        var panelPos by remember { mutableStateOf(Offset.Zero) }
        var panelSize by remember { mutableStateOf(IntSize.Zero) }
        var rootOnScreen by remember { mutableStateOf<Offset?>(null) }
        val inner = rememberDialogBackdrop(outer, rootOnScreen)
        CompositionLocalProvider(LocalBackdrop provides inner, LocalGlassDialogClose provides close) {
            Box(
                Modifier
                    .onGloballyPositioned { rootOnScreen = it.positionOnScreen() - it.positionInRoot() }
                    .padding(20.dp),
            ) {
                GlassPanel(
                    modifier
                        .widthIn(max = maxWidth)
                        .onGloballyPositioned {
                            panelPos = it.positionOnScreen()
                            panelSize = it.size
                        }.graphicsLayer {
                            val p = progress.value
                            val s = MorphMath.lerp(START_SCALE, 1f, p)
                            scaleX = s
                            scaleY = MorphMath.lerp(START_SCALE, 1f, MorphMath.heightProgress(p))
                            alpha = p.coerceIn(0f, 1f)
                            transformOrigin = originFor(touch, panelPos, panelSize)
                        },
                    shape = RoundedCornerShape(32.dp),
                    // Stronger than panel glass, so a dialog's text reads over a busy drawing.
                    tint = if (inner != null) TfColors.GlassMenuTint else null,
                ) {
                    // Controls inside frost over the dialog's glass instead of showing the screen through it.
                    CompositionLocalProvider(LocalBackdrop provides null) { content() }
                }
            }
        }
    }
}

/**
 * The screen's backdrop as seen from inside a dialog window: the same recorded layer, its origin moved
 * from the screen into the dialog's own coordinates ([rootOnScreen] is the dialog root on the screen).
 * Null, so the glass frosts, until both positions are known.
 */
@Composable
private fun rememberDialogBackdrop(
    outer: Backdrop?,
    rootOnScreen: Offset?,
): Backdrop? {
    val inner = remember(outer) { outer?.let { Backdrop(it.layer) } } ?: return null
    val root = rootOnScreen ?: return null
    val origin = requireNotNull(outer).screenOrigin - root
    val ready = outer.ready
    SideEffect {
        inner.origin = origin
        inner.ready = ready
    }
    return inner
}

/** The touch point as a transform origin of the panel (outside 0..1 when the touch was outside it). */
private fun originFor(
    touch: Offset?,
    pos: Offset,
    size: IntSize,
): TransformOrigin {
    if (touch == null || size.width == 0 || size.height == 0) return TransformOrigin.Center
    return TransformOrigin((touch.x - pos.x) / size.width, (touch.y - pos.y) / size.height)
}

private const val START_SCALE = 0.12f

/** Blurs and gently dims whatever is behind the current dialog window, fading with [amount]. */
@Composable
fun BlurBehindWindow(
    amount: Float = 1f,
    radius: Dp = 28.dp,
) {
    val view = LocalView.current
    val px = with(LocalDensity.current) { radius.roundToPx() }
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val a = amount.coerceIn(0f, 1f)
        window.setDimAmount(DIM * a)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = (px * a).toInt() }
        }
    }
}

private const val DIM = 0.18f
