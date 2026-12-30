// 참고: DELOS-STREAM shell/settings/SettingsCatalog.kt 의 SettingSpec 구조. 항목 값은 옛 res/xml/preferences.xml 에서 옮김.
package com.limelight.preferences

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager
import com.limelight.R
import com.limelight.profiles.ProfileKeys
import com.limelight.profiles.SettingsLayers
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.WallpaperState

/**
 * Every setting, as a code table (docs/ui/디자인-결정.md 4). The settings screen and its
 * search read it. SettingsRegistryTest compares the defaults with PreferenceConfiguration.
 */

/** The categories of the settings screen, in the order it lists them. */
enum class SettingGroup(@StringRes val titleRes: Int) {
    VIDEO(R.string.settings_group_video),
    AUDIO(R.string.settings_group_audio),
    NETWORK(R.string.settings_group_network),
    INPUT(R.string.settings_group_input),
    CONTROLLER(R.string.settings_group_controller),
    DISPLAY(R.string.settings_group_display),
    CONTROL_DECK(R.string.category_control_deck),
    PERF(R.string.category_perf_monitor_settings),
    ADVANCED(R.string.settings_group_advanced),
}

/** The headings inside a group. */
enum class SettingSection(@StringRes val titleRes: Int) {
    ONSCREEN_CONTROLS(R.string.category_control_deck),
    VIDEO(R.string.category_video_settings),
    NETWORK_PRESETS(R.string.category_network_presets),
    NETWORK_PRESET_ASSIGN(R.string.category_network_preset_assign),
    DISPLAY(R.string.category_display_settings),
    THREE_D(R.string.category_3d_settings),
    AUDIO(R.string.category_audio_settings),
    GAMEPAD(R.string.category_gamepad_settings),
    GYRO_AIM(R.string.gyro_menu_title),
    INPUT(R.string.category_input_settings),
    HOST(R.string.category_host_settings),
    GENERAL(R.string.category_general_settings),
    UI(R.string.category_ui_settings),
    VIRTUAL_TRACKPAD(R.string.title_virtual_trackpad_settings),
    PERF_MONITOR(R.string.category_perf_monitor_settings),
    ADVANCED(R.string.category_advanced_settings),
    MISC(R.string.title_settings_misc),
}

enum class SettingKind {
    TOGGLE,
    CHOICE,
    SLIDER,
    TEXT,

    /** Opens something; stores nothing under its own key. */
    ACTION,

    /** Opens a web page. */
    LINK,

    /** The list of trackpad speed steps, a comma separated string. */
    TRACKPAD_STEPS,
}

/** What the device needs for the row to be shown (see SettingRequirements). */
enum class SettingRequirement {
    TOUCHSCREEN,
    ABSOLUTE_MOUSE,
    GAMEPAD_SENSORS,
    DEVICE_SENSORS,
    GYROSCOPE,
    USB_HOST,
    PICTURE_IN_PICTURE,
    VIBRATOR,
    AMPLITUDE_CONTROL,
    HDR10,
    STREAM_BLUR,
    /** Glass over the stream. */
    STREAM_GLASS,
}

class SliderRange(
    val min: Int,
    val max: Int,
    val step: Int = 1,
    val divisor: Int = 1,
    val keyStep: Int = 0,
    val manualMax: Int = 0,
    val unit: String = "",
    @StringRes val unitRes: Int = 0,
)

class SettingSpec(
    val key: String,
    val kind: SettingKind,
    val section: SettingSection,
    val group: SettingGroup,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int = 0,
    /** A fixed default: Boolean, Int or String. Null when there is none or it is [computed]. */
    val default: Any? = null,
    /** A default that depends on the device or on other settings. */
    val computed: ((Context, SharedPreferences) -> Any)? = null,
    @ArrayRes val entriesRes: Int = 0,
    @ArrayRes val valuesRes: Int = 0,
    val range: SliderRange? = null,
    val dependency: String? = null,
    val requires: SettingRequirement? = null,
    /** The message of the input dialog, when it is not the summary. */
    @StringRes val dialogRes: Int = 0,
    val url: String? = null,
    @StringRes val urlRes: Int = 0,
) {
    /** Can a PC or an app have its own value (SettingsLayers)? */
    val overridable: Boolean get() = key in SettingsLayers.OVERRIDABLE

    /** Does the display preset decide it while presets are on? */
    val presetControlled: Boolean get() = key in ProfileKeys.NETWORK

    fun defaultValue(context: Context, prefs: SharedPreferences): Any? =
        computed?.invoke(context, prefs) ?: default
}

