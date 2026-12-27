// 참고: 옛 preferences/StreamSettings.java initializePreferences()의 기기 검사.
package com.limelight.preferences

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Vibrator
import android.view.Display
import android.view.WindowManager
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassSupport

/** Answers [SettingRequirement] for this device; rows whose need is not met are hidden. */
class SettingRequirements(private val context: Context) {
    private val packages = context.packageManager
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager?
    @Suppress("DEPRECATION")
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator?

    private val answers = SettingRequirement.entries.associateWith { check(it) }

    fun met(requirement: SettingRequirement?): Boolean = requirement == null || answers.getValue(requirement)

    private fun check(requirement: SettingRequirement): Boolean = when (requirement) {
        SettingRequirement.TOUCHSCREEN -> packages.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        SettingRequirement.ABSOLUTE_MOUSE -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packages.hasSystemFeature("com.nvidia.feature.shield")
        SettingRequirement.GAMEPAD_SENSORS -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        SettingRequirement.DEVICE_SENSORS -> has(Sensor.TYPE_ACCELEROMETER) || has(Sensor.TYPE_GYROSCOPE)
        SettingRequirement.GYROSCOPE -> has(Sensor.TYPE_GYROSCOPE)
        SettingRequirement.USB_HOST -> packages.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        SettingRequirement.PICTURE_IN_PICTURE -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packages.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            !packages.hasSystemFeature("com.amazon.software.fireos")
        SettingRequirement.VIBRATOR -> vibrator?.hasVibrator() == true
        SettingRequirement.AMPLITUDE_CONTROL -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            vibrator?.hasVibrator() == true && vibrator.hasAmplitudeControl()
        SettingRequirement.HDR10 -> hasHdr10()
        SettingRequirement.STREAM_BLUR -> packages.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) && StreamBackdrop.isOffered(context)
        SettingRequirement.STREAM_GLASS -> GlassSupport.blur
    }

    private fun has(type: Int) = sensors?.getDefaultSensor(type) != null

    private fun hasHdr10(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        @Suppress("DEPRECATION")
        val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager?)?.defaultDisplay
        @Suppress("DEPRECATION")
        return display?.hdrCapabilities?.supportedHdrTypes?.contains(Display.HdrCapabilities.HDR_TYPE_HDR10) == true
    }
}
