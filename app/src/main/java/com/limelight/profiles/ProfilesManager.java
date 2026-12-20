package com.limelight.profiles;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.limelight.LimeLog;
import com.limelight.preferences.PreferenceConfiguration;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ProfilesManager {
    private static final String PROFILES_DIR = "profiles";
    private static final String PROFILES_FILE = "profiles.json";

    static ProfilesManager instance;

    private final Map<UUID, SettingsProfile> profiles = new LinkedHashMap<>();
    // The profile used on every network, before that was removed; read from old files only
    // and moved into the main settings by migrateToLayers()
    private UUID activeProfileId;
    // Per-stream override of the active profile (network presets). Not persisted.
    private boolean sessionOverride;
    private UUID sessionProfileId;
    // Settings presets linked to host apps: appKey()/nameKey() -> preset uuid. Before settings
    // layers; emptied by migrateToLayers(), kept only to read files saved before it.
    private final Map<String, String> appPresets = new LinkedHashMap<>();
    // The PC and app of the current stream: which settings layers apply. Not persisted.
    private StreamTarget sessionTarget;
    // Tests replace the PC / app list the migration reads
    static LayerMigration.AppDirectory directoryForTests;
    private final List<ProfileChangeListener> listeners = new ArrayList<>();
    private Context appContext; // Application context for auto-save

    private ProfilesManager() {}

    public static synchronized ProfilesManager getInstance() {
        if (instance == null) {
            instance = new ProfilesManager();
        }
        return instance;
    }

    public boolean load(Context context) {
        LimeLog.info("ArtemisProfile: Loading profile...");
        if (context == null) {
            return false;
        }

        try {
            this.appContext = context.getApplicationContext();
        } catch (Exception e) {
            // If getApplicationContext() fails (e.g., during app startup), use the context directly
            this.appContext = context;
        }

        // Additional safety check
        if (this.appContext == null) {
            return false;
        }

        try {
            File dir = new File(this.appContext.getFilesDir(), PROFILES_DIR);
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            File file = new File(dir, PROFILES_FILE);
            if (!file.exists()) {
                // We don't want to warn user about profile not exist
                return true;
            }
            boolean migrated = false;
            try (Reader reader = new FileReader(file)) {
                Gson gson = new Gson();
                Type type = new TypeToken<ProfilesData>(){}.getType();
                ProfilesData data = gson.fromJson(reader, type);
                if (data != null && data.profiles != null) {
                    profiles.clear();
                    for (SettingsProfile p : data.profiles) {
                        profiles.put(p.getUuid(), p);
                    }
                    activeProfileId = data.activeProfileId;
                    // No default settings preset any more: an app without one uses the main settings
                    appPresets.clear();
                    if (data.appPresets != null) {
                        appPresets.putAll(data.appPresets);
                    }
                    normalize();
                    migrated = pinCoreSettings(this.appContext);
                    migrated |= splitByKind(this.appContext);
                    migrated |= migrateToLayers(this.appContext, file);
                }
            } catch (IOException e) {
                LimeLog.warning("ArtemisProfile: Failed to load profiles from file:" + e);
                e.printStackTrace();
                return false;
            }
            if (migrated) {
                save(this.appContext);
            }
        } catch (Exception e) {
            LimeLog.warning("ArtemisProfile: Failed to load profiles:" + e);
            e.printStackTrace();
            return false;
        }

        return true;
    }

    public boolean save(Context context) {
        if (context == null) {
            return false;
        }

        try {
            File dir = new File(context.getFilesDir(), PROFILES_DIR);
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            File file = new File(dir, PROFILES_FILE);
            try (Writer writer = new FileWriter(file)) {
                Gson gson = new Gson();
                ProfilesData data = new ProfilesData();
                data.profiles = new ArrayList<>(profiles.values());

                data.appPresets = new LinkedHashMap<>(appPresets);
                gson.toJson(data, writer);
            } catch (IOException e) {
                LimeLog.warning("ArtemisProfile: Failed to save profiles to file:" + e);
                e.printStackTrace();
                return false;
            }
        } catch (Exception e) {
            LimeLog.warning("ArtemisProfile: Failed to save profiles:" + e);
            e.printStackTrace();
            return false;
        }

        return true;
    }

    /**
     * The network profiles of the shared list (the one every PC without its own list uses), in
     * list order.
     */
    public List<SettingsProfile> getProfiles() {
        return networkOf(null);
    }

    /** The network profiles (display presets) of a PC's own list, or of the shared list (null). */
    private List<SettingsProfile> networkOf(String owner) {
        List<SettingsProfile> result = new ArrayList<>();
        for (SettingsProfile p : profiles.values()) {
            if (p.getKind() == SettingsProfile.KIND_NETWORK && p.isOwnedBy(owner)) {
                result.add(p);
            }
        }
        return result;
    }

    // --- Display presets of each PC ---

    /** Whether a PC has its own list of display presets (else it uses the shared list). */
    public boolean hasOwnPresets(String pcUuid) {
        return pcUuid != null && !networkOf(pcUuid).isEmpty();
    }

    /** Whose list a PC uses: its own (its uuid), or the shared one (null). */
    public String presetOwner(String pcUuid) {
        return hasOwnPresets(pcUuid) ? pcUuid : null;
    }

    /** Every display preset a PC uses, in list order. */
    public List<SettingsProfile> getPcPresets(String pcUuid) {
        return networkOf(presetOwner(pcUuid));
    }

    /** The presets of a network in the list a PC uses. */
    public List<SettingsProfile> getPresetsForNetwork(String pcUuid, int networkProfile) {
        return presetsOf(presetOwner(pcUuid), networkProfile);
    }

    /** The default preset of a network in the list a PC uses, or null. */
    public SettingsProfile getDefaultPresetForNetwork(String pcUuid, int networkProfile) {
        for (SettingsProfile p : getPresetsForNetwork(pcUuid, networkProfile)) {
            if (p.isDefaultForNetwork(networkProfile)) return p;
        }
        return null;
    }

    /**
     * Gives a PC its own list, a copy of the shared one (with new ids), unless it has one.
     * Editing a PC's presets starts here. Returns the PC's list.
     */
    public List<SettingsProfile> ensureOwnPresets(String pcUuid) {
        if (pcUuid == null) throw new IllegalArgumentException("No PC");
        if (!hasOwnPresets(pcUuid)) {
            long now = System.currentTimeMillis();
            for (SettingsProfile shared : networkOf(null)) {
                SettingsProfile copy = new SettingsProfile(UUID.randomUUID(), shared.getName(), now, now,
                        shared.getOptions() != null ? new LinkedHashMap<>(shared.getOptions()) : new LinkedHashMap<>());
                copy.setKind(SettingsProfile.KIND_NETWORK);
                copy.setNetworkMask(shared.getNetworkMask());
                copy.setDefaultNetworkMask(shared.getDefaultNetworkMask());
                copy.setPcUuid(pcUuid);
                profiles.put(copy.getUuid(), copy);
            }
            normalize();
            notifyListeners();
            saveIfPossible();
        }
        return networkOf(pcUuid);
    }

    /** Drops a PC's own list (the PC goes back to the shared one, or the PC is forgotten). */
    public void dropOwnPresets(String pcUuid) {
        if (pcUuid == null || !hasOwnPresets(pcUuid)) return;
        for (SettingsProfile p : networkOf(pcUuid)) {
            profiles.remove(p.getUuid());
        }
        notifyListeners();
        saveIfPossible();
    }

    /** [setPresetsForNetwork] for the list a PC uses. */
    public void setPresetsForNetwork(String pcUuid, int networkProfile, Set<UUID> presets, UUID defaultPreset) {
        setPresetsOf(presetOwner(pcUuid), networkProfile, presets, defaultPreset);
    }

    /**
     * The usage profiles, in list order.
     */
    public List<SettingsProfile> getUsageProfiles() {
        return ofKind(SettingsProfile.KIND_USAGE);
    }

    /**
     * Key of an app of one PC. Apollo / Vibepollo give apps a uuid; other hosts only an id.
     */
    public static String appKey(String pcUuid, String appUuid, int appId) {
        return pcUuid + "/" + (appUuid != null && !appUuid.isEmpty() ? appUuid : "#" + appId);
    }

    /** Key of every app with this name, on any PC. */
    public static String nameKey(String appName) {
        return "*/" + appName;
    }

    private SettingsProfile presetAt(String key) {
        String id = key == null ? null : appPresets.get(key);
        if (id == null) return null;
        try {
            SettingsProfile p = profiles.get(UUID.fromString(id));
            return p != null && p.getKind() == SettingsProfile.KIND_USAGE ? p : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The preset linked to this app of this PC only, or null. */
    public SettingsProfile getPresetForThisApp(String pcUuid, String appUuid, int appId) {
        return pcUuid == null ? null : presetAt(appKey(pcUuid, appUuid, appId));
    }

    /** The preset linked to every app with this name, or null. */
    public SettingsProfile getPresetForAppName(String appName) {
        return appName == null ? null : presetAt(nameKey(appName));
    }

    /**
     * The settings preset an app starts with: linked to this app of this PC, else to every
     * app of its name, or null (the main settings).
     */
    public SettingsProfile presetForApp(String pcUuid, String appUuid, int appId, String appName) {
        SettingsProfile p = getPresetForThisApp(pcUuid, appUuid, appId);
        if (p == null) p = getPresetForAppName(appName);
        return p;
    }

    /**
     * Gives an app the settings of a preset: they become the app's own settings (its settings
     * layer), replacing the preset settings it had; null clears them. With allPcs, every known
     * app of that name on every PC gets them. Presets are no longer linked to apps.
     */
    public void setAppPreset(String pcUuid, String appUuid, int appId, String appName, UUID preset, boolean allPcs) {
        if (appContext == null) return;
        SettingsProfile p = getProfile(preset);
        java.util.List<String> keys = new ArrayList<>();
        if (pcUuid != null) keys.add(appKey(pcUuid, appUuid, appId));
        if (allPcs && appName != null) {
            LayerMigration.AppDirectory directory = directory(appContext);
            for (String pc : directory.pcUuids()) {
                for (LayerMigration.App app : directory.apps(pc)) {
                    String key = appKey(pc, app.getUuid(), app.getId());
                    if (appName.equals(app.getName()) && !keys.contains(key)) keys.add(key);
                }
            }
        }
        SettingsLayers layers = SettingsLayers.of(appContext);
        for (String key : keys) {
            Map<String, Object> values = new LinkedHashMap<>();
            for (String k : ProfileKeys.USAGE) values.put(k, null);
            if (p != null && p.getOptions() != null) {
                for (Map.Entry<String, Object> e : p.getOptions().entrySet()) {
                    if (ProfileKeys.USAGE.contains(e.getKey()) && e.getValue() != null) values.put(e.getKey(), e.getValue());
                }
            }
            layers.putAll(SettingsLayers.Layer.app(key), values);
        }
        notifyListeners();
    }

    private static LayerMigration.AppDirectory directory(Context context) {
        return directoryForTests != null ? directoryForTests : new LayerMigration.CachedAppDirectory(context);
    }

    /** How many apps a preset is linked to. */
    public int countAppLinks(UUID preset) {
        int count = 0;
        for (String id : appPresets.values()) {
            if (id.equals(preset.toString())) count++;
        }
        return count;
    }

    /**
     * The settings of a PC or an app (its layers) with the network profile in use on top.
     */
    public SharedPreferences overlayFor(Context context, StreamTarget target) {
        return overlay(context, networkInUse(), target);
    }

    /** The PC and app of the current stream (null: the main settings alone). */
    public void setSessionTarget(StreamTarget target) {
        sessionTarget = target;
    }

    public void clearSessionTarget() {
        sessionTarget = null;
    }

    public StreamTarget getSessionTarget() {
        return sessionTarget;
    }

    /** The display preset of the current stream, or null. */
    private SettingsProfile networkInUse() {
        return sessionOverride ? profiles.get(sessionProfileId) : null;
    }

    public List<SettingsProfile> ofKind(int kind) {
        List<SettingsProfile> result = new ArrayList<>();
        for (SettingsProfile p : profiles.values()) {
            if (p.getKind() == kind) {
                result.add(p);
            }
        }
        return result;
    }

    public void add(SettingsProfile profile) {
        profiles.put(profile.getUuid(), profile);
        normalize();
        notifyListeners();
        saveIfPossible();
    }

    public void update(SettingsProfile profile) {
        profiles.put(profile.getUuid(), profile);
        normalize();
        notifyListeners();
        saveIfPossible();
    }

    public void delete(UUID uuid) {
        profiles.remove(uuid);
        appPresets.values().removeIf(id -> id.equals(uuid.toString()));
        normalize();
        notifyListeners();
        saveIfPossible();
    }

    /**
     * Moves a profile in the list (the order of the profile list and of the network preset
     * picker). Not saved until saveOrder(), so a drag can move it step by step.
     */
    public void move(int from, int to) {
        move(SettingsProfile.KIND_NETWORK, from, to);
    }

    /**
     * Moves a profile within the list of its kind (positions in that list; for network
     * profiles, the shared list).
     */
    public void move(int kind, int from, int to) {
        List<SettingsProfile> list = kind == SettingsProfile.KIND_NETWORK ? networkOf(null) : ofKind(kind);
        if (from < 0 || from >= list.size() || to < 0 || to >= list.size()) {
            return;
        }
        list.add(to, list.remove(from));
        List<SettingsProfile> others = new ArrayList<>();
        for (SettingsProfile p : profiles.values()) {
            if (!list.contains(p)) others.add(p);
        }
        profiles.clear();
        for (SettingsProfile p : list) {
            profiles.put(p.getUuid(), p);
        }
        for (SettingsProfile p : others) {
            profiles.put(p.getUuid(), p);
        }
    }

    public void saveOrder(Context context) {
        save(context);
        notifyListeners();
    }

    /**
     * Sets which profiles of the shared list are the presets of a network, and its default
     * preset (or null).
     */
    public void setPresetsForNetwork(int networkProfile, Set<UUID> presets, UUID defaultPreset) {
        setPresetsOf(null, networkProfile, presets, defaultPreset);
    }

    private void setPresetsOf(String owner, int networkProfile, Set<UUID> presets, UUID defaultPreset) {
        int bit = 1 << networkProfile;
        for (SettingsProfile p : networkOf(owner)) {
            boolean use = presets.contains(p.getUuid());
            boolean def = use && p.getUuid().equals(defaultPreset);
            p.setNetworkMask(use ? p.getNetworkMask() | bit : p.getNetworkMask() & ~bit);
            p.setDefaultNetworkMask(def ? p.getDefaultNetworkMask() | bit : p.getDefaultNetworkMask() & ~bit);
        }
        normalize();
        notifyListeners();
        saveIfPossible();
    }

    public SettingsProfile getProfile(UUID uuid) {
        return uuid == null ? null : profiles.get(uuid);
    }

    /**
     * Profiles of the shared list tagged for the given network, in list order.
     */
    public List<SettingsProfile> getPresetsForNetwork(int networkProfile) {
        return presetsOf(null, networkProfile);
    }

    private List<SettingsProfile> presetsOf(String owner, int networkProfile) {
        List<SettingsProfile> result = new ArrayList<>();
        for (SettingsProfile p : networkOf(owner)) {
            if (p.isForNetwork(networkProfile)) {
                result.add(p);
            }
        }
        return result;
    }

    /** The default preset of a network in the shared list, or null. */
    public SettingsProfile getDefaultPresetForNetwork(int networkProfile) {
        for (SettingsProfile p : presetsOf(null, networkProfile)) {
            if (p.isDefaultForNetwork(networkProfile)) {
                return p;
            }
        }
        return null;
    }

    /**
     * Updates the network tags of a profile. A network can only have one default preset in a
     * list, so the default bits are removed from every other profile of the same list.
     */
    public void setNetworkTags(SettingsProfile profile, int networkMask, int defaultMask) {
        defaultMask &= networkMask;
        for (SettingsProfile p : networkOf(profile.getPcUuid())) {
            if (!p.getUuid().equals(profile.getUuid())) {
                p.setDefaultNetworkMask(p.getDefaultNetworkMask() & ~defaultMask);
            }
        }
        profile.setNetworkMask(networkMask);
        profile.setDefaultNetworkMask(defaultMask);
        normalize();
    }

    /**
     * Makes the given profile the default preset of a network.
     */
    public void setDefaultForNetwork(int networkProfile, UUID uuid) {
        int bit = 1 << networkProfile;
        SettingsProfile chosen = getProfile(uuid);
        for (SettingsProfile p : networkOf(chosen != null ? chosen.getPcUuid() : null)) {
            boolean def = p.getUuid().equals(uuid) && p.isForNetwork(networkProfile);
            p.setDefaultNetworkMask(def ? p.getDefaultNetworkMask() | bit : p.getDefaultNetworkMask() & ~bit);
        }
        normalize();
        notifyListeners();
        saveIfPossible();
    }

    /**
     * Keeps the rules of the profile list: in each list (shared, or a PC's own) every network
     * that has profiles has exactly one default (the first one in the list if none was chosen).
     */
    private void normalize() {
        java.util.Set<String> owners = new java.util.LinkedHashSet<>();
        owners.add(null);
        for (SettingsProfile p : profiles.values()) {
            if (p.getPcUuid() != null) owners.add(p.getPcUuid());
        }
        for (String owner : owners) {
            normalizeList(networkOf(owner));
        }
    }

    /** [normalize] for one list of display presets. */
    private static void normalizeList(List<SettingsProfile> list) {
        for (int network = 0; network < 3; network++) {
            int bit = 1 << network;
            SettingsProfile first = null;
            boolean hasDefault = false;
            for (SettingsProfile p : list) {
                if (!p.isForNetwork(network)) {
                    p.setDefaultNetworkMask(p.getDefaultNetworkMask() & ~bit);
                    continue;
                }
                if (first == null) first = p;
                if (p.isDefaultForNetwork(network)) {
                    if (hasDefault) {
                        p.setDefaultNetworkMask(p.getDefaultNetworkMask() & ~bit);
                    }
                    hasDefault = true;
                }
            }
            if (!hasDefault && first != null) {
                first.setDefaultNetworkMask(first.getDefaultNetworkMask() | bit);
            }
        }
    }

    /**
     * Use the given profile for the current stream instead of the active profile.
     */
    public void setSessionProfile(UUID uuid) {
        sessionOverride = true;
        sessionProfileId = uuid;
    }

    /**
     * Saves a setting changed during a stream (e.g. a remembered mouse mode). It goes to the main
     * settings, and also to every layer and profile in use that has its own value for it, since
     * their value would otherwise keep hiding the new one.
     */
    public void rememberSetting(Context context, String key, String value) {
        remember(context, key, value);
    }

    /** [rememberSetting] for an int setting such as a seek bar. */
    public void rememberIntSetting(Context context, String key, int value) {
        remember(context, key, value);
    }

    private void remember(Context context, String key, Object value) {
        SettingsLayers.writeSettings(androidx.preference.PreferenceManager.getDefaultSharedPreferences(context),
                java.util.Collections.singletonMap(key, value));
        StreamTarget target = sessionTarget;
        if (target != null && SettingsLayers.OVERRIDABLE.contains(key)) {
            SettingsLayers layers = SettingsLayers.of(context);
            SettingsLayers.Layer app = target.getAppLayer();
            for (SettingsLayers.Layer layer : app != null
                    ? new SettingsLayers.Layer[] {target.getPcLayer(), app} : new SettingsLayers.Layer[] {target.getPcLayer()}) {
                if (layers.has(layer, key)) layers.put(layer, key, value);
            }
        }
        SettingsProfile network = networkInUse();
        if (network != null && network.getOptions() != null && network.getOptions().containsKey(key)
                && ProfileKeys.forKind(network.getKind()).contains(key)) {
            network.getOptions().put(key, value);
            save(context);
        }
    }

    /**
     * Resolution, frame rate and bitrate are part of every profile.
     */
    public static final String[] PINNED_KEYS = {
            "list_resolution",
            "edit_diy_w_h",
            "list_fps",
            "custom_refresh_rate",
            "seekbar_bitrate_kbps",
    };

    /**
     * Values saved while streaming (zoom / pan); they belong to the main settings only.
     */
    public static final String[] RUNTIME_STATE_KEYS = {
            "number_zoom_scale",
            "number_pan_offset_x",
            "number_pan_offset_y",
    };

    /**
     * The app language is set in the main settings only.
     */
    public static final String LANGUAGE_PREF = "list_languages";

    /**
     * Debug switch of the settings screens, also kept out of profiles.
     */
    public static final String UI_DEBUG_LOG_PREF = "checkbox_ui_debug_log";

    /**
     * Whether the power button of a PC card asks first. Main settings only.
     */
    public static final String CONFIRM_PC_POWER_PREF = "checkbox_confirm_pc_power";

    /**
     * Profiles saved before resolution, frame rate and bitrate were always stored take the
     * main settings' values for them, so they no longer change along with the main settings.
     */
    private boolean pinCoreSettings(Context context) {
        Map<String, ?> main = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getAll();
        boolean changed = false;
        for (SettingsProfile profile : profiles.values()) {
            if (profile.getKind() != SettingsProfile.KIND_NETWORK) {
                continue;
            }
            Map<String, Object> options = profile.getOptions();
            if (options == null) {
                options = new java.util.HashMap<>();
                profile.setOptions(options);
            }
            for (String key : PINNED_KEYS) {
                if (!options.containsKey(key) && main.get(key) != null) {
                    options.put(key, main.get(key));
                    changed = true;
                }
            }
            for (String key : RUNTIME_STATE_KEYS) {
                if (options.remove(key) != null) {
                    changed = true;
                }
            }
            if (options.remove(LANGUAGE_PREF) != null) {
                changed = true;
            }
            if (options.remove(UI_DEBUG_LOG_PREF) != null) {
                changed = true;
            }
            if (options.remove(CONFIRM_PC_POWER_PREF) != null) {
                changed = true;
            }
        }
        return changed;
    }

    /** Settings moved to usage profiles by [splitByKind], for a one-time note in the profile list. */
    public static final String SPLIT_MOVED_PREF = "profiles_split_moved";
    /** Device settings dropped from profiles by [splitByKind], for the same note. */
    public static final String SPLIT_DROPPED_PREF = "profiles_split_dropped";

    /**
     * Profiles saved before profiles had kinds hold almost every setting. Each becomes a network
     * profile with only the network settings; its usage settings move to a usage profile of the
     * same name, and device settings are dropped (the main settings apply to them).
     */
    private boolean splitByKind(Context context) {
        int moved = 0;
        int dropped = 0;
        List<SettingsProfile> created = new ArrayList<>();
        for (SettingsProfile profile : profiles.values()) {
            if (profile.getKind() != SettingsProfile.KIND_NETWORK || profile.getOptions() == null) {
                continue;
            }
            Map<String, Object> usage = new LinkedHashMap<>();
            java.util.Iterator<Map.Entry<String, Object>> it = profile.getOptions().entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, Object> e = it.next();
                if (ProfileKeys.NETWORK.contains(e.getKey())) {
                    continue;
                }
                if (ProfileKeys.USAGE.contains(e.getKey())) {
                    usage.put(e.getKey(), e.getValue());
                    moved++;
                } else {
                    dropped++;
                }
                it.remove();
            }
            if (!usage.isEmpty()) {
                long now = System.currentTimeMillis();
                SettingsProfile u = new SettingsProfile(UUID.randomUUID(), profile.getName(), now, now, usage);
                u.setKind(SettingsProfile.KIND_USAGE);
                created.add(u);
            }
        }
        for (SettingsProfile u : created) {
            profiles.put(u.getUuid(), u);
        }
        if (moved == 0 && dropped == 0) {
            return false;
        }
        LimeLog.info("ArtemisProfile: split profiles, " + moved + " usage settings moved, " + dropped + " device settings dropped");
        SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit()
                .putInt(SPLIT_MOVED_PREF, prefs.getInt(SPLIT_MOVED_PREF, 0) + moved)
                .putInt(SPLIT_DROPPED_PREF, prefs.getInt(SPLIT_DROPPED_PREF, 0) + dropped)
                .apply();
        return true;
    }

    /**
     * Moves settings presets linked to apps into the apps' settings layers, once
     * ([LayerMigration]). The profile file and the main settings are backed up first; nothing
     * is changed if the move fails.
     */
    boolean migrateToLayers(Context context, File profilesFile) {
        SharedPreferences main = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        if (main.getInt(LayerMigration.DONE_PREF, 0) >= LayerMigration.VERSION) {
            return false;
        }
        LayerMigration.Result result;
        try {
            result = LayerMigration.plan(profiles, appPresets, activeProfileId, directory(context));
        } catch (Exception e) {
            LimeLog.warning("Settings layers: migration failed, settings kept as they were: " + e);
            return false;
        }
        activeProfileId = null;
        if (!result.isEmpty() || !appPresets.isEmpty()) {
            if (!backup(context, profilesFile, main)) {
                LimeLog.warning("Settings layers: backup failed, migration skipped for now");
                return false;
            }
            SettingsLayers layers = SettingsLayers.of(context);
            for (Map.Entry<SettingsLayers.Layer, Map<String, Object>> e : result.getLayers().entrySet()) {
                layers.putAll(e.getKey(), new LinkedHashMap<>(e.getValue()));
            }
            SettingsLayers.writeSettings(main, new LinkedHashMap<>(result.getMainSettings()));
            appPresets.clear();
            LimeLog.info("Settings layers: " + result.getLayers().size() + " apps got their settings, "
                    + result.getUnmatchedNames().size() + " name links matched no app " + result.getUnmatchedNames());
        }
        main.edit().putInt(LayerMigration.DONE_PREF, LayerMigration.VERSION).apply();
        return true;
    }

    /** Names of the backups [migrateToLayers] leaves next to the profile file. */
    static final String BACKUP_PROFILES = "profiles-before-layers.json";
    static final String BACKUP_MAIN = "main-settings-before-layers.json";

    private static boolean backup(Context context, File profilesFile, SharedPreferences main) {
        File dir = profilesFile.getParentFile();
        try {
            java.nio.file.Files.copy(profilesFile.toPath(), new File(dir, BACKUP_PROFILES).toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            // Files.copy needs API 26; copy by hand below it
            try (java.io.InputStream in = new java.io.FileInputStream(profilesFile);
                 java.io.OutputStream out = new java.io.FileOutputStream(new File(dir, BACKUP_PROFILES))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (IOException e2) {
                return false;
            }
        }
        try (Writer writer = new FileWriter(new File(dir, BACKUP_MAIN))) {
            new Gson().toJson(main.getAll(), writer);
        } catch (Exception e) {
            return false;
        }
        return true;
    }

    public void clearSessionProfile(UUID uuid) {
        if (sessionOverride && (uuid == null ? sessionProfileId == null : uuid.equals(sessionProfileId))) {
            sessionOverride = false;
            sessionProfileId = null;
        }
    }

    public void addListener(ProfileChangeListener listener) {
        listeners.add(listener);
    }

    public void removeListener(ProfileChangeListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        for (ProfileChangeListener listener : listeners) {
            listener.onProfilesChanged();
        }
    }

    private static class ProfilesData {
        List<SettingsProfile> profiles;
        UUID activeProfileId;
        UUID defaultPresetId;
        Map<String, String> appPresets;
    }

    public interface ProfileChangeListener {
        void onProfilesChanged();
    }

    /**
     * The settings of the current stream: the main settings, its PC's and app's layers, and the
     * network profile in use on top.
     */
    public SharedPreferences getOverlayingSharedPreferences(Context context) {
        return overlay(context, networkInUse(), sessionTarget);
    }

    /**
     * The settings layers, lowest first: main settings, then the PC, then the app, then the
     * display preset (network profile). A display preset holds only network settings
     * (ProfileKeys.NETWORK) and wins for them, unless presets are turned off for the PC; every
     * other setting is the app's, else the PC's, else the main one. Any argument may be null.
     */
    public SharedPreferences overlay(Context context, SettingsProfile network, StreamTarget target) {
        SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        boolean presets = true;
        if (target != null) {
            SettingsLayers layers = SettingsLayers.of(context);
            Map<String, Object> pc = layers.values(target.getPcLayer());
            if (!pc.isEmpty()) prefs = new OverlaySharedPreferences(prefs, pc);
            SettingsLayers.Layer appLayer = target.getAppLayer();
            if (appLayer != null) {
                Map<String, Object> app = layers.values(appLayer);
                if (!app.isEmpty()) prefs = new OverlaySharedPreferences(prefs, app);
            }
            presets = layers.presetsEnabled(target.getPcUuid());
        }
        if (presets && network != null && network.getOptions() != null) {
            prefs = new OverlaySharedPreferences(prefs, allowedOptions(network));
        }
        return prefs;
    }

    /**
     * The settings of the current stream with the given network profile in place of the one in use.
     */
    public SharedPreferences getOverlayingSharedPreferences(Context context, SettingsProfile profile) {
        return overlay(context, profile, sessionTarget);
    }

    /**
     * The options of a profile that its kind may hold (see ProfileKeys). Anything else an older
     * profile still has is left out, so it never hides the main settings.
     */
    private static Map<String, Object> allowedOptions(SettingsProfile profile) {
        Set<String> allowed = ProfileKeys.forKind(profile.getKind());
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : profile.getOptions().entrySet()) {
            if (allowed.contains(e.getKey())) {
                result.put(e.getKey(), e.getValue());
            }
        }
        return result;
    }

    /**
     * Wraps a SharedPreferences to override and shadow values from a layer or a profile's options.
     */
    private static class OverlaySharedPreferences implements SharedPreferences {
        private final SharedPreferences base;
        private final Map<String, Object> patch;
        OverlaySharedPreferences(SharedPreferences base, Map<String, Object> patch) {
            this.base = base;
            this.patch = patch;
        }
        @Override public Map<String, ?> getAll() {
            Map<String, Object> combined = new LinkedHashMap<>(base.getAll());
            combined.putAll(patch);
            return combined;
        }
        @Override public String getString(String key, String defValue) {
            Object v = patch.get(key);
            if (v != null) return String.valueOf(v);
            return base.getString(key, defValue);
        }
        @Override public int getInt(String key, int defValue) {
            Object v = patch.get(key);
            if (v instanceof Number) return ((Number) v).intValue();
            return base.getInt(key, defValue);
        }
        @Override public long getLong(String key, long defValue) {
            Object v = patch.get(key);
            if (v instanceof Number) return ((Number) v).longValue();
            return base.getLong(key, defValue);
        }
        @Override public float getFloat(String key, float defValue) {
            Object v = patch.get(key);
            if (v instanceof Number) return ((Number) v).floatValue();
            return base.getFloat(key, defValue);
        }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object v = patch.get(key);
            if (v instanceof Boolean) return (Boolean) v;
            return base.getBoolean(key, defValue);
        }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) {
            Object v = patch.get(key);
            if (v instanceof java.util.Collection) {
                // Profiles read from JSON hold sets as lists
                Set<String> set = new java.util.HashSet<>();
                for (Object o : (java.util.Collection<?>) v) set.add(String.valueOf(o));
                return set;
            }
            return base.getStringSet(key, defValues);
        }
        @Override public boolean contains(String key) {
            return patch.containsKey(key) || base.contains(key);
        }
        @Override public Editor edit() { return base.edit(); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
            base.registerOnSharedPreferenceChangeListener(listener);
        }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
            base.unregisterOnSharedPreferenceChangeListener(listener);
        }
    }

    private boolean saveIfPossible() {
        if (appContext != null) {
            return save(appContext);
        }
        return false;
    }
}