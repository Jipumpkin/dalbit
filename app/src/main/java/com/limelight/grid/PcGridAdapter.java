package com.limelight.grid;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.limelight.PcView;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.Collections;
import java.util.Comparator;

public class PcGridAdapter extends GenericGridAdapter<PcView.ComputerObject> {

    /**
     * The power button of a PC card: wake an offline PC, put an online one to sleep, or pair.
     */
    public interface OnPowerClickListener {
        void onPowerClick(PcView.ComputerObject computer);
    }

    private OnPowerClickListener powerClickListener;

    // What each card's power button does, and when that last changed. A tap that lands right
    // after the button turned into the sleep button (the PC was just found online) is ignored,
    // so a wake tap aimed at a PC still being checked can never put it to sleep.
    private static final int MODE_WAKE = 1, MODE_PAIR = 2, MODE_SLEEP = 3;
    private static final long SLEEP_ARM_DELAY_MS = 1500;
    private final java.util.Map<String, long[]> powerModes = new java.util.HashMap<>();

    private boolean noteMode(PcView.ComputerObject obj, int mode) {
        long now = android.os.SystemClock.uptimeMillis();
        long[] entry = powerModes.get(obj.details.uuid);
        if (entry == null || entry[0] != mode) {
            powerModes.put(obj.details.uuid, entry = new long[] {mode, now});
        }
        return mode != MODE_SLEEP || now - entry[1] >= SLEEP_ARM_DELAY_MS;
    }

    public void setOnPowerClickListener(OnPowerClickListener listener) {
        powerClickListener = listener;
        notifyDataSetChanged();
    }

    private static final int DOT_ONLINE = 0xFF34D399; // same green as LAN
    private static final int DOT_OFFLINE = 0xFF888780;
    private static final int DOT_UNKNOWN = 0xFFBA7517;

    private static void setPowerButton(android.widget.ImageView button, int iconRes, int background, int iconColor) {
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(background);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(button.getContext().getColor(R.color.ui_ripple)), circle, null));
        button.setImageResource(iconRes);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(iconColor));
    }

    public PcGridAdapter(Context context, PreferenceConfiguration prefs) {
        super(context, getLayoutIdForPreferences(prefs));
    }

    private static int getLayoutIdForPreferences(PreferenceConfiguration prefs) {
        return R.layout.pc_grid_item;
    }

    public void updateLayoutWithPreferences(Context context, PreferenceConfiguration prefs) {
        // This will trigger the view to reload with the new layout
        setLayoutId(getLayoutIdForPreferences(prefs));
    }

    public void addComputer(PcView.ComputerObject computer) {
        itemList.add(computer);
        sortList();
    }

    private void sortList() {
        Collections.sort(itemList, new Comparator<PcView.ComputerObject>() {
            @Override
            public int compare(PcView.ComputerObject lhs, PcView.ComputerObject rhs) {
                return lhs.details.name.toLowerCase().compareTo(rhs.details.name.toLowerCase());
            }
        });
    }

    public boolean removeComputer(PcView.ComputerObject computer) {
        return itemList.remove(computer);
    }

    @Override
    public void populateView(View parentView, ImageView imgView, RelativeLayout gridMask, ProgressBar prgView, TextView txtView, ImageView overlayView, PcView.ComputerObject obj) {
        // Online / offline dot in the top corner
        View dot = parentView.findViewById(R.id.pc_status_dot);
        if (dot != null) {
            int color = obj.details.state == ComputerDetails.State.ONLINE ? DOT_ONLINE
                    : obj.details.state == ComputerDetails.State.OFFLINE ? DOT_OFFLINE : DOT_UNKNOWN;
            dot.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        }

        // Power button: wake when offline, sleep when online and paired, pair when not paired
        ImageView power = parentView.findViewById(R.id.pc_power_button);
        if (power != null) {
            boolean shown = true;
            int mode = 0;
            if (obj.details.state == ComputerDetails.State.OFFLINE
                    || obj.details.state == ComputerDetails.State.UNKNOWN) {
                mode = MODE_WAKE;
                // Wake is also offered while the PC is still being checked
                setPowerButton(power, R.drawable.ic_pc_power, 0xFF97C459, 0xFF173404);
                power.setContentDescription(parentView.getContext().getString(R.string.pcview_menu_send_wol));
            }
            else if (obj.details.state == ComputerDetails.State.ONLINE
                    && obj.details.pairState != PairingManager.PairState.PAIRED) {
                mode = MODE_PAIR;
                setPowerButton(power, R.drawable.ic_lock,
                        parentView.getContext().getColor(R.color.ui_card_focus_fill),
                        parentView.getContext().getColor(R.color.ui_shell_text_secondary));
                power.setContentDescription(parentView.getContext().getString(R.string.pcview_menu_pair_pc));
            }
            else if (obj.details.state == ComputerDetails.State.ONLINE && !obj.details.nvidiaServer) {
                mode = MODE_SLEEP;
                setPowerButton(power, R.drawable.ic_pc_sleep, 0xFFFAC775, 0xFF633806);
                power.setContentDescription(parentView.getContext().getString(R.string.pcview_menu_sleep_pc));
            }
            else {
                // A host without sleep support
                shown = false;
            }
            boolean active = shown && powerClickListener != null;
            power.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            if (shown) {
                noteMode(obj, mode);
            }
            if (active) {
                final int tapMode = mode;
                power.setOnClickListener(v -> {
                    if (noteMode(obj, tapMode)) {
                        powerClickListener.onPowerClick(obj);
                    }
                });
                expandTouchArea(power);
            }
            else {
                // A reused card must not keep the old button's action or touch area
                power.setOnClickListener(null);
                power.setClickable(false);
                clearTouchArea(power);
            }
        }

        imgView.setImageResource(R.drawable.ic_computer);
        imgView.setImageTintList(android.content.res.ColorStateList.valueOf(
                imgView.getContext().getColor(R.color.ui_shell_text_primary)));
        if (obj.details.state == ComputerDetails.State.ONLINE) {
            imgView.setAlpha(1.0f);
        }
        else {
            imgView.setAlpha(0.4f);
        }

        if (obj.details.state == ComputerDetails.State.UNKNOWN) {
            prgView.setVisibility(View.VISIBLE);
        }
        else {
            prgView.setVisibility(View.INVISIBLE);
        }

        txtView.setText(obj.details.name);
        if (obj.details.state == ComputerDetails.State.ONLINE) {
            txtView.setAlpha(1.0f);
        }
        else {
            txtView.setAlpha(0.4f);
        }

        if (obj.details.state == ComputerDetails.State.OFFLINE) {
            overlayView.setImageResource(R.drawable.ic_pc_offline);
            overlayView.setAlpha(0.4f);
            overlayView.setVisibility(View.VISIBLE);
        }
        // We must check if the status is exactly online and unpaired
        // to avoid colliding with the loading spinner when status is unknown
        else if (obj.details.state == ComputerDetails.State.ONLINE &&
                obj.details.pairState == PairingManager.PairState.NOT_PAIRED) {
            overlayView.setImageResource(R.drawable.ic_lock);
            // The same ink as the monitor: white on white in dark, black on black in light
            overlayView.setImageTintList(android.content.res.ColorStateList.valueOf(
                    overlayView.getContext().getColor(R.color.ui_shell_text_primary)));
            overlayView.setAlpha(1.0f);
            overlayView.setVisibility(View.VISIBLE);
        }
        else {
            overlayView.setVisibility(View.GONE);
        }
    }
}
