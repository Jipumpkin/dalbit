package com.limelight;


import static com.limelight.StartExternalDisplayControlReceiver.requestFocusToExternalDisplayControl;
import static com.limelight.binding.input.KeyboardTranslator.getModifier;
import static com.limelight.utils.ExternalDisplayControlActivity.SECONDARY_SCREEN_NOTIFICATION_ID;
import static com.limelight.utils.ExternalDisplayControlActivity.closeExternalDisplayControl;
import static com.limelight.utils.ServerHelper.getActiveDisplay;
import static com.limelight.utils.ServerHelper.getSecondaryDisplay;

import com.limelight.ui.status.Notice;
import com.limelight.binding.PlatformBinding;
import com.limelight.binding.audio.AndroidAudioRenderer;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.capture.InputCaptureManager;
import com.limelight.binding.input.capture.InputCaptureProvider;
import com.limelight.binding.input.touch.AbsoluteTouchContext;
import com.limelight.binding.input.touch.CursorMoveListener;
import com.limelight.binding.input.touch.RelativeTouchContext;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.binding.input.evdev.EvdevListener;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.binding.input.touch.TrackpadContext;
import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardLayoutController;
import com.limelight.binding.video.CrashListener;
import com.limelight.binding.video.MediaCodecDecoderRenderer;
import com.limelight.binding.video.MediaCodecHelper;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.GlPreferences;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.ui.AndroidKeyboard;
import com.limelight.ui.ExternalControllerView;
import com.limelight.ui.GameGestures;
import com.limelight.ui.StreamContainer;
import com.limelight.utils.Dialog;
import com.limelight.utils.ExternalDisplayControlActivity;
import com.limelight.utils.NetworkPresetPicker;
import com.limelight.utils.NetworkProfileDetector;
import com.limelight.utils.PanZoomHandler;
import com.limelight.utils.PerformanceDataTracker;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.TrafficStatsHelper;
import com.limelight.utils.ShortcutHelper;
import com.limelight.utils.SpinnerDialog;
import com.limelight.utils.UiHelper;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.PersistableBundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Rational;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.View.OnGenericMotionListener;
import android.view.View.OnSystemUiVisibilityChangeListener;
import android.view.View.OnTouchListener;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.ImageButton;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.preference.PreferenceManager;

import android.os.Looper;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.ArrayDeque;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import android.view.SurfaceView;
import android.view.ViewGroup;


public class Game extends AppCompatActivity implements SurfaceHolder.Callback,
        OnGenericMotionListener, OnTouchListener, NvConnectionListener, EvdevListener,
        OnSystemUiVisibilityChangeListener, GameGestures, StreamContainer.InputCallbacks,
        ExternalControllerView.InputCallbacks,
        PerfOverlayListener, UsbDriverService.UsbDriverStateListener, View.OnKeyListener {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase));
    }

    public static Game instance;

    private int lastButtonState = 0;

    // Only 2 touches are supported
    private final TouchContext[] touchContextMap = new TouchContext[2];
    private final TouchContext[] trackpadContextMap = new TouchContext[2];
    private PanZoomHandler panZoomHandler;
    private long threeFingerDownTime = 0;
    private long fourFingerDownTime = 0;
    private long fiveFingerDownTime = 0;

    public static final int REFERENCE_HORIZ_RES = 1280;
    public static final int REFERENCE_VERT_RES = 720;

    private static final int STYLUS_DOWN_DEAD_ZONE_DELAY = 100;
    private static final int STYLUS_DOWN_DEAD_ZONE_RADIUS = 20;

    private static final int STYLUS_UP_DEAD_ZONE_DELAY = 150;
    private static final int STYLUS_UP_DEAD_ZONE_RADIUS = 50;

    private static final int THREE_FINGER_TAP_THRESHOLD = 300;
    private static final int FOUR_FINGER_TAP_THRESHOLD = 300;
    private static final int FIVE_FINGER_TAP_THRESHOLD = 300;

    private Handler timerHandler;

    private ControllerHandler controllerHandler;
    private KeyboardTranslator keyboardTranslator;


    private KeyBoardLayoutController keyBoardLayoutController;

    private PreferenceConfiguration prefConfig;
    private SharedPreferences tombstonePrefs;

    private int displayWidth;
    private int displayHeight;
    private int currentOrientation;

    public NvConnection conn;
    private com.limelight.ui.StreamLoadingOverlay spinner;
    private boolean displayedFailureDialog = false;
    private boolean connecting = false;
    public boolean connected = false;
    private boolean autoEnterPip = false;
    private boolean surfaceCreated = false;
    private boolean attemptedConnection = false;
    private int suppressPipRefCount = 0;
    private String pcName;
    private String appName;
    private NvApp app;
    private float desiredRefreshRate;

    private InputCaptureProvider inputCaptureProvider;
    private int modifierFlags = 0;
    private boolean grabbedInput = true;
    private boolean cursorVisible = false;
    private boolean isPanZoomMode = false;
    private boolean zoomPinchActive = false;
    private boolean absTouchAnchorActive = false;
    private float absAnchorContainerX, absAnchorContainerY;
    private float absAnchorStreamX, absAnchorStreamY;
    private final CursorMoveListener zoomCursorMoveListener = new CursorMoveListener() {
        @Override
        public void onCursorPosition(float normX, float normY) {
            if (panZoomHandler != null) {
                panZoomHandler.updateCursorPosition(normX, normY);
            }
        }

        @Override
        public void onCursorDelta(float deltaX, float deltaY, float refWidth, float refHeight) {
            if (panZoomHandler != null) {
                panZoomHandler.updateCursorDelta(deltaX, deltaY, refWidth, refHeight);
            }
        }
    };
    private boolean synthClickPending = false;
    private boolean pointerSwiping = false;
    private boolean waitingForAllModifiersUp = false;
    private int specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
    private StreamContainer streamContainer;
    private long synthTouchDownTime = 0;

    private boolean pendingDrag = false;
    private boolean isDragging = false;
    private float lastTouchDownX, lastTouchDownY;

    private long lastAbsTouchUpTime = 0;
    private long lastAbsTouchDownTime = 0;
    private float lastAbsTouchUpX, lastAbsTouchUpY;
    private float lastAbsTouchDownX, lastAbsTouchDownY;

    private boolean quitOnStop = false;
    private boolean sleepOnStop = false;
    private boolean isHidingOverlays;
    private boolean floatingButtonShown;
    private boolean overlayToggleZoomButtonShown;
    private TextView notificationOverlayView;
    private int requestedNotificationOverlayVisibility = View.GONE;
    private com.limelight.ui.PerfOverlayView performanceOverlayView;
    /** From when the stream can be seen. */
    private com.limelight.ui.StreamNotices streamNotices;



    private MediaCodecDecoderRenderer decoderRenderer;
    private boolean reportedCrash;

    private WifiManager.WifiLock highPerfWifiLock;
    private WifiManager.WifiLock lowLatencyWifiLock;

    private boolean connectedToUsbDriverService = false;
    private ServiceConnection usbDriverServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            UsbDriverService.UsbDriverBinder binder = (UsbDriverService.UsbDriverBinder) iBinder;
            binder.setListener(controllerHandler);
            binder.setStateListener(Game.this);
            binder.start();
            connectedToUsbDriverService = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            connectedToUsbDriverService = false;
        }
    };

    public static final String EXTRA_HOST = "Host";
    /** A pretend stream for UI work: no connection, a test picture (see DebugStream). */
    public static final String EXTRA_DEBUG_STREAM = "DalbitDebugStream";
    private boolean debugStream;
    public static final String EXTRA_NETWORK_PROFILE = "NetworkProfile";
    public static final String EXTRA_NETWORK_PRESET = "NetworkPreset";
    // Settings preset chosen for this stream: a uuid, or "" for none. Absent: the default preset.
    public static final String DATA_WARNING_PREF_STRING = "list_data_warning_mb";
    public static final String AUTO_BITRATE_PREF_STRING = "checkbox_auto_bitrate";
    public static final String EXTRA_PORT = "Port";
    public static final String EXTRA_HTTPS_PORT = "HttpsPort";
    public static final String EXTRA_APP_NAME = "AppName";
    public static final String EXTRA_APP_UUID = "AppUUID";
    public static final String EXTRA_APP_ID = "AppId";
    public static final String EXTRA_UNIQUEID = "UniqueId";
    public static final String EXTRA_PC_UUID = "UUID";
    public static final String EXTRA_PC_NAME = "PcName";
    public static final String EXTRA_APP_HDR = "HDR";
    public static final String EXTRA_SERVER_CERT = "ServerCert";
    public static final String EXTRA_VDISPLAY = "VirtualDisplay";
    // Whether EXTRA_VDISPLAY was picked explicitly (e.g. "start on the primary display")
    // rather than taken from the settings, which the network preset may change
    public static final String EXTRA_VDISPLAY_EXPLICIT = "VirtualDisplayExplicit";
    public static final String EXTRA_SERVER_COMMANDS = "ServerCommands";
    public static final String EXTRA_DISPLAY_ID = "DisplayID";

    public static final String CLIPBOARD_IDENTIFIER = "ArtemisStreaming";

    private String appUUID;
    private String host;
    private int port;
    private int httpsPort;
    private int appId;
    private String uniqueId;
    private X509Certificate serverCert;
    private boolean vDisplay;
    private ArrayList<String> serverCommands;

    private ViewParent rootView;
    private ClipboardManager clipboardManager;
    private boolean clipboardSyncRunning = false;

    private NvHTTP httpConn;

    public interface GameMenuCallbacks {
        default void showMenu(GameInputDevice device) {
            showMenu(device, null);
        }
        /** @param from the button on the stream it was asked for with, or null */
        void showMenu(GameInputDevice device, View from);
        void hideMenu();
        boolean isMenuOpen();
    }

    public GameMenuCallbacks gameMenuCallbacks;

    public boolean isInputOnly = true;
    public boolean allowChangeMouseMode = true;
    private int networkProfile = -1; // -1 = per-network presets disabled
    private SettingsProfile networkPreset; // preset used for this stream, if any
    // Mobile data usage tracking
    private long dataStartBytes = -1;
    private long dataWarnBytes;
    private boolean dataWarned;
    // Poor connection tracking (suggest a lower preset)
    private long poorSinceMs;
    private boolean poorSuggestionShown;
    // Runtime bitrate changes without reconnecting (Vibepollo / Foundation Sunshine hosts)
    private volatile boolean runtimeBitrateSupported;
    private boolean runtimeBitratePending;
    private boolean autoBitrate;
    private int autoBitrateCeiling;
    private boolean connectionPoor;
    private long lastPoorMs;
    private long lastAutoBitrateChangeMs;
    private boolean onExternelDisplay = false;
    private ImageButton floatingMenuButton;
    private ImageButton overlayToggleButton;

    // Zoom button drag state

    // Queue for batching commitText payloads
    private static final int UTF8_CHUNK_SIZE = 512;
    private final Queue<String> commitTextQueue = new ArrayDeque<>();
    private final Handler commitTextHandler = new Handler(Looper.getMainLooper());

    private final Runnable flushCommitTextQueue = new Runnable() {
        @Override
        public void run() {
            if (commitTextQueue.isEmpty()) {
                return;
            }
            String chunk = commitTextQueue.poll();
            if (conn != null) {
                conn.sendUtf8Text(chunk);
            }
            if (!commitTextQueue.isEmpty()) {
                commitTextHandler.postDelayed(this, 15);
            }
        }
    };

    private final Runnable backgroundPing = () -> {
        if (connected) {
            timerHandler.postDelayed(Game.this.backgroundPing, 20);
            MoonBridge.sendEmptyPayload();
        }
    };

    @SuppressLint({"MissingInflatedId", "ClickableViewAccessibility"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        com.limelight.binding.input.touch.RelativeTouchContext.mouseMoveOnly = false;
        super.onCreate(savedInstanceState);

        instance = this;
        timerHandler = new Handler(Looper.getMainLooper());

        UiHelper.setLocale(this);

        // We don't want a title bar
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        // Per-network presets (LAN / WAN / mobile data): use the chosen settings profile
        // for this stream. This must happen before any preferences are read.
        selectNetworkPreset();
        selectSessionTarget();

        // Read the stream preferences
        prefConfig = PreferenceConfiguration.readPreferences(this);
        tombstonePrefs = Game.this.getSharedPreferences("DecoderTombstone", 0);

        if (prefConfig.fullScreen) {
            // Full-screen
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

            // If we're going to use immersive mode, we want to have
            // the entire screen
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);

        // Listen for UI visibility events
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(this);

        // Change volume button behavior
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        // Inflate the content
        setContentView(R.layout.activity_game);

        clipboardManager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

        Display currentDisplay = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int displayId = getIntent().getIntExtra(EXTRA_DISPLAY_ID, Display.DEFAULT_DISPLAY);
            currentDisplay = getSystemService(DisplayManager.class).getDisplay(displayId);
        }

        if (currentDisplay == null) {
            currentDisplay = getWindowManager().getDefaultDisplay();
        }

        onExternelDisplay = currentDisplay.getDisplayId() != Display.DEFAULT_DISPLAY;

        boolean shouldInvertDecoderResolution = false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && onExternelDisplay
                && prefConfig.renderMode == 0 // For 3D we want to maintain configured resolution
        ) {
            Display.Mode currentMode = currentDisplay.getMode();
            displayWidth = currentMode.getPhysicalWidth();
            displayHeight = currentMode.getPhysicalHeight();
            prefConfig.width = displayWidth;
            prefConfig.height = displayHeight;
            prefConfig.fps = currentMode.getRefreshRate();
            prefConfig.videoScaleMode = PreferenceConfiguration.ScaleMode.STRETCH;
            prefConfig.enableFloatingButton = false;
            prefConfig.showOverlayZoomToggleButton = false;
            prefConfig.enablePip = false;
            currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        } else {
            if (prefConfig.renderMode != 0) {
                prefConfig.videoScaleMode = PreferenceConfiguration.ScaleMode.STRETCH;
            }

            if (prefConfig.autoOrientation) {
                currentOrientation = getResources().getConfiguration().orientation;
            } else {
                currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            }

            boolean portraitMode = currentOrientation == Configuration.ORIENTATION_PORTRAIT;
            shouldInvertDecoderResolution = portraitMode && prefConfig.autoInvertVideoResolution;

            displayWidth = shouldInvertDecoderResolution ? prefConfig.height : prefConfig.width;
            displayHeight = shouldInvertDecoderResolution ? prefConfig.width : prefConfig.height;

            // Enter landscape unless we're on a square screen
            setPreferredOrientationForActivity();
        }

        // Start the spinner after orientation is decided so its first frame matches the final axis
        spinner = new com.limelight.ui.StreamLoadingOverlay(this);
        spinner.show(getIntent().getStringExtra(EXTRA_APP_NAME) != null
                        ? getIntent().getStringExtra(EXTRA_APP_NAME)
                        : getResources().getString(R.string.conn_establishing_title),
                getResources().getString(R.string.conn_establishing_msg),
                getIntent().getStringExtra(EXTRA_PC_UUID),
                getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID),
                getIntent().getStringExtra(EXTRA_PC_NAME),
                expectedLoadingOrientation());
        // The network profile in use, on the loading screen rather than a toast over the stream
        String presetMessage = networkPresetMessage();
        if (presetMessage != null) {
            spinner.addNote(presetMessage);
        }


        if (
                prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.STRETCH ||
                        shouldIgnoreInsetsForResolution(displayWidth, displayHeight)
        ) {
            // Allow the activity to layout under notches if the fill-screen option
            // was turned on by the user or it's a full-screen native resolution
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                getWindow().getAttributes().layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }

        // While loading, the window spans the camera cutout too, so the loading screen fills
        // the display as on a tablet; once it has gone black the stream's own setting returns
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && spinner != null) {
            final int streamCutoutMode = getWindow().getAttributes().layoutInDisplayCutoutMode;
            int loadingMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (streamCutoutMode != loadingMode) {
                getWindow().getAttributes().layoutInDisplayCutoutMode = loadingMode;
                spinner.setOnScreenBlack(() -> {
                    if (isFinishing()) return;
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.layoutInDisplayCutoutMode = streamCutoutMode;
                    getWindow().setAttributes(lp);
                });
            }
        }

        //光标是否显示
        cursorVisible = prefConfig.enableMouseLocalCursor;

        // Listen for non-touch events on the game surface
        streamContainer = findViewById(R.id.streamContainer);
        streamContainer.init(this, prefConfig);
        streamContainer.setOnGenericMotionListener(this);
        streamContainer.setOnKeyListener(this);
        streamContainer.setInputCallbacks(this);
        streamContainer.setCommitTextEnabled(prefConfig.enableCommitText);

        rootView = streamContainer.getParent();

        // Align stream to top when configured, or in portrait with a landscape video and Control Deck on
        updateStreamAlignment();
        // The window stops short of a camera cutout on one side: balance it on the other,
        // so the picture sits in the middle of the display, not of the window
        ((View) rootView).addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            updateStreamAlignment();
            centerStreamOnDisplay();
        });

        // Listen for touch events on the background touch view to enable trackpad mode
        // to work on areas outside of the StreamView itself. We use a separate View
        // for this rather than just handling it at the Activity level, because that
        // allows proper touch splitting, which the OSC relies upon.
        View backgroundTouchView = findViewById(R.id.backgroundTouchView);
        backgroundTouchView.setOnTouchListener(this);


        panZoomHandler = new PanZoomHandler(
                getApplicationContext(),
                this,
                streamContainer.getSurfaceView(),
                streamContainer,
                prefConfig
        );

        // Restore previous zoom & pan if enabled and saved
        if (prefConfig.rememberZoomPan) {
            streamContainer.post(() -> panZoomHandler.setInitialZoomAndPan(
                    prefConfig.zoomScale,
                    prefConfig.panOffsetX,
                    prefConfig.panOffsetY
            ));
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Request unbuffered input event dispatching for all input classes we handle here.
            // Without this, input events are buffered to be delivered in lock-step with VBlank,
            // artificially increasing input latency while streaming.
            streamContainer.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                            InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                            InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                            InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                            InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
            backgroundTouchView.requestUnbufferedDispatch(
                    InputDevice.SOURCE_CLASS_BUTTON | // Keyboards
                            InputDevice.SOURCE_CLASS_JOYSTICK | // Gamepads
                            InputDevice.SOURCE_CLASS_POINTER | // Touchscreens and mice (w/o pointer capture)
                            InputDevice.SOURCE_CLASS_POSITION | // Touchpads
                            InputDevice.SOURCE_CLASS_TRACKBALL // Mice (pointer capture)
            );
        }

        notificationOverlayView = findViewById(R.id.notificationOverlay);
        com.limelight.ui.StreamButton.paintNotice(notificationOverlayView);

        performanceOverlayView = findViewById(R.id.performanceOverlay);



        inputCaptureProvider = InputCaptureManager.getInputCaptureProvider(this, this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            streamContainer.setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
                @Override
                public boolean onCapturedPointer(View view, MotionEvent motionEvent) {
//                    LimeLog.info("onCapturedPointer="+motionEvent.toString());
//                    LimeLog.info("onCapturedPointer-Device="+motionEvent.getDevice().toString());
                    return handleMotionEvent(view, motionEvent);
                }
            });
        }

        // Warn the user if they're on a metered connection
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        boolean isMetered = connMgr.isActiveNetworkMetered();
        if (isMetered) {
            displayTransientMessage(getResources().getString(R.string.conn_metered));
        }

        // Make sure Wi-Fi is fully powered up
        WifiManager wifiMgr = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        try {
            highPerfWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Moonlight High Perf Lock");
            highPerfWifiLock.setReferenceCounted(false);
            highPerfWifiLock.acquire();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                lowLatencyWifiLock = wifiMgr.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Moonlight Low Latency Lock");
                lowLatencyWifiLock.setReferenceCounted(false);
                lowLatencyWifiLock.acquire();
            }
        } catch (SecurityException e) {
            // Some Samsung Galaxy S10+/S10e devices throw a SecurityException from
            // WifiLock.acquire() even though we have android.permission.WAKE_LOCK in our manifest.
            e.printStackTrace();
        }

        appName = Game.this.getIntent().getStringExtra(EXTRA_APP_NAME);
        pcName = Game.this.getIntent().getStringExtra(EXTRA_PC_NAME);

        host = Game.this.getIntent().getStringExtra(EXTRA_HOST);
        debugStream = getIntent().getBooleanExtra(EXTRA_DEBUG_STREAM, false);
        port = Game.this.getIntent().getIntExtra(EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT);
        httpsPort = Game.this.getIntent().getIntExtra(EXTRA_HTTPS_PORT, 0); // 0 is treated as unknown
        appUUID = Game.this.getIntent().getStringExtra(EXTRA_APP_UUID);
        appId = Game.this.getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID);
        uniqueId = Game.this.getIntent().getStringExtra(EXTRA_UNIQUEID);
        vDisplay = Game.this.getIntent().getBooleanExtra(EXTRA_VDISPLAY, false);
        if (getIntent().hasExtra(EXTRA_VDISPLAY_EXPLICIT) && !getIntent().getBooleanExtra(EXTRA_VDISPLAY_EXPLICIT, false)) {
            // Not chosen explicitly: follow the settings of this stream's network preset
            vDisplay = prefConfig.useVirtualDisplay;
        }
        serverCommands = Game.this.getIntent().getStringArrayListExtra(EXTRA_SERVER_COMMANDS);
        boolean appSupportsHdr = Game.this.getIntent().getBooleanExtra(EXTRA_APP_HDR, false);
        byte[] derCertData = Game.this.getIntent().getByteArrayExtra(EXTRA_SERVER_CERT);

        app = new NvApp(appName != null ? appName : "app", appUUID, appId, appSupportsHdr);

        try {
            if (derCertData != null) {
                serverCert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(derCertData));

                httpConn = new NvHTTP(new ComputerDetails.AddressTuple(host, port), httpsPort, uniqueId, serverCert, PlatformBinding.getCryptoProvider(this));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (appId == StreamConfiguration.INVALID_APP_ID) {
            finish();
            return;
        }

        // Initialize the MediaCodec helper before creating the decoder
        GlPreferences glPrefs = GlPreferences.readPreferences(this);
        MediaCodecHelper.initialize(this, glPrefs.glRenderer);

        // Check if the user has enabled HDR
        boolean willStreamHdr = false;
        if (prefConfig.enableHdr) {
            if (onExternelDisplay) {
                // Enforce HDR on unsupported hardware can still enable 10bit streaming for better quality
                willStreamHdr = true;
            } else {
                // Start our HDR checklist
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    Display.HdrCapabilities hdrCaps = currentDisplay.getHdrCapabilities();

                    // We must now ensure our display is compatible with HDR10
                    if (hdrCaps != null) {
                        // getHdrCapabilities() returns null on Lenovo Lenovo Mirage Solo (vega), Android 8.0
                        for (int hdrType : hdrCaps.getSupportedHdrTypes()) {
                            if (hdrType == Display.HdrCapabilities.HDR_TYPE_HDR10) {
                                willStreamHdr = true;
                                break;
                            }
                        }
                    }

                    if (!willStreamHdr) {
                        // Nope, no HDR for us :(
                        Notice.failed(this, R.string.toast_display_no_hdr10);
                    }
                }
                else {
                    Notice.failed(this, "HDR requires Android 7.0 or later");
                }
            }
        }

        // Check if the user has enabled performance stats overlay
        performanceOverlayView.setUp(!prefConfig.enablePerfOverlayLite, prefConfig.enablePerfOverlayBottom,
                prefConfig.fps, prefConfig.bitrate / 1000f, debugStream ? NetworkProfileDetector.PROFILE_LOCAL : networkProfile,
                prefConfig.enablePerfOverlayLite && prefConfig.enablePerfOverlayLiteDialog ? () -> showGameMenu(null) : null,
                // The menu swipe may begin on it
                () -> touchOnStream = true);
        if (prefConfig.enablePerfOverlay) {
            performanceOverlayView.setVisibility(View.VISIBLE);
        }
        if (prefConfig.enablePerfOverlayBottom) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) performanceOverlayView.getLayoutParams();
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            performanceOverlayView.setLayoutParams(params);
        }

        decoderRenderer = new MediaCodecDecoderRenderer(
                this,
                prefConfig,
                new CrashListener() {
                    @Override
                    public void notifyCrash(Exception e) {
                        // The MediaCodec instance is going down due to a crash
                        // let's tell the user something when they open the app again

                        // We must use commit because the app will crash when we return from this function
                        tombstonePrefs.edit().putInt("CrashCount", tombstonePrefs.getInt("CrashCount", 0) + 1).commit();
                        reportedCrash = true;
                    }
                },
                tombstonePrefs.getInt("CrashCount", 0),
                connMgr.isActiveNetworkMetered(),
                willStreamHdr,
                shouldInvertDecoderResolution,
                glPrefs.glRenderer,
                this);

