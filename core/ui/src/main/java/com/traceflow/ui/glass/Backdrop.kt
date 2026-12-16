package com.traceflow.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/**
 * What sits behind a piece of glass. The source content is recorded once into a GPU layer and drawn
 * normally; glass panels then draw the same layer again, offset to their own position, through the
 * lens shader. The layer is a render node, so when the source redraws (a new stroke, a scroll) the
 * glass updates without re-recording anything.
 *
 * Glass must never sit inside its own backdrop source: that would make the layer draw itself.
 */
@Stable
class Backdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    /** Top-left of the source in root coordinates. */
    internal var origin by mutableStateOf(Offset.Zero)
    internal var ready by mutableStateOf(false)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** Records this content as [backdrop] for glass drawn above it. */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier =
    this
        .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
            backdrop.ready = true
        }

/** The backdrop glass in this part of the tree should bend; null draws plain frosted glass. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }
