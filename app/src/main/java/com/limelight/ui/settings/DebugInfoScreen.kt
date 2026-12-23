// 참고: 카드 모양과 배치는 시안 ui-prototype/build/src/Debug.html, 화면 틀은 ui/settings/SettingsScreen.kt,
// 세기 창은 ui/settings/SettingDialogs.kt의 SliderDialog. 하는 일은 옛 activity_axitest.xml.
package com.limelight.ui.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.ui.glass.*
import kotlin.math.roundToInt

/*
 * Debug info: what this device is, and the tests of its motor and of the gamepads'. Reading the devices and
 * making them vibrate stays in DebugInfoActivity.
 */

/** The labels end in a colon, some with a space: in a column of their own they need neither. */
class InfoRow(label: String, val value: String) {
    val label = label.trimEnd { it.isWhitespace() || it == ':' || it == '：' }
}

class GamepadInfo(val name: String, val rows: List<InfoRow>, val detailsLabel: String, val details: String)

/** What the screen shows of the device, and of the gamepads once they were read, as "name: value" lines. */
fun debugInfoText(device: List<InfoRow>, gamepadsLabel: String, gamepads: List<GamepadInfo>?): String {
    fun lines(rows: List<InfoRow>) = rows.joinToString("\n") { "${it.label}: ${it.value}" }
    val blocks = mutableListOf(lines(device))
    if (gamepads != null) {
        blocks += lines(listOf(InfoRow(gamepadsLabel, gamepads.size.toString())))
        gamepads.forEach { blocks += "${lines(it.rows)}\n${it.detailsLabel}:\n${it.details}" }
    }
    return blocks.joinToString("\n\n")
}

@Stable
class DebugInfoModel {
    var device by mutableStateOf<List<InfoRow>>(emptyList())
    /** "Has a motor" or not. */
    var motor by mutableStateOf("")
    /** 0..255, for the continuous vibration. */
    var amplitude by mutableIntStateOf(220)
    /** null until the list is read for the first time: that happens only at the button. */
    var gamepads by mutableStateOf<List<GamepadInfo>?>(null)
    internal var dialog by mutableStateOf<DebugDialog?>(null)
}

internal sealed interface DebugDialog {
    /** Which of the two vibrations; [gamepad] is null for the device itself. */
    data class Vibration(val gamepad: Int?) : DebugDialog
    data object PickGamepad : DebugDialog
    data object Amplitude : DebugDialog
}

interface DebugInfoActions {
    fun vibrateDevice(continuous: Boolean)
    fun vibrateGamepad(gamepad: Int, continuous: Boolean)
    /** Tells the user when there is none. */
    fun hasGamepads(): Boolean
    /** Tells the user when it has no motor. */
    fun hasMotor(gamepad: Int): Boolean
    fun stopVibration()
    fun refreshGamepads()
    /** Puts [debugInfoText] on the clipboard. */
    fun copyAll()
}

fun showDebugInfoScreen(activity: ComponentActivity, model: DebugInfoModel, actions: DebugInfoActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { DebugInfoScreen(model, actions, activity::finish) }
}

private val Inset = 20.dp
private val RowShape = GlassShapes.Panel.inner(Inset)

