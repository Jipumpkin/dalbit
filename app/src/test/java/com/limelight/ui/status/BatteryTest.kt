package com.limelight.ui.status

import android.content.Intent
import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BatteryTest {
    @Test
    fun onAChargerItChargesAlsoWhenThatHasStopped() {
        val usb = BatteryManager.BATTERY_PLUGGED_USB
        assertTrue(Battery.charging(BatteryManager.BATTERY_STATUS_CHARGING, usb))
        assertTrue(Battery.charging(BatteryManager.BATTERY_STATUS_FULL, usb))
        assertTrue(Battery.charging(BatteryManager.BATTERY_STATUS_NOT_CHARGING, usb))
        assertFalse(Battery.charging(BatteryManager.BATTERY_STATUS_DISCHARGING, usb))
        assertFalse(Battery.charging(BatteryManager.BATTERY_STATUS_FULL, 0))
        assertFalse(Battery.charging(BatteryManager.BATTERY_STATUS_NOT_CHARGING, 0))
    }

    @Test
    fun isLowFromTwentyPercentDown() {
        assertFalse(Battery(21, false).low)
        assertTrue(Battery(20, false).low)
    }

    @Test
    fun anUnknownLevelIsNoBattery() {
        assertNull(Battery.of(Intent(Intent.ACTION_BATTERY_CHANGED)))
        // A TV box
        assertNull(Battery.of(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 0).putExtra(BatteryManager.EXTRA_PRESENT, false)))
    }

    @Test
    fun theBoltEndsAtItsOwnSize() {
        assertEquals(1f, BatteryPicture.popped(BatteryPicture.REST), 0f)
        assertTrue(BatteryPicture.popped(0f) < 0.05f)
        assertTrue((0..420 step 20).maxOf { BatteryPicture.popped(it.toFloat()) } > 1.05f)
    }
}