object SettingsRegistry {
    /** In the order the screen lists them, within a group. */
    @JvmStatic
    val all: List<SettingSpec> by lazy {
        deckRows() + videoRows() + networkRows() + displayRows() + audioRows() +
            controllerRows() + inputRows() + hostAndGeneralRows() + uiRows() + trackpadRows() +
            perfRows() + advancedRows() + miscRows()
    }

    private val byKey: Map<String, SettingSpec> by lazy { all.associateBy { it.key } }

    @JvmStatic
    fun find(key: String): SettingSpec? = byKey[key]

    /**
     * Stores the defaults, as PreferenceManager.setDefaultValues did with the old preferences.xml:
     * some readers have no fallback of their own. Once per install, with the mark that call leaves,
     * and never over a stored value. Sliders and computed defaults are left to the readers, which
     * have a fallback for those.
     */
    @JvmStatic
    fun storeDefaults(context: Context) {
        val done = PreferenceManager.KEY_HAS_SET_DEFAULT_VALUES
        val mark = context.getSharedPreferences(done, Context.MODE_PRIVATE)
        if (mark.getBoolean(done, false)) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val edit = prefs.edit()
        for (spec in all) {
            if (prefs.contains(spec.key) || spec.kind == SettingKind.TRACKPAD_STEPS) continue
            when (val value = spec.default) {
                is Boolean -> edit.putBoolean(spec.key, value)
                is String -> edit.putString(spec.key, value)
            }
        }
        edit.apply()
        mark.edit().putBoolean(done, true).apply()
    }

    fun inGroup(group: SettingGroup): List<SettingSpec> = all.filter { it.group == group }

    private class Rows(val section: SettingSection, val group: SettingGroup) {
        val list = mutableListOf<SettingSpec>()

        fun toggle(
            key: String, title: Int, summary: Int, default: Boolean = false,
            dependency: String? = null, requires: SettingRequirement? = null,
            group: SettingGroup = this.group,
            computed: ((Context, SharedPreferences) -> Any)? = null,
        ) {
            list += SettingSpec(
                key, SettingKind.TOGGLE, section, group, title, summary,
                default = if (computed == null) default else null, computed = computed,
                dependency = dependency, requires = requires,
            )
        }

        fun choice(
            key: String, title: Int, summary: Int, entries: Int, values: Int, default: String? = null,
            dependency: String? = null, requires: SettingRequirement? = null,
            group: SettingGroup = this.group,
            computed: ((Context, SharedPreferences) -> Any)? = null,
        ) {
            list += SettingSpec(
                key, SettingKind.CHOICE, section, group, title, summary,
                default = default, computed = computed, entriesRes = entries, valuesRes = values,
                dependency = dependency, requires = requires,
            )
        }

        fun slider(
            key: String, title: Int, summary: Int, default: Int?, range: SliderRange,
            dependency: String? = null, requires: SettingRequirement? = null,
            group: SettingGroup = this.group,
            computed: ((Context, SharedPreferences) -> Any)? = null,
        ) {
            list += SettingSpec(
                key, SettingKind.SLIDER, section, group, title, summary,
                default = default, computed = computed, range = range,
                dependency = dependency, requires = requires,
            )
        }

        fun text(
            key: String, title: Int, summary: Int, default: String?,
            dependency: String? = null, dialog: Int = 0, group: SettingGroup = this.group,
        ) {
            list += SettingSpec(
                key, SettingKind.TEXT, section, group, title, summary,
                default = default, dependency = dependency, dialogRes = dialog,
            )
        }

        fun action(
            key: String, title: Int, summary: Int = 0,
            dependency: String? = null, group: SettingGroup = this.group,
        ) {
            list += SettingSpec(key, SettingKind.ACTION, section, group, title, summary, dependency = dependency)
        }

        fun link(key: String, title: Int, summary: Int, url: String? = null, urlRes: Int = 0) {
            list += SettingSpec(key, SettingKind.LINK, section, group, title, summary, url = url, urlRes = urlRes)
        }
    }

    private fun rows(section: SettingSection, group: SettingGroup, block: Rows.() -> Unit): List<SettingSpec> =
        Rows(section, group).apply(block).list

