// 참고: ui-prototype/build/src/NetPick.html (배치), ui/pcs/NetworkTestWindow.kt (Activity 위에 띄우기).
package com.limelight.ui.settings

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.limelight.R
import com.limelight.profiles.SettingsProfile
import com.limelight.ui.glass.*
import com.limelight.utils.NetworkPresetPicker
import kotlinx.coroutines.delay

private const val AUTO_CONNECT_SECONDS = 5
private const val NOTHING = -2
private const val WITHOUT_PRESET = -1

/** What the window before a connection offers. [target] is chosen at first, and by itself after 5 seconds. */
class PresetChoices(
    val network: Int,
    /** "app · PC" */
    val connection: String,
    /** Response time in ms, or -1 when it wasn't measured. */
    val rtt: Int,
    val slow: Boolean,
    val presets: List<SettingsProfile>,
    val default: SettingsProfile?,
    val recommended: SettingsProfile?,
    val target: SettingsProfile?,
)

fun interface PresetPicked {
    /** null: connect without a preset. */
    fun connect(preset: SettingsProfile?)
}

/** Asks over the running activity which preset to connect with. Closing it any other way connects nothing. */
fun showPresetPicker(activity: Activity, choices: PresetChoices, picked: PresetPicked) {
    // A second tap on the app while the network was being looked at
    if (!GlassWindow.isOpen<PresetPicker>(activity)) PresetPicker(activity, choices, picked).ask()
}

private class PresetPicker(activity: Activity, val choices: PresetChoices, val picked: PresetPicked) : GlassWindow(activity) {
    private val button = FocusRequester()
    private var chosen by mutableIntStateOf(choices.presets.indexOf(choices.target).takeIf { it >= 0 } ?: NOTHING)
    /** Someone is looking at the list: wait for them. */
    private var touched by mutableStateOf(chosen == NOTHING)
    /** A finger or a key is still down. */
    private var held by mutableStateOf(false)
    /** The button no longer counts. Not yet while [held]: a press on it or on "cancel" closes the window, which keeps its words. */
    private var plain by mutableStateOf(touched)

    fun ask() {
        // Without a screen to ask on: what it would do by itself
        if (!show() && !activity.isFinishing && !activity.isDestroyed) picked.connect(choices.target)
    }

    private fun confirm() {
        if (!open || chosen == NOTHING) return
        close()
        picked.connect(choices.presets.getOrNull(chosen))
    }

    override fun first(step: Any?) = button.takeIf { chosen != NOTHING }

    @Composable
    override fun Content(step: Any?) {
        val presets = choices.presets
        var left by remember { mutableIntStateOf(AUTO_CONNECT_SECONDS) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(touched, open) {
            // Counts only while the app is in front, and starts over when it comes back
            if (!touched && open) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                left = AUTO_CONNECT_SECONDS
                while (left > 0) {
                    delay(1000)
                    left--
                }
                confirm()
            }
        }
        LaunchedEffect(touched, held) {
            if (touched && !held) {
                // The click of this press comes first
                repeat(2) { withFrameNanos { } }
                if (open) plain = true
            }
        }
        Box(
            Modifier
                .onPreviewKeyEvent { key ->
                    if (key.type == KeyEventType.KeyDown) touched = true
                    held = key.type == KeyEventType.KeyDown
                    false
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touched = true
                        held = true
                        try {
                            do { val event = awaitPointerEvent(PointerEventPass.Final) } while (event.changes.any { it.pressed })
                        } finally {
                            held = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val look = NetworkLooks.getValue(choices.network)
            DialogFrame(
                stringResource(
                    R.string.network_preset_picker_title,
                    NetworkPresetPicker.getNetworkName(LocalContext.current, choices.network),
                ),
                width = 560.dp, margin = 16.dp,
                badge = {
                    if (choices.rtt >= 0) GlassBadge(
                        stringResource(R.string.network_preset_rtt, choices.rtt),
                        if (choices.slow) BadgeTone.Warn else BadgeTone.Ok,
                    )
                },
                icon = { GlassIcon(look.icon, 24.dp, tint = look.color) },
            ) {
                GlassText(choices.connection, GlassType.Small, color = GlassColors.T2, maxLines = 2)
                val scroll = rememberScrollState()
                Column(
                    Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEachIndexed { i, preset ->
                        ChoiceRow(
                            preset.name.orEmpty(), NetworkPresetPicker.describe(LocalContext.current, preset), chosen == i,
                            isDefault = preset == choices.default,
                            recommended = preset == choices.recommended && preset != choices.default,
                        ) { chosen = i }
                    }
                    ChoiceRow(
                        stringResource(R.string.network_preset_none), stringResource(R.string.network_preset_none_sub),
                        chosen == WITHOUT_PRESET,
                    ) { chosen = WITHOUT_PRESET }
                }
                // Its text gets shorter once someone chooses: the buttons must not slide away under it
                var buttonWidth by remember { mutableIntStateOf(0) }
                DialogActions {
                    GlassPill(stringResource(R.string.cancel), ::close, tone = ButtonTone.Ghost)
                    GlassPill(
                        if (plain) stringResource(R.string.network_preset_connect)
                        else stringResource(R.string.network_preset_connect_in, left),
                        ::confirm,
                        Modifier.focusRequester(button)
                            .onSizeChanged { if (it.width > buttonWidth) buttonWidth = it.width }
                            .widthIn(min = with(LocalDensity.current) { buttonWidth.toDp() }),
                        tone = ButtonTone.Accent, enabled = chosen != NOTHING,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    name: String, about: String, on: Boolean, isDefault: Boolean = false, recommended: Boolean = false, onClick: () -> Unit,
) {
    val defaultLabel = stringResource(R.string.presets_default)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .pressable(onClick, role = Role.RadioButton, shape = ListItemShape)
            .semantics { selected = on }
            .clip(ListItemShape).background(if (on) GlassColors.Fill2 else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlassRadio(on)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassText(name, GlassType.Label, Modifier.weight(1f, fill = false), maxLines = 2)
                if (isDefault) GlassText("★", GlassType.Label, Modifier.semantics { contentDescription = defaultLabel }, color = DefaultStar)
                if (recommended) GlassBadge(stringResource(R.string.network_preset_recommended), BadgeTone.Ok)
            }
            GlassText(about, GlassType.Small, color = GlassColors.T2)
        }
    }
}
