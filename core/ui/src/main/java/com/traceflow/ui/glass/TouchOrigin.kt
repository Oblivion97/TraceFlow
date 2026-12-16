package com.traceflow.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen

/**
 * Where the finger last touched down, on screen. Dialogs and sheets grow out of this point and shrink
 * back into it, so everything appears from what you pressed.
 */
val LocalLastTouch = staticCompositionLocalOf<MutableState<Offset?>> { mutableStateOf(null) }

@Composable
fun rememberLastTouch(): MutableState<Offset?> = remember { mutableStateOf(null) }

/** Records every touch-down in this area (on screen) without consuming it. */
fun Modifier.trackTouches(last: MutableState<Offset?>): Modifier {
    var origin = Offset.Zero
    return this
        .onGloballyPositioned { origin = it.positionOnScreen() }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val down = e.changes.firstOrNull { it.pressed && !it.previousPressed }
                    if (down != null) last.value = origin + down.position
                }
            }
        }
}
