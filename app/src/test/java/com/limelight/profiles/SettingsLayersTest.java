package com.limelight.profiles;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileWriter;
import java.io.Writer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

/**
 * Settings layers (docs/ui/디자인-결정.md 4): which layer wins, display presets over the
 * layers for network settings, and the one-time move from app-linked presets.
 */
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class SettingsLayersTest {
    private static final String BITRATE = "seekbar_bitrate_kbps";
    private static final String MOUSE = "mouse_mode_list";
    private static final String CROWN = "checkbox_enable_crown";
    private static final String FPS = "list_fps";

    private Context context;
    private SharedPreferences main;
    private SettingsLayers layers;

    @BeforeClass
    public static void suppressLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        ProfilesManager.instance = null;
        deleteRecursively(new File(context.getFilesDir(), "profiles"));
        main = PreferenceManager.getDefaultSharedPreferences(context);
        main.edit().clear().putInt(BITRATE, 10000).putString(MOUSE, "0").commit();
        layers = SettingsLayers.of(context);
        context.getSharedPreferences(SettingsLayers.FILE, Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After
    public void tearDown() {
        ProfilesManager.directoryForTests = null;
        ProfilesManager.instance = null;
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    public void appBeatsPcBeatsMain() {
        StreamTarget app = StreamTarget.app("pc-a", "app-1", 1);
        layers.putAll(app.getPcLayer(), map(MOUSE, "1", BITRATE, 20000));
        layers.putAll(app.getAppLayer(), map(MOUSE, "2"));
        ProfilesManager pm = ProfilesManager.getInstance();

        SharedPreferences forApp = pm.overlay(context, null, app);
        assertEquals("2", forApp.getString(MOUSE, null));
        assertEquals(20000, forApp.getInt(BITRATE, 0));

        assertEquals("1", pm.overlay(context, null, StreamTarget.pc("pc-a")).getString(MOUSE, null));
        SharedPreferences otherPc = pm.overlay(context, null, StreamTarget.app("pc-b", "app-1", 1));
        assertEquals("0", otherPc.getString(MOUSE, null));
        assertEquals(10000, otherPc.getInt(BITRATE, 0));
        assertEquals("0", pm.overlay(context, null, null).getString(MOUSE, null));
    }

    @Test
    public void displayPresetWinsNetworkSettingsUnlessTurnedOff() {
        StreamTarget app = StreamTarget.app("pc-a", "app-1", 1);
        layers.putAll(app.getAppLayer(), map(BITRATE, 20000, MOUSE, "2"));
        SettingsProfile preset = new SettingsProfile(UUID.randomUUID(), "LAN", 0, 0,
                map(BITRATE, 50000, MOUSE, "9"));
        ProfilesManager pm = ProfilesManager.getInstance();

        SharedPreferences on = pm.overlay(context, preset, app);
        assertEquals(50000, on.getInt(BITRATE, 0));
        // A display preset holds network settings only: its mouse mode is ignored
        assertEquals("2", on.getString(MOUSE, null));

        layers.setPresetsEnabled("pc-a", false);
        assertFalse(layers.presetsEnabled("pc-a"));
        assertEquals(20000, pm.overlay(context, preset, app).getInt(BITRATE, 0));
        assertTrue(layers.presetsEnabled("pc-b"));
    }

    @Test
    public void sessionTargetIsWhatStreamsRead() {
        StreamTarget app = StreamTarget.app("pc-a", null, 7);
        assertEquals("pc-a/#7", app.getAppKey());
        layers.put(app.getAppLayer(), MOUSE, "2");
        ProfilesManager pm = ProfilesManager.getInstance();
        pm.setSessionTarget(app);
        assertEquals("2", pm.getOverlayingSharedPreferences(context).getString(MOUSE, null));
        pm.clearSessionTarget();
        assertEquals("0", pm.getOverlayingSharedPreferences(context).getString(MOUSE, null));
    }

    @Test
    public void rememberedSettingUpdatesTheLayerThatHoldsIt() {
        StreamTarget app = StreamTarget.app("pc-a", "app-1", 1);
        layers.put(app.getAppLayer(), MOUSE, "2");
        ProfilesManager pm = ProfilesManager.getInstance();
        pm.load(context);
        pm.setSessionTarget(app);
        pm.rememberSetting(context, MOUSE, "3");
        assertEquals("3", main.getString(MOUSE, null));
        assertEquals("3", layers.values(app.getAppLayer()).get(MOUSE));
        assertFalse(layers.has(app.getPcLayer(), MOUSE));
    }

    @Test
    public void countClearAndForgetPc() {
        SettingsLayers.Layer pc = SettingsLayers.Layer.pc("pc-a");
        SettingsLayers.Layer app = SettingsLayers.Layer.app("pc-a/app-1");
        SettingsLayers.Layer otherApp = SettingsLayers.Layer.app("pc-b/app-1");
        layers.putAll(pc, map(MOUSE, "1"));
        layers.putAll(app, map(MOUSE, "2", CROWN, true, BITRATE, 30000.0));
        layers.putAll(otherApp, map(MOUSE, "2"));
        assertEquals(3, layers.count(app));
        // Numbers read from JSON come as doubles; whole ones are stored as ints
        assertEquals(30000, layers.values(app).get(BITRATE));

        layers.remove(app, CROWN);
        assertEquals(2, layers.count(app));
        layers.setPresetsEnabled("pc-a", false);
        layers.purgePc("pc-a");
        assertEquals(0, layers.count(pc));
        assertEquals(0, layers.count(app));
        assertTrue(layers.presetsEnabled("pc-a"));
        assertEquals(1, layers.count(otherApp));
        layers.clear(otherApp);
        assertEquals(0, layers.count(otherApp));
    }

    @Test(expected = IllegalArgumentException.class)
    public void deviceSettingsAreNotLayered() {
        layers.put(SettingsLayers.Layer.pc("pc-a"), ProfilesManager.LANGUAGE_PREF, "ko");
    }

    // --- Migration ---

    private static final String USAGE_GAME = "11111111-1111-1111-1111-111111111111";
    private static final String USAGE_WORK = "22222222-2222-2222-2222-222222222222";
    private static final String USAGE_ACTIVE = "33333333-3333-3333-3333-333333333333";
    private static final String NETWORK_LAN = "44444444-4444-4444-4444-444444444444";

    /** A profile file as saved before settings layers. */
    private File writeOldProfiles() throws Exception {
        String json = "{\"profiles\":["
                + "{\"uuid\":\"" + USAGE_GAME + "\",\"name\":\"Game\",\"kind\":1,\"options\":{\"mouse_mode_list\":\"2\",\"checkbox_enable_crown\":true,\"list_fps\":\"120\"}},"
                + "{\"uuid\":\"" + USAGE_WORK + "\",\"name\":\"Work\",\"kind\":1,\"options\":{\"mouse_mode_list\":\"3\",\"seekbar_touchpad_sensitivity_opacity\":150}},"
                + "{\"uuid\":\"" + USAGE_ACTIVE + "\",\"name\":\"Always\",\"kind\":1,\"options\":{\"checkbox_host_audio\":true}},"
                + "{\"uuid\":\"" + NETWORK_LAN + "\",\"name\":\"LAN\",\"kind\":0,\"networkMask\":1,\"defaultNetworkMask\":1,\"options\":{\"seekbar_bitrate_kbps\":80000,\"list_resolution\":\"3840x2160\",\"edit_diy_w_h\":\"\",\"list_fps\":\"120\",\"custom_refresh_rate\":\"\"}}"
                + "],\"activeProfileId\":\"" + USAGE_ACTIVE + "\",\"appPresets\":{"
                + "\"*/Steam\":\"" + USAGE_GAME + "\","
                + "\"*/Ghost\":\"" + USAGE_GAME + "\","
                + "\"pc-b/#5\":\"" + USAGE_WORK + "\","
                + "\"pc-b/desk\":\"" + USAGE_WORK + "\"}}";
        File dir = new File(context.getFilesDir(), "profiles");
        assertTrue(dir.mkdirs() || dir.isDirectory());
        File file = new File(dir, "profiles.json");
        try (Writer w = new FileWriter(file)) {
            w.write(json);
        }
        return file;
    }

    private static LayerMigration.AppDirectory directory() {
        return new LayerMigration.AppDirectory() {
            @Override public List<String> pcUuids() {
                return Arrays.asList("pc-a", "pc-b");
            }
            @Override public List<LayerMigration.App> apps(String pc) {
                if (pc.equals("pc-a")) {
                    return Collections.singletonList(new LayerMigration.App("steam-a", 1, "Steam"));
                }
                return Arrays.asList(new LayerMigration.App(null, 5, "Steam"),
                        new LayerMigration.App("desk", 2, "Desktop"));
            }
        };
    }

    @Test
    public void migrationMovesAppPresetsIntoAppLayers() throws Exception {
        File file = writeOldProfiles();
        ProfilesManager.directoryForTests = directory();
        ProfilesManager pm = ProfilesManager.getInstance();
        assertTrue(pm.load(context));

        // A preset linked by name: every known app of that name, usage settings only
        Map<String, Object> steamA = layers.values(SettingsLayers.Layer.app("pc-a/steam-a"));
        assertEquals("2", steamA.get(MOUSE));
        assertEquals(true, steamA.get(CROWN));
        assertFalse(steamA.containsKey(FPS));
        // A link to this app of this PC takes the place of the name link: v20.2.6.7 used only one of them
        Map<String, Object> steamB = layers.values(SettingsLayers.Layer.app("pc-b/#5"));
        assertEquals("3", steamB.get(MOUSE));
        assertEquals(150, steamB.get("seekbar_touchpad_sensitivity_opacity"));
        assertFalse(steamB.containsKey(CROWN));
        assertEquals("3", layers.values(SettingsLayers.Layer.app("pc-b/desk")).get(MOUSE));

        // The active usage profile went into the main settings
        assertTrue(main.getBoolean("checkbox_host_audio", false));
        // Links are gone; display presets are untouched
        assertEquals("{}", com.google.gson.JsonParser.parseString(new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8))
                .getAsJsonObject().get("appPresets").toString());
        assertEquals(NETWORK_LAN, pm.getDefaultPresetForNetwork(0).getUuid().toString());
        assertEquals(80000, pm.overlay(context, pm.getDefaultPresetForNetwork(0),
                StreamTarget.app("pc-a", "steam-a", 1)).getInt(BITRATE, 0));

        // Backups of the old files, and the move is recorded
        assertTrue(new File(file.getParentFile(), ProfilesManager.BACKUP_PROFILES).exists());
        assertTrue(new File(file.getParentFile(), ProfilesManager.BACKUP_MAIN).exists());
        assertEquals(LayerMigration.VERSION, main.getInt(LayerMigration.DONE_PREF, 0));
    }

    /** Up to v20.2.6.4 a profile held settings of all kinds, and the active one was in use everywhere. */
    @Test
    public void activeProfileFromBeforeKindsGoesIntoMainSettingsWhole() throws Exception {
        String active = "88888888-8888-8888-8888-888888888888";
        File file = writeOldProfiles();
        try (Writer w = new FileWriter(file)) {
            w.write("{\"profiles\":["
                    + "{\"uuid\":\"" + active + "\",\"name\":\"Mine\",\"options\":{\"seekbar_bitrate_kbps\":50000,\"mouse_mode_list\":\"2\",\"current_config_id\":3}},"
                    + "{\"uuid\":\"" + USAGE_WORK + "\",\"name\":\"Other\",\"options\":{\"mouse_mode_list\":\"3\"}}"
                    + "],\"activeProfileId\":\"" + active + "\"}");
        }
        restart(context);
        assertEquals(50000, main.getInt(BITRATE, 0));
        assertEquals("2", main.getString(MOUSE, ""));
        // Read as a long, which an int would break
        assertEquals(3L, main.getLong("current_config_id", 0));
        // Once only
        main.edit().putString(MOUSE, "4").commit();
        restart(context);
        assertEquals("4", main.getString(MOUSE, ""));
    }

    @Test
    public void migrationRunsOnce() throws Exception {
        writeOldProfiles();
        ProfilesManager.directoryForTests = directory();
        ProfilesManager.getInstance().load(context);
        SettingsLayers.Layer steamA = SettingsLayers.Layer.app("pc-a/steam-a");
        layers.put(steamA, MOUSE, "5");

        // Later starts read the saved file, which has no links left, and never move again
        ProfilesManager.instance = null;
        ProfilesManager.getInstance().load(context);
        assertEquals("5", layers.values(steamA).get(MOUSE));
    }

    @Test
    public void migrationPlanKeepsUnmatchedNames() {
        Map<UUID, SettingsProfile> profiles = new java.util.LinkedHashMap<>();
        SettingsProfile game = new SettingsProfile(UUID.fromString(USAGE_GAME), "Game", 0, 0, map(MOUSE, "2"));
        game.setKind(SettingsProfile.KIND_USAGE);
        profiles.put(game.getUuid(), game);
        Map<String, String> links = new HashMap<>();
        links.put("*/Ghost", USAGE_GAME);
        LayerMigration.Result result = LayerMigration.plan(profiles, links, null, directory());
        assertTrue(result.getLayers().isEmpty());
        assertEquals(Collections.singletonList("Ghost"), result.getUnmatchedNames());
        assertFalse(result.getClearActive());
    }

    @Test
    public void oldFixedNetworkProfileGoesIntoMainSettings() {
        Map<UUID, SettingsProfile> profiles = new java.util.LinkedHashMap<>();
        SettingsProfile fixed = new SettingsProfile(UUID.randomUUID(), "Always", 0, 0, map(BITRATE, 60000.0, MOUSE, "2"));
        profiles.put(fixed.getUuid(), fixed);
        LayerMigration.Result result = LayerMigration.plan(profiles, new HashMap<>(), fixed.getUuid(), directory());
        assertTrue(result.getClearActive());
        // A network profile holds network settings only
        assertEquals(60000.0, result.getMainSettings().get(BITRATE));
        assertFalse(result.getMainSettings().containsKey(MOUSE));
    }

    private static final String FORCED_ON = "55555555-5555-5555-5555-555555555555";
    private static final String FORCED_OFF = "66666666-6666-6666-6666-666666666666";
    private static final String OWN_UNTAGGED = "77777777-7777-7777-7777-777777777777";

    /** As v20.2.6.7 saves it: two profiles used on every network, one of them on, beside presets of other kinds. */
    private File writeForcedProfiles() throws Exception {
        String five = "\"list_resolution\":\"1920x1080\",\"edit_diy_w_h\":\"\",\"list_fps\":\"60\",\"custom_refresh_rate\":\"\",\"seekbar_bitrate_kbps\":";
        String json = "{\"profiles\":["
                + "{\"uuid\":\"" + FORCED_OFF + "\",\"name\":\"Off\",\"kind\":0,\"networkMask\":0,\"options\":{" + five + "11000}},"
                + "{\"uuid\":\"" + FORCED_ON + "\",\"name\":\"On\",\"kind\":0,\"networkMask\":0,\"options\":{" + five + "22000}},"
                + "{\"uuid\":\"" + NETWORK_LAN + "\",\"name\":\"LAN\",\"kind\":0,\"networkMask\":1,\"defaultNetworkMask\":1,\"options\":{" + five + "33000}},"
                + "{\"uuid\":\"" + OWN_UNTAGGED + "\",\"name\":\"Own\",\"kind\":0,\"networkMask\":0,\"pcUuid\":\"pc-a\",\"options\":{" + five + "44000}},"
                + "{\"uuid\":\"" + USAGE_GAME + "\",\"name\":\"Game\",\"kind\":1,\"options\":{\"mouse_mode_list\":\"2\"}}"
                + "],\"activeProfileId\":\"" + FORCED_ON + "\",\"appPresets\":{}}";
        File file = writeOldProfiles();
        try (Writer w = new FileWriter(file)) {
            w.write(json);
        }
        return file;
    }

    private static String read(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static ProfilesManager restart(Context context) {
        ProfilesManager.instance = null;
        ProfilesManager pm = ProfilesManager.getInstance();
        assertTrue(pm.load(context));
        return pm;
    }

    @Test
    public void updateDeletesOnlyForcedProfilesThatAreOff() throws Exception {
        File file = writeForcedProfiles();
        String before = read(file);
        ProfilesManager.directoryForTests = directory();
        // The second start reads what the first one saved
        for (int start = 0; start < 2; start++) {
            ProfilesManager pm = restart(context);
            assertNull(pm.getProfile(UUID.fromString(FORCED_OFF)));
            for (String kept : new String[] {FORCED_ON, NETWORK_LAN, OWN_UNTAGGED, USAGE_GAME}) {
                assertNotNull(kept, pm.getProfile(UUID.fromString(kept)));
            }
            assertEquals(33000.0, pm.getDefaultPresetForNetwork(0).getOptions().get(BITRATE));
            // The one that was on goes on being used, as the main settings
            assertEquals(22000, main.getInt(BITRATE, 0));
        }
        assertFalse(read(file).contains(FORCED_OFF));
        assertFalse(read(file).contains("activeProfileId"));
        // The backup is the file as it was
        assertEquals(before, read(new File(file.getParentFile(), ProfilesManager.BACKUP_PROFILES)));
    }

    @Test
    public void presetsOfANewInstallAreNeverTakenForForcedOnes() {
        ProfilesManager pm = restart(context);
        SettingsProfile untagged = network("New", 5000, 0);
        pm.add(untagged);
        assertNotNull(restart(context).getProfile(untagged.getUuid()));
    }

    @Test
    public void forcedProfilesAloneAreBackedUpToo() throws Exception {
        File file = writeForcedProfiles();
        String before = read(file).replace("\"activeProfileId\":\"" + FORCED_ON + "\",", "");
        try (Writer w = new FileWriter(file)) {
            w.write(before);
        }
        ProfilesManager pm = restart(context);
        assertNull(pm.getProfile(UUID.fromString(FORCED_OFF)));
        assertNull(pm.getProfile(UUID.fromString(FORCED_ON)));
        assertEquals(before, read(new File(file.getParentFile(), ProfilesManager.BACKUP_PROFILES)));
        assertEquals(10000, main.getInt(BITRATE, 0));
    }

    @Test
    public void nothingIsDeletedWithoutABackup() throws Exception {
        for (String name : new String[] {ProfilesManager.BACKUP_PROFILES, ProfilesManager.BACKUP_MAIN}) {
            setUp();
            File file = writeForcedProfiles();
            // A folder of that name: the backup cannot be written
            File inTheWay = new File(file.getParentFile(), name);
            assertTrue(inTheWay.mkdir());
            ProfilesManager pm = restart(context);
            for (String kept : new String[] {FORCED_OFF, FORCED_ON, NETWORK_LAN, OWN_UNTAGGED, USAGE_GAME}) {
                assertNotNull(kept, pm.getProfile(UUID.fromString(kept)));
            }
            assertEquals(10000, main.getInt(BITRATE, 0));
            assertEquals(0, main.getInt(LayerMigration.DONE_PREF, 0));

            // Saved in the meantime, it still knows which one is on, so the next start does the same as the first would have
            pm.add(network("New", 5000, 2));
            assertTrue(inTheWay.delete());
            pm = restart(context);
            assertNull(pm.getProfile(UUID.fromString(FORCED_OFF)));
            assertNotNull(pm.getProfile(UUID.fromString(FORCED_ON)));
            assertEquals(22000, main.getInt(BITRATE, 0));
            assertEquals(LayerMigration.VERSION, main.getInt(LayerMigration.DONE_PREF, 0));
        }
    }

    // --- Display presets of each PC ---

    private static SettingsProfile network(String name, int bitrate, int mask) {
        SettingsProfile p = new SettingsProfile(UUID.randomUUID(), name, 0, 0, map(BITRATE, bitrate));
        p.setNetworkMask(mask);
        return p;
    }

    @Test
    public void pcWithoutOwnListUsesTheSharedOne() {
        ProfilesManager pm = ProfilesManager.getInstance();
        pm.load(context);
        SettingsProfile lan = network("LAN", 80000, 1);
        pm.add(lan);
        assertFalse(pm.hasOwnPresets("pc-a"));
        assertNull(pm.presetOwner("pc-a"));
        assertEquals(Collections.singletonList(lan), pm.getPresetsForNetwork("pc-a", 0));
        assertEquals(lan, pm.getDefaultPresetForNetwork("pc-a", 0));
    }

    @Test
    public void ownListIsACopyAndChangesOnlyThatPc() {
        ProfilesManager pm = ProfilesManager.getInstance();
        pm.load(context);
        SettingsProfile lan = network("LAN", 80000, 1);
        SettingsProfile fast = network("Fast", 100000, 1);
        pm.add(lan);
        pm.add(fast);

        List<SettingsProfile> own = pm.ensureOwnPresets("pc-a");
        assertEquals(2, own.size());
        assertNotEquals(lan.getUuid(), own.get(0).getUuid());
        assertEquals("LAN", own.get(0).getName());
        assertEquals("pc-a", own.get(0).getPcUuid());
        assertEquals(own.get(0), pm.getDefaultPresetForNetwork("pc-a", 0));
        // Calling again keeps the list
        assertEquals(own, pm.ensureOwnPresets("pc-a"));

        // A default chosen in the PC's list does not touch the shared list, and back
        pm.setDefaultForNetwork(0, own.get(1).getUuid());
        assertEquals(own.get(1), pm.getDefaultPresetForNetwork("pc-a", 0));
        assertEquals(lan, pm.getDefaultPresetForNetwork(0));
        assertEquals(lan, pm.getDefaultPresetForNetwork("pc-b", 0));
        pm.setPresetsForNetwork(0, Collections.singleton(fast.getUuid()), fast.getUuid());
        assertEquals(2, pm.getPresetsForNetwork("pc-a", 0).size());
        assertEquals(Collections.singletonList(fast), pm.getPresetsForNetwork("pc-b", 0));

        // The shared list (the old settings screen) never shows a PC's presets
        assertEquals(Arrays.asList(lan, fast), pm.getProfiles());

        // Saved and read back with their owner
        ProfilesManager.instance = null;
        ProfilesManager fresh = ProfilesManager.getInstance();
        fresh.load(context);
        assertTrue(fresh.hasOwnPresets("pc-a"));
        assertEquals(own.get(1).getUuid(), fresh.getDefaultPresetForNetwork("pc-a", 0).getUuid());

        fresh.dropOwnPresets("pc-a");
        assertFalse(fresh.hasOwnPresets("pc-a"));
        assertEquals(2, fresh.getProfiles().size());
    }

    private void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        f.delete();
    }
}
