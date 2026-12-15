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
 */
object DeckScale {
    const val PHONE_SCALE = 0.85f

    private val cache = WeakHashMap<Context, Context>()

    fun factor(context: Context): Float =
        if (ArtemisApplication.isPhone(context)) PHONE_SCALE else 1f

    fun context(base: Context): Context {
        val f = factor(base)
        if (f == 1f) return base
        return cache.getOrPut(base) {
            val config = Configuration(base.resources.configuration)
            config.densityDpi = (config.densityDpi * f).toInt()
            ContextThemeWrapper(base, themeOf(base)).apply { applyOverrideConfiguration(config) }
        }
    }

    /** For an activity's attachBaseContext: the whole screen at the deck scale on phones. */
    @JvmStatic
    fun activityBase(base: Context): Context {
        val f = factor(base)
        if (f == 1f) return base
        val config = Configuration(base.resources.configuration)
        config.densityDpi = (config.densityDpi * f).toInt()
        return base.createConfigurationContext(config)
    }

    fun inflater(base: Context): LayoutInflater = LayoutInflater.from(context(base))

    /** A dp value in px at the deck's scale. */
    fun dp(base: Context, dp: Float): Int =
        (dp * base.resources.displayMetrics.density * factor(base)).toInt()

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
