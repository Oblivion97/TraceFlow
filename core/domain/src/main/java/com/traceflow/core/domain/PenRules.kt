package com.traceflow.core.domain

import com.traceflow.core.domain.model.PalmRejection
import com.traceflow.core.domain.model.SideButtonAction

/** What a pen touch should do. */
enum class PenIntent { DRAW, ERASE, SAMPLE, UNDO }

/** S Pen behaviour (P2-05), kept pure so every combination is unit-tested. */
object PenRules {
    /** After the pen leaves the screen, Strict palm rejection keeps ignoring fingers this long. */
    const val STRICT_WINDOW_MS = 600L

    /**
     * The pen's eraser end always erases. With the side button held, the user's chosen action wins;
     * otherwise the pen draws with the selected brush.
     */
    fun intentFor(
        eraserTip: Boolean,
        sideButtonHeld: Boolean,
        action: SideButtonAction,
    ): PenIntent =
        when {
            eraserTip -> PenIntent.ERASE
            !sideButtonHeld -> PenIntent.DRAW
            action == SideButtonAction.ERASER -> PenIntent.ERASE
            action == SideButtonAction.EYEDROPPER -> PenIntent.SAMPLE
            else -> PenIntent.UNDO
        }

    /**
     * Whether a finger touch is treated as a resting palm and ignored.
     * @param penDrawing a pen stroke is in progress
     * @param msSincePenNear time since the pen last hovered or touched; null if it never did
     */
    fun ignoreFinger(
        mode: PalmRejection,
        penDrawing: Boolean,
        msSincePenNear: Long?,
    ): Boolean =
        when (mode) {
            PalmRejection.OFF -> false
            PalmRejection.NORMAL -> penDrawing
            PalmRejection.STRICT -> penDrawing || (msSincePenNear != null && msSincePenNear < STRICT_WINDOW_MS)
        }
}
