package com.limelight.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.LayoutInflater
import androidx.appcompat.view.ContextThemeWrapper
import com.limelight.ArtemisApplication
import java.util.WeakHashMap

/**
 * Control Deck panels on phones: inflated through a context whose density is scaled down, so a
 * whole panel (its dp and sp sizes alike) comes out [PHONE_SCALE] of the tablet size without
 * per-file phone dimens. Tablets get the context unchanged.
 *
 * The sizes are of the real screen: where [UiScale] already draws the activity smaller, only what is left is taken off, so
 * a panel is not made smaller twice.
 */
object DeckScale {
    const val PHONE_SCALE = 0.72f
    /** Type shrinks less than spacing, so phone panels get tighter but stay readable. */
    const val PHONE_TEXT_SCALE = 0.85f

    private val cache = WeakHashMap<Context, Context>()

    fun factor(context: Context): Float =
        if (ArtemisApplication.isPhone(context)) PHONE_SCALE / UiScale.factor(context) else 1f

    fun context(base: Context): Context {
        val f = factor(base)
        if (!ArtemisApplication.isPhone(base) || base is DeckContext) return base
        return cache.getOrPut(base) {
            DeckContext(base, themeOf(base)).apply { applyOverrideConfiguration(scaled(base, f)) }
        }
    }

    /** For an activity's attachBaseContext: the whole screen at the deck scale on phones. */
    @JvmStatic
    fun activityBase(base: Context): Context {
        val f = factor(base)
        if (!ArtemisApplication.isPhone(base)) return base
        return base.createConfigurationContext(scaled(base, f))
    }

    fun inflater(base: Context): LayoutInflater = LayoutInflater.from(context(base))

    /** A dp value in px at the deck's scale. */
    fun dp(base: Context, dp: Float): Int =
        (dp * base.resources.displayMetrics.density * (if (base is DeckContext) 1f else factor(base))).toInt()

    /** A context already at the deck scale; scaling it again returns it as it is. */
    class DeckContext(base: Context, theme: Int) : ContextThemeWrapper(base, theme)

    private fun scaled(base: Context, f: Float): Configuration {
        val config = Configuration(base.resources.configuration)
        config.densityDpi = (config.densityDpi * f).toInt()
        // Of the real screen too: the activity's own text is already as much smaller as the activity
        config.fontScale = config.fontScale * PHONE_TEXT_SCALE / (f * UiScale.factor(base))
        return config
    }

    private fun themeOf(base: Context): Int {
        val activity = base as? Activity
        if (activity != null) {
            try {
                val res = activity.packageManager.getActivityInfo(activity.componentName, 0).themeResource
                if (res != 0) return res
            } catch (_: Exception) {
            }
        }
        return base.applicationInfo.theme
    }
}
