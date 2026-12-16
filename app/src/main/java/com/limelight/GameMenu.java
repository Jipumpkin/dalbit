package com.limelight;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.utils.KeyConfigHelper;
import com.limelight.utils.KeyMapper;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Provide options for ongoing Game Stream.
 * <p>
 * Shown on back action in game activity.
 */
public class GameMenu implements Game.GameMenuCallbacks {

    public static final long KEY_UP_DELAY = 25;
    private static final long TEST_GAME_FOCUS_DELAY = 10;

    public static final String PREF_NAME = "specialPrefs"; // SharedPreferences的名称

    public static final String KEY_NAME = "special_key"; // 要保存的键名称

    public static class MenuOption {
        private final String label;
        private final boolean withGameFocus;
        private final Runnable runnable;
        // Shown under its own heading at the bottom of the pop-up
        private String section;
        private boolean highlight;
        private int tone = com.limelight.ui.DeckDialog.TONE_NORMAL;
        private int icon;
        private Boolean toggleOn;
        private com.limelight.ui.DeckDialog.ToggleListener onToggle;
        private com.limelight.ui.DeckDialog.StatusText toggleStatus;

        public MenuOption(String label, boolean withGameFocus, Runnable runnable) {
            this.label = label;
            this.withGameFocus = withGameFocus;
            this.runnable = runnable;
        }

        public MenuOption inSection(String section) {
            this.section = section;
            return this;
        }

        public MenuOption withTone(int tone) {
            this.tone = tone;
            return this;
        }

        public MenuOption withIcon(int icon) {
            this.icon = icon;
            return this;
        }

        /** An on/off switch beside a highlighted button. */
        public MenuOption withToggle(boolean on, com.limelight.ui.DeckDialog.ToggleListener onToggle,
                                     com.limelight.ui.DeckDialog.StatusText status) {
            this.toggleOn = on;
            this.onToggle = onToggle;
            this.toggleStatus = status;
            return this;
        }

        private boolean enabled = true;
        private String info;

        /** An ⓘ at the row's end that shows [info]. */
        public MenuOption withInfo(String info) {
            this.info = info;
            return this;
        }

        /** Dimmed and inactive. */
        public MenuOption disabled() {
            this.enabled = false;
            return this;
        }

        public MenuOption highlighted() {
            this.highlight = true;
            return this;
        }

        public MenuOption(String label, Runnable runnable) {
            this(label, false, runnable);
        }
    }

    private final Game game;
    private final Context dialogScreenContext;

    private android.app.Dialog currentDialog;

    public GameMenu(Game game, Context dialogScreenContext) {
        this.game = game;
        this.dialogScreenContext = dialogScreenContext;
    }

    public GameMenu(Game game) {
        this.game = game;
        this.dialogScreenContext = game;
    }

    private String getString(int id) {
        return game.getResources().getString(id);
    }


    private void sendKeys(short[] keys) {
        game.sendKeys(keys);
    }

    private void runWithGameFocus(Runnable runnable) {
        // Ensure that the Game activity is still active (not finished)
        if (game.isFinishing()) {
            return;
        }
        // Check if the game window has focus again, if not try again after delay
        if (!game.hasWindowFocus() && dialogScreenContext instanceof Game) {
            new Handler().postDelayed(() -> runWithGameFocus(runnable), TEST_GAME_FOCUS_DELAY);
            return;
        }
        // Game Activity has focus, run runnable
        runnable.run();
    }

    private void run(MenuOption option) {
        if (option.runnable == null) {
            return;
        }

        if (option.withGameFocus) {
            runWithGameFocus(option.runnable);
        } else {
            option.runnable.run();
        }
    }

    private GameInputDevice lastDevice;

    private void showMenuDialog(String title, MenuOption[] options) {
        showMenuDialog(title, options, null, null);
    }

