// After Kyant0/AndroidLiquidGlass, catalog utils/UISensor (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes, needed on a landscape tablet:
// - the angle is turned by the display rotation (the catalog assumes a portrait phone);
// - lying flat (little gravity in the screen plane) the light eases back to the default 45°,
//   instead of spinning on sensor noise;
// - smoothing takes the short way round ±180°;
// - the light stands still on sensor noise while the tablet is still ([SteadyAngle]), so glass is
//   not redrawn; a new screen begins with the light of the last one, or all of its glass is drawn again
//   and again while it comes in. Half a degree alone was not enough: lying at a low angle a tablet's ordinary noise
//   (0.03 m/s²) drew two or three frames a second (bench on the emulator, 2026-12-24);
// - it stands still as well while something is on its way ([GlassMoves]), and in a screen that nobody sees yet it goes to the next place
//   only once the tablet is still: all glass of a screen drawn again takes several frames;
// - the rotation is asked for when it changes: some tablets ask their system server each time (TB390FU, 0.7 ms for each reading).
package com.limelight.ui.glass.liquid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.limelight.ui.glass.calmSpring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Where the light on the glass rims comes from, in degrees, following the tablet's tilt. */
@Stable
interface UISensor {
    val gravityAngle: Float
}

/** Something that glass is on or behind is on its way, for some more milliseconds. Main thread only. */
internal object GlassMoves {
    private var until = 0L
    private var leases = 0
    val now: Boolean get() = leases > 0 || SystemClock.uptimeMillis() < until
    fun step() { until = SystemClock.uptimeMillis() + 60 }
    /**
     * Marks an animation as active before it waits for [steadyFrames] until it settles, so idle
     * pre-warming and tilt light updates cannot cut in mid-transition. Idempotent release callback.
     */
    fun hold(): () -> Unit {
        leases++
        var held = true
        return {
            if (held) {
                held = false
                if (leases > 0) leases--
                until = maxOf(until, SystemClock.uptimeMillis() + 60)
            }
        }
    }
    /** For how long nothing has been on its way. */
    val rest: Long get() = if (leases > 0) 0L else SystemClock.uptimeMillis() - until
}

/** @param waits it is for a screen that is made and not seen yet */
@Composable
fun rememberUISensor(waits: () -> Boolean = { false }): UISensor {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sensor = remember { UISensorImpl(context, view, scope, waits) }
    DisposableEffect(Unit) {
        sensor.start()
        onDispose { sensor.stop() }
    }
    return sensor
}

/**
 * Grabs one accelerometer sample during [com.limelight.ArtemisApplication.onCreate] and unregisters immediately,
 * so the very first frame of a cold start already knows the device's physical tilt instead of drawing at 45° and
 * jumping once the sensor wakes up.
 */
object UISensorPrime {
    @Volatile internal var primed = false
        private set
    @Volatile internal var dx = 0f
        private set
    @Volatile internal var dy = 0f
        private set

    @JvmStatic
    fun start(context: Context) {
        if (primed) return
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
                dx = event.values[0]
                dy = event.values[1]
                primed = true
                sm.unregisterListener(this)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_FASTEST)
    }
}

private const val DefaultAngle = 45f

private fun angleFor(dx: Float, dy: Float, rotation: Int): Float {
    val (x, y) = when (rotation) {
        Surface.ROTATION_90 -> -dy to dx
        Surface.ROTATION_180 -> -dx to -dy
        Surface.ROTATION_270 -> dy to -dx
        else -> dx to dy
    }
    val inPlane = sqrt(x * x + y * y)
    // 0 when lying flat, 1 once tilted by about 25° or more.
    val weight = ((inPlane - 1f) / 3f).coerceIn(0f, 1f)
    val tilt = atan2(y, x) * (180f / PI).toFloat()
    return DefaultAngle + shortest(DefaultAngle, tilt) * weight
}