// --- Force tight thresholds (prefConfig.forceTightThresholds) ---
        try {
            boolean forceTight = false;
            if (prefConfig != null) {
                try {
                    java.lang.reflect.Field f = prefConfig.getClass().getDeclaredField("forceTightThresholds");
                    f.setAccessible(true);
                    Object v = f.get(prefConfig);
                    if (v instanceof Boolean) forceTight = (Boolean) v;
                } catch (Throwable ignored) {}
            }
            try { decoderRenderer.setForceTightThresholds(forceTight); } catch (Throwable ignored) {}
            if (forceTight) {
                LimeLog.info("ForceTightThresholds enabled: using vsync-based thresholds on all devices");
            }
        } catch (Throwable ignored) {}

// --- latency profile selection ---
        try {
            if (prefConfig != null && prefConfig.preferLowerDelays) {
                // Intermediate: more responsive than Balanced but not 0 µs
                decoderRenderer.setPreferLowerDelays(true);
                decoderRenderer.setPreferLowerDelaysTimeoutUs(500);  // 0.5 ms
                prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                LimeLog.info("PreferLowerDelays: preferLowerDelays=true, timeout=500us, pacing=BALANCED");
            } else {
                // Balanced default
                decoderRenderer.setPreferLowerDelays(false);
                decoderRenderer.setPreferLowerDelaysTimeoutUs(2000); // 2 ms
                prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                LimeLog.info("Balanced: preferLowerDelays=false, timeout=2000us, pacing=BALANCED");
            }
        } catch (Throwable ignored) {}

