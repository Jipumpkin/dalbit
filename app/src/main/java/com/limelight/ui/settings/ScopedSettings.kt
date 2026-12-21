// 참고: 값 합치기는 profiles/ProfilesManager.overlay(스트림이 쓰는 것)를 그대로 부른다. 배지 구분은 시안 Settings.html.
package com.limelight.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.ProfileKeys
import com.limelight.profiles.ProfilesManager
import com.limelight.profiles.SettingsLayers
import com.limelight.profiles.SettingsProfile
import com.limelight.profiles.StreamTarget
import com.limelight.utils.NetworkPresetPicker

private const val BITRATE = "seekbar_bitrate_kbps"

/** Where the value a row shows comes from. */
enum class ValueSource { DEFAULT, GLOBAL, PC, APP, PRESET }

/**
 * The settings as one scope sees them: everything ([target] null), a PC, or an app of a PC.
 * Values are read through [ProfilesManager.overlay], the same merge a stream starts with, so the
 * screen cannot disagree with the stream. Writes go to this scope's own layer only.
 *
 * [network] is the kind of connection to the PC now (NetworkProfileDetector.PROFILE_*), or null
 * while it is being worked out. A display preset is applied on top of the layers.
 */
class ScopedSettings(
    private val context: Context,
    val target: StreamTarget?,
    val network: Int?,
) {
    private val layers = SettingsLayers.of(context)
    private val main: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val manager = ProfilesManager.getInstance()
    private val ownLayer: SettingsLayers.Layer? = target?.let { it.appLayer ?: it.pcLayer }

    /** Do display presets decide the network settings here? As Game.selectNetworkPreset. */
    val presetsOn: Boolean =
        target != null && NetworkPresetPicker.isEnabled(context) && layers.presetsEnabled(target.pcUuid)

    /** The preset a stream started now would use. */
    val preset: SettingsProfile? =
        if (presetsOn && network != null) manager.getDefaultPresetForNetwork(target!!.pcUuid, network) else null

    private val presetKeys: Set<String> = preset?.options?.filterValues { it != null }?.keys.orEmpty()
        .intersect(ProfileKeys.forKind(preset?.kind ?: SettingsProfile.KIND_NETWORK))
    private val effective: SharedPreferences = manager.overlay(context, preset, target)
    private val values: Map<String, *> = effective.all
    private val pcValues = target?.let { layers.values(it.pcLayer) }.orEmpty()
    private val appValues = target?.appLayer?.let { layers.values(it) }.orEmpty()
    private val own: Map<String, Any> = if (target?.appKey != null) appValues else pcValues

    /** Is the row a setting this scope can have? */
    fun offers(spec: SettingSpec): Boolean = target == null || spec.overridable

    /** Decided by a display preset, so not changed here. Undecided while the network is unknown. */
    fun locked(spec: SettingSpec): Boolean =
        spec.key in presetKeys || (presetsOn && network == null && spec.presetControlled)

    fun source(spec: SettingSpec): ValueSource = when {
        locked(spec) -> ValueSource.PRESET
        spec.key in appValues -> ValueSource.APP
        spec.key in pcValues -> ValueSource.PC
        target != null -> ValueSource.GLOBAL
        // Opening the PC list stores every default (setDefaultValues): compare, do not just look
        main.contains(spec.key) && value(spec) != default(spec) -> ValueSource.GLOBAL
        else -> ValueSource.DEFAULT
    }

    /** The value a stream would use: Boolean, Int or String; null when there is none. */
    fun value(spec: SettingSpec): Any? {
        val raw = values[spec.key] ?: return default(spec)
        return when (spec.kind) {
            SettingKind.TOGGLE -> raw as? Boolean ?: default(spec)
            // A preset read from JSON has doubles. Bitrate 0 means "work it out".
            SettingKind.SLIDER -> (raw as? Number)?.toInt()
                ?.takeUnless { it == 0 && spec.key == BITRATE }
                ?: default(spec)
            else -> raw.toString()
        }
    }

    private fun default(spec: SettingSpec): Any? =
        if (spec.key == BITRATE) {
            // The registry's formula reads the running stream's settings; use this scope's.
            PreferenceConfiguration.getDefaultBitrate(text("list_resolution"), text("list_fps"))
        } else {
            spec.defaultValue(context, effective)
        }

    private fun text(key: String): String =
        values[key]?.toString() ?: SettingsRegistry.find(key)!!.default.toString()

    /** Off because the toggle it depends on is off. */
    fun enabled(spec: SettingSpec): Boolean {
        val on = spec.dependency?.let { SettingsRegistry.find(it) } ?: return true
        return value(on) != false && enabled(on)
    }

    /** Can the row go back to what is under it (or to the default, for the global scope)? */
    fun canReset(spec: SettingSpec): Boolean = !locked(spec) &&
        if (target == null) source(spec) == ValueSource.GLOBAL else spec.key in own

    /** How many of [specs] this scope changes. Zero for the global scope, which has no badge. */
    fun changed(specs: Collection<SettingSpec>): Int =
        if (target == null) 0 else specs.count { it.key in own && !locked(it) }

    /** Anything for "reset all", settings hidden behind a preset included. */
    val hasOwnValues: Boolean get() = own.keys.any { SettingsRegistry.find(it) != null }

    fun set(spec: SettingSpec, value: Any) {
        check(!locked(spec)) { "Decided by the display preset: ${spec.key}" }
        val layer = ownLayer
        if (layer == null) SettingsLayers.writeSettings(main, mapOf(spec.key to value))
        else layers.put(layer, spec.key, value)
    }

    fun reset(spec: SettingSpec) {
        val layer = ownLayer
        // Write a fixed default back: some settings are read without a fallback (custom_refresh_rate)
        if (layer == null) SettingsLayers.writeSettings(main, mapOf(spec.key to spec.default))
        else layers.remove(layer, spec.key)
    }

    /**
     * Forgets this scope's settings. Only those of this screen: the layer also holds the Control
     * Deck chosen for the app (current_config_id), which no row here would explain.
     */
    fun resetAll() {
        val layer = ownLayer ?: return
        layers.putAll(layer, own.keys.filter { SettingsRegistry.find(it) != null }.associateWith { null })
    }
}
