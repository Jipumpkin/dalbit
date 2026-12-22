package com.limelight.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.PreferenceManager;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.ui.settings.PresetChoices;
import com.limelight.ui.settings.PresetPickDialogKt;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Detects the network (LAN / WAN / mobile data) and lets the user pick one of the settings
 * profiles tagged for that network before a stream starts.
 */
public class NetworkPresetPicker {
    private static final String LAST_PRESET_PREFS = "NetworkPresetLast";
    // The preset chosen on the app list for the next connection: "presetUuid|network" per PC
    private static final String NEXT_PRESET_PREFS = "NetworkPresetNext";
    // Above this round-trip time the lowest-bitrate preset is recommended on WAN / mobile data
    private static final int POOR_RTT_MS = 80;

    public interface StartCallback {
        void start(Bundle gameExtras);
    }

    public static boolean isEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, false);
    }

    private static boolean isPickerEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PreferenceConfiguration.NETWORK_PRESET_PICKER_PREF_STRING, true);
    }

    /** Uses this preset for the next connection to the PC on this network, without asking. */
    public static void setNextPreset(Context context, String pcUuid, int network, String presetUuid) {
        if (pcUuid == null) return;
        context.getSharedPreferences(NEXT_PRESET_PREFS, 0).edit()
                .putString(pcUuid, presetUuid + "|" + network).apply();
    }

    /** The preset chosen for the next connection on this network, or null. */
    public static String getNextPreset(Context context, String pcUuid, int network) {
        if (pcUuid == null) return null;
        String next = context.getSharedPreferences(NEXT_PRESET_PREFS, 0).getString(pcUuid, null);
        if (next == null) return null;
        String[] parts = next.split("\\|", -1);
        return parts.length == 2 && String.valueOf(network).equals(parts[1]) ? parts[0] : null;
    }

    private static void clearNextPreset(Context context, String pcUuid) {
        context.getSharedPreferences(NEXT_PRESET_PREFS, 0).edit().remove(pcUuid).apply();
    }

    public static String getNetworkName(Context context, int networkProfile) {
        switch (networkProfile) {
            case NetworkProfileDetector.PROFILE_LOCAL:
                return context.getString(R.string.network_profile_local);
            case NetworkProfileDetector.PROFILE_METERED:
                return context.getString(R.string.network_profile_metered);
            default:
                return context.getString(R.string.network_profile_remote);
        }
    }

    /**
     * Effective stream settings of a preset (the main settings with the preset applied).
     */
    public static PreferenceConfiguration readPresetConfig(Context context, SettingsProfile preset) {
        return PreferenceConfiguration.readPreferences(context,
                ProfilesManager.getInstance().getOverlayingSharedPreferences(context, preset));
    }

    /**
     * Short description such as "20 Mbps · 720p · 60 FPS".
     */
    public static String describe(Context context, SettingsProfile preset) {
        PreferenceConfiguration config = readPresetConfig(context, preset);
        return context.getString(R.string.network_preset_description,
                config.bitrate / 1000f, config.height, Math.round(config.fps));
    }

    public static void pick(final Activity parent, final NvApp app, final ComputerDetails computer,
                            final StartCallback callback) {
        // The address can still be unknown right after the PC list loads
        final String host = computer.activeAddress != null ? computer.activeAddress.address : null;
        final int port = computer.activeAddress != null ? computer.activeAddress.port : 0;
        new Thread(() -> {
            final int network = NetworkProfileDetector.detect(parent, host);
            final int rtt = host != null && network != NetworkProfileDetector.PROFILE_LOCAL ? measureRtt(host, port) : -1;
            parent.runOnUiThread(() -> {
                if (parent.isFinishing()) {
                    return;
                }
                choose(parent, app, computer, network, rtt, callback);
            });
        }).start();
    }

    /**
     * Median TCP connect time to the host in ms, or -1 if it can't be measured.
     */
    private static int measureRtt(String host, int port) {
        try {
            String name = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
            InetAddress address = InetAddress.getByName(name);
            long[] samples = new long[3];
            for (int i = 0; i < samples.length; i++) {
                try (Socket socket = new Socket()) {
                    long start = System.nanoTime();
                    socket.connect(new InetSocketAddress(address, port), 1500);
                    samples[i] = (System.nanoTime() - start) / 1000000;
                }
            }
            Arrays.sort(samples);
            return (int) samples[1];
        } catch (Exception e) {
            return -1;
        }
    }

    private static void choose(final Activity parent, NvApp app, final ComputerDetails computer,
                               final int network, int rtt, final StartCallback callback) {
        ProfilesManager mgr = ProfilesManager.getInstance();
        if (!com.limelight.profiles.SettingsLayers.of(parent).presetsEnabled(computer.uuid)) {
            // Display presets are off for this PC: its own and the app's settings decide
            start(parent, computer, network, null, callback);
            return;
        }
        // The PC's own preset list, or the shared one
        final List<SettingsProfile> presets = mgr.getPresetsForNetwork(computer.uuid, network);
        final SettingsProfile def = mgr.getDefaultPresetForNetwork(computer.uuid, network);

        // Chosen on the app list for this connection: used once, without asking
        String next = getNextPreset(parent, computer.uuid, network);
        if (next != null) {
            clearNextPreset(parent, computer.uuid);
            for (SettingsProfile p : presets) {
                if (p.getUuid().toString().equals(next)) {
                    start(parent, computer, network, p, callback);
                    return;
                }
            }
        }

        // Resuming a running app on the same network: keep the previous preset so the
        // host's (virtual) display mode doesn't change underneath the running app.
        boolean resuming = computer.runningGameId != 0 && computer.runningGameId == app.getAppId();
        if (resuming && computer.uuid != null) {
            String last = parent.getSharedPreferences(LAST_PRESET_PREFS, 0).getString(computer.uuid, null);
            if (last != null) {
                String[] parts = last.split("\\|", -1);
                if (parts.length == 2 && String.valueOf(network).equals(parts[1])) {
                    SettingsProfile lastPreset = parseProfile(parts[0]);
                    if (lastPreset != null || parts[0].isEmpty()) {
                        start(parent, computer, network, lastPreset, callback);
                        return;
                    }
                }
                else if (presets.size() > 1) {
                    Toast.makeText(parent, R.string.network_preset_resume_warning, Toast.LENGTH_LONG).show();
                }
            }
        }

        if (presets.isEmpty()) {
            // No presets for this network: use the regular settings
            start(parent, computer, network, null, callback);
            return;
        }
        if (presets.size() == 1 || !isPickerEnabled(parent)) {
            start(parent, computer, network, def != null ? def : presets.get(0), callback);
            return;
        }

        // On a slow connection, recommend the lowest-bitrate preset
        SettingsProfile recommended = null;
        if (rtt > POOR_RTT_MS) {
            int lowest = Integer.MAX_VALUE;
            for (SettingsProfile p : presets) {
                int bitrate = readPresetConfig(parent, p).bitrate;
                if (bitrate < lowest) {
                    lowest = bitrate;
                    recommended = p;
                }
            }
        }
        final SettingsProfile target = recommended != null ? recommended : def;
        String connection = computer.name != null ? app.getAppName() + " · " + computer.name : app.getAppName();
        PresetPickDialogKt.showPresetPicker(parent,
                new PresetChoices(network, connection, rtt, rtt > POOR_RTT_MS, presets, def, recommended, target),
                preset -> start(parent, computer, network, preset, callback));
    }

    private static SettingsProfile parseProfile(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        try {
            return ProfilesManager.getInstance().getProfile(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Remembers the preset used for a host, so resuming keeps the same display mode.
     */
    public static void saveLastPreset(Context context, String pcUuid, SettingsProfile preset, int network) {
        if (pcUuid == null) {
            return;
        }
        String presetId = preset != null ? preset.getUuid().toString() : "";
        SharedPreferences.Editor editor = context.getSharedPreferences(LAST_PRESET_PREFS, 0).edit();
        editor.putString(pcUuid, presetId + "|" + network).apply();
    }

    private static void start(Activity parent, ComputerDetails computer, int network,
                              SettingsProfile preset, StartCallback callback) {
        saveLastPreset(parent, computer.uuid, preset, network);

        Bundle extras = new Bundle();
        extras.putInt(Game.EXTRA_NETWORK_PROFILE, network);
        if (preset != null) {
            extras.putString(Game.EXTRA_NETWORK_PRESET, preset.getUuid().toString());
        }
        callback.start(extras);
    }
}
