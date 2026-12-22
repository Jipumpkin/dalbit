// 참고: 시안 ui-prototype/build/src/Settings.html의 항목 줄. 값 표시는 옛 preferences/SeekBarPreference, TrackpadStepsPreference.
package com.limelight.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.PreferenceDetails
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.preferences.SliderRange
import com.limelight.profiles.ProfilesManager
import com.limelight.profiles.SettingsProfile
import com.limelight.ui.glass.*
import com.limelight.utils.NetworkPresetPicker
import java.text.DecimalFormat

/** Rows that store a value, as opposed to those that open something. */
internal val SettingSpec.stores: Boolean
    get() = kind != SettingKind.ACTION && kind != SettingKind.LINK

/**
 * One setting: title, badge and info button, the value, "back to what it follows", and what the
 * row does on a tap. [onOpen] opens the row's editor or action. A row a display preset decides
 * opens that preset instead ([onPreset]). In search results [mark] highlights part of the title and
 * [note] is the line under it, unless a preset decides the row.
 */
@Composable
internal fun SettingItem(
    model: SettingsModel, actions: SettingActions, spec: SettingSpec, compact: Boolean,
    onOpen: () -> Unit, onInfo: () -> Unit, onPreset: (SettingsProfile) -> Unit,
    mark: IntRange? = null, note: String? = null,
) {
    val settings = model.settings
    val title = stringResource(spec.titleRes)
    val broken = model.broken(spec)
    // A stream never uses it there, whatever is stored
    val value = if (broken) false else settings.value(spec)
    val locked = settings.locked(spec)
    val preset = settings.preset
    val enabled = settings.enabled(spec) && !broken
    val toggle = spec.kind == SettingKind.TOGGLE
    val usable = enabled && !locked
    val (badge, tone) = badge(settings.source(spec), model.scope)

    SettingRow(
        title,
        if (enabled) Modifier else Modifier.alpha(0.45f),
        badge = if (spec.stores) stringResource(badge) else null,
        badgeTone = tone,
        sub = when {
            broken -> stringResource(R.string.settings_hdr_broken)
            note != null && !locked -> note
            else -> subLine(settings, spec, locked)
        },
        value = when {
            !spec.stores -> actionValue(spec)
            toggle && !locked -> null
            else -> valueText(settings, spec, value, model.modes)
        },
        onClick = when {
            locked -> if (preset != null) ({ onPreset(preset) }) else null
            !usable -> null
            toggle -> ({ actions.set(spec, value != true) })
            else -> onOpen
        },
        shape = ListItemShape,
        valueBelow = compact,
        mark = mark,
        afterBadge = { if (spec.hasInfo) InfoButton(title, onInfo) },
    ) {
        if (toggle && !locked) {
            // A disabled toggle still shows its state; the row is dimmed
            GlassToggle(value == true, { if (usable) actions.set(spec, it) }, label = title)
        }
        when {
            locked -> if (preset != null) {
                GlassText(stringResource(R.string.settings_preset_change), GlassType.Small, color = GlassColors.AccentText, maxLines = 1)
            }
            spec.stores && settings.canReset(spec) -> GlassIconButton(
                R.drawable.gl_ic_reset, stringResource(R.string.settings_reset_one, title), { actions.reset(spec) },
                size = 44.dp, tone = ButtonTone.Fill2, iconSize = 18.dp,
            )
            // Keeps the values and toggles of all rows in line
            spec.stores && !compact -> Spacer(Modifier.width(44.dp))
        }
        if (!toggle || locked) {
            GlassIcon(
                if (spec.kind == SettingKind.LINK) R.drawable.gl_ic_link else R.drawable.gl_ic_chev,
                16.dp, tint = GlassColors.T3,
            )
        } else if (!compact) Spacer(Modifier.width(16.dp))
    }
}

