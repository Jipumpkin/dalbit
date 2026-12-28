package com.limelight.ui

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import com.limelight.Game
import java.util.WeakHashMap

/**
 * The app's dark / light theme (app settings → list_app_theme). Dark is the default, as the
 * app was dark-only before. Light colours live in res/values-notnight.
 *
 * Every activity declares uiMode in configChanges, so AppCompat won't recreate them when the
 * mode changes; [onResumed] recreates any activity built under an older theme instead.
 */
object ThemeMode {
    const val KEY = "list_app_theme"
    const val DARK = "dark"
    const val LIGHT = "light"
    const val SYSTEM = "system"

    /**
     * The new glass screens have only a look for the night yet (user, 2026-12-28). True brings light and "follow system" back: in
     * the settings, and for those who have one of them stored.
     */
    private const val LIGHT_IS_READY = false

    @JvmStatic
    fun usable(value: String?): Boolean = LIGHT_IS_READY || value == DARK

    /** What [stored] comes to now. That itself is left as it is. */
    @JvmStatic
    fun used(stored: String?): String = stored?.takeIf(::usable) ?: DARK

    private var generation = 0
    private val builtAt = WeakHashMap<Activity, Int>()

    @JvmStatic
    fun apply(context: Context) {
        val value = PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, DARK)
        set(value)
    }

    /** Switches the theme; open activities pick it up as they come back to the front. */
    @JvmStatic
    fun set(value: String?) {
        val mode = when (used(value)) {
            LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            else -> AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
            generation++
        }
    }

    @JvmStatic
    fun onCreated(activity: Activity) {
        builtAt[activity] = generation
    }

    @JvmStatic
    fun onResumed(activity: Activity) {
        // Never rebuild a running stream
        if (activity is Game) return
        val built = builtAt[activity] ?: return
        if (built != generation) {
            builtAt[activity] = generation
            activity.recreate()
        }
    }
}
