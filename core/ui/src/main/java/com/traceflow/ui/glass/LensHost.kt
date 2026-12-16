package com.traceflow.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.traceflow.core.domain.LensMath
import com.traceflow.ui.theme.TfColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the liquid lens in a [LensHost] should sit. */
@Stable
class LensScope internal constructor() {
    internal var host: LayoutCoordinates? by mutableStateOf(null)
    internal var target: Rect? by mutableStateOf(null)
}

/**
 * Hosts a liquid lens: a glass bubble that springs to whichever child is marked [lensTarget] and
 * selected, stretching along the way it travels, like Apple's selection in a glass toolbar.
 */
@Composable
fun LensHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(LensScope) -> Unit,
) {
    val scope = remember { LensScope() }
    val pos = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val stretch = remember { Animatable(1f) }
    val shown = remember { mutableStateOf(false) }
    // A soft highlight; a full-strength rim colour makes the lens read as a grey ball in dark mode.
    val rim = TfColors.GlassRimSoft
    val fill = TfColors.LensFill
    var vertical by remember { mutableStateOf(true) }
    LaunchedEffect(scope.target) {
        val t = scope.target ?: return@LaunchedEffect
        if (!shown.value) {
            pos.snapTo(t.topLeft)
            shown.value = true
            return@LaunchedEffect
        }
        val d = t.topLeft - pos.value
        vertical = abs(d.y) >= abs(d.x)
        launch { pos.animateTo(t.topLeft, spring(dampingRatio = 0.68f, stiffness = Liquid.JELLY_STIFFNESS)) }
        launch {
            stretch.snapTo(LensMath.STRETCH_ON_TAP)
            // A looser spring than the move, so the drop jiggles as it lands.
            stretch.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Liquid.JELLY_STIFFNESS))
        }
    }
    Box(modifier.onGloballyPositioned { scope.host = it }) {
        val t = scope.target
        if (t != null && shown.value) {
            val d = LocalDensity.current
            Box(
                Modifier
                    .offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                    .size(with(d) { t.width.toDp() }, with(d) { t.height.toDp() })
                    .graphicsLayer {
                        val s = stretch.value
                        // Longer along the direction of travel, a little thinner across it.
                        scaleY = if (vertical) s else 2f - s
                        scaleX = if (vertical) 2f - s else s
                    }.clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(rim, fill),
                            center = Offset(t.width * 0.35f, t.height * 0.25f),
                            radius = maxOf(t.width, t.height),
                        ),
                    ),
            )
        }
        content(scope)
    }
}

/** Marks this control as a place the lens can go; when [selected], the lens springs here. */
fun Modifier.lensTarget(
    scope: LensScope,
    selected: Boolean,
): Modifier =
    composed {
        var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        LaunchedEffect(selected, coords, scope.host) {
            val c = coords ?: return@LaunchedEffect
            val h = scope.host ?: return@LaunchedEffect
            if (selected && c.isAttached && h.isAttached) scope.target = h.localBoundingBoxOf(c, clipBounds = false)
        }
        onGloballyPositioned { coords = it }
    }