@Composable
internal fun InfoButton(title: String, onInfo: () -> Unit) {
    Box(
        Modifier.size(32.dp).pressable(onInfo, label = stringResource(R.string.settings_info, title), shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(R.drawable.gl_ic_info, 16.dp, tint = GlassColors.T3) }
}

/** Is there more to say than the row shows? Rows that open something show their summary already. */
internal val SettingSpec.hasInfo: Boolean
    get() = PreferenceDetails.detailOf(key) != 0 || PreferenceDetails.hostSettingOf(key) != 0 || (stores && summaryRes != 0)

internal fun badge(source: ValueSource, scope: Scope): Pair<Int, BadgeTone> = when (source) {
    ValueSource.DEFAULT -> R.string.settings_badge_default to BadgeTone.Neutral
    ValueSource.GLOBAL ->
        (if (scope == Scope.GLOBAL) R.string.settings_badge_changed else R.string.settings_badge_follows_global) to BadgeTone.Neutral
    ValueSource.PC ->
        if (scope == Scope.PC) R.string.settings_badge_pc to BadgeTone.Teal
        else R.string.settings_badge_follows_pc to BadgeTone.Neutral
    ValueSource.APP -> R.string.settings_badge_app to BadgeTone.Accent
    ValueSource.PRESET -> R.string.settings_badge_preset to BadgeTone.Ok
}

@Composable
private fun subLine(settings: ScopedSettings, spec: SettingSpec, locked: Boolean): String? {
    val network = settings.network
    return when {
        locked && network == null -> stringResource(R.string.settings_preset_checking)
        locked && network != null -> stringResource(
            R.string.settings_preset_row,
            NetworkPresetPicker.getNetworkName(LocalContext.current, network), settings.preset?.name.orEmpty(),
        )
        settings.target == null && spec.presetControlled -> stringResource(R.string.settings_preset_global_row)
        // Only the presets themselves say which one: a PC can have its own
        spec.key == PreferenceConfiguration.METERED_BITRATE_PREF_STRING && NetworkPresetPicker.isEnabled(LocalContext.current) ->
            stringResource(R.string.settings_preset_metered_row)
        // Without a value, the title alone does not say what opens
        !spec.stores && spec.summaryRes != 0 -> stringResource(spec.summaryRes)
        else -> null
    }
}

/** What an action row is set to now: the presets of a network, how many presets there are. */
@Composable
private fun actionValue(spec: SettingSpec): String? {
    val manager = ProfilesManager.getInstance()
    val network = spec.assignedNetwork
    return when {
        network != null -> {
            val default = manager.getDefaultPresetForNetwork(network)
            val names = manager.getPresetsForNetwork(network).map {
                if (it === default) stringResource(R.string.network_preset_assign_default_name, it.name.orEmpty())
                else it.name.orEmpty()
            }
            if (names.isEmpty()) stringResource(R.string.settings_none) else names.joinToString()
        }
        spec.key == "pref_profiles_overview" ->
            stringResource(R.string.profiles_overview_counts, manager.usageProfiles.size)
        else -> null
    }
}

/** The network whose presets the row picks (pref_network_preset_0…2), or null. */
internal val SettingSpec.assignedNetwork: Int?
    get() = key.removePrefix(PreferenceConfiguration.NETWORK_PRESET_ASSIGN_PREFIX).takeIf { it != key }?.toIntOrNull()

@Composable
internal fun valueText(settings: ScopedSettings, spec: SettingSpec, value: Any?, modes: DeviceModes? = null): String {
    val range = spec.range
    return when {
        value is Boolean -> stringResource(if (value) R.string.settings_on else R.string.settings_off)
        value is Int && range != null ->
            if (value == 0 && spec.key == PreferenceConfiguration.METERED_BITRATE_PREF_STRING) {
                val bitrate = settings.value(SettingsRegistry.find("seekbar_bitrate_kbps")!!) as Int
                stringResource(R.string.metered_bitrate_quarter, numberText(range, bitrate / 4))
            } else numberText(range, value)
        value?.toString().isNullOrBlank() -> stringResource(R.string.settings_none)
        spec.kind == SettingKind.TRACKPAD_STEPS ->
            (PreferenceConfiguration.parseTrackpadSpeedSteps(value.toString())
                ?: PreferenceConfiguration.parseTrackpadSpeedSteps(PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS))
                .joinToString(" · ")
        spec.entriesRes != 0 -> {
            val context = LocalContext.current
            // Only a new configuration (language) or value can change the names
            remember(LocalConfiguration.current, settings, value, modes) {
                val now = choiceValue(spec, value)
                choices(context, settings, spec, modes).firstOrNull { it.value == now }?.name ?: value.toString()
            }
        }
        else -> value.toString()
    }
}

/** The stored choice as the list has it: old frame pacing values count as the one that replaced them. */
internal fun choiceValue(spec: SettingSpec, value: Any?): String? =
    if (spec.key == "frame_pacing") PreferenceConfiguration.normalizeFramePacing(value?.toString()) else value?.toString()

/** 20000 → "20" for a range that divides by 1000. */
internal fun SliderRange.number(value: Int): String =
    DecimalFormat("0.##", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(value / divisor.toDouble())

@Composable
internal fun SliderRange.unitText(): String = if (unitRes != 0) stringResource(unitRes).trim() else unit.trim()

@Composable
internal fun numberText(range: SliderRange, value: Int): String {
    val unit = range.unitText()
    // "100%" but "20 Mbps"
    return range.number(value) + (if (unit.isEmpty() || unit == "%") "" else " ") + unit
}
