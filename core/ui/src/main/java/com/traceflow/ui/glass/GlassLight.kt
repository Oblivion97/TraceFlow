package com.traceflow.ui.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.traceflow.core.domain.GlassMath
import com.traceflow.core.domain.Pt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the light comes from, as a point on the screen (0..1 on both axes). Glass rims and glints
 * face it. It follows how the phone is tilted, like light catching real glass; without a rotation
 * sensor it drifts slowly on its own.
 */
val LocalGlassLight = staticCompositionLocalOf<State<Offset>> { mutableStateOf(Offset(0.3f, 0.2f)) }

@Composable
fun rememberGlassLight(): State<Offset> {
    val context = LocalContext.current
    val tilt = remember { mutableStateOf<Offset?>(null) }

    @Suppress("DEPRECATION")
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val rotation = FloatArray(9)
        val angles = FloatArray(3)
        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(rotation, e.values)
                    SensorManager.getOrientation(rotation, angles)
                    // angles[1] = pitch (tilt toward/away), angles[2] = roll (tilt sideways).
                    val target = GlassMath.lightFromTilt(pitch = angles[1], roll = angles[2])
                    val prev = tilt.value?.let { Pt(it.x, it.y) } ?: target
                    val next = GlassMath.smooth(prev, target)
                    // Unchanged (dead band) means no state write, so the glass doesn't redraw.
                    if (next != prev || tilt.value == null) tilt.value = Offset(next.x, next.y)
                }

                override fun onAccuracyChanged(
                    s: Sensor?,
                    accuracy: Int,
                ) = Unit
            }
        // Listen only while the app is on screen.
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME ->
                        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                    Lifecycle.Event.ON_PAUSE -> sm?.unregisterListener(listener)
                    else -> Unit
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            sm?.unregisterListener(listener)
        }
    }
    val hasSensor =
        remember(context) {
            (context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
                ?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
        }
    if (hasSensor) {
        // The phone's tilt drives the light; no animation needs to run.
        return remember { derivedStateOf { tilt.value ?: Offset(0.5f, 0.35f) } }
    }
    val t by rememberInfiniteTransition(label = "lightDrift").animateFloat(
        0f,
        (2 * PI).toFloat(),
        infiniteRepeatable(tween(DRIFT_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    return remember { derivedStateOf { Offset(0.5f + 0.35f * cos(t), 0.3f + 0.2f * sin(t)) } }
}

private const val DRIFT_MS = 14_000
