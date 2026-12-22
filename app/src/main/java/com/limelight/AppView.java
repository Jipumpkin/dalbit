package com.limelight;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsLayers;
import com.limelight.profiles.SettingsProfile;
import com.limelight.profiles.StreamTarget;
import com.limelight.ui.apps.AppAction;
import com.limelight.ui.apps.AppCard;
import com.limelight.ui.apps.AppListModel;
import com.limelight.ui.apps.AppScreenActions;
import com.limelight.ui.apps.AppScreenKt;
import com.limelight.ui.apps.ChipPreset;
import com.limelight.ui.apps.NetworkChip;
import com.limelight.utils.CacheHelper;
import com.limelight.utils.Dialog;
import com.limelight.utils.NetworkPresetPicker;
import com.limelight.utils.NetworkProfileDetector;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.app.Activity;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import org.xmlpull.v1.XmlPullParserException;

/**
 * The apps of one PC. The screen is Compose ({@link com.limelight.ui.apps.AppScreenKt}); this
 * activity keeps the data: polling the PC, starting and quitting apps, hiding, shortcuts.
 */
public class AppView extends AppCompatActivity {
    private String uuidString;
    private ShortcutHelper shortcutHelper;

    private ComputerDetails computer;
    private ComputerManagerService.ApplistPoller poller;
    private SpinnerDialog blockingLoadSpinner;
    private String lastRawApplist;
    private int lastRunningAppId;
    private boolean suspendGridUpdates;
    private boolean inForeground;
    private final HashSet<Integer> hiddenAppIds = new HashSet<>();

    private PreferenceConfiguration prefConfig;
    private AppListModel model;
    /** The network of the header chip (NetworkProfileDetector), or -1 before it is known. */
    private int chipNetwork = -1;

    public final static String HIDDEN_APPS_PREF_FILENAME = "HiddenApps";

    public final static String NAME_EXTRA = "Name";
    public final static String UUID_EXTRA = "UUID";
    public final static String NEW_PAIR_EXTRA = "NewPair";
    public final static String SHOW_HIDDEN_APPS_EXTRA = "ShowHiddenApps";

    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        public void onServiceConnected(ComponentName className, IBinder binder) {
            final ComputerManagerService.ComputerManagerBinder localBinder =
                    ((ComputerManagerService.ComputerManagerBinder)binder);

            // Wait in a separate thread to avoid stalling the UI
            new Thread() {
                @Override
                public void run() {
                    // Wait for the binder to be ready
                    localBinder.waitForReady();

                    // Get the computer object
                    boolean debugPc = com.limelight.utils.DebugStream.isDebugPc(uuidString);
                    if (debugPc) {
                        // The pretend PC: its apps and cover art are written to the caches
                        com.limelight.utils.DebugStream.ensureApps(AppView.this);
                        computer = com.limelight.utils.DebugStream.pcDetails();
                    } else {
                        computer = localBinder.getComputer(uuidString);
                    }
                    if (computer == null) {
                        finish();
                        return;
                    }
                    // Now the PC's address is known: the network chip can tell the network
                    runOnUiThread(AppView.this::refreshChip);

                    // Add a launcher shortcut for this PC (forced, since this is user interaction)
                    if (!debugPc) {
                        shortcutHelper.createAppViewShortcut(computer, true, getIntent().getBooleanExtra(NEW_PAIR_EXTRA, false));
                        shortcutHelper.reportComputerShortcutUsed(computer);
                    }

                    model.attach(computer, localBinder.getUniqueId());

                    // Now make the binder visible
                    managerBinder = localBinder;

                    // Load the app list with cached data (if possible).
                    // This must be done _before_ startComputerUpdates()
                    // so the initial serverinfo response can update the running app.
                    populateAppGridWithCache();

                    // Start updates
                    startComputerUpdates();
                }
            }.start();
        }

