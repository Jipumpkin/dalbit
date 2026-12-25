package com.limelight;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.UnknownHostException;

import com.limelight.binding.PlatformBinding;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.ui.pcs.AddPcModel;
import com.limelight.ui.pcs.NetworkTestWindow;
import com.limelight.ui.pcs.PcAction;
import com.limelight.ui.pcs.PcCard;
import com.limelight.ui.pcs.PcListModel;
import com.limelight.ui.pcs.PairingInfo;
import com.limelight.ui.pcs.PcScreenActions;
import com.limelight.ui.pcs.PcScreenKt;
import com.limelight.ui.pcs.PowerMode;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.SettingsRegistry;
import com.limelight.profiles.ProfilesManager;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.PcAdder;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.UiHelper;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.View.OnClickListener;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.RelativeLayout;
import android.widget.Toast;
import android.widget.AdapterView.AdapterContextMenuInfo;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import org.xmlpull.v1.XmlPullParserException;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class PcView extends AppCompatActivity implements PcScreenActions {
    private PcListModel model;
    private ShortcutHelper shortcutHelper;
    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private boolean freezeUpdates, runningPolling, inForeground, completeOnCreateCalled;
    private ComputerDetails.AddressTuple pendingPairingAddress;
    private String pendingPairingPin, pendingPairingPassphrase;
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

                    // Now make the binder visible
                    managerBinder = localBinder;
                    runOnUiThread(() -> {
                        PcAdder adder = model.getAdding();
                        if (adder != null) {
                            adder.start(localBinder);
                        }
                    });

                    // Start updates
                    startComputerUpdates();

                    // Force a keypair to be generated early to avoid discovery delays
                    new AndroidCryptoProvider(PcView.this).getClientCertificate();
                }
            }.start();
        }

        public void onServiceDisconnected(ComponentName className) {
            managerBinder = null;
        }
    };

    /** Shows the Compose PC list once the first-run GL probe is done. */
    private void initializeViews() {
        // Set default preferences if we've never been run
        SettingsRegistry.storeDefaults(this);

        // Allow floating expanded PiP overlays while browsing PCs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setShouldDockBigOverlays(false);
        }

        PcScreenKt.showPcScreen(this, model, this);
        UiHelper.notifyNewComposeRoot(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Assume we're in the foreground when created to avoid a race
        // between binding to CMS and onResume()
        inForeground = true;

        // Create a GLSurfaceView to fetch GLRenderer unless we have
        // a cached result already.
        final GlPreferences glPrefs = GlPreferences.readPreferences(this);
        if (!glPrefs.savedFingerprint.equals(Build.FINGERPRINT) || glPrefs.glRenderer.isEmpty()) {
            GLSurfaceView surfaceView = new GLSurfaceView(this);
            surfaceView.setRenderer(new GLSurfaceView.Renderer() {
                @Override
                public void onSurfaceCreated(GL10 gl10, EGLConfig eglConfig) {
                    // Save the GLRenderer string so we don't need to do this next time
                    glPrefs.glRenderer = gl10.glGetString(GL10.GL_RENDERER);
                    glPrefs.savedFingerprint = Build.FINGERPRINT;
                    glPrefs.writePreferences();

                    LimeLog.info("Fetched GL Renderer: " + glPrefs.glRenderer);

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            completeOnCreate();
                        }
                    });
                }

                @Override
                public void onSurfaceChanged(GL10 gl10, int i, int i1) {
                }

                @Override
                public void onDrawFrame(GL10 gl10) {
                }
            });
            setContentView(surfaceView);
        }
        else {
            LimeLog.info("Cached GL Renderer: " + glPrefs.glRenderer);
            completeOnCreate();
        }

        Intent intent = getIntent();

        String hostname = intent.getStringExtra("hostname");
        int port = intent.getIntExtra("port", NvHTTP.DEFAULT_HTTP_PORT);
        pendingPairingPin = intent.getStringExtra("pin");
        pendingPairingPassphrase = intent.getStringExtra("passphrase");

        if (hostname != null && pendingPairingPin != null && pendingPairingPassphrase != null) {
            pendingPairingAddress = new ComputerDetails.AddressTuple(hostname, port);
        } else {
            pendingPairingPin = null;
            pendingPairingPassphrase = null;
        }
    }

    private void completeOnCreate() {
        completeOnCreateCalled = true;

        shortcutHelper = new ShortcutHelper(this);

        UiHelper.setLocale(this);

        // Bind to the computer manager service
        bindService(new Intent(PcView.this, ComputerManagerService.class), serviceConnection,
                Service.BIND_AUTO_CREATE);

        model = new PcListModel(this);

        initializeViews();
        syncDebugPc();
    }

    private void startComputerUpdates() {
        // Only allow polling to start if we're bound to CMS, polling is not already running,
        // and our activity is in the foreground.
        if (managerBinder != null && !runningPolling && inForeground) {
            freezeUpdates = false;
            managerBinder.startPolling(new ComputerManagerListener() {
                @Override
                public void notifyComputerUpdated(final ComputerDetails details) {
                    if (!freezeUpdates) {
                        PcView.this.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                updateComputer(details);
                            }
                        });

                        // Add a launcher shortcut for this PC (off the main thread to prevent ANRs)
                        if (details.pairState == PairState.PAIRED) {
                            shortcutHelper.createAppViewShortcutForOnlineHost(details);
//                        } else
                        }
                            if (pendingPairingAddress != null) {
                            if (
                                details.state == ComputerDetails.State.ONLINE &&
                                details.activeAddress.equals(pendingPairingAddress)
                            ) {
                                PcView.this.runOnUiThread(() -> {
                                    doPair(details, pendingPairingPin, pendingPairingPassphrase);
                                    pendingPairingAddress = null;
                                    pendingPairingPin = null;
                                    pendingPairingPassphrase = null;
                                });
                            }
                        }
                    }
                }
            });
            runningPolling = true;
        }
    }

    private void stopComputerUpdates(boolean wait) {
        if (managerBinder != null) {
            if (!runningPolling) {
                return;
            }

            freezeUpdates = true;

            managerBinder.stopPolling();

            if (wait) {
                managerBinder.waitForPollingStopped();
            }

            runningPolling = false;
        }
    }

    /** Overflow: things rarely needed (help) and the update check. */
    /** The ⋮ of the PC and app list headers: update check, help, bug report. */
    static void showHomeMoreMenu(android.app.Activity activity) {
        java.util.List<com.limelight.ui.DeckDialog.Item> items = new java.util.ArrayList<>();
        items.add(new com.limelight.ui.DeckDialog.Item(activity.getString(R.string.update_check), () ->
                com.limelight.utils.UpdateChecker.check(activity), null, false,
                com.limelight.ui.DeckDialog.TONE_NORMAL, R.drawable.phc_action_reset));
        if (!activity.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv")) {
            items.add(new com.limelight.ui.DeckDialog.Item(activity.getString(R.string.help), () ->
                    HelpLauncher.launchSetupGuide(activity), null, false,
                    com.limelight.ui.DeckDialog.TONE_NORMAL, R.drawable.phc_info));
        }
        items.add(new com.limelight.ui.DeckDialog.Item(activity.getString(R.string.report_bug), () ->
                openBugReport(activity), null, false,
                com.limelight.ui.DeckDialog.TONE_NORMAL, R.drawable.phc_bug));
        items.add(new com.limelight.ui.DeckDialog.Item(activity.getString(R.string.game_menu_close), null));
        com.limelight.ui.DeckDialog.list(activity, activity.getString(R.string.home_more), items, null).show();
    }

    /** Opens the bug report form with the app version and the device already filled in. */
    private static void openBugReport(android.app.Activity activity) {
        String version = "";
        try {
            version = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        String device = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + ", Android " + android.os.Build.VERSION.RELEASE;
        android.net.Uri uri = android.net.Uri.parse("https://github.com/Jipumpkin/dalbit/issues/new").buildUpon()
                .appendQueryParameter("template", "bug_report.yml")
                .appendQueryParameter("app_version", version)
                .appendQueryParameter("device", device)
                .build();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(activity, uri.toString(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        PcAdder adder = model != null ? model.getAdding() : null;
        if (adder != null) {
            adder.cancel();
            adder.stop();
        }
        if (managerBinder != null) {
            unbindService(serviceConnection);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Display a decoder crash notification if we've returned after a crash
        UiHelper.showDecoderCrashDialog(this);

        // Back from the settings, a stream or the details: the per-PC counts may have changed
        if (model != null) model.refreshAll();

        inForeground = true;
        startComputerUpdates();
        syncDebugPc();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    /** Shows or hides the pretend PC (DebugStream), switched on from adb. */
    private void syncDebugPc() {
        com.limelight.utils.DebugStream.applyIntent(this, getIntent());
        // Not set up yet (first start shows its own screens first)
        if (model == null) return;
        java.util.Map<String, ComputerDetails> wanted = new java.util.LinkedHashMap<>();
        if (com.limelight.utils.DebugStream.isEnabled(this)) {
            for (ComputerDetails d : com.limelight.utils.DebugStream.pcs()) wanted.put(d.uuid, d);
        }
        for (PcCard c : new java.util.ArrayList<>(model.getPcs())) {
            if (com.limelight.utils.DebugStream.isDebugPc(c.getUuid()) && !wanted.containsKey(c.getUuid())) model.remove(c.getUuid());
        }
        for (ComputerDetails d : wanted.values()) updateComputer(d);
    }

    @Override
    protected void onPause() {
        super.onPause();

        inForeground = false;
        stopComputerUpdates(false);
    }

    @Override
    protected void onStop() {
        super.onStop();

        Dialog.closeDialogs();
        NetworkTestWindow.closeResult(this);
    }

    private void doPair(final ComputerDetails computer, String otp, String passphrase) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.pair_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(PcView.this, getResources().getString(R.string.pairing), Toast.LENGTH_SHORT).show();
        com.limelight.computers.PairingKeepAliveService.start(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                boolean success = false;
                try {
                    // Stop updates and wait while pairing
                    stopComputerUpdates(true);

                    httpConn = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(computer),
                            computer.httpsPort, managerBinder.getUniqueId(), computer.serverCert,
                            PlatformBinding.getCryptoProvider(PcView.this));
                    if (httpConn.getPairState() == PairState.PAIRED) {
                        // Don't display any toast, but open the app list
                        message = null;
                        success = true;
                    }
                    else {
                        String pinStr = otp;
                        if (pinStr == null) {
                            pinStr = PairingManager.generatePinString();
                        }

                        // The PIN card over the list stays up until the pairing call returns
                        final PairingInfo info = new PairingInfo(computer.name, passphrase == null ? pinStr : null, computer.uuid);
                        runOnUiThread(() -> model.setPairing(info));

                        PairingManager pm = httpConn.getPairingManager();

                        PairState pairState = pm.pair(httpConn.getServerInfo(true), pinStr, passphrase);
                        if (pairState == PairState.PIN_WRONG) {
                            message = getResources().getString(R.string.pair_incorrect_pin);
                        }
                        else if (pairState == PairState.FAILED) {
                            if (computer.runningGameId != 0) {
                                message = getResources().getString(R.string.pair_pc_ingame);
                            }
                            else {
                                message = getResources().getString(R.string.pair_fail);
                            }
                        }
                        else if (pairState == PairState.ALREADY_IN_PROGRESS) {
                            message = getResources().getString(R.string.pair_already_in_progress);
                        }
                        else if (pairState == PairState.PAIRED) {
                            // Just navigate to the app view without displaying a toast
                            message = null;
                            success = true;

                            // Pin this certificate for later HTTPS use
                            managerBinder.getComputer(computer.uuid).serverCert = pm.getPairedCert();

                            // Invalidate reachability information after pairing to force
                            // a refresh before reading pair state again
                            managerBinder.invalidateStateForComputer(computer.uuid);
                        }
                        else {
                            // Should be no other values
                            message = null;
                        }
                    }
                } catch (UnknownHostException e) {
                    message = getResources().getString(R.string.error_unknown_host);
                } catch (FileNotFoundException e) {
                    message = getResources().getString(R.string.error_404);
                } catch (XmlPullParserException | IOException e) {
                    e.printStackTrace();
                    message = e.getMessage();
                }

                com.limelight.computers.PairingKeepAliveService.stop(PcView.this);
                runOnUiThread(() -> model.setPairing(null));

                final String toastMessage = message;
                final boolean toastSuccess = success;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (toastMessage != null) {
                            Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                        }

                        if (toastSuccess) {
                            // Open the app list after a successful pairing attempt
                            doAppList(computer, true, false);
                        }
                        else {
                            // Start polling again if we're still in the foreground
                            startComputerUpdates();
                        }
                    }
                });
            }
        }).start();
    }

    private void doOTPPair(final ComputerDetails computer) {
        Context context = PcView.this;

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 40, 50, 40);

        final EditText otpInput = new EditText(context);
        otpInput.setHint("PIN");
        otpInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        otpInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        otpInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(4) });

        final EditText passphraseInput = new EditText(context);
        passphraseInput.setHint(getString(R.string.pair_passphrase_hint));
        passphraseInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passphraseInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);

        layout.addView(otpInput);
        layout.addView(passphraseInput);

        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(context);
        dialogBuilder.setTitle(R.string.pcview_menu_pair_pc_otp);
        dialogBuilder.setView(layout);

        dialogBuilder.setPositiveButton(getString(R.string.proceed), null);

        dialogBuilder.setNegativeButton(getString(R.string.cancel), (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = dialogBuilder.create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String pin = otpInput.getText().toString();
            String passphrase = passphraseInput.getText().toString();
            if (pin.length() != 4) {
                Toast.makeText(context, getString(R.string.pair_pin_length_msg), Toast.LENGTH_SHORT).show();
                return;
            }
            if (passphrase.length() < 4 ) {
                Toast.makeText(context, getString(R.string.pair_passphrase_length_msg), Toast.LENGTH_SHORT).show();
                return;
            }
            doPair(computer, pin, passphrase);
            dialog.dismiss(); // Manually dismiss the dialog if the input is valid
        });
    }

    /**
     * Power button of a PC card: wakes an offline PC, puts an online one to sleep (quitting the
     * running app first), or pairs it. Runs right away unless the main settings ask to confirm.
     */
    private void onPowerButton(ComputerDetails details) {
        if (com.limelight.utils.DebugStream.isDebugPc(details)) return;
        if (details.state == ComputerDetails.State.OFFLINE || details.state == ComputerDetails.State.UNKNOWN) {
            confirmPowerAction(R.string.pc_wake_confirm_title, R.string.pc_wake_confirm_message,
                    R.string.pc_wake_confirm_button, () -> doWakeOnLan(details));
        }
        else if (details.state == ComputerDetails.State.ONLINE && details.pairState != PairState.PAIRED) {
            doPair(details, null, null);
        }
        else if (details.state == ComputerDetails.State.ONLINE) {
            if (managerBinder == null) {
                Toast.makeText(this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                return;
            }
            final boolean quitFirst = details.runningGameId != 0;
            confirmPowerAction(R.string.pc_sleep_confirm_title,
                    quitFirst ? R.string.pc_sleep_confirm_message_quit : R.string.pc_sleep_confirm_message,
                    R.string.pc_sleep_confirm_button,
                    () -> ServerHelper.doSleep(PcView.this, details, managerBinder, quitFirst));
        }
    }

    private void confirmPowerAction(int title, int message, int button, Runnable action) {
        if (!PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(com.limelight.profiles.ProfilesManager.CONFIRM_PC_POWER_PREF, false)) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(button, (d, w) -> action.run())
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void doWakeOnLan(final ComputerDetails computer) {
        if (computer.macAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.wol_no_mac), Toast.LENGTH_SHORT).show();
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    WakeOnLanSender.sendWolPacket(computer);
                    message = getResources().getString(R.string.wol_waking_msg);
                } catch (IOException e) {
                    message = getResources().getString(R.string.wol_fail);
                }

                final String toastMessage = message;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void doUnpair(final ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(PcView.this, getResources().getString(R.string.unpairing), Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                try {
                    httpConn = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(computer),
                            computer.httpsPort, managerBinder.getUniqueId(), computer.serverCert,
                            PlatformBinding.getCryptoProvider(PcView.this));
                    if (httpConn.getPairState() == PairState.PAIRED) {
                        httpConn.unpair();
                        if (httpConn.getPairState() == PairState.NOT_PAIRED) {
                            message = getResources().getString(R.string.unpair_success);
                        }
                        else {
                            message = getResources().getString(R.string.unpair_fail);
                        }
                    }
                    else {
                        message = getResources().getString(R.string.unpair_error);
                    }
                } catch (UnknownHostException e) {
                    message = getResources().getString(R.string.error_unknown_host);
                } catch (FileNotFoundException e) {
                    message = getResources().getString(R.string.error_404);
                } catch (XmlPullParserException | IOException e) {
                    message = e.getMessage();
                    e.printStackTrace();
                }

                final String toastMessage = message;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(PcView.this, toastMessage, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void doAppList(ComputerDetails computer, boolean newlyPaired, boolean showHiddenGames) {
        if (computer.state == ComputerDetails.State.OFFLINE) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_pc_offline), Toast.LENGTH_SHORT).show();
            return;
        }
        if (managerBinder == null) {
            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
            return;
        }

        Intent i = new Intent(this, AppView.class);
        i.putExtra(AppView.NAME_EXTRA, computer.name);
        i.putExtra(AppView.UUID_EXTRA, computer.uuid);
        i.putExtra(AppView.NEW_PAIR_EXTRA, newlyPaired);
        i.putExtra(AppView.SHOW_HIDDEN_APPS_EXTRA, showHiddenGames);
        startActivity(i);
    }

    private void runPcAction(final ComputerDetails details, PcAction action) {
        switch (action) {
            case PAIR:
                doPair(details, null, null);
                return;

            case PAIR_OTP:
                doOTPPair(details);
                return;

            case UNPAIR:
                doUnpair(details);
                return;

            case WOL:
                doWakeOnLan(details);
                return;

            case DELETE:
                if (ActivityManager.isUserAMonkey()) {
                    LimeLog.info("Ignoring delete PC request from monkey");
                    return;
                }
                UiHelper.displayDeletePcConfirmationDialog(this, details, new Runnable() {
                    @Override
                    public void run() {
                        if (managerBinder == null) {
                            Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                            return;
                        }
                        removeComputer(details);
                    }
                }, null);
                return;

            case RESUME:
                if (managerBinder == null) {
                    Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                    return;
                }
                ServerHelper.doStart(this, new NvApp("app", null, details.runningGameId, false), details, managerBinder, false);
                return;

            case QUIT:
                if (managerBinder == null) {
                    Toast.makeText(PcView.this, getResources().getString(R.string.error_manager_not_running), Toast.LENGTH_LONG).show();
                    return;
                }
                // Display a confirmation dialog first
                UiHelper.displayQuitConfirmationDialog(this, new Runnable() {
                    @Override
                    public void run() {
                        ServerHelper.doQuit(PcView.this, details,
                                new NvApp("app", null, 0, false), managerBinder, null);
                    }
                }, null);
                return;

            case DETAILS:
                com.limelight.utils.PcDetailsDialog.show(PcView.this, managerBinder, details.uuid, details);
                return;

            case TEST_NETWORK:
                ServerHelper.doNetworkTest(PcView.this);
                return;

            case GAMESTREAM_EOL:
                HelpLauncher.launchGameStreamEolFaq(PcView.this);
                return;

            case MANAGEMENT_PAGE:
                String managementUrl = guessManagementUrl(details);
                if (managementUrl == null) {
                    Toast.makeText(PcView.this, getResources().getString(R.string.pcview_error_no_management_url), Toast.LENGTH_LONG).show();
                } else {
                    HelpLauncher.launchUrl(PcView.this, managementUrl);
                }
                return;
        }
    }

    @Override
    public void openPairingWeb(String uuid) {
        PcCard card = model.find(uuid);
        if (card != null) runPcAction(card.getDetails(), PcAction.MANAGEMENT_PAGE);
    }

    private static String guessManagementUrl(ComputerDetails details) {
        if (details.activeAddress == null) return null;
        return "https://" + details.activeAddress.address + ":" + (details.guessExternalPort() + 1);
    }

    private void removeComputer(ComputerDetails details) {
        managerBinder.removeComputer(details);

        new DiskAssetLoader(this).deleteAssetsForComputer(details.uuid);

        // Delete hidden games preference value
        getSharedPreferences(AppView.HIDDEN_APPS_PREF_FILENAME, MODE_PRIVATE)
                .edit()
                .remove(details.uuid)
                .apply();

        // Disable or delete shortcuts referencing this PC
        shortcutHelper.disableComputerShortcut(details,
                getResources().getString(R.string.scut_deleted_pc));

        model.remove(details.uuid);
    }

    private void updateComputer(ComputerDetails details) {
        if (model != null) model.upsert(details);
    }

    // ---- PcScreenActions: what the Compose list asks for ----

    @Override
    public void openSettings() {
        com.limelight.ui.settings.SettingsEntry.open(this);
    }

    @Override
    public void openPresets() {
        com.limelight.ui.settings.SettingsEntry.openPresets(this, null);
    }

    @Override
    public void openPcSettings(PcCard card) {
        ComputerDetails d = card.getDetails();
        com.limelight.ui.settings.SettingsEntry.open(this, com.limelight.ui.settings.PcChoice.of(d), null);
    }

    @Override
    public void addPc() {
        if (model.getAdding() != null) {
            return;
        }
        PcAdder adder = new PcAdder(this, new AddPcModel(), () -> model.setAdding(null));
        model.setAdding(adder);
        if (managerBinder != null) {
            adder.start(managerBinder);
        }
    }

    @Override
    public void updateCheck() {
        com.limelight.utils.UpdateChecker.check(this);
    }

    @Override
    public boolean hasHelp() {
        // The wiki was not entirely navigable via the Fire TV remote
        return !getPackageManager().hasSystemFeature("amazon.hardware.fire_tv");
    }

    @Override
    public void help() {
        HelpLauncher.launchSetupGuide(this);
    }

    @Override
    public void reportBug() {
        openBugReport(this);
    }

    @Override
    public boolean tapCard(PcCard card) {
        ComputerDetails details = card.getDetails();
        if (com.limelight.utils.DebugStream.isDebugPc(details)) {
            doAppList(details, false, false);
            return false;
        }
        if (details.state == ComputerDetails.State.UNKNOWN ||
            details.state == ComputerDetails.State.OFFLINE) {
            // Open the menu if a PC is offline or refreshing
            return true;
        } else if (details.pairState != PairState.PAIRED) {
            // Pair an unpaired machine by default
            doPair(details, null, null);
        } else {
            doAppList(details, false, false);
        }
        return false;
    }

    @Override
    public void primary(PcCard card) {
        ComputerDetails details = card.getDetails();
        if (card.getPowerMode() == PowerMode.WAKE) {
            power(card);
        } else if (com.limelight.utils.DebugStream.isDebugPc(details) || details.pairState == PairState.PAIRED) {
            doAppList(details, false, false);
        } else {
            doPair(details, null, null);
        }
    }

    @Override
    public void power(PcCard card) {
        // A tap right after the button turned into sleep is ignored (see PcCard.powerArmed)
        if (!card.powerArmed()) return;
        onPowerButton(card.getDetails());
    }

    @Override
    public void action(PcCard card, PcAction action) {
        runPcAction(card.getDetails(), action);
    }

    @Override
    public boolean isDebug(PcCard card) {
        return com.limelight.utils.DebugStream.isDebugPc(card.getDetails()) && !com.limelight.utils.DebugStream.full;
    }
}
