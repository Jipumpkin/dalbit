package com.limelight.profiles;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Which settings each kind of profile can hold. A network profile holds what depends on the
 * connection (bandwidth, latency); a usage profile holds what depends on what the stream is
 * used for (game, remote monitor, virtual desktop). The two lists never share a key, so
 * applying both never needs a rule for which one wins. Every other setting belongs to the
 * device and only comes from the main settings. See PROFILES_DESIGN.md.
 */
public final class ProfileKeys {
    private ProfileKeys() {}

    public static final Set<String> NETWORK = set(
            "list_resolution",
            "edit_diy_w_h",
            "list_fps",
            "custom_refresh_rate",
            "seekbar_bitrate_kbps",
            "checkbox_auto_bitrate",
            "video_format",
            "frame_pacing",
            "pref_low_latency_frame_balance",
            "checkbox_ultra_low_latency",
            "checkbox_prevent_packet_loss");

    public static final Set<String> USAGE = set(
            // On-screen UI
            "checkbox_enable_floating_button",
            "seekbar_floating_button_opacity",
            "checkbox_show_overlay_zoom_toggle_button",
            "checkbox_enable_perf_overlay",
            "checkbox_enable_perf_overlay_lite",
            "checkbox_enable_perf_overlay_lite_dialog",
            "checkbox_enable_perf_overlay_bottom",
            // Screen layout
            "checkbox_use_virtual_display",
            "seekbar_resolution_scale_factor",
            "list_video_scale_mode",
            "checkbox_remember_zoom_pan",
            // Touch
            "mouse_mode_list",
            "checkbox_remember_mouse_mode",
            "checkbox_multi_touch_gestures",
            "checkbox_absolute_mouse_mode",
            "checkbox_mouse_local_cursor",
            "checkbox_enable_touch_sensitivity",
            "checkbox_enable_global_touch_sensitivity",
            "checkbox_enable_touch_sensitivity_rotation_auto",
            "seekbar_touch_sensitivity_opacity_x",
            "seekbar_touch_sensitivity_opacity_y",
            "seekbar_touchpad_sensitivity_opacity",
            "seekbar_touchpad_sensitivity_y_opacity",
            // Controllers used as something else
            "checkbox_mouse_emulation",
            "analog_scrolling",
            "checkbox_gamepad_touchpad_as_mouse",
            "list_device_motion",
            // Work helpers
            "checkbox_smart_clipboard_sync",
            "checkbox_smart_clipboard_sync_toast",
            "checkbox_enable_sticky_modifier_key_virtual_keyboard",
            // What the PC does
            "checkbox_enable_sops",
            "checkbox_host_audio",
            // Control Deck: on or off, its glass, and which of its profiles
            "checkbox_enable_crown",
            "list_deck_glass",
            "current_config_id");

    public static Set<String> forKind(int kind) {
        return kind == SettingsProfile.KIND_USAGE ? USAGE : NETWORK;
    }

    private static Set<String> set(String... keys) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(keys)));
    }
}