    private fun deckRows() = rows(SettingSection.ONSCREEN_CONTROLS, SettingGroup.CONTROL_DECK) {
        val touch = SettingRequirement.TOUCHSCREEN
        toggle("checkbox_enable_crown", R.string.title_crown_enable, R.string.summary_crown_super_features, requires = touch)
        list += SettingSpec(
            "control_deck_profiles", SettingKind.ACTION, section, group,
            R.string.deck_profiles_title, R.string.deck_profiles_summary,
            dependency = "checkbox_enable_crown", requires = touch,
        )
        choice(
            PreferenceConfiguration.DECK_GLASS_PREF_STRING, R.string.deck_button_glass_title, R.string.deck_button_glass_summary,
            R.array.deck_button_glass_names, R.array.deck_button_glass_values, "clear",
            dependency = "checkbox_enable_crown", requires = SettingRequirement.STREAM_BLUR,
        )
        choice(
            "list_deck_veil", R.string.deck_veil_title, R.string.deck_veil_summary,
            R.array.deck_veil_names, R.array.deck_veil_values, "weak",
            dependency = "checkbox_enable_crown", requires = touch,
        )
    }

    private fun videoRows() = rows(SettingSection.VIDEO, SettingGroup.VIDEO) {
        choice("list_resolution", R.string.title_resolution_list, R.string.summary_resolution_list,
            R.array.resolution_names, R.array.resolution_values, "1280x720")
        // Its dialog stores the size under this key as "WxH".
        text("edit_diy_w_h", R.string.title_custom_resolution, R.string.summary_custom_resolution, null)
        choice("list_fps", R.string.title_fps_list, R.string.summary_fps_list,
            R.array.fps_names, R.array.fps_values, "60")
        text("custom_refresh_rate", R.string.title_custom_refresh_rate, R.string.summary_custom_refresh_rate,
            "59.94", dialog = R.string.dialog_custom_refresh_rate)
        slider("seekbar_bitrate_kbps", R.string.title_seekbar_bitrate, R.string.summary_seekbar_bitrate, null,
            SliderRange(500, 300000, step = 500, divisor = 1000, keyStep = 1000, manualMax = 1000000,
                unitRes = R.string.suffix_seekbar_bitrate_mbps),
            computed = { context, _ -> PreferenceConfiguration.getDefaultBitrate(context) })
        toggle("checkbox_auto_bitrate", R.string.title_auto_bitrate, R.string.summary_auto_bitrate)
        toggle("checkbox_use_virtual_display", R.string.title_checkbox_use_virtual_display,
            R.string.summary_checkbox_use_virtual_display)
        slider("seekbar_resolution_scale_factor", R.string.title_resolution_scale_factor,
            R.string.summary_resolution_scale_factor, 100, SliderRange(20, 200, unit = "%"))
        choice("frame_pacing", R.string.title_frame_pacing, R.string.summary_frame_pacing,
            R.array.video_frame_pacing_names, R.array.video_frame_pacing_values, "balanced")
        toggle("pref_low_latency_frame_balance", R.string.title_low_latency_frame_balance,
            R.string.summary_low_latency_frame_balance)
        toggle("checkbox_ultra_low_latency", R.string.title_checkbox_ultra_low_latency,
            R.string.summary_checkbox_ultra_low_latency)
        toggle("checkbox_enable_hdr", R.string.title_enable_hdr, R.string.summary_enable_hdr,
            requires = SettingRequirement.HDR10)
    }

    private fun networkRows() = rows(SettingSection.NETWORK_PRESETS, SettingGroup.NETWORK) {
        val presets = "checkbox_network_bitrate_presets"
        toggle(presets, R.string.title_network_bitrate_presets, R.string.summary_network_bitrate_presets)
        toggle("checkbox_network_preset_picker", R.string.title_network_preset_picker,
            R.string.summary_network_preset_picker, default = true, dependency = presets)
        text("edit_home_wifi_ssids", R.string.title_home_wifi, R.string.summary_home_wifi, "", dependency = presets)
        action("pref_add_current_wifi", R.string.title_add_current_wifi, R.string.summary_add_current_wifi,
            dependency = presets)
        // 0 means a quarter of the normal bitrate.
        slider("seekbar_metered_bitrate_kbps", R.string.title_seekbar_metered_bitrate,
            R.string.summary_seekbar_metered_bitrate, 0,
            SliderRange(0, 300000, step = 500, divisor = 1000, keyStep = 1000, manualMax = 1000000,
                unitRes = R.string.suffix_seekbar_bitrate_mbps))
        choice("list_data_warning_mb", R.string.title_data_warning, R.string.summary_data_warning,
            R.array.data_warning_names, R.array.data_warning_values, "1000")
    } + rows(SettingSection.NETWORK_PRESET_ASSIGN, SettingGroup.NETWORK) {
        val presets = "checkbox_network_bitrate_presets"
        action("pref_network_preset_0", R.string.title_network_preset_local,
            R.string.summary_network_preset_local, dependency = presets)
        action("pref_network_preset_1", R.string.title_network_preset_remote,
            R.string.summary_network_preset_remote, dependency = presets)
        action("pref_network_preset_2", R.string.title_network_preset_metered,
            R.string.summary_network_preset_metered, dependency = presets)
    }

