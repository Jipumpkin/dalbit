package com.limelight.ui.status

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LowBatteryTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val watches = ArrayList<LowBattery.Watch>()

    @After
    fun over() {
        watches.forEach { it.stop() }
        // The warning is one for the whole app: the next test begins with a full battery
        LowBattery.close()
        LowBattery.Watch(context, {}, {}).run {
            level(100)
            start()
            stop()
        }
    }

    @Suppress("DEPRECATION")
    private fun level(percent: Int, plugged: Int = 0) {
        context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, percent).putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_PLUGGED, plugged)
                .putExtra(BatteryManager.EXTRA_STATUS, if (plugged != 0) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_DISCHARGING),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private class Place : (Int?) -> Unit {
        val said = ArrayList<Int?>()
        override fun invoke(percent: Int?) { said += percent }
    }

    private fun watch(place: (Int?) -> Unit, came: (Int) -> Unit = {}) = LowBattery.Watch(context, place, came).also { watches += it; it.start() }

    @Test
    fun tellsOnceEachTimeItGetsLow() {
        val rule = LowBatteryRule()
        fun due(percent: Int, charging: Boolean = false) = rule.due(Battery(percent, charging))
        assertFalse(due(21))
        assertTrue(due(20))
        assertFalse(due(19))
        // The gauge wavers
        assertFalse(due(21))
        assertFalse(due(20))
        // A charger for a moment is not another time
        assertFalse(due(20, charging = true))
        assertFalse(due(20))
        assertFalse(due(21, charging = true))
        assertTrue(due(20))
        // Charged while nothing listened
        assertFalse(due(60))
        assertTrue(due(18))
    }

    @Test
    fun tellsWhenTheChargerGoesOffAtALowLevel() {
        val rule = LowBatteryRule()
        assertFalse(rule.due(Battery(15, true)))
        assertTrue(rule.due(Battery(15, false)))
    }

    @Test
    fun goesByItself() {
        val place = Place()
        level(21)
        watch(place)
        assertEquals(emptyList<Int?>(), place.said)
        level(20)
        level(19)
        pass(5900)
        assertEquals(listOf<Int?>(20, 19), place.said)
        pass(200)
        assertEquals(listOf(20, 19, null), place.said)
        level(18)
        assertEquals(3, place.said.size)
    }

    @Test
    fun goesWithACharger() {
        val place = Place()
        level(20)
        watch(place)
        level(20, plugged = BatteryManager.BATTERY_PLUGGED_AC)
        // Android tells a new listener what it knows twice
        assertEquals(listOf(20, null), place.said.distinct())
    }

    @Test
    fun theNextScreenDoesNotTellAgain() {
        val app = Place()
        val stream = Place()
        val spoken = ArrayList<Int>()
        level(20)
        watch(app, spoken::add)
        watch(app, spoken::add)
        watch(stream, spoken::add)
        level(19)
        assertEquals(listOf(20), spoken)
        assertEquals(emptyList<Int?>(), stream.said)
        LowBattery.leave(stream)
        assertFalse(app.said.contains(null))
        LowBattery.leave(app)
        assertNull(app.said.last())
    }
}
