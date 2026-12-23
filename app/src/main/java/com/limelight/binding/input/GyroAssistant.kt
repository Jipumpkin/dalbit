/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input

import android.app.Activity
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.preference.PreferenceManager

/**
 * Gyro aiming, ported from Moonlight V+'s ControllerGyroManager: the phone's own gyroscope
 * drives the right stick or the mouse while the activation condition holds (always, or
 * while L2 / R2 is pressed). Only the phone gyro is used, not a controller's.
 */
class GyroAssistant(private val activity: Activity, private val handler: ControllerHandler) {

    enum class Mode(val prefValue: String) {
        OFF("off"), RIGHT_STICK("stick"), MOUSE("mouse");

        companion object {
            fun from(value: String?) = entries.firstOrNull { it.prefValue == value } ?: OFF
        }
    }

    enum class Activation(val prefValue: String) {
        ALWAYS("always"), LEFT_TRIGGER("l2"), RIGHT_TRIGGER("r2");

        companion object {
            fun from(value: String?) = entries.firstOrNull { it.prefValue == value } ?: LEFT_TRIGGER
        }
    }

    companion object {
        const val PREF_MODE = "gyro_assist_mode"
        const val PREF_ACTIVATION = "gyro_assist_activation"
        /** Each pull of the trigger turns aiming on or off, instead of holding it on. */
        const val PREF_TOGGLE = "gyro_assist_toggle"
        /** Before 20.2.6.5: a float. Read once and moved to [PREF_SENSITIVITY_X10]. */
        const val PREF_SENSITIVITY_OLD = "gyro_assist_sensitivity"
        /** Sensitivity × 10 as an int, so the Settings slider can store it. */
        const val PREF_SENSITIVITY_X10 = "gyro_assist_sensitivity_x10"
        const val PREF_INVERT_X = "gyro_assist_invert_x"
        const val PREF_INVERT_Y = "gyro_assist_invert_y"
        const val PREF_HIGH_PERFORMANCE = "gyro_assist_high_performance"
        const val MIN_SENSITIVITY = 0.5f
        const val MAX_SENSITIVITY = 10f
        /** Gyro sampling period: 5 ms = 200 Hz. */
        const val GYRO_PERIOD_US = 5_000
        /** High-performance mode: the sensor's fastest rate (needs HIGH_SAMPLING_RATE_SENSORS). */
        const val GYRO_PERIOD_FASTEST_US = 0
        private const val RAD_TO_DEG = 57.2957795f
    }

    private val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
    private val sensorManager = activity.getSystemService(Context.SENSOR_SERVICE) as SensorManager?
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    var mode = Mode.from(prefs.getString(PREF_MODE, null)); private set
    var activation = Activation.from(prefs.getString(PREF_ACTIVATION, null)); private set
    var sensitivity = loadSensitivity(); private set
    var invertX = prefs.getBoolean(PREF_INVERT_X, false); private set
    var invertY = prefs.getBoolean(PREF_INVERT_Y, false); private set
    /** Experimental: sample the gyro as fast as the sensor allows instead of 200 Hz. */
    var highPerformance = prefs.getBoolean(PREF_HIGH_PERFORMANCE, false); private set

    /** Right-stick offset added to controller 0 while aiming (stick units). */
    @Volatile var stickX: Short = 0; private set
    @Volatile var stickY: Short = 0; private set

    private val trigger = AimTrigger().apply { toggles = prefs.getBoolean(PREF_TOGGLE, false) }
    private var running = false
    private var registered = false
    private var mouseRemainX = 0f
    private var mouseRemainY = 0f
    private var lastTimestamp = 0L

