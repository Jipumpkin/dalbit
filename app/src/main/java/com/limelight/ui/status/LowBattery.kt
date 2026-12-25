// No reference: Kyant's catalog, DELOS-STREAM and vplus-ref warn of no battery.
package com.limelight.ui.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.limelight.R

/** Says when the warning is due: once for each time that the battery gets low. */
internal class LowBatteryRule {
    private var told = false

    fun due(now: Battery): Boolean {
        if (!now.low) {
            // Without a charger a gauge can go back up by a percent: that does not count as another time
            if (now.charging || now.percent >= DeviceStatus.LOW_BATTERY + WAVER) told = false
            return false
        }
        if (now.charging || told) return false
        told = true
        return true
    }

    private companion object {
        const val WAVER = 5
    }
}

/**
 * The warning that the battery is low. It comes on the screen that is up when it is due, one of the app's own or the stream, and
 * goes by itself, with a charger or when it is closed. The app's screens share it: the next one goes on with it. Main thread only.
 */
internal object LowBattery {
    private const val SHOWN_MS = 6000

    private val rule = LowBatteryRule()
    private val main = Handler(Looper.getMainLooper())
    private val over = Runnable { close() }
    /** Where it is, null when it is nowhere. */
    private var place: ((Int?) -> Unit)? = null

    /** The percent to tell on the app's own screens; null: there is no warning. */
    var onScreens: Int? by mutableStateOf(null)
        private set
    /** The place of the app's own screens. */
    val screens: (Int?) -> Unit = { onScreens = it }

    fun close() {
        main.removeCallbacks(over)
        val from = place
        place = null
        from?.invoke(null)
    }

    /** Closes it if it is in [place], which goes away. */
    fun leave(place: (Int?) -> Unit) {
        if (this.place === place) close()
    }

    /** What it says: the title and the line under it. */
    fun words(context: Context, percent: Int): Pair<String, String> =
        context.getString(R.string.low_battery_title, percent) to context.getString(R.string.low_battery_text)

    /** For as long as a screen is up: hears of the battery, and shows the warning in [place] when it is due. [came]: it has just come. */
    class Watch(private val context: Context, private val place: (Int?) -> Unit, private val came: (Int) -> Unit) {
        private var hears = false
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = heard(intent)
        }

        fun start() {
            if (hears) return
            hears = true
            // It is sticky: what there is now comes at once
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::heard)
        }

        fun stop() {
            if (!hears) return
            hears = false
            context.unregisterReceiver(receiver)
        }

        private fun heard(intent: Intent) {
            val now = Battery.of(intent) ?: return
            if (rule.due(now)) {
                close()
                LowBattery.place = place
                place(now.percent)
                main.postDelayed(over, time(context))
                came(now.percent)
            } else if (now.charging) close()
            else if (now.low) LowBattery.place?.invoke(now.percent)
        }
    }

    /** Longer for whoever has told Android that they need more time to read or to press. */
    private fun time(context: Context): Long {
        if (Build.VERSION.SDK_INT < 29) return SHOWN_MS.toLong()
        val needs = context.getSystemService(AccessibilityManager::class.java) ?: return SHOWN_MS.toLong()
        return needs.getRecommendedTimeoutMillis(SHOWN_MS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong()
    }
}
