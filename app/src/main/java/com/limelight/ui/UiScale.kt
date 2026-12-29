package com.limelight.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.limelight.ArtemisApplication
import java.util.WeakHashMap
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How big the whole UI is drawn on this device. The design is made for a 13-inch tablet (10"+ kept at 100%). On smaller mobile
 * form factors (phones, 8-inch tablets, foldables), the scale is chosen so the standard round button (52dp, `GlassIconButton`)
 * comes out the same physical diameter ([TARGET_BUTTON_MM] mm, between iPad mini's 6.9mm and iPhone's 7.3mm) using the panel's
 * real `xdpi`/`ydpi`, as if the system's display size were set smaller. If `xdpi`/`ydpi` look unreliable, it falls back to
 * [FALLBACK_PHONE] on phones and [FALLBACK_COMPACT] on small tablets and foldables.
 *
 * Each activity hands its base context to [wrap] in attachBaseContext. Only the density is overridden, nothing else, so turning
 * and resizing the window stay live and AppCompat keeps its own night mode on top. The screen's size in dp in the configuration
 * ([Configuration.screenWidthDp] and the rest) is therefore still that at the real density: [widthDp] and [heightDp] give it at
 * the UI's. [ArtemisApplication.isPhone] keeps reading the real smallest width, so a phone stays a phone.
 */
object UiScale {
    /** Physical target diameter of the 52dp round button on mobile form factors (excluding large tablets). */
    const val TARGET_BUTTON_MM = 7.0f
    private const val REF_BUTTON_DP = 52f
    private const val BASE_BUTTON_MM = REF_BUTTON_DP * 25.4f / 160f // 8.255mm at 1:1 (ppi == densityDpi)

    private const val LARGE_TABLET_MIN_INCHES = 9.5f
    private const val AUTO_MIN = 0.70f
    private const val AUTO_MAX = 1.0f

    const val FALLBACK_PHONE = 0.75f
    const val FALLBACK_COMPACT = 0.85f

    /** The real density of each activity that is drawn at another scale. */
    private val realDpi = WeakHashMap<Context, Int>()

    /** What [base] comes to for [activity]; from its attachBaseContext, as `super.attachBaseContext(UiScale.wrap(this, newBase))`. */
    @JvmStatic
    fun wrap(activity: Context, base: Context): Context {
        val f = wanted(base)
        if (f >= 0.99f && f <= 1.01f) return base
        val dpi = base.resources.configuration.densityDpi
        synchronized(realDpi) { realDpi[activity] = dpi }
        return base.createConfigurationContext(Configuration().apply { densityDpi = (dpi * f).roundToInt() })
    }

    /** The automatic scale for the screen of [base] (still at its real density). */
    @JvmStatic
    fun wanted(base: Context): Float = autoScale(base)

    private fun autoScale(base: Context): Float {
        val cfg = base.resources.configuration
        val dm = base.resources.displayMetrics
        val dpi = cfg.densityDpi.toFloat()
        val ppi = reliablePpi(dm.xdpi, dm.ydpi, dpi)

        if (ppi != null) {
            val diagIn = physicalDiagonalInches(base, dm.xdpi, dm.ydpi)
            if (diagIn != null && diagIn >= LARGE_TABLET_MIN_INCHES) return 1f
            val raw = (TARGET_BUTTON_MM / BASE_BUTTON_MM) * (ppi / dpi)
            return raw.coerceIn(AUTO_MIN, AUTO_MAX)
        }

        val sw = cfg.smallestScreenWidthDp
        val longDp = maxOf(cfg.screenWidthDp, cfg.screenHeightDp)
        return when {
            sw >= 760 && longDp >= 1100 -> 1f
            sw < 600 -> FALLBACK_PHONE
            else -> FALLBACK_COMPACT
        }
    }

    private fun reliablePpi(xdpi: Float, ydpi: Float, densityDpi: Float): Float? {
        if (!xdpi.isFinite() || !ydpi.isFinite() || densityDpi <= 0f) return null
        if (xdpi !in 120f..700f || ydpi !in 120f..700f) return null
        if (maxOf(xdpi, ydpi) / minOf(xdpi, ydpi) > 1.15f) return null
        val ppi = sqrt(xdpi * ydpi)
        if (ppi / densityDpi !in 0.65f..1.45f) return null
        return ppi
    }

    private fun physicalDiagonalInches(base: Context, xdpi: Float, ydpi: Float): Float? {
        val dm = (base.applicationContext ?: base).getSystemService(DisplayManager::class.java) ?: return null
        val display = (if (Build.VERSION.SDK_INT >= 30) runCatching { base.display }.getOrNull() else null)
            ?: runCatching { dm.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
            ?: return null
        val mode = display.mode ?: return null
        val wIn = mode.physicalWidth / xdpi
        val hIn = mode.physicalHeight / ydpi
        return hypot(wIn.toDouble(), hIn.toDouble()).toFloat()
    }

    /** How much smaller than at its real density [context] draws: 1 where nothing was changed. */
    @JvmStatic
    fun factor(context: Context): Float {
        val real = realDpiOf(context) ?: return 1f
        return context.resources.configuration.densityDpi / real.toFloat()
    }

    /** The density of the screen itself, for what must keep its size on the glass (as the smallest game button). */
    @JvmStatic
    fun realDensity(context: Context): Float = context.resources.displayMetrics.density / factor(context)

    /** [Configuration.screenWidthDp] at the density [context] draws with. */
    @JvmStatic
    fun widthDp(context: Context): Int = uiDp(context, context.resources.configuration.screenWidthDp)

    /** [Configuration.screenHeightDp] at the density [context] draws with. */
    @JvmStatic
    fun heightDp(context: Context): Int = uiDp(context, context.resources.configuration.screenHeightDp)

    /** A size [dp] from the configuration (at the real density) at the density [context] draws with. */
    @JvmStatic
    fun uiDp(context: Context, dp: Int): Int {
        val real = realDpiOf(context) ?: return dp
        return (dp * real / context.resources.configuration.densityDpi.toFloat()).roundToInt()
    }

    private fun realDpiOf(context: Context): Int? {
        var c: Context? = context
        synchronized(realDpi) {
            while (c != null) {
                realDpi[c]?.let { return it }
                c = (c as? ContextWrapper)?.baseContext
            }
        }
        return null
    }
}