    val hasGyroscope: Boolean get() = gyroSensor != null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = onGyroSample(event)
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }

    private fun loadSensitivity(): Float {
        if (!prefs.contains(PREF_SENSITIVITY_X10) && prefs.contains(PREF_SENSITIVITY_OLD)) {
            val old = try { prefs.getFloat(PREF_SENSITIVITY_OLD, 1f) } catch (e: ClassCastException) { 1f }
            prefs.edit().putInt(PREF_SENSITIVITY_X10, Math.round(old * 10)).remove(PREF_SENSITIVITY_OLD).apply()
        }
        return (prefs.getInt(PREF_SENSITIVITY_X10, 10) / 10f).coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
    }

    fun setMode(newMode: Mode) {
        mode = newMode
        prefs.edit().putString(PREF_MODE, newMode.prefValue).apply()
        resetMotion()
        updateRegistration()
    }

    fun setActivation(newActivation: Activation) {
        activation = newActivation
        prefs.edit().putString(PREF_ACTIVATION, newActivation.prefValue).apply()
        trigger.reset()
        resetMotion()
    }

    val toggles: Boolean get() = trigger.toggles

    fun setToggles(value: Boolean) {
        trigger.toggles = value
        prefs.edit().putBoolean(PREF_TOGGLE, value).apply()
        resetMotion()
    }

    fun setSensitivity(value: Float) {
        sensitivity = value.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
        prefs.edit().putInt(PREF_SENSITIVITY_X10, Math.round(sensitivity * 10)).apply()
    }

    fun setInvertX(value: Boolean) {
        invertX = value
        prefs.edit().putBoolean(PREF_INVERT_X, value).apply()
    }

    fun setInvertY(value: Boolean) {
        invertY = value
        prefs.edit().putBoolean(PREF_INVERT_Y, value).apply()
    }

    fun setHighPerformance(value: Boolean) {
        highPerformance = value
        prefs.edit().putBoolean(PREF_HIGH_PERFORMANCE, value).apply()
        // Register again so the new rate takes effect
        if (registered) {
            sensorManager?.unregisterListener(listener)
            registered = false
        }
        lastTimestamp = 0
        updateRegistration()
    }

    /** Stream is in the foreground. */
    fun start() {
        running = true
        updateRegistration()
    }

    /** Stream paused or ended. */
    fun stop() {
        running = false
        trigger.reset()
        updateRegistration()
        resetMotion()
    }

    /** Controller 0's fused trigger values, reported by every controller packet. */
    fun onController0Triggers(left: Byte, right: Byte) {
        val wasHolding = isHoldActive()
        trigger.update(((if (activation == Activation.RIGHT_TRIGGER) right else left).toInt() and 0xFF) / 255f)
        if (wasHolding && !isHoldActive()) {
            // Aiming ended: drop the gyro deflection; the caller's packet carries the physical stick
            stickX = 0
            stickY = 0
            mouseRemainX = 0f
            mouseRemainY = 0f
            lastTimestamp = 0
        }
    }

    fun isStickFusionActive(): Boolean = mode == Mode.RIGHT_STICK && isHoldActive()

    private fun isHoldActive(): Boolean = activation == Activation.ALWAYS || trigger.isOn

    private fun updateRegistration() {
        val want = running && mode != Mode.OFF && gyroSensor != null
        if (want && !registered) {
            // 200 Hz (SENSOR_DELAY_GAME is 50 Hz): smoother aim, less lag. Above 200 Hz
            // Android 12+ needs the high sampling rate permission (in the manifest).
            val period = if (highPerformance) GYRO_PERIOD_FASTEST_US else GYRO_PERIOD_US
            registered = sensorManager!!.registerListener(listener, gyroSensor, period)
        } else if (!want && registered) {
            sensorManager?.unregisterListener(listener)
            registered = false
        }
    }

    private fun resetMotion() {
        val hadStick = stickX.toInt() != 0 || stickY.toInt() != 0
        stickX = 0
        stickY = 0
        mouseRemainX = 0f
        mouseRemainY = 0f
        lastTimestamp = 0
        if (hadStick) handler.resendController0()
    }

    private fun onGyroSample(event: SensorEvent) {
        if (mode == Mode.OFF || !isHoldActive()) {
            lastTimestamp = 0
            return
        }

        // Same device-orientation correction as Moonlight's motion sensor fallback
        var x = 0; var y = 1; var z = 2
        var xFactor = 1f; var zFactor = 1f
        @Suppress("DEPRECATION")
        when (activity.windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_0 -> { x = 0; y = 2; z = 1; zFactor = -1f }
            Surface.ROTATION_90 -> { x = 1; y = 2; z = 0; xFactor = -1f; zFactor = -1f }
            Surface.ROTATION_180 -> { x = 0; y = 2; z = 1; xFactor = -1f }
            Surface.ROTATION_270 -> { x = 1; y = 2; z = 0 }
        }
        val vx = event.values[x] * xFactor
        val vz = event.values[z] * zFactor

        when (mode) {
            Mode.MOUSE -> applyToMouse(vz, vx, event.timestamp)
            Mode.RIGHT_STICK -> applyToRightStick(vz * RAD_TO_DEG, vx * RAD_TO_DEG)
            Mode.OFF -> {}
        }
    }

    private fun applyToMouse(wx: Float, wy: Float, timestamp: Long) {
        if (lastTimestamp == 0L) {
            lastTimestamp = timestamp
            return
        }
        // Clamp dt to avoid huge jumps after sensor pauses
        val dt = ((timestamp - lastTimestamp) * 1e-9f).coerceAtMost(0.05f)
        lastTimestamp = timestamp

        // Pixels per radian
        val pixelsPerRadian = 800f * sensitivity
        var dx = wx * dt * pixelsPerRadian
        var dy = wy * dt * pixelsPerRadian
        if (invertX) dx = -dx
        if (invertY) dy = -dy

        // Keep the sub-pixel remainder so slow turns still move
        mouseRemainX += dx
        mouseRemainY += dy
        val sendX = mouseRemainX.toInt()
        val sendY = mouseRemainY.toInt()
        mouseRemainX -= sendX
        mouseRemainY -= sendY
        if (sendX != 0 || sendY != 0) {
            handler.sendGyroMouseMove(sendX.toShort(), sendY.toShort())
        }
    }

    private fun applyToRightStick(gyroXDegPerSec: Float, gyroYDegPerSec: Float) {
        val fullDeflectionDegPerSec = 180f / sensitivity
        var scaledX = -(gyroXDegPerSec / fullDeflectionDegPerSec).coerceIn(-1f, 1f)
        var scaledY = (gyroYDegPerSec / fullDeflectionDegPerSec).coerceIn(-1f, 1f)
        if (invertX) scaledX = -scaledX
        if (invertY) scaledY = -scaledY
        stickX = (scaledX * 0x7FFE).toInt().toShort()
        stickY = (scaledY * 0x7FFE).toInt().toShort()
        handler.resendController0()
    }
}