        public void onServiceDisconnected(ComponentName className) {
            managerBinder = null;
        }
    };

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        this.prefConfig = PreferenceConfiguration.readPreferences(this);
    }

    private void startComputerUpdates() {
        // Don't start polling if we're not bound or in the foreground
        if (managerBinder == null || !inForeground) {
            return;
        }

        managerBinder.startPolling(new ComputerManagerListener() {
            @Override
            public void notifyComputerUpdated(final ComputerDetails details) {
                // Do nothing if updates are suspended
                if (suspendGridUpdates) {
                    return;
                }

                // Don't care about other computers
                if (!details.uuid.equalsIgnoreCase(uuidString)) {
                    return;
                }

                if (details.state == ComputerDetails.State.OFFLINE) {
                    // The PC is unreachable now
                    AppView.this.runOnUiThread(() -> {
                        Toast.makeText(AppView.this, R.string.lost_connection, Toast.LENGTH_SHORT).show();
                        finish();
                    });
                    return;
                }

                // Close immediately if the PC is no longer paired
                if (details.state == ComputerDetails.State.ONLINE && details.pairState != PairingManager.PairState.PAIRED) {
                    AppView.this.runOnUiThread(() -> {
                        // Disable shortcuts referencing this PC for now
                        shortcutHelper.disableComputerShortcut(details,
                                getResources().getString(R.string.scut_not_paired));
                        Toast.makeText(AppView.this, R.string.scut_not_paired, Toast.LENGTH_SHORT).show();
                        finish();
                    });
                    return;
                }

                // App list is the same or empty
                if (details.rawAppList == null || details.rawAppList.equals(lastRawApplist)) {
                    // Let's check if the running app ID changed
                    if (details.runningGameId != lastRunningAppId) {
                        lastRunningAppId = details.runningGameId;
                        updateUiWithServerinfo(details);
                    }
                    return;
                }

                lastRunningAppId = details.runningGameId;
                lastRawApplist = details.rawAppList;

                try {
                    updateUiWithAppList(NvHTTP.getAppListByReader(new StringReader(details.rawAppList)));
                    updateUiWithServerinfo(details);

                    if (blockingLoadSpinner != null) {
                        blockingLoadSpinner.dismiss();
                        blockingLoadSpinner = null;
                    }
                } catch (XmlPullParserException | IOException e) {
                    e.printStackTrace();
                }
            }
        });

        if (poller == null) {
            poller = managerBinder.createAppListPoller(computer);
        }
        poller.start();
    }

    private void stopComputerUpdates() {
        if (poller != null) {
            poller.stop();
        }

        if (managerBinder != null) {
            managerBinder.stopPolling();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Assume we're in the foreground when created to avoid a race
        // between binding to CMS and onResume()
        inForeground = true;

        shortcutHelper = new ShortcutHelper(this);

        UiHelper.setLocale(this);

        uuidString = getIntent().getStringExtra(UUID_EXTRA);
        String computerName = getIntent().getStringExtra(NAME_EXTRA);
        setTitle(computerName);

        model = new AppListModel(this);
        model.setPcName(computerName != null ? computerName : "");
        model.setShowHidden(getIntent().getBooleanExtra(SHOW_HIDDEN_APPS_EXTRA, false));

        SharedPreferences hiddenAppsPrefs = getSharedPreferences(HIDDEN_APPS_PREF_FILENAME, MODE_PRIVATE);
        for (String hiddenAppIdStr : hiddenAppsPrefs.getStringSet(uuidString, new HashSet<String>())) {
            hiddenAppIds.add(Integer.parseInt(hiddenAppIdStr));
        }

        AppScreenKt.showAppScreen(this, model, actions);

        // Allow floating expanded PiP overlays while browsing apps
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setShouldDockBigOverlays(false);
        }

        // The Compose screen places itself by the insets (and draws its own status line)
        UiHelper.notifyNewComposeRoot(this);

        this.prefConfig = PreferenceConfiguration.readPreferences(this);

        // Bind to the computer manager service
        bindService(new Intent(this, ComputerManagerService.class), serviceConnection,
                Service.BIND_AUTO_CREATE);
    }

    // ---- what the screen asks for ---------------------------------------------------------------

    private final AppScreenActions actions = new AppScreenActions() {
        @Override
        public void back() {
            getOnBackPressedDispatcher().onBackPressed();
        }

        @Override
        public void openSettings() {
            startActivity(new Intent(AppView.this, com.limelight.preferences.StreamSettings.class));
        }

        @Override
        public void editPresets() {
            if (computer != null && com.limelight.ui.settings.SettingsEntry.available(AppView.this)) {
                com.limelight.ui.settings.SettingsEntry.openPresets(AppView.this,
                        com.limelight.ui.settings.PcChoice.of(computer));
                return;
            }
            startActivity(new Intent(AppView.this, ProfilesActivity.class));
        }

        @Override
        public void refresh() {
            if (poller != null) {
                poller.pollNow();
            }
        }

        @Override
        public void pcDetails() {
            if (computer != null) {
                com.limelight.utils.PcDetailsDialog.show(AppView.this, managerBinder, uuidString, computer);
            }
        }

        @Override
        public void chooseNextPreset(@NonNull String uuid) {
            if (computer == null || chipNetwork < 0) return;
            NetworkPresetPicker.setNextPreset(AppView.this, computer.uuid, chipNetwork, uuid);
            refreshChip();
        }

        @Override
        public void launch(@NonNull AppCard card) {
            if (computer == null) return;
            NvApp app = card.getApp();
            if (com.limelight.utils.DebugStream.isDebugPc(uuidString)) {
                Intent start = com.limelight.utils.DebugStream.startIntent(
                        AppView.this, app.getAppName(), app.getAppId());
                if (!NetworkPresetPicker.isEnabled(AppView.this)) {
                    startActivity(start);
                    return;
                }
                ComputerDetails pc = com.limelight.utils.DebugStream.pcDetails();
                pc.activeAddress = new ComputerDetails.AddressTuple(chipAddress(), com.limelight.nvstream.http.NvHTTP.DEFAULT_HTTP_PORT);
                NetworkPresetPicker.pick(AppView.this, app, pc, extras -> {
                    if (extras != null) start.putExtras(extras);
                    startActivity(start);
                });
                return;
            }
            // Its settings decide whether it starts on a virtual display
            boolean virtual = ServerHelper.usesVirtualDisplay(AppView.this, computer, app);
            if (lastRunningAppId == app.getAppId()) {
                // Resume is the same as start for us
                ServerHelper.doStart(AppView.this, app, computer, managerBinder, virtual);
            } else {
                startApp(app, virtual, lastRunningAppId != 0);
            }
        }

        @Override
        public void action(@NonNull AppCard card, @NonNull AppAction action) {
            onAppAction(card, action);
        }

        @Override
        public boolean usesVirtualDisplay(@NonNull AppCard card) {
            return computer != null && ServerHelper.usesVirtualDisplay(AppView.this, computer, card.getApp());
        }

        @Override
        public kotlin.Pair<String, Integer> pcTarget() {
            String host = chipAddress();
            if (host == null) return null;
            int port = computer != null && computer.activeAddress != null && computer.activeAddress.port > 0
                    ? computer.activeAddress.port : com.limelight.nvstream.http.NvHTTP.DEFAULT_HTTP_PORT;
            return new kotlin.Pair<>(host, port);
        }

        @Override
        public void networkTest() {
            com.limelight.utils.ServerHelper.doNetworkTest(AppView.this);
        }

        @Override
        public boolean virtualDisplayReady() {
            return computer != null && computer.vDisplaySupported && computer.vDisplayDriverReady;
        }
    };

    /** Starts an app, asking first if a running app must quit or the virtual display isn't ready. */
    private void startApp(NvApp app, boolean virtualDisplay, boolean quitFirst) {
        Runnable go = () -> ServerHelper.doStart(this, app, computer, managerBinder, virtualDisplay);
        Runnable confirmed = quitFirst ? () -> UiHelper.displayQuitConfirmationDialog(this, go, null) : go;
        if (virtualDisplay && !(computer.vDisplaySupported && computer.vDisplayDriverReady)) {
            UiHelper.displayVdisplayConfirmationDialog(this, computer, confirmed, null);
        } else {
            confirmed.run();
        }
    }

    private void onAppAction(AppCard card, AppAction action) {
        if (computer == null) return;
        final NvApp app = card.getApp();
        boolean virtual = ServerHelper.usesVirtualDisplay(this, computer, app);
        switch (action) {
            case START:
                actions.launch(card);
                break;
            case START_OTHER_DISPLAY:
                startApp(app, !virtual, false);
                break;
            case RESUME:
                ServerHelper.doStart(this, app, computer, managerBinder, virtual);
                break;
            case QUIT_AND_START:
                startApp(app, virtual, true);
                break;
            case QUIT_AND_START_OTHER_DISPLAY:
                startApp(app, !virtual, true);
                break;
            case QUIT:
                UiHelper.displayQuitConfirmationDialog(this, () -> {
                    suspendGridUpdates = true;
                    ServerHelper.doQuit(AppView.this, computer, app, managerBinder, () -> {
                        // Trigger a poll immediately
                        suspendGridUpdates = false;
                        if (poller != null) {
                            poller.pollNow();
                        }
                    });
                }, null);
                break;
            case APP_SETTINGS:
                if (computer != null && com.limelight.ui.settings.SettingsEntry.available(this)) {
                    com.limelight.ui.settings.SettingsEntry.open(this, com.limelight.ui.settings.PcChoice.of(computer),
                            new com.limelight.ui.settings.AppChoice(
                                    com.limelight.profiles.ProfilesManager.appKey(computer.uuid, app.getAppUUID(), app.getAppId()),
                                    app.getAppName()));
                } else {
                    com.limelight.utils.AppPresetDialog.show(this, computer, app);
                }
                break;
            case DETAILS:
                Dialog.displayDialog(this, getResources().getString(R.string.title_details), app.toString(), false);
                break;
            case SHORTCUT:
                if (card.getArtBitmap() == null
                        || !shortcutHelper.createPinnedGameShortcut(computer, app, card.getArtBitmap())) {
                    Toast.makeText(this, getResources().getString(R.string.unable_to_pin_shortcut), Toast.LENGTH_LONG).show();
                }
                break;
            case EXPORT_LAUNCHER:
                if (app.getAppUUID() == null || app.getAppUUID().isEmpty()) {
                    UiHelper.displayConfirmationDialog(
                            this,
                            getResources().getString(R.string.title_export_sunshine_launcher_file),
                            getResources().getString(R.string.message_export_sunshine_launcher_file),
                            getResources().getString(R.string.proceed),
                            getResources().getString(R.string.cancel),
                            () -> shortcutHelper.exportLauncherFile(computer, app),
                            null
                    );
                } else {
                    shortcutHelper.exportLauncherFile(computer, app);
                }
                break;
            case TOGGLE_HIDDEN:
                if (card.getHidden()) {
                    hiddenAppIds.remove(app.getAppId());
                } else {
                    hiddenAppIds.add(app.getAppId());
                }
                updateHiddenApps();
                break;
        }
    }

    // ---- header chip --------------------------------------------------------------------------

    /** Finds the network towards the PC (off the main thread), then fills the chip. */
    private void refreshChip() {
        if (computer == null) return;
        final String host = chipAddress();
        new Thread(() -> {
            final int network = NetworkProfileDetector.detect(this, host);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    chipNetwork = network;
                    model.setChip(buildChip(network));
                }
            });
        }).start();
    }

    private NetworkChip buildChip(int network) {
        int colorRes = network == NetworkProfileDetector.PROFILE_LOCAL ? R.color.profileGroupLocal
                : network == NetworkProfileDetector.PROFILE_METERED ? R.color.profileGroupMetered
                : R.color.profileGroupRemote;
        long color = ContextCompat.getColor(this, colorRes) & 0xFFFFFFFFL;
        boolean off = !NetworkPresetPicker.isEnabled(this) || !SettingsLayers.of(this).presetsEnabled(computer.uuid);
        ProfilesManager mgr = ProfilesManager.getInstance();
        List<ChipPreset> presets = new ArrayList<>();
        String selected = null;
        if (!off) {
            SettingsProfile def = mgr.getDefaultPresetForNetwork(computer.uuid, network);
            for (SettingsProfile p : mgr.getPresetsForNetwork(computer.uuid, network)) {
                boolean isDefault = def != null && def.getUuid().equals(p.getUuid());
                presets.add(new ChipPreset(p.getUuid().toString(), p.getName(),
                        NetworkPresetPicker.describe(this, p), isDefault));
            }
            String next = NetworkPresetPicker.getNextPreset(this, computer.uuid, network);
            for (ChipPreset p : presets) {
                if (p.getUuid().equals(next)) selected = next;
            }
            if (selected == null && def != null) selected = def.getUuid().toString();
            if (selected == null && !presets.isEmpty()) selected = presets.get(0).getUuid();
        }
        return new NetworkChip(NetworkPresetPicker.getNetworkName(this, network), color, presets, selected, off);
    }

    /** The PC's address for the network. The Debug PC has none: it acts as a PC on the home network. */
    private String chipAddress() {
        if (computer == null) return null;
        if (com.limelight.utils.DebugStream.isDebugPc(computer.uuid)) return com.limelight.utils.DebugStream.LAN_ADDRESS;
        return computer.activeAddress != null ? computer.activeAddress.address : null;
    }

    // ---- hidden apps ----------------------------------------------------------------------------

    private void updateHiddenApps() {
        HashSet<String> hiddenAppIdStringSet = new HashSet<>();
        for (Integer hiddenAppId : hiddenAppIds) {
            hiddenAppIdStringSet.add(hiddenAppId.toString());
        }
        getSharedPreferences(HIDDEN_APPS_PREF_FILENAME, MODE_PRIVATE)
                .edit()
                .putStringSet(uuidString, hiddenAppIdStringSet)
                .apply();

        for (AppCard card : model.getApps()) {
            card.setHidden(hiddenAppIds.contains(card.getApp().getAppId()));
        }
        // Nothing hidden left: back to the normal list
        if (hiddenAppIds.isEmpty()) {
            model.setShowHidden(false);
        }
    }

    /** How many settings this app changes in its own settings layer. */
    private void updateCustomCount(AppCard card) {
        StreamTarget target = StreamTarget.app(uuidString, card.getApp().getAppUUID(), card.getApp().getAppId());
        SettingsLayers.Layer layer = target != null ? target.getAppLayer() : null;
        card.setCustom(layer != null ? SettingsLayers.of(this).count(layer) : 0);
    }

    // ---- loading --------------------------------------------------------------------------------

    private void populateAppGridWithCache() {
        try {
            // Try to load from cache
            lastRawApplist = CacheHelper.readInputStreamToString(CacheHelper.openCacheFileForInput(getCacheDir(), "applist", uuidString));
            List<NvApp> applist = NvHTTP.getAppListByReader(new StringReader(lastRawApplist));
            updateUiWithAppList(applist);
            LimeLog.info("Loaded applist from cache");
        } catch (IOException | XmlPullParserException e) {
            if (lastRawApplist != null) {
                LimeLog.warning("Saved applist corrupted: "+lastRawApplist);
                e.printStackTrace();
            }
            LimeLog.info("Loading applist from the network");
            // We'll need to load from the network
            runOnUiThread(this::loadAppsBlocking);
        }
    }

    private void loadAppsBlocking() {
        blockingLoadSpinner = SpinnerDialog.displayDialog(this, getResources().getString(R.string.applist_refresh_title),
                getResources().getString(R.string.applist_refresh_msg), true);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        SpinnerDialog.closeDialogs(this);
        Dialog.closeDialogs();
        model.dispose();

        if (managerBinder != null) {
            unbindService(serviceConnection);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Display a decoder crash notification if we've returned after a crash
        UiHelper.showDecoderCrashDialog(this);

        inForeground = true;
        startComputerUpdates();

        // Back from a stream or the settings: no start in progress, settings may have changed
        model.setLaunchingId(-1);
        model.setEpoch(model.getEpoch() + 1);
        for (AppCard card : model.getApps()) {
            updateCustomCount(card);
        }
        refreshChip();
    }

    @Override
    protected void onPause() {
        super.onPause();

        inForeground = false;
        stopComputerUpdates();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == ShortcutHelper.REQUEST_CODE_EXPORT_ART_FILE) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                ShortcutHelper.writeArtFileToUri(this, uri);
            } else {
                // Clear the content if the user cancelled or if there was an error before this point
                ShortcutHelper.artFileContentToExport = null;
                // Show "File export cancelled." toast only if the user explicitly cancelled.
                if (resultCode == Activity.RESULT_CANCELED) {
                    Toast.makeText(this, R.string.file_export_cancelled, Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    private void updateUiWithServerinfo(final ComputerDetails details) {
        runOnUiThread(() -> {
            model.setRunningId(details.runningGameId);
            for (AppCard card : model.getApps()) {
                card.setRunning(card.getApp().getAppId() == details.runningGameId);
            }
            // Open on the running app the first time
            if (model.getSelectedId() == -1 && details.runningGameId != 0) {
                model.setSelectedId(details.runningGameId);
            }
        });
    }

    private void updateUiWithAppList(final List<NvApp> appList) {
        runOnUiThread(() -> {
            // First handle app updates and additions
            for (NvApp app : appList) {
                AppCard existing = model.find(app.getAppId());
                if (existing != null) {
                    if (!existing.getName().equals(app.getAppName())) {
                        existing.getApp().setAppName(app.getAppName());
                        existing.setName(app.getAppName());
                    }
                    continue;
                }
                // This app must be new
                AppCard card = new AppCard(app);
                card.setHidden(hiddenAppIds.contains(app.getAppId()));
                card.setRunning(app.getAppId() == lastRunningAppId);
                updateCustomCount(card);
                model.add(card);

                // We could have a leftover shortcut from last time this PC was paired
                // or if this app was removed then added again. Enable those shortcuts
                // again if present.
                shortcutHelper.enableAppShortcut(computer, app);
            }

            // Next handle app removals
            for (AppCard card : new ArrayList<>(model.getApps())) {
                boolean found = false;
                for (NvApp app : appList) {
                    if (card.getApp().getAppId() == app.getAppId()) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    shortcutHelper.disableAppShortcut(computer, card.getApp(), getString(R.string.app_removed_from_pc));
                    model.remove(card);
                }
            }
        });
    }

    /** One app of the old grid (still used by AppGridAdapter until the old screen is removed). */
    public static class AppObject {
        public final NvApp app;
        public boolean isRunning;
        public boolean isHidden;

        public AppObject(NvApp app) {
            if (app == null) {
                throw new IllegalArgumentException("app must not be null");
            }
            this.app = app;
        }

        @Override
        public String toString() {
            return app.getAppName();
        }
    }
}
