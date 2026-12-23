// Controller battery as ControllerHandler.sendControllerBatteryPacket reads it; the rest is no reference (nothing
// in the Kyant catalog, DELOS-STREAM or Artemis shows the device's own state).
package com.limelight.ui.status

import android.content.Context
import android.hardware.display.DisplayManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.InputDevice
import androidx.compose.runtime.Immutable
import com.limelight.utils.DebugStream
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the round pieces of the status panel show. Null is what the device does not say. */
@Immutable
data class DeviceStatus(
    val controllers: Int = 0,
    /** Percent of the emptiest controller. */
    val controllerBattery: Int? = null,
    val wifiMhz: Int? = null,
    val wifiDbm: Int? = null,
    val refreshHz: Int? = null,
    val maxHz: Int? = null,
    /** PowerManager.THERMAL_STATUS_*. */
    val thermal: Int? = null,
) {
    val batteryLow get() = controllerBattery != null && controllerBattery <= LOW_BATTERY
    val signalWeak get() = wifiDbm != null && wifiDbm <= WEAK_DBM
    val displaySlow get() = refreshHz != null && maxHz != null && refreshHz < maxHz
    val hot get() = thermal != null && thermal >= HOT

    companion object {
        const val LOW_BATTERY = 20
        const val WEAK_DBM = -70
        const val GOOD_DBM = -60
        /** PowerManager.THERMAL_STATUS_MODERATE. */
        const val HOT = 2

        /** Blocking: asks the system services. */
        fun read(context: Context): DeviceStatus {
            DebugStream.sample?.let { return if (it == "poor") Poor else Good }
            val pads = controllers()
            val wifi = wifi(context)
            val display = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)
            return DeviceStatus(
                pads.size, pads.mapNotNull(::battery).minOrNull(), wifi?.first, wifi?.second,
                display?.mode?.refreshRate?.roundToInt(), display?.supportedModes?.maxOfOrNull { it.refreshRate }?.roundToInt(),
                if (Build.VERSION.SDK_INT >= 29) (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus else null,
            )
        }

        private fun controllers(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).filter {
            !it.isVirtual && (it.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD
                || it.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)
        }

        private fun battery(pad: InputDevice): Int? {
            if (Build.VERSION.SDK_INT < 31) return null
            val state = pad.batteryState
            return if (state.isPresent && !state.capacity.isNaN()) (state.capacity * 100).roundToInt() else null
        }

        /** Frequency and signal. Neither needs the location permission, unlike the network's name. */
        @Suppress("DEPRECATION")
        private fun wifi(context: Context): Pair<Int, Int>? = runCatching {
            val info = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo
            if (info == null || info.networkId == -1 && info.frequency <= 0 || info.rssi <= -127) null else info.frequency to info.rssi
        }.getOrNull()

        /** "5GHz", or null outside the known bands. */
        fun band(mhz: Int?): String? = when (mhz) {
            in 2400..2500 -> "2.4GHz"
            in 4900..5924 -> "5GHz"
            in 5925..7125 -> "6GHz"
            else -> null
        }

        // The Debug PC's pretend device, to see the panel full on an emulator
        private val Good = DeviceStatus(1, 87, 5180, -48, 120, 120, 0)
        private val Poor = DeviceStatus(1, 15, 2437, -78, 60, 120, 2)
    }
}

/** Mean and jitter (the mean difference between neighbours) of the times to the PC, in milliseconds. */
@Immutable
data class Latency(val mean: Int, val jitter: Int) {
    val poor get() = mean > POOR_MS || jitter > SHAKY_MS

    companion object {
        /** The same as NetworkPresetPicker's, which recommends a lighter preset from here on. */
        const val POOR_MS = com.limelight.utils.NetworkPresetPicker.POOR_RTT_MS
        const val SHAKY_MS = 10

        fun of(samples: List<Float>): Latency? = if (samples.isEmpty()) null else Latency(
            samples.average().roundToInt().coerceAtLeast(1),
            if (samples.size < 2) 0 else samples.zipWithNext { a, b -> abs(b - a) }.average().roundToInt(),
        )
    }
}
