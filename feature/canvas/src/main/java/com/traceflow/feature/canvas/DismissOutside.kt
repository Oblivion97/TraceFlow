package com.traceflow.feature.canvas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag

internal const val DISMISS_OUTSIDE_TAG = "dismissOutside"

/**
 * An invisible layer under an open inline panel: the first touch anywhere else closes the panel and
 * goes no further, so closing it never leaves a stray mark on the canvas or presses a button.
 * Anything composed after this stays usable.
 */
@Composable
internal fun DismissOutside(
    active: Boolean,
    onDismiss: () -> Unit,
) {
    if (!active) return
    val dismiss by rememberUpdatedState(onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .testTag(DISMISS_OUTSIDE_TAG)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    dismiss()
                }
            },
    )
}
