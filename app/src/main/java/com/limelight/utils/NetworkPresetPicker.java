package com.limelight.utils;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import com.limelight.ui.DeckDialog;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.preference.PreferenceManager;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;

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
    private static final int AUTO_SELECT_SECONDS = 5;
    // Above this round-trip time the lowest-bitrate preset is recommended on WAN / mobile data
    private static final int POOR_RTT_MS = 80;

    private interface PresetLauncher {
        void accept(SettingsProfile preset);
    }

    public interface StartCallback {
        void start(Bundle gameExtras);
    }

    public static boolean isEnabled(Context context) {
        // A forced profile is used on every network instead of the presets
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, false)
                && ProfilesManager.getInstance().getForced() == null;
    }

    private static boolean isPickerEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PreferenceConfiguration.NETWORK_PRESET_PICKER_PREF_STRING, true);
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
        final List<SettingsProfile> presets = mgr.getPresetsForNetwork(network);
        final SettingsProfile def = mgr.getDefaultPresetForNetwork(network);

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
        final int targetLabel = recommended != null && recommended != def ?
                R.string.network_preset_connect_recommended : R.string.network_preset_connect_default;

        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] started = {false};
        final AlertDialog[] dialogRef = new AlertDialog[1];
        // The settings preset can be changed here too: it starts as the app's own
        final SettingsProfile[] settingsPreset = {ServerHelper.presetFor(computer, app)};
        final PresetLauncher launch = preset -> {
            if (started[0]) return;
            started[0] = true;
            handler.removeCallbacksAndMessages(null);
            if (dialogRef[0] != null && dialogRef[0].isShowing()) dialogRef[0].dismiss();
            start(parent, computer, network, preset, settingsPreset[0] != null
                    ? settingsPreset[0].getUuid().toString() : "", callback);
        };
        // Choosing a settings preset stops the countdown: the user is making a choice
        final Runnable stopCountdown = () -> {
            handler.removeCallbacksAndMessages(null);
            Button positive = dialogRef[0] != null ? dialogRef[0].getButton(AlertDialog.BUTTON_POSITIVE) : null;
            if (positive != null && target != null) {
                positive.setText(parent.getString(R.string.network_preset_connect_now));
            }
        };

        int color = networkColor(parent, network);
        AlertDialog.Builder builder = new AlertDialog.Builder(parent)
                .setCustomTitle(buildHeader(parent, network, color, rtt))
                .setView(buildList(parent, presets, def, recommended, target, color, launch,
                        settingsPreset, stopCountdown))
                .setNegativeButton(R.string.cancel, null);
        if (target != null) {
            builder.setPositiveButton(parent.getString(targetLabel, AUTO_SELECT_SECONDS),
                    (dialog, which) -> launch.accept(target));
        }

        final AlertDialog dialog = builder.create();
        dialogRef[0] = dialog;
        dialog.setOnDismissListener(d -> handler.removeCallbacksAndMessages(null));
        dialog.show();
        // Same size, inset and grey Cancel as every dialog; the positive one is filled below
        DialogButtonStyle.restyle(dialog);
        Button positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (positiveButton != null) {
            // Filled in the network's colour, like the highlighted default row above
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(color);
            float density = parent.getResources().getDisplayMetrics().density;
            fill.setCornerRadius(12 * density);
            // Same shape and bottom gap as the other dialog buttons (deck_dialog_primary_button_bg)
            positiveButton.setBackground(new android.graphics.drawable.InsetDrawable(new RippleDrawable(
                    ColorStateList.valueOf(0x33000000), fill, null), 0, 0, 0, Math.round(8 * density)));
            // The button is a MaterialButton under this theme: drop its violet tint or it covers the fill
            positiveButton.setBackgroundTintList(null);
            positiveButton.setTextColor(androidx.core.content.ContextCompat.getColor(parent, R.color.crown_on_accent));
            // Its label is long ("Default profile (5)"): more room on the sides
            int side = Math.round(28 * density);
            positiveButton.setPadding(side, 0, side, Math.round(8 * density));
        }

        if (target != null) {
            final int[] remaining = {AUTO_SELECT_SECONDS};
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (started[0] || !dialog.isShowing()) {
                        return;
                    }
                    remaining[0]--;
                    Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                    if (remaining[0] <= 0) {
                        launch.accept(target);
                        return;
                    }
                    if (positive != null) {
                        positive.setText(parent.getString(targetLabel, remaining[0]));
                    }
                    handler.postDelayed(this, 1000);
                }
            }, 1000);
        }
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static int networkColor(Context context, int network) {
        int res;
        switch (network) {
            case NetworkProfileDetector.PROFILE_LOCAL: res = R.color.profileGroupLocal; break;
            case NetworkProfileDetector.PROFILE_METERED: res = R.color.profileGroupMetered; break;
            default: res = R.color.profileGroupRemote; break;
        }
        return androidx.core.content.ContextCompat.getColor(context, res);
    }

    private static int networkIcon(int network) {
        switch (network) {
            case NetworkProfileDetector.PROFILE_LOCAL: return R.drawable.ic_net_local;
            case NetworkProfileDetector.PROFILE_METERED: return R.drawable.ic_net_metered;
            default: return R.drawable.ic_net_remote;
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * Title with the icon and color of the network, and the measured response time.
     */
    private static View buildHeader(Context context, int network, int color, int rtt) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(context, 24), dp(context, 22), dp(context, 24), dp(context, 8));

        ImageView icon = new ImageView(context);
        icon.setImageResource(networkIcon(network));
        icon.setColorFilter(color);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setShape(GradientDrawable.OVAL);
        iconBg.setColor(withAlpha(color, 40));
        icon.setBackground(iconBg);
        int pad = dp(context, 9);
        icon.setPadding(pad, pad, pad, pad);
        header.addView(icon, new LinearLayout.LayoutParams(dp(context, 42), dp(context, 42)));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(context, 14), 0, 0, 0);
        TextView title = new TextView(context);
        title.setText(context.getString(R.string.network_preset_picker_title, getNetworkName(context, network)));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(primaryText(context));
        texts.addView(title);
        if (rtt >= 0) {
            TextView sub = new TextView(context);
            sub.setText(context.getString(R.string.network_preset_rtt, rtt));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sub.setTextColor(withAlpha(primaryText(context), 0xB3));
            texts.addView(sub);
        }
        header.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    private static int primaryText(Context context) {
        android.content.res.TypedArray a = context.obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary});
        int color = a.getColor(0, 0xFFFFFFFF);
        a.recycle();
        return color;
    }

    /**
     * The presets in one rounded card like the settings, the one connected automatically
     * highlighted in the network color, then "no preset" on its own below.
     */
    private static View buildList(Context context, List<SettingsProfile> presets, SettingsProfile def,
                                  SettingsProfile recommended, SettingsProfile target, int color,
                                  PresetLauncher launch, SettingsProfile[] settingsPreset,
                                  Runnable onSettingsPresetChange) {
        int text = primaryText(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 20), dp(context, 8), dp(context, 20), dp(context, 4));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(context, 16));
        cardBg.setColor(withAlpha(text, 20));
        card.setBackground(cardBg);
        card.setClipToOutline(true);

        for (int i = 0; i < presets.size(); i++) {
            final SettingsProfile p = presets.get(i);
            if (i > 0) {
                View divider = new View(context);
                divider.setBackgroundColor(withAlpha(text, 22));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, dp(context, 0.5f)));
                lp.setMargins(dp(context, 16), 0, dp(context, 16), 0);
                card.addView(divider, lp);
            }

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(context, 16), dp(context, 13), dp(context, 16), dp(context, 13));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(color, 60)),
                    p == target ? new ColorDrawable(withAlpha(color, 46)) : null,
                    new ColorDrawable(0xFFFFFFFF)));
            row.setOnClickListener(v -> launch.accept(p));

            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = new TextView(context);
            name.setText(p.getName());
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            name.setTextColor(text);
            if (p == target) name.setTypeface(Typeface.DEFAULT_BOLD);
            if (p == def) {
                android.graphics.drawable.Drawable star = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_star);
                if (star != null) {
                    star = star.mutate();
                    star.setTint(androidx.core.content.ContextCompat.getColor(context, R.color.profileDefaultStar));
                    int size = dp(context, 16);
                    star.setBounds(0, 0, size, size);
                    name.setCompoundDrawables(null, null, star, null);
                    name.setCompoundDrawablePadding(dp(context, 6));
                }
            }
            line.addView(name);
            if (p == recommended && recommended != def) {
                TextView chip = new TextView(context);
                chip.setText(R.string.network_preset_recommended);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setTextColor(color);
                GradientDrawable chipBg = new GradientDrawable();
                chipBg.setCornerRadius(dp(context, 10));
                chipBg.setColor(withAlpha(color, 40));
                chip.setBackground(chipBg);
                chip.setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
                LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chipLp.setMargins(dp(context, 8), 0, 0, 0);
                line.addView(chip, chipLp);
            }
            row.addView(line);

            TextView spec = new TextView(context);
            spec.setText(describe(context, p));
            spec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            spec.setTextColor(withAlpha(text, 0xB3));
            spec.setPadding(0, dp(context, 3), 0, 0);
            row.addView(spec);

            card.addView(row);
        }
        root.addView(card);

        // Without a preset: the main settings, set apart below the card
        TextView none = new TextView(context);
        none.setText(R.string.network_preset_none);
        none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        none.setTextColor(withAlpha(text, 0xB3));
        none.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        TypedValue ripple = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
            none.setBackgroundResource(ripple.resourceId);
        }
        none.setOnClickListener(v -> launch.accept(null));
        LinearLayout.LayoutParams noneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noneLp.setMargins(0, dp(context, 6), 0, 0);
        root.addView(none, noneLp);

        // The settings preset of this stream (screen, controls...), when there are any
        final List<SettingsProfile> settingsPresets = ProfilesManager.getInstance().getUsageProfiles();
        if (!settingsPresets.isEmpty()) {
            final TextView presetRow = new TextView(context);
            presetRow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            presetRow.setTextColor(text);
            presetRow.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setCornerRadius(dp(context, 16));
            rowBg.setColor(withAlpha(text, 20));
            presetRow.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(text, 40)), rowBg, null));
            final Runnable refresh = () -> presetRow.setText(context.getString(R.string.network_preset_settings_row,
                    settingsPreset[0] != null ? settingsPreset[0].getName() : context.getString(R.string.app_preset_none)));
            refresh.run();
            presetRow.setOnClickListener(v -> {
                List<DeckDialog.Item> items = new java.util.ArrayList<>();
                for (SettingsProfile p : settingsPresets) {
                    items.add(new DeckDialog.Item((p == settingsPreset[0] ? "✓ " : "") + p.getName(), () -> {
                        settingsPreset[0] = p;
                        refresh.run();
                        onSettingsPresetChange.run();
                    }));
                }
                items.add(new DeckDialog.Item((settingsPreset[0] == null ? "✓ " : "") + context.getString(R.string.app_preset_none), () -> {
                    settingsPreset[0] = null;
                    refresh.run();
                    onSettingsPresetChange.run();
                }));
                items.add(new DeckDialog.Item(context.getString(R.string.cancel), null));
                DeckDialog.list(context, context.getString(R.string.profiles_kind_preset), items, null).show();
            });
            LinearLayout.LayoutParams presetLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            presetLp.setMargins(0, dp(context, 6), 0, 0);
            root.addView(presetRow, presetLp);
        }

        ScrollView scroll = new ScrollView(context);
        scroll.addView(root);
        return scroll;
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
        start(parent, computer, network, preset, null, callback);
    }

    /**
     * settingsPresetId: the settings preset chosen in the picker ("" for none), or null to
     * let the app's own preset apply.
     */
    private static void start(Activity parent, ComputerDetails computer, int network,
                              SettingsProfile preset, String settingsPresetId, StartCallback callback) {
        saveLastPreset(parent, computer.uuid, preset, network);

        Bundle extras = new Bundle();
        if (settingsPresetId != null) {
            extras.putString(Game.EXTRA_SETTINGS_PRESET, settingsPresetId);
        }
        extras.putInt(Game.EXTRA_NETWORK_PROFILE, network);
        if (preset != null) {
            extras.putString(Game.EXTRA_NETWORK_PRESET, preset.getUuid().toString());
        }
        callback.start(extras);
    }
}