    private fun displayRows() = rows(SettingSection.DISPLAY, SettingGroup.DISPLAY) {
        choice("list_video_scale_mode", R.string.title_video_scale_mode, R.string.summary_video_scale_mode,
            R.array.video_scale_mode_names, R.array.video_scale_mode_values, "fit")
        toggle("checkbox_auto_orientation", R.string.title_auto_orientation, R.string.summary_auto_orientation)
        toggle("checkbox_auto_invert_video_resolution", R.string.title_checkbox_auto_invert_video_resolution,
            R.string.summary_checkbox_auto_invert_video_resolution, default = true,
            dependency = "checkbox_auto_orientation")
        toggle("checkbox_enable_view_top_center", R.string.title_top_center_display,
            R.string.summary_top_center_display)
        toggle("checkbox_enforce_display_mode", R.string.title_checkbox_enforce_display_mode,
            R.string.summary_checkbox_enforce_display_mode)
        toggle("checkbox_enable_fullexdisplay", R.string.title_fullexdisplay_mode,
            R.string.summary_fullexdisplay_mode)
    } + rows(SettingSection.THREE_D, SettingGroup.DISPLAY) {
        choice("render_mode_list", R.string.title_render_mode, R.string.summary_render_mode,
            R.array.render_mode_names, R.array.render_mode_values, "0")
        slider("parallax_depth", R.string.title_render_mode_strength_title,
            R.string.title_render_mode_strength_description, 50, SliderRange(1, 100, unit = "%"))
        slider("convergence_ratio", R.string.title_render_mode_convergence_title,
            R.string.title_render_mode_convergence_description, 50, SliderRange(0, 100, unit = "%"))
        slider("balance_shift", R.string.title_render_mode_balance_shift_title,
            R.string.title_render_mode_balance_shift_description, 50, SliderRange(0, 100, unit = "%"))
    }

    private fun audioRows() = rows(SettingSection.AUDIO, SettingGroup.AUDIO) {
        choice("list_audio_config", R.string.title_audio_config_list, R.string.summary_audio_config_list,
            R.array.audio_config_names, R.array.audio_config_values, "2")
        toggle("checkbox_enable_audiofx", R.string.title_checkbox_enable_audiofx,
            R.string.summary_checkbox_enable_audiofx)
    }

