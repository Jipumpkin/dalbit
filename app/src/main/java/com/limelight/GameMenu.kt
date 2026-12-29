// Pages after ui-prototype/build/src (Overlay, Advanced, SendKeys, MouseMode, Gyro, ServerCmd, QuitConfirm);
// what they offer is Artemis' game menu.
package com.limelight

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.limelight.ui.status.Notice
import com.limelight.binding.input.GameInputDevice
import com.limelight.binding.input.GyroAssistant
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.ui.AndroidKeyboard
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.DockExit
import com.limelight.ui.tint.DockGlass
import com.limelight.ui.tint.DockTile
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintGround
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.TintWindow
import com.limelight.ui.tint.YieldLine
import com.limelight.ui.tint.tintSlider
import com.limelight.utils.HelpLauncher
import com.limelight.utils.KeyConfigHelper
import com.limelight.utils.KeyMapper
import com.limelight.utils.NetworkProfileDetector
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The menus over a running stream: the quick menu, the pages it leads to, and the questions asked
 * before a session ends. [host] is the activity they appear on: the stream itself, or the phone's
 * control screen while the stream is on an external display.
 */
class GameMenu @JvmOverloads constructor(
    private val game: Game,
    private val host: Context = game,
) : Game.GameMenuCallbacks {

    /** Something an input device adds to the advanced menu. */
    class MenuOption(val label: String, val icon: Int, val on: Boolean, val onChange: Runnable)

    private val window by lazy {
        TintWindow(host, if (onStream) DockGlass.over(game) else null).apply {
            setOnDismissListener {
                val next = afterwards
                afterwards = null
                next?.invoke()
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var device: GameInputDevice? = null
    /** A question that came up by itself while a menu was open; asked once that closes. */
    private var afterwards: (() -> Unit)? = null

    private val prefs: PreferenceConfiguration get() = game.prefConfig
    private val onStream get() = host === game
    /** Phones are landscape only. */
    private val canRotate get() = !ArtemisApplication.isPhone(game)

    private fun str(id: Int, vararg args: Any): String = host.getString(id, *args)

    // --- Leaving the menu ---

    /** Closes the menu and does [action] right away. */
    private fun leave(action: () -> Unit) = window.close { action() }

    /** Closes the menu and does [action] once the screen under it has the input again (keyboard, clipboard). */
    private fun leaveFocused(action: () -> Unit) = window.close { whenFocused(action = action) }

    // --- The Android keyboard ---

    /** Whether it was up when the menu opened, which puts it away. Null where that can't be told. */
    private var keyboardWasUp: Boolean? = null

    /** It always comes up: the menu puts away the one that was up, so nobody sees one to close here. */
    private fun showKeyboard() {
        if (keyboardWasUp == false) return leaveFocused(game::toggleKeyboard)
        leaveUnrevived { activity ->
            // Toggled, one that is up would go away
            if (activity == null || AndroidKeyboard.isUp(activity) != true) game.toggleKeyboard()
            else if (game.isFullKeyboardUp) game.toggleFullKeyboard()
        }
    }

    private fun switchFullKeyboard() {
        if (keyboardWasUp == false || game.isFullKeyboardUp) return leaveFocused(game::toggleFullKeyboard)
        leaveUnrevived { activity ->
            activity?.let(AndroidKeyboard::hide)
            game.toggleFullKeyboard()
        }
    }

    /**
     * Closes the menu and does [action] once the screen under it, which that gets, has the focus. Android may bring the keyboard that was up before
     * the menu back with the focus ("commit text"): that screen says no to it until then, or the keyboard would come up and go again.
     */
    @Suppress("DEPRECATION")
    private fun leaveUnrevived(action: (Activity?) -> Unit) {
        val activity = host as? Activity ?: return leaveFocused { action(null) }
        val screen = activity.window
        val mode = screen.attributes.softInputMode
        screen.setSoftInputMode(mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE.inv() or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        fun settle(tries: Int) {
            if (tries > 0 && !screen.decorView.hasWindowFocus()) {
                handler.postDelayed({ settle(tries - 1) }, FOCUS_POLL)
                return
            }
            screen.setSoftInputMode(mode)
            if (!game.isFinishing && !activity.isFinishing) action(activity)
        }
        window.close { settle(FOCUS_TRIES) }
    }

    /**
     * The control screen of an external display may never get the focus back, as a key or a mouse gives it to the stream:
     * after [tries] it goes on without. Nothing is done once that screen is gone.
     */
    private fun whenFocused(tries: Int = FOCUS_TRIES, action: () -> Unit) {
        val screen = host as? Activity ?: game
        if (game.isFinishing || screen.isFinishing) return
        if (!screen.hasWindowFocus() && (onStream || tries > 0)) handler.postDelayed({ whenFocused(tries - 1, action) }, FOCUS_POLL)
        else action()
    }

    override fun hideMenu() {
        afterwards = null
        if (window.isShowing) window.dismiss()
    }

    override fun isMenuOpen(): Boolean = window.isOpen

    // --- Quick menu ---

    override fun showMenu(device: GameInputDevice?, from: View?) {
        this.device = device
        // On the way from one page to another it is away already
        if (!window.isShowing) keyboardWasUp = (host as? Activity)?.let(AndroidKeyboard::isUp)
        quick(from)
    }

    private fun quick() = quick(null)

    /** The dock at the bottom: what is being streamed, the ways out, and up to nine tools. It comes out of [from], a button on the stream. */
    private fun quick(from: View?): Unit = window.present(TintPage(TintGround.DOCK, name = "quick") { ui ->
        val gyro = game.controllerHandler?.gyroAssistant
        val tiles = listOfNotNull(
            DockTile(str(R.string.game_menu_upload_clipboard), R.drawable.gl_ic_clip_up) { leaveFocused { game.sendClipboard(true) } },
            DockTile(str(R.string.game_menu_fetch_clipboard), R.drawable.gl_ic_clip_down) { leaveFocused { game.getClipboard(0) } },
            DockTile(str(R.string.dock_full_keyboard), R.drawable.gl_ic_keyboard) { switchFullKeyboard() }
                .apply { on = game.isFullKeyboardUp },
            DockTile(str(R.string.dock_zoom), R.drawable.gl_ic_zoom) { leaveFocused(game::toggleZoomMode) }
                .apply { on = game.isZoomModeEnabled },
            if (game.allowChangeMouseMode || !onStream) DockTile(str(R.string.mouse_page_title), R.drawable.gl_ic_mouse) { mouse() }
            else if (canRotate) DockTile(str(R.string.game_menu_rotate_screen), R.drawable.gl_ic_rotate) { leaveFocused(game::rotateScreen) }
            else null,
            DockTile(str(R.string.gyro_menu_title), R.drawable.gl_ic_gyro) { gyro() }
                .apply { on = gyro != null && gyro.hasGyroscope && gyro.mode != GyroAssistant.Mode.OFF },
            DockTile(str(R.string.game_menu_server_cmd), R.drawable.gl_ic_terminal) { serverCommands() },
            DockTile(str(R.string.game_menu_crown_function_title), R.drawable.gl_ic_gamepad) {
                game.setCrownFeatureEnabled(!game.isCrownFeatureEnabled)
            }.apply {
                holdOn = game.isCrownFeatureEnabled
                onHold = { leave(game::openDeckPanel) }
                holdLabel = str(R.string.deck_menu_open_panel)
            },
            DockTile(str(R.string.game_menu_advanced), R.drawable.gl_ic_layers) { advanced() },
        )
        val exits = listOf(
            DockExit(str(R.string.game_menu_disconnect), R.drawable.gl_ic_unlink, Tint.TEXT, Dock.FILL) { leave(game::disconnect) },
            DockExit(str(R.string.game_menu_quit_session), R.drawable.gl_ic_power, Tint.DANGER_TEXT, Dock.DANGER) { quit() },
            DockExit(str(R.string.pc_sleep_confirm_title), R.drawable.gl_ic_moon, Tint.WARN_TEXT, Dock.WARN) { askSleep() },
        )
        Dock.build(ui, streamInfo(ui), exits, tiles)
    }, from)

    /** Two pills: the preset in use and its numbers, and the PC and how fast it answers. */
    private fun streamInfo(ui: TintUi): List<YieldLine> {
        val (icon, ink) = when (game.networkProfile) {
            NetworkProfileDetector.PROFILE_LOCAL -> R.drawable.gl_ic_wifi to Tint.OK_TEXT
            NetworkProfileDetector.PROFILE_REMOTE -> R.drawable.gl_ic_globe to Tint.REMOTE_TEXT
            NetworkProfileDetector.PROFILE_METERED -> R.drawable.gl_ic_cellular to Tint.WARN_TEXT
            else -> R.drawable.gl_ic_monitor to Tint.TEXT2
        }
        fun words(text: String?, ink: Int, bold: Boolean = false) = ui.text(text, 15f, ink, bold).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val soft = if (ui.glass != null) Dock.soft else Tint.TEXT2
        // Below this nothing of a name could be read, and large letters need more
        val least = ui.dp((40 * ui.context.resources.configuration.fontScale.coerceAtLeast(1f)).roundToInt())

        val name = game.networkPresetName ?: game.appName ?: ""
        val numbers = "${sizeLabel(prefs.width, prefs.height)} ${prefs.fps.roundToInt()} · " +
            str(R.string.dock_bitrate, DecimalFormat("0.#").format(prefs.bitrate / 1000f))
        val preset = ui.yielding().apply {
            val called = words(name, Tint.TEXT, bold = true)
            val rest = words(if (name.isEmpty()) numbers else " · $numbers", soft)
            addView(ui.icon(icon, 16, ink).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = ui.dp(10) })
            addView(called)
            addView(rest)
            gives(called) { least }
            gives(rest) { 0 }
            Dock.ground(ui, this, 18)
            asOne(listOf(name, numbers).filter(String::isNotEmpty).joinToString())
        }

        val host = game.pcName.orEmpty()
        val pc = ui.yielding().apply {
            val called = words(host, Tint.TEXT, bold = true).apply { maxWidth = ui.dp(if (ui.compact) 150 else 220) }
            val answer = words(null, soft)
            addView(called)
            addView(answer)
            gives(called) { least }
            Dock.ground(ui, this, 20)
            var last: Int? = null
            val update = object : Runnable {
                override fun run() {
                    val rtt = game.roundTripMs.coerceAtLeast(-1)
                    if (rtt != last) {
                        last = rtt
                        val short = if (rtt < 0) "" else str(R.string.dock_answer, rtt)
                        answer.text = if (short.isEmpty() || host.isEmpty()) short else " · $short"
                        visibility = if (host.isEmpty() && rtt < 0) View.GONE else View.VISIBLE
                        asOne(listOfNotNull(host.ifEmpty { null }, if (rtt < 0) null else str(R.string.network_preset_rtt, rtt)).joinToString())
                    }
                    answer.postDelayed(this, 1000)
                }
            }
            update.run()
            answer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { answer.removeCallbacks(update) }
            })
        }
        return listOf(preset, pc)
    }

    /** One thing to the screen reader, which says [words]. */
    private fun ViewGroup.asOne(words: String) {
        contentDescription = words
        ViewCompat.setScreenReaderFocusable(this, true)
        for (i in 0 until childCount) getChildAt(i).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun sizeLabel(width: Int, height: Int): String = when {
        width == 3840 && height == 2160 -> "4K"
        width * 9 == height * 16 -> "${height}p"
        else -> "$width×$height"
    }

    /** A page one step in from another. */
    private fun page(title: String, width: Int, backTo: Int, back: () -> Unit, body: (TintUi) -> View): Unit =
        window.present(TintPage(TintGround.SCRIM, onBack = { back() }, name = title) { ui ->
            ui.page(title, width, str(backTo), back, body(ui))
        })

    // --- Advanced ---

    private fun advanced(): Unit = page(str(R.string.game_menu_advanced), 560, R.string.quick_menu_title, ::quick) { ui ->
        val rows = ArrayList<TintRow>()
        if (canRotate && onStream && game.allowChangeMouseMode) rows += TintRow(str(R.string.game_menu_rotate_screen)).apply {
            icon = R.drawable.gl_ic_rotate
            onClick = { leaveFocused(game::rotateScreen) }
        }
        rows += TintRow(str(R.string.menu_perf_overlay)).apply {
            icon = R.drawable.gl_ic_chart
            switchOn = prefs.enablePerfOverlay
            onSwitch = { if (it != prefs.enablePerfOverlay) game.toggleHUD() }
        }
        if (onStream) rows += TintRow(str(R.string.menu_floating_button)).apply {
            icon = R.drawable.gl_ic_grid
            switchOn = game.isFloatingButtonShown
            onSwitch = { if (it != game.isFloatingButtonShown) game.toggleFloatingButtonVisibility() }
        }
        rows += TintRow(str(R.string.menu_android_keyboard)).apply {
            icon = R.drawable.ic_android_keyboard
            onClick = { showKeyboard() }
        }
        rows += TintRow(str(R.string.game_menu_task_manager)).apply {
            icon = R.drawable.gl_ic_monitor
            onClick = { send(KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE) }
        }
        rows += TintRow(str(R.string.game_menu_send_keys)).apply {
            icon = R.drawable.gl_ic_key
            chevron = true
            onClick = { keys() }
        }
        rows += touchSensitivity()
        device?.gameMenuOptions?.forEach { option ->
            rows += TintRow(option.label).apply {
                icon = option.icon
                switchOn = option.on
                onSwitch = { option.onChange.run() }
            }
        }
        ui.card(rows)
    }

    /**
     * By mouse mode: multi-touch switches its camera sensitivity on and off, the trackpads open the
     * cursor speed, the others show it dimmed.
     */
    private fun touchSensitivity(): TintRow = when (game.currentMouseMode) {
        0 -> TintRow(str(R.string.touch_sens_menu_multitouch)).apply {
            switchOn = game.isTouchSensitivityOn
            onSwitch = { if (it != game.isTouchSensitivityOn) game.switchTouchSensitivity() }
            detail = str(R.string.touch_sens_multitouch_info, prefs.touchSensitivityX, prefs.touchSensitivityY)
        }
        2, 3 -> TintRow(str(R.string.touch_sens_menu_trackpad)).apply {
            value = str(R.string.trackpad_speed_step, trackpadStep() + 1)
            chevron = true
            onClick = { trackpadSpeed() }
        }
        else -> TintRow(str(R.string.touch_sens_menu_unavailable)).apply {
            caption = str(R.string.touch_sens_unavailable_why)
            enabled = false
        }
    }.apply { icon = R.drawable.gl_ic_hand }

    /** The step nearest to the speed in use. */
    private fun trackpadStep(): Int =
        prefs.trackpadSpeedSteps.indices.minByOrNull { abs(prefs.trackpadSpeedSteps[it] - prefs.touchPadSensitivity) } ?: 0

    /** Five steps over the speeds set in the settings; applies as it moves. */
    private fun trackpadSpeed() {
        val steps = prefs.trackpadSpeedSteps
        val ratio = if (prefs.touchPadSensitivity > 0) prefs.touchPadYSensitity.toFloat() / prefs.touchPadSensitivity else 1f
        page(str(R.string.touch_sens_menu_trackpad), 520, R.string.game_menu_advanced, ::advanced) { ui ->
            val box = settings(ui)
            fun value(step: Int) = str(R.string.trackpad_speed_value, step + 1, steps[step])
            slider(ui, box, str(R.string.trackpad_speed_label), steps.size - 1, trackpadStep(), ::value) { step ->
                val y = (steps[step] * ratio).roundToInt()
                    .coerceIn(PreferenceConfiguration.TRACKPAD_SPEED_MIN, PreferenceConfiguration.TRACKPAD_SPEED_MAX)
                game.setTrackpadSpeed(steps[step], y)
            }
            val ends = ui.line()
            for (end in listOf(R.string.trackpad_speed_slow, R.string.trackpad_speed_fast)) {
                ends.addView(ui.text(str(end), 13f, ui.faint).apply {
                    gravity = if (end == R.string.trackpad_speed_slow) Gravity.START else Gravity.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            ends.setPadding(ui.dp(10), 0, ui.dp(10), 0)
            box.addView(ends)
            box
        }
    }

    // --- Settings on a page ---

    /** The card that switches, segments and sliders sit in. */
    private fun settings(ui: TintUi): LinearLayout = ui.column(if (ui.compact) 6 else 10).apply {
        background = TintDrawable.card(host, 26f)
        val h = ui.dp(if (ui.compact) 14 else 18)
        val v = ui.dp(if (ui.compact) 10 else 14)
        setPadding(h, v, h, v)
    }

    /** A pick-one; under its label where the page is narrow. */
    private fun segments(ui: TintUi, into: LinearLayout, label: String, choices: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val narrow = ui.widthDp < 600f
        val line = if (narrow) ui.column(8) else ui.line(12)
        if (narrow) line.setPadding(0, ui.dp(4), 0, ui.dp(4))
        line.addView(ui.text(label, 16f), if (narrow) matchWidth() else weighted())
        val bar = TintSegments(host, choices, selected, narrow, ui.glass != null, onPick)
        bar.contentDescription = label
        line.addView(bar, LinearLayout.LayoutParams(
            if (narrow) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)))
        into.addView(line)
        if (ui.firstFocus == null) ui.firstFocus = bar.selectedView
        return line
    }

    private fun slider(ui: TintUi, into: LinearLayout, label: String, max: Int, start: Int, value: (Int) -> String, onMove: (Int) -> Unit) {
        val at = ui.text(value(start), 16f, bold = true)
        into.addView(ui.line().apply {
            minimumHeight = ui.dp(36)
            addView(ui.text(label, 16f), weighted())
            addView(at)
        })
        val bar = tintSlider(host, max, start) {
            at.text = value(it)
            onMove(it)
        }
        bar.contentDescription = label
        into.addView(bar, matchWidth())
        if (ui.firstFocus == null) ui.firstFocus = bar
    }

    private fun switch(ui: TintUi, into: LinearLayout, row: TintRow) {
        // Out to the card's edge, so the words line up with the other settings
        val view = ui.row(row)
        into.addView(view, matchWidth().apply {
            leftMargin = -view.paddingLeft
            rightMargin = -view.paddingRight
        })
    }

    private fun matchWidth() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun weighted() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    // --- Sending keys ---

    private class Key(val name: String, val note: Int, vararg codes: Int) {
        val codes = ShortArray(codes.size) { codes[it].toShort() }
    }

    private fun send(vararg codes: Int) = leave { game.sendKeys(ShortArray(codes.size) { codes[it].toShort() }) }

    private fun keys(): Unit = page(str(R.string.game_menu_send_keys), 700, R.string.game_menu_advanced, ::advanced) { ui ->
        val tiles = ArrayList<View>()
        fun tile(name: String, note: CharSequence?, codes: ShortArray) {
            val tile = ui.column(2).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ui.dp(if (ui.compact) 56 else 64)
                setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6))
                addView(ui.text(name, 15f, bold = true))
                if (note != null) addView(ui.text(note, 12f, ui.faint))
            }
            ui.pressable(tile, Tint.FILL, 22f, true) { leave { game.sendKeys(codes) } }
            if (ui.firstFocus == null) ui.firstFocus = tile
            tiles += tile
        }
        if (!PreferenceConfiguration.readPreferences(game).disableDefaultExtraKeys) {
            for (k in KEYS) tile(k.name, if (k.note == 0) null else str(k.note), k.codes)
        }
        for ((name, codes) in customKeys()) tile(name, null, codes)

        val body = ui.column(14)
        val columns = if (ui.widthDp >= 600f) 3 else 2
        if (tiles.isNotEmpty()) body.addView(grid(ui, tiles, columns, 10), matchWidth())
        body.addView(ui.note(str(R.string.key_page_hint), R.drawable.gl_ic_edit), matchWidth())
        body
    }

    private fun grid(ui: TintUi, views: List<View>, columns: Int, gap: Int): View {
        val grid = ui.column(gap)
        for (line in views.chunked(columns)) {
            grid.addView(ui.line(gap).apply {
                for (v in line) addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                repeat(columns - line.size) { addView(View(host), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)) }
            }, matchWidth())
        }
        return grid
    }

    /** The combinations imported in the settings. */
    private fun customKeys(): List<Pair<String, ShortArray>> {
        val json = game.getSharedPreferences(PREF_NAME, Activity.MODE_PRIVATE).getString(KEY_NAME, "")
        if (json.isNullOrEmpty()) return emptyList()
        return try {
            KeyConfigHelper.parseShortcutFile(json)?.data.orEmpty().map { shortcut ->
                shortcut.name.orEmpty() to ShortArray(shortcut.keys.size) { i ->
                    val code = shortcut.keys[i]
                    when {
                        code.startsWith("0x") -> code.substring(2).toInt(16)
                        code.startsWith("VK_") -> KeyMapper::class.java.getDeclaredField(code).getInt(null)
                        else -> throw IllegalArgumentException("Unknown key code: $code")
                    }.toShort()
                }
            }
        } catch (e: Exception) {
            LimeLog.warning("Custom keys can't be read: $e")
            Notice.failed(game, R.string.wrong_import_format)
            emptyList()
        }
    }

    // --- Mouse mode ---

    private class MouseMode(val index: Int, val name: Int, val note: Int, val info: Int)

    private fun mouseModeName(): String? =
        host.resources.getStringArray(R.array.mouse_mode_short_names).getOrNull(game.currentMouseMode)

    private fun mouse(): Unit = page(str(R.string.mouse_page_title), 600, R.string.quick_menu_title, ::quick) { ui ->
        // An external display shows no touch on the stream: only the trackpads and off
        val modes = MOUSE_MODES.filter { onStream || it.index == 2 || it.index == 3 || it.index == 4 }
        val body = ui.column(12)
        body.addView(ui.card(modes.map { mode ->
            TintRow(str(mode.name)).apply {
                radio = mode.index == game.currentMouseMode
                caption = str(mode.note)
                detail = str(mode.info)
                // Back to the menu, which shows the new mode, not straight to the stream
                onClick = { game.pickMouseMode(mode.index); quick() }
            }
        }), matchWidth())
        // For a mouse connected to this device, whichever the touch mode
        if (onStream) body.addView(ui.card(listOf(
            TintRow(str(R.string.mouse_local_cursor)).apply {
                icon = R.drawable.gl_ic_cursor
                caption = str(R.string.mouse_local_cursor_note)
                switchOn = game.isLocalCursorShown
                onSwitch = { if (it != game.isLocalCursorShown) game.toggleLocalCursor() }
            },
            TintRow(str(R.string.mouse_pc_cursor_toggle)).apply {
                icon = R.drawable.gl_ic_eye_off
                caption = str(R.string.mouse_pc_cursor_toggle_note)
                onClick = { send(KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, VK_N) }
            },
        )), matchWidth())
        body
    }

    // --- Gyro aiming ---

    private fun gyro() {
        val gyro: GyroAssistant = game.controllerHandler?.gyroAssistant ?: return
        if (!gyro.hasGyroscope) {
            Notice.failed(host, R.string.gyro_no_sensor)
            return
        }
        page(str(R.string.gyro_menu_title), 600, R.string.quick_menu_title, ::quick) { ui ->
            val box = settings(ui)
            val modes = listOf(GyroAssistant.Mode.OFF, GyroAssistant.Mode.MOUSE, GyroAssistant.Mode.RIGHT_STICK)
            segments(ui, box, str(R.string.gyro_menu_mode_title),
                listOf(R.string.gyro_mode_off, R.string.gyro_mode_mouse, R.string.gyro_mode_right_stick).map { str(it) },
                modes.indexOf(gyro.mode)) { gyro.setMode(modes[it]) }
            val whens = listOf(GyroAssistant.Activation.ALWAYS, GyroAssistant.Activation.LEFT_TRIGGER, GyroAssistant.Activation.RIGHT_TRIGGER)
            var press: View? = null
            // How it is pressed means nothing while no trigger is asked for
            fun usable() = ui.usable(press, gyro.activation != GyroAssistant.Activation.ALWAYS)
            segments(ui, box, str(R.string.gyro_activation_method),
                listOf(R.string.gyro_activation_always, R.string.gyro_activation_left_trigger, R.string.gyro_activation_right_trigger).map { str(it) },
                whens.indexOf(gyro.activation)) { gyro.setActivation(whens[it]); usable() }
            press = segments(ui, box, str(R.string.gyro_press),
                listOf(R.string.gyro_while_held, R.string.gyro_each_press).map { str(it) },
                if (gyro.toggles) 1 else 0) { gyro.setToggles(it == 1) }
            usable()
            // 0.5 to 10 in tenths
            fun value(step: Int) = str(R.string.gyro_sensitivity_value, (step + 5) / 10f)
            slider(ui, box, str(R.string.gyro_sensitivity), 95, (gyro.sensitivity * 10).roundToInt() - 5, ::value) {
                gyro.setSensitivity((it + 5) / 10f)
            }
            switch(ui, box, TintRow(str(R.string.gyro_invert_x)).apply { switchOn = gyro.invertX; onSwitch = gyro::setInvertX })
            switch(ui, box, TintRow(str(R.string.gyro_invert_y)).apply { switchOn = gyro.invertY; onSwitch = gyro::setInvertY })
            switch(ui, box, TintRow(str(R.string.gyro_high_perf)).apply {
                switchOn = gyro.highPerformance
                onSwitch = gyro::setHighPerformance
                detail = str(R.string.gyro_high_perf_info)
            })
            box
        }
    }

    // --- Server commands ---

    private fun serverCommands(): Unit = page(str(R.string.game_menu_server_cmd), 600, R.string.quick_menu_title, ::quick) { ui ->
        val commands = game.serverCmds.orEmpty()
        val body = ui.column(14)
        if (commands.isEmpty()) {
            body.addView(ui.line(12).apply {
                background = TintDrawable.card(host, 26f, Tint.WARN_FILL)
                setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
                addView(ui.icon(R.drawable.gl_ic_lock, 18, Tint.WARN_TEXT))
                addView(ui.text(str(R.string.server_cmd_none), 14f, Tint.TEXT2), weighted())
            }, matchWidth())
        } else {
            body.addView(ui.note(str(R.string.server_cmd_intro)), matchWidth())
            body.addView(ui.card(commands.mapIndexed { i, name ->
                val run = { leave { game.sendExecServerCmd(i) } }
                val badge = ui.badge(str(R.string.server_cmd_ask_first))
                badge.visibility = if (name in askFirst()) View.VISIBLE else View.GONE
                TintRow(name).apply {
                    icon = R.drawable.gl_ic_terminal
                    end = badge
                    onClick = { if (name in askFirst()) askCommand(name, run) else run() }
                    longClickLabel = str(R.string.server_cmd_ask_first)
                    onLongClick = {
                        val on = name !in askFirst()
                        setAskFirst(name, on)
                        badge.visibility = if (on) View.VISIBLE else View.GONE
                    }
                }
            }), matchWidth())
        }
        body
    }

    /** The commands of this PC that ask before they run, by name: their order can change on the PC. */
    private fun askFirst(): Set<String> =
        host.getSharedPreferences(COMMAND_PREFS, Activity.MODE_PRIVATE).getStringSet(game.pcUuid, null).orEmpty()

    private fun setAskFirst(name: String, on: Boolean) {
        val names = askFirst().let { if (on) it + name else it - name }
        host.getSharedPreferences(COMMAND_PREFS, Activity.MODE_PRIVATE).edit().putStringSet(game.pcUuid, names).apply()
    }

    private fun askCommand(name: String, run: () -> Unit) =
        window.present(TintPage(TintGround.SCRIM, onBack = { serverCommands() }) { ui ->
            ui.question(R.drawable.gl_ic_terminal, Tint.TEXT, Tint.FILL2, str(R.string.server_cmd_ask_title), name, listOf(
                TintAction(str(R.string.server_cmd_run), TintAction.Style.ACCENT) { run() },
                TintAction(str(R.string.cancel), TintAction.Style.GHOST) { serverCommands() },
            ))
        })

    // --- Questions ---

    /** Closes the app on the PC, asking first unless the settings say not to. */
    private fun quit() = if (prefs.confirmQuit) askQuit() else leave(game::endSession)

    /** Back returns to the menu if it was asked from there. */
    private fun askQuit(): Unit = ask { ui ->
        val app = game.appName
        ui.question(R.drawable.gl_ic_power, Tint.DANGER_TEXT, Tint.DANGER_MARK,
            str(R.string.game_dialog_title_quit_confirm),
            if (app.isNullOrEmpty()) str(R.string.quit_confirm_message) else str(R.string.quit_confirm_message_app, app),
            listOf(
                TintAction(str(R.string.game_menu_quit_session), TintAction.Style.DANGER) { leave(game::endSession) },
                TintAction(str(R.string.quit_confirm_keep)) { leave(game::disconnect) },
                cancelAction(),
            ))
    }

    private fun askSleep(): Unit = ask { ui ->
        ui.question(R.drawable.gl_ic_moon, Tint.WARN_TEXT, Tint.WARN_MARK,
            str(R.string.pc_sleep_ask_title), str(R.string.pc_sleep_confirm_message_quit),
            listOf(
                TintAction(str(R.string.pc_sleep_confirm_button), TintAction.Style.DANGER) { leave(game::endSessionAndSleep) },
                cancelAction(),
            ))
    }

    private fun ask(build: (TintUi) -> View) {
        val back: Runnable? = if (window.isOpen) Runnable { quick() } else null
        cancel = { if (back != null) back.run() else window.close() }
        window.present(TintPage(TintGround.SCRIM, onBack = back, build = build))
    }

    private var cancel: () -> Unit = {}
    private fun cancelAction() = TintAction(str(R.string.cancel), TintAction.Style.GHOST) { cancel() }

    /** A question the stream asks by itself; it waits for an open menu to close. */
    fun suggest(title: String, message: String?, yes: String, no: String, onYes: Runnable) {
        val show = {
            if (!game.isFinishing) window.present(TintPage { ui ->
                ui.question(R.drawable.gl_ic_warn, Tint.WARN_TEXT, Tint.WARN_MARK, title, message, listOf(
                    TintAction(yes, TintAction.Style.ACCENT) { leave { onYes.run() } },
                    TintAction(no, TintAction.Style.GHOST) { window.close() },
                ))
            })
        }
        if (window.isShowing) afterwards = { handler.post(show) } else show()
    }

    /**
     * Why there is no stream any more, or why it could not start. A tap beside it does nothing: it can
     * come up in the middle of a game, under a finger.
     */
    fun showEndNotice(wasConnected: Boolean, message: String) {
        afterwards = null
        window.present(TintPage(TintGround.DARK, onBack = { game.finish() }, cancelable = false) { ui ->
            ui.question(if (wasConnected) R.drawable.gl_ic_unlink else R.drawable.gl_ic_warn, Tint.WARN_TEXT, Tint.WARN_MARK,
                str(if (wasConnected) R.string.stream_lost else R.string.conn_error_title), message, listOf(
                    TintAction(str(R.string.help), TintAction.Style.PLAIN) {
                        game.finish()
                        HelpLauncher.launchTroubleshooting(game)
                    },
                    TintAction(game.getString(android.R.string.ok), TintAction.Style.ACCENT) { game.finish() },
                ), sideBySide = true, maxWidthDp = 520)
        })
    }

    companion object {
        const val KEY_UP_DELAY = 25L
        private const val FOCUS_POLL = 10L
        /** The control screen of an external display may not get the focus back. */
        private const val FOCUS_TRIES = 100

        /** Where the combinations imported in the settings are kept. */
        const val PREF_NAME = "specialPrefs"
        const val KEY_NAME = "special_key"
        private const val COMMAND_PREFS = "server_commands_ask_first"
        private const val VK_N = 0x4E

        private val KEYS = listOf(
            Key("Esc", 0, KeyboardTranslator.VK_ESCAPE),
            Key("F11", R.string.key_note_fullscreen, KeyboardTranslator.VK_F11),
            Key("Alt + F4", R.string.key_note_close, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_F4),
            Key("Alt + Enter", R.string.key_note_fullscreen, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_RETURN),
            Key("Ctrl + V", R.string.key_note_paste, KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_V),
            Key("Win", R.string.key_note_start, KeyboardTranslator.VK_LWIN),
            Key("Win + D", R.string.key_note_desktop, KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_D),
            Key("Win + G", R.string.key_note_game_bar, KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_G),
            Key("Ctrl + Alt + Tab", R.string.key_note_windows,
                KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_TAB),
            Key("Shift + Tab", R.string.key_note_steam, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_TAB),
            Key("Win + Shift + ←", R.string.key_note_move_window,
                KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_LEFT),
            Key("Ctrl + Alt + Shift + F1", R.string.key_note_monitor,
                KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F1),
            Key("Ctrl + Alt + Shift + F12", R.string.key_note_monitor,
                KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_F12),
            Key("Win + Alt + B", R.string.key_note_hdr,
                KeyboardTranslator.VK_LWIN, KeyboardTranslator.VK_LMENU, KeyboardTranslator.VK_B),
        )

        private val MOUSE_MODES = listOf(
            MouseMode(0, R.string.mouse_pick_multi_touch, R.string.mouse_note_multi_touch, R.string.mouse_pick_multi_touch_info),
            MouseMode(2, R.string.mouse_pick_trackpad_natural, R.string.mouse_note_trackpad_natural, R.string.mouse_pick_trackpad_natural_info),
            MouseMode(3, R.string.mouse_pick_trackpad_gaming, R.string.mouse_note_trackpad_gaming, R.string.mouse_pick_trackpad_gaming_info),
            MouseMode(1, R.string.mouse_pick_absolute, R.string.mouse_note_absolute, R.string.mouse_pick_absolute_info),
            MouseMode(5, R.string.mouse_pick_absolute_swapped, R.string.mouse_note_absolute_swapped, R.string.mouse_pick_absolute_swapped_info),
            MouseMode(4, R.string.mouse_pick_off, R.string.mouse_note_off, R.string.mouse_pick_off_info),
        )
    }
}
