// No reference: Kyant's switch and slider are silent. Where an iPhone taps back: docs/ui/글래스-규칙.md, "손끝의 진동".
package com.limelight.ui.glass

import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import com.limelight.ArtemisApplication
import kotlin.math.abs

/** Small taps back at the finger, on a phone only: an iPad has none either. The system's own setting for them counts. */
internal class TouchBack(private val view: View, private val phone: Boolean) {
    fun switched(on: Boolean) = tap(if (on) HapticFeedbackConstantsCompat.TOGGLE_ON else HapticFeedbackConstantsCompat.TOGGLE_OFF)
    fun tick() = tap(HapticFeedbackConstantsCompat.SEGMENT_TICK)

    private fun tap(kind: Int) {
        if (!phone) return
        // A tap on the switch in a row reaches both
        val now = SystemClock.uptimeMillis()
        if (now - last < 60) return
        last = now
        ViewCompat.performHapticFeedback(view, kind)
    }

    private companion object {
        var last = 0L
    }
}

@Composable
internal fun rememberTouchBack(): TouchBack {
    val view = LocalView.current
    val screen = LocalConfiguration.current
    return remember(view, screen) { TouchBack(view, ArtemisApplication.isPhone(view.context)) }
}

/**
 * When a slider that is dragged ticks: once as it gets to an end, and once as it gets to [rest] (its default, 0 to 1) or over it.
 * Not again before it has left there.
 */
internal class SliderStops(private val rest: Float?) {
    private var at: Float? = null
    private var last = 0f

    /** The finger is down at [value]: nothing has been reached there. */
    fun start(value: Float) {
        at = stop(value)
        last = value
    }

    /** True when there is something to feel at [value]. */
    fun reaches(value: Float): Boolean {
        val before = at
        val from = last
        at = stop(value)
        last = value
        if (at != null) return at != before
        return rest != null && before != rest && (from < rest) != (value < rest)
    }

    private fun stop(value: Float): Float? = when {
        value <= 0f -> 0f
        value >= 1f -> 1f
        rest != null && abs(value - rest) <= Near -> rest
        else -> null
    }

    private companion object {
        /** Three pixels or so of a slider in a window. */
        const val Near = 0.01f
    }
}
