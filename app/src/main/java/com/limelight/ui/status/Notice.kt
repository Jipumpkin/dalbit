// No reference: Kyant's catalog, DELOS-STREAM and vplus-ref use Android's toasts. How the screens share it is LowBattery.kt's way.
package com.limelight.ui.status

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.limelight.Game

/**
 * Tells something in a few words, for a moment: on the app's own screens as glass, over the stream as tint, and as Android's toast
 * where there is neither: for a shortcut, while the stream is on another display, or with the app behind another one. From any thread.
 */
object Notice {
    enum class Kind { PLAIN, DONE, FAILED }

    /** [detail] is for whoever looks for the cause: what a program said, in its own words. */
    internal class Said(val text: String, val kind: Kind, val detail: String? = null) {
        /** The screen reader has had it. */
        var read = false

        fun same(other: Said?) = other != null && other.text == text && other.kind == kind && other.detail == detail
    }

    private const val SHOWN_MS = 2400
    private const val LONG_MS = 4000
    /** More letters than this take the longer time. */
    private const val LONG = 20
    /** How long the next screen may take to come, for what is said as one goes. */
    private const val NEXT_MS = 2500L

    private val main = Handler(Looper.getMainLooper())
    private val over = Runnable { stream?.invoke(null); onScreens = null }
    /** How many of the app's own screens there are to be seen: two while one takes the place of the other. */
    private var screens = 0
    /** Says it over the stream, while that is there. Null: it is over. */
    private var stream: ((Said?) -> Unit)? = null

    /** What the app's own screens tell just now. They share it: the next one goes on with it. */
    internal var onScreens: Said? by mutableStateOf(null)
        private set

    @JvmStatic fun show(context: Context, text: CharSequence) = say(context, text, Kind.PLAIN)
    @JvmStatic fun show(context: Context, @StringRes text: Int) = say(context, context.getString(text), Kind.PLAIN)
    /** What was to be done is done. */
    @JvmStatic fun done(context: Context, text: CharSequence) = say(context, text, Kind.DONE)
    @JvmStatic fun done(context: Context, @StringRes text: Int) = say(context, context.getString(text), Kind.DONE)
    /** It is not, or something is in the way. */
    @JvmStatic fun failed(context: Context, text: CharSequence) = say(context, text, Kind.FAILED)
    @JvmStatic fun failed(context: Context, @StringRes text: Int) = say(context, context.getString(text), Kind.FAILED)
    @JvmStatic fun failed(context: Context, text: CharSequence, detail: String?) = say(context, text, Kind.FAILED, detail)
    @JvmStatic fun failed(context: Context, @StringRes text: Int, detail: String?) = say(context, context.getString(text), Kind.FAILED, detail)
    @JvmStatic fun say(context: Context, text: CharSequence, done: Boolean) = say(context, text, if (done) Kind.DONE else Kind.FAILED)

    private fun say(context: Context, text: CharSequence, kind: Kind, detail: String? = null) = onMain {
        val said = Said(text.toString(), kind, detail?.takeIf(String::isNotBlank))
        val place = stream
        when {
            place != null -> place(said)
            // While a stream is on its way, the screen it came from is about to go
            screens > 0 && !(context is Game && !context.isFinishing) -> put(said)
            else -> return@onMain toast(context, said)
        }
        last(context, said)
    }

    /** For a screen that goes away as it says it, and is not one of the app's own: the next one says it. */
    @JvmStatic
    fun next(context: Context, text: CharSequence) = onMain {
        val app = context.applicationContext
        val said = Said(text.toString(), Kind.PLAIN)
        val until = SystemClock.uptimeMillis() + NEXT_MS
        main.removeCallbacks(over)
        onScreens = null
        fun wait() {
            if (screens > 0) { put(said); last(app, said) }
            else if (SystemClock.uptimeMillis() < until) main.postDelayed(::wait, 100)
            else toast(app, said)
        }
        wait()
    }

    /** The same words again only stay longer. */
    private fun put(said: Said) {
        if (!said.same(onScreens)) onScreens = said
    }

    private fun last(context: Context, said: Said) {
        main.removeCallbacks(over)
        main.postDelayed(over, time(context, if (said.kind == Kind.FAILED || said.text.length > LONG) LONG_MS else SHOWN_MS, false))
    }

    private fun toast(context: Context, said: Said) =
        Toast.makeText(context, listOfNotNull(said.text, said.detail).joinToString("\n"), if (said.text.length > LONG) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun onMain(what: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) what() else main.post(what)
    }

    /** One of the app's own screens is there to be seen. Main thread only. */
    internal fun screenCame() { screens++ }

    /** With no other screen after it, nobody would see the rest. */
    internal fun screenWent() { screens-- }

    /** From now on [place] says it. Main thread only. */
    internal fun streamCame(place: (Said?) -> Unit) { stream = place }

    internal fun streamWent(place: (Said?) -> Unit) { if (stream === place) stream = null }

    /** [ms], or longer for whoever has told Android that they need more time to read, or to press if there is something to. */
    internal fun time(context: Context, ms: Int, controls: Boolean): Long {
        if (Build.VERSION.SDK_INT < 29) return ms.toLong()
        val needs = context.getSystemService(AccessibilityManager::class.java) ?: return ms.toLong()
        val what = AccessibilityManager.FLAG_CONTENT_TEXT or if (controls) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
        return needs.getRecommendedTimeoutMillis(ms, what).toLong()
    }
}
