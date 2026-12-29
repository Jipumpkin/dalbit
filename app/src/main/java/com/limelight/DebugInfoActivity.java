package com.limelight;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.hardware.Sensor;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.limelight.ui.status.Notice;
import com.limelight.ui.settings.DebugInfoActions;
import com.limelight.ui.settings.DebugInfoModel;
import com.limelight.ui.settings.DebugInfoScreenKt;
import com.limelight.ui.settings.GamepadInfo;
import com.limelight.ui.settings.InfoRow;
import com.limelight.utils.DeviceUtils;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;

public class DebugInfoActivity extends AppCompatActivity implements DebugInfoActions {
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(com.limelight.ui.UiScale.wrap(this, newBase));
    }

    private final DebugInfoModel model = new DebugInfoModel();
    private Vibrator vibrator;
    /** The gamepads in {@link DebugInfoModel#getGamepads()}, in the same order. */
    private final List<InputDevice> ids = new ArrayList<>();
    private Vibrator vibratorOnline;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiHelper.setLocale(this);

        vibrator = (Vibrator) this.getSystemService(VIBRATOR_SERVICE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        List<InfoRow> device = new ArrayList<>();
        device.add(new InfoRow(getString(R.string.debug_info_android_version), DeviceUtils.getSDKVersionName()));
        device.add(new InfoRow(getString(R.string.debug_info_api_version), String.valueOf(Build.VERSION.SDK_INT)));
        device.add(new InfoRow(getString(R.string.debug_info_kernel_version), String.valueOf(System.getProperty("os.version"))));
        device.add(new InfoRow(getString(R.string.debug_info_brand_model), DeviceUtils.getManufacturer() + " - " + DeviceUtils.getModel()));
        model.setDevice(device);

        model.setMotor(getString(vibrator.hasVibrator() ? R.string.debug_info_has_vibration_motor : R.string.debug_info_no_vibration_motor));

        DebugInfoScreenKt.showDebugInfoScreen(this, model, this);
        UiHelper.notifyNewComposeRoot(this);
    }

    @Override
    public void vibrateDevice(boolean continuous) {
        if (continuous) {
            rumble(vibrator);
        } else {
            vibrator.vibrate(1000);
        }
    }

    @Override
    public boolean hasGamepads() {
        if (ids.isEmpty()) {
            Notice.failed(this, R.string.debug_info_no_gamepad_detected);
            return false;
        }
        return true;
    }

    @Override
    public boolean hasMotor(int gamepad) {
        if (!ids.get(gamepad).getVibrator().hasVibrator()) {
            Notice.failed(this, R.string.debug_info_no_vibrator);
            return false;
        }
        return true;
    }

    @Override
    public void vibrateGamepad(int gamepad, boolean continuous) {
        if (continuous) {
            stopVibration();
            vibratorOnline = ids.get(gamepad).getVibrator();
            rumble(vibratorOnline);
        } else {
            ids.get(gamepad).getVibrator().vibrate(1000);
        }
    }

    @Override
    public void stopVibration() {
        if (vibratorOnline != null) {
            vibratorOnline.cancel();
        }
        if (vibrator != null) {
            vibrator.cancel();
        }
    }

    private void rumble(Vibrator vibrator) {
        int amplitude = model.getAmplitude();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{1000}, new int[]{amplitude}, 0));
        } else {
            long pwmPeriod = 20;
            long onTime = (long) ((amplitude / 255.0) * pwmPeriod);
            long offTime = pwmPeriod - onTime;
            AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .build();
            vibrator.vibrate(new long[]{0, onTime, offTime}, 0, audioAttributes);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (vibratorOnline != null) {
            vibratorOnline.cancel();
        }
    }

    @Override
    public void refreshGamepads() {
        ids.clear();
        List<GamepadInfo> gamepads = new ArrayList<>();
        for (int deviceId : InputDevice.getDeviceIds()) {
            InputDevice dev = InputDevice.getDevice(deviceId);
            // Null when it was unplugged just now
            if (dev != null && isGamepad(dev)) {
                ids.add(dev);
                gamepads.add(describe(dev));
            }
        }
        model.setGamepads(gamepads);
    }

    @Override
    public void copyAll() {
        String text = DebugInfoScreenKt.debugInfoText(model.getDevice(), getString(R.string.debug_info_number_of_gamepads), model.getGamepads());
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.title_debug_info), text));
        // From Android 13 on the system shows what was copied
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Notice.done(this, R.string.debug_info_copied);
        }
    }

    private GamepadInfo describe(InputDevice dev) {
        String sensors;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sensors = "";
            if (dev.getSensorManager().getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) {
                sensors += getString(R.string.debug_info_accelerometer);
            }
            if (dev.getSensorManager().getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) {
                sensors += getString(R.string.debug_info_gyroscope);
            }
            if (sensors.isEmpty()) {
                sensors = getString(R.string.debug_info_no_relevant_driver);
            }
        } else {
            sensors = getString(R.string.debug_info_no_api_below_android12);
        }

        List<InfoRow> rows = new ArrayList<>();
        rows.add(new InfoRow(getString(R.string.debug_info_name), dev.getName()));
        rows.add(new InfoRow(getString(R.string.debug_info_sensors), sensors));
        rows.add(new InfoRow(getString(R.string.debug_info_vid_pid), dev.getVendorId() + "_" + dev.getProductId()
                + "  [" + String.format("%04x", dev.getVendorId()) + "_" + String.format("%04x", dev.getProductId()) + "]"));
        rows.add(new InfoRow(getString(R.string.debug_info_vibration),
                getString(dev.getVibrator().hasVibrator() ? R.string.debug_info_supported : R.string.debug_info_not_supported)));
        return new GamepadInfo(dev.getName(), rows, new InfoRow(getString(R.string.debug_info_details), "").getLabel(), dev.toString().trim());
    }

    private static boolean isGamepad(InputDevice dev) {
        int sources = dev.getSources();
        return ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                && getMotionRangeForJoystickAxis(dev, MotionEvent.AXIS_X) != null
                && getMotionRangeForJoystickAxis(dev, MotionEvent.AXIS_Y) != null;
    }

    private static InputDevice.MotionRange getMotionRangeForJoystickAxis(InputDevice dev, int axis) {
        InputDevice.MotionRange range;

        // First get the axis for SOURCE_JOYSTICK
        range = dev.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK);
        if (range == null) {
            // Now try the axis for SOURCE_GAMEPAD
            range = dev.getMotionRange(axis, InputDevice.SOURCE_GAMEPAD);
        }

        return range;
    }
}