    private fun controllerRows() = rows(SettingSection.GAMEPAD, SettingGroup.CONTROLLER) {
        slider("seekbar_deadzone", R.string.title_seekbar_deadzone, R.string.summary_seekbar_deadzone, 5,
            SliderRange(-20, 20, unitRes = R.string.suffix_seekbar_deadzone))
        toggle("checkbox_multi_controller", R.string.title_checkbox_multi_controller,
            R.string.summary_checkbox_multi_controller, default = true)
        toggle("checkbox_usb_driver", R.string.title_checkbox_xb1_driver, R.string.summary_checkbox_xb1_driver,
            default = true, requires = SettingRequirement.USB_HOST)
        toggle("checkbox_usb_bind_all", R.string.title_checkbox_usb_bind_all,
            R.string.summary_checkbox_usb_bind_all, dependency = "checkbox_usb_driver",
            requires = SettingRequirement.USB_HOST)
        toggle("checkbox_mouse_emulation", R.string.title_checkbox_mouse_emulation,
            R.string.summary_checkbox_mouse_emulation, default = true)
        choice("analog_scrolling", R.string.title_analog_scrolling, R.string.summary_analog_scrolling,
            R.array.analog_scrolling_names, R.array.analog_scrolling_values, "right",
            dependency = "checkbox_mouse_emulation")
        toggle("checkbox_flip_face_buttons", R.string.title_checkbox_flip_face_buttons,
            R.string.summary_checkbox_flip_face_buttons)
        toggle("checkbox_gamepad_touchpad_as_mouse", R.string.title_checkbox_gamepad_touchpad_as_mouse,
            R.string.summary_checkbox_gamepad_touchpad_as_mouse)
        // Off on Android 12, where reading a controller's sensors can crash (PreferenceConfiguration).
        toggle("checkbox_gamepad_motion_sensors", R.string.title_checkbox_gamepad_motion_sensors,
            R.string.summary_checkbox_gamepad_motion_sensors, requires = SettingRequirement.GAMEPAD_SENSORS,
            computed = { _, _ -> Build.VERSION.SDK_INT != Build.VERSION_CODES.S })
        choice("list_device_motion", R.string.title_device_motion, R.string.summary_device_motion,
            R.array.device_fallback_motion_names, R.array.device_fallback_values,
            requires = SettingRequirement.DEVICE_SENSORS,
            computed = { _, prefs -> PreferenceConfiguration.getDeviceMotionMode(prefs) })
        toggle("checkbox_enable_joyconfix", R.string.title_joyconfix, R.string.summary_joyconfix)
        toggle("checkbox_gamepad_enable_battery_report",
            R.string.title_checkbox_gamepad_enable_battery_report,
            R.string.summary_checkbox_gamepad_enable_battery_report, default = true)
        toggle("checkbox_enable_rumble", R.string.title_enable_rumble, R.string.summary_enable_rumble,
            default = true)
        choice("list_device_vibration", R.string.title_device_vibration, R.string.summary_device_vibration,
            R.array.device_fallback_vibration_names, R.array.device_fallback_values,
            dependency = "checkbox_enable_rumble", requires = SettingRequirement.VIBRATOR,
            computed = { _, prefs -> PreferenceConfiguration.getDeviceVibrationMode(prefs) })
        slider("seekbar_vibrate_fallback_strength", R.string.title_seekbar_vibrate_fallback_strength,
            R.string.summary_seekbar_vibrate_fallback_strength, 100,
            SliderRange(1, 200, unitRes = R.string.suffix_seekbar_vibrate_fallback_strength),
            dependency = "checkbox_enable_rumble", requires = SettingRequirement.AMPLITUDE_CONTROL)
    } + rows(SettingSection.GYRO_AIM, SettingGroup.CONTROLLER) {
        val gyro = SettingRequirement.GYROSCOPE
        choice("gyro_assist_mode", R.string.title_gyro_mode, R.string.summary_gyro_mode,
            R.array.gyro_mode_setting_names, R.array.gyro_mode_setting_values, "off", requires = gyro)
        choice("gyro_assist_activation", R.string.title_gyro_activation, R.string.summary_gyro_activation,
            R.array.gyro_activation_setting_names, R.array.gyro_activation_setting_values, "l2", requires = gyro)
        toggle("gyro_assist_toggle", R.string.gyro_each_press, R.string.summary_gyro_toggle, requires = gyro)
        slider("gyro_assist_sensitivity_x10", R.string.title_gyro_sensitivity, 0, 10,
            SliderRange(5, 100, divisor = 10, unitRes = R.string.suffix_gyro_sensitivity), requires = gyro)
        toggle("gyro_assist_invert_x", R.string.gyro_invert_x, R.string.summary_gyro_invert_x, requires = gyro)
        toggle("gyro_assist_invert_y", R.string.gyro_invert_y, R.string.summary_gyro_invert_y, requires = gyro)
        toggle("gyro_assist_high_performance", R.string.gyro_high_perf, R.string.gyro_high_perf_info,
            requires = gyro)
    }

