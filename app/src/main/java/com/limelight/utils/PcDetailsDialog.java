package com.limelight.utils;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;

import com.limelight.R;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.ui.pcs.PcDetailsScreenKt;


/**
 * PC details: the five address slots in the order they are tried, each editable or
 * removable, and the host's own facts (read only).
 */
public final class PcDetailsDialog {
    private PcDetailsDialog() {}

    private static final int[] SLOTS = {
            ComputerDetails.SLOT_LOCAL, ComputerDetails.SLOT_MANUAL, ComputerDetails.SLOT_REMOTE,
            ComputerDetails.SLOT_IPV6, ComputerDetails.SLOT_VPN};
    private static final int[] SLOT_LABELS = {
            R.string.pc_details_slot_local, R.string.pc_details_slot_manual, R.string.pc_details_slot_remote,
            R.string.pc_details_slot_ipv6, R.string.pc_details_slot_vpn};

    public static void show(Activity activity, ComputerManagerService.ComputerManagerBinder binder, String uuid) {
        show(activity, binder, uuid, null);
    }

    /** [fallback]: shown read only when the PC isn't polled (the debug PC). */
    public static void show(Activity activity, ComputerManagerService.ComputerManagerBinder binder, String uuid,
                            ComputerDetails fallback) {
        PcDetailsScreenKt.showPcDetails(activity, binder, uuid, fallback);
    }

    /** "host", "host:port", "[v6]:port" or a bare IPv6 address, as in Add PC. */
    public static ComputerDetails.AddressTuple parse(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        Uri uri = Uri.parse("art://" + raw);
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            uri = Uri.parse("art://[" + raw + "]");
        }
        if (uri.getHost() == null || uri.getHost().isEmpty()) return null;
        int port = uri.getPort();
        return new ComputerDetails.AddressTuple(uri.getHost(), port == -1 ? NvHTTP.DEFAULT_HTTP_PORT : port);
    }
}
