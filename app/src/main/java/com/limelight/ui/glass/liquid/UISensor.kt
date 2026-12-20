// After Kyant0/AndroidLiquidGlass, catalog utils/UISensor (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes, needed on a landscape tablet:
// - the angle is turned by the display rotation (the catalog assumes a portrait phone);
// - lying flat (little gravity in the screen plane) the light eases back to the default 45°,
//   instead of spinning on sensor noise;
// - smoothing takes the short way round ±180°;
// - the state changes only when the angle moves by half a degree, so glass is not redrawn
//   for sensor noise while the tablet is still.
package com.limelight.ui.glass.liquid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Where the light on the glass rims comes from, in degrees, following the tablet's tilt. */
@Stable
interface UISensor {
    val gravityAngle: Float
}

@Composable
fun rememberUISensor(): UISensor {
    val context = LocalContext.current
    val view = LocalView.current
    val sensor = remember { UISensorImpl(context, view) }
    DisposableEffect(Unit) {
        sensor.start()
        onDispose { sensor.stop() }
    }
    return sensor
}

private const val DefaultAngle = 45f

private class UISensorImpl(context: Context, private val view: View) : UISensor {

    override var gravityAngle: Float by mutableFloatStateOf(DefaultAngle)
        private set

    private var smoothed = DefaultAngle

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
            // Device axes to screen axes for the current rotation.
            val dx = event.values[0]
            val dy = event.values[1]
            val (x, y) = when (view.display?.rotation ?: Surface.ROTATION_0) {
                Surface.ROTATION_90 -> -dy to dx
                Surface.ROTATION_180 -> -dx to -dy
                Surface.ROTATION_270 -> dy to -dx
                else -> dx to dy
            }
            val inPlane = sqrt(x * x + y * y)
            // 0 when lying flat, 1 once tilted by about 25° or more.
            val weight = ((inPlane - 1f) / 3f).coerceIn(0f, 1f)
            val tilt = atan2(y, x) * (180f / PI).toFloat()
            val target = DefaultAngle + shortest(DefaultAngle, tilt) * weight

            val alpha = 0.5f
            smoothed += shortest(smoothed, target) * alpha
            if (abs(shortest(gravityAngle, smoothed)) >= 0.5f) gravityAngle = smoothed
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** The signed difference to [to] from [from], taking the short way round. */
    private fun shortest(from: Float, to: Float): Float {
        var d = (to - from) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    fun start() {
        if (accelerometer != null) sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        sensorManager.unregisterListener(listener)
    }
}
