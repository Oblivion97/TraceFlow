package com.traceflow.ui.glass

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Motion for the whole app, tuned to feel like water: springs with low damping, so things overshoot a
 * little, wobble and settle, instead of easing in a straight line. Use these instead of tweens.
 */
object Liquid {
    /** Lively and wobbly: lenses, presses, popping into place. */
    const val JELLY_DAMPING = 0.5f
    const val JELLY_STIFFNESS = 340f

    /** Softer, for big things (sheets, panels, screens): a gentle overshoot, settles quickly. */
    const val FLOW_DAMPING = 0.72f
    const val FLOW_STIFFNESS = 260f

    fun <T> jelly(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(JELLY_DAMPING, JELLY_STIFFNESS, visibilityThreshold)

    fun <T> flow(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(FLOW_DAMPING, FLOW_STIFFNESS, visibilityThreshold)

    /** Appear like a drop: swell from slightly smaller with a wobble, fading in quickly. */
    val enter: EnterTransition = fadeIn(tween(FADE_IN_MS)) + scaleIn(jelly(), initialScale = 0.86f)

    /** Leave by shrinking a little and fading. */
    val exit: ExitTransition = fadeOut(tween(FADE_OUT_MS)) + scaleOut(tween(FADE_OUT_MS), targetScale = 0.94f)

    /** Pressed glass swells slightly, like Apple's glass controls under a finger. */
    const val PRESS_SCALE = 1.08f

    private const val FADE_IN_MS = 160
    private const val FADE_OUT_MS = 130
}

/** Swells while pressed and springs back with a wobble on release. */
fun Modifier.liquidPress(source: InteractionSource): Modifier =
    composed {
        val pressed by source.collectIsPressedAsState()
        val scale by animateFloatAsState(
            if (pressed) Liquid.PRESS_SCALE else 1f,
            if (pressed) Liquid.flow() else spring(dampingRatio = 0.38f, stiffness = 420f),
            label = "liquidPress",
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }

/**
 * Apple-style tap target: no ripple; it swells under the finger and springs back with a wobble.
 * Use it for cards, rows, tiles and chips.
 */
fun Modifier.liquidClickable(
    enabled: Boolean = true,
    role: androidx.compose.ui.semantics.Role? = null,
    onClick: () -> Unit,
): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        this
            .liquidPress(source)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
    }

/**
 * Makes a whole row one switch: TalkBack reads its label and "on"/"off", and the row swells like glass
 * when pressed. Put a display-only [LiquidSwitch] (null onCheckedChange) inside.
 */
fun Modifier.liquidToggleable(
    value: Boolean,
    enabled: Boolean = true,
    onValueChange: (Boolean) -> Unit,
): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        this
            .liquidPress(source)
            .toggleable(value, source, null, enabled, androidx.compose.ui.semantics.Role.Switch, onValueChange)
    }
