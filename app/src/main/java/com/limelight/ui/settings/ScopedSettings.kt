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
import com.limelight.ui.ThemeMode
import com.limelight.utils.NetworkPresetPicker

private const val BITRATE = "seekbar_bitrate_kbps"
private const val RESOLUTION = "list_resolution"
private const val FPS = "list_fps"

/** Where the value a row shows comes from. */
enum class ValueSource { DEFAULT, GLOBAL, PC, APP, PRESET }

/**
 * The settings as one scope sees them: everything ([target] null), a PC, or an app of a PC.
 * Values are read through [ProfilesManager.overlay], the same merge a stream starts with, so the
 * screen cannot disagree with the stream. Writes go to this scope's own layer only.
 *
 * [network] is the kind of connection to the PC now (NetworkProfileDetector.PROFILE_*), or null
 * while it is being worked out. A display preset is applied on top of the layers.
 *
 * With [edited] these are the settings of that display preset, for the preset editor: what it holds
 * comes first, whether or not [target] uses presets, and changes go into its options in memory.
 * Nothing is stored until the preset is (see PresetBook).
 */
class ScopedSettings(
    private val context: Context,
    val target: StreamTarget?,
    val network: Int?,
    private val edited: SettingsProfile? = null,
) {
    private val layers = SettingsLayers.of(context)
    private val main: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val manager = ProfilesManager.getInstance()
    private val ownLayer: SettingsLayers.Layer? = target?.let { it.appLayer ?: it.pcLayer }

    /** Do display presets decide the network settings here? As Game.selectNetworkPreset. */
    val presetsOn: Boolean =
        edited == null && target != null && NetworkPresetPicker.isEnabled(context) && layers.presetsEnabled(target.pcUuid)

    /** The preset a stream started now would use. */
    val preset: SettingsProfile? =
        if (presetsOn && network != null) manager.getDefaultPresetForNetwork(target!!.pcUuid, network) else null

    private val presetKeys: Set<String> = preset?.options?.filterValues { it != null }?.keys.orEmpty()
        .intersect(ProfileKeys.forKind(preset?.kind ?: SettingsProfile.KIND_NETWORK))
    private val effective: SharedPreferences = manager.overlay(context, preset, target)
    private val editedValues: Map<String, Any> = edited?.options.orEmpty()
        .filter { (key, value) -> value != null && key in ProfileKeys.NETWORK }
    private val values: Map<String, *> = effective.all + editedValues
    private val pcValues = target?.let { layers.values(it.pcLayer) }.orEmpty()
    private val appValues = target?.appLayer?.let { layers.values(it) }.orEmpty()
    private val own: Map<String, Any> = if (target?.appKey != null) appValues else pcValues

    /** Is the row a setting this scope can have? */
    fun offers(spec: SettingSpec): Boolean =
        if (edited != null) spec.key in ProfileKeys.NETWORK else target == null || spec.overridable

    /** Decided by a display preset, so not changed here. Undecided while the network is unknown. */
    fun locked(spec: SettingSpec): Boolean =
        spec.key in presetKeys || (presetsOn && network == null && spec.presetControlled)

    fun source(spec: SettingSpec): ValueSource = when {
        locked(spec) || spec.key in editedValues -> ValueSource.PRESET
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
            else -> if (spec.key == ThemeMode.KEY) ThemeMode.used(raw.toString()) else raw.toString()
        }
    }

    fun default(spec: SettingSpec): Any? =
        if (spec.key == BITRATE) {
            // The registry's formula reads the running stream's settings; use this scope's.
            PreferenceConfiguration.getDefaultBitrate(text(RESOLUTION), text(FPS))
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
    fun canReset(spec: SettingSpec): Boolean = when {
        locked(spec) -> false
        // A preset always says what these are; without them it would decide nothing
        edited != null -> spec.key in editedValues && spec.key !in ProfilesManager.PINNED_KEYS
        target == null -> source(spec) == ValueSource.GLOBAL
        else -> spec.key in own
    }

    /** How many of [specs] this scope changes. Zero for the global scope, which has no badge. */
    fun changed(specs: Collection<SettingSpec>): Int =
        if (target == null) 0 else specs.count { it.key in own && !locked(it) }

    /** Anything for "reset all", settings hidden behind a preset included. */
    val hasOwnValues: Boolean get() = own.keys.any { SettingsRegistry.find(it) != null }

    /** What the row shows once this scope's own value is gone: the PC's, the global one or the default. */
    fun inherited(spec: SettingSpec): Any? {
        val below = when {
            edited != null -> ScopedSettings(context, target, null)
            target == null -> null
            target.appLayer != null -> ScopedSettings(context, StreamTarget.pc(target.pcUuid), null)
            else -> ScopedSettings(context, null, null)
        } ?: return default(spec)
        // Worked out from this scope's resolution, not from that of the scope below
        if (spec.key == BITRATE && !below.hasBitrate) return default(spec)
        return below.value(spec)
    }

    private val hasBitrate: Boolean get() = ((values[BITRATE] as? Number)?.toInt() ?: 0) != 0

    /**
     * Stores [value] in this scope. A new resolution or frame rate also sets the bitrate to what
     * suits it, as the old settings do; the new bitrate is returned so the screen can say so. Null
     * when it did not change, or when no bitrate is stored and it follows on its own.
     */
    fun set(spec: SettingSpec, value: Any): Int? {
        check(!locked(spec)) { "Decided by the display preset: ${spec.key}" }
        val bitrate = if (value != value(spec)) bitrateFor(spec, value.toString()) else null
        write(if (bitrate == null) mapOf(spec.key to value) else mapOf(spec.key to value, BITRATE to bitrate))
        return bitrate
    }

    private fun bitrateFor(spec: SettingSpec, value: String): Int? {
        if (!hasBitrate || locked(SettingsRegistry.find(BITRATE)!!)) return null
        val now = value(SettingsRegistry.find(BITRATE)!!)
        return when (spec.key) {
            RESOLUTION -> PreferenceConfiguration.getDefaultBitrate(value, text(FPS))
            FPS -> PreferenceConfiguration.getDefaultBitrate(text(RESOLUTION), value)
            else -> null
        }?.takeIf { it != now }
    }

    fun reset(spec: SettingSpec) {
        if (edited != null) return write(mapOf(spec.key to null))
        val changes = mutableMapOf<String, Any?>(
            // Write a fixed default back: some settings are read without a fallback (custom_refresh_rate)
            spec.key to if (ownLayer == null) spec.default else null,
        )
        // The bitrate that came with the resolution goes with it; one the user chose stays
        if (spec.key == RESOLUTION || spec.key == FPS) {
            val bitrate = SettingsRegistry.find(BITRATE)!!
            val ownBitrate = if (ownLayer == null) main.all[BITRATE] else own[BITRATE]
            if (ownBitrate != null && ownBitrate == default(bitrate) && !locked(bitrate)) changes[BITRATE] = null
        }
        write(changes)
    }

    /** What [edited] has to hold to be stored: its own options, and those every preset has. */
    fun presetOptions(): Map<String, Any> =
        ProfilesManager.PINNED_KEYS.mapNotNull { key -> value(SettingsRegistry.find(key)!!)?.let { key to it } }.toMap() +
            editedValues

    /** A setting another app has and this one would take over. [replaces]: one this app has its own value for. */
    class Importable(val spec: SettingSpec, val value: Any, val replaces: Boolean)

    /**
     * What the app [source] changes and this one can take over: not what a display preset decides
     * here, nor what is the same already. In the order of the screen.
     */
    fun importable(source: StreamTarget): List<Importable> {
        val theirs = source.appLayer?.let { layers.values(it) }.orEmpty()
        return SettingsRegistry.all.filter { it.overridable && !locked(it) }.mapNotNull { spec ->
            theirs[spec.key]?.takeIf { it != own[spec.key] }?.let { Importable(spec, it, spec.key in own) }
        }
    }

    /** Takes over all of [importable]. */
    fun importFrom(source: StreamTarget) {
        check(edited == null && target?.appKey != null) { "Only an app takes over another's settings" }
        write(importable(source).associate { it.spec.key to it.value })
    }

    private fun write(changes: Map<String, Any?>) {
        if (edited != null) {
            val options = LinkedHashMap(edited.options.orEmpty())
            for ((key, value) in changes) if (value == null) options.remove(key) else options[key] = value
            edited.options = options
            return
        }
        val layer = ownLayer
        if (layer == null) SettingsLayers.writeSettings(main, changes) else layers.putAll(layer, changes)
    }

    /**
     * Forgets this scope's settings. Only those of this screen: the layer also holds the Control
     * Deck chosen for the app (current_config_id), which no row here would explain.
     */
    fun resetAll() {
        if (edited != null) return
        val layer = ownLayer ?: return
        layers.putAll(layer, own.keys.filter { SettingsRegistry.find(it) != null }.associateWith { null })
    }
}
