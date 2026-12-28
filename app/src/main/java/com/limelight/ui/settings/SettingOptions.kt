// 참고: 옛 preferences/StreamSettings.java의 addNativeResolutionEntries, addNativeFrameRateEntry와 기기 검사 부분.
package com.limelight.ui.settings

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.DisplayMetrics
import androidx.annotation.WorkerThread
import com.limelight.LimeLog
import com.limelight.R
import com.limelight.binding.video.MediaCodecHelper
import com.limelight.preferences.GlPreferences
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.ui.ThemeMode
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One line of a list. [added]: not one of the app's fixed choices but this device's or the user's own. Not [usable]: it is shown,
 * but cannot be chosen yet.
 */
internal data class Choice(val value: String, val name: String, val added: Boolean = false, val usable: Boolean = true)

/** What the screen and the decoders of this device can do. */
class DeviceModes(
    /** Without the area behind the camera, when there is one. */
    val besideCutout: Pair<Int, Int>?,
    /** The sizes of the display's modes, long side first. */
    val sizes: List<Pair<Int, Int>>,
    /** 0 when nothing could be found out: then nothing is hidden. */
    val maxWidth: Int,
    val maxRate: Float,
    /** The [displayPixels] these were read with. */
    val pixels: Int = 0,
)

/**
 * Tells one screen from another: a foldable's two screens share the display id. The size is the
 * panel's own, so turning the device or resizing the window does not change it.
 */
@Suppress("DEPRECATION")
internal fun displayPixels(activity: Activity): Int =
    activity.windowManager.defaultDisplay.mode.let { it.physicalWidth * it.physicalHeight }

/** Loading the codec list takes a while: off the main thread. */
@WorkerThread
@Suppress("DEPRECATION")
internal fun readDeviceModes(activity: Activity): DeviceModes {
    val pixels = displayPixels(activity)
    val display = activity.windowManager.defaultDisplay
    val cutout = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> display.cutout
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> activity.window.decorView.rootWindowInsets?.displayCutout
        else -> null
    }
    var beside: Pair<Int, Int>? = null
    if (cutout != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val across = cutout.safeInsetLeft + cutout.safeInsetRight
        val down = cutout.safeInsetTop + cutout.safeInsetBottom
        if (across != 0 || down != 0) {
            val metrics = DisplayMetrics().also(display::getRealMetrics)
            val w = metrics.widthPixels - across
            val h = metrics.heightPixels - down
            beside = max(w, h) to min(w, h)
        }
    }
    val modes = display.supportedModes
    val all = modes.map { max(it.physicalWidth, it.physicalHeight) to min(it.physicalWidth, it.physicalHeight) }
    // Some TVs report strange sizes, so only those above 4K are believed there
    val tv = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
    val screenWidth = all.maxOfOrNull { (w, h) ->
        when {
            w >= 3840 || h >= 2160 -> 3840
            w >= 2560 || h >= 1440 -> 2560
            w >= 1920 || h >= 1080 -> 1920
            else -> 0
        }
    } ?: 0
    return DeviceModes(
        beside,
        all.filter { (w, h) -> !tv || w > 3840 || h > 2160 }.distinct(),
        decoderWidth(activity, screenWidth),
        max(display.refreshRate, modes.maxOfOrNull { it.refreshRate } ?: 0f),
        pixels,
    )
}

/** The screen's own size always counts: some decoders report nonsense limits. */
private fun decoderWidth(context: Context, screenWidth: Int): Int {
    var width = screenWidth
    try {
        MediaCodecHelper.initialize(context, GlPreferences.readPreferences(context).glRenderer)
        for (type in listOf("video/avc", "video/hevc")) {
            val widths = MediaCodecHelper.findProbableSafeDecoder(type, -1)
                ?.getCapabilitiesForType(type)?.videoCapabilities?.supportedWidths ?: continue
            // A range without 720p is one of the nonsense ones
            if (!widths.contains(1280)) continue
            width = max(width, if (widths.contains(3840)) 3840 else if (widths.contains(1920)) 1920 else 1280)
        }
    } catch (e: Exception) {
        LimeLog.warning("Settings: could not read the decoder limits: $e")
    }
    return width
}