@Composable
private fun DebugInfoScreen(model: DebugInfoModel, actions: DebugInfoActions, close: () -> Unit) {
    val status = rememberDalbitStatus()
    val focusReturn = remember { FocusReturn() }
    val input = LocalInputModeManager.current
    val dialog = model.dialog
    val show = { next: DebugDialog? ->
        model.dialog = next
        // While the dialog still has the focus: once it is gone the window gives the focus to its first item
        if (next == null && input.inputMode == InputMode.Keyboard) focusReturn.back()
    }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            // In a third of the screen the button's text would leave no room for the title
            val tiny = maxWidth < 480.dp
            CompositionLocalProvider(LocalFocusReturn provides focusReturn) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        // Asks the model: a dialog that just closed is still in this composition's [dialog]
                        .focusProperties { onEnter = { if (model.dialog != null) cancelFocusChange() } }
                        .focusGroup(),
                ) {
                    val scroll = rememberScrollState()
                    FocusScrollInsets(24.dp, 24.dp) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                // The content starts lower than the page: cut at its edge, the shadow of the panels would show a line
                                .padding(top = if (compact) 88.dp else 92.dp)
                                .scrollEdgeFade(scroll, 24.dp)
                                .verticalScroll(scroll)
                                .padding(
                                    start = if (compact) 16.dp else 24.dp, end = if (compact) 16.dp else 24.dp,
                                    top = 24.dp, bottom = 24.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (compact) {
                                DevicePanel(model, Modifier.fillMaxWidth())
                                VibrationPanel(model, actions, Modifier.fillMaxWidth(), show)
                            } else {
                                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    DevicePanel(model, Modifier.weight(1f).fillMaxHeight())
                                    VibrationPanel(model, actions, Modifier.weight(1f).fillMaxHeight(), show)
                                }
                            }
                            GamepadPanel(model, actions, Modifier.fillMaxWidth())
                        }
                    }
                    DalbitTopBar(
                        status = status, title = stringResource(R.string.title_debug_info),
                        onBack = close, backLabel = stringResource(R.string.applist_back),
                    ) {
                        val copy = stringResource(R.string.debug_info_copy_all)
                        if (tiny) GlassIconButton(R.drawable.gl_ic_copy, copy, actions::copyAll, size = 52.dp)
                        else GlassPill(copy, actions::copyAll, icon = R.drawable.gl_ic_copy, tone = ButtonTone.Glass, large = true)
                    }
                }
            }
            BackHandler(enabled = dialog != null) { show(null) }
            if (dialog != null) GlassDialogLayer({ show(null) }, step = dialog) { DebugDialogs(model, actions, dialog, show) }
        }
    }
}

// ---- panels ----------------------------------------------------------------------------------

@Composable
private fun InfoPanel(@DrawableRes icon: Int, title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassPanel(modifier, surfaceModifier = Modifier.padding(Inset)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.padding(start = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassIcon(icon, 20.dp)
                GlassText(title, GlassType.H3)
            }
            content()
        }
    }
}

@Composable
private fun DevicePanel(model: DebugInfoModel, modifier: Modifier) =
    InfoPanel(R.drawable.gl_ic_phone, stringResource(R.string.debug_info_group_device), modifier) {
        InfoCard(model.device, Modifier.fillMaxWidth())
    }

@Composable
private fun VibrationPanel(model: DebugInfoModel, actions: DebugInfoActions, modifier: Modifier, show: (DebugDialog?) -> Unit) =
    InfoPanel(R.drawable.gl_ic_hand, stringResource(R.string.debug_info_group_vibration), modifier) {
        ActionRow(stringResource(R.string.debug_info_test_device_vibration, model.motor)) { show(DebugDialog.Vibration(null)) }
        ActionRow(stringResource(R.string.debug_info_test_gamepad_rumble)) {
            if (actions.hasGamepads()) show(DebugDialog.PickGamepad)
        }
        ActionRow(stringResource(R.string.debug_info_vibration_amplitude, model.amplitude)) { show(DebugDialog.Amplitude) }
        GlassPill(stringResource(R.string.debug_info_stop_vibration), actions::stopVibration, icon = R.drawable.gl_ic_x)
    }

@Composable
private fun GamepadPanel(model: DebugInfoModel, actions: DebugInfoActions, modifier: Modifier) =
    InfoPanel(R.drawable.gl_ic_gamepad, stringResource(R.string.debug_info_group_gamepads), modifier) {
        GlassPill(stringResource(R.string.debug_info_refresh_gamepad_list), actions::refreshGamepads, icon = R.drawable.gl_ic_refresh)
        val gamepads = model.gamepads
        if (gamepads == null) {
            GlassText(stringResource(R.string.debug_info_refresh_gamepad_info), GlassType.Small, Modifier.padding(horizontal = 4.dp))
            return@InfoPanel
        }
        InfoCard(listOf(InfoRow(stringResource(R.string.debug_info_number_of_gamepads), gamepads.size.toString())), Modifier.fillMaxWidth())
        gamepads.forEach { gamepad ->
            // They take the focus only so that the arrow keys can scroll to them
            InfoCard(gamepad.rows, Modifier.fillMaxWidth().focusRing(RowShape).focusable())
            GlassCard(Modifier.fillMaxWidth().focusRing(RowShape).focusable(), shape = RowShape) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassText(gamepad.detailsLabel, GlassType.Small)
                    GlassText(gamepad.details, Mono.copy(fontSize = 12.5.sp, lineHeight = 20.sp), color = GlassColors.T2)
                }
            }
        }
    }

