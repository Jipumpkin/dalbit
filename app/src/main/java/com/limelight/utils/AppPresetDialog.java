package com.limelight.utils;

import android.app.Activity;
import android.content.Intent;
import android.util.TypedValue;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
 * Links a settings preset to a host app (app list, long press). The preset lives in the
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
            SettingsProfile def = mgr.getDefaultPreset();
            name = def != null ? activity.getString(R.string.app_preset_default_named, def.getName())
                    : activity.getString(R.string.app_preset_none);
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

        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Math.round(4 * density), 0, Math.round(4 * density), 0);

        TextView note = new TextView(activity);
        note.setText(R.string.app_preset_note);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        note.setTextColor(activity.getColor(R.color.ui_shell_text_secondary));
        note.setPadding(0, 0, 0, Math.round(8 * density));
        root.addView(note);

        // Accent colour like the other choices of the app (the theme's default is grey here)
        android.content.res.ColorStateList tint = new android.content.res.ColorStateList(
                new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {activity.getColor(R.color.ui_shell_accent), activity.getColor(R.color.ui_shell_text_secondary)});
        RadioGroup group = new RadioGroup(activity);
        SettingsProfile def = mgr.getDefaultPreset();
        RadioButton follow = new RadioButton(activity);
        follow.setId(android.view.View.generateViewId());
        follow.setButtonTintList(tint);
        follow.setText(def != null ? activity.getString(R.string.app_preset_follow_default, def.getName())
                : activity.getString(R.string.app_preset_follow_none));
        group.addView(follow);
        final List<Integer> ids = new ArrayList<>();
        for (SettingsProfile p : presets) {
            RadioButton b = new RadioButton(activity);
            b.setId(android.view.View.generateViewId());
            b.setButtonTintList(tint);
            b.setText(p.getName());
            ids.add(b.getId());
            group.addView(b);
        }
        root.addView(group);

        CheckBox allPcs = new CheckBox(activity);
        allPcs.setButtonTintList(tint);
        allPcs.setText(activity.getString(R.string.app_preset_all_pcs, app.getAppName()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(10 * density);
        root.addView(allPcs, lp);

        // Current link: this app of this PC first, then every app of this name
        SettingsProfile thisApp = mgr.getPresetForThisApp(computer.uuid, app.getAppUUID(), app.getAppId());
        SettingsProfile byName = mgr.getPresetForAppName(app.getAppName());
        SettingsProfile current = thisApp != null ? thisApp : byName;
        int checked = follow.getId();
        if (current != null) {
            checked = ids.get(presets.indexOf(current));
            allPcs.setChecked(thisApp == null);
        }
        group.check(checked);

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(root);

        DeckDialog.custom(activity, title, scroll, Arrays.asList(
                new DeckDialog.Button(activity.getString(R.string.cancel), false, null),
                new DeckDialog.Button(activity.getString(R.string.app_preset_save), true, () -> {
                    int index = ids.indexOf(group.getCheckedRadioButtonId());
                    SettingsProfile chosen = index >= 0 ? presets.get(index) : null;
                    mgr.setAppPreset(computer.uuid, app.getAppUUID(), app.getAppId(), app.getAppName(),
                            chosen != null ? chosen.getUuid() : null, allPcs.isChecked());
                    Toast.makeText(activity, chosen != null
                            ? activity.getString(R.string.app_preset_linked, app.getAppName(), chosen.getName())
                            : activity.getString(R.string.app_preset_unlinked, app.getAppName()), Toast.LENGTH_SHORT).show();
                })), null).show();
    }
}