    private fun inputRows() = rows(SettingSection.INPUT, SettingGroup.INPUT) {
        choice("mouse_mode_list", R.string.title_touchscreen_mode, R.string.summary_touchscreen_mode,
            R.array.mouse_mode_names, R.array.mouse_mode_values, "0")
        toggle("checkbox_remember_mouse_mode", R.string.title_checkbox_remember_mouse_mode,
            R.string.summary_checkbox_remember_mouse_mode, dependency = "checkbox_mouse_emulation")
        toggle("checkbox_mouse_local_cursor", R.string.title_checkbox_mouse_local_cursor,
            R.string.summary_checkbox_mouse_local_cursor)
        toggle("checkbox_multi_touch_gestures", R.string.title_checkbox_multi_touch_gestures,
            R.string.summary_checkbox_multi_touch_gestures)
        toggle("checkbox_mouse_nav_buttons", R.string.title_checkbox_mouse_nav_buttons,
            R.string.summary_checkbox_mouse_nav_buttons)
        toggle("checkbox_absolute_mouse_mode", R.string.title_checkbox_absolute_mouse_mode,
            R.string.summary_checkbox_absolute_mouse_mode, requires = SettingRequirement.ABSOLUTE_MOUSE)
        slider("seekbar_trackpad_sensitivity_x", R.string.title_trackpad_sensitivity_x,
            R.string.summary_trackpad_sensitivity_x, 100, SliderRange(-200, 200, step = 10, unit = "%"))
        slider("seekbar_trackpad_sensitivity_y", R.string.title_trackpad_sensitivity_y,
            R.string.summary_trackpad_sensitivity_y, 100, SliderRange(-200, 200, step = 10, unit = "%"))
        toggle("checkbox_trackpad_drag_drop_vibration", R.string.title_trackpad_drag_drop_vibration,
            R.string.summary_trackpad_drag_drop_vibration)
        slider("seekbar_trackpad_drag_drop_threshold", R.string.title_trackpad_drag_drop_threshold,
            R.string.summary_trackpad_drag_drop_threshold, 250, SliderRange(0, 2000, unit = "ms"))
        toggle("checkbox_trackpad_swap_axis", R.string.title_trackpad_swap_axis,
            R.string.summary_trackpad_swap_axis)
        toggle("checkbox_force_qwerty", R.string.title_checkbox_force_qwerty,
            R.string.summary_checkbox_force_qwerty, default = true)
        toggle("checkbox_back_as_meta", R.string.title_checkbox_back_as_meta, R.string.summary_back_as_meta)
        toggle("checkbox_right_alt_as_meta", R.string.title_checkbox_right_alt_as_meta,
            R.string.summary_right_alt_as_meta)
        toggle("checkbox_back_as_guide", R.string.title_back_as_guide, R.string.summary_back_as_guide)
        toggle("checkbox_ignore_synth_events", R.string.title_checkbox_ignore_synth_events,
            R.string.summary_ignore_synth_events)
        toggle("checkbox_enable_commit_text", R.string.title_enable_commit_text,
            R.string.summary_enable_commit_text)
    }

    private fun hostAndGeneralRows() = rows(SettingSection.HOST, SettingGroup.ADVANCED) {
        toggle("checkbox_host_audio", R.string.title_checkbox_host_audio, R.string.summary_checkbox_host_audio,
            group = SettingGroup.AUDIO)
    } + rows(SettingSection.GENERAL, SettingGroup.INPUT) {
        toggle("checkbox_smart_clipboard_sync", R.string.title_smart_clipboard_sync,
            R.string.summary_smart_clipboard_sync)
        toggle("checkbox_smart_clipboard_sync_toast", R.string.title_smart_clipboard_sync_toast,
            R.string.summary_smart_clipboard_sync_toast, default = true)
        toggle("checkbox_hide_clipboard_content", R.string.title_hide_clipboard_content,
            R.string.summary_hide_clipboard_content, default = true)
    }

