package com.traceflow.feature.canvas

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.PipFrame
import com.traceflow.core.domain.PipMath
import com.traceflow.core.domain.PipViewport
import com.traceflow.ui.components.ChromePanel
import com.traceflow.ui.theme.TfColors
import kotlin.math.roundToInt

/**
 * A movable, resizable picture-in-picture reference viewer (P2-07), separate from reference layers.
 * Drag the header to move, the corner to resize; pinch to zoom and drag to pan inside; tap the image
 * to pick its colour for the brush.
 */
@Composable
fun FloatingReference(
    image: ImageBitmap,
    onSample: (x: Int, y: Int) -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val minW = with(density) { 180.dp.toPx() }
    val minH = with(density) { 150.dp.toPx() }
    var pos by remember { mutableStateOf(with(density) { Offset(110.dp.toPx(), 90.dp.toPx()) }) }
    var w by remember { mutableFloatStateOf(with(density) { 340.dp.toPx() }) }
    var h by remember { mutableFloatStateOf(with(density) { 280.dp.toPx() }) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val sample by rememberUpdatedState(onSample)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxX = constraints.maxWidth.toFloat()
        val maxY = constraints.maxHeight.toFloat()

        fun apply(f: PipFrame) {
            pos = Offset(f.x, f.y)
            w = f.width
            h = f.height
        }
        // The screen can shrink under the window (rotation, split screen): keep it reachable.
        LaunchedEffect(maxX, maxY) {
            apply(PipMath.keepOnScreen(PipFrame(pos.x, pos.y, w, h), maxX, maxY, minW, minH))
        }
        ChromePanel(
            shape = RoundedCornerShape(20.dp),
            modifier =
                Modifier
                    .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                    .size(with(density) { w.toDp() }, with(density) { h.toDp() }),
        ) {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .pointerInput(maxX, maxY) {
                            detectDragGestures { change, amount ->
                                change.consume()
                                pos =
                                    Offset(
                                        (pos.x + amount.x).coerceIn(0f, (maxX - w).coerceAtLeast(0f)),
                                        (pos.y + amount.y).coerceIn(0f, (maxY - h).coerceAtLeast(0f)),
                                    )
                            }
                        }.semantics { contentDescription = "Drag to move the reference window" }
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.DragIndicator, null, tint = TfColors.TextMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Reference · tap to pick colour",
                        style = MaterialTheme.typography.labelMedium,
                        color = TfColors.TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            "Close reference window",
                            tint = TfColors.Text,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TfColors.Paper),
                ) {
                    val vw = constraints.maxWidth.toFloat()
                    val vh = constraints.maxHeight.toFloat()
                    Image(
                        image,
                        contentDescription = "Floating reference image",
                        contentScale = ContentScale.Fit,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .pointerInput(vw, vh) {
                                    detectTransformGestures { _, panBy, zoomBy, _ ->
                                        zoom = (zoom * zoomBy).coerceIn(PipMath.MIN_ZOOM, PipMath.MAX_ZOOM)
                                        pan =
                                            Offset(
                                                PipMath.clampPan(pan.x + panBy.x, vw, zoom),
                                                PipMath.clampPan(pan.y + panBy.y, vh, zoom),
                                            )
                                    }
                                }.pointerInput(vw, vh) {
                                    detectTapGestures { tap ->
                                        val viewport = PipViewport(vw, vh, zoom, pan.x, pan.y)
                                        PipMath
                                            .imagePixel(tap.x, tap.y, viewport, image.width, image.height)
                                            ?.let { (x, y) -> sample(x, y) }
                                    }
                                }.graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = pan.x
                                    translationY = pan.y
                                },
                    )
                    // Resize grip in the corner.
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(32.dp)
                            .pointerInput(maxX, maxY) {
                                detectDragGestures { change, amount ->
                                    change.consume()
                                    val f = PipFrame(pos.x, pos.y, w, h)
                                    apply(PipMath.resized(f, amount.x, amount.y, maxX, maxY, minW, minH))
                                }
                            }.semantics { contentDescription = "Drag to resize the reference window" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.OpenInFull, null, tint = TfColors.TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