/**
 * The lines of a list setting. Resolution and frame rate also offer what the user typed and what
 * this device's screen has, and leave out what it cannot show. Nothing stored is changed by that: a
 * value that is no longer offered stays in the list while it is in use.
 */
internal fun choices(context: Context, settings: ScopedSettings, spec: SettingSpec, modes: DeviceModes?): List<Choice> {
    val names = context.resources.getStringArray(spec.entriesRes)
    val list = context.resources.getStringArray(spec.valuesRes).mapIndexed { i, v ->
        Choice(v, names[i], usable = spec.key != ThemeMode.KEY || ThemeMode.usable(v))
    }.toMutableList()
    when (spec.key) {
        "list_resolution" -> addResolutions(context, list, settings, modes)
        "list_fps" -> addRates(context, list, settings, modes)
    }
    val now = choiceValue(spec, settings.value(spec))
    if (!now.isNullOrBlank() && list.none { it.value == now }) list += Choice(now, now)
    return list
}

private fun MutableList<Choice>.addNew(value: String, name: String) {
    if (none { it.value == value }) add(Choice(value, name, added = true))
}

private fun addResolutions(context: Context, list: MutableList<Choice>, settings: ScopedSettings, modes: DeviceModes?) {
    fun add(w: Int, h: Int, prefixRes: Int) {
        val prefix = context.getString(prefixRes)
        if (PreferenceConfiguration.isSquarishScreen(w, h)) {
            list.addNew("${h}x$w", "$prefix ${context.getString(R.string.resolution_prefix_native_portrait)} (${h}x$w)")
            list.addNew("${w}x$h", "$prefix ${context.getString(R.string.resolution_prefix_native_landscape)} (${w}x$h)")
        } else {
            list.addNew("${w}x$h", "$prefix (${w}x$h)")
        }
    }
    val custom = settings.value(SettingsRegistry.find("edit_diy_w_h")!!)?.toString()
    PreferenceConfiguration.parseCustomResolutions(custom).forEach { add(it[0], it[1], R.string.resolution_prefix_custom) }
    if (modes == null) return
    modes.besideCutout?.let { (w, h) -> add(w, h, R.string.resolution_prefix_native) }
    val full = if (modes.besideCutout != null) R.string.resolution_prefix_native_fullscreen else R.string.resolution_prefix_native
    modes.sizes.forEach { (w, h) -> add(w, h, full) }
    if (modes.maxWidth != 0) {
        // 720p always stays
        val tooBig = buildSet {
            if (modes.maxWidth < 3840) add(PreferenceConfiguration.RES_4K)
            if (modes.maxWidth < 2560) add(PreferenceConfiguration.RES_1440P)
            if (modes.maxWidth < 1920) add(PreferenceConfiguration.RES_1080P)
        }
        list.removeAll { it.value in tooBig && !it.added }
    }
}

private fun addRates(context: Context, list: MutableList<Choice>, settings: ScopedSettings, modes: DeviceModes?) {
    fun add(value: String, prefixRes: Int) =
        list.addNew(value, "${context.getString(prefixRes)} ($value ${context.getString(R.string.fps_suffix_fps)})")

    settings.value(SettingsRegistry.find("custom_refresh_rate")!!)?.toString()?.toFloatOrNull()?.takeIf { it > 0 }
        ?.let { add(it.toString(), R.string.resolution_prefix_custom) }
    if (modes == null) return
    if (settings.value(SettingsRegistry.find("checkbox_unlock_fps")!!) != true) {
        if (modes.maxRate < 118) list.removeAll { it.value == "120" }
        if (modes.maxRate < 88) list.removeAll { it.value == "90" }
    }
    modes.maxRate.roundToInt().takeIf { it != 0 }?.let { add(it.toString(), R.string.resolution_prefix_native) }
}

/** "59.940" → "59.94"; null when it is not a rate. */
internal fun refreshRate(text: String): String? {
    val rate = text.trim().toFloatOrNull()?.takeIf { it > 0 && it <= 9999 } ?: return null
    return String.format(Locale.US, "%.3f", rate).trimEnd('0').trimEnd('.').takeIf { it != "0" }
}