    private fun uiRows() = rows(SettingSection.UI, SettingGroup.DISPLAY) {
        val input = SettingGroup.INPUT
        choice("list_app_theme", R.string.app_theme_title, R.string.app_theme_summary,
            R.array.app_theme_names, R.array.app_theme_values, "dark")
        slider(GlassLook.PREF, R.string.title_glass_clarity, R.string.summary_glass_clarity,
            GlassLook.DEFAULT, SliderRange(0, 100, step = 5, unit = "%"))
        toggle(WallpaperState.PREF_MOTION, R.string.title_wallpaper_motion, R.string.summary_wallpaper_motion,
            default = true)
        // Of the device, as the one before: no PC or app has its own
        choice(PreferenceConfiguration.STREAM_MENU_LOOK, R.string.title_stream_menu_look, R.string.summary_stream_menu_look,
            R.array.stream_menu_look_names, R.array.stream_menu_look_values, "liquid", requires = SettingRequirement.STREAM_GLASS)
        toggle("checkbox_resume_without_confirm", R.string.title_checkbox_resume_without_confirm,
            R.string.summary_checkbox_resume_without_confirm)
        toggle("checkbox_enable_quit_dialog", R.string.title_quit_dialog, R.string.summary_quit_dialog,
            default = true)
        toggle("checkbox_swipe_menu", R.string.title_swipe_menu, R.string.summary_swipe_menu,
            default = true, dependency = "checkbox_enable_quit_dialog")
        toggle("checkbox_confirm_quit", R.string.title_confirm_quit, R.string.summary_confirm_quit,
            default = true)
        toggle("checkbox_enable_floating_button", R.string.title_floating_button,
            R.string.summary_floating_button, dependency = "checkbox_enable_quit_dialog")
        slider("seekbar_floating_button_opacity", R.string.title_floating_button_opacity,
            R.string.summary_floating_button_opacity, 70, SliderRange(15, 100, step = 5, unit = "%"),
            dependency = "checkbox_enable_floating_button")
        toggle("checkbox_full_screen", R.string.title_checkbox_full_screen,
            R.string.summary_checkbox_full_screen, default = true)
        slider("seekbar_keyboard_axi_opacity", R.string.title_keyboard_opacity, R.string.summary_osc_opacity,
            90, SliderRange(0, 100, unit = "%"), group = input)
        toggle("onscreen_keyboard_autofit", R.string.title_onscreen_keyboard_autofit,
            R.string.summary_onscreen_keyboard_autofit, group = input)
        slider("seekbar_onscreen_keyboard_height", R.string.title_onscreen_keyboard_height,
            R.string.summary_onscreen_keyboard_height, 200, SliderRange(150, 400, step = 10, unit = "dp"),
            dependency = "onscreen_keyboard_autofit", group = input)
        slider("seekbar_onscreen_keyboard_width", R.string.title_onscreen_keyboard_width,
            R.string.summary_onscreen_keyboard_width, 1000, SliderRange(150, 1000, step = 10, unit = "dp"),
            dependency = "onscreen_keyboard_autofit", group = input)
        choice("list_onscreen_keyboard_align_mode", R.string.title_onscreen_keyboard_align_mode,
            R.string.summary_onscreen_keyboard_align_mode, R.array.onscreen_keyboard_align_modes,
            R.array.onscreen_keyboard_align_values, "center", group = input)
        toggle("checkbox_enable_sticky_modifier_key_virtual_keyboard",
            R.string.title_checkbox_enable_sticky_modifier_key_virtual_keyboard,
            R.string.summary_checkbox_enable_sticky_modifier_key_virtual_keyboard, default = true, group = input)
        toggle("checkbox_disable_warnings", R.string.title_checkbox_disable_warnings,
            R.string.summary_checkbox_disable_warnings)
        toggle("checkbox_show_overlay_zoom_toggle_button", R.string.title_show_overlay_zoom_toggle_button,
            R.string.summary_show_overlay_zoom_toggle_button)
        toggle("checkbox_remember_zoom_pan", R.string.title_checkbox_remember_zoom_pan,
            R.string.summary_checkbox_remember_zoom_pan)
        toggle("checkbox_enable_post_stream_toast", R.string.title_enable_post_stream_toast,
            R.string.summary_enable_post_stream_toast)
        toggle("checkbox_small_icon_mode", R.string.title_checkbox_small_icon_mode,
            R.string.summary_checkbox_small_icon_mode,
            computed = { context, _ -> PreferenceConfiguration.getDefaultSmallMode(context) })
        toggle("checkbox_enable_pip", R.string.title_checkbox_enable_pip, R.string.summary_checkbox_enable_pip,
            requires = SettingRequirement.PICTURE_IN_PICTURE)
    }

    private fun trackpadRows() = rows(SettingSection.VIRTUAL_TRACKPAD, SettingGroup.INPUT) {
        val sensitivity = "checkbox_enable_touch_sensitivity"
        val range = SliderRange(10, 300, step = 10, unit = "%")
        toggle(sensitivity, R.string.title_touch_sensitivity, R.string.summary_touch_sensitivity)
        toggle("checkbox_enable_global_touch_sensitivity", R.string.title_global_touch_sensitivity,
            R.string.summary_global_touch_sensitivity, dependency = sensitivity)
        toggle("checkbox_enable_touch_sensitivity_rotation_auto", R.string.title_auto_touch_sensitivity,
            R.string.summary_auto_touch_sensitivity, default = true, dependency = sensitivity)
        slider("seekbar_touch_sensitivity_opacity_x", R.string.title_touch_sensitivity_x,
            R.string.summary_touch_sensitivity_x, 100, range, dependency = sensitivity)
        slider("seekbar_touch_sensitivity_opacity_y", R.string.title_touch_sensitivity_y,
            R.string.summary_touch_sensitivity_y, 100, range, dependency = sensitivity)
        slider("seekbar_touchpad_sensitivity_opacity", R.string.title_touchpad_sensitivity_x,
            R.string.summary_touchpad_sensitivity_x, 100, range)
        slider("seekbar_touchpad_sensitivity_y_opacity", R.string.title_touchpad_sensitivity_y,
            R.string.summary_touchpad_sensitivity_y, 100, range)
        list += SettingSpec(
            "trackpad_speed_steps", SettingKind.TRACKPAD_STEPS, section, group,
            R.string.title_trackpad_speed_steps,
            default = PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS,
        )
    }

