package com.limelight.preferences;

import com.limelight.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Longer explanations for settings that need more than a summary line, shown behind the row's info
 * icon.
 */
public final class PreferenceDetails {
    private static final Map<String, Integer> DETAILS = new HashMap<>();
    // Settings the host app (Vibepollo / Apollo) can also set; its value wins over the client's
    private static final Map<String, Integer> HOST_SETTINGS = new HashMap<>();

    private PreferenceDetails() {}

    /** The long explanation of a setting, or 0. */
    public static int detailOf(String key) {
        Integer detail = DETAILS.get(key);
        return detail != null ? detail : 0;
    }

    /** What the host app may set instead (for host_setting_message), or 0. */
    public static int hostSettingOf(String key) {
        Integer detail = HOST_SETTINGS.get(key);
        return detail != null ? detail : 0;
    }

    static {
        // Video
        DETAILS.put("list_resolution", R.string.detail_resolution);
        DETAILS.put("edit_diy_w_h", R.string.detail_custom_resolution);
        DETAILS.put("list_fps", R.string.detail_fps);
        DETAILS.put("custom_refresh_rate", R.string.detail_custom_refresh_rate);
        DETAILS.put("seekbar_bitrate_kbps", R.string.detail_bitrate);
        DETAILS.put("checkbox_network_bitrate_presets", R.string.detail_network_presets);
        DETAILS.put("seekbar_metered_bitrate_kbps", R.string.detail_metered_bitrate);
        DETAILS.put("checkbox_auto_bitrate", R.string.detail_auto_bitrate);
        DETAILS.put("frame_pacing", R.string.detail_frame_pacing);
        DETAILS.put("pref_low_latency_frame_balance", R.string.detail_lfr);
        DETAILS.put("checkbox_ultra_low_latency", R.string.detail_ultra_low_latency);
        DETAILS.put("checkbox_use_virtual_display", R.string.detail_virtual_display);
        DETAILS.put("seekbar_resolution_scale_factor", R.string.detail_resolution_scale);
        DETAILS.put("list_video_scale_mode", R.string.detail_video_scale_mode);
        DETAILS.put("checkbox_enforce_display_mode", R.string.detail_enforce_display_mode);
        DETAILS.put("checkbox_enable_hdr", R.string.detail_hdr);
        DETAILS.put("checkbox_enable_fullexdisplay", R.string.detail_full_external_display);
        DETAILS.put("checkbox_enable_audiofx", R.string.detail_audiofx);
        DETAILS.put(com.limelight.ui.glass.GlassLook.PREF, R.string.detail_glass_clarity);
        DETAILS.put(PreferenceConfiguration.STREAM_MENU_LOOK, R.string.detail_stream_menu_look);
        // Controller
        DETAILS.put("checkbox_usb_driver", R.string.detail_usb_driver);
        DETAILS.put("checkbox_usb_bind_all", R.string.detail_usb_bind_all);
        DETAILS.put("checkbox_gamepad_touchpad_as_mouse", R.string.detail_gamepad_touchpad_as_mouse);
        DETAILS.put("checkbox_gamepad_motion_sensors", R.string.detail_gamepad_motion_sensors);
        DETAILS.put("list_device_motion", R.string.detail_device_motion);
        DETAILS.put("list_device_vibration", R.string.detail_device_vibration);
        // Input
        DETAILS.put("mouse_mode_list", R.string.detail_touch_mode);
        DETAILS.put("checkbox_absolute_mouse_mode", R.string.detail_absolute_mouse_mode);
        DETAILS.put("checkbox_smart_clipboard_sync", R.string.detail_smart_clipboard);
        DETAILS.put("seekbar_trackpad_sensitivity_x", R.string.detail_sensitivity);
        DETAILS.put("checkbox_enable_touch_sensitivity", R.string.detail_sensitivity);
        DETAILS.put("seekbar_touchpad_sensitivity_opacity", R.string.detail_sensitivity);
        // Advanced
        DETAILS.put("video_format", R.string.detail_video_format);
        DETAILS.put("checkbox_unlock_fps", R.string.detail_unlock_fps);
        DETAILS.put("checkbox_reduce_refresh_rate", R.string.detail_reduce_refresh_rate);
        DETAILS.put("checkbox_full_range", R.string.detail_full_range);
        DETAILS.put("checkbox_prevent_packet_loss", R.string.detail_prevent_packet_loss);

        HOST_SETTINGS.put("list_resolution", R.string.host_setting_resolution);
        HOST_SETTINGS.put("edit_diy_w_h", R.string.host_setting_resolution);
        HOST_SETTINGS.put("seekbar_resolution_scale_factor", R.string.host_setting_resolution);
        HOST_SETTINGS.put("list_fps", R.string.host_setting_fps);
        HOST_SETTINGS.put("custom_refresh_rate", R.string.host_setting_fps);
        HOST_SETTINGS.put("seekbar_bitrate_kbps", R.string.host_setting_bitrate);
        HOST_SETTINGS.put("checkbox_auto_bitrate", R.string.host_setting_bitrate);
        HOST_SETTINGS.put("checkbox_use_virtual_display", R.string.host_setting_virtual_display);
        HOST_SETTINGS.put("checkbox_enable_hdr", R.string.host_setting_hdr);
        HOST_SETTINGS.put("list_audio_config", R.string.host_setting_audio);
        HOST_SETTINGS.put("checkbox_host_audio", R.string.host_setting_audio);
        HOST_SETTINGS.put("video_format", R.string.host_setting_codec);
        HOST_SETTINGS.put("checkbox_smart_clipboard_sync", R.string.host_setting_clipboard);
        HOST_SETTINGS.put("checkbox_gamepad_motion_sensors", R.string.host_setting_gamepad);
        HOST_SETTINGS.put("checkbox_gamepad_touchpad_as_mouse", R.string.host_setting_gamepad);
    }
}
