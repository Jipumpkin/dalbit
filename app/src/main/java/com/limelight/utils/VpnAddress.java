package com.limelight.utils;

import java.util.Locale;

/** Recognises Tailscale addresses typed in "Add PC". */
public final class VpnAddress {
    private VpnAddress() {}

    /**
     * True for 100.64.0.0/10 (Tailscale's CGNAT range), fd7a:115c:a1e0::/48 and
     * MagicDNS names (*.ts.net). Checks the text only: no DNS lookup.
     */
    public static boolean isTailscale(String host) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        if (h.endsWith(".ts.net") || h.endsWith(".ts.net.")) return true;
        if (h.startsWith("fd7a:115c:a1e0:")) return true;
        String[] parts = h.split("\\.");
        if (parts.length != 4) return false;
        try {
            int a = Integer.parseInt(parts[0]);
            int b = Integer.parseInt(parts[1]);
            for (String p : parts) {
                int v = Integer.parseInt(p);
                if (v < 0 || v > 255) return false;
            }
            return a == 100 && b >= 64 && b <= 127;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
