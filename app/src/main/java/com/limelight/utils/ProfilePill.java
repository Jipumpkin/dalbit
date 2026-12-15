package com.limelight.utils;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.limelight.R;

/**
 * Artemis KR: the "Profile" pill in the PC list and app list headers. A network icon in front,
 * the label, and a coloured dot after it for the kind of network the device is on now
 * (LAN green, WAN blue, mobile data amber), the same colours as the profile categories.
 */
public final class ProfilePill {
    private ProfilePill() {}

    /** Sets the icon and label now, then finds the network type in the background and adds the dot. */
    /** Latest request per pill: a slower, older check must not overwrite a newer answer. */
    private static final java.util.WeakHashMap<TextView, Integer> REQUESTS = new java.util.WeakHashMap<>();

    public static void refresh(Activity activity, TextView pill, String label, String hostOrNull) {
        pill.setText(label);
        final int request;
        synchronized (REQUESTS) {
            Integer last = REQUESTS.get(pill);
            request = last == null ? 1 : last + 1;
            REQUESTS.put(pill, request);
        }
        // Keep the dot that is showing until the new answer is in (no flicker)
        if (pill.getCompoundDrawablesRelative()[0] == null) apply(activity, pill, -1);
        new Thread(() -> {
            int kind = classify(activity, hostOrNull);
            activity.runOnUiThread(() -> {
                Integer latest;
                synchronized (REQUESTS) {
                    latest = REQUESTS.get(pill);
                }
                if (!activity.isFinishing() && latest != null && latest == request) apply(activity, pill, kind);
            });
        }).start();
    }

    /** -1 when unknown (no PC address and nothing else tells it). */
    private static int classify(Activity activity, String host) {
        try {
            if (host != null) return NetworkProfileDetector.detect(activity, host);
            // Without a PC address: the cases that need none
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    activity.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm != null && cm.isActiveNetworkMetered()) return NetworkProfileDetector.PROFILE_METERED;
            if (NetworkProfileDetector.isOnHomeWifi(activity)) return NetworkProfileDetector.PROFILE_LOCAL;
            if (NetHelper.isActiveNetworkVpn(activity)) return NetworkProfileDetector.PROFILE_REMOTE;
        } catch (Exception ignored) {
        }
        return -1;
    }

    public static int colorRes(int kind) {
        switch (kind) {
            case NetworkProfileDetector.PROFILE_LOCAL: return R.color.profileGroupLocal;
            case NetworkProfileDetector.PROFILE_METERED: return R.color.profileGroupMetered;
            default: return R.color.profileGroupRemote;
        }
    }

    private static void apply(Activity activity, TextView pill, int kind) {
        float density = activity.getResources().getDisplayMetrics().density;
        Drawable icon = ContextCompat.getDrawable(activity, R.drawable.ic_net_remote);
        if (icon != null) {
            icon = icon.mutate();
            int size = activity.getResources().getDimensionPixelSize(R.dimen.home_chip_icon);
            icon.setBounds(0, 0, size, size);
            icon.setTint(pill.getCurrentTextColor());
        }
        GradientDrawable dot = null;
        if (kind >= 0) {
            dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(ContextCompat.getColor(activity, colorRes(kind)));
            int d = Math.round(8 * density);
            dot.setBounds(0, 0, d, d);
            String[] names = activity.getResources().getStringArray(R.array.profile_pill_network_names);
            pill.setContentDescription(pill.getText() + ", " + names[Math.min(kind, names.length - 1)]);
        }
        pill.setCompoundDrawablesRelative(icon, null, dot, null);
    }
}