private val Mono = GlassType.Small.copy(fontFamily = FontFamily.Monospace, color = GlassColors.T1, lineHeight = 18.sp)

/** Names and values in two columns, a line between the rows. */
@Composable
private fun InfoCard(rows: List<InfoRow>, modifier: Modifier) {
    GlassCard(modifier, shape = RowShape) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            rows.forEachIndexed { i, row ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(GlassColors.Line))
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassText(row.label, GlassType.Small, Modifier.width(104.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)).alignByBaseline())
                    GlassText(row.value, Mono, Modifier.weight(1f).alignByBaseline())
                }
            }
        }
    }
}

/** A row that opens a dialog. */
@Composable
private fun ActionRow(title: String, onClick: () -> Unit) = SettingRow(
    title, onClick = onClick, shape = RowShape, valueBelow = true,
) { GlassIcon(R.drawable.gl_ic_chev, 16.dp, GlassColors.T3) }

// ---- dialogs ---------------------------------------------------------------------------------

@Composable
private fun DebugDialogs(model: DebugInfoModel, actions: DebugInfoActions, dialog: DebugDialog, show: (DebugDialog?) -> Unit) {
    when (dialog) {
        is DebugDialog.Vibration -> PickOne(
            listOf(stringResource(R.string.debug_info_simple_vibration), stringResource(R.string.debug_info_continuous_hd_vibration)),
            { show(null) },
        ) { which ->
            show(null)
            if (dialog.gamepad == null) actions.vibrateDevice(which == 1) else actions.vibrateGamepad(dialog.gamepad, which == 1)
        }
        DebugDialog.PickGamepad -> PickOne(model.gamepads.orEmpty().map { it.name }, { show(null) }) { which ->
            show(if (actions.hasMotor(which)) DebugDialog.Vibration(which) else null)
        }
        DebugDialog.Amplitude -> AmplitudeDialog(model) { show(null) }
    }
}

/** Does it at the tap. */
@Composable
private fun PickOne(names: List<String>, close: () -> Unit, onPick: (Int) -> Unit) {
    DialogFrame(stringResource(R.string.debug_info_please_choose), 460.dp) {
        val scroll = rememberScrollState()
        GlassCard(Modifier.weight(1f, fill = false)) {
            Column(Modifier.scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll).padding(6.dp)) {
                names.forEachIndexed { i, name ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable({ onPick(i) }, shape = GlassShapes.Row)
                            .clip(GlassShapes.Row)
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { GlassText(name, GlassType.Row) }
                }
            }
        }
        DialogActions { GlassPill(stringResource(R.string.cancel), close, tone = ButtonTone.Ghost) }
    }
}

/** What it shows counts at once; there is nothing to confirm. */
@Composable
private fun AmplitudeDialog(model: DebugInfoModel, close: () -> Unit) {
    // Where the thumb is. Feeding the rounded value back would swallow small drags.
    var thumb by remember { mutableFloatStateOf(model.amplitude / 255f) }
    fun step(by: Int) {
        model.amplitude = (model.amplitude + by).coerceIn(0, 255)
        thumb = model.amplitude / 255f
    }
    DialogFrame(stringResource(R.string.debug_info_set_amplitude), 600.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlassPill("−$AMPLITUDE_STEP", { step(-AMPLITUDE_STEP) }, tone = ButtonTone.Fill2)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                GlassText(
                    model.amplitude.toString(),
                    GlassType.H1.copy(fontSize = 56.sp, lineHeight = 64.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Bold), maxLines = 1,
                )
            }
            GlassPill("+$AMPLITUDE_STEP", { step(AMPLITUDE_STEP) }, tone = ButtonTone.Fill2)
        }
        GlassSlider(thumb, {
            thumb = it
            model.amplitude = (it * 255).roundToInt()
        })
        DialogActions { GlassPill(stringResource(R.string.custom_resolution_done), close, tone = ButtonTone.Accent) }
    }
}

private const val AMPLITUDE_STEP = 5