/** The signed difference to [to] from [from] in degrees, taking the short way round. */
private fun shortest(from: Float, to: Float): Float {
    var d = (to - from) % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

/** Follows an angle while it really turns: from 3 degrees on, until it has stayed within 3 degrees for two seconds. */
internal class SteadyAngle(start: Float) {
    var value = start
        private set
    /** The readings with their noise evened out. */
    private var mean = start
    private var around = start
    private var since = 0L
    var still = true
        private set

    /** Takes the reading [angle] of the time [now] in nanoseconds. True when [value] changed. */
    fun follow(angle: Float, now: Long): Boolean {
        mean += shortest(mean, angle) * 0.1f
        if (still) {
            if (abs(shortest(value, mean)) < 3f) return false
            still = false
            around = angle
            since = now
        } else if (abs(shortest(around, angle)) >= 3f) {
            around = angle
            since = now
        } else if (now - since > 2_000_000_000L) {
            still = true
            value = mean
            return true
        }
        if (abs(shortest(value, angle)) < 0.5f) return false
        value = angle
        return true
    }
}

private class UISensorImpl(
    context: Context,
    private val view: View,
    private val scope: CoroutineScope,
    private val waits: () -> Boolean,
) : UISensor {

    private val displays = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private fun currentRotation(): Int =
        view.display?.rotation ?: displays?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0

    private val initial: Float = when {
        hasLast -> last
        UISensorPrime.primed -> angleFor(UISensorPrime.dx, UISensorPrime.dy, currentRotation()).also {
            last = it
            hasLast = true
        }
        else -> DefaultAngle
    }

    override var gravityAngle: Float by mutableFloatStateOf(initial)
        private set

    private var smoothed = initial
    private var gotFirst = hasLast
    private val steady = SteadyAngle(initial)
    private var easeJob: Job? = null
    private var easeGoal = Float.NaN

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var rotation = -1
    private val turns = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) { rotation = -1 }
        override fun onDisplayRemoved(id: Int) { rotation = -1 }
        override fun onDisplayChanged(id: Int) { rotation = -1 }
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
            if (rotation < 0) rotation = currentRotation()
            val target = angleFor(event.values[0], event.values[1], rotation)

            if (!gotFirst) {
                gotFirst = true
                smoothed = target
            } else {
                smoothed += shortest(smoothed, target) * 0.5f
            }
            steady.follow(smoothed, event.timestamp)
            if (GlassMoves.now) {
                easeJob?.cancel()
                easeJob = null
                return
            }
            if (waits() && !steady.still) return
            val next = steady.value
            last = next
            hasLast = true
            if (waits()) {
                easeJob?.cancel()
                easeJob = null
                gravityAngle = next
                return
            }
            if (easeJob?.isActive == true && !easeGoal.isNaN() && abs(shortest(easeGoal, next)) < 2f) return
            val diff = shortest(gravityAngle, next)
            if (abs(diff) < 0.5f) return
            if (abs(diff) >= 4f) {
                easeTo(next)
            } else {
                easeJob?.cancel()
                easeJob = null
                easeGoal = Float.NaN
                gravityAngle = next
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** Smoothly glides [gravityAngle] across a large jump (e.g. after [GlassMoves] held it or a late first reading). */
    private fun easeTo(goal: Float) {
        if (easeJob?.isActive == true && !easeGoal.isNaN() && abs(shortest(easeGoal, goal)) < 2f) return
        easeJob?.cancel()
        easeGoal = goal
        val from = gravityAngle
        val delta = shortest(from, goal)
        easeJob = scope.launch {
            try {
                val anim = Animatable(0f)
                anim.animateTo(1f, calmSpring(0.38f)) {
                    if (GlassMoves.now) throw CancellationException()
                    val candidate = from + delta * value
                    if (abs(shortest(gravityAngle, candidate)) >= 0.5f) gravityAngle = candidate
                }
                if (!GlassMoves.now) gravityAngle = goal
            } finally {
                if (easeGoal == goal) easeGoal = Float.NaN
            }
        }
    }

    fun start() {
        displays?.registerDisplayListener(turns, Handler(Looper.getMainLooper()))
        if (accelerometer != null) sensorManager?.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        easeJob?.cancel()
        easeJob = null
        sensorManager?.unregisterListener(listener)
        displays?.unregisterDisplayListener(turns)
    }

    private companion object {
        /** The last angle of any screen. */
        var last = DefaultAngle
        var hasLast = false
    }
}
