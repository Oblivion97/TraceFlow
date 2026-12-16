package com.traceflow.feature.canvas

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.traceflow.core.domain.QuickTools

/**
 * The two ways to open quick tools on the canvas: the S Pen side button pressed while hovering, and a
 * one-finger long-press that hasn't moved (the drawing view cancels it when the finger moves, a second
 * finger lands or the touch ends).
 */
internal class QuickToolsGestures(
    private val view: View,
    private val onOpen: (Float, Float) -> Unit,
) {
    var enabled = true

    /** Runs when a long-press fires, so the rest of that touch doesn't pan. */
    var onLongPressFired: () -> Unit = {}

    /** True while the pen is near (hovering or just lifted): a still finger then is a resting palm. */
    var penNear: () -> Boolean = { false }

    private var buttonDown = false
    private var pressedInAir = false
    private var touchedSincePress = false
    private var armed = false
    private var x = 0f
    private var y = 0f
    private val longPress =
        Runnable {
            if (armed && !penNear()) {
                onLongPressFired()
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onOpen(x, y)
            }
            armed = false
        }

    fun fingerDown(
        fx: Float,
        fy: Float,
    ) {
        if (!enabled || penNear()) return
        x = fx
        y = fy
        armed = true
        view.postDelayed(longPress, QuickTools.LONG_PRESS_MS)
    }

    fun cancelLongPress() {
        armed = false
        view.removeCallbacks(longPress)
    }

    /** The pen left hover range: a press made before leaving no longer counts as a click in the air. */
    fun penLeft() {
        pressedInAir = false
    }

    /** The pen touched the screen; a button held now is for erasing, not a click. */
    fun penTouched(buttonHeld: Boolean) {
        touchedSincePress = true
        buttonDown = buttonHeld
        if (!buttonHeld) pressedInAir = false
    }

    /**
     * Feed hover and button events. Quick tools open on a side-button click in the air: pressed while
     * hovering, released while still hovering, with no touch in between. So press-and-touch erasing, or a
     * button still held from an erase stroke, never opens them.
     */
    fun hover(
        e: MotionEvent,
        hovering: Boolean,
    ) {
        val now = (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        if (now && !buttonDown) {
            pressedInAir = hovering
            touchedSincePress = false
        } else if (!now && buttonDown) {
            if (QuickTools.opensOnHoverClick(enabled, hovering, pressedInAir, touchedSincePress)) {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onOpen(e.x, e.y)
            }
            pressedInAir = false
        }
        buttonDown = now
    }
}
