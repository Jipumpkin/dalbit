package com.limelight.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.ui.DeckDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
        ComputerDetails polled = binder != null ? binder.getComputer(uuid) : null;
        final ComputerDetails computer = polled != null ? polled : fallback;
        if (computer == null) return;
        final boolean editable0 = polled != null;

        final Context ctx = com.limelight.ui.DeckScale.INSTANCE.context(activity);
        final float density = ctx.getResources().getDisplayMetrics().density;
        final Dialog[] dialog = new Dialog[1];

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);

        content.addView(sectionLabel(ctx, density, ctx.getString(R.string.pc_details_addresses), false));
        TextView note = new TextView(ctx);
        note.setText(R.string.pc_details_addresses_note);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(ctx.getColor(R.color.crown_text_secondary));
        note.setPadding(px(density, 6), 0, px(density, 6), px(density, 6));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            note.setLineBreakWordStyle(android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE);
        }
        content.addView(note);

        LinearLayout addresses = card(ctx, density);
        for (int i = 0; i < SLOTS.length; i++) {
            final int slot = SLOTS[i];
            final String label = ctx.getString(SLOT_LABELS[i]);
            ComputerDetails.AddressTuple value = computer.getAddress(slot);
            boolean active = value != null && value.equals(computer.activeAddress);
            if (i > 0) addresses.addView(divider(ctx, density));
            View row = addressRow(ctx, density, (i + 1) + ". " + label,
                    value != null ? value.toString() : ctx.getString(R.string.pc_details_none), active);
            boolean editable = slot == ComputerDetails.SLOT_MANUAL || slot == ComputerDetails.SLOT_VPN;
            if (editable0 && (editable || value != null)) {
                row.setOnClickListener(v -> slotMenu(activity, binder, uuid, slot, label, editable, value != null, dialog));
            } else {
                row.setClickable(false);
                row.setFocusable(false);
            }
            addresses.addView(row);
        }
        content.addView(addresses);

        content.addView(sectionLabel(ctx, density, ctx.getString(R.string.pc_details_info), true));
        LinearLayout info = card(ctx, density);
        String[][] facts = {
                {ctx.getString(R.string.pc_details_name), computer.name},
                {ctx.getString(R.string.pc_details_state), String.valueOf(computer.state)},
                {ctx.getString(R.string.pc_details_pair), String.valueOf(computer.pairState)},
                {ctx.getString(R.string.pc_details_mac), computer.macAddress},
                {ctx.getString(R.string.pc_details_https_port), computer.httpsPort != 0 ? String.valueOf(computer.httpsPort) : null},
                {"UUID", computer.uuid},
        };
        for (int i = 0; i < facts.length; i++) {
            if (i > 0) info.addView(divider(ctx, density));
            info.addView(factRow(ctx, density, facts[i][0],
                    facts[i][1] != null ? facts[i][1] : ctx.getString(R.string.pc_details_none)));
        }
        content.addView(info);

        dialog[0] = DeckDialog.custom(activity, computer.name, content, Arrays.asList(
                new DeckDialog.Button(activity.getString(R.string.game_menu_close), false, null)), null);
        dialog[0].show();
    }

    /** Edit / remove for one slot. */
    private static void slotMenu(Activity activity, ComputerManagerService.ComputerManagerBinder binder, String uuid,
                                 int slot, String label, boolean editable, boolean hasValue, Dialog[] parent) {
        List<DeckDialog.Item> items = new ArrayList<>();
        if (editable) {
            items.add(new DeckDialog.Item(activity.getString(R.string.pc_details_edit), () ->
                    editAddress(activity, binder, uuid, slot, label, parent), null, false,
                    DeckDialog.TONE_NORMAL, R.drawable.phc_action_edit));
        }
        if (hasValue) {
            DeckDialog.Item remove = new DeckDialog.Item(activity.getString(R.string.pc_details_remove), () -> {
                binder.setAddress(uuid, slot, null);
                Toast.makeText(activity, activity.getString(R.string.pc_details_removed, label), Toast.LENGTH_SHORT).show();
                reopen(activity, binder, uuid, parent);
            }, null, false, DeckDialog.TONE_NORMAL, R.drawable.phc_action_trash);
            remove.setDestructive(true);
            items.add(remove);
        }
        items.add(new DeckDialog.Item(activity.getString(R.string.game_menu_close), null));
        DeckDialog.list(activity, label, items, null).show();
    }

    private static void reopen(Activity activity, ComputerManagerService.ComputerManagerBinder binder, String uuid,
                               Dialog[] parent) {
        if (parent[0] != null) parent[0].dismiss();
        show(activity, binder, uuid);
    }

    /** Address input; checks the PC answers there before saving (a second Save keeps it anyway). */
    private static void editAddress(Activity activity, ComputerManagerService.ComputerManagerBinder binder, String uuid,
                                    int slot, String label, Dialog[] parent) {
        ComputerDetails computer = binder.getComputer(uuid);
        if (computer == null) return;
        float density = activity.getResources().getDisplayMetrics().density;
        final EditText input = new EditText(activity);
        input.setBackgroundResource(R.drawable.crown_config_input_bg);
        input.setTextColor(activity.getColor(R.color.crown_text_primary));
        input.setHintTextColor(activity.getColor(R.color.crown_text_secondary));
        input.setHint(slot == ComputerDetails.SLOT_VPN ? R.string.pc_details_hint_vpn : R.string.pc_details_hint_manual);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Addresses are Latin: ask the keyboard for its English layout
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            input.setImeHintLocales(new android.os.LocaleList(java.util.Locale.US));
        }
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setPadding(px(density, 12), 0, px(density, 12), 0);
        ComputerDetails.AddressTuple current = computer.getAddress(slot);
        if (current != null) {
            input.setText(current.port == NvHTTP.DEFAULT_HTTP_PORT ? current.address : current.toString());
            input.selectAll();
        }
        final TextView message = new TextView(activity);
        message.setTextSize(12);
        message.setVisibility(View.GONE);
        message.setPadding(0, px(density, 6), 0, 0);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(density, 48)));
        content.addView(message);

        final Dialog[] holder = new Dialog[1];
        // The address a failed check was for: Save again with it unchanged keeps it anyway
        final String[] unanswered = {null};
        final boolean[] checking = {false};
        final Runnable apply = () -> {
            if (checking[0]) return;
            String raw = input.getText().toString().trim();
            ComputerDetails.AddressTuple tuple = parse(raw);
            if (tuple == null) {
                showMessage(activity, message, R.string.pc_details_invalid, true);
                return;
            }
            boolean tailscale = VpnAddress.isTailscale(tuple.address);
            if (slot == ComputerDetails.SLOT_MANUAL && tailscale) {
                showMessage(activity, message, R.string.pc_details_tailscale_in_manual, true);
                return;
            }
            if (slot == ComputerDetails.SLOT_VPN && !tailscale) {
                showMessage(activity, message, R.string.pc_details_not_tailscale, true);
                return;
            }
            Runnable save = () -> {
                binder.setAddress(uuid, slot, tuple);
                Toast.makeText(activity, activity.getString(R.string.pc_details_saved, label), Toast.LENGTH_SHORT).show();
                if (holder[0] != null) holder[0].dismiss();
                reopen(activity, binder, uuid, parent);
            };
            if (raw.equals(unanswered[0])) {
                save.run();
                return;
            }
            checking[0] = true;
            showMessage(activity, message, R.string.pc_details_checking, false);
            new Thread(() -> {
                ComputerDetails answer = binder.probeAddress(computer, tuple);
                activity.runOnUiThread(() -> {
                    checking[0] = false;
                    if (holder[0] == null || !holder[0].isShowing()) return;
                    if (answer != null) {
                        save.run();
                    } else {
                        unanswered[0] = raw;
                        showMessage(activity, message, R.string.pc_details_no_answer, true);
                    }
                });
            }).start();
        };
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                apply.run();
                return true;
            }
            return false;
        });
        Dialog d = DeckDialog.custom(activity, label, content, Arrays.asList(
                new DeckDialog.Button(activity.getString(R.string.cancel), false, null),
                new DeckDialog.Button(activity.getString(R.string.save), true, apply, false, false, true)), null);
        holder[0] = d;
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
        input.requestFocus();
    }

    private static void showMessage(Activity activity, TextView message, int text, boolean error) {
        message.setText(text);
        message.setTextColor(activity.getColor(error ? R.color.deck_danger : R.color.crown_text_secondary));
        message.setVisibility(View.VISIBLE);
    }

    /** "host", "host:port", "[v6]:port" or a bare IPv6 address, as in Add PC. */
    static ComputerDetails.AddressTuple parse(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        Uri uri = Uri.parse("art://" + raw);
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            uri = Uri.parse("art://[" + raw + "]");
        }
        if (uri.getHost() == null || uri.getHost().isEmpty()) return null;
        int port = uri.getPort();
        return new ComputerDetails.AddressTuple(uri.getHost(), port == -1 ? NvHTTP.DEFAULT_HTTP_PORT : port);
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }

    private static TextView sectionLabel(Context ctx, float density, String text, boolean gapAbove) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.04f);
        t.setTextColor(ctx.getColor(R.color.crown_section_label));
        t.setPadding(px(density, 6), px(density, gapAbove ? 14 : 0), px(density, 6), px(density, 4));
        return t;
    }

    private static LinearLayout card(Context ctx, float density) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.crown_config_section_bg);
        int p = px(density, 4);
        c.setPadding(p, p, p, p);
        return c;
    }

    private static View divider(Context ctx, float density) {
        View d = new View(ctx);
        d.setBackgroundColor(ctx.getColor(R.color.ui_shell_outline));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMarginStart(px(density, 12));
        lp.setMarginEnd(px(density, 12));
        d.setLayoutParams(lp);
        return d;
    }

    private static View addressRow(Context ctx, float density, String label, String value, boolean active) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(density, 50));
        row.setPadding(px(density, 14), px(density, 6), px(density, 12), px(density, 6));
        row.setBackgroundResource(R.drawable.deck_menu_row_bg);
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        l.setTextColor(ctx.getColor(R.color.crown_text_secondary));
        texts.addView(l);
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        v.setTextColor(ctx.getColor(R.color.crown_text_primary));
        v.setTextIsSelectable(false);
        if (active) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        texts.addView(v);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (active) {
            TextView tag = new TextView(ctx);
            tag.setText(R.string.pc_details_in_use);
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tag.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            tag.setTextColor(ctx.getColor(R.color.ui_shell_accent));
            tag.setBackgroundResource(R.drawable.crown_picker_row_selected_bg);
            tag.setPadding(px(density, 8), px(density, 2), px(density, 8), px(density, 2));
            row.addView(tag);
        }
        return row;
    }

    private static View factRow(Context ctx, float density, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(density, 40));
        row.setPadding(px(density, 14), px(density, 4), px(density, 14), px(density, 4));
        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        l.setTextColor(ctx.getColor(R.color.crown_text_secondary));
        row.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(ctx.getColor(R.color.crown_text_primary));
        v.setGravity(Gravity.END);
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(px(density, 12));
        row.addView(v, lp);
        return row;
    }
}
