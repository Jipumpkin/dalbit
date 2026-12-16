package com.limelight.utils;

import android.app.Activity;
import android.content.Intent;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.ProfilesActivity;
import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.ui.DeckDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Links a settings preset to a host app (app list, the app's more menu). A tap saves at once. The preset lives in the
 * client: the link only picks it when the app starts, and does nothing once the app is gone.
 */
public final class AppPresetDialog {
    private AppPresetDialog() {}

    /** Label of the app menu row: the preset the app starts with. */
    public static String menuLabel(Activity activity, ComputerDetails computer, NvApp app) {
        ProfilesManager mgr = ProfilesManager.getInstance();
        SettingsProfile linked = linked(mgr, computer, app);
        String name;
        if (linked != null) {
            name = linked.getName();
        }
        else {
            name = activity.getString(R.string.app_preset_global);
        }
        return activity.getString(R.string.applist_menu_settings_preset, name);
    }

    private static SettingsProfile linked(ProfilesManager mgr, ComputerDetails computer, NvApp app) {
        SettingsProfile p = mgr.getPresetForThisApp(computer.uuid, app.getAppUUID(), app.getAppId());
        return p != null ? p : mgr.getPresetForAppName(app.getAppName());
    }

    public static void show(Activity activity, ComputerDetails computer, NvApp app) {
        ProfilesManager mgr = ProfilesManager.getInstance();
        List<SettingsProfile> presets = mgr.getUsageProfiles();
        String title = activity.getString(R.string.app_preset_title, app.getAppName());

        if (presets.isEmpty()) {
            DeckDialog.confirm(activity, title, activity.getString(R.string.app_preset_no_presets), Arrays.asList(
                    new DeckDialog.Button(activity.getString(R.string.cancel), false, null),
                    new DeckDialog.Button(activity.getString(R.string.app_preset_make), true, () -> {
                        Intent intent = new Intent(activity, ProfilesActivity.class);
                        intent.putExtra(ProfilesActivity.EXTRA_KIND, SettingsProfile.KIND_USAGE);
                        activity.startActivity(intent);
                    })), null).show();
            return;
        }

        // Sized like the deck rows (phones get the smaller deck scale)
        final android.content.Context ctx = com.limelight.ui.DeckScale.INSTANCE.context(activity);
        final boolean phone = com.limelight.ArtemisApplication.isPhone(activity);
        final float density = ctx.getResources().getDisplayMetrics().density;
        final int accent = ctx.getColor(R.color.ui_shell_accent);

        // Current link: this app of this PC first, then every app of this name
        SettingsProfile thisApp = mgr.getPresetForThisApp(computer.uuid, app.getAppUUID(), app.getAppId());
        SettingsProfile byName = mgr.getPresetForAppName(app.getAppName());
        final SettingsProfile[] chosen = {thisApp != null ? thisApp : byName};
        final boolean[] allPcs = {thisApp == null && byName != null};

        // Scrolling part: the note and one card with "global" and every preset
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView note = new TextView(ctx);
        note.setText(R.string.app_preset_note);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        note.setTextColor(ctx.getColor(R.color.crown_text_secondary));
        note.setPadding(0, 0, 0, Math.round(8 * density));
        content.addView(note);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.crown_config_section_bg);
        int p4 = Math.round(4 * density);
        card.setPadding(p4, p4, p4, p4);
        content.addView(card);

        final List<SettingsProfile> choices = new ArrayList<>();
        choices.add(null);
        choices.addAll(presets);
        final List<View> rows = new ArrayList<>();
        final Runnable[] refresh = new Runnable[1];
        final Runnable save = () -> mgr.setAppPreset(computer.uuid, app.getAppUUID(), app.getAppId(),
                app.getAppName(), chosen[0] != null ? chosen[0].getUuid() : null, allPcs[0]);

        // Phones (landscape, little height): two to a line, no second line
        int perLine = phone ? 2 : 1;
        LinearLayout line = null;
        for (int n = 0; n < choices.size(); n++) {
            final SettingsProfile preset = choices.get(n);
            if (n % perLine == 0) {
                if (n > 0) card.addView(divider(ctx, density));
                line = new LinearLayout(ctx);
                line.setOrientation(LinearLayout.HORIZONTAL);
                card.addView(line);
            }
            String sub = null;
            if (!phone) {
                sub = preset != null
                        ? ctx.getString(R.string.app_preset_item_count,
                                preset.getOptions() != null ? preset.getOptions().size() : 0)
                        : ctx.getString(R.string.app_preset_global_sub);
            }
            View row = choiceRow(ctx, density, accent,
                    preset != null ? preset.getName() : ctx.getString(R.string.app_preset_global), sub);
            row.setTag(preset);
            row.setOnClickListener(v -> {
                chosen[0] = preset;
                save.run();
                refresh[0].run();
            });
            rows.add(row);
            line.addView(row, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        if (line != null && line.getChildCount() < perLine) {
            line.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        // Always in view under the list: where the link applies, and the preset page
        LinearLayout fixed = new LinearLayout(ctx);
        fixed.setOrientation(LinearLayout.VERTICAL);
        fixed.setPadding(0, Math.round(10 * density), 0, 0);
        TextView scopeLabel = new TextView(ctx);
        scopeLabel.setText(R.string.app_preset_scope);
        scopeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        scopeLabel.setTextColor(ctx.getColor(R.color.crown_text_secondary));
        scopeLabel.setPadding(Math.round(6 * density), 0, 0, Math.round(6 * density));
        fixed.addView(scopeLabel);
        final LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackgroundResource(R.drawable.deck_segment_track_bg);
        int p3 = Math.round(3 * density);
        track.setPadding(p3, p3, p3, p3);
        final TextView thisPc = segment(ctx, ctx.getString(R.string.app_preset_scope_this));
        final TextView everyPc = segment(ctx, ctx.getString(R.string.app_preset_scope_all));
        track.addView(thisPc, new LinearLayout.LayoutParams(0, Math.round(34 * density), 1f));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Math.round(34 * density), 1f);
        lp2.setMarginStart(Math.round(4 * density));
        track.addView(everyPc, lp2);
        fixed.addView(track);
        thisPc.setOnClickListener(v -> { allPcs[0] = false; save.run(); refresh[0].run(); });
        everyPc.setOnClickListener(v -> { allPcs[0] = true; save.run(); refresh[0].run(); });

        final android.app.Dialog[] dialog = new android.app.Dialog[1];
        TextView manage = new TextView(ctx);
        manage.setText(R.string.title_profiles_overview);
        manage.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        manage.setTextColor(accent);
        android.graphics.drawable.Drawable gear = ctx.getDrawable(R.drawable.phc_settings).mutate();
        gear.setTint(accent);
        int g = Math.round(16 * density);
        gear.setBounds(0, 0, g, g);
        manage.setCompoundDrawablesRelative(gear, null, null, null);
        manage.setCompoundDrawablePadding(Math.round(6 * density));
        manage.setGravity(android.view.Gravity.CENTER_VERTICAL);
        manage.setPadding(Math.round(6 * density), Math.round(10 * density), Math.round(6 * density), 0);
        manage.setFocusable(true);
        manage.setClickable(true);
        manage.setOnClickListener(v -> {
            if (dialog[0] != null) dialog[0].dismiss();
            Intent intent = new Intent(activity, ProfilesActivity.class);
            intent.putExtra(ProfilesActivity.EXTRA_KIND, SettingsProfile.KIND_USAGE);
            activity.startActivity(intent);
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        fixed.addView(manage, mlp);

        refresh[0] = () -> {
            for (View row : rows) {
                boolean on = row.getTag() == chosen[0];
                row.findViewWithTag("check").setVisibility(on ? View.VISIBLE : View.INVISIBLE);
                row.setBackgroundResource(on ? R.drawable.crown_picker_row_selected_bg : R.drawable.deck_menu_row_bg);
                ((TextView) row.findViewWithTag("title")).setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD
                        : android.graphics.Typeface.DEFAULT);
            }
            // The scope matters only with a preset
            boolean any = chosen[0] != null;
            track.setAlpha(any ? 1f : 0.4f);
            thisPc.setEnabled(any);
            everyPc.setEnabled(any);
            setSegment(ctx, thisPc, !allPcs[0]);
            setSegment(ctx, everyPc, allPcs[0]);
        };
        refresh[0].run();

        dialog[0] = DeckDialog.custom(activity, title, content, fixed, Arrays.asList(
                new DeckDialog.Button(activity.getString(R.string.game_menu_close), false, null)), null);
        dialog[0].show();

        // Open on the preset in use (after the window has its final, capped height)
        if (chosen[0] != null) {
            for (View row : rows) {
                if (row.getTag() != chosen[0]) continue;
                row.postDelayed(() -> {
                    int top = 0;
                    View v = row;
                    android.view.ViewParent parent = row.getParent();
                    while (parent instanceof View && !(parent instanceof android.widget.ScrollView)) {
                        top += v.getTop();
                        v = (View) parent;
                        parent = parent.getParent();
                    }
                    top += v.getTop();
                    if (parent instanceof android.widget.ScrollView) {
                        ((android.widget.ScrollView) parent).scrollTo(0, Math.max(0, top - Math.round(8 * density)));
                    }
                }, 80);
                break;
            }
        }
    }

    private static View divider(android.content.Context ctx, float density) {
        View d = new View(ctx);
        d.setBackgroundColor(ctx.getColor(R.color.ui_shell_outline));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMarginStart(Math.round(12 * density));
        lp.setMarginEnd(Math.round(12 * density));
        d.setLayoutParams(lp);
        return d;
    }

    /** One choice: name (and on tablets a second line), a check when it is in use. */
    private static View choiceRow(android.content.Context ctx, float density, int accent, String name, String sub) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Math.round(46 * density));
        row.setPadding(Math.round(14 * density), Math.round(6 * density), Math.round(10 * density), Math.round(6 * density));
        row.setBackgroundResource(R.drawable.deck_menu_row_bg);
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setTag("title");
        t.setText(name);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTextColor(ctx.getColor(R.color.crown_text_primary));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(t);
        if (sub != null) {
            TextView s = new TextView(ctx);
            s.setText(sub);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            s.setTextColor(ctx.getColor(R.color.crown_text_secondary));
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        // Picked: the round check of the Control Deck profile picker
        View check = DeckDialog.checkBadge(ctx);
        check.setTag("check");
        int c = Math.round(18 * density);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(c, c);
        clp.setMarginStart(Math.round(8 * density));
        row.addView(check, clp);
        return row;
    }

    private static TextView segment(android.content.Context ctx, String label) {
        TextView t = new TextView(ctx);
        t.setText(label);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    private static void setSegment(android.content.Context ctx, TextView t, boolean on) {
        t.setBackgroundResource(on ? R.drawable.crown_segment_selected_bg : R.drawable.crown_segment_unselected_bg);
        t.setTextColor(ctx.getColor(on ? R.color.crown_text_primary : R.color.crown_text_secondary));
        t.setSelected(on);
    }
}