// Don't stream HDR if the decoder can't support it
        if (willStreamHdr && !decoderRenderer.isHevcMain10Hdr10Supported() && !decoderRenderer.isAv1Main10Supported()) {
            willStreamHdr = false;
            Notice.failed(this, R.string.toast_decoder_no_hdr10);
        }
        // Display a message to the user if HEVC was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_HEVC && !decoderRenderer.isHevcSupported()) {
            Notice.failed(this, R.string.toast_no_hevc_decoder);
        }

        // Display a message to the user if AV1 was forced on but we still didn't find a decoder
        if (prefConfig.videoFormat == PreferenceConfiguration.FormatOption.FORCE_AV1 && !decoderRenderer.isAv1Supported()) {
            Notice.failed(this, R.string.toast_no_av1_decoder);
        }

        // H.264 is always supported
        int supportedVideoFormats = MoonBridge.VIDEO_FORMAT_H264;
        if (decoderRenderer.isHevcSupported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265;
            if (willStreamHdr && decoderRenderer.isHevcMain10Hdr10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_H265_MAIN10;
            }
        }
        if (decoderRenderer.isAv1Supported()) {
            supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN8;
            if (willStreamHdr && decoderRenderer.isAv1Main10Supported()) {
                supportedVideoFormats |= MoonBridge.VIDEO_FORMAT_AV1_MAIN10;
            }
        }

        int gamepadMask = ControllerHandler.getAttachedControllerMask(this);
        if (!prefConfig.multiController) {
            // Always set gamepad 1 present for when multi-controller is
            // disabled for games that don't properly support detection
            // of gamepads removed and replugged at runtime.
            gamepadMask = 1;
        }
        if (prefConfig.enableCrownFeatures) {
            // Control Deck gamepad buttons report as gamepad 1.
            gamepadMask |= 1;
        }

        // Set to the optimal mode for streaming
        float displayRefreshRate = prepareDisplayForRendering(currentDisplay);
        LimeLog.info("Display refresh rate: "+displayRefreshRate);

        // If the user requested frame pacing using a capped FPS, we will need to change our
        // desired FPS setting here in accordance with the active display refresh rate.
        int roundedRefreshRate = Math.round(displayRefreshRate);
        float chosenFrameRate = prefConfig.fps;
        if (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS) {
            if (prefConfig.fps >= roundedRefreshRate) {
                if (prefConfig.fps > roundedRefreshRate + 3) {
                    // Use frame drops when rendering above the screen frame rate
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Using drop mode for FPS > Hz");
                } else if (roundedRefreshRate <= 49) {
                    // Let's avoid clearly bogus refresh rates and fall back to legacy rendering
                    prefConfig.framePacing = PreferenceConfiguration.FRAME_PACING_BALANCED;
                    LimeLog.info("Bogus refresh rate: " + roundedRefreshRate);
                }
                else {
                    chosenFrameRate = roundedRefreshRate - 1;
                    LimeLog.info("Adjusting FPS target for screen to " + chosenFrameRate);
                }
            }
        }

        if (prefConfig.framePacingWarpFactor > 0) {
            chosenFrameRate *= prefConfig.framePacingWarpFactor;
        }

        // Without a network preset, metered networks use the metered bitrate setting
        if (isMetered && networkPreset == null) {
            prefConfig.bitrate = prefConfig.meteredBitrate;
        }

        StreamConfiguration config = new StreamConfiguration.Builder()
                .setResolution(
                        displayWidth,
                        displayHeight
                )
                .setLaunchRefreshRate(prefConfig.fps)
                .setRefreshRate(chosenFrameRate)
                .setVirtualDisplay(vDisplay)
                .setResolutionScaleFactor(prefConfig.resolutionScaleFactor)
                .setApp(app)
                .setEnableUltraLowLatency(prefConfig.enableUltraLowLatency)
                .setBitrate(prefConfig.bitrate)
                .setEnableSops(prefConfig.enableSops)
                .enableLocalAudioPlayback(prefConfig.playHostAudio)
                .setMaxPacketSize(1392)
                .setRemoteConfiguration(StreamConfiguration.STREAM_CFG_AUTO) // NvConnection will perform LAN and VPN detection
                .setSupportedVideoFormats(supportedVideoFormats)
                .setAttachedGamepadMask(gamepadMask)
                .setClientRefreshRateX100((int)(displayRefreshRate * 100))
                .setAudioConfiguration(prefConfig.audioConfiguration)
                .setColorSpace(decoderRenderer.getPreferredColorSpace())
                .setColorRange(decoderRenderer.getPreferredColorRange())
                .setPersistGamepadsAfterDisconnect(!prefConfig.multiController)
                .build();

        // Initialize the connection
        conn = new NvConnection(getApplicationContext(),
                new ComputerDetails.AddressTuple(host, port),
                httpsPort, uniqueId, config,
                PlatformBinding.getCryptoProvider(this), serverCert);
        controllerHandler = new ControllerHandler(this, conn, this, prefConfig);
        keyboardTranslator = new KeyboardTranslator(prefConfig);

        InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(keyboardTranslator, null);

        // Initialize trackpad contexts
        int cursorRefW = displayWidth > 0 ? displayWidth : REFERENCE_HORIZ_RES;
        int cursorRefH = displayHeight > 0 ? displayHeight : REFERENCE_VERT_RES;
        for (int i = 0; i < trackpadContextMap.length; i++) {
            TrackpadContext tc = new TrackpadContext(conn, i, prefConfig.trackpadSwapAxis, prefConfig.trackpadSensitivityX, prefConfig.trackpadSensitivityY);
            tc.setCursorMoveListener(zoomCursorMoveListener, cursorRefW, cursorRefH);
            trackpadContextMap[i] = tc;
        }

        if (Objects.equals(appUUID, NvApp.REMOTE_INPUT_UUID)) {
            // Force trackpad mode since we won't see anything on the screen
            isInputOnly = true;
            allowChangeMouseMode = false;
            applyMouseMode(2);
        } else {
            if (prefConfig.enableFullExDisplay && onExternelDisplay) {
                requestFocusToExternalDisplayControl(this);
                listenForExternalDisplayRemoval();
            }

            // Initialize touch contexts based on preferences
            // The mouse mode preference is also read in PreferenceConfiguration to set the boolean flags
            initMouseMode();
        }

        if (prefConfig.enableCrownFeatures) {
            try {
                initializeControllerManager();
                controllerManager.show(false);
            } catch (RuntimeException e) {
                // Never let a Crown failure take the whole stream down
                LimeLog.severe("Crown failed to start: " + android.util.Log.getStackTraceString(e));
                controllerManager = null;
                Notice.failed(this, "Crown failed to start: " + e);
            }
        }

        if (!decoderRenderer.isAvcSupported()) {
            if (spinner != null) {
                spinner.dismiss();
                spinner = null;
            }

            // If we can't find an AVC decoder, we can't proceed
            showEndNotice(false, "This device or ROM doesn't support hardware accelerated H.264 playback.");
            return;
        }

        // The connection will be started when the surface gets created
        //streamContainer.getHolder().addCallback(this);

        streamContainer.setOnSurfaceAvailable(() -> {
            if (debugStream) {
                if (!attemptedConnection) {
                    attemptedConnection = true;
                    startDebugStream();
                } else if (connected) {
                    com.limelight.utils.DebugStream.drawTestPicture(streamContainer.getSurface());
                }
                return;
            }
            if (!attemptedConnection) {
                LimeLog.info("Surface is available, starting connection...");
                attemptedConnection = true;

                // Der Decoder erhält die jeweils aktive Oberfläche vom Container
                decoderRenderer.setRenderTarget(streamContainer.getSurface());

                // Starten Sie die NvConnection
                conn.start(new AndroidAudioRenderer(Game.this, prefConfig.playHostAudio),
                        decoderRenderer, Game.this);
            }
        });

        gameMenuCallbacks = new GameMenu(this);

        floatingMenuButton = findViewById(R.id.floatingMenuButton);
        updateFloatingButtonVisibility(prefConfig.enableBackMenu && prefConfig.enableFloatingButton);
        initFloatingButton();

        overlayToggleButton = findViewById(R.id.overlayToggleZoomButton);
        setupOverlayToggleButton();

        //fixed size + pacing without back-pressure on MTK
        try {
            View root = findViewById(android.R.id.content);
            // Niente getIdentifier: troviamo la prima SurfaceView nel layout
            SurfaceView streamSurfaceView = findFirstSurfaceViewFrom(root);

            if (streamSurfaceView != null) {
                // Avoid resizes/glitches that break the compositor
                int vw = (prefConfig != null && prefConfig.width > 0) ? prefConfig.width : displayWidth;
                int vh = (prefConfig != null && prefConfig.height > 0) ? prefConfig.height : displayHeight;
                try { streamSurfaceView.getHolder().setFixedSize(vw, vh); } catch (Throwable ignored) {}
                try { streamSurfaceView.setZOrderOnTop(false); } catch (Throwable ignored) {}
                try { streamSurfaceView.setZOrderMediaOverlay(false); } catch (Throwable ignored) {}

                // 2) setFrameRate via reflection (compat < 30)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    float displayHz = 60f;
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                            displayHz = currentDisplay.getMode().getRefreshRate();
                        } else {
                            displayHz = currentDisplay.getRefreshRate();
                        }
                    } catch (Throwable ignored) {}

                    float targetFps = (prefConfig != null && prefConfig.fps > 0) ? prefConfig.fps : displayHz;

                    boolean isMTKDevice;
                    try {
                        String sum = (android.os.Build.MANUFACTURER + " " + android.os.Build.HARDWARE + " " + android.os.Build.BOARD)
                                .toLowerCase(java.util.Locale.US);
                        isMTKDevice = sum.contains("mtk") || sum.contains("mediatek");
                    } catch (Throwable t) { isMTKDevice = false; }

                    int compat = isMTKDevice
                            ? Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
                            : Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE;

                    try {
                        java.lang.reflect.Method m = SurfaceView.class.getMethod("setFrameRate", float.class, int.class);
                        m.invoke(streamSurfaceView, Math.min(targetFps, displayHz), compat);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private void setupOverlayToggleButton() {
        if (overlayToggleButton != null) {
            overlayToggleButton.setVisibility(prefConfig.showOverlayZoomToggleButton ? View.VISIBLE : View.GONE);
            updateZoomButtonAppearance();
            com.limelight.ui.StreamButton.setUp(overlayToggleButton, 1f, () -> {
                toggleZoomMode();
                updateZoomButtonAppearance();
            });
        }
    }

    private void updateZoomButtonAppearance() {
        if (overlayToggleButton != null) {
            com.limelight.ui.StreamButton.paint(overlayToggleButton, isPanZoomMode);
        }
    }

    private void listenForExternalDisplayRemoval() {
        DisplayManager displayManager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        displayManager.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {
            }

            @Override
            public void onDisplayRemoved(int displayId) {
                if (getSecondaryDisplay(getBaseContext()) == null) {
                    handleDisplayRemoved();
                    finish();
                }
            }

            @Override
            public void onDisplayChanged(int displayId) {
            }
        }, null);
    }

    private void handleDisplayRemoved() {
        NotificationManagerCompat.from(getBaseContext()).cancel(SECONDARY_SCREEN_NOTIFICATION_ID);
        closeExternalDisplayControl();
    }

    private void initFloatingButton() {
        if (floatingMenuButton != null) {
            com.limelight.ui.StreamButton.paint(floatingMenuButton, false);
            com.limelight.ui.StreamButton.setUp(floatingMenuButton, PreferenceManager.getDefaultSharedPreferences(this)
                    .getInt("seekbar_floating_button_opacity", 70) / 100f, () -> showGameMenu(null, floatingMenuButton));
        }
    }

    private boolean shouldAlignStreamTop() {
        View root = (View) rootView;
        boolean isPortrait = (root != null && root.getWidth() > 0 && root.getHeight() > 0)
                ? root.getHeight() > root.getWidth()
                : getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        return com.limelight.binding.input.advance_setting.element.CrownLayoutSlot.shouldAlignStreamTop(
                prefConfig.alignDisplayTopCenter,
                isPortrait,
                displayWidth,
                displayHeight,
                prefConfig.enableCrownFeatures
        );
    }

    private void updateStreamAlignment() {
        if (streamContainer == null) return;
        boolean alignTop = shouldAlignStreamTop();
        int desiredGravity = alignTop ? (Gravity.CENTER_HORIZONTAL | Gravity.TOP) : Gravity.CENTER;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) streamContainer.getLayoutParams();
        boolean changed = false;
        if (lp.gravity != desiredGravity) {
            lp.gravity = desiredGravity;
            changed = true;
        }
        if (alignTop && (lp.leftMargin != 0 || lp.rightMargin != 0)) {
            lp.leftMargin = 0;
            lp.rightMargin = 0;
            changed = true;
        }
        if (changed) {
            streamContainer.setLayoutParams(lp);
        }
        if (panZoomHandler != null) {
            panZoomHandler.setTopMode(alignTop);
        }
    }

    private void centerStreamOnDisplay() {
        View root = (View) rootView;
        if (root == null || root.getWidth() == 0 || shouldAlignStreamTop()) return;
        int displayWidth;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            displayWidth = getWindowManager().getCurrentWindowMetrics().getBounds().width();
        } else {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            displayWidth = dm.widthPixels;
        }
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        int leftGap = loc[0];
        int rightGap = displayWidth - (loc[0] + root.getWidth());
        // Only a cutout-sized gap; anything bigger is not ours to fix (split screen, freeform)
        if (leftGap < 0 || rightGap < 0 || Math.abs(leftGap - rightGap) > root.getWidth() / 4) {
            leftGap = rightGap = 0;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) streamContainer.getLayoutParams();
        // A centred FrameLayout child moves by (left - right) and loses (left + right) of width:
        // move it by half the difference and keep it inside the part that mirrors the cutout
        int d = leftGap - rightGap;
        int left = (Math.abs(d) - d / 2) / 2;
        int right = (Math.abs(d) + d / 2) / 2;
        if (lp.leftMargin != left || lp.rightMargin != right) {
            lp.leftMargin = left;
            lp.rightMargin = right;
            streamContainer.setLayoutParams(lp);
        }
    }

    private boolean exitSweepStarted;
    private static final long EXIT_SWEEP_MS = 480;

    /**
     * Leaving the stream: the lists' grey sweeps in from the right over everything, then the
     * activity closes with no window animation and the list underneath draws itself in.
     */
    @Override
    public void finish() {
        if (exitSweepStarted) {
            return;
        }
        exitSweepStarted = true;
        ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) || decor.getWindowVisibility() != View.VISIBLE
                || decor.getWidth() <= 0) {
            super.finish();
            return;
        }
        // Cover the camera cutout's strip too, or it stays black beside the grey
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            getWindow().setAttributes(lp);
        }
        if (!com.limelight.ui.DalbitLoaderView.animationsEnabled(this)) {
            com.limelight.ui.ListIntro.pending = true;
            Game.super.finish();
            if (Build.VERSION.SDK_INT >= 34) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
            }
            overridePendingTransition(0, 0);
            return;
        }
        final boolean isPortrait = decor.getHeight() > decor.getWidth();
        com.limelight.ui.SoftEdgeCover sweep = new com.limelight.ui.SoftEdgeCover(this);
        sweep.setDirection(isPortrait
                ? com.limelight.ui.SoftEdgeCover.Direction.FROM_TOP
                : com.limelight.ui.SoftEdgeCover.Direction.FROM_RIGHT);
        sweep.setColor(getColor(R.color.ui_shell_ground));
        sweep.setClickable(true);
        sweep.setElevation(10000f);
        decor.addView(sweep, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        final float featherMax = getResources().getDimensionPixelSize(R.dimen.loading_panel_edge);
        final float reach = (isPortrait ? decor.getHeight() : decor.getWidth()) + featherMax;
        final android.view.animation.PathInterpolator ease =
                new android.view.animation.PathInterpolator(0.65f, 0f, 0.35f, 1f);
        android.animation.ValueAnimator sweepIn = android.animation.ValueAnimator.ofFloat(0f, 1f);
        sweepIn.setDuration(EXIT_SWEEP_MS);
        sweepIn.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            sweep.setSolidWidth(reach * ease.getInterpolation(t));
            float s = Math.min(1f, t / 0.4f);
            sweep.setFeather(featherMax * s * s * (3f - 2f * s));
        });
        sweepIn.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                com.limelight.ui.ListIntro.pending = true;
                Game.super.finish();
                if (Build.VERSION.SDK_INT >= 34) {
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
                }
                overridePendingTransition(0, 0);
            }
        });
        sweepIn.start();
    }

    private boolean keyboardBuiltForPhone;
    private boolean deckBuiltForPhone;

    /** Throws the Control Deck away and builds it again at the current screen's size. */
    private void rebuildDeckForScreenClass() {
        boolean wasVisible = controllerManager.isVisible();
        try {
            if (controllerManager.getElementController() != null) {
                controllerManager.getElementController().dispose();
            }
        } catch (RuntimeException e) {
            LimeLog.warning("Deck dispose failed: " + e);
        }
        View old = ((View) rootView).findViewById(R.id.advance_setting_view);
        ViewGroup parent = (ViewGroup) old.getParent();
        int index = parent.indexOfChild(old);
        parent.removeView(old);
        parent.addView(getLayoutInflater().inflate(R.layout.advance_setting_view, parent, false), index);
        controllerManager = null;
        try {
            initializeControllerManager();
            if (wasVisible) {
                controllerManager.show(false);
            }
        } catch (RuntimeException e) {
            LimeLog.severe("Deck rebuild failed: " + android.util.Log.getStackTraceString(e));
            controllerManager = null;
        }
    }

    private void initkeyBoardLayoutController(){
        keyboardBuiltForPhone = ArtemisApplication.isPhone(this);
        keyBoardLayoutController = new KeyBoardLayoutController((FrameLayout)rootView, this, prefConfig);
        keyBoardLayoutController.refreshLayout();
        keyBoardLayoutController.show();
    }

    public void toggleFullKeyboard() {
        if (isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleFullKeyboard();
            return;
        }
        // One keyboard at a time
        if (!isFullKeyboardUp()) {
            AndroidKeyboard.hide(this);
        }
        if (keyBoardLayoutController == null) {
            initkeyBoardLayoutController();
            return;
        }
        keyBoardLayoutController.toggleVisibility();
    }

    /** Here or on the control screen of an external display. */
    public boolean isFullKeyboardUp() {
        return isOnExternalDisplay() ? ExternalDisplayControlActivity.isFullKeyboardUp()
                : keyBoardLayoutController != null && keyBoardLayoutController.isKeyboardVisible();
    }

    /** Closes the full keyboard, here or on the control screen of an external display. False when none is up. */
    private boolean closeFullKeyboard() {
        return (keyBoardLayoutController != null && keyBoardLayoutController.close())
                || ExternalDisplayControlActivity.closeFullKeyboard();
    }

    private void setPreferredOrientationForActivity() {
        // Dalbit: phones are landscape only
        if (ArtemisApplication.isPhone(this)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            return;
        }

        Display display = getActiveDisplay(Game.this, prefConfig);

        // For semi-square displays, we use more complex logic to determine which orientation to use (if any)
        if (PreferenceConfiguration.isSquarishScreen(display)) {
            int desiredOrientation = Configuration.ORIENTATION_UNDEFINED;

            // For native resolution, we will lock the orientation to the one that matches the specified resolution
            if (PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height)) {
                if (displayWidth > displayHeight) {
                    desiredOrientation = Configuration.ORIENTATION_LANDSCAPE;
                }
                else {
                    desiredOrientation = Configuration.ORIENTATION_PORTRAIT;
                }
            }

            if (desiredOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
            }
            else if (desiredOrientation == Configuration.ORIENTATION_PORTRAIT) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            }
            else {
                // If we don't have a reason to lock to portrait or landscape, allow any orientation
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
            }
        }
        else {
            // Lock to current orientation
            if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
            }
        }
    }

    private int expectedLoadingOrientation() {
        // Multi-window / split-screen ignores requested orientation, so follow live window dimensions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode()) {
            return Configuration.ORIENTATION_UNDEFINED;
        }
        int req = getRequestedOrientation();
        if (req == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                || req == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                || req == ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
                || req == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE) {
            return Configuration.ORIENTATION_LANDSCAPE;
        }
        if (req == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                || req == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                || req == ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                || req == ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT) {
            return Configuration.ORIENTATION_PORTRAIT;
        }
        return Configuration.ORIENTATION_UNDEFINED;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // Track orientation changes when auto-orientation is enabled
        if (prefConfig.autoOrientation
                && (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
                || newConfig.orientation == Configuration.ORIENTATION_PORTRAIT)) {
            currentOrientation = newConfig.orientation;
        }

        // Set requested orientation for possible new screen size
        setPreferredOrientationForActivity();
        updateStreamAlignment();
        if (spinner != null && spinner.isShowing()) {
            spinner.onOrientationChanged(expectedLoadingOrientation());
        }

        // A foldable folded or unfolded mid-stream: phone and tablet size the deck differently
        boolean phoneNow = ArtemisApplication.isPhone(this);
        if (keyBoardLayoutController != null && keyboardBuiltForPhone != phoneNow) {
            keyBoardLayoutController.close();
            keyBoardLayoutController.detach();
            keyBoardLayoutController = null;
        }
        if(keyBoardLayoutController != null){
            keyBoardLayoutController.refreshLayout();
        }

        if (controllerManager != null && deckBuiltForPhone != phoneNow) {
            rebuildDeckForScreenClass();
        } else if (controllerManager != null) {
            controllerManager.refreshLayout();
        }

        // Hide on-screen overlays in PiP mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isInPictureInPictureMode()) {
                isHidingOverlays = true;

                floatingButtonShown = floatingMenuButton.isShown();

                if (floatingButtonShown) {
                    floatingMenuButton.setVisibility(View.GONE);
                }

                overlayToggleZoomButtonShown = overlayToggleButton != null && overlayToggleButton.isShown();

                if (overlayToggleZoomButtonShown) {
                    overlayToggleButton.setVisibility(View.GONE);
                }

                if (controllerManager != null) {
                    crownShownBeforePip = prefConfig.enableCrownFeatures && controllerManager.isVisible();
                    controllerManager.hide(false);
                }

                if (keyBoardLayoutController!=null && keyBoardLayoutController.shown) {
                    keyBoardLayoutController.hide(true);
                }

                hideGameMenu();

                performanceOverlayView.setVisibility(View.GONE);
                notificationOverlayView.setVisibility(View.GONE);
                if (streamNotices != null) streamNotices.stop();

                // Disable sensors while in PiP mode
                controllerHandler.disableSensors();

                // Update GameManager state to indicate we're in PiP (still gaming, but interruptible)
                UiHelper.notifyStreamEnteringPiP(this);
            }
            else {
                isHidingOverlays = false;

                if (floatingButtonShown) {
                    floatingMenuButton.setVisibility(View.VISIBLE);
                }

                if (overlayToggleZoomButtonShown) {
                    overlayToggleButton.setVisibility(View.VISIBLE);
                }

                // Restore overlays to previous state when leaving PiP

                if (controllerManager != null && crownShownBeforePip) {
                    controllerManager.show(false);
                }

                if(keyBoardLayoutController!=null && keyBoardLayoutController.shown){
                    keyBoardLayoutController.show();
                }

                updatePerformanceOverlay();

                notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);
                if (streamNotices != null) streamNotices.start();

                // Enable sensors again after exiting PiP
                controllerHandler.enableSensors();

                // Update GameManager state to indicate we're out of PiP (gaming, non-interruptible)
                UiHelper.notifyStreamExitingPiP(this);
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.O)
    private PictureInPictureParams getPictureInPictureParams(boolean autoEnter) {
        View view;
        Rect hint;
        if (prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.FIT && streamContainer.getScaleX() == 1) {
            view = streamContainer;
        } else {
            view = (View)rootView;
        }

        int[] viewLocation = new int[2];

        view.getLocationOnScreen(viewLocation);

        int left = viewLocation[0];
        int top = viewLocation[1];
        int width = view.getWidth();
        int height = view.getHeight();
        Rational aspectRatio = new Rational(width, height);
        hint = new Rect(left, top, left + width, top + height);

        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setAspectRatio(aspectRatio)
                        .setSourceRectHint(hint);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter);
            builder.setSeamlessResizeEnabled(true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (appName != null) {
                builder.setTitle(appName);
                if (pcName != null) {
                    builder.setSubtitle(pcName);
                }
            }
            else if (pcName != null) {
                builder.setTitle(pcName);
            }
        }

        return builder.build();
    }

    public void updatePipAutoEnter() {
        if (!prefConfig.enablePip || isOnExternalDisplay()) {
            return;
        }

        boolean autoEnter = connected && suppressPipRefCount == 0;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setPictureInPictureParams(getPictureInPictureParams(autoEnter));
        }
        else {
            autoEnterPip = autoEnter;
        }
    }

    public void setMetaKeyCaptureState(boolean enabled) {
        // This uses custom APIs present on some Samsung devices to allow capture of
        // meta key events while streaming.
        try {
            Class<?> semWindowManager = Class.forName("com.samsung.android.view.SemWindowManager");
            Method getInstanceMethod = semWindowManager.getMethod("getInstance");
            Object manager = getInstanceMethod.invoke(null);

            if (manager != null) {
                Class<?>[] parameterTypes = new Class<?>[2];
                parameterTypes[0] = ComponentName.class;
                parameterTypes[1] = boolean.class;
                Method requestMetaKeyEventMethod = semWindowManager.getDeclaredMethod("requestMetaKeyEvent", parameterTypes);
                requestMetaKeyEventMethod.invoke(manager, this.getComponentName(), enabled);
            }
            else {
                LimeLog.warning("SemWindowManager.getInstance() returned null");
            }
        } catch (ClassNotFoundException | NoSuchMethodException | InvocationTargetException |
                 IllegalAccessException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();

        // PiP is only supported on Oreo and later, and we don't need to manually enter PiP on
        // Android S and later. On Android R, we will use onPictureInPictureRequested() instead.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (autoEnterPip && !isOnExternalDisplay()) {
                try {
                    // This has thrown all sorts of weird exceptions on Samsung devices
                    // running Oreo. Just eat them and close gracefully on leave, rather
                    // than crashing.
                    enterPictureInPictureMode(getPictureInPictureParams(false));
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.R)
    public boolean onPictureInPictureRequested() {
        // Enter PiP when requested unless we're on Android 12 which supports auto-enter.
        if (autoEnterPip && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            enterPictureInPictureMode(getPictureInPictureParams(false));
        }
        return true;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        // We can't guarantee the state of modifiers keys which may have
        // lifted while focus was not on us. Clear the modifier state.
        this.modifierFlags = 0;

        // With Android native pointer capture, capture is lost when focus is lost,
        // so it must be requested again when focus is regained.
        inputCaptureProvider.onWindowFocusChanged(hasFocus);
    }

    private boolean isRefreshRateEqualMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                refreshRate <= prefConfig.fps + 3;
    }

    private boolean isRefreshRateGoodMatch(float refreshRate) {
        return refreshRate >= prefConfig.fps &&
                Math.round(refreshRate) % prefConfig.fps <= 3;
    }

    private boolean shouldIgnoreInsetsForResolution(int width, int height) {
        // Never ignore insets for non-native resolutions
        if (!PreferenceConfiguration.isNativeResolution(width, height)) {
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display display = getActiveDisplay(Game.this, prefConfig);
            for (Display.Mode candidate : display.getSupportedModes()) {
                // Ignore insets if this is an exact match for the display resolution
                if ((width == candidate.getPhysicalWidth() && height == candidate.getPhysicalHeight()) ||
                        (height == candidate.getPhysicalWidth() && width == candidate.getPhysicalHeight())) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean mayReduceRefreshRate() {
        return prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_CAP_FPS ||
                prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS ||
                (prefConfig.framePacing == PreferenceConfiguration.FRAME_PACING_BALANCED && prefConfig.reduceRefreshRate);
    }

    public boolean isOnExternalDisplay() {
        return onExternelDisplay;
    }

    private float prepareDisplayForRendering(Display currentDisplay) {
        WindowManager.LayoutParams windowLayoutParams = getWindow().getAttributes();
        float displayRefreshRate;

        // On M, we can explicitly set the optimal display mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode bestMode = currentDisplay.getMode();
            boolean isNativeResolutionStream = PreferenceConfiguration.isNativeResolution(prefConfig.width, prefConfig.height);
            boolean refreshRateIsGood = isRefreshRateGoodMatch(bestMode.getRefreshRate());
            boolean refreshRateIsEqual = isRefreshRateEqualMatch(bestMode.getRefreshRate());

            LimeLog.info("Current display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            for (Display.Mode candidate : currentDisplay.getSupportedModes()) {
                boolean refreshRateReduced = candidate.getRefreshRate() < bestMode.getRefreshRate();
                boolean resolutionReduced = candidate.getPhysicalWidth() < bestMode.getPhysicalWidth() ||
                        candidate.getPhysicalHeight() < bestMode.getPhysicalHeight();
                boolean resolutionFitsStream = candidate.getPhysicalWidth() >= prefConfig.width &&
                        candidate.getPhysicalHeight() >= prefConfig.height;

                LimeLog.info("Examining display mode: "+candidate.getPhysicalWidth()+"x"+
                        candidate.getPhysicalHeight()+"x"+candidate.getRefreshRate());

                if (candidate.getPhysicalWidth() > 4096 && prefConfig.width <= 4096) {
                    // Avoid resolutions options above 4K to be safe
                    continue;
                }

                // On non-4K streams, we force the resolution to never change unless it's above
                // 60 FPS, which may require a resolution reduction due to HDMI bandwidth limitations,
                // or it's a native resolution stream.
                if (prefConfig.width < 3840 && prefConfig.fps <= 60 && !isNativeResolutionStream) {
                    if (currentDisplay.getMode().getPhysicalWidth() != candidate.getPhysicalWidth() ||
                            currentDisplay.getMode().getPhysicalHeight() != candidate.getPhysicalHeight()) {
                        continue;
                    }
                }

                // Make sure the resolution doesn't regress unless if it's over 60 FPS
                // where we may need to reduce resolution to achieve the desired refresh rate.
                if (resolutionReduced && !(prefConfig.fps > 60 && resolutionFitsStream)) {
                    continue;
                }

                if (mayReduceRefreshRate() && refreshRateIsEqual && !isRefreshRateEqualMatch(candidate.getRefreshRate())) {
                    // If we had an equal refresh rate and this one is not, skip it. In min latency
                    // mode, we want to always prefer the highest frame rate even though it may cause
                    // microstuttering.
                    continue;
                }
                else if (refreshRateIsGood) {
                    // We've already got a good match, so if this one isn't also good, it's not
                    // worth considering at all.
                    if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                        continue;
                    }

                    if (mayReduceRefreshRate()) {
                        // User asked for the lowest possible refresh rate, so don't raise it if we
                        // have a good match already
                        if (candidate.getRefreshRate() > bestMode.getRefreshRate()) {
                            continue;
                        }
                    }
                    else {
                        // User asked for the highest possible refresh rate, so don't reduce it if we
                        // have a good match already
                        if (refreshRateReduced) {
                            continue;
                        }
                    }
                }
                else if (!isRefreshRateGoodMatch(candidate.getRefreshRate())) {
                    // We didn't have a good match and this match isn't good either, so just don't
                    // reduce the refresh rate.
                    if (refreshRateReduced) {
                        continue;
                    }
                } else {
                    // We didn't have a good match and this match is good. Prefer this refresh rate
                    // even if it reduces the refresh rate. Lowering the refresh rate can be beneficial
                    // when streaming a 60 FPS stream on a 90 Hz device. We want to select 60 Hz to
                    // match the frame rate even if the active display mode is 90 Hz.
                }

                bestMode = candidate;
                refreshRateIsGood = isRefreshRateGoodMatch(candidate.getRefreshRate());
                refreshRateIsEqual = isRefreshRateEqualMatch(candidate.getRefreshRate());
            }

            LimeLog.info("Best display mode: "+bestMode.getPhysicalWidth()+"x"+
                    bestMode.getPhysicalHeight()+"x"+bestMode.getRefreshRate());

            // Only apply new window layout parameters if we've actually changed the display mode
            if (currentDisplay.getMode().getModeId() != bestMode.getModeId()) {
                // If we only changed refresh rate and we're on an OS that supports Surface.setFrameRate()
                // use that instead of using preferredDisplayModeId to avoid the possibility of triggering
                // bugs that can cause the system to switch from 4K60 to 4K24 on Chromecast 4K.
                if (prefConfig.enforceDisplayMode ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        currentDisplay.getMode().getPhysicalWidth() != bestMode.getPhysicalWidth() ||
                        currentDisplay.getMode().getPhysicalHeight() != bestMode.getPhysicalHeight()) {
                    // Apply the display mode change
                    windowLayoutParams.preferredDisplayModeId = bestMode.getModeId();
                    getWindow().setAttributes(windowLayoutParams);
                }
                else {
                    LimeLog.info("Using setFrameRate() instead of preferredDisplayModeId due to matching resolution");
                }
            }
            else {
                LimeLog.info("Current display mode is already the best display mode");
            }

            displayRefreshRate = bestMode.getRefreshRate();
        }
        // On L, we can at least tell the OS that we want a refresh rate
        else {
            float bestRefreshRate = currentDisplay.getRefreshRate();
            for (float candidate : currentDisplay.getSupportedRefreshRates()) {
                LimeLog.info("Examining refresh rate: "+candidate);

                if (candidate > bestRefreshRate) {
                    // Ensure the frame rate stays around 60 Hz for <= 60 FPS streams
                    if (prefConfig.fps <= 60) {
                        if (candidate >= 63) {
                            continue;
                        }
                    }

                    bestRefreshRate = candidate;
                }
            }

            LimeLog.info("Selected refresh rate: "+bestRefreshRate);
            windowLayoutParams.preferredRefreshRate = bestRefreshRate;
            displayRefreshRate = bestRefreshRate;

            // Apply the refresh rate change
            getWindow().setAttributes(windowLayoutParams);
        }

        // Until Marshmallow, we can't ask for a 4K display mode, so we'll
        // need to hint the OS to provide one.
        boolean aspectRatioMatch = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // We'll calculate whether we need to scale by aspect ratio. If not, we'll use
            // setFixedSize so we can handle 4K properly. The only known devices that have
            // >= 4K screens have exactly 4K screens, so we'll be able to hit this good path
            // on these devices. On Marshmallow, we can start changing to 4K manually but no
            // 4K devices run 6.0 at the moment.
            Point screenSize = new Point(0, 0);
            currentDisplay.getSize(screenSize);

            double screenAspectRatio = ((double)screenSize.y) / screenSize.x;
            double streamAspectRatio = ((double)displayHeight) / displayWidth;
            if (Math.abs(screenAspectRatio - streamAspectRatio) < 0.001|| isOnExternalDisplay()) {
                LimeLog.info("Stream has compatible aspect ratio with output display");
                aspectRatioMatch = true;
            }
        }

        // Don't do setFixedSize since it might not update the view dimensions correctly when entering PiP mode
        if (!(prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.STRETCH || aspectRatioMatch)) {
            // Set the surface to scale based on the aspect ratio of the stream
            streamContainer.setDesiredAspectRatio((double)displayWidth / (double)displayHeight);
            streamContainer.setFillDisplay(prefConfig.videoScaleMode == PreferenceConfiguration.ScaleMode.FILL);
            LimeLog.info("surfaceChanged-->"+(double)displayWidth / (double)displayHeight);
            LimeLog.info("scaleMode-->"+prefConfig.videoScaleMode);
        }

        // Set the desired refresh rate that will get passed into setFrameRate() later
        desiredRefreshRate = displayRefreshRate;

        if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
                getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || isOnExternalDisplay()) {// TVs may take a few moments to switch refresh rates, and we can probably assume
            // it will be eventually activated.
            // external displays cant be compared with displaymanager currents display refreshrate
            // TODO: Improve this
            return displayRefreshRate;
        }
        else {
            // Use the lower of the current refresh rate and the selected refresh rate.
            // The preferred refresh rate may not actually be applied (ex: Battery Saver mode).
            return Math.min(currentDisplay.getRefreshRate(), displayRefreshRate);
        }
    }

    @SuppressLint("InlinedApi")
    private final Runnable hideSystemUi = new Runnable() {
        @Override
        public void run() {
            // TODO: Do we want to use WindowInsetsController here on R+ instead of
            // SYSTEM_UI_FLAG_IMMERSIVE_STICKY? They seem to do the same thing as of S...

            // In multi-window mode on N+, we need to drop our layout flags or we'll
            // be drawing underneath the system UI.
            if (!prefConfig.fullScreen || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInMultiWindowMode())) {
                Game.this.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            }
            else {
                // Use immersive mode
                Game.this.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                                View.SYSTEM_UI_FLAG_FULLSCREEN |
                                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        }
    };

    private void hideSystemUi(int delay) {
        Handler h = getWindow().getDecorView().getHandler();
        if (h != null) {
            h.removeCallbacks(hideSystemUi);
            h.postDelayed(hideSystemUi, delay);
        }
    }

    @Override
    @TargetApi(Build.VERSION_CODES.N)
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);

        // In multi-window, we don't want to use the full-screen layout
        // flag. It will cause us to collide with the system UI.
        // This function will also be called for PiP so we can cover
        // that case here too.
        if (isInMultiWindowMode) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoBackground();
        }
        else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            decoderRenderer.notifyVideoForeground();
        }

        // Correct the system UI visibility flags
        hideSystemUi(50);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (controllerManager != null && controllerManager.getElementController() != null) {
            controllerManager.getElementController().cancelDirectConfigSwitch();
            controllerManager.getElementController().dismissWindows();
            controllerManager.getElementController().closeBackdrop();
        }
        if (streamBackdrop != null && Build.VERSION.SDK_INT >= 31) streamBackdrop.close();

        instance = null;
        timerHandler.removeCallbacksAndMessages(null);

        if (networkPreset != null) {
            ProfilesManager.getInstance().clearSessionProfile(networkPreset.getUuid());
        }
        ProfilesManager.getInstance().clearSessionTarget();

        if (dataStartBytes >= 0) {
            long used = getAppTrafficBytes() - dataStartBytes;
            if (used > 0) {
                Notice.next(getApplicationContext(), getString(R.string.data_usage_session,
                        formatDataSize(used)));
            }
            dataStartBytes = -1;
        }

        if (prefConfig.enableFullExDisplay) handleDisplayRemoved();

        if (controllerHandler != null) {
            controllerHandler.destroy();
        }
        if (keyboardTranslator != null) {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            inputManager.unregisterInputDeviceListener(keyboardTranslator);
        }

        if (lowLatencyWifiLock != null) {
            lowLatencyWifiLock.release();
        }
        if (highPerfWifiLock != null) {
            highPerfWifiLock.release();
        }

        // Save zoom/pan before other cleanup
        if (prefConfig != null && prefConfig.rememberZoomPan && panZoomHandler != null) {
            SharedPreferences basePrefs = PreferenceManager.getDefaultSharedPreferences(this);
            basePrefs.edit()
                    .putFloat("number_zoom_scale", panZoomHandler.getScaleFactor())
                    .putFloat("number_pan_offset_x", panZoomHandler.getChildX())
                    .putFloat("number_pan_offset_y", panZoomHandler.getChildY())
                    .apply();
        }

        if (connectedToUsbDriverService) {
            // Unbind from the discovery service
            unbindService(usbDriverServiceConnection);
        }

        // Destroy the capture provider
        inputCaptureProvider.destroy();
        streamContainer.onDestroy();
    }

    @Override
    protected void onPause() {
        if (isFinishing()) {
            // Stop any further input device notifications before we lose focus (and pointer capture)
            if (controllerHandler != null) {
                controllerHandler.stop();
            }

            // Ungrab input to prevent further input device notifications
            setInputGrabState(false);
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();

        SpinnerDialog.closeDialogs(this);
        Dialog.closeDialogs();
        hideGameMenu();
        if (streamNotices != null) streamNotices.stop();
        // What is being typed for a button is saved after a pause, which may not come any more
        if (controllerManager != null && controllerManager.getElementController() != null) {
            controllerManager.getElementController().flushSettings();
        }

        if(keyBoardLayoutController!=null){
            keyBoardLayoutController.hide();
        }

        if (conn != null) {
            int videoFormat = decoderRenderer.getActiveVideoFormat();

            displayedFailureDialog = true;
            stopConnection();
            String message = null;
            String selectedVideoFormat = "";

            int averageEndToEndLat = decoderRenderer.getAverageEndToEndLatency();
            int averageDecoderLat = decoderRenderer.getAverageDecoderLatency();

            if (averageEndToEndLat > 0) {
                message = getResources().getString(R.string.conn_client_latency) + " " + averageEndToEndLat + " ms";
                if (averageDecoderLat > 0) {
                    message += " (" + getResources().getString(R.string.conn_client_latency_hw) + " " + averageDecoderLat + " ms)";
                }
            } else if (averageDecoderLat > 0) {
                message = getResources().getString(R.string.conn_hardware_latency) + " " + averageDecoderLat + " ms";
            }

            // Add the video codec to the post-stream toast
            selectedVideoFormat += " [";

            if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H264) != 0) {
                selectedVideoFormat += "H.264";
            } else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_H265) != 0) {
                selectedVideoFormat += "HEVC";
            } else if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_AV1) != 0) {
                selectedVideoFormat += "AV1";
            }
            else {
                selectedVideoFormat += "UNKNOWN";
            }

            if ((videoFormat & MoonBridge.VIDEO_FORMAT_MASK_10BIT) != 0) {
                selectedVideoFormat += " HDR";
            }

            selectedVideoFormat += "]";

            if (message != null) {
                message += selectedVideoFormat;
            }

            if (message != null) {
                if (prefConfig.enableLatencyToast) {
                    Notice.show(this, message);
                }
            }

            // Clear the tombstone count if we terminated normally
            if (!reportedCrash && tombstonePrefs.getInt("CrashCount", 0) != 0) {
                tombstonePrefs.edit()
                        .putInt("CrashCount", 0)
                        .putInt("LastNotifiedCrashCount", 0)
                        .apply();
            }
            if(prefConfig.enablePerfLogging && decoderRenderer.performanceWasTracked()) {
                new PerformanceDataTracker().savePerformanceStatistics(
                        getBaseContext(),
                        Build.MODEL,
                        Build.VERSION.SDK_INT + "",
                        BuildConfig.VERSION_NAME,
                        selectedVideoFormat,
                        decoderRenderer.getMinDecoderLatency(),
                        decoderRenderer.getMinDecoderLatencyFullLog(),
                        String.valueOf((prefConfig.bitrate / 1000)),
                        displayWidth + "x" + displayHeight,
                        prefConfig.fps + " hz",
                        decoderRenderer.getAverageDecoderLatency() + " ms",
                        PreferenceConfiguration.getSelectedFramePacingName(getBaseContext()),
                        formatCurrentTime(System.currentTimeMillis())
                );
            }

        }

        finish();
    }

    public static String formatCurrentTime(long currentTimeMillis) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        Date date = new Date(currentTimeMillis);
        return dateFormat.format(date);
    }

    private void setInputGrabState(boolean grab) {
        // Grab/ungrab the mouse cursor
        if (grab) {
            inputCaptureProvider.enableCapture();

            // Enabling capture may hide the cursor again, so
            // we will need to show it again.
            if (cursorVisible) {
                inputCaptureProvider.showCursor();
            }
        }
        else {
            inputCaptureProvider.disableCapture();
        }

        // Grab/ungrab system keyboard shortcuts
        setMetaKeyCaptureState(grab);

        grabbedInput = grab;
    }

    private final Runnable toggleGrab = new Runnable() {
        @Override
        public void run() {
            setInputGrabState(!grabbedInput);
        }
    };

    // Returns true if the key stroke was consumed
    private boolean handleSpecialKeys(int androidKeyCode, boolean down) {
        int modifierMask = 0;
        int nonModifierKeyCode = KeyEvent.KEYCODE_UNKNOWN;

        if (androidKeyCode == KeyEvent.KEYCODE_CTRL_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_CTRL;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_SHIFT_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_SHIFT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_ALT_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            if (prefConfig.rightAltAsMeta && androidKeyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
                // Remap Right Alt → Command (VK_LWIN) for Mac streaming
                if (down) {
                    modifierFlags |= KeyboardPacket.MODIFIER_META;
                } else {
                    modifierFlags &= ~KeyboardPacket.MODIFIER_META;
                }
                conn.sendKeyboardInput((short) KeyboardTranslator.VK_LWIN,
                        down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP,
                        (byte) modifierFlags, (byte) 0);
                return true;
            }
            modifierMask = KeyboardPacket.MODIFIER_ALT;
        }
        else if (androidKeyCode == KeyEvent.KEYCODE_META_LEFT ||
                androidKeyCode == KeyEvent.KEYCODE_META_RIGHT) {
            modifierMask = KeyboardPacket.MODIFIER_META;
        }
        else {
            nonModifierKeyCode = androidKeyCode;
        }

        if (down) {
            this.modifierFlags |= modifierMask;
        }
        else {
            this.modifierFlags &= ~modifierMask;
        }

        // Handle the special combos on the key up
        if (waitingForAllModifiersUp || specialKeyCode != KeyEvent.KEYCODE_UNKNOWN) {
            if (specialKeyCode == androidKeyCode) {
                // If this is a key up for the special key itself, eat that because the host never saw the original key down
                return true;
            }
            else if (modifierFlags != 0) {
                // While we're waiting for modifiers to come up, eat all key downs and allow all key ups to pass
                return down;
            }
            else {
                // When all modifiers are up, perform the special action
                switch (specialKeyCode) {
                    // Toggle input grab
                    case KeyEvent.KEYCODE_Z:
                        Handler h = getWindow().getDecorView().getHandler();
                        if (h != null) {
                            h.postDelayed(toggleGrab, 250);
                        }
                        break;

                    // Quit
                    case KeyEvent.KEYCODE_Q:
                        finish();
                        break;

                    // Toggle cursor visibility
                    case KeyEvent.KEYCODE_C:
                        toggleLocalCursor();
                        break;

                    default:
                        break;
                }

                // Reset special key state
                specialKeyCode = KeyEvent.KEYCODE_UNKNOWN;
                waitingForAllModifiersUp = false;
            }
        }
        // Check if Ctrl+Alt+Shift is down when a non-modifier key is pressed
        else if ((modifierFlags & (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT)) ==
                (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_SHIFT) &&
                (down && nonModifierKeyCode != KeyEvent.KEYCODE_UNKNOWN)) {
            switch (androidKeyCode) {
                case KeyEvent.KEYCODE_Z:
                case KeyEvent.KEYCODE_Q:
                case KeyEvent.KEYCODE_C:
                    // Remember that a special key combo was activated, so we can consume all key
                    // events until the modifiers come up
                    specialKeyCode = androidKeyCode;
                    waitingForAllModifiersUp = true;
                    return true;

                default:
                    // This isn't a special combo that we consume on the client side
                    return false;
            }
        }

        // Not a special combo
        return false;
    }

    // We cannot simply use modifierFlags for all key event processing, because
    // some IMEs will not generate real key events for pressing Shift. Instead
    // they will simply send key events with isShiftPressed() returning true,
    // and we will need to send the modifier flag ourselves.
    private byte getModifierState(KeyEvent event) {
        // Start with the global modifier state to ensure we cover the case
        // detailed in https://github.com/moonlight-stream/moonlight-android/issues/840
        byte modifier = getModifierState();
        if (event.isShiftPressed()) {
            modifier |= KeyboardPacket.MODIFIER_SHIFT;
        }
        if (event.isCtrlPressed()) {
            modifier |= KeyboardPacket.MODIFIER_CTRL;
        }
        if (event.isAltPressed()) {
            // When Right Alt is remapped to Meta, only treat Alt as held if Left Alt is specifically pressed
            if (!prefConfig.rightAltAsMeta || (event.getMetaState() & KeyEvent.META_ALT_LEFT_ON) != 0) {
                modifier |= KeyboardPacket.MODIFIER_ALT;
            }
        }
        if (event.isMetaPressed()) {
            modifier |= KeyboardPacket.MODIFIER_META;
        }
        return modifier;
    }

    private byte getModifierState() {
        return (byte) modifierFlags;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return handleKeyDown(event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean handleKeyDown(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        if (editingLayout) {
            return handleEditingKey(event);
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click. This event WILL repeat if
        // the right mouse button is held down, so we ignore those.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;

        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonDown(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            // Let this method take duplicate key down events
            if (handleSpecialKeys(event.getKeyCode(), true)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            // We'll send it as a raw key event if we have a key mapping, otherwise we'll send it
            // as UTF-8 text (if it's a printable character).
            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getScanCode(), deviceId);
            if (translated == 0) {
                if (prefConfig.backAsMeta && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    translated = 0x5b; // Meta key
                } else {
                    // Make sure it has a valid Unicode representation and it's not a dead character
                    // (which we don't support). If those are true, we can send it as UTF-8 text.
                    //
                    // NB: We need to be sure this happens before the getRepeatCount() check because
                    // UTF-8 events don't auto-repeat on the host side.
                    int unicodeChar = event.getUnicodeChar();
                    if ((unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0) {
                        conn.sendUtf8Text(""+(char)unicodeChar);
                        return true;
                    }

                    return false;
                }
            }

            // Eat repeat down events
            if (event.getRepeatCount() > 0) {
                return true;
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_DOWN, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), deviceId) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    private boolean handleEditingKey(KeyEvent event) {
        // The Back that some Android versions make up for a right click
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            return true;
        }
        return controllerManager != null && controllerManager.getElementController() != null
                && controllerManager.getElementController().handleEditKey(event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return handleKeyUp(event) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean handleKeyUp(KeyEvent event) {
        // Pass-through virtual navigation keys
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }

        if (editingLayout) {
            return handleEditingKey(event);
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        // Handle a synthetic back button event that some Android OS versions
        // create as a result of a right-click.
        int eventSource = event.getSource();
        if ((eventSource == InputDevice.SOURCE_MOUSE ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE) &&
                event.getKeyCode() == KeyEvent.KEYCODE_BACK) {

            // Send the right mouse button event if mouse back and forward
            // are disabled. If they are enabled, handleMotionEvent() will take
            // care of this.
            if (!prefConfig.mouseNavButtons) {
                conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
            }

            // Always return true, otherwise the back press will be propagated
            // up to the parent and finish the activity.
            return true;
        }

        boolean handled = false;
        if (ControllerHandler.isGameControllerDevice(event.getDevice())) {
            // Always try the controller handler first, unless it's an alphanumeric keyboard device.
            // Otherwise, controller handler will eat keyboard d-pad events.
            handled = controllerHandler.handleButtonUp(event);
        }

        // Try the keyboard handler if it wasn't handled as a game controller
        if (!handled) {
            if (handleSpecialKeys(event.getKeyCode(), false)) {
                return true;
            }

            // Pass through keyboard input if we're not grabbing
            if (!grabbedInput) {
                return false;
            }

            short translated = keyboardTranslator.translate(event.getKeyCode(), event.getScanCode(), deviceId);
            if (translated == 0) {
                if (prefConfig.backAsMeta && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    translated = 0x5b; // Meta key
                } else {
                    // If we sent this event as UTF-8 on key down, also report that it was handled
                    // when we get the key up event for it.
                    int unicodeChar = event.getUnicodeChar();
                    return (unicodeChar & KeyCharacterMap.COMBINING_ACCENT) == 0 && (unicodeChar & KeyCharacterMap.COMBINING_ACCENT_MASK) != 0;
                }
            }

            conn.sendKeyboardInput(translated, KeyboardPacket.KEY_UP, getModifierState(event),
                    keyboardTranslator.hasNormalizedMapping(event.getKeyCode(), deviceId) ? 0 : MoonBridge.SS_KBE_FLAG_NON_NORMALIZED);
        }

        return true;
    }

    @Override
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        return handleKeyMultiple(event) || super.onKeyMultiple(keyCode, repeatCount, event);
    }

    public boolean handleKeyMultiple(KeyEvent event) {
        // We can receive keys from a software keyboard that don't correspond to any existing
        // KEYCODE value. Android will give those to us as an ACTION_MULTIPLE KeyEvent.
        //
        // Despite the fact that the Android docs say this is unused since API level 29, these
        // events are still sent as of Android 13 for the above case.
        //
        // For other cases of ACTION_MULTIPLE, we will not report those as handled so hopefully
        // they will be passed to us again as regular singular key events.
        if (event.getKeyCode() != KeyEvent.KEYCODE_UNKNOWN || event.getCharacters() == null || editingLayout) {
            return false;
        }

        conn.sendUtf8Text(event.getCharacters());
        return true;
    }

    public void sendKeys(short[] keys) {
        final byte[] modifier = {(byte) 0};

        for (short key : keys) {
            conn.sendKeyboardInput(key, KeyboardPacket.KEY_DOWN, modifier[0], (byte) 0);

            // Apply the modifier of the pressed key, e.g. CTRL first issues a CTRL event (without
            // modifier) and then sends the following keys with the CTRL modifier applied
            modifier[0] |= getModifier(key);
        }

        new Handler().postDelayed((() -> {
            for (int pos = keys.length - 1; pos >= 0; pos--) {
                short key = keys[pos];

                // Remove the keys modifier before releasing the key
                modifier[0] &= (byte) ~getModifier(key);

                conn.sendKeyboardInput(key, KeyboardPacket.KEY_UP, modifier[0], (byte) 0);
            }
        }), GameMenu.KEY_UP_DELAY);
    }

    public boolean handleFocusChange(boolean hasFocus) {
        if (connected && prefConfig.smartClipboardSync) {
            if (hasFocus) {
                return sendClipboard(false);
            } else {
                return getClipboard(0);
            }
        }

        return false;
    }

    // Method to get clipboard content
    private String getClipboardContent(boolean force) {
        // Check if there is any clipboard data
        if (clipboardManager.hasPrimaryClip()) {
            ClipDescription clipDescription = clipboardManager.getPrimaryClipDescription();
            if (!force && clipDescription != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    PersistableBundle extras = clipDescription.getExtras();
                    if (extras != null && extras.getBoolean(CLIPBOARD_IDENTIFIER)) {
                        // We're getting the clipboard data we just set/read a while ago
                        return null;
                    }
                } else {
                    CharSequence clipLabel = clipDescription.getLabel();
                    if (clipLabel != null && clipLabel.equals(CLIPBOARD_IDENTIFIER)) {
                        // We're getting the clipboard data we set a while ago
                        return null;
                    }
                }
            }

            ClipData clipData = clipboardManager.getPrimaryClip();

            if (clipData != null && clipData.getItemCount() > 0) {
                // Get the first item from the clipboard data
                ClipData.Item item = clipData.getItemAt(0);

                // Mark the clip as visited
                if (clipDescription != null) {
                    ClipData clonedClip = cloneClipData(clipDescription, item);
                    clipboardManager.setPrimaryClip(clonedClip);
                }

                // Get the text data from the clipboard item
                CharSequence clipText = item.getText();
                if (clipText == null) {
                    return  null;
                }
                return clipText.toString();
            }
        }

        return null;
    }

    private static @NonNull ClipData cloneClipData(ClipDescription clipDescription, ClipData.Item item) {
        ClipDescription clonedDescription = new ClipDescription(clipDescription);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PersistableBundle extras = clipDescription.getExtras();
            if (extras == null) {
                extras = new PersistableBundle();
            }
            extras.putBoolean(CLIPBOARD_IDENTIFIER, true);
            clonedDescription.setExtras(extras);
        }

        return new ClipData(clonedDescription, item);
    }

    public boolean sendClipboard(boolean force) {
        if (httpConn == null) {
            LimeLog.warning("httpConn not ready, cannot send clipboard!");
            return false;
        }

        String clipboardText = getClipboardContent(force);
        if (clipboardText != null) {
            new Thread() {
                public void run() {
                    try {
                        if (!httpConn.sendClipboard(clipboardText)) {
                            if (prefConfig.smartClipboardSyncToast) {
                                Notice.failed(Game.this, R.string.clipboard_sync_unsupported);
                            }
                        } else {
                            if (prefConfig.smartClipboardSyncToast) {
                                Notice.done(Game.this, R.string.send_clipboard_success);
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        if (prefConfig.smartClipboardSyncToast) {
                            Notice.failed(Game.this, R.string.send_clipboard_failed, e.getMessage());
                        }
                    }
                }
            }.start();

            return true;
        }

        return false;
    }

    public boolean getClipboard(int delay) {
        if (httpConn == null) {
            LimeLog.warning("httpConn not ready, cannot get clipboard!");
            return false;
        }

        if (delay == 0 && gameMenuCallbacks != null && gameMenuCallbacks.isMenuOpen()) {
            return false;
        }

        new Thread() {
            public void run() {
                if (clipboardSyncRunning) {
                    return;
                }

                clipboardSyncRunning = true;
                try {
                    if (delay > 0) {
                        sleep(delay);
                    }
                    String clipboardContent = httpConn.getClipboard();
                    ClipData clipData = ClipData.newPlainText(CLIPBOARD_IDENTIFIER, clipboardContent);

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        ClipDescription clipDescription = clipData.getDescription();
                        PersistableBundle newExtras = new PersistableBundle();
                        newExtras.putBoolean(CLIPBOARD_IDENTIFIER, true);
                        if (prefConfig.hideClipboardContent) {
                            // We don't know if the message is sensitive or not, to be safe mark them all as sensitive.
                            newExtras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                        }
                        clipDescription.setExtras(newExtras);
                    }

                    clipboardManager.setPrimaryClip(clipData);
                    if (prefConfig.smartClipboardSyncToast) {
                        Notice.done(Game.this, R.string.get_clipboard_success);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    if (prefConfig.smartClipboardSyncToast) {
                        Notice.failed(Game.this, R.string.get_clipboard_failed, e.getMessage());
                    }
                }
                clipboardSyncRunning = false;
            }
        }.start();

        return true;
    }

    private TouchContext getTouchContext(int actionIndex, TouchContext[] inputContextMap)
    {
        if (actionIndex < inputContextMap.length) {
            return inputContextMap[actionIndex];
        }
        else {
            return null;
        }
    }

    @Override
    public void toggleKeyboard() {
        if (isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleKeyboard();
        } else {
            LimeLog.info("Toggling keyboard overlay");
            // One keyboard at a time
            if (!Boolean.TRUE.equals(AndroidKeyboard.isUp(this))) {
                closeFullKeyboard();
            }
            InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            inputManager.toggleSoftInput(0, 0);
        }
    }

    private byte getLiTouchTypeFromEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                return MoonBridge.LI_TOUCH_EVENT_DOWN;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if ((event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    return MoonBridge.LI_TOUCH_EVENT_CANCEL;
                }
                else {
                    return MoonBridge.LI_TOUCH_EVENT_UP;
                }

            case MotionEvent.ACTION_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_MOVE;

            case MotionEvent.ACTION_CANCEL:
                // ACTION_CANCEL applies to *all* pointers in the gesture, so it maps to CANCEL_ALL
                // rather than CANCEL. For a single pointer cancellation, that's indicated via
                // FLAG_CANCELED on a ACTION_POINTER_UP.
                // https://developer.android.com/develop/ui/views/touch-and-input/gestures/multi
                return MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL;

            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                return MoonBridge.LI_TOUCH_EVENT_HOVER;

            case MotionEvent.ACTION_HOVER_EXIT:
                return MoonBridge.LI_TOUCH_EVENT_HOVER_LEAVE;

            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                return MoonBridge.LI_TOUCH_EVENT_BUTTON_ONLY;

            default:
                return -1;
        }
    }

    //灵敏度保存到集合 适配多个手指
    private Map<String,SensitivityBean> sensitivityMap=new HashMap<>();

    //修改移动的触控灵敏度（通过修改移动的距离实现） 默认使用右半边屏幕的时候开启
    private float[] getStreamViewRelativeSensitivityXY(MotionEvent event,float normalizedX,float normalizedY,int pointerIndex){
        float[] normalized=new float[2];
        normalized[0]=normalizedX;
        normalized[1]=normalizedY;

        //如果不是全局模式 并且 坐标 不在右边 则返回
        if(!prefConfig.touchSensitivityGlobal&&normalizedX<getResources().getDisplayMetrics().widthPixels/2){
            return normalized;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            SensitivityBean bean=sensitivityMap.get(String.valueOf(event.getPointerId(pointerIndex)));
            if(bean==null){
                bean=new SensitivityBean();
            }
            if(bean.getLastAbsoluteX() !=-1){
                float dx=normalizedX- bean.getLastAbsoluteX();
                float dy=normalizedY- bean.getLastAbsoluteY();
                dx*=0.01f*prefConfig.touchSensitivityX;//灵敏度
                dy*=0.01f*prefConfig.touchSensitivityY;
                normalizedX= bean.getLastRelativelyX() +dx;
                normalizedY= bean.getLastRelativelyY() +dy;
            }
            if(prefConfig.touchSensitivityRotationAuto){
                if(normalizedX>= streamContainer.getWidth()){
                    normalizedX= streamContainer.getWidth()/2.0f;
                }
                if(normalizedY>= streamContainer.getHeight()){
                    normalizedY= streamContainer.getHeight()/2.0f;
                }
            }
            bean.setLastAbsoluteX(event.getX(pointerIndex));
            bean.setLastAbsoluteY(event.getY(pointerIndex));
            bean.setLastRelativelyX(normalizedX);
            bean.setLastRelativelyY(normalizedY);
            sensitivityMap.put(String.valueOf(event.getPointerId(pointerIndex)),bean);
        }
        //抬起的时候，恢复初始化状态
        if (event.getActionMasked() == MotionEvent.ACTION_UP||event.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
            sensitivityMap.remove(String.valueOf(event.getPointerId(pointerIndex)));
        }
        normalized[0]=normalizedX;
        normalized[1]=normalizedY;
        return normalized;
    }


    private float[] getStreamViewRelativeNormalizedXY(View view, MotionEvent event, int pointerIndex) {
        float normalizedX = event.getX(pointerIndex);
        float normalizedY = event.getY(pointerIndex);
        //开启自定义修改触控灵敏度 并且 数值不为100
        if(prefConfig.enableTouchSensitivity&&(prefConfig.touchSensitivityX !=100||prefConfig.touchSensitivityY!=100)){
            float[] normalized=getStreamViewRelativeSensitivityXY(event,normalizedX,normalizedY,pointerIndex);
            normalizedX=normalized[0];
            normalizedY=normalized[1];
        }
        // For the containing background view, we must subtract the origin
        // of the StreamView to get video-relative coordinates.
        if (view != streamContainer) {
            float[] normalized = getNormalizedCoordinates(streamContainer, normalizedX, normalizedY);
            normalizedX = normalized[0];
            normalizedY = normalized[1];
        }

        normalizedX = Math.max(normalizedX, 0.0f);
        normalizedY = Math.max(normalizedY, 0.0f);

        normalizedX = Math.min(normalizedX, streamContainer.getWidth());
        normalizedY = Math.min(normalizedY, streamContainer.getHeight());

        normalizedX /= streamContainer.getWidth();
        normalizedY /= streamContainer.getHeight();

        return new float[] { normalizedX, normalizedY };
    }

    private float[] getNormalizedCoordinates(View streamView, float rawX, float rawY) {
        float scaleX = streamView.getScaleX();
        float scaleY = streamView.getScaleY();

        float normalizedX = (rawX - streamView.getX()) / scaleX;
        float normalizedY = (rawY - streamView.getY()) / scaleY;

        return new float[] { normalizedX, normalizedY };
    }

    private static float normalizeValueInRange(float value, InputDevice.MotionRange range) {
        return (value - range.getMin()) / range.getRange();
    }

    private static float getPressureOrDistance(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                // Hover events report distance
                if (dev != null) {
                    InputDevice.MotionRange distanceRange = dev.getMotionRange(MotionEvent.AXIS_DISTANCE, event.getSource());
                    if (distanceRange != null) {
                        return normalizeValueInRange(event.getAxisValue(MotionEvent.AXIS_DISTANCE, pointerIndex), distanceRange);
                    }
                }
                return 0.0f;

            default:
                // Other events report pressure
                return event.getPressure(pointerIndex);
        }
    }

    private static short getRotationDegrees(MotionEvent event, int pointerIndex) {
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) != null) {
                short rotationDegrees = (short) Math.toDegrees(event.getOrientation(pointerIndex));
                if (rotationDegrees < 0) {
                    rotationDegrees += 360;
                }
                return rotationDegrees;
            }
        }
        return MoonBridge.LI_ROT_UNKNOWN;
    }

    private static float[] polarToCartesian(float r, float theta) {
        return new float[] { (float)(r * Math.cos(theta)), (float)(r * Math.sin(theta)) };
    }

    private static float cartesianToR(float[] point) {
        return (float)Math.sqrt(Math.pow(point[0], 2) + Math.pow(point[1], 2));
    }

    private float[] getStreamViewNormalizedContactArea(MotionEvent event, int pointerIndex) {
        float orientation;

        // If the orientation is unknown, we'll just assume it's at a 45 degree angle and scale it by
        // X and Y scaling factors evenly.
        if (event.getDevice() == null || event.getDevice().getMotionRange(MotionEvent.AXIS_ORIENTATION, event.getSource()) == null) {
            orientation = (float)(Math.PI / 4);
        }
        else {
            orientation = event.getOrientation(pointerIndex);
        }

        float contactAreaMajor, contactAreaMinor;
        switch (event.getActionMasked()) {
            // Hover events report the tool size
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_HOVER_EXIT:
                contactAreaMajor = event.getToolMajor(pointerIndex);
                contactAreaMinor = event.getToolMinor(pointerIndex);
                break;

            // Other events report contact area
            default:
                contactAreaMajor = event.getTouchMajor(pointerIndex);
                contactAreaMinor = event.getTouchMinor(pointerIndex);
                break;
        }

        // The contact area major axis is parallel to the orientation, so we simply convert
        // polar to cartesian coordinates using the orientation as theta.
        float[] contactAreaMajorCartesian = polarToCartesian(contactAreaMajor, orientation);

        // The contact area minor axis is perpendicular to the contact area major axis (and thus
        // the orientation), so rotate the orientation angle by 90 degrees.
        float[] contactAreaMinorCartesian = polarToCartesian(contactAreaMinor, (float)(orientation + (Math.PI / 2)));

        // Normalize the contact area to the stream view size
        contactAreaMajorCartesian[0] = Math.min(Math.abs(contactAreaMajorCartesian[0]), streamContainer.getWidth()) / streamContainer.getWidth();
        contactAreaMinorCartesian[0] = Math.min(Math.abs(contactAreaMinorCartesian[0]), streamContainer.getWidth()) / streamContainer.getWidth();
        contactAreaMajorCartesian[1] = Math.min(Math.abs(contactAreaMajorCartesian[1]), streamContainer.getHeight()) / streamContainer.getHeight();
        contactAreaMinorCartesian[1] = Math.min(Math.abs(contactAreaMinorCartesian[1]), streamContainer.getHeight()) / streamContainer.getHeight();

        // Convert the normalized values back into polar coordinates
        return new float[] { cartesianToR(contactAreaMajorCartesian), cartesianToR(contactAreaMinorCartesian) };
    }

    private boolean sendPenEventForPointer(View view, MotionEvent event, byte eventType, byte toolType, int pointerIndex) {
        byte penButtons = 0;
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_PRIMARY;
        }
        if ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0) {
            penButtons |= MoonBridge.LI_PEN_BUTTON_SECONDARY;
        }

        byte tiltDegrees = MoonBridge.LI_TILT_UNKNOWN;
        InputDevice dev = event.getDevice();
        if (dev != null) {
            if (dev.getMotionRange(MotionEvent.AXIS_TILT, event.getSource()) != null) {
                tiltDegrees = (byte)Math.toDegrees(event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex));
            }
        }

        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendPenEvent(eventType, toolType, penButtons,
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex), tiltDegrees) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private static byte convertToolTypeToStylusToolType(MotionEvent event, int pointerIndex) {
        switch (event.getToolType(pointerIndex)) {
            case MotionEvent.TOOL_TYPE_ERASER:
                return MoonBridge.LI_TOOL_TYPE_ERASER;
            case MotionEvent.TOOL_TYPE_STYLUS:
                return MoonBridge.LI_TOOL_TYPE_PEN;
            default:
                return MoonBridge.LI_TOOL_TYPE_UNKNOWN;
        }
    }

    private boolean trySendPenEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            boolean handledStylusEvent = false;
            for (int i = 0; i < event.getPointerCount(); i++) {
                byte toolType = convertToolTypeToStylusToolType(event, i);
                if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                    // Not a stylus pointer, so skip it
                    continue;
                }
                else {
                    // This pointer is a stylus, so we'll report that we handled this event
                    handledStylusEvent = true;
                }

                if (!sendPenEventForPointer(view, event, eventType, toolType, i)) {
                    // Pen events aren't supported by the host
                    return false;
                }
            }
            return handledStylusEvent;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendPenEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, MoonBridge.LI_TOOL_TYPE_UNKNOWN, (byte)0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN, MoonBridge.LI_TILT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            byte toolType = convertToolTypeToStylusToolType(event, event.getActionIndex());
            if (toolType == MoonBridge.LI_TOOL_TYPE_UNKNOWN) {
                // Not a stylus event
                return false;
            }
            return sendPenEventForPointer(view, event, eventType, toolType, event.getActionIndex());
        }
    }

    private boolean sendTouchEventForPointer(View view, MotionEvent event, byte eventType, int pointerIndex) {
        float[] normalizedCoords = getStreamViewRelativeNormalizedXY(view, event, pointerIndex);
        float[] normalizedContactArea = getStreamViewNormalizedContactArea(event, pointerIndex);
        return conn.sendTouchEvent(eventType, event.getPointerId(pointerIndex),
                normalizedCoords[0], normalizedCoords[1],
                getPressureOrDistance(event, pointerIndex),
                normalizedContactArea[0], normalizedContactArea[1],
                getRotationDegrees(event, pointerIndex)) != MoonBridge.LI_ERR_UNSUPPORTED;
    }

    private boolean trySendTouchEvent(View view, MotionEvent event) {
        byte eventType = getLiTouchTypeFromEvent(event);
        if (eventType < 0) {
            return false;
        }

        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            // Move events may impact all active pointers
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (!sendTouchEventForPointer(view, event, eventType, i)) {
                    return false;
                }
            }
            return true;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // Cancel impacts all active pointers
            return conn.sendTouchEvent(MoonBridge.LI_TOUCH_EVENT_CANCEL_ALL, 0,
                    0, 0, 0, 0, 0,
                    MoonBridge.LI_ROT_UNKNOWN) != MoonBridge.LI_ERR_UNSUPPORTED;
        }
        else {
            // Up, Down, and Hover events are specific to the action index
            return sendTouchEventForPointer(view, event, eventType, event.getActionIndex());
        }
    }

    // Returns true if the event was consumed
    // NB: View is only present if called from a view callback
    public boolean handleMotionEvent(View view, MotionEvent event) {
        // Pass through mouse/touch/joystick input if we're not grabbing
        if (!grabbedInput) {
            return false;
        }

        int deviceId = event.getDeviceId();
        if (prefConfig.ignoreSynthEvents && deviceId <= 0) {
            return false;
        }

        int eventSource = event.getSource();
        int deviceSources = event.getDevice() != null ? event.getDevice().getSources() : 0;
        if ((eventSource & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            if (controllerHandler.handleMotionEvent(event)) {
                return true;
            }
        }
        else if ((deviceSources & InputDevice.SOURCE_CLASS_JOYSTICK) != 0 && controllerHandler.tryHandleTouchpadEvent(event)) {
            return true;
        }
        else if ((eventSource & InputDevice.SOURCE_CLASS_POINTER) != 0 ||
                (eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 ||
                eventSource == InputDevice.SOURCE_MOUSE_RELATIVE)
        {
            boolean hasActionButton = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || (event.getActionButton() != 0);
            // This case is for mice and non-finger touch devices
            if (
                    eventSource == InputDevice.SOURCE_MOUSE ||
                            ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 && hasActionButton) || // SOURCE_TOUCHPAD
                            (eventSource == InputDevice.SOURCE_MOUSE_RELATIVE ||
                                    (event.getPointerCount() >= 1 &&
                                            (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ||
                                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
                                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER)) ||
                                    eventSource == 12290) // 12290 = Samsung DeX mode desktop mouse
            ) {
                int buttonState = event.getButtonState();
                int changedButtons = buttonState ^ lastButtonState;

                // Two finger click
                if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0 &&
                        event.getPointerCount() == 2 &&
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && event.getActionButton() == MotionEvent.BUTTON_PRIMARY)) {
                    if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) {
                        buttonState |= MotionEvent.BUTTON_SECONDARY;
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_BUTTON_RELEASE) {
                        buttonState &= ~MotionEvent.BUTTON_SECONDARY;
                    }
                    // We may not pressing the primary button down from a previous event,
                    // so be sure to clear that bit out the button state.
                    buttonState &= ~MotionEvent.BUTTON_PRIMARY;
                    buttonState |= (lastButtonState & MotionEvent.BUTTON_PRIMARY);

                    changedButtons = buttonState ^ lastButtonState;
                }

                // Ignore mouse input if we're not capturing from our input source
                if (!inputCaptureProvider.isCapturingActive()) {
                    // We return true here because otherwise the events may end up causing
                    // Android to synthesize d-pad events.
                    return true;
                }

                // Always update the position before sending any button events. If we're
                // dealing with a stylus without hover support, our position might be
                // significantly different than before.
                if (inputCaptureProvider.eventHasRelativeMouseAxes(event)) {
                    // Send the deltas straight from the motion event
                    short deltaX = (short)inputCaptureProvider.getRelativeAxisX(event);
                    short deltaY = (short)inputCaptureProvider.getRelativeAxisY(event);

                    if (deltaX != 0 || deltaY != 0) {
                        if (prefConfig.absoluteMouseMode) {
                            // NB: view may be null, but we can unconditionally use streamView because we don't need to adjust
                            // relative axis deltas for the position of the streamView within the parent's coordinate system.
                            int w = streamContainer.getWidth();
                            int h = streamContainer.getHeight();
                            conn.sendMouseMoveAsMousePosition(deltaX, deltaY, (short) w, (short) h);
                            if (panZoomHandler != null && w > 0 && h > 0) {
                                panZoomHandler.updatePhysicalMouseDelta(deltaX, deltaY, w, h);
                            }
                        }
                        else {
                            conn.sendMouseMove(deltaX, deltaY);
                            if (panZoomHandler != null) {
                                int refW = displayWidth > 0 ? displayWidth : REFERENCE_HORIZ_RES;
                                int refH = displayHeight > 0 ? displayHeight : REFERENCE_VERT_RES;
                                panZoomHandler.updatePhysicalMouseDelta(deltaX, deltaY, refW, refH);
                            }
                        }
                    }
                }
                else if ((eventSource & InputDevice.SOURCE_CLASS_POSITION) != 0) {
                    // If this input device is not associated with the view itself (like a trackpad),
                    // we'll convert the device-specific coordinates to use to send the cursor position.
                    // This really isn't ideal but it's probably better than nothing.
                    //
                    // Trackpad on newer versions of Android (Oreo and later) should be caught by the
                    // relative axes case above. If we get here, we're on an older version that doesn't
                    // support pointer capture.
                    InputDevice device = event.getDevice();
                    if (device != null) {
                        InputDevice.MotionRange xRange = device.getMotionRange(MotionEvent.AXIS_X, eventSource);
                        InputDevice.MotionRange yRange = device.getMotionRange(MotionEvent.AXIS_Y, eventSource);

                        // All touchpads coordinate planes should start at (0, 0)
                        if (xRange != null && yRange != null && xRange.getMin() == 0 && yRange.getMin() == 0) {
                            int xMax = (int)xRange.getMax();
                            int yMax = (int)yRange.getMax();

                            // Touchpads must be smaller than (65535, 65535)
                            if (xMax <= Short.MAX_VALUE && yMax <= Short.MAX_VALUE) {
                                conn.sendMousePosition((short)event.getX(), (short)event.getY(),
                                        (short)xMax, (short)yMax);
                                if (panZoomHandler != null && xMax > 0 && yMax > 0) {
                                    panZoomHandler.updatePhysicalMousePosition(event.getX() / (float) xMax, event.getY() / (float) yMax);
                                }
                            }
                        }
                    }
                }
                else if (view != null && trySendPenEvent(view, event)) {
                    // If our host supports pen events, send it directly
                    return true;
                }
                else if (view != null) {
                    if (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
                        // Handle trackpad two finger swipes when pointer is not captured by synthesizing a trackpad movement
                        // Android emulates trackpad  two finger swipes as one finger swipe on the screen
                        int eventAction = event.getActionMasked();
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && event.getClassification() == MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE) {
                            if (!pointerSwiping) {
                                pointerSwiping = true;
                                handleTouchInput(event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_POINTER_DOWN, 1, 2);
                            }
                            return handleTouchInput(event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_MOVE, 1, 2);
                        } else if (pointerSwiping && eventAction == MotionEvent.ACTION_UP) {
                            pointerSwiping = false;
                            synthClickPending = false;
                            handleTouchInput(event, trackpadContextMap, false, prefConfig.trackpadSwapAxis, MotionEvent.ACTION_POINTER_UP, 1, 2);
                            return true;
                        }

                        // Press & Hold / Double-Tap & Hold for Selection or Drag & Drop
                        double positionDelta = Math.sqrt(
                                Math.pow(event.getX() - lastTouchDownX, 2) +
                                        Math.pow(event.getY() - lastTouchDownY, 2)
                        );

                        if (synthClickPending &&
                                event.getEventTime() - synthTouchDownTime >= prefConfig.trackpadDragDropThreshold) {
                            if (positionDelta > 50) {
                                pendingDrag = false;
                            } else if (pendingDrag) {
                                pendingDrag = false;
                                isDragging = true;
                                if (prefConfig.trackpadDragDropVibration) {
                                    Vibrator vibrator = ((Vibrator) getSystemService(Context.VIBRATOR_SERVICE));
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        vibrator.vibrate(VibrationEffect.createOneShot(20, 127));
                                    } else {
                                        vibrator.vibrate(20);
                                    }
                                }
                                conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                return true;
                            }
                        }

                        switch (eventAction) {
                            case MotionEvent.ACTION_HOVER_MOVE:
                            case MotionEvent.ACTION_MOVE:
                                updateMousePosition(view, event);
                                return true;
                            case MotionEvent.ACTION_HOVER_EXIT:
                            case MotionEvent.ACTION_DOWN:
                                pendingDrag = true;
                                synthClickPending = true;
                                lastTouchDownX = event.getX();
                                lastTouchDownY = event.getY();
                                synthTouchDownTime = event.getEventTime();
                                return true;
                            case MotionEvent.ACTION_HOVER_ENTER:
                            case MotionEvent.ACTION_UP:
                                if (synthClickPending) {
                                    long timeDiff = event.getEventTime() - synthTouchDownTime;

                                    if (eventSource == 12290) {
                                        // Special handle for DeX
                                        // DeX reports button secondary when tapping with two fingers
                                        // So there's no need to distinguish left/right click by time difference
                                        if (timeDiff < 120) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                        }
                                    } else {
                                        if (timeDiff < 20) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                        } else if (timeDiff < 120) {
                                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                                        }
                                    }
                                    if (isDragging) {
                                        isDragging = false;
                                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                                    }
                                    pendingDrag = false;
                                    synthClickPending = false;
                                }
                                return true;
                            case MotionEvent.ACTION_BUTTON_PRESS:
                            case MotionEvent.ACTION_BUTTON_RELEASE:
                                synthClickPending = false;
                            default:
                                break;
                        }
                    } else {
                        updateMousePosition(view, event);
                    }
                }

                if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                    // Send the vertical scroll packet
                    conn.sendMouseHighResScroll((short)(event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120));
                    conn.sendMouseHighResHScroll((short)(event.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120));
                }

                if ((changedButtons & MotionEvent.BUTTON_PRIMARY) != 0) {
                    if ((buttonState & MotionEvent.BUTTON_PRIMARY) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                    }
                }

                // Mouse secondary or stylus primary is right click (stylus down is left click)
                if ((changedButtons & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_STYLUS_PRIMARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                    }
                }

                // Mouse tertiary or stylus secondary is middle click
                if ((changedButtons & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                    if ((buttonState & (MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_STYLUS_SECONDARY)) != 0) {
                        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                    else {
                        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_MIDDLE);
                    }
                }

                if (prefConfig.mouseNavButtons) {
                    if ((changedButtons & MotionEvent.BUTTON_BACK) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_BACK) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X1);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X1);
                        }
                    }

                    if ((changedButtons & MotionEvent.BUTTON_FORWARD) != 0) {
                        if ((buttonState & MotionEvent.BUTTON_FORWARD) != 0) {
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_X2);
                        }
                        else {
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_X2);
                        }
                    }
                }

                // Handle stylus presses
                if (event.getPointerCount() == 1 && event.getActionIndex() == 0) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchDownTime = event.getEventTime();
                            lastAbsTouchDownX = event.getX(0);
                            lastAbsTouchDownY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                    else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Stylus is left click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
                        } else if (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
                            lastAbsTouchUpTime = event.getEventTime();
                            lastAbsTouchUpX = event.getX(0);
                            lastAbsTouchUpY = event.getY(0);

                            // Eraser is right click
                            conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_RIGHT);
                        }
                    }
                }

                lastButtonState = buttonState;
            }
            // This case is for fingers
            else {
                if (eventSource == InputDevice.SOURCE_TOUCHPAD) {
                    return handleTouchInput(event, trackpadContextMap, false);
                } else {
                    if (isPanZoomMode) {
                        if (!isCursorFollowZoomMode()) {
                            // Multi-touch / disabled mode: existing pinch-zoom + drag-pan
                            panZoomHandler.handleTouchEvent(event);
                            return true;
                        }
                        // Trackpad / absolute touch mode: pinch adjusts zoom while single-finger
                        // cursor movement and clicks pass through to the active touch context.
                        int actionMasked = event.getActionMasked();
                        if (actionMasked == MotionEvent.ACTION_DOWN) {
                            zoomPinchActive = false;
                        }
                        if (panZoomHandler.handleScaleEvent(event)) {
                            if (!zoomPinchActive) {
                                zoomPinchActive = true;
                                cancelActiveTouchContexts();
                            }
                            return true;
                        }
                        if (zoomPinchActive) {
                            if (actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_CANCEL) {
                                zoomPinchActive = false;
                            }
                            return true;
                        }
                    }

                    // If touch is disabled or not initialized, we'll try panning the streamView
                    if (touchContextMap[0] == null) {
                        return true;
                    }

                    if (prefConfig.enableMultiTouchGestures || !prefConfig.enableMultiTouchScreen) {
                        int pointerCount = event.getPointerCount();
                        if (pointerCount > 2) {
                            int eventAction = event.getActionMasked();
                            if (
                                    (
                                            eventAction == MotionEvent.ACTION_POINTER_DOWN
                                                    || eventAction == MotionEvent.ACTION_POINTER_UP
                                                    || eventAction == MotionEvent.ACTION_UP
                                    )
                                            && handleMultiTouchGesture(event, eventAction, pointerCount, view)
                            ) {
                                return true;
                            }
                        }
                    }

                    if (prefConfig.enableMultiTouchScreen && !prefConfig.touchscreenTrackpad && trySendTouchEvent(view, event)) {
                        // If this host supports touch events and absolute touch is enabled,
                        // send it directly as a touch event.
                        return true;
                    }

                    return handleTouchInput(event, touchContextMap, true);
                }
            }

            // Handled a known source
            return true;
        }

        // Unknown class
        return false;
    }

    private boolean handleTouchInput(MotionEvent event, TouchContext[] inputContextMap, boolean isTouchScreen) {
        // Actual invert logic is handled within the touch context
        return handleTouchInput(event, inputContextMap, isTouchScreen, false, event.getActionMasked(), event.getActionIndex(), event.getPointerCount());
    }

    private boolean handleTouchInput(MotionEvent event, TouchContext[] inputContextMap, boolean isTouchScreen, boolean invertAxis, int eventAction, int actionIndex, int pointerCount) {
        TouchContext context = getTouchContext(actionIndex, inputContextMap);
        if (context == null) {
            return false;
        }

        int actualActionIndex = event.getActionIndex();
        int actualPointerCount = event.getPointerCount();

        boolean shouldDuplicateMovement = actualPointerCount < pointerCount;

        if (eventAction == MotionEvent.ACTION_MOVE) {
            // ACTION_MOVE is special because it always has actionIndex == 0
            // We'll call the move handlers for all indexes manually

            // First process the historical events
            for (int i = 0; i < event.getHistorySize(); i++) {
                for (TouchContext aTouchContextMap : inputContextMap) {
                    if (aTouchContextMap.getActionIndex() < pointerCount)
                    {
                        int aActionIndex = shouldDuplicateMovement ? 0 : aTouchContextMap.getActionIndex();
                        int historicalX = (int)event.getHistoricalX(aActionIndex, i);
                        int historicalY = (int)event.getHistoricalY(aActionIndex, i);
                        if (isTouchScreen) {
                            float[] normalizedCoords = getNormalizedCoordinates(streamContainer, historicalX, historicalY);
                            if (isAbsoluteTouchMode() && aTouchContextMap.getActionIndex() == 0) {
                                normalizedCoords = mapAbsoluteTouchToStream(normalizedCoords[0], normalizedCoords[1], false);
                            }
                            historicalX = (int)normalizedCoords[0];
                            historicalY = (int)normalizedCoords[1];
                        }

                        // Invert axis again since synthetic events are not inverted
                        // Invert twice could correct the direction
                        // Blame Android for this problem
                        // some devices report inverted axis when trackpad pointer is captured
                        // but not when they're simulated as swipes on the screen
                        if (invertAxis) {
                            aTouchContextMap.touchMoveEvent(
                                    historicalY,
                                    historicalX,
                                    event.getHistoricalEventTime(i)
                            );
                        } else {
                            aTouchContextMap.touchMoveEvent(
                                    historicalX,
                                    historicalY,
                                    event.getHistoricalEventTime(i)
                            );
                        }
                    }
                }
            }

            // Now process the current values
            for (TouchContext aTouchContextMap : inputContextMap) {
                if (aTouchContextMap.getActionIndex() < pointerCount)
                {
                    int aActionIndex = shouldDuplicateMovement ? 0 : aTouchContextMap.getActionIndex();
                    int currentX = (int)event.getX(aActionIndex);
                    int currentY = (int)event.getY(aActionIndex);
                    if (isTouchScreen) {
                        float[] normalizedCoords = getNormalizedCoordinates(streamContainer, currentX, currentY);
                        if (isAbsoluteTouchMode() && aTouchContextMap.getActionIndex() == 0) {
                            normalizedCoords = mapAbsoluteTouchToStream(normalizedCoords[0], normalizedCoords[1], false);
                        }
                        currentX = (int)normalizedCoords[0];
                        currentY = (int)normalizedCoords[1];
                    }

                    // Invert axis again since synthetic events are not inverted
                    if (invertAxis) {
                        aTouchContextMap.touchMoveEvent(
                                currentY,
                                currentX,
                                event.getEventTime()
                        );
                    } else {
                        aTouchContextMap.touchMoveEvent(
                                currentX,
                                currentY,
                                event.getEventTime());
                    }
                }
            }

            return true;
        }

        int eventX = (int)event.getX(actualActionIndex);
        int eventY = (int)event.getY(actualActionIndex);

        // Handle view scaling
        if (isTouchScreen) {
            float[] normalizedCoords = getNormalizedCoordinates(streamContainer, eventX, eventY);
            if (isAbsoluteTouchMode() && actualActionIndex == 0) {
                boolean isDown = eventAction == MotionEvent.ACTION_DOWN;
                normalizedCoords = mapAbsoluteTouchToStream(normalizedCoords[0], normalizedCoords[1], isDown);
            }
            eventX = (int)normalizedCoords[0];
            eventY = (int)normalizedCoords[1];
        }

        switch (eventAction)
        {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (isAbsoluteTouchMode()) {
                    absTouchAnchorActive = false;
                }
                // fall through
            case MotionEvent.ACTION_DOWN:
                for (TouchContext touchContext : inputContextMap) {
                    touchContext.setPointerCount(pointerCount);
                }
                context.touchDownEvent(eventX, eventY, event.getEventTime(), true);
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                if (isAbsoluteTouchMode() && (pointerCount <= 1 || actualActionIndex == 0)) {
                    absTouchAnchorActive = false;
                }
                if (prefConfig.touchscreenTrackpad) {
                    if (pointerCount == 1 &&
                            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0)) {
                        // All fingers up
                        long currentEventTime = event.getEventTime();
                        if (currentEventTime - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                            // This is a 3 finger tap to bring up the keyboard
                            toggleKeyboard();
                            return true;
                        } else if (currentEventTime - fourFingerDownTime < FOUR_FINGER_TAP_THRESHOLD) {
                            toggleFullKeyboard();
                            return true;
                        } else if (currentEventTime - fiveFingerDownTime < FIVE_FINGER_TAP_THRESHOLD) {
                            if(prefConfig.enableBackMenu) {
                                showGameMenu(null);
                            }
                            return true;
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                    context.cancelTouch();
                }
                else {
                    context.touchUpEvent(eventX, eventY, event.getEventTime());
                }

                for (TouchContext touchContext : inputContextMap) {
                    touchContext.setPointerCount(pointerCount - 1);
                }
                if (actionIndex == 0 && pointerCount > 1 && !context.isCancelled()) {
                    // The original secondary touch now becomes primary
                    int pointer1X = (int)event.getX(1);
                    int pointer1Y = (int)event.getY(1);
                    if (isTouchScreen) {
                        float[] normalizedCoords = getNormalizedCoordinates(streamContainer, pointer1X, pointer1Y);
                        pointer1X = (int)normalizedCoords[0];
                        pointer1Y = (int)normalizedCoords[1];
                    }
                    context.touchDownEvent(
                            pointer1X,
                            pointer1Y,
                            event.getEventTime(), false);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                absTouchAnchorActive = false;
                for (TouchContext aTouchContext : inputContextMap) {
                    aTouchContext.cancelTouch();
                    aTouchContext.setPointerCount(0);
                }
                break;
            default:
                return false;
        }

        return true;
    }

    private boolean handleMultiTouchGesture(MotionEvent event, int eventAction, int pointerCount, View view) {

        if (eventAction == MotionEvent.ACTION_POINTER_DOWN) {
            if (pointerCount == 3) {
                threeFingerDownTime = event.getEventTime();
            } else if (pointerCount == 4) {
                threeFingerDownTime = 0;
                fourFingerDownTime = event.getEventTime();
            } else if (pointerCount == 5) {
                threeFingerDownTime = 0;
                fourFingerDownTime = 0;
                fiveFingerDownTime = event.getEventTime();
            }
        }

        switch (eventAction) {
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                long currentEventTime = event.getEventTime();
                if (pointerCount >= 5 && fiveFingerDownTime > 0 && currentEventTime - fiveFingerDownTime < FIVE_FINGER_TAP_THRESHOLD) {
                    if(prefConfig.enableBackMenu) {
                        showGameMenu(null);
                    }
                    fiveFingerDownTime = 0;
                    break;
                } else if (pointerCount == 4 && fourFingerDownTime > 0 && currentEventTime - fourFingerDownTime < FOUR_FINGER_TAP_THRESHOLD) {
                    toggleFullKeyboard();
                    fourFingerDownTime = 0;
                    break;
                } else if (pointerCount == 3 && threeFingerDownTime > 0 && currentEventTime - threeFingerDownTime < THREE_FINGER_TAP_THRESHOLD) {
                    toggleKeyboard();
                    threeFingerDownTime = 0;
                    break;
                }
                threeFingerDownTime = 0;
                fourFingerDownTime = 0;
                fiveFingerDownTime = 0;

                cancelStaleTouchState(event, view);
                return false;
            default:
                return false;
        }

        cancelStaleTouchState(event, view);
        return true;
    }

    private void cancelStaleTouchState(MotionEvent event, View view) {
        MotionEvent cancelEvent = MotionEvent.obtain(event);
        cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
        view.dispatchTouchEvent(cancelEvent);
        cancelEvent.recycle();
        for (TouchContext aTouchContext : touchContextMap) {
            aTouchContext.cancelTouch();
            aTouchContext.setPointerCount(0);
        }
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return handleMotionEvent(null, event) || super.onGenericMotionEvent(event);

    }

    private void updateMousePosition(View touchedView, MotionEvent event) {
        // X and Y are already relative to the provided view object
        float eventX, eventY;
        // For our StreamView itself, we can use the coordinates unmodified.

        if (touchedView == streamContainer) {
            eventX = event.getX(0);
            eventY = event.getY(0);
        } else {
            // For the containing background view, we must subtract the origin
            // of the StreamView to get video-relative coordinates.
            eventX = event.getX(0) - streamContainer.getX();
            eventY = event.getY(0) - streamContainer.getY();
        }

        if (event.getPointerCount() == 1 && event.getActionIndex() == 0 &&
                (event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                        event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS))
        {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_EXIT:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (event.getEventTime() - lastAbsTouchUpTime <= STYLUS_UP_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchUpX, 2) + Math.pow(eventY - lastAbsTouchUpY, 2)) <= STYLUS_UP_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch up and hover or touch down to allow more precise double-clicking
                        return;
                    }
                    break;

                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (event.getEventTime() - lastAbsTouchDownTime <= STYLUS_DOWN_DEAD_ZONE_DELAY &&
                            Math.sqrt(Math.pow(eventX - lastAbsTouchDownX, 2) + Math.pow(eventY - lastAbsTouchDownY, 2)) <= STYLUS_DOWN_DEAD_ZONE_RADIUS) {
                        // Enforce a small deadzone between touch down and move or touch up to allow more precise double-clicking
                        return;
                    }
                    break;
            }
        }

        // We may get values slightly outside our view region on ACTION_HOVER_ENTER and ACTION_HOVER_EXIT.
        // Normalize these to the view size. We can't just drop them because we won't always get an event
        // right at the boundary of the view, so dropping them would result in our cursor never really
        // reaching the sides of the screen.
        int w = streamContainer.getWidth();
        int h = streamContainer.getHeight();
        eventX = Math.min(Math.max(eventX, 0), w);
        eventY = Math.min(Math.max(eventY, 0), h);

        conn.sendMousePosition((short)eventX, (short)eventY, (short) w, (short) h);
        if (panZoomHandler != null && w > 0 && h > 0) {
            int toolType = event.getPointerCount() > 0 ? event.getToolType(0) : MotionEvent.TOOL_TYPE_UNKNOWN;
            int src = event.getSource();
            boolean isPhysicalMouse = toolType == MotionEvent.TOOL_TYPE_MOUSE
                    || src == InputDevice.SOURCE_MOUSE
                    || src == 12290;
            if (isPhysicalMouse) {
                panZoomHandler.updatePhysicalMousePosition(eventX / (float) w, eventY / (float) h);
            }
        }
    }

    @Override
    public boolean onGenericMotion(View view, MotionEvent event) {
        return handleMotionEvent(view, event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            touchOnStream = true;
            // Tell the OS not to buffer input events for us
            //
            // NB: This is still needed even when we call the newer requestUnbufferedDispatch()!
            view.requestUnbufferedDispatch(event);
        }

        return handleMotionEvent(view, event);
    }

    @Override
    public void stageStarting(final String stage) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.setMessage(com.limelight.ui.StreamLoadingOverlay.stageLabel(Game.this, stage));
                    spinner.setStage(stage);
                }
            }
        });
    }

    @Override
    public void stageComplete(String stage) {
    }

    /** Walks the loading stages, then "connects" to a test picture. Nothing is sent. */
    /** Made-up numbers for the performance display, every second. */
    private void debugPerfNumbers() {
        if (isFinishing()) return;
        if (prefConfig.enablePerfOverlay) onPerfUpdate(com.limelight.utils.DebugStream.perfSample(prefConfig.fps, prefConfig.bitrate));
        timerHandler.postDelayed(this::debugPerfNumbers, 1000);
    }

    private void startDebugStream() {
        connecting = true;
        String[] stages = com.limelight.utils.DebugStream.STAGES;
        for (int i = 0; i < stages.length; i++) {
            final String stage = stages[i];
            // About as fast as a real connection on a LAN
            timerHandler.postDelayed(() -> stageStarting(stage), 550L * (i + 1));
        }
        timerHandler.postDelayed(() -> {
            if (isFinishing()) return;
            connected = true;
            connecting = false;
            com.limelight.utils.DebugStream.drawTestPicture(streamContainer.getSurface());
            dismissLoadingNow();
            hideSystemUi(1000);
            debugPerfNumbers();
            com.limelight.utils.DebugStream.sayNow(this);
        }, 550L * stages.length + 1400);
    }

    private void stopConnection() {
        if (debugStream) {
            connecting = connected = false;
            return;
        }
        if (connecting || connected) {
            connecting = connected = false;
            updatePipAutoEnter();

            controllerHandler.stop();

            // Update GameManager state to indicate we're no longer in game
            UiHelper.notifyStreamEnded(this);

            // Stop may take a few hundred ms to do some network I/O to tell
            // the server we're going away and clean up. Let it run in a separate
            // thread to keep things smooth for the UI. Inside moonlight-common,
            // we prevent another thread from starting a connection before and
            // during the process of stopping this one.
            new Thread() {
                public void run() {
                    conn.stop();
                    if (httpConn != null && sleepOnStop) {
                        try {
                            sleep(1000);
                        } catch (InterruptedException ignored) {
                        }
                        final String message = ServerHelper.requestSleepBlocking(Game.this, httpConn, true);
                        Notice.say(Game.this, message, message.equals(getString(R.string.pc_sleep_success)));
                    }
                    else if (httpConn != null && quitOnStop) {
                        try {
                            sleep(1000);
                            httpConn.quitApp();
                            Notice.done(Game.this, Game.this.getResources().getString(R.string.applist_quit_success) + " " + appName);
                        } catch (Exception e) {
                            Notice.failed(Game.this, getString(R.string.applist_quit_fail) + " " + appName, e.getMessage());
                        }
                    }
                }
            }.start();
        }
    }

    @Override
    public boolean stageFailed(final String stage, final int portFlags, final int errorCode) {
        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER, 443, portFlags);

        if (errorCode == 0 && portFlags != 0 && (portTestResult == MoonBridge.ML_TEST_RESULT_INCONCLUSIVE || portTestResult == 0)) {
            spinner.setMessage(getResources().getString(R.string.unlocking_or_starting));
            return true;
        }

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (spinner != null) {
                    spinner.dismiss();
                    spinner = null;
                }

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe(stage + " failed: " + errorCode);

                    // If video initialization failed and the surface is still valid, display extra information for the user
                    Surface currentSurface = streamContainer.getSurface();
                    if (stage.contains("video") && currentSurface != null && currentSurface.isValid()) {
                        Notice.failed(Game.this, R.string.video_decoder_init_failed);
                    }

                    String dialogText = getResources().getString(R.string.conn_error_msg) + "\n" + stage +
                            (errorCode == 0 ? "" : " (" + getResources().getString(R.string.error_code_prefix) + " " + errorCode + ")");

                    switch (errorCode) {
                        case 403: {
                            dialogText += "\n\n" + getResources().getString(R.string.error_msg_permission_denied) + " (" + getResources().getString(R.string.permission_launch_app) + ")";
                            break;
                        }
                        case -408: {
                            dialogText += "\n\n" + getResources().getString(R.string.error_msg_timeout);
                            break;
                        }
                        default: {
                            // do nothing
                        }
                    }

                    if (portFlags != 0) {
                        dialogText += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                MoonBridge.stringifyPortFlags(portFlags, "\n");
                    }

                    if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0)  {
                        dialogText += "\n\n" + getResources().getString(R.string.nettest_text_blocked);
                    }

                    showEndNotice(false, dialogText);
                    finishSecondScreen();
                }
            }
        });

        return false;
    }

    private void finishSecondScreen() {
        // Otherwise screen stays connected but not working with no way of quitting it
        if (prefConfig.enableFullExDisplay) {
            Handler h = new Handler();
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    finish();
                }
            }, 2000);
        }
    }

    @Override
    public void connectionTerminated(final int errorCode) {
        // Perform a connection test if the failure could be due to a blocked port
        // This does network I/O, so don't do it on the main thread.
        final int portFlags = MoonBridge.getPortFlagsFromTerminationErrorCode(errorCode);
        final int portTestResult = MoonBridge.testClientConnectivity(ServerHelper.CONNECTION_TEST_SERVER,443, portFlags);

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                // Let the display go to sleep now
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Stop processing controller input
                controllerHandler.stop();
                timerHandler.removeCallbacksAndMessages(null);

                // Ungrab input
                setInputGrabState(false);

                if (!displayedFailureDialog) {
                    displayedFailureDialog = true;
                    LimeLog.severe("Connection terminated: " + errorCode);
                    stopConnection();

                    // Display the error dialog if it was an unexpected termination.
                    // Otherwise, just finish the activity immediately.
                    if (errorCode != MoonBridge.ML_ERROR_GRACEFUL_TERMINATION) {
                        String message;

                        if (portTestResult != MoonBridge.ML_TEST_RESULT_INCONCLUSIVE && portTestResult != 0) {
                            // If we got a blocked result, that supersedes any other error message
                            message = getResources().getString(R.string.nettest_text_blocked);
                        }
                        else {
                            switch (errorCode) {
                                case MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC:
                                    message = getResources().getString(R.string.no_video_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_NO_VIDEO_FRAME:
                                    message = getResources().getString(R.string.no_frame_received_error);
                                    break;

                                case MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION:
                                case MoonBridge.ML_ERROR_PROTECTED_CONTENT:
                                    message = getResources().getString(R.string.early_termination_error);
                                    break;

                                case MoonBridge.ML_ERROR_FRAME_CONVERSION:
                                    message = getResources().getString(R.string.frame_conversion_error);
                                    break;

                                default:
                                    String errorCodeString;
                                    // We'll assume large errors are hex values
                                    if (Math.abs(errorCode) > 1000) {
                                        errorCodeString = Integer.toHexString(errorCode);
                                    }
                                    else {
                                        errorCodeString = Integer.toString(errorCode);
                                    }
                                    message = getResources().getString(R.string.conn_terminated_msg) + "\n\n" +
                                            getResources().getString(R.string.error_code_prefix) + " " + errorCodeString;
                                    break;
                            }
                        }

                        if (portFlags != 0) {
                            message += "\n\n" + getResources().getString(R.string.check_ports_msg) + "\n" +
                                    MoonBridge.stringifyPortFlags(portFlags, "\n");
                        }

                        showEndNotice(true, message);
                    }
                    else {
                        finish();
                    }
                }
            }
        });
    }

    /** Says why there is no stream any more; every way out of the notice leaves this screen. */
    private void showEndNotice(boolean wasConnected, String message) {
        if (isFinishing()) return;
        if (gameMenuCallbacks == null) {
            gameMenuCallbacks = new GameMenu(this);
        }
        ((GameMenu) gameMenuCallbacks).showEndNotice(wasConnected, message);
    }

    /**
     * The PC and app of this stream: their settings layers apply on top of the main settings.
     */
    private void selectSessionTarget() {
        com.limelight.profiles.StreamTarget target = com.limelight.profiles.StreamTarget.app(
                getIntent().getStringExtra(EXTRA_PC_UUID),
                getIntent().getStringExtra(EXTRA_APP_UUID),
                getIntent().getIntExtra(EXTRA_APP_ID, StreamConfiguration.INVALID_APP_ID));
        ProfilesManager.getInstance().setSessionTarget(target);
        if (target != null) {
            com.limelight.ui.pcs.LastConnect.record(this, target.getPcUuid());
        }
        LimeLog.info("Settings layers: " + (target != null ? target : "(main settings only)"));
    }

    private void selectNetworkPreset() {
        // Turned off everywhere, or for this PC
        if (!NetworkPresetPicker.isEnabled(this) || !com.limelight.profiles.SettingsLayers.of(this)
                .presetsEnabled(getIntent().getStringExtra(EXTRA_PC_UUID))) {
            return;
        }

        networkProfile = getIntent().getIntExtra(EXTRA_NETWORK_PROFILE, -1);
        String presetId = getIntent().getStringExtra(EXTRA_NETWORK_PRESET);
        if (networkProfile < 0) {
            // Started without the picker (e.g. from a shortcut): use the default preset
            networkProfile = NetworkProfileDetector.detect(this, getIntent().getStringExtra(EXTRA_HOST));
            SettingsProfile def = ProfilesManager.getInstance().getDefaultPresetForNetwork(
                    getIntent().getStringExtra(EXTRA_PC_UUID), networkProfile);
            presetId = def != null ? def.getUuid().toString() : null;
        }

        if (presetId != null) {
            try {
                networkPreset = ProfilesManager.getInstance().getProfile(java.util.UUID.fromString(presetId));
            } catch (IllegalArgumentException ignored) {}
        }
        if (networkPreset != null) {
            ProfilesManager.getInstance().setSessionProfile(networkPreset.getUuid());
        }
        LimeLog.info("Network preset: network " + networkProfile + " -> " +
                (networkPreset != null ? networkPreset.getName() : "(none)"));
    }

    private static long getAppTrafficBytes() {
        long rx = TrafficStatsHelper.getPackageRxBytes(android.os.Process.myUid());
        long tx = TrafficStatsHelper.getPackageTxBytes(android.os.Process.myUid());
        if (rx == android.net.TrafficStats.UNSUPPORTED || tx == android.net.TrafficStats.UNSUPPORTED) {
            return -1;
        }
        return rx + tx;
    }

    private static String formatDataSize(long bytes) {
        if (bytes >= 1000L * 1000 * 1000) {
            return String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1e9);
        }
        return String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1e6);
    }

    private boolean isOnMeteredNetwork() {
        if (networkProfile == NetworkProfileDetector.PROFILE_METERED) {
            return true;
        }
        ConnectivityManager connMgr = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        return connMgr.isActiveNetworkMetered();
    }

    /**
     * Tracks how much data this stream uses on mobile data and warns past the configured limit.
     */
    private void startDataUsageMonitor() {
        if (dataStartBytes >= 0 || !isOnMeteredNetwork()) {
            return;
        }
        long start = getAppTrafficBytes();
        if (start < 0) {
            return;
        }
        dataStartBytes = start;
        try {
            dataWarnBytes = Long.parseLong(androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                    .getString(DATA_WARNING_PREF_STRING, "1000")) * 1000L * 1000L;
        } catch (NumberFormatException e) {
            dataWarnBytes = 0;
        }
        if (dataWarnBytes <= 0) {
            return;
        }

        timerHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!connected || dataStartBytes < 0 || dataWarned) {
                    return;
                }
                long used = getAppTrafficBytes() - dataStartBytes;
                if (used >= dataWarnBytes) {
                    dataWarned = true;
                    suggestLowerPreset(getString(R.string.data_usage_warning, formatDataSize(used)));
                    return;
                }
                timerHandler.postDelayed(this, 15000);
            }
        }, 15000);
    }

    private void onPoorConnection() {
        // Automatic bitrate control handles poor connections by itself
        if (autoBitrate && runtimeBitrateSupported) {
            return;
        }
        if (poorSinceMs != 0 || poorSuggestionShown || networkProfile < 0) {
            return;
        }
        poorSinceMs = android.os.SystemClock.uptimeMillis();
        // Only suggest a lower preset if the connection stays poor for a while
        timerHandler.postDelayed(() -> {
            if (connected && !poorSuggestionShown && poorSinceMs != 0 &&
                    android.os.SystemClock.uptimeMillis() - poorSinceMs >= 10000) {
                poorSuggestionShown = true;
                suggestLowerPreset(getString(R.string.poor_connection_suggest));
            }
        }, 10000);
    }

    private Context getDialogContext() {
        if (isOnExternalDisplay() && ExternalDisplayControlActivity.instance != null) {
            return ExternalDisplayControlActivity.instance;
        }
        return this;
    }

    /**
     * Offers lowering the bitrate right away without reconnecting, if the host supports it.
     * Presets are not switched mid-stream: reconnecting with another video mode races with the
     * host's virtual display teardown (physical monitors not restored, sessions ending).
     */
    private void suggestLowerPreset(String message) {
        final int lowered = Math.max(1000, (int) (prefConfig.bitrate * 0.6f) / 500 * 500);
        final boolean canLowerNow = runtimeBitrateSupported && lowered < prefConfig.bitrate;
        if (!canLowerNow) {
            displayTransientMessage(message);
            return;
        }

        // What happened first, then what can be done about it
        String[] parts = message.split("\n", 2);
        GameMenu menu = menuInUse();
        if (menu == null) return;
        menu.suggest(parts[0], getString(R.string.runtime_bitrate_lower_why),
                getString(R.string.runtime_bitrate_lower_now, prefConfig.bitrate / 1000f, lowered / 1000f),
                getString(R.string.network_preset_keep),
                () -> applyRuntimeBitrate(lowered, () -> Notice.done(Game.this, getString(R.string.runtime_bitrate_lowered, prefConfig.bitrate / 1000f)), null));
    }

    private void checkRuntimeBitrateSupport() {
        autoBitrateCeiling = prefConfig.bitrate;
        autoBitrate = ProfilesManager.getInstance().getOverlayingSharedPreferences(this)
                .getBoolean(AUTO_BITRATE_PREF_STRING, false);
        final NvHTTP http = httpConn;
        if (http == null) {
            return;
        }
        new Thread(() -> {
            boolean supported = http.supportsRuntimeBitrate();
            runOnUiThread(() -> {
                runtimeBitrateSupported = supported;
                LimeLog.info("Runtime bitrate supported by host: " + supported + ", auto bitrate: " + autoBitrate);
                if (supported && autoBitrate) {
                    startAutoBitrate();
                }
            });
        }).start();
    }

    /**
     * Changes the stream bitrate without reconnecting. Runs the request off the UI thread and
     * calls onSuccess / onFailure on the UI thread.
     */
    private void applyRuntimeBitrate(final int bitrateKbps, final Runnable onSuccess, final Runnable onFailure) {
        final NvHTTP http = httpConn;
        if (http == null || !runtimeBitrateSupported || runtimeBitratePending) {
            if (onFailure != null) onFailure.run();
            return;
        }
        runtimeBitratePending = true;
        new Thread(() -> {
            int applied;
            try {
                applied = http.setRuntimeBitrate(bitrateKbps);
            } catch (Exception e) {
                LimeLog.warning("Runtime bitrate change failed: " + e);
                applied = -1;
            }
            final int result = applied;
            runOnUiThread(() -> {
                runtimeBitratePending = false;
                if (result > 0) {
                    prefConfig.bitrate = result;
                    LimeLog.info("Runtime bitrate set to " + result + " Kbps");
                    if (onSuccess != null) onSuccess.run();
                }
                else if (onFailure != null) {
                    onFailure.run();
                }
            });
        }).start();
    }

    /**
     * Simple client-side adaptive bitrate: lower the bitrate while the connection is poor and
     * slowly raise it back (up to the preset's bitrate) once it has been stable for a while.
     */
    private void startAutoBitrate() {
        timerHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!connected || !runtimeBitrateSupported) {
                    return;
                }
                long now = android.os.SystemClock.uptimeMillis();
                int current = prefConfig.bitrate;
                int floor = Math.max(1000, autoBitrateCeiling / 4);

                if (!runtimeBitratePending) {
                    if (connectionPoor && now - lastAutoBitrateChangeMs >= 3000 && current > floor) {
                        int target = Math.max(floor, (int) (current * 0.75f) / 500 * 500);
                        lastAutoBitrateChangeMs = now;
                        applyRuntimeBitrate(target, null, null);
                    }
                    else if (!connectionPoor && current < autoBitrateCeiling &&
                            now - lastPoorMs >= 20000 && now - lastAutoBitrateChangeMs >= 20000) {
                        int target = Math.min(autoBitrateCeiling, ((int) (current * 1.15f) + 499) / 500 * 500);
                        lastAutoBitrateChangeMs = now;
                        applyRuntimeBitrate(target, null, null);
                    }
                }
                timerHandler.postDelayed(this, 1000);
            }
        }, 1000);
    }

    /** "Local · Balanced: 40.0 Mbps, 1200p, 60 FPS", or null without a network profile. */
    private String networkPresetMessage() {
        if (networkPreset == null) {
            // No network preset in use: still show what the stream will run at, in the same order
            String stats = getString(R.string.stream_settings_applied,
                    prefConfig.bitrate / 1000f, prefConfig.height, Math.round(prefConfig.fps));
            return stats;
        }

        int profileNameRes;
        switch (networkProfile) {
            case NetworkProfileDetector.PROFILE_LOCAL:
                profileNameRes = R.string.network_profile_local;
                break;
            case NetworkProfileDetector.PROFILE_REMOTE:
                profileNameRes = R.string.network_profile_remote;
                break;
            case NetworkProfileDetector.PROFILE_METERED:
                profileNameRes = R.string.network_profile_metered;
                break;
            default:
                // Presets disabled
                return getString(R.string.stream_settings_applied,
                        prefConfig.bitrate / 1000f, prefConfig.height, Math.round(prefConfig.fps));
        }

        return getString(R.string.network_bitrate_preset_applied,
                getString(profileNameRes), networkPreset.getName(),
                prefConfig.bitrate / 1000f, prefConfig.height, Math.round(prefConfig.fps));
    }

    @Override
    public void connectionStatusUpdate(final int connectionStatus) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                // Track the connection state for automatic bitrate control
                connectionPoor = connectionStatus == MoonBridge.CONN_STATUS_POOR;
                if (connectionPoor) {
                    lastPoorMs = android.os.SystemClock.uptimeMillis();
                }

                if (prefConfig.disableWarnings) {
                    return;
                }

                if (connectionStatus == MoonBridge.CONN_STATUS_POOR) {
                    onPoorConnection();
                    if (prefConfig.bitrate > 5000) {
                        notificationOverlayView.setText(getResources().getString(R.string.slow_connection_msg));
                    }
                    else {
                        notificationOverlayView.setText(getResources().getString(R.string.poor_connection_msg));
                    }

                    requestedNotificationOverlayVisibility = View.VISIBLE;
                }
                else if (connectionStatus == MoonBridge.CONN_STATUS_OKAY) {
                    poorSinceMs = 0;
                    requestedNotificationOverlayVisibility = View.GONE;
                }

                if (!isHidingOverlays) {
                    notificationOverlayView.setVisibility(requestedNotificationOverlayVisibility);
                }
            }
        });
    }

    private volatile boolean firstFrameRendered;

    @Override
    public void onFirstFrameRendered() {
        firstFrameRendered = true;
        runOnUiThread(this::dismissLoadingNow);
    }

    private void dismissLoadingNow() {
        // Before the connection is up a frame is not enough; connectionStarted comes back here
        if (spinner != null && connected) {
            spinner.setOnGone(this::startStreamNotices);
            spinner.dismissIntoStream();
            spinner = null;
        }
    }

    private void startStreamNotices() {
        if (isFinishing() || isDestroyed()) return;
        streamNotices = new com.limelight.ui.StreamNotices(this, performanceOverlayView, notificationOverlayView,
                floatingMenuButton, overlayToggleButton);
        if (!isHidingOverlays) streamNotices.start();
    }

    /**
     * The connection is up, but the first picture may be a moment away: until then the
     * loading screen stays, so the controls never sit on a black screen. A renderer that
     * never reports frames still gets the screen after two seconds.
     */
    private void dismissLoadingAfterFirstFrame() {
        if (firstFrameRendered) {
            dismissLoadingNow();
        } else {
            timerHandler.postDelayed(this::dismissLoadingNow, 2000);
        }
    }

    @Override
    public void connectionStarted() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (controllerHandler != null) {
                    controllerHandler.getGyroAssistant().start();
                }

                connected = true;
                connecting = false;
                updatePipAutoEnter();
                dismissLoadingAfterFirstFrame();

                startDataUsageMonitor();
                checkRuntimeBitrateSupport();

                // Hide the mouse cursor now after a short delay.
                // Doing it before dismissing the spinner seems to be undone
                // when the spinner gets displayed. On Android Q, even now
                // is too early to capture. We will delay a second to allow
                // the spinner to dismiss before capturing.
                timerHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        setInputGrabState(true);
                    }
                }, 500);

                // Keep the display on
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                // Update GameManager state to indicate we're in game
                UiHelper.notifyStreamConnected(Game.this);

                // Sync local clipboard to host
                handleFocusChange(true);

                // Ensure overlay toggle button visibility is properly set
                setupOverlayToggleButton();

                hideSystemUi(1000);

                if (prefConfig.preventPacketLoss) {
                    timerHandler.postDelayed(backgroundPing, 1000);
                }
            }
        });

        if (prefConfig.usbDriver) {
            // Start the USB driver
            bindService(new Intent(this, UsbDriverService.class),
                    usbDriverServiceConnection, Service.BIND_AUTO_CREATE);
        }

        // Report this shortcut being used (off the main thread to prevent ANRs)
        ComputerDetails computer = new ComputerDetails();
        computer.name = pcName;
        computer.uuid = Game.this.getIntent().getStringExtra(EXTRA_PC_UUID);
        ShortcutHelper shortcutHelper = new ShortcutHelper(this);
        shortcutHelper.reportComputerShortcutUsed(computer);
        if (appName != null) {
            // This may be null if launched from the "Resume Session" PC context menu item
            shortcutHelper.reportGameLaunched(computer, app);
        }
    }

    @Override
    public void displayMessage(final String message) {
        Notice.failed(Game.this, message);
    }

    @Override
    public void displayTransientMessage(final String message) {
        if (!prefConfig.disableWarnings) {
            Notice.failed(Game.this, message);
        }
    }

    @Override
    public void rumble(short controllerNumber, short lowFreqMotor, short highFreqMotor) {
        if (prefConfig.enableRumble) {
            LimeLog.info(String.format((Locale)null, "Rumble on gamepad %d: %04x %04x", controllerNumber, lowFreqMotor, highFreqMotor));
            controllerHandler.handleRumble(controllerNumber, lowFreqMotor, highFreqMotor);
            if (prefConfig.enableCrownFeatures && controllerManager != null && controllerManager.getElementController() != null) {
                controllerManager.getElementController().gameVibrator(lowFreqMotor, highFreqMotor);
            }
        }
    }

    @Override
    public void rumbleTriggers(short controllerNumber, short leftTrigger, short rightTrigger) {
        LimeLog.info(String.format((Locale)null, "Rumble on gamepad triggers %d: %04x %04x", controllerNumber, leftTrigger, rightTrigger));

        controllerHandler.handleRumbleTriggers(controllerNumber, leftTrigger, rightTrigger);
    }

    @Override
    public void setHdrMode(boolean enabled, byte[] hdrMetadata) {
        LimeLog.info("Display HDR mode: " + (enabled ? "enabled" : "disabled"));
        decoderRenderer.setHdrMode(enabled, hdrMetadata);
    }

    @Override
    public void setMotionEventState(short controllerNumber, byte motionType, short reportRateHz) {
        controllerHandler.handleSetMotionEventState(controllerNumber, motionType, reportRateHz);
    }

    @Override
    public void setControllerLED(short controllerNumber, byte r, byte g, byte b) {
        controllerHandler.handleSetControllerLED(controllerNumber, r, g, b);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface changed before creation!");
        }

        LimeLog.info("surfaceChanged-->"+width+" x "+height + "----"+displayWidth+" x "+displayHeight);

        panZoomHandler.handleSurfaceChange();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!isInPictureInPictureMode()) {
                updatePipAutoEnter();
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        float desiredFrameRate;

        surfaceCreated = true;

        // Android will pick the lowest matching refresh rate for a given frame rate value, so we want
        // to report the true FPS value if refresh rate reduction is enabled. We also report the true
        // FPS value if there's no suitable matching refresh rate. In that case, Android could try to
        // select a lower refresh rate that avoids uneven pull-down (ex: 30 Hz for a 60 FPS stream on
        // a display that maxes out at 50 Hz).
        if (mayReduceRefreshRate() || desiredRefreshRate < prefConfig.fps) {
            desiredFrameRate = prefConfig.fps;
        }
        else {
            // Otherwise, we will pretend that our frame rate matches the refresh rate we picked in
            // prepareDisplayForRendering(). This will usually be the highest refresh rate that our
            // frame rate evenly divides into, which ensures the lowest possible display latency.
            desiredFrameRate = desiredRefreshRate;
        }

        // Tell the OS about our frame rate to allow it to adapt the display refresh rate appropriately
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // We want to change frame rate even if it's not seamless, since prepareDisplayForRendering()
            // will not set the display mode on S+ if it only differs by the refresh rate. It depends
            // on us to trigger the frame rate switch here.
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ALWAYS);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            holder.getSurface().setFrameRate(desiredFrameRate,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        if (!surfaceCreated) {
            throw new IllegalStateException("Surface destroyed before creation!");
        }

        if (attemptedConnection) {
            // Let the decoder know immediately that the surface is gone
            decoderRenderer.prepareForStop();

            if (connected) {
                stopConnection();
            }
        }
    }

    @Override
    public void mouseMove(int deltaX, int deltaY) {
        conn.sendMouseMove((short) deltaX, (short) deltaY);
        if (panZoomHandler != null && (deltaX != 0 || deltaY != 0) && streamContainer != null) {
            final int refW = displayWidth > 0 ? displayWidth : REFERENCE_HORIZ_RES;
            final int refH = displayHeight > 0 ? displayHeight : REFERENCE_VERT_RES;
            streamContainer.post(() -> {
                if (panZoomHandler != null) {
                    panZoomHandler.updatePhysicalMouseDelta(deltaX, deltaY, refW, refH);
                }
            });
        }
    }

    @Override
    public void mouseButtonEvent(int buttonId, boolean down) {
        byte buttonIndex;

        switch (buttonId)
        {
            case EvdevListener.BUTTON_LEFT:
                buttonIndex = MouseButtonPacket.BUTTON_LEFT;
                break;
            case EvdevListener.BUTTON_MIDDLE:
                buttonIndex = MouseButtonPacket.BUTTON_MIDDLE;
                break;
            case EvdevListener.BUTTON_RIGHT:
                buttonIndex = MouseButtonPacket.BUTTON_RIGHT;
                break;
            case EvdevListener.BUTTON_X1:
                buttonIndex = MouseButtonPacket.BUTTON_X1;
                break;
            case EvdevListener.BUTTON_X2:
                buttonIndex = MouseButtonPacket.BUTTON_X2;
                break;
            default:
                LimeLog.warning("Unhandled button: "+buttonId);
                return;
        }

        if (down) {
            conn.sendMouseButtonDown(buttonIndex);
        }
        else {
            conn.sendMouseButtonUp(buttonIndex);
        }
    }

    @Override
    public void mouseVScroll(byte amount) {
        conn.sendMouseScroll(amount);
    }

    @Override
    public void mouseHScroll(byte amount) {
        conn.sendMouseHScroll(amount);
    }

    @Override
    public void keyboardEvent(boolean buttonDown, short keyCode) {
        short keyMap = keyboardTranslator.translate(keyCode, 0, -1);
        if (keyMap != 0) {
            // handleSpecialKeys() takes the Android keycode
            if (handleSpecialKeys(keyCode, buttonDown)) {
                return;
            }

            if (buttonDown) {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_DOWN, getModifierState(), (byte)0);
            }
            else {
                conn.sendKeyboardInput(keyMap, KeyboardPacket.KEY_UP, getModifierState(), (byte)0);
            }
        }
    }

    @Override
    public void onSystemUiVisibilityChange(int visibility) {
        // Don't do anything if we're not connected
        if (!connected) {
            return;
        }

        // This flag is set for all devices
        if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
            hideSystemUi(2000);
        }
        else if ((visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0) {
            hideSystemUi(2000);
        }
    }

    @Override
    public void onPerfUpdate(com.limelight.binding.video.PerfSample sample) {
        runOnUiThread(() -> performanceOverlayView.show(sample));
    }

    @Override
    public boolean wantsPerfStats() {
        return prefConfig.enableCrownFeatures && controllerManager != null && !crownPerformanceInfoDisplays.isEmpty();
    }

    @Override
    public void onPerfStats(java.util.Map<String, String> stats) {
        runOnUiThread(() -> {
            com.limelight.utils.PerformanceTemplateTokens.INSTANCE.addCanonicalAliases(stats);
            for (PerformanceInfoDisplay display : crownPerformanceInfoDisplays) {
                display.display(stats);
            }
        });
    }

    @Override
    public void onUsbPermissionPromptStarting() {
        // Disable PiP auto-enter while the USB permission prompt is on-screen. This prevents
        // us from entering PiP while the user is interacting with the OS permission dialog.
        suppressPipRefCount++;
        updatePipAutoEnter();
    }

    @Override
    public void onUsbPermissionPromptCompleted() {
        suppressPipRefCount--;
        updatePipAutoEnter();
    }

    @Override
    public boolean onKey(View view, int keyCode, KeyEvent keyEvent) {
        switch (keyEvent.getAction()) {
            case KeyEvent.ACTION_DOWN:
                return handleKeyDown(keyEvent);
            case KeyEvent.ACTION_UP:
                return handleKeyUp(keyEvent);
            case KeyEvent.ACTION_MULTIPLE:
                return handleKeyMultiple(keyEvent);
            default:
                return false;
        }
    }

    @Override
    public void onBackPressed() {
        // Back on the loading screen leaves, like the old spinner dialog did
        if (spinner != null && spinner.isShowing()) {
            finish();
            return;
        }
        // Before Crown, which swallows Back in some of its modes
        if (closeFullKeyboard()) {
            return;
        }
        // Crown's back-key mode only takes over the Back key; the floating button,
        // five-finger tap and gamepad shortcuts always open the game menu.
        if (handleCrownBackKeyMenu()) {
            return;
        }
        if(prefConfig.enableBackMenu){
            showGameMenu(null);
            return;
        }
        super.onBackPressed();
    }

    public void sendExecServerCmd(int cmdId) {
        if (debugStream) {
            // Without a connection the native code falls over
            // The last two show what is said when the stream ends or can't start
            if (cmdId == 3) new Thread(() -> connectionTerminated(-1)).start();
            else if (cmdId == 4) new Thread(() -> stageFailed("video stream", 0, -408)).start();
            else Notice.show(this, "Server command " + cmdId);
            return;
        }
        conn.sendExecServerCmd(cmdId);
    }

    public ArrayList<String> getServerCmds() {
        return serverCommands;
    }

    public boolean isZoomModeEnabled() {
        return isPanZoomMode;
    }
    public void toggleZoomMode() {
        this.isPanZoomMode = !this.isPanZoomMode;
        this.zoomPinchActive = false;
        if (this.isPanZoomMode) {
            Notice.show(this, R.string.pan_zoom_mode_enabled);
        } else {
            Notice.show(this, R.string.pan_zoom_mode_disabled);
        }
        updateZoomButtonAppearance();

        if (ExternalDisplayControlActivity.instance != null) {
            ExternalDisplayControlActivity.instance.toggleZoomMode(false);
        }
    }

    private boolean isCursorFollowZoomMode() {
        return currentMouseMode == 1 || currentMouseMode == 2 || currentMouseMode == 3 || currentMouseMode == 5;
    }

    private boolean isAbsoluteTouchMode() {
        return currentMouseMode == 1 || currentMouseMode == 5;
    }

    private void cancelActiveTouchContexts() {
        absTouchAnchorActive = false;
        for (TouchContext tc : touchContextMap) {
            if (tc != null) {
                tc.cancelTouch();
                tc.setPointerCount(0);
            }
        }
    }

    private float[] mapAbsoluteTouchToStream(float containerX, float containerY, boolean isActionDown) {
        if (panZoomHandler == null || panZoomHandler.getScaleFactor() <= 1.0f) {
            absTouchAnchorActive = false;
            return new float[] { containerX, containerY };
        }
        if (isActionDown || !absTouchAnchorActive) {
            float[] stream = PanZoomHandler.containerToStream(
                    containerX,
                    containerY,
                    panZoomHandler.getScaleFactor(),
                    panZoomHandler.getChildX(),
                    panZoomHandler.getChildY()
            );
            absAnchorContainerX = containerX;
            absAnchorContainerY = containerY;
            absAnchorStreamX = stream[0];
            absAnchorStreamY = stream[1];
            absTouchAnchorActive = true;
            return stream;
        }
        return PanZoomHandler.anchorDeltaToStream(
                absAnchorStreamX,
                absAnchorStreamY,
                absAnchorContainerX,
                absAnchorContainerY,
                containerX,
                containerY,
                panZoomHandler.getScaleFactor(),
                streamContainer.getWidth(),
                streamContainer.getHeight()
        );
    }

    public void rotateScreen() {
        // Dalbit: phones are landscape only
        if (ArtemisApplication.isPhone(this)) return;

        if (currentOrientation == Configuration.ORIENTATION_LANDSCAPE) {
            currentOrientation = Configuration.ORIENTATION_PORTRAIT;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        } else {
            currentOrientation = Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        }
    }

    /**
     * Initializes and applies the appropriate mouse mode based on user preferences
     * and whether the app is running in secondary display mode (such as Samsung DeX).
     *
     * Behavior:
     * - If the app is in secondary display mode:
     *   - Applies the user's saved mouse mode if it's one of the supported modes:
     *     "Trackpad Natural", "Trackpad Gaming", or "Disabled".
     *   - Otherwise, defaults to applying the "Trackpad Natural" mode.
     *
     * - If the app is not in secondary display mode:
     *   - Applies the user's saved mouse mode as is.
     *
     * This ensures the correct input mode is applied depending on the environment,
     * improving compatibility with desktop-like multi-display modes.
     */
    private void initMouseMode() {
        String[] mouseModes = getResources().getStringArray(R.array.mouse_mode_names);

        String savedMouseModeIndexStr = ProfilesManager.getInstance()
                .getOverlayingSharedPreferences(this)
                .getString("mouse_mode_list", "0");

        int savedMouseModeIndex;
        try {
            savedMouseModeIndex = Integer.parseInt(savedMouseModeIndexStr);
        } catch (NumberFormatException e) {
            savedMouseModeIndex = 0;
        }

        String savedMouseModeString = (savedMouseModeIndex >= 0 && savedMouseModeIndex < mouseModes.length)
                ? mouseModes[savedMouseModeIndex]
                : null;

        String natural = getString(R.string.mouse_mode_track_pad_natural);
        String gaming = getString(R.string.mouse_mode_track_pad_gaming);
        String disabled = getString(R.string.mouse_mode_disabled);

        int naturalIndex = 2; //fallback natural mode for secondary screen
        for (int i = 0; i < mouseModes.length; i++) {
            if (mouseModes[i].equals(natural)) {
                naturalIndex = i;
                break;
            }
        }
        // We only want to temporary override the mouse mode to work with external, but not store it
        if (isOnExternalDisplay()) {
            if (savedMouseModeString != null &&
                    (savedMouseModeString.equals(natural) ||
                            savedMouseModeString.equals(gaming) ||
                            savedMouseModeString.equals(disabled))) {
                applyMouseMode(savedMouseModeIndex);
            } else {
                applyMouseMode(naturalIndex);
            }
        } else {
            applyMouseMode(savedMouseModeIndex);
        }
    }

    /**
     * Displays a dialog allowing the user to select a mouse input mode.
     *
     * Behavior:
     * - On regular displays, all available mouse modes are shown.
     * - On secondary displays (e.g. Samsung DeX), only a limited set of modes are allowed:
     *   "Trackpad Natural", "Trackpad Gaming", and "Disabled".
     * - An additional option to toggle the local mouse cursor is always included.
     *
     * When the user selects a mode:
     * - If it's the toggle option, the local mouse cursor mode is toggled.
     * - Otherwise, the selected mode is applied and saved to shared preferences.
     *
     * @param context The context to use to decide where to show the dialog.
     */
    /** Applies a mouse mode picked in the menu and keeps it, if the settings say so. */
    public void pickMouseMode(int mode) {
        applyMouseMode(mode);
        if (prefConfig.rememberMouseMode) {
            // Also update the profile in use, or its own value would hide this one
            ProfilesManager.getInstance().rememberSetting(this, "mouse_mode_list", String.valueOf(mode));
        }
    }

    /** The mouse mode last applied, for the ✓ in the mouse mode picker; -1 before any. */
    private int currentMouseMode = -1;

    private void applyMouseMode(int mode) {
        currentMouseMode = mode;
        switch (mode) {
            case 0: // Multi-touch
                prefConfig.enableMultiTouchScreen = true;
                prefConfig.touchscreenTrackpad = false;
                break;
            case 1: // Normal mouse
            case 5: // Normal mouse with swapped buttons
                prefConfig.enableMultiTouchScreen = false;
                prefConfig.touchscreenTrackpad = false;
                break;
            case 2: // Trackpad (natural)
            case 3: // Trackpad (gaming)
                prefConfig.enableMultiTouchScreen = false;
                prefConfig.touchscreenTrackpad = true;
                break;
            case 4: // Touch mouse disabled
                break;
            default:
                break;
        }

        //Initialize touch contexts
        int cursorRefW = displayWidth > 0 ? displayWidth : REFERENCE_HORIZ_RES;
        int cursorRefH = displayHeight > 0 ? displayHeight : REFERENCE_VERT_RES;
        for (int i = 0; i < touchContextMap.length; i++) {
            if (touchContextMap[i] != null) touchContextMap[i].cancelTouch();
            if (mode == 4) {
                // Touch mouse disabled
                touchContextMap[i] = null;
            } else if (!prefConfig.touchscreenTrackpad) {
                AbsoluteTouchContext atc = new AbsoluteTouchContext(conn, i, streamContainer, mode == 5);
                atc.setCursorMoveListener(zoomCursorMoveListener);
                touchContextMap[i] = atc;
            } else if (mode == 3) {
                RelativeTouchContext rtc = new RelativeTouchContext(conn, i, REFERENCE_HORIZ_RES, REFERENCE_VERT_RES, streamContainer, prefConfig);
                rtc.setCursorMoveListener(zoomCursorMoveListener, cursorRefW, cursorRefH);
                touchContextMap[i] = rtc;
            } else {
                // Natural trackpad: the cursor speed setting applies here too
                TrackpadContext tc = new TrackpadContext(conn, i, prefConfig);
                tc.setCursorMoveListener(zoomCursorMoveListener, cursorRefW, cursorRefH);
                touchContextMap[i] = tc;
            }
        }

        // Always exit zoom mode if mouse mode has changed
        isPanZoomMode = false;
        zoomPinchActive = false;
        absTouchAnchorActive = false;
        if (panZoomHandler != null) {
            panZoomHandler.setCursorFollowMode(isCursorFollowZoomMode());
        }
        updateZoomButtonAppearance();
    }

    public void toggleHUD() {
        prefConfig.enablePerfOverlay = !prefConfig.enablePerfOverlay;
        updatePerformanceOverlay();
    }

    /** Not while the layout is edited: it would lie over the editor's bar and take its taps. */
    private void updatePerformanceOverlay() {
        performanceOverlayView.setVisibility(prefConfig.enablePerfOverlay && !editingLayout ? View.VISIBLE : View.GONE);
    }

    //切换触控灵敏度开关
    public void switchTouchSensitivity(){
        prefConfig.enableTouchSensitivity = !prefConfig.enableTouchSensitivity;
        String message;
        if (!prefConfig.enableTouchSensitivity) {
            message = getString(R.string.touch_sens_toast_off);
        } else if (prefConfig.touchSensitivityX == 100 && prefConfig.touchSensitivityY == 100) {
            message = getString(R.string.touch_sens_toast_no_effect);
        } else {
            message = getString(R.string.touch_sens_toast_on, prefConfig.touchSensitivityX, prefConfig.touchSensitivityY);
        }
        Notice.show(this, message);
    }

    public boolean isTouchSensitivityOn() {
        return prefConfig.enableTouchSensitivity;
    }

    public boolean isLocalCursorShown() {
        return cursorVisible;
    }

    /** Shows or hides this device's own cursor for a mouse connected to it. */
    public void toggleLocalCursor() {
        if (!grabbedInput) {
            inputCaptureProvider.enableCapture();
            grabbedInput = true;
        }
        cursorVisible = !cursorVisible;
        if (cursorVisible) {
            inputCaptureProvider.showCursor();
        } else {
            inputCaptureProvider.hideCursor();
        }
    }

    /** The PC this stream comes from. */
    public String getPcUuid() {
        return getIntent().getStringExtra(EXTRA_PC_UUID);
    }

    /** The mouse mode in use (index of mouse_mode_names), -1 before any. */
    public int getCurrentMouseMode() {
        return currentMouseMode;
    }

    public PreferenceConfiguration getPrefConfig() {
        return prefConfig;
    }

    /** Trackpad cursor speed from the in-stream slider; [y] keeps the settings' X:Y ratio. Saved. */
    public void setTrackpadSpeed(int x, int y) {
        prefConfig.touchPadSensitivity = x;
        prefConfig.touchPadYSensitity = y;
        ProfilesManager pm = ProfilesManager.getInstance();
        pm.rememberIntSetting(this, "seekbar_touchpad_sensitivity_opacity", x);
        pm.rememberIntSetting(this, "seekbar_touchpad_sensitivity_y_opacity", y);
    }

    public void disconnect() {
        if (prefConfig.smartClipboardSync) {
            getClipboard(-1);
        }
        finish();
    }

    /** Disconnects and closes the app on the PC. */
    public void endSession() {
        quitOnStop = true;
        finish();
    }

    /** Closes the app on the PC and puts the PC to sleep. */
    public void endSessionAndSleep() {
        sleepOnStop = true;
        finish();
    }

    public String getPcName() {
        return pcName;
    }

    /** The display preset this stream runs with; null without one. */
    public String getNetworkPresetName() {
        return networkPreset != null ? networkPreset.getName() : null;
    }

    /** One of NetworkProfileDetector's networks, or -1 when presets are off. */
    public int getNetworkProfile() {
        return networkProfile;
    }

    /** The measured round trip to the PC in ms, -1 when not known. */
    public int getRoundTripMs() {
        if (debugStream) return 8;
        if (!connected) return -1;
        long info = com.limelight.nvstream.jni.MoonBridge.getEstimatedRttInfo();
        return info == -1 ? -1 : (int) (info >> 32);
    }

    public String getAppName() {
        return appName;
    }

    /** The menus on the screen the user is touching: the phone's, while the stream is on an external display. */
    private GameMenu menuInUse() {
        if (isOnExternalDisplay() && ExternalDisplayControlActivity.instance != null) {
            return ExternalDisplayControlActivity.instance.getGameMenu();
        }
        return (GameMenu) gameMenuCallbacks;
    }

    @Override
    public void showGameMenu(GameInputDevice device) {
        showGameMenu(device, null);
    }

    private void showGameMenu(GameInputDevice device, View from) {
        if(isOnExternalDisplay()) {
            ExternalDisplayControlActivity.toggleGameMenu();
        } else {
            if (gameMenuCallbacks != null) {
                gameMenuCallbacks.showMenu(device, from);
            }
        }
    }

    public void hideGameMenu() {
        if (gameMenuCallbacks != null) {
            gameMenuCallbacks.hideMenu();
        }
        if (controllerManager != null) {
            controllerManager.getDeckPanel().dismiss();
        }
    }

    private void updateFloatingButtonVisibility(boolean show) {
        floatingMenuButton.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    public boolean isFloatingButtonShown() {
        return floatingMenuButton != null && floatingMenuButton.getVisibility() == View.VISIBLE;
    }

    public void toggleFloatingButtonVisibility() {
        if (floatingMenuButton != null) {
            updateFloatingButtonVisibility(floatingMenuButton.getVisibility() == View.GONE);
        }
    }

    @Override
    public boolean handleCommitText(CharSequence text) {
        if (!prefConfig.enableCommitText || conn == null) {
            return false;
        }
        enqueueCommitText(text.toString());
        return true;
    }

    @Override
    public boolean handleDeleteSurroundingText(int beforeLength, int afterLength) {
        if (!prefConfig.enableCommitText || conn == null) {
            return false;
        }
        // Send backspace events for deleted preceding characters
        if (beforeLength > 0) {
            short backspaceCode = keyboardTranslator.translate(KeyEvent.KEYCODE_DEL, 0, -1);
            for (int i = 0; i < beforeLength; i++) {
                conn.sendKeyboardInput(backspaceCode, com.limelight.nvstream.input.KeyboardPacket.KEY_DOWN, (byte)0, (byte)0);
                conn.sendKeyboardInput(backspaceCode, com.limelight.nvstream.input.KeyboardPacket.KEY_UP, (byte)0, (byte)0);
            }
        }
        return true;
    }

    private void enqueueCommitText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        int offset = 0;
        while (offset < utf8.length) {
            int end = Math.min(offset + UTF8_CHUNK_SIZE, utf8.length);
            // Ensure we don't cut inside a multi-byte sequence
            while (end < utf8.length && (utf8[end] & 0xC0) == 0x80) {
                end--; // step back until we are at start of code point
            }
            String chunk = new String(utf8, offset, end - offset, StandardCharsets.UTF_8);
            commitTextQueue.add(chunk);
            offset = end;
        }
        // Kick off flushing if not already scheduled
        if (commitTextQueue.size() == 1) {
            commitTextHandler.post(flushCommitTextQueue);
        }
    }

    /** Helper ricorsivo per trovare la prima SurfaceView nel layout corrente */
    private SurfaceView findFirstSurfaceViewFrom(View v) {
        if (v instanceof SurfaceView) return (SurfaceView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                SurfaceView found = findFirstSurfaceViewFrom(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }


    // ---------------------------------------------------------------------------------------
    // Crown touch controls (ported from Moonlight V+). These are the hooks the Crown code
    // calls on the stream activity.
    // ---------------------------------------------------------------------------------------

    public enum BackKeyMenuMode { GAME_MENU, CROWN_MODE, NO_MENU, NO_MENU_LOCKED }

    public interface PerformanceInfoDisplay {
        void display(java.util.Map<String, String> performanceAttrs);
    }

    private BackKeyMenuMode crownBackKeyMenuMode = BackKeyMenuMode.GAME_MENU;
    private final List<PerformanceInfoDisplay> crownPerformanceInfoDisplays =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private android.app.AlertDialog crownInputDialog;

    public ControllerHandler getControllerHandler() {
        return controllerHandler;
    }

    /** The video surface, or null before the stream view exists. */
    /** The video surface; Artemis renders into a plain SurfaceView inside StreamContainer. */
    public SurfaceView getStreamView() {
        return streamContainer != null ? streamContainer.getSurfaceView() : null;
    }

    private com.limelight.ui.StreamBackdrop streamBackdrop;

    /** The game's picture for all the glass that lies over the stream. Null on Android 11 and older, and once the stream is gone. */
    public com.limelight.ui.StreamBackdrop getStreamBackdrop() {
        if (Build.VERSION.SDK_INT < 31 || isDestroyed()) return null;
        if (streamBackdrop == null) streamBackdrop = new com.limelight.ui.StreamBackdrop(this, this::getStreamView);
        return streamBackdrop;
    }

    /**
     * GAME_MENU and CROWN_MODE both mean "back to the resting state", which follows the
     * user's "Back opens the Control Deck panel" choice. NO_MENU* are transient (editing).
     */
    public void setcurrentBackKeyMenu(BackKeyMenuMode mode) {
        if (mode == BackKeyMenuMode.GAME_MENU || mode == BackKeyMenuMode.CROWN_MODE) {
            mode = isBackOpensDeckPanel() ? BackKeyMenuMode.CROWN_MODE : BackKeyMenuMode.GAME_MENU;
        }
        crownBackKeyMenuMode = mode;
    }

    private static final String BACK_OPENS_DECK_PANEL_PREF = "control_deck_back_opens_panel";

    public boolean isBackOpensDeckPanel() {
        return PreferenceManager.getDefaultSharedPreferences(this).getBoolean(BACK_OPENS_DECK_PANEL_PREF, false);
    }

    public void setBackOpensDeckPanel(boolean enabled) {
        setBackOpensDeckPanel(enabled, true);
    }

    public void setBackOpensDeckPanel(boolean enabled, boolean showToast) {
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putBoolean(BACK_OPENS_DECK_PANEL_PREF, enabled).apply();
        setcurrentBackKeyMenu(BackKeyMenuMode.GAME_MENU);
        if (showToast) {
            Notice.show(this, enabled ? R.string.toast_back_key_menu_switch_2 : R.string.toast_back_key_menu_switch_1);
        }
    }

    public BackKeyMenuMode getCurrentBackKeyMenuMode() {
        return crownBackKeyMenuMode;
    }

    public void toggleBackKeyMenuType() {
        setBackOpensDeckPanel(!isBackOpensDeckPanel());
    }

    public com.limelight.binding.input.advance_setting.ControllerManager controllerManager;
    private boolean crownShownBeforePip;

    public void initializeControllerManager() {
        if (controllerManager == null) {
            deckBuiltForPhone = ArtemisApplication.isPhone(this);
            controllerManager = new com.limelight.binding.input.advance_setting.ControllerManager(
                    (FrameLayout) rootView, this);
        }
        controllerManager.refreshLayout();
        setcurrentBackKeyMenu(BackKeyMenuMode.GAME_MENU);
    }

    public boolean isCrownFeatureEnabled() {
        return prefConfig.enableCrownFeatures;
    }

    /** Turns Crown on or off for this session and remembers the choice. */
    public void setCrownFeatureEnabled(boolean enabled) {
        prefConfig.enableCrownFeatures = enabled;
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putBoolean(PreferenceConfiguration.CROWN_PREF_STRING, enabled).apply();
        if (enabled) {
            initializeControllerManager();
            controllerManager.show();
        } else if (controllerManager != null) {
            controllerManager.hide();
        }
        updateStreamAlignment();
    }

    /** Back key while Crown owns it: close the open Crown page instead of the game menu. */
    private boolean handleCrownBackKeyMenu() {
        if (controllerManager == null) {
            return false;
        }
        if (editingLayout) {
            controllerManager.getElementController().editBack();
            return true;
        }
        if (!prefConfig.enableCrownFeatures) {
            return false;
        }
        switch (crownBackKeyMenuMode) {
            case CROWN_MODE:
            case NO_MENU:
                if (controllerManager != null && prefConfig.enableCrownFeatures
                        && controllerManager.getSuperPagesController() != null) {
                    controllerManager.getSuperPagesController().returnOperation();
                }
                return true;
            case NO_MENU_LOCKED:
                return true;
            default:
                // A Control Deck page is open: Back closes it; the next Back opens the quick menu
                com.limelight.binding.input.advance_setting.superpage.SuperPagesController pages =
                        controllerManager.getSuperPagesController();
                if (pages != null && pages.getPageNow() != pages.getPageNull()) {
                    pages.returnOperation();
                    return true;
                }
                return false;
        }
    }

    /** Opens the Control Deck panel without changing whether Control Deck is enabled. */
    public void openDeckPanel() {
        if (controllerManager == null) {
            try {
                initializeControllerManager();
            } catch (RuntimeException e) {
                LimeLog.severe("Crown failed to start: " + android.util.Log.getStackTraceString(e));
                controllerManager = null;
                Notice.failed(this, "Crown failed to start: " + e);
                return;
            }
        }
        runOnUiThread(() -> {
            if (controllerManager == null || controllerManager.getSuperPagesController() == null) {
                return;
            }
            com.limelight.binding.input.advance_setting.superpage.SuperPagesController pages =
                    controllerManager.getSuperPagesController();
            if (pages.getPageNow() == pages.getPageNull()) {
                pages.returnOperation();
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (takeMenuSwipe(event)) {
            return true;
        }
        if (controllerManager == null || controllerManager.getElementController() == null) {
            boolean handled = super.dispatchTouchEvent(event);
            forgetMenuSwipe(event);
            return handled;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            controllerManager.getElementController().cancelDirectConfigSwitch();
        }
        try {
            return super.dispatchTouchEvent(event);
        } finally {
            forgetMenuSwipe(event);
            // The final UP reaches all old input receivers before a Crown layout is replaced
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                controllerManager.getElementController().finishStreamTouch(action);
            }
        }
    }

    private final com.limelight.ui.StreamMenuSwipeGesture menuSwipe = new com.limelight.ui.StreamMenuSwipeGesture();
    /** The current touch began on the picture, not on a button, the full keyboard or Control Deck. */
    private boolean touchOnStream;

    private boolean editingLayout;
    private boolean grabbedBeforeEditing;

    /** While the layout is edited the mouse, keyboard and gamepad work the editor, and none of it goes to the PC. */
    public void setLayoutEditing(boolean editing) {
        if (editing == editingLayout) return;
        editingLayout = editing;
        hideStreamButtons(editing);
        updatePerformanceOverlay();
        if (editing) {
            grabbedBeforeEditing = grabbedInput;
            if (grabbedInput) setInputGrabState(false);
            // As wide as the screen, it is the next stop from anywhere
            streamContainer.setFocusable(false);
        } else {
            streamContainer.setFocusable(true);
            streamContainer.setFocusableInTouchMode(true);
            streamContainer.requestFocus();
            if (grabbedBeforeEditing) setInputGrabState(true);
        }
    }

    /** The buttons over the stream step aside for a panel that opens where they are. */
    public void hideStreamButtons(boolean hide) {
        for (View button : new View[]{floatingMenuButton, overlayToggleButton}) {
            if (button != null) {
                // Shrunk to nothing it would still take touches
                button.setEnabled(!hide);
                button.setClickable(!hide);
                button.setFocusable(!hide);
                // Their alpha says whether they are in use
                button.animate().scaleX(hide ? 0f : 1f).scaleY(hide ? 0f : 1f).setDuration(180).start();
            }
        }
    }

    public void markTouchOnStream() {
        touchOnStream = true;
    }

    private boolean canSwipeToMenu(MotionEvent event) {
        return prefConfig.enableBackMenu && prefConfig.swipeOpensMenu && !isPanZoomMode && !isOnExternalDisplay()
                && (spinner == null || !spinner.isShowing())
                && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN);
    }

    /**
     * Watches for the swipe up from the lower middle that opens the quick menu. Its start still goes to
     * the PC, since it could be anything; once it is clear, that touch is cancelled there.
     */
    private boolean takeMenuSwipe(MotionEvent event) {
        View window = getWindow().getDecorView();
        com.limelight.ui.StreamMenuSwipeGesture.Decision decision;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchOnStream = false;
                int inset = 0;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && window.getRootWindowInsets() != null) {
                    inset = window.getRootWindowInsets().getSystemGestureInsets().bottom;
                }
                menuSwipe.down(com.limelight.ui.StreamMenuSwipe.INSTANCE.zone(window.getWidth(), window.getHeight(), inset,
                        (int) UiHelper.dpToPx(this, com.limelight.ui.StreamMenuSwipe.MIN_DEAD_EDGE_DP)), event.getX(), event.getY());
                if (!canSwipeToMenu(event)) {
                    menuSwipe.dismiss();
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                decision = menuSwipe.move(event.getX(), event.getY(), window.getHeight());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                decision = menuSwipe.dismiss();
                break;
            default:
                decision = menuSwipe.end();
                break;
        }
        if (decision == com.limelight.ui.StreamMenuSwipeGesture.Decision.CAPTURE) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            if (controllerManager != null && controllerManager.getElementController() != null) {
                controllerManager.getElementController().finishStreamTouch(MotionEvent.ACTION_CANCEL);
            }
            showGameMenu(null);
        }
        return decision != com.limelight.ui.StreamMenuSwipeGesture.Decision.PASS;
    }

    /** After the first touch has been handed out: only one that reached the picture can be the swipe. */
    private void forgetMenuSwipe(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !touchOnStream) {
            menuSwipe.dismiss();
        }
    }

    public void addPerformanceInfoDisplay(PerformanceInfoDisplay display) {
        crownPerformanceInfoDisplays.add(display);
    }

    public void removePerformanceInfoDisplay(PerformanceInfoDisplay display) {
        crownPerformanceInfoDisplays.remove(display);
    }

    /** Crown "touch override" is pan/zoom of the stream: Artemis's own zoom mode. */
    public boolean getisTouchOverrideEnabled() {
        return isPanZoomMode;
    }

    public void setisTouchOverrideEnabled(boolean enabled) {
        // Crown shows its own toast, so switch without toggleZoomMode()'s toast
        isPanZoomMode = enabled;
        zoomPinchActive = false;
        updateZoomButtonAppearance();
    }

    public boolean isMouseMoveOnlyEnabled() {
        return com.limelight.binding.input.touch.RelativeTouchContext.mouseMoveOnly;
    }

    public void toggleMouseMoveOnly() {
        com.limelight.binding.input.touch.RelativeTouchContext.mouseMoveOnly =
                !com.limelight.binding.input.touch.RelativeTouchContext.mouseMoveOnly;
    }

    /** Crown profile: trackpad sensitivity in percent (100 = default). */
    public void updateTouchpadSensitivity(int percent) {
        int value = Math.max(1, Math.min(1000, percent));
        prefConfig.touchPadSensitivity = value;
        prefConfig.touchPadYSensitity = value;
    }

    /** Crown profile: mouse-wheel button repeat speed (1-100). */
    public void updateCrownWheelSpeed(int speed) {
        com.limelight.binding.input.advance_setting.element.ElementController.Companion
                .setMouseScrollRepeatInterval(120 - Math.max(1, Math.min(100, speed)));
    }

    public boolean shouldApplyCrownInputProfile(long profileId) {
        return prefConfig.enableCrownFeatures;
    }

    /**
     * Crown touch-mode switch (only when the user flips it, not on profile load):
     * relative = trackpad (gaming); direct = multi-touch if enhanced touch is on, else normal mouse.
     */
    public void setTouchMode(boolean enableRelativeTouch) {
        applyMouseMode(enableRelativeTouch ? 3 : (prefConfig.enableMultiTouchScreen ? 0 : 1));
    }

    public boolean isCrownTouchTrackpad() {
        return prefConfig.touchscreenTrackpad;
    }

    public boolean isCrownMultiTouch() {
        return prefConfig.enableMultiTouchScreen;
    }

    /** Crown "enhanced touch" = Artemis multi-touch, applies only in direct (non-trackpad) mode. */
    public void setEnhancedTouch(boolean enableEnhancedTouch) {
        if (!prefConfig.touchscreenTrackpad) {
            applyMouseMode(enableEnhancedTouch ? 0 : 1);
        }
    }

    /** Crown keyboard button: Artemis's full on-screen keyboard (Crown's own keyboard pages are not used). */
    public void toggleVirtualKeyboard() {
        toggleFullKeyboard();
    }

    public boolean getHandleMotionEvent(View view, MotionEvent event) {
        return handleMotionEvent(view, event);
    }

    public void showCrownInputDialog(android.app.AlertDialog dialog) {
        if (isFinishing() || isDestroyed() || crownInputDialog != null) {
            return;
        }
        dialog.setOnDismissListener(d -> {
            if (crownInputDialog == dialog) {
                crownInputDialog = null;
            }
        });
        try {
            dialog.show();
        } catch (android.view.WindowManager.BadTokenException e) {
            return;
        }
        crownInputDialog = dialog;
    }
}
