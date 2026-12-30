package com.limelight;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.UnknownHostException;

import com.limelight.ui.status.Notice;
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
import com.limelight.ui.glass.DalbitTopBarKt;
import com.limelight.ui.intro.IntroPrefs;
import com.limelight.ui.intro.LaunchSplashState;
import com.limelight.ui.settings.SettingsOver;
import com.limelight.utils.Dialog;
import com.limelight.utils.HelpLauncher;
import com.limelight.utils.PcAdder;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.UiHelper;

import android.animation.ValueAnimator;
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
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.window.SplashScreenView;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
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
import android.widget.AdapterView.AdapterContextMenuInfo;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import org.xmlpull.v1.XmlPullParserException;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class PcView extends AppCompatActivity implements PcScreenActions, com.limelight.ui.settings.UnderSettings {
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase));
    }

    private PcListModel model;
    private ShortcutHelper shortcutHelper;
    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private boolean freezeUpdates, runningPolling, inForeground, completeOnCreateCalled;
    private boolean freshLaunch, skipAutoOnboarding;
    private LaunchSplashState launchSplash;
    private SplashScreenView pendingSplashView, exitingSplashView;
    private long splashStartMs;
    private final Handler splashHandler = new Handler(Looper.getMainLooper());
    private final Runnable splashTimeoutRunnable = () -> {
        if (launchSplash != null) {
            launchSplash.markTimeout();
        }
    };
    private final Runnable splashMissingViewRunnable = () -> {
        if (pendingSplashView == null && exitingSplashView == null && launchSplash != null && launchSplash.getActive()) {
            launchSplash.markDismissed();
            LimeLog.info("LaunchSplash dismissed (no SplashScreenView, elapsed="
                    + (SystemClock.elapsedRealtime() - splashStartMs) + "ms)");
        }
    };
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

        PcScreenKt.showPcScreen(this, model, this, freshLaunch, skipAutoOnboarding, launchSplash);
        UiHelper.notifyNewComposeRoot(this);
    }

    private void cancelSplashTimeout() {
        splashHandler.removeCallbacks(splashTimeoutRunnable);
        splashHandler.removeCallbacks(splashMissingViewRunnable);
    }

    private void startSplashExitIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || pendingSplashView == null || exitingSplashView != null) {
            return;
        }
        cancelSplashTimeout();
        final SplashScreenView view = pendingSplashView;
        pendingSplashView = null;
        exitingSplashView = view;
        // Let the Compose shield drop for one frame underneath the opaque SplashScreenView so the
        // ready PC list is already rendered before the fade begins.
        if (launchSplash != null) {
            launchSplash.markExiting();
        }
        long fadeMs = LaunchSplashState.exitFadeMs(ValueAnimator.areAnimatorsEnabled());
        Runnable beginFade = () -> {
            if (exitingSplashView != view || isDestroyed()) {
                return;
            }
            if (fadeMs == 0L) {
                view.remove();
                exitingSplashView = null;
                if (launchSplash != null) {
                    launchSplash.markDismissed();
                }
                LimeLog.info("LaunchSplash dismissed (api=" + Build.VERSION.SDK_INT + ", fade=0ms, elapsed="
                        + (SystemClock.elapsedRealtime() - splashStartMs) + "ms)");
                return;
            }
            view.animate()
                    .alpha(0f)
                    .setDuration(fadeMs)
                    .withEndAction(() -> {
                        view.remove();
                        if (exitingSplashView == view) {
                            exitingSplashView = null;
                        }
                        if (launchSplash != null) {
                            launchSplash.markDismissed();
                        }
                        LimeLog.info("LaunchSplash dismissed (api=" + Build.VERSION.SDK_INT + ", fade=" + fadeMs
                                + "ms, elapsed=" + (SystemClock.elapsedRealtime() - splashStartMs) + "ms)");
                    })
                    .start();
        };
        if (view.isAttachedToWindow()) {
            view.postOnAnimation(beginFade);
        } else {
            beginFade.run();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Apply edge-to-edge and hide the system status bar before Compose/StartingWindow handoff
        // so window bounds and insets do not shift during the first frames.
        EdgeToEdge.enable(this);
        DalbitTopBarKt.hideSystemStatusBar(this);

        freshLaunch = savedInstanceState == null;
        boolean restoringSettings = freshLaunch && SettingsOver.isRestoring(this);
        boolean holdSplash = LaunchSplashState.shouldHold(
                freshLaunch,
                IntroPrefs.hasPlayedOpeningThisProcess(),
                restoringSettings);
        if (freshLaunch) {
            IntroPrefs.markOpeningPlayedThisProcess();
        }
        splashStartMs = SystemClock.elapsedRealtime();
        launchSplash = new LaunchSplashState(holdSplash);
        if (holdSplash) {
            launchSplash.setOnReadyListener(() -> {
                cancelSplashTimeout();
                LimeLog.info("LaunchSplash ready in " + (SystemClock.elapsedRealtime() - splashStartMs)
                        + "ms (timeout=" + launchSplash.getTimedOut() + ")");
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (pendingSplashView != null) {
                        startSplashExitIfNeeded();
                    } else if (exitingSplashView == null) {
                        splashHandler.postDelayed(splashMissingViewRunnable, LaunchSplashState.MISSING_VIEW_GRACE_MS);
                    }
                }
                return kotlin.Unit.INSTANCE;
            });
            splashHandler.postDelayed(splashTimeoutRunnable, LaunchSplashState.MAX_HOLD_MS);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSplashScreen().setOnExitAnimationListener(splashView -> {
                if (launchSplash == null || !launchSplash.getActive()) {
                    splashView.remove();
                    return;
                }
                splashHandler.removeCallbacks(splashMissingViewRunnable);
                splashView.setBackgroundColor(getColor(R.color.splash_ground));
                splashView.setFitsSystemWindows(false);
                splashView.setPadding(0, 0, 0, 0);
                ViewGroup.LayoutParams lp = splashView.getLayoutParams();
                if (lp != null) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    if (lp instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) lp).setMargins(0, 0, 0, 0);
                    }
                    splashView.setLayoutParams(lp);
                }
                splashView.setOnApplyWindowInsetsListener((v, insets) -> WindowInsets.CONSUMED);
                splashView.setClickable(true);
                splashView.setFocusable(true);
                pendingSplashView = splashView;
                if (launchSplash.getReady()) {
                    startSplashExitIfNeeded();
                }
            });
        }
        Intent intent = getIntent();
        String hostname = intent.getStringExtra("hostname");
        int port = intent.getIntExtra("port", NvHTTP.DEFAULT_HTTP_PORT);
        pendingPairingPin = intent.getStringExtra("pin");
        pendingPairingPassphrase = intent.getStringExtra("passphrase");
        if (hostname != null && pendingPairingPin != null && pendingPairingPassphrase != null) {
            pendingPairingAddress = new ComputerDetails.AddressTuple(hostname, port);
            skipAutoOnboarding = true;
        } else {
            pendingPairingPin = null;
            pendingPairingPassphrase = null;
            skipAutoOnboarding = false;
        }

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
            Notice.failed(activity, uri.toString());
        }
    }

    @Override
    public void onDestroy() {
        cancelSplashTimeout();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (pendingSplashView != null) {
                pendingSplashView.animate().cancel();
                pendingSplashView.remove();
                pendingSplashView = null;
            }
            if (exitingSplashView != null) {
                exitingSplashView.animate().cancel();
                exitingSplashView.remove();
                exitingSplashView = null;
            }
        }
        if (launchSplash != null) {
            launchSplash.setOnReadyListener(null);
        }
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

        // With the settings open it stays as under another activity
        inForeground = !com.limelight.ui.settings.SettingsOver.isOpen(this);
        // Back from the settings, a stream or the details: the per-PC counts may have changed
        if (inForeground && model != null) model.refreshAll();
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
            Notice.failed(PcView.this, R.string.pair_pc_offline);
            return;
        }
        if (managerBinder == null) {
            Notice.failed(PcView.this, R.string.error_manager_not_running);
            return;
        }

        Notice.show(PcView.this, R.string.pairing);
        com.limelight.computers.PairingKeepAliveService.start(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                String detail = null;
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
                    message = getResources().getString(R.string.pair_fail);
                    detail = e.getMessage();
                }

                com.limelight.computers.PairingKeepAliveService.stop(PcView.this);
                runOnUiThread(() -> model.setPairing(null));

                final String toastMessage = message;
                final String toastDetail = detail;
                final boolean toastSuccess = success;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (toastMessage != null) {
                            Notice.failed(PcView.this, toastMessage, toastDetail);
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

    /**
     * What the power button of a PC card does: wakes an offline PC, puts an online one to sleep (quitting the running app
     * first), or pairs it.
     */
    private static PcAction powerAction(ComputerDetails details) {
        if (details.state != ComputerDetails.State.ONLINE) return PcAction.WOL;
        if (details.pairState != PairState.PAIRED) return PcAction.PAIR;
        return details.runningGameId != 0 ? PcAction.QUIT_AND_SLEEP : PcAction.SLEEP;
    }

    @Override
    public PcAction asksPower(PcCard card) {
        PcAction action = powerAction(card.getDetails());
        if (action == PcAction.PAIR || !PreferenceManager.getDefaultSharedPreferences(this)
                .getBoolean(com.limelight.profiles.ProfilesManager.CONFIRM_PC_POWER_PREF, false)) return null;
        return action;
    }

    private void doWakeOnLan(final ComputerDetails computer) {
        if (computer.macAddress == null) {
            Notice.failed(PcView.this, R.string.wol_no_mac);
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

                Notice.say(PcView.this, message, message.equals(getResources().getString(R.string.wol_waking_msg)));
            }
        }).start();
    }

    private void doUnpair(final ComputerDetails computer) {
        if (computer.state == ComputerDetails.State.OFFLINE || computer.activeAddress == null) {
            Notice.failed(PcView.this, R.string.error_pc_offline);
            return;
        }
        if (managerBinder == null) {
            Notice.failed(PcView.this, R.string.error_manager_not_running);
            return;
        }

        Notice.show(PcView.this, R.string.unpairing);
        new Thread(new Runnable() {
            @Override
            public void run() {
                NvHTTP httpConn;
                String message;
                String detail = null;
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
                    message = getResources().getString(R.string.unpair_fail);
                    detail = e.getMessage();
                    e.printStackTrace();
                }

                if (message.equals(getResources().getString(R.string.unpair_success))) Notice.done(PcView.this, message);
                else Notice.failed(PcView.this, message, detail);
            }
        }).start();
    }

    private void doAppList(ComputerDetails computer, boolean newlyPaired, boolean showHiddenGames) {
        if (computer.state == ComputerDetails.State.OFFLINE) {
            Notice.failed(PcView.this, R.string.error_pc_offline);
            return;
        }
        if (managerBinder == null) {
            Notice.failed(PcView.this, R.string.error_manager_not_running);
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
                com.limelight.ui.pcs.OtpWindow.open(this, (pin, passphrase) -> doPair(details, pin, passphrase));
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
                if (managerBinder == null) {
                    Notice.failed(PcView.this, R.string.error_manager_not_running);
                    return;
                }
                removeComputer(details);
                return;

            case RESUME:
                if (managerBinder == null) {
                    Notice.failed(PcView.this, R.string.error_manager_not_running);
                    return;
                }
                ServerHelper.doStart(this, new NvApp("app", null, details.runningGameId, false), details, managerBinder, false);
                return;

            case QUIT:
                if (managerBinder == null) {
                    Notice.failed(PcView.this, R.string.error_manager_not_running);
                    return;
                }
                ServerHelper.doQuit(this, details, new NvApp("app", null, 0, false), managerBinder, null);
                return;

            case SLEEP:
            case QUIT_AND_SLEEP:
                if (com.limelight.utils.DebugStream.isDebugPc(details)) return;
                if (managerBinder == null) {
                    Notice.failed(PcView.this, R.string.error_manager_not_running);
                    return;
                }
                ServerHelper.doSleep(this, details, managerBinder, action == PcAction.QUIT_AND_SLEEP);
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
                    Notice.failed(PcView.this, R.string.pcview_error_no_management_url);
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

    // To give a text field the focus waited for the system's autofill, 6 to 18 ms in the middle of its window's way. Nothing that is
    // typed here is anything it could know: addresses, names and codes for one time. That of a context without an activity does nothing.
    @Override
    public Object getSystemService(String name) {
        if (!"autofill".equals(name)) return super.getSystemService(name);
        if (noAutofill == null) {
            Context base = getBaseContext();
            if (base == null) return super.getSystemService(name);
            noAutofill = base.createConfigurationContext(getResources().getConfiguration());
        }
        return noAutofill.getSystemService(name);
    }

    private android.content.Context noAutofill;

    // As under another activity
    @Override
    public void onSettingsOpen() {
        inForeground = false;
        stopComputerUpdates(false);
    }

    @Override
    public void onSettingsClosed() {
        inForeground = true;
        if (model != null) model.refreshAll();
        startComputerUpdates();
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
    public void expectAddPc() {
        if (model.getAddingSoon() == null) {
            model.setAddingSoon(new PcAdder(this, new AddPcModel(), () -> model.setAdding(null)));
        }
    }

    @Override
    public void expectDetails(PcCard card) {
        com.limelight.ui.pcs.PcDetailsScreenKt.expectPcDetails(this, managerBinder,
                card == null ? null : card.getUuid(), card == null ? null : card.getDetails());
    }

    @Override
    public void addPc() {
        if (model.getAdding() != null) {
            return;
        }
        expectAddPc();
        PcAdder adder = model.getAddingSoon();
        model.setAddingSoon(null);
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
        if (com.limelight.utils.DebugStream.isDebugPc(card.getDetails())) return;
        runPcAction(card.getDetails(), powerAction(card.getDetails()));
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