    /** A sub-page: [backTitle] names the parent menu that "‹ back" reopens. */
    private void showMenuDialog(String title, MenuOption[] options, String backTitle, Runnable back) {
        // Control Deck style pop-up (white panel, violet accent)
        List<com.limelight.ui.DeckDialog.Item> items = new ArrayList<>();
        for (MenuOption option : options) {
            com.limelight.ui.DeckDialog.Item item = new com.limelight.ui.DeckDialog.Item(option.label,
                    option.runnable == null ? null : () -> run(option), option.section, option.highlight, option.tone, option.icon);
            item.setEnabled(option.enabled);
            item.setInfo(option.info);
            if (option.onToggle != null) {
                item.setToggleOn(option.toggleOn);
                item.setOnToggle(option.onToggle);
                item.setToggleStatus(option.toggleStatus);
            }
            items.add(item);
        }
        if (currentDialog != null) {
            currentDialog.dismiss();
        }
        currentDialog = com.limelight.ui.DeckDialog.list(dialogScreenContext, title, items, this::hideMenu,
                backTitle, back);
        currentDialog.show();
    }

    /** "Mouse: Trackpad": the mode in use, so it reads without opening the picker. */
    private String mouseModeLabel() {
        int mode = game.getCurrentMouseMode();
        String[] names = game.getResources().getStringArray(R.array.mouse_mode_short_names);
        if (mode < 0 || mode >= names.length) {
            return getString(R.string.game_menu_select_mouse_mode);
        }
        return game.getString(R.string.mouse_mode_menu_label, names[mode]);
    }

    private void backToQuickMenu() {
        showMenu(lastDevice);
    }