    private fun perfRows() = rows(SettingSection.PERF_MONITOR, SettingGroup.PERF) {
        val overlay = "checkbox_enable_perf_overlay"
        toggle(overlay, R.string.title_enable_perf_overlay, R.string.summary_enable_perf_overlay)
        toggle("checkbox_enable_perf_overlay_lite", R.string.title_checkbox_enable_perf_overlay_lite,
            R.string.summary_checkbox_enable_perf_overlay_lite, dependency = overlay)
        toggle("checkbox_enable_perf_overlay_lite_dialog",
            R.string.title_checkbox_enable_perf_overlay_lite_dialog,
            R.string.summary_checkbox_enable_perf_overlay_lite_dialog,
            dependency = "checkbox_enable_perf_overlay_lite")
        toggle("checkbox_enable_perf_overlay_bottom", R.string.title_checkbox_enable_perf_overlay_bottom,
            R.string.summary_checkbox_enable_perf_overlay_bottom, dependency = overlay)
        toggle("checkbox_enable_perf_logging", R.string.title_checkbox_enable_perf_logging,
            R.string.summary_checkbox_enable_perf_logging, dependency = overlay)
        action("share_performance_logs", R.string.title_share_performance_logs_button,
            R.string.summary_share_performance_logs, dependency = "checkbox_enable_perf_logging")
        link("option_view_shared_pref_logs", R.string.title_performance_link, R.string.summary_performance_link,
            url = "https://github.com/ClassicOldSong/moonlight-android/wiki/Performance-Statistics-Collection")
    }

    private fun advancedRows() = rows(SettingSection.ADVANCED, SettingGroup.VIDEO) {
        choice("video_format", R.string.title_video_format, R.string.summary_video_format,
            R.array.video_format_names, R.array.video_format_values, "auto")
        toggle("checkbox_unlock_fps", R.string.title_unlock_fps, R.string.summary_unlock_fps)
        toggle("checkbox_reduce_refresh_rate", R.string.title_checkbox_reduce_refresh_rate,
            R.string.summary_checkbox_reduce_refresh_rate, group = SettingGroup.ADVANCED)
        toggle("checkbox_full_range", R.string.title_full_range, R.string.summary_full_range,
            group = SettingGroup.ADVANCED)
        toggle("checkbox_prevent_packet_loss", R.string.title_prevent_packet_loss,
            R.string.summary_prevent_packet_loss, group = SettingGroup.NETWORK)
    }

    private fun miscRows() = rows(SettingSection.MISC, SettingGroup.ADVANCED) {
        val input = SettingGroup.INPUT
        choice("list_languages", R.string.title_language_list, R.string.summary_language_list,
            R.array.language_names, R.array.language_values, "default", group = SettingGroup.DISPLAY)
        toggle("checkbox_confirm_pc_power", R.string.title_confirm_pc_power, R.string.summary_confirm_pc_power)
        toggle("checkbox_enable_clear_default_special_button", R.string.title_clear_default_special_button,
            R.string.summary_clear_default_special_button, group = input)
        action("import_special_button_file", R.string.title_import_special_button,
            R.string.summary_import_special_button, group = input)
        list += SettingSpec(
            "option_help_custom_keys", SettingKind.LINK, section, input,
            R.string.title_special_key_help, R.string.summary_special_key_help,
            url = "https://github.com/ClassicOldSong/moonlight-android/wiki/Custom-Special-Keys",
        )
        action("pref_debug_info", R.string.title_debug_info, R.string.summary_debug_info)
        toggle("checkbox_ui_debug_log", R.string.title_ui_debug_log, R.string.summary_ui_debug_log)
        link("option_software_release", R.string.title_software_update, R.string.summary_software_update,
            urlRes = R.string.software_release_url)
        link("option_follow_update", R.string.title_follow_update, R.string.summary_follow_update,
            urlRes = R.string.obtainium_app_url)
    }
}
