package com.limelight;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;

import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.utils.UiHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EditProfileActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        // Smaller on phones, at the Control Deck scale
        super.attachBaseContext(com.limelight.ui.DeckScale.activityBase(newBase));
    }
    /** Intent extra for a new profile: its kind (SettingsProfile.KIND_*). */
    public static final String EXTRA_KIND = "profileKind";
    /**
     * Editor-only key of the Control Deck profile of a settings preset: a list row needs a
     * string, while the preset stores the id as a number under "current_config_id".
     */
    static final String PRESET_DECK_KEY = "preset_deck_config";
    static final String DECK_CONFIG_KEY = "current_config_id";

    private String profileUuid;
    private SettingsProfile currentProfile;
    private int kind = SettingsProfile.KIND_NETWORK;
    private InMemorySharedPreferences inMemoryPrefs;
    private ProfilePreferenceFragment prefsFragment;
    private String pendingProfileName; // Holds new name for unsaved profiles
    private int pendingNetworkMask = -1;  // Category of the profile (applied on save): network bits, 0 = override, -1 = not chosen yet
    private int pendingDefaultNetworkMask;
    // Settings added to the profile: saved with their own value even when it matches the main settings
    private final java.util.Set<String> includedKeys = new java.util.HashSet<>();
    // Show every setting instead of only the profile's own ones
    private boolean showAllSettings;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // The settings fragment takes the editor and its values in its constructor and can't be
        // rebuilt by the system: after the app was closed in the background, start the editor
        // again from the saved profile instead of crashing while restoring it
        super.onCreate(null);
        setContentView(R.layout.activity_edit_profile);

        UiHelper.setLocale(this);

        // Setup toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // Get profile UUID from intent
        profileUuid = getIntent().getStringExtra("profileUuid");

        if (profileUuid != null) {
            // Editing existing profile
            // A network profile or a settings preset
            try {
                currentProfile = ProfilesManager.getInstance().getProfile(UUID.fromString(profileUuid));
            } catch (IllegalArgumentException ignored) {}

            if (currentProfile != null) {
                kind = currentProfile.getKind();
                setTitle(getString(isPreset() ? R.string.presets_edit_title : R.string.profile_manager_edit_profile)
                        + currentProfile.getName());
                pendingNetworkMask = currentProfile.getNetworkMask();
                pendingDefaultNetworkMask = currentProfile.getDefaultNetworkMask();
                // Profiles only store the options that differ from the main settings,
                // so show the main settings with the profile's changes applied on top
                Map<String, Object> merged = new HashMap<>(PreferenceManager.getDefaultSharedPreferences(this).getAll());
                if (currentProfile.getOptions() != null) {
                    merged.putAll(currentProfile.getOptions());
                    includedKeys.addAll(currentProfile.getOptions().keySet());
                    Object deck = currentProfile.getOptions().get(DECK_CONFIG_KEY);
                    merged.remove(DECK_CONFIG_KEY);
                    includedKeys.remove(DECK_CONFIG_KEY);
                    if (deck instanceof Number) {
                        merged.put(PRESET_DECK_KEY, String.valueOf(((Number) deck).longValue()));
                        includedKeys.add(PRESET_DECK_KEY);
                    }
                    for (String key : RUNTIME_STATE_KEYS) {
                        includedKeys.remove(key);
                    }
                }
                inMemoryPrefs = new InMemorySharedPreferences(merged);
            } else {
                Toast.makeText(this, R.string.profile_manager_profile_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        } else {
            // Creating new profile
            kind = getIntent().getIntExtra(EXTRA_KIND, SettingsProfile.KIND_NETWORK);
            setTitle(getString(isPreset() ? R.string.presets_new_title : R.string.profile_manager_new_profile));
            if (isPreset()) {
                // A preset is not tied to a network
                pendingNetworkMask = 0;
            }
            Map<String, Object> main = new HashMap<>(PreferenceManager.getDefaultSharedPreferences(this).getAll());
            main.remove(DECK_CONFIG_KEY);
            inMemoryPrefs = new InMemorySharedPreferences(main);
        }

        prefsFragment = new ProfilePreferenceFragment(this, inMemoryPrefs);

        // Load preference fragment
        getSupportFragmentManager()
            .beginTransaction()
            .replace(R.id.preferences_container, prefsFragment)
            .commit();

        // What the editor started with: leaving with changes asks whether to save them
        openedState = editorState();
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leave();
            }
        });

        UiHelper.notifyNewRootView(this);
    }

    private String openedState;

    /** The values, the settings in the profile, the name and the networks, to spot changes. */
    private String editorState() {
        return new java.util.TreeMap<>(inMemoryPrefs.getAll()) + "|" + new java.util.TreeSet<>(includedKeys)
                + "|" + pendingProfileName + "|" + pendingNetworkMask + "|" + pendingDefaultNetworkMask;
    }

    /** Back or ←: closes, after asking when something changed. */
    private void leave() {
        if (openedState == null || openedState.equals(editorState())) {
            finish();
            return;
        }
        com.limelight.ui.DeckDialog.confirm(this, getString(R.string.profile_unsaved_title), null,
                java.util.Arrays.asList(
                        new com.limelight.ui.DeckDialog.Button(getString(R.string.profile_unsaved_discard), false,
                                this::finish, false, true),
                        new com.limelight.ui.DeckDialog.Button(getString(R.string.cancel), false, null),
                        new com.limelight.ui.DeckDialog.Button(getString(R.string.save), true, this::saveProfile)),
                null).show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.edit_profile_menu, menu);
        // The save tick in the accent, so it shows in both themes
        MenuItem save = menu.findItem(R.id.action_save);
        if (save != null && save.getIcon() != null) {
            android.graphics.drawable.Drawable icon = save.getIcon().mutate();
            icon.setTint(getColor(R.color.ui_shell_accent));
            save.setIcon(icon);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == android.R.id.home) {
            leave();
            return true;
        } else if (id == R.id.action_save) {
            saveProfile();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    void reloadSettings() {
        // Keep the scroll position, so adding or removing a setting doesn't jump to the top
        android.os.Parcelable listState = null;
        if (prefsFragment.getListView() != null && prefsFragment.getListView().getLayoutManager() != null) {
            listState = prefsFragment.getListView().getLayoutManager().onSaveInstanceState();
        }
        prefsFragment = new ProfilePreferenceFragment(this, prefsFragment.getPrefs());
        prefsFragment.pendingListState = listState;
        getSupportFragmentManager().beginTransaction().replace(
                R.id.preferences_container, prefsFragment
        ).commitAllowingStateLoss();
    }

    boolean isPreset() {
        return kind == SettingsProfile.KIND_USAGE;
    }

    /**
     * The settings this editor shows: those its kind of profile holds.
     */
    java.util.Set<String> editorKeys() {
        java.util.Set<String> keys = new java.util.HashSet<>(com.limelight.profiles.ProfileKeys.forKind(kind));
        if (isPreset()) {
            keys.remove(DECK_CONFIG_KEY);
            keys.add(PRESET_DECK_KEY);
        }
        return keys;
    }

    private void saveProfile() {
        // Every profile belongs to one category
        if (!isPreset() && pendingNetworkMask < 0) {
            Toast.makeText(this, R.string.network_tags_required, Toast.LENGTH_SHORT).show();
            showNetworkTagsDialog();
            return;
        }

        // Only keep the options that differ from the main settings, so later changes to the
        // main settings still apply to everything the profile doesn't override
        Map<String, Object> profileOptions = diffFromMainSettings(inMemoryPrefs.getAll());
        // The mobile data bitrate is a main setting only (used when there is no mobile data profile)
        profileOptions.remove(PreferenceConfiguration.METERED_BITRATE_PREF_STRING);
        // State saved while streaming belongs to the main settings, or it would stay frozen here
        for (String key : RUNTIME_STATE_KEYS) {
            profileOptions.remove(key);
        }
        // Resolution, frame rate and bitrate are always part of a profile, and so is every
        // setting that was added to it, even with the same value as the main settings
        Map<String, ?> current = inMemoryPrefs.getAll();
        java.util.Set<String> kept = new java.util.HashSet<>(includedKeys);
        if (!isPreset()) {
            kept.addAll(java.util.Arrays.asList(PINNED_PROFILE_KEYS));
        }
        kept.remove(PreferenceConfiguration.METERED_BITRATE_PREF_STRING);
        for (String key : kept) {
            Object value = current.get(key);
            if (value != null) {
                profileOptions.put(key, value);
            }
        }
        // Main settings only, even if an older profile listed them
        profileOptions.remove(ProfilesManager.LANGUAGE_PREF);
        profileOptions.remove(ProfilesManager.UI_DEBUG_LOG_PREF);
        profileOptions.remove(ProfilesManager.CONFIRM_PC_POWER_PREF);
        profileOptions.remove(PreferenceConfiguration.METERED_BITRATE_PREF_STRING);
        for (String key : RUNTIME_STATE_KEYS) {
            profileOptions.remove(key);
        }
        // The Control Deck profile of a preset is stored as its id
        Object deck = profileOptions.remove(PRESET_DECK_KEY);
        if (deck != null && includedKeys.contains(PRESET_DECK_KEY)) {
            try {
                profileOptions.put(DECK_CONFIG_KEY, Long.parseLong(String.valueOf(deck)));
            } catch (NumberFormatException ignored) {}
        }
        // Only the settings this kind of profile holds
        profileOptions.keySet().retainAll(com.limelight.profiles.ProfileKeys.forKind(kind));

        String displayName;

        if (currentProfile != null) {
            // Update existing profile
            currentProfile.setOptions(profileOptions);
            currentProfile.setModifiedUtc(System.currentTimeMillis());
            displayName = currentProfile.getName();
            if (!isPreset()) {
                ProfilesManager.getInstance().setNetworkTags(currentProfile, pendingNetworkMask, pendingDefaultNetworkMask);
            }
            ProfilesManager.getInstance().update(currentProfile);
        } else {
            // Create new profile
            String profileName = pendingProfileName != null ? pendingProfileName.trim() : null;
            if (profileName == null || profileName.isEmpty()) {
                profileName = defaultName();
            }
            long now = System.currentTimeMillis();
            SettingsProfile newProfile = new SettingsProfile(
                UUID.randomUUID(),
                profileName,
                now,
                now,
                profileOptions
            );
            displayName = profileName;
            newProfile.setKind(kind);
            if (!isPreset()) {
                ProfilesManager.getInstance().setNetworkTags(newProfile, pendingNetworkMask, pendingDefaultNetworkMask);
            }
            ProfilesManager.getInstance().add(newProfile);
        }

        if (ProfilesManager.getInstance().save(this)) {
            // Show confirmation Toast
            Toast.makeText(this,
                    getString(R.string.profile_manager_profile_saved, displayName),
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.profile_manager_failed_to_save, Toast.LENGTH_LONG).show();
        }

        finish();
    }

    private Map<String, Object> diffFromMainSettings(Map<String, ?> options) {
        Map<String, ?> base = PreferenceManager.getDefaultSharedPreferences(this).getAll();
        Map<String, Object> patch = new HashMap<>();
        for (Map.Entry<String, ?> entry : options.entrySet()) {
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            Object baseValue = base.get(entry.getKey());
            if (!sameValue(baseValue, value)) {
                patch.put(entry.getKey(), value);
            }
        }
        return patch;
    }

    static final String[] PINNED_PROFILE_KEYS = ProfilesManager.PINNED_KEYS;

    static final String[] RUNTIME_STATE_KEYS = ProfilesManager.RUNTIME_STATE_KEYS;

    static boolean isPinned(String key) {
        return java.util.Arrays.asList(PINNED_PROFILE_KEYS).contains(key);
    }

    /**
     * Whether a setting belongs to this profile: pinned, added, or changed from the main settings.
     */
    boolean isInProfile(String key) {
        if (isPinned(key) || includedKeys.contains(key)) return true;
        Object value = inMemoryPrefs.getAll().get(key);
        return value != null && !sameValue(PreferenceManager.getDefaultSharedPreferences(this).getAll().get(key), value);
    }

    /**
     * Settings listed with the profile's own: pinned and added ones. Others stay in the
     * "other settings" section even when changed there, so rows don't move while editing.
     */
    boolean isInUpperList(String key) {
        return isPinned(key) || includedKeys.contains(key);
    }

    boolean isShowingAllSettings() {
        return showAllSettings;
    }

    void setShowingAllSettings(boolean show) {
        showAllSettings = show;
    }

    /**
     * Makes the profile follow the main settings for this setting again.
     */
    void removeFromProfile(String key) {
        includedKeys.remove(key);
        Object main = PreferenceManager.getDefaultSharedPreferences(this).getAll().get(key);
        SharedPreferences.Editor editor = inMemoryPrefs.edit();
        if (main == null) editor.remove(key);
        else if (main instanceof String) editor.putString(key, (String) main);
        else if (main instanceof Boolean) editor.putBoolean(key, (Boolean) main);
        else if (main instanceof Integer) editor.putInt(key, (Integer) main);
        else if (main instanceof Long) editor.putLong(key, (Long) main);
        else if (main instanceof Float) editor.putFloat(key, (Float) main);
        else if (main instanceof java.util.Set) {
            @SuppressWarnings("unchecked") java.util.Set<String> set = (java.util.Set<String>) main;
            editor.putStringSet(key, set);
        }
        editor.apply();
        reloadSettings();
    }

    /**
     * Picks settings to add: first a category, then the settings in it.
     */
    void showAddSettingsDialog(final List<String[]> candidates) {
        // candidates: {key, title, category}
        final java.util.LinkedHashMap<String, List<String[]>> byCategory = new java.util.LinkedHashMap<>();
        for (String[] c : candidates) {
            if (isInUpperList(c[0])) continue;
            List<String[]> list = byCategory.get(c[2]);
            if (list == null) {
                list = new java.util.ArrayList<>();
                byCategory.put(c[2], list);
            }
            list.add(c);
        }
        if (byCategory.isEmpty()) {
            Toast.makeText(this, R.string.profile_add_setting_none, Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] categories = byCategory.keySet().toArray(new String[0]);
        String[] labels = new String[categories.length];
        for (int i = 0; i < categories.length; i++) {
            labels[i] = getString(R.string.profile_add_setting_category, categories[i], byCategory.get(categories[i]).size());
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_add_setting_title)
                .setItems(labels, (dialog, which) -> {
                    final List<String[]> items = byCategory.get(categories[which]);
                    String[] titles = new String[items.size()];
                    for (int i = 0; i < titles.length; i++) titles[i] = items.get(i)[1];
                    final boolean[] checked = new boolean[titles.length];
                    new AlertDialog.Builder(this)
                            .setTitle(categories[which])
                            .setMultiChoiceItems(titles, checked, (d, i, isChecked) -> checked[i] = isChecked)
                            .setPositiveButton(R.string.profile_add_setting_add, (d, w) -> {
                                boolean any = false;
                                for (int i = 0; i < checked.length; i++) {
                                    if (checked[i]) {
                                        includedKeys.add(items.get(i)[0]);
                                        any = true;
                                    }
                                }
                                if (any) reloadSettings();
                            })
                            .setNegativeButton(getString(R.string.cancel), null)
                            .show();
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    /**
     * Stores the value a setting shows (its default if it was never set), so that adding
     * it to the profile saves a value.
     */
    static void storeShownValue(SharedPreferences prefs, Preference p) {
        if (p == null || p.getKey() == null || prefs.getAll().get(p.getKey()) != null) return;
        String key = p.getKey();
        if (p instanceof androidx.preference.TwoStatePreference) {
            prefs.edit().putBoolean(key, ((androidx.preference.TwoStatePreference) p).isChecked()).apply();
        } else if (p instanceof androidx.preference.ListPreference && ((androidx.preference.ListPreference) p).getValue() != null) {
            prefs.edit().putString(key, ((androidx.preference.ListPreference) p).getValue()).apply();
        } else if (p instanceof androidx.preference.EditTextPreference && ((androidx.preference.EditTextPreference) p).getText() != null) {
            prefs.edit().putString(key, ((androidx.preference.EditTextPreference) p).getText()).apply();
        } else if (p instanceof com.limelight.preferences.SeekBarPreference) {
            prefs.edit().putInt(key, ((com.limelight.preferences.SeekBarPreference) p).getProgress()).apply();
        }
    }

    static boolean sameValue(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        // Profiles loaded from JSON store numbers as Double
        if (a instanceof Number && b instanceof Number) {
            return ((Number) a).doubleValue() == ((Number) b).doubleValue();
        }
        // ...and string sets as lists
        if (a instanceof java.util.Collection && b instanceof java.util.Collection) {
            return new java.util.HashSet<Object>((java.util.Collection<?>) a)
                    .equals(new java.util.HashSet<Object>((java.util.Collection<?>) b));
        }
        return a.equals(b);
    }

    static final String PROFILE_NETWORK_PREF = "pref_profile_network";
    private static final int OVERRIDE_CHOICE = 3;

    /**
     * Index in network_tags_items: LAN / WAN / mobile data / override, or -1 if not chosen.
     */
    private int networkChoice() {
        if (pendingNetworkMask < 0) return -1;
        if (pendingNetworkMask == 0) return OVERRIDE_CHOICE;
        return Integer.numberOfTrailingZeros(pendingNetworkMask);
    }

    void showNetworkTagsDialog() {
        // LAN / WAN / mobile data / override, picked like the other list settings. The first
        // profile of a network becomes its default; the default can be changed in the profile list.
        new AlertDialog.Builder(this)
                .setTitle(R.string.network_tags_title)
                .setSingleChoiceItems(R.array.network_tags_items, networkChoice(), (dialog, which) -> {
                    pendingNetworkMask = which == OVERRIDE_CHOICE ? 0 : 1 << which;
                    pendingDefaultNetworkMask &= pendingNetworkMask;
                    dialog.dismiss();
                    bindNetworkPreference(prefsFragment.findPreference(PROFILE_NETWORK_PREF));
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    /**
     * Shows the chosen category under the setting, like the current value of the other settings.
     */
    void bindNetworkPreference(Preference pref) {
        if (pref == null) return;
        int choice = networkChoice();
        pref.getExtras().putString("current_value", choice < 0
                ? getString(R.string.network_tags_not_selected)
                : getResources().getStringArray(R.array.network_tags_items)[choice]);
        // Rebind the row
        CharSequence summary = pref.getSummary();
        pref.setSummary(null);
        pref.setSummary(summary);
    }

    static final String PROFILE_NAME_PREF = "pref_profile_name";

    /**
     * Name used when saving: the current name, the typed one, or a numbered default.
     */
    private String effectiveName() {
        if (currentProfile != null) return currentProfile.getName();
        String name = pendingProfileName != null ? pendingProfileName.trim() : "";
        return !name.isEmpty() ? name : defaultName();
    }

    /** A numbered name for a new profile or preset. */
    private String defaultName() {
        return getString(isPreset() ? R.string.presets_default_name : R.string.profile_manager_profile)
                + (ProfilesManager.getInstance().ofKind(kind).size() + 1);
    }

    /**
     * Shows the name under the setting, like the current value of the other settings.
     */
    void bindNamePreference(Preference pref) {
        if (pref == null) return;
        pref.getExtras().putString("current_value", effectiveName());
        CharSequence summary = pref.getSummary();
        pref.setSummary("");
        pref.setSummary(summary);
    }

    /** Name pop-up in the style of the other name pop-ups (Control Deck profiles). */
    void showRenameDialog() {
        float density = getResources().getDisplayMetrics().density;
        final android.widget.EditText input = new android.widget.EditText(this);
        String initial = currentProfile != null ? currentProfile.getName() : (pendingProfileName != null ? pendingProfileName : "");
        input.setBackgroundResource(R.drawable.crown_config_input_bg);
        input.setTextColor(getColor(R.color.crown_text_primary));
        input.setHintTextColor(getColor(R.color.crown_text_secondary));
        input.setHint(R.string.profile_manager_edit_profile_name);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setPadding(Math.round(12 * density), 0, Math.round(12 * density), 0);
        input.setText(initial);
        input.selectAll();
        final android.widget.TextView error = new android.widget.TextView(this);
        error.setTextColor(getColor(R.color.deck_danger));
        error.setTextSize(12);
        error.setVisibility(View.GONE);
        error.setPadding(0, Math.round(6 * density), 0, 0);
        error.setText(R.string.profile_manager_name_cannot_be_blank);
        android.widget.LinearLayout content = new android.widget.LinearLayout(this);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        content.addView(input, new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(48 * density)));
        content.addView(error);

        final android.app.Dialog[] holder = new android.app.Dialog[1];
        final Runnable apply = () -> {
            String newName = input.getText().toString().trim();
            if (newName.isEmpty()) {
                error.setVisibility(View.VISIBLE);
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            if (currentProfile != null) {
                currentProfile.setName(newName);
                currentProfile.setModifiedUtc(System.currentTimeMillis());
                ProfilesManager.getInstance().update(currentProfile);
                setTitle(getString(isPreset() ? R.string.presets_edit_title : R.string.profile_manager_edit_profile) + newName);
            } else {
                pendingProfileName = newName;
                setTitle(getString(isPreset() ? R.string.presets_new_title : R.string.profile_manager_new_profile_with, newName));
            }
            bindNamePreference(prefsFragment.findPreference(PROFILE_NAME_PREF));
        };
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                apply.run();
                return true;
            }
            return false;
        });
        android.app.Dialog dialog = com.limelight.ui.DeckDialog.custom(this,
                getString(R.string.profile_manager_edit_profile_name), content,
                java.util.Arrays.asList(
                        new com.limelight.ui.DeckDialog.Button(getString(R.string.cancel), false, null),
                        new com.limelight.ui.DeckDialog.Button(getString(R.string.save), true, apply,
                                false, false, true)),
                null);
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
        input.requestFocus();
    }

    public SharedPreferences getInMemoryPrefs() {
        return inMemoryPrefs;
    }

    public static class ProfilePreferenceFragment extends StreamSettings.SettingsFragment {
        private static class InMemoryPreferenceDataStore extends androidx.preference.PreferenceDataStore {
            private final SharedPreferences prefs;
            InMemoryPreferenceDataStore(SharedPreferences prefs) {
                this.prefs = prefs;
            }
            @Override public void putString(String key, String value) { prefs.edit().putString(key, value).apply(); }
            @Override public void putStringSet(String key, java.util.Set<String> values) { prefs.edit().putStringSet(key, values).apply(); }
            @Override public void putInt(String key, int value) { prefs.edit().putInt(key, value).apply(); }
            @Override public void putBoolean(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
            @Override public void putFloat(String key, float value) { prefs.edit().putFloat(key, value).apply(); }
            @Override public void putLong(String key, long value) { prefs.edit().putLong(key, value).apply(); }

            @Override public String getString(String key, String defValue) { return prefs.getString(key, defValue); }
            @Override public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) { return prefs.getStringSet(key, defValues); }
            @Override public int getInt(String key, int defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).intValue();
                }
                return defValue;
            }
            @Override public boolean getBoolean(String key, boolean defValue) { return prefs.getBoolean(key, defValue); }
            @Override public float getFloat(String key, float defValue) { return prefs.getFloat(key, defValue); }
            @Override public long getLong(String key, long defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).longValue();
                }
                return defValue;
            }

            public SharedPreferences getPrefs() {
                return prefs;
            }
        }

        @Override
        protected SharedPreferences getPrefs() {
            return ((InMemoryPreferenceDataStore)getPreferenceManager().getPreferenceDataStore()).getPrefs();
        }

        public ProfilePreferenceFragment(EditProfileActivity context, SharedPreferences prefs) {
            super(PreferenceConfiguration.readPreferences(context, prefs));
        }

        @NonNull
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            return super.onCreateView(inflater, container, savedInstanceState, true);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            EditProfileActivity act = (EditProfileActivity) requireActivity();
            SharedPreferences memPrefs = act.getInMemoryPrefs();
            // Route preference storage to in-memory prefs
            getPreferenceManager().setPreferenceDataStore(new InMemoryPreferenceDataStore(memPrefs));

            super.onCreatePreferences(savedInstanceState, rootKey);

            Preference prefScreen = getPreferenceScreen();

            // FIXME:
            // We can't separate keyboard files and special button files in profiles
            // Shitty code written by previous implementations, too much to fix
            // Hide the import options for now
            Preference _pref = findPreference("import_special_button_file");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            _pref = findPreference("option_help_custom_keys");
            if (_pref != null) {
                _pref.setVisible(false);
            }

            // The category of the profile, picked like the other settings
            _pref = findPreference("category_profile_network");
            if (_pref != null) {
                _pref.setVisible(true);
            }
            _pref = findPreference(PROFILE_NAME_PREF);
            if (_pref != null) {
                act.bindNamePreference(_pref);
                _pref.setOnPreferenceClickListener(p -> {
                    act.showRenameDialog();
                    return true;
                });
            }
            _pref = findPreference(PROFILE_NETWORK_PREF);
            if (_pref != null && act.isPreset()) {
                _pref.setVisible(false);
            }
            else if (_pref != null) {
                act.bindNetworkPreference(_pref);
                _pref.setOnPreferenceClickListener(p -> {
                    act.showNetworkTagsDialog();
                    return true;
                });
            }

            // Control Deck keeps its own profiles: a network profile has no Control Deck setting,
            // a settings preset has the switch and which Control Deck profile to use
            _pref = findPreference("category_onscreen_controls");
            if (_pref != null && !act.isPreset()) {
                _pref.setVisible(false);
            }
            else if (_pref instanceof PreferenceGroup) {
                addDeckProfileRow((PreferenceGroup) _pref);
            }

            // Network preset options are global, not per profile
            _pref = findPreference("category_network_preset_assign");
            if (_pref != null) {
                _pref.setVisible(false);
            }
            for (String key : new String[] {
                    PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING,
                    PreferenceConfiguration.NETWORK_PRESET_PICKER_PREF_STRING,
                    com.limelight.utils.NetworkProfileDetector.HOME_WIFI_PREF_STRING,
                    "pref_add_current_wifi",
                    PreferenceConfiguration.METERED_BITRATE_PREF_STRING,
                    com.limelight.Game.DATA_WARNING_PREF_STRING,
                    // The app language is not a streaming setting
                    ProfilesManager.LANGUAGE_PREF,
                    ProfilesManager.UI_DEBUG_LOG_PREF,
                    ProfilesManager.CONFIRM_PC_POWER_PREF}) {
                _pref = findPreference(key);
                if (_pref != null) {
                    _pref.setVisible(false);
                }
            }

            // A profile or preset only shows the settings it can hold
            hideOtherKinds(getPreferenceScreen(), act.editorKeys());

            // Pinned settings are saved in every profile: give them a value even if the main
            // settings never stored one (they still use their default)
            // Every setting a profile can hold, as the full list shows it
            final List<String[]> candidates = new java.util.ArrayList<>();
            final List<Preference> valueRows = new java.util.ArrayList<>();
            collectValueRows(getPreferenceScreen(), null, candidates, valueRows);

            // Pinned and added settings are saved in the profile: give them a value even if
            // the main settings never stored one (they still use their default)
            for (Preference p : valueRows) {
                if (isPinned(p.getKey()) || act.includedKeys.contains(p.getKey())) {
                    storeShownValue(memPrefs, p);
                }
            }

            // The settings of the profile (pinned and added ones) are shown in place. Every other
            // setting follows the global settings and is listed in the "other settings" section
            // at the bottom, which expands and collapses like the other categories. A setting
            // changed there stays there while editing, so the list doesn't shift.
            List<Preference> others = new java.util.ArrayList<>();
            for (Preference p : valueRows) {
                if (!act.isInUpperList(p.getKey())) {
                    others.add(p);
                }
            }

            androidx.preference.PreferenceScreen screen = getPreferenceScreen();
            android.content.Context ctx = getPreferenceManager().getContext();
            final List<Preference> otherCategories = new java.util.ArrayList<>();
            // A divider style button outside the cards, since what it shows are other sections
            // below it, with the note on what those settings follow under it
            final com.limelight.preferences.SectionToggle toggleRow =
                    new com.limelight.preferences.SectionToggle(ctx);
            toggleRow.setKey("pref_profile_show_all");
            toggleRow.setHeading(act.getString(R.string.profile_other_section_title));
            toggleRow.setSummary(R.string.profile_other_settings_summary);
            screen.addPreference(toggleRow);

            // Move the other settings below, keeping them grouped by their category
            Map<PreferenceGroup, PreferenceGroup> moved = new java.util.LinkedHashMap<>();
            for (Preference p : others) {
                PreferenceGroup parent = p.getParent();
                if (parent == null) continue;
                PreferenceGroup target = moved.get(parent);
                if (target == null) {
                    target = new com.limelight.preferences.CollapsiblePreferenceCategory(ctx);
                    target.setKey("profile_other_" + parent.getKey());
                    target.setTitle(parent.getTitle());
                    screen.addPreference(target);
                    moved.put(parent, target);
                    otherCategories.add(target);
                }
                parent.removePreference(p);
                target.addPreference(p);
            }
            hideEmptyCategories(screen);

            // Shown or hidden in place, so the list animates like a category expanding
            final Runnable apply = () -> {
                boolean expanded = act.isShowingAllSettings();
                toggleRow.setState(expanded, act.getString(
                        expanded ? R.string.category_header_collapse : R.string.category_header_expand));
                for (Preference c : otherCategories) {
                    c.setVisible(expanded);
                }
            };
            toggleRow.setOnPreferenceClickListener(p -> {
                act.setShowingAllSettings(!act.isShowingAllSettings());
                apply.run();
                return true;
            });
            apply.run();

            // Row to add settings
            PreferenceGroup top = findPreference("category_profile_network");
            if (top != null) {
                Preference add = new Preference(getPreferenceManager().getContext());
                add.setKey("pref_profile_add_setting");
                add.setPersistent(false);
                add.setIconSpaceReserved(false);
                add.setTitle(R.string.profile_add_setting_title);
                add.setSummary(R.string.profile_add_setting_summary);
                add.setOnPreferenceClickListener(p -> {
                    act.showAddSettingsDialog(candidates);
                    return true;
                });
                top.addPreference(add);
            }

            // Each row says whether it uses the main settings or a value of this profile,
            // and settings of the profile can be taken out of it again
            com.limelight.preferences.PreferenceDetails.setProfileStateResolver(this,
                    new com.limelight.preferences.PreferenceDetails.ProfileStateResolver() {
                @Override
                public int stateOf(String key) {
                    if (isPinned(key)) return com.limelight.preferences.PreferenceDetails.PROFILE_STATE_PINNED;
                    return act.isInProfile(key)
                            ? com.limelight.preferences.PreferenceDetails.PROFILE_STATE_OWN
                            : com.limelight.preferences.PreferenceDetails.PROFILE_STATE_MAIN;
                }

                @Override
                public void remove(String key) {
                    act.removeFromProfile(key);
                }
            });
        }

        /**
         * Hides every setting the edited kind of profile cannot hold (see ProfileKeys), except
         * the rows about the profile itself. Categories left empty are hidden later.
         */
        private static void hideOtherKinds(PreferenceGroup group, java.util.Set<String> keys) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceGroup) {
                    if (!"category_profile_network".equals(p.getKey())) {
                        hideOtherKinds((PreferenceGroup) p, keys);
                    }
                } else if (p.getKey() == null || !keys.contains(p.getKey())) {
                    p.setVisible(false);
                }
            }
        }

        /**
         * The Control Deck profile a settings preset uses, listed by name.
         */
        private void addDeckProfileRow(PreferenceGroup group) {
            android.content.Context ctx = getPreferenceManager().getContext();
            List<String> names = new java.util.ArrayList<>();
            List<String> ids = new java.util.ArrayList<>();
            com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper db =
                    new com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper(ctx);
            try {
                List<Long> all = db.queryAllConfigIds();
                // The default Control Deck profile always exists, even before the first stream
                if (!all.contains(0L)) all.add(0, 0L);
                for (Long id : com.limelight.binding.input.advance_setting.config.PageConfigController
                        .sortByUserOrder(ctx, all)) {
                    Object name = db.queryConfigAttribute(id,
                            com.limelight.binding.input.advance_setting.config.PageConfigController.COLUMN_STRING_CONFIG_NAME, "default");
                    names.add(id == 0L && (name == null || "default".equals(name))
                            ? ctx.getString(R.string.deck_profile_default_name) : String.valueOf(name));
                    ids.add(String.valueOf(id));
                }
            } finally {
                db.close();
            }
            if (ids.isEmpty()) {
                return;
            }
            androidx.preference.ListPreference row = new androidx.preference.ListPreference(ctx);
            row.setKey(PRESET_DECK_KEY);
            row.setPersistent(true);
            row.setTitle(R.string.presets_deck_profile_title);
            row.setDialogTitle(R.string.presets_deck_profile_title);
            row.setSummary(R.string.presets_deck_profile_summary);
            row.setEntries(names.toArray(new CharSequence[0]));
            row.setEntryValues(ids.toArray(new CharSequence[0]));
            row.setIconSpaceReserved(false);
            group.addPreference(row);
        }

        private static void collectValueRows(PreferenceGroup group, String category,
                                             List<String[]> candidates, List<Preference> rows) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (!p.isVisible()) continue;
                if (p instanceof PreferenceGroup) {
                    CharSequence title = p.getTitle();
                    collectValueRows((PreferenceGroup) p, title != null ? title.toString() : category, candidates, rows);
                } else if (p.getKey() != null && com.limelight.preferences.PreferenceDetails.holdsValue(p)) {
                    rows.add(p);
                    if (!isPinned(p.getKey()) && p.getTitle() != null) {
                        candidates.add(new String[] {p.getKey(), p.getTitle().toString(), category != null ? category : ""});
                    }
                }
            }
        }

        /**
         * Hides categories left without a visible setting.
         */
        private static boolean hideEmptyCategories(PreferenceGroup group) {
            boolean anyVisible = false;
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (!p.isVisible()) continue;
                if (p instanceof PreferenceGroup) {
                    if (hideEmptyCategories((PreferenceGroup) p)) {
                        anyVisible = true;
                    } else if (!"category_profile_network".equals(p.getKey())) {
                        p.setVisible(false);
                    } else {
                        anyVisible = true;
                    }
                } else {
                    anyVisible = true;
                }
            }
            return anyVisible;
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            com.limelight.preferences.PreferenceDetails.clearProfileStateResolver(this);
        }

        // Scroll position of the list this one replaces
        android.os.Parcelable pendingListState;

        @Override
        public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            if (pendingListState != null && getListView() != null && getListView().getLayoutManager() != null) {
                // Applied on the first layout with items
                getListView().getLayoutManager().onRestoreInstanceState(pendingListState);
                pendingListState = null;
            }
        }

        @Override
        protected void reloadSettings() {
            ((EditProfileActivity)requireActivity()).reloadSettings();
        }
    }

    /**
     * Simple in-memory SharedPreferences implementation for profile editing
     */
    private static class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> values;

        public InMemorySharedPreferences(Map<String, ?> initialValues) {
            this.values = new HashMap<>(initialValues != null ? initialValues : new HashMap<>());
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : defValue;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object value = values.get(key);
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object value = values.get(key);
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object value = values.get(key);
            // Profiles read from JSON hold numbers as Double
            return value instanceof Number ? ((Number) value).floatValue() : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object value = values.get(key);
            return value instanceof Boolean ? (Boolean) value : defValue;
        }

        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
            Object value = values.get(key);
            if (value instanceof java.util.Collection) {
                // Profiles read from JSON hold sets as lists
                java.util.Set<String> set = new java.util.HashSet<>();
                for (Object o : (java.util.Collection<?>) value) set.add(String.valueOf(o));
                return set;
            }
            return defValues;
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new InMemoryEditor();
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        private class InMemoryEditor implements Editor {
            private final Map<String, Object> changes = new HashMap<>();

            @Override
            public Editor putString(String key, String value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putInt(String key, int value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putLong(String key, long value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putFloat(String key, float value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putBoolean(String key, boolean value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putStringSet(String key, java.util.Set<String> values) {
                changes.put(key, values);
                return this;
            }

            @Override
            public Editor remove(String key) {
                changes.put(key, null);
                return this;
            }

            @Override
            public Editor clear() {
                values.clear();
                return this;
            }

            @Override
            public boolean commit() {
                apply();
                return true;
            }

            @Override
            public void apply() {
                for (Map.Entry<String, Object> entry : changes.entrySet()) {
                    if (entry.getValue() == null) {
                        values.remove(entry.getKey());
                    } else {
                        values.put(entry.getKey(), entry.getValue());
                    }
                }
                changes.clear();
            }
        }
    }
}