    private void showSpecialKeysMenu() {
        List<MenuOption> options = new ArrayList<>();
        options.add(new MenuOption(getString(R.string.game_menu_task_manager), true,
                () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE}))
                .withIcon(R.drawable.deck_ic_task));

        if(!PreferenceConfiguration.readPreferences(game).disableDefaultExtraKeys){
            options.add(new MenuOption(getString(R.string.game_menu_send_keys_esc),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_ESCAPE})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_f11),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_F11})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_alt_f4),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_F4})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_alt_enter),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_RETURN})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_ctrl_v),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_V})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_win),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_win_d),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_D})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_win_g),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_G})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_ctrl_alt_tab),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_TAB})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_shift_tab),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_TAB})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_win_shift_left),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_LEFT})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_ctrl_alt_shift_f1),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F1})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_ctrl_alt_shift_f12),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL,KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F12})));

            options.add(new MenuOption(getString(R.string.game_menu_send_keys_alt_b),
                    () -> sendKeys(new short[]{KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_B})));
        }

        // Import custom shortcuts
        SharedPreferences preferences = game.getSharedPreferences(PREF_NAME, Activity.MODE_PRIVATE);
        String value = preferences.getString(KEY_NAME,"");

        if(!TextUtils.isEmpty(value)){
            try {
                KeyConfigHelper.ShortcutFile shortcutFile = KeyConfigHelper.parseShortcutFile(value);
                if (shortcutFile != null && shortcutFile.data != null && !shortcutFile.data.isEmpty()) {
                    List<KeyConfigHelper.Shortcut> data = shortcutFile.data;
                    for (KeyConfigHelper.Shortcut sc : data) {
                        List<String> keys = sc.keys;
                        short[] keyCodes = new short[keys.size()];

                        for (int i = 0; i < keys.size(); i++) {
                            String code = keys.get(i);
                            int keycode;

                            if (code.startsWith("0x")) {               // literal hex value
                                keycode = Integer.parseInt(code.substring(2), 16);
                            } else if (code.startsWith("VK_")) {       // symbolic constant in KeyMapper
                                Field field = KeyMapper.class.getDeclaredField(code);
                                keycode = field.getInt(null);
                            } else {                                   // unsupported
                                throw new IllegalArgumentException("Unknown key code: " + code);
                            }
                            keyCodes[i] = (short) keycode;
                        }

                        // Whatever MenuOption looks like in your project
                        MenuOption option = new MenuOption(sc.name, () -> sendKeys(keyCodes));
                        options.add(option);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(game,getString(R.string.wrong_import_format),Toast.LENGTH_SHORT).show();
            }
        }
        // Every key row gets the key mark, like the icons in the quick and advanced menus
        for (MenuOption option : options) {
            if (option.icon == 0) {
                option.withIcon(R.drawable.phc_key);
            }
        }
        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));

        showMenuDialog(getString(R.string.game_menu_send_keys), options.toArray(new MenuOption[options.size()]),
                getString(R.string.quick_menu_title), this::backToQuickMenu);
    }

    private void showAdvancedMenu(GameInputDevice device) {
        List<MenuOption> options = new ArrayList<>();
        String input = getString(R.string.menu_section_input);
        String display = getString(R.string.menu_section_display);
        String pc = getString(R.string.menu_section_pc);

        options.add(new MenuOption(getString(R.string.gyro_menu_title), () -> {
            hideMenu();
            showGyroMenu();
        }).withIcon(R.drawable.deck_ic_gyro).inSection(input));
        options.add(touchSensitivityOption().inSection(input));
        if (device != null) {
            for (MenuOption option : device.getGameMenuOptions()) {
                options.add(option.inSection(input));
            }
        }

        options.add(new MenuOption(getString(R.string.game_menu_toggle_hud), true, game::toggleHUD)
                .withIcon(R.drawable.phc_info).inSection(display));
        options.add(new MenuOption(getString(R.string.game_menu_toggle_floating_button), true, game::toggleFloatingButtonVisibility)
                .withIcon(R.drawable.ic_floating_menu).inSection(display));
        if (dialogScreenContext == game) {
            options.add(new MenuOption(getString(R.string.game_menu_rotate_screen), true, game::rotateScreen)
                    .withIcon(R.drawable.deck_ic_rotate).inSection(display));
        }

        options.add(serverCmdOption().inSection(pc));

        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));
        showMenuDialog(getString(R.string.game_menu_advanced), options.toArray(new MenuOption[options.size()]),
                getString(R.string.quick_menu_title), this::backToQuickMenu);
    }

    /**
     * Touch sensitivity, by mouse mode: multi-touch switches its camera sensitivity on and off,
     * the trackpad modes open the cursor speed slider, the others show it dimmed.
     */
    private MenuOption touchSensitivityOption() {
        int mode = game.getCurrentMouseMode();
        if (mode == 0) {
            return new MenuOption(getString(game.isTouchSensitivityOn()
                    ? R.string.touch_sens_menu_multitouch_on : R.string.touch_sens_menu_multitouch_off),
                    true, game::switchTouchSensitivity).withIcon(R.drawable.phc_hand_tap)
                    .withInfo(game.getString(R.string.touch_sens_multitouch_info,
                            game.getPrefConfig().touchSensitivityX, game.getPrefConfig().touchSensitivityY));
        }
        if (mode == 2 || mode == 3) {
            return new MenuOption(getString(R.string.touch_sens_menu_trackpad), () -> {
                hideMenu();
                showTrackpadSpeedDialog();
            }).withIcon(R.drawable.phc_hand_tap);
        }
        return new MenuOption(getString(R.string.touch_sens_menu_unavailable), () -> { })
                .withIcon(R.drawable.phc_hand_tap).disabled();
    }

    /** Five-step slider over the trackpad speeds set in the settings; applies as it moves. */
    private void showTrackpadSpeedDialog() {
        PreferenceConfiguration prefs = game.getPrefConfig();
        final int[] steps = prefs.trackpadSpeedSteps;
        final float ratio = prefs.touchPadSensitivity > 0
                ? (float) prefs.touchPadYSensitity / prefs.touchPadSensitivity : 1f;
        int start = 0;
        for (int i = 1; i < steps.length; i++) {
            if (Math.abs(steps[i] - prefs.touchPadSensitivity) < Math.abs(steps[start] - prefs.touchPadSensitivity)) {
                start = i;
            }
        }
        Context ctx = com.limelight.ui.DeckScale.INSTANCE.context(dialogScreenContext);
        float d = ctx.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout root = new android.widget.LinearLayout(ctx);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.TextView value = new android.widget.TextView(ctx);
        value.setTextSize(22f);
        value.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        value.setGravity(android.view.Gravity.CENTER);
        value.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.crown_text_primary));
        root.addView(value);
        android.widget.SeekBar bar = new android.widget.SeekBar(ctx);
        bar.setMax(steps.length - 1);
        bar.setProgress(start);
        root.addView(bar, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.LinearLayout marks = new android.widget.LinearLayout(ctx);
        for (int i = 0; i < steps.length; i++) {
            android.widget.TextView mark = new android.widget.TextView(ctx);
            mark.setText(String.valueOf(steps[i]));
            mark.setTextSize(12f);
            mark.setGravity(i == 0 ? android.view.Gravity.START
                    : i == steps.length - 1 ? android.view.Gravity.END : android.view.Gravity.CENTER);
            mark.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.crown_text_secondary));
            // End cells are half width so each number sits under its slider stop
            float weight = i == 0 || i == steps.length - 1 ? 0.5f : 1f;
            marks.addView(mark, new android.widget.LinearLayout.LayoutParams(0,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        }
        marks.setPadding((int) (8 * d), 0, (int) (8 * d), 0);
        root.addView(marks);
        android.widget.LinearLayout ends = new android.widget.LinearLayout(ctx);
        int[] endLabels = {R.string.trackpad_speed_slow, R.string.trackpad_speed_fast};
        for (int i = 0; i < 2; i++) {
            android.widget.TextView end = new android.widget.TextView(ctx);
            end.setText(getString(endLabels[i]));
            end.setTextSize(12f);
            end.setGravity(i == 0 ? android.view.Gravity.START : android.view.Gravity.END);
            end.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.crown_text_secondary));
            ends.addView(end, new android.widget.LinearLayout.LayoutParams(0,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        ends.setPadding((int) (8 * d), (int) (2 * d), (int) (8 * d), 0);
        root.addView(ends);

        Runnable apply = () -> {
            int x = steps[bar.getProgress()];
            int y = Math.max(PreferenceConfiguration.TRACKPAD_SPEED_MIN,
                    Math.min(PreferenceConfiguration.TRACKPAD_SPEED_MAX, Math.round(x * ratio)));
            value.setText(game.getString(R.string.trackpad_speed_value, bar.getProgress() + 1, x));
            game.setTrackpadSpeed(x, y);
        };
        value.setText(game.getString(R.string.trackpad_speed_value, start + 1, steps[start]));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) apply.run();
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) { }
        });
        if (currentDialog != null) {
            currentDialog.dismiss();
        }
        currentDialog = com.limelight.ui.DeckDialog.custom(dialogScreenContext, getString(R.string.touch_sens_menu_trackpad), root,
                java.util.Collections.singletonList(new com.limelight.ui.DeckDialog.Button(
                        getString(R.string.game_menu_close), true, null)),
                null);
        currentDialog.show();
    }

    private MenuOption serverCmdOption() {
        return new MenuOption(getString(R.string.game_menu_server_cmd), true,
                () -> {
                    ArrayList<String> serverCmds = game.getServerCmds();
                    if (serverCmds.isEmpty()) {
                        com.limelight.ui.DeckDialog.confirm(dialogScreenContext,
                                getString(R.string.game_dialog_title_server_cmd_empty),
                                getString(R.string.game_dialog_message_server_cmd_empty),
                                java.util.Collections.singletonList(new com.limelight.ui.DeckDialog.Button(
                                        game.getString(android.R.string.ok), true, null)),
                                null).show();
                    } else {
                        hideMenu();
                        this.showServerCmd(serverCmds);
                    }
                }).withIcon(R.drawable.deck_ic_terminal);
    }

    private void showServerCmd(ArrayList<String> serverCmds) {
        List<MenuOption> options = new ArrayList<>();

        AtomicInteger index = new AtomicInteger(0);
        for (String str : serverCmds) {
            final int finalI = index.getAndIncrement();
            options.add(new MenuOption("> " + str, true, () -> game.sendExecServerCmd(finalI)));
        };

        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));

        showMenuDialog(getString(R.string.game_menu_server_cmd), options.toArray(new MenuOption[options.size()]),
                getString(R.string.quick_menu_title), this::backToQuickMenu);
    }

    public void showMenu(GameInputDevice device) {
        lastDevice = device;
        List<MenuOption> options = new ArrayList<>();

        options.add(new MenuOption(getString(R.string.game_menu_disconnect), game::disconnect).withIcon(R.drawable.phc_action_disconnect)
                .withTone(com.limelight.ui.DeckDialog.TONE_WARNING));

        options.add(new MenuOption(getString(R.string.game_menu_quit_session), game::quit).withIcon(R.drawable.ic_pc_power)
                .withTone(com.limelight.ui.DeckDialog.TONE_DANGER));

        options.add(new MenuOption(getString(R.string.game_menu_quit_and_sleep), game::quitAndSleep).withIcon(R.drawable.ic_pc_sleep)
                .withTone(com.limelight.ui.DeckDialog.TONE_DANGER));

        // Two to a line on phones: mouse | zoom, keyboard | full keyboard, clipboard out | in, keys | advanced
        if (game.allowChangeMouseMode) {
            options.add(new MenuOption(mouseModeLabel(), true, () -> game.selectMouseMode(dialogScreenContext))
                    .withIcon(R.drawable.deck_ic_mouse));
        } else if (dialogScreenContext == game) {
            options.add(new MenuOption(getString(R.string.game_menu_rotate_screen), true,
                    game::rotateScreen).withIcon(R.drawable.deck_ic_rotate));
        }

        options.add(new MenuOption(getString(game.isZoomModeEnabled() ? R.string.game_menu_disable_zoom_mode : R.string.game_menu_enable_zoom_mode), true,
                game::toggleZoomMode).withIcon(R.drawable.ic_zoom_toggle));

        options.add(new MenuOption(getString(R.string.game_menu_toggle_keyboard), true,
                game::toggleKeyboard).withIcon(R.drawable.ic_android_keyboard));

        options.add(new MenuOption(getString(R.string.game_menu_toggle_virtual_keyboard_model), true,
                game::toggleFullKeyboard).withIcon(R.drawable.ic_fullscreen_keyboard));

        options.add(new MenuOption(getString(R.string.game_menu_upload_clipboard), true,
                () -> game.sendClipboard(true)).withIcon(R.drawable.deck_ic_clipboard_up));

        options.add(new MenuOption(getString(R.string.game_menu_fetch_clipboard), true,
                () -> game.getClipboard(0)).withIcon(R.drawable.deck_ic_clipboard_down));

        options.add(new MenuOption(getString(R.string.game_menu_send_keys), () -> {
            hideMenu();
            showSpecialKeysMenu();
        }).withIcon(R.drawable.phc_key));

        options.add(new MenuOption(getString(R.string.game_menu_advanced), true,
                () -> showAdvancedMenu(device)).withIcon(R.drawable.ic_advanced_settings));

        // Control Deck: one highlighted button to its panel at the bottom
        options.add(new MenuOption(getString(R.string.game_menu_crown_function_title), game::openDeckPanel)
                .highlighted()
                // The button's colour and status line show the change; no toast
                .withToggle(game.isCrownFeatureEnabled(), game::setCrownFeatureEnabled, this::deckStatusLine));

        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));

        showMenuDialog(getString(R.string.quick_menu_title), options.toArray(new MenuOption[options.size()]));
        // The settings preset of this stream, at the end of the title row (when there are presets)
        if (currentDialog != null && !com.limelight.profiles.ProfilesManager.getInstance().getUsageProfiles().isEmpty()) {
            com.limelight.ui.DeckDialog.addHeaderChip(currentDialog, settingsPresetLabel(), R.drawable.ic_settings,
                    this::showSettingsPresetPicker);
        }
    }

    /** "Settings preset: Desktop": the preset of this stream. */
    private String settingsPresetLabel() {
        com.limelight.profiles.SettingsProfile p = com.limelight.profiles.ProfilesManager.getInstance().getPresetInUse();
        return game.getString(R.string.game_menu_settings_preset_chip,
                p != null ? p.getName() : game.getString(R.string.app_preset_none));
    }

    /** Picks another settings preset for this stream; back to the quick menu after. */
    private void showSettingsPresetPicker() {
        com.limelight.profiles.ProfilesManager mgr = com.limelight.profiles.ProfilesManager.getInstance();
        com.limelight.profiles.SettingsProfile current = mgr.getPresetInUse();
        List<com.limelight.ui.DeckDialog.Item> items = new ArrayList<>();
        List<com.limelight.profiles.SettingsProfile> choices = new ArrayList<>(mgr.getUsageProfiles());
        choices.add(null);
        for (com.limelight.profiles.SettingsProfile p : choices) {
            com.limelight.ui.DeckDialog.Item item = new com.limelight.ui.DeckDialog.Item(
                    p != null ? p.getName() : game.getString(R.string.app_preset_none), () -> {
                        game.switchSettingsPreset(p);
                        backToQuickMenu();
                    }, null, false, com.limelight.ui.DeckDialog.TONE_NORMAL, R.drawable.ic_settings);
            item.setSelected(p == current);
            items.add(item);
        }
        items.add(new com.limelight.ui.DeckDialog.Item(getString(R.string.game_menu_close), null, null,
                false, com.limelight.ui.DeckDialog.TONE_NORMAL, R.drawable.phc_action_close));
        if (currentDialog != null) {
            currentDialog.dismiss();
        }
        currentDialog = com.limelight.ui.DeckDialog.list(dialogScreenContext, getString(R.string.profiles_kind_preset),
                items, this::hideMenu, getString(R.string.quick_menu_title), this::backToQuickMenu);
        currentDialog.show();
    }

    /** "On · profile" or "Off" under the Control Deck button. */
    private String deckStatusLine(boolean on) {
        if (!on) {
            return getString(R.string.deck_menu_status_off);
        }
        com.limelight.binding.input.advance_setting.ControllerManager cm = game.controllerManager;
        if (cm != null && cm.getPageConfigController() != null) {
            try {
                return game.getString(R.string.deck_menu_status_on_profile,
                        cm.getPageConfigController().getCurrentConfigName());
            } catch (RuntimeException ignored) {
                // No profile read yet: just say it is on
            }
        }
        return getString(R.string.deck_menu_status_on);
    }

    /** The Control Deck (Crown touch controls from Moonlight V+) page of the game menu. */
    public void showCrownMenu() {
        List<MenuOption> options = buildDeckOptions(true);
        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));
        showMenuDialog(getString(R.string.game_menu_crown_function_title), options.toArray(new MenuOption[0]),
                getString(R.string.quick_menu_title), this::backToQuickMenu);
    }

    /**
     * Control Deck actions. The quick menu's section shows the everyday ones and a row
     * to the full page; [full] is that page.
     */
    private List<MenuOption> buildDeckOptions(boolean full) {
        List<MenuOption> options = new ArrayList<>();
        com.limelight.binding.input.advance_setting.ControllerManager cm = game.controllerManager;
        boolean enabled = game.isCrownFeatureEnabled() && cm != null;

        if (!enabled) {
            options.add(new MenuOption(getString(R.string.deck_menu_enable), () -> {
                game.setCrownFeatureEnabled(true);
                Toast.makeText(game, R.string.crown_mode_crown, Toast.LENGTH_SHORT).show();
            }));
        } else {
            options.add(new MenuOption(getString(R.string.game_menu_edit_mode), () -> {
                game.setcurrentBackKeyMenu(Game.BackKeyMenuMode.NO_MENU);
                if (cm.getElementController() != null) {
                    cm.getElementController().enterEditMode(() -> {
                        game.reopenCrownGameMenu();
                        return kotlin.Unit.INSTANCE;
                    });
                }
                if (cm.getSuperPagesController() != null
                        && cm.getSuperPagesController().getPageNow() == cm.getSuperPagesController().getPageNull()) {
                    cm.getSuperPagesController().returnOperation();
                }
            }));
            options.add(new MenuOption(getString(R.string.game_menu_configure_settings), () -> {
                game.setcurrentBackKeyMenu(Game.BackKeyMenuMode.NO_MENU_LOCKED);
                if (cm.getPageConfigController() != null) {
                    cm.getPageConfigController().open();
                }
            }));
            options.add(new MenuOption(getString(game.areCrownElementsVisible()
                    ? R.string.deck_menu_hide_buttons : R.string.deck_menu_show_buttons),
                    game::toggleCrownElementsVisibility));
            if (!full) {
                options.add(new MenuOption(getString(R.string.deck_menu_more), this::showCrownMenu));
                return options;
            }
            if (cm.getPageConfigController() != null) {
                boolean touch = cm.getPageConfigController().isTouchEnabled();
                options.add(new MenuOption(getString(touch ? R.string.deck_menu_touch_on : R.string.deck_menu_touch_off), () -> {
                    boolean now = cm.getPageConfigController().toggleTouchEnabled();
                    Toast.makeText(game, now ? R.string.toast_touch_enabled : R.string.toast_touch_disabled,
                            Toast.LENGTH_SHORT).show();
                }));
            }
            options.add(new MenuOption(getString(game.isBackOpensDeckPanel()
                    ? R.string.deck_menu_back_panel_on : R.string.deck_menu_back_panel_off),
                    game::toggleBackKeyMenuType));
            options.add(new MenuOption(getString(R.string.deck_menu_disable), () -> {
                game.setCrownFeatureEnabled(false);
                Toast.makeText(game, R.string.crown_mode_normal, Toast.LENGTH_SHORT).show();
            }));
        }
        return options;
    }

    private static String gyroModeLabel(Game game, com.limelight.binding.input.GyroAssistant.Mode mode) {
        switch (mode) {
            case RIGHT_STICK: return game.getString(R.string.gyro_mode_right_stick);
            case MOUSE: return game.getString(R.string.gyro_mode_mouse);
            default: return game.getString(R.string.gyro_mode_off);
        }
    }

    private static String gyroActivationLabel(Game game, com.limelight.binding.input.GyroAssistant.Activation activation) {
        switch (activation) {
            case ALWAYS: return game.getString(R.string.gyro_activation_always);
            case RIGHT_TRIGGER: return game.getString(R.string.gyro_activation_right_trigger);
            default: return game.getString(R.string.gyro_activation_left_trigger);
        }
    }

    /** Gyro aiming (from Moonlight V+): the phone's tilt moves the right stick or the mouse. */
    public void showGyroMenu() {
        com.limelight.binding.input.GyroAssistant gyro = game.getControllerHandler() != null
                ? game.getControllerHandler().getGyroAssistant() : null;
        if (gyro == null) {
            return;
        }
        if (!gyro.getHasGyroscope()) {
            Toast.makeText(game, R.string.gyro_no_sensor, Toast.LENGTH_LONG).show();
            return;
        }

        List<MenuOption> options = new ArrayList<>();
        options.add(new MenuOption(game.getString(R.string.gyro_menu_mode, gyroModeLabel(game, gyro.getMode())), () -> {
            List<MenuOption> modes = new ArrayList<>();
            for (com.limelight.binding.input.GyroAssistant.Mode mode : com.limelight.binding.input.GyroAssistant.Mode.values()) {
                String label = (mode == gyro.getMode() ? "\u2713 " : "    ") + gyroModeLabel(game, mode);
                modes.add(new MenuOption(label, () -> {
                    gyro.setMode(mode);
                    showGyroMenu();
                }));
            }
            showMenuDialog(getString(R.string.gyro_menu_title), modes.toArray(new MenuOption[0]),
                    getString(R.string.gyro_menu_title), this::showGyroMenu);
        }).withIcon(R.drawable.deck_ic_gyro));
        options.add(new MenuOption(game.getString(R.string.gyro_menu_activation, gyroActivationLabel(game, gyro.getActivation())), () -> {
            List<MenuOption> items = new ArrayList<>();
            for (com.limelight.binding.input.GyroAssistant.Activation a : com.limelight.binding.input.GyroAssistant.Activation.values()) {
                String label = (a == gyro.getActivation() ? "\u2713 " : "    ") + gyroActivationLabel(game, a);
                items.add(new MenuOption(label, () -> {
                    gyro.setActivation(a);
                    showGyroMenu();
                }));
            }
            showMenuDialog(getString(R.string.gyro_activation_method), items.toArray(new MenuOption[0]),
                    getString(R.string.gyro_menu_title), this::showGyroMenu);
        }).withIcon(R.drawable.phc_hand_tap));
        options.add(new MenuOption(game.getString(R.string.gyro_sensitivity_format, gyro.getSensitivity()),
                () -> showGyroSensitivityDialog(gyro)).withIcon(R.drawable.phc_settings));
        options.add(new MenuOption(getString(gyro.getInvertX() ? R.string.gyro_invert_x_on : R.string.gyro_invert_x_off), () -> {
            gyro.setInvertX(!gyro.getInvertX());
            showGyroMenu();
        }).withIcon(R.drawable.deck_ic_rotate));
        options.add(new MenuOption(getString(gyro.getInvertY() ? R.string.gyro_invert_y_on : R.string.gyro_invert_y_off), () -> {
            gyro.setInvertY(!gyro.getInvertY());
            showGyroMenu();
        }).withIcon(R.drawable.deck_ic_rotate));
        options.add(new MenuOption(getString(R.string.game_menu_close), null).withIcon(R.drawable.phc_action_close));
        showMenuDialog(getString(R.string.gyro_menu_title), options.toArray(new MenuOption[0]),
                getString(R.string.quick_menu_title), this::backToQuickMenu);
    }

    private void showGyroSensitivityDialog(com.limelight.binding.input.GyroAssistant gyro) {
        Context themedContext = new ContextThemeWrapper(dialogScreenContext, game.getApplicationInfo().theme);
        float density = game.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout layout = new android.widget.LinearLayout(themedContext);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * density);
        layout.setPadding(pad, pad / 2, pad, 0);
        android.widget.TextView value = new android.widget.TextView(themedContext);
        value.setTextColor(androidx.core.content.ContextCompat.getColor(game, R.color.crown_text_primary));
        android.widget.SeekBar bar = new android.widget.SeekBar(themedContext);
        // 0.5x .. 10.0x in 0.1 steps
        bar.setMax(95);
        bar.setProgress(Math.round(gyro.getSensitivity() * 10) - 5);
        value.setText(game.getString(R.string.gyro_sensitivity_format, gyro.getSensitivity()));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                gyro.setSensitivity((progress + 5) / 10f);
                value.setText(game.getString(R.string.gyro_sensitivity_format, gyro.getSensitivity()));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
        });
        layout.addView(value);
        layout.addView(bar);
        if (currentDialog != null) {
            currentDialog.dismiss();
        }
        currentDialog = com.limelight.ui.DeckDialog.custom(dialogScreenContext,
                game.getString(R.string.gyro_sensitivity), layout,
                java.util.Collections.singletonList(new com.limelight.ui.DeckDialog.Button(
                        game.getString(android.R.string.ok), true, this::showGyroMenu)),
                this::showGyroMenu);
        currentDialog.show();
    }

    @Override
    public void hideMenu() {
        if (currentDialog != null && currentDialog.isShowing()) {
            currentDialog.dismiss();
        }
        currentDialog = null;
    }

    @Override
    public boolean isMenuOpen() {
        return currentDialog != null && currentDialog.isShowing();
    }
}
