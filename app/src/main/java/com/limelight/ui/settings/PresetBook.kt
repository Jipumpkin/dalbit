// 참고: 저장 규칙은 옛 EditProfileActivity.java, 목록과 기본값은 profiles/ProfilesManager.java.
package com.limelight.ui.settings

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.ProfilesManager
import com.limelight.profiles.SettingsLayers
import com.limelight.profiles.SettingsProfile
import com.limelight.profiles.StreamTarget
import com.limelight.utils.NetworkPresetPicker
import com.limelight.utils.NetworkProfileDetector
import java.util.UUID

/** The kinds of connection a preset can be for, in the order they are shown. */
internal val Networks = listOf(
    NetworkProfileDetector.PROFILE_LOCAL,
    NetworkProfileDetector.PROFILE_REMOTE,
    NetworkProfileDetector.PROFILE_METERED,
)

/**
 * The display presets of a PC or, with [pc] null, the shared ones used by PCs that have none of
 * their own. The first change to a PC's presets copies the shared ones for it.
 */
class PresetBook(private val context: Context, val pc: String?) {
    private val manager = ProfilesManager.getInstance()

    /** The switch for all PCs. */
    var onEverywhere: Boolean
        get() = NetworkPresetPicker.isEnabled(context)
        set(on) = setGlobal(PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, on)

    /** This PC's own switch, which counts only while [onEverywhere]; the same one for the shared presets. */
    var on: Boolean
        get() = onEverywhere && SettingsLayers.of(context).presetsEnabled(pc)
        set(on) { if (pc == null) onEverywhere = on else SettingsLayers.of(context).setPresetsEnabled(pc, on) }

    /** Ask before connecting when a network has several presets. For all PCs. */
    var asks: Boolean
        get() = ScopedSettings(context, null, null).value(global(PreferenceConfiguration.NETWORK_PRESET_PICKER_PREF_STRING)) == true
        set(on) = setGlobal(PreferenceConfiguration.NETWORK_PRESET_PICKER_PREF_STRING, on)

    private fun global(key: String) = SettingsRegistry.find(key)!!
    private fun setGlobal(key: String, on: Boolean) { ScopedSettings(context, null, null).set(global(key), on) }

    val presets: List<SettingsProfile> get() = manager.getPcPresets(pc)

    fun of(network: Int): List<SettingsProfile> = manager.getPresetsForNetwork(pc, network)

    fun default(network: Int): SettingsProfile? = manager.getDefaultPresetForNetwork(pc, network)

    /** Is this a PC that uses the shared presets for lack of its own? */
    val shared: Boolean get() = pc != null && !manager.hasOwnPresets(pc) && presets.isNotEmpty()

    /** Would the PC use the shared presets again without [preset]? */
    fun lastOwn(preset: SettingsProfile): Boolean =
        pc != null && manager.profiles.isNotEmpty() && presets.all { it.uuid == preset.uuid }

    fun edit(preset: SettingsProfile) = PresetDraft(
        context, pc, preset.uuid, preset.name.orEmpty(), preset.networkMask, preset.options.orEmpty(),
    )

    /** A new preset with the values the PC has without one. [baseName] is numbered when it is taken. */
    fun create(network: Int, baseName: String) = PresetDraft(context, pc, null, freeName(baseName), 1 shl network, emptyMap())

    fun duplicate(preset: SettingsProfile): PresetDraft =
        PresetDraft(context, pc, null, freeName(preset.name.orEmpty()), preset.networkMask, preset.options.orEmpty())

    private fun freeName(base: String): String {
        val taken = presets.map { it.name }.toSet()
        return if (base.isNotBlank() && base !in taken) base
        else generateSequence(2) { it + 1 }.map { "$base $it".trim() }.first { it !in taken }
    }

    fun save(draft: PresetDraft) {
        check(draft.valid) { "A preset needs a name and a network" }
        val old = draft.uuid?.let(::own)
        val now = System.currentTimeMillis()
        val preset = old ?: SettingsProfile(UUID.randomUUID(), "", now, now, LinkedHashMap()).also {
            // Before adding: the PC's other presets come first, and stay when this is its first own one
            if (pc != null) manager.ensureOwnPresets(pc)
            it.kind = SettingsProfile.KIND_NETWORK
            it.pcUuid = pc
        }
        preset.name = draft.name.trim()
        preset.options = LinkedHashMap(draft.settings.presetOptions())
        preset.modifiedUtc = now
        manager.setNetworkTags(preset, draft.networks, preset.defaultNetworkMask)
        manager.update(preset)
        manager.save(context)
    }

    fun delete(preset: SettingsProfile) {
        manager.delete((own(preset.uuid) ?: return).uuid)
        manager.save(context)
    }

    fun makeDefault(preset: SettingsProfile, network: Int) {
        manager.setDefaultForNetwork(network, (own(preset.uuid) ?: return).uuid)
        manager.save(context)
    }

    /** To place [to] among the presets of [network]. */
    fun move(preset: SettingsProfile, network: Int, to: Int) {
        manager.movePreset((own(preset.uuid) ?: return).uuid, network, to)
        manager.save(context)
    }

    /** The preset to change: a shared one becomes the PC's copy of it. Null when it is gone. */
    private fun own(uuid: UUID): SettingsProfile? {
        val i = presets.indexOfFirst { it.uuid == uuid }
        if (i < 0) return null
        // The copies keep the order
        return if (pc == null) presets[i] else manager.ensureOwnPresets(pc)[i]
    }
}

/** A preset being edited; [PresetBook.save] stores it. [uuid] is null for a new one. */
@Stable
class PresetDraft internal constructor(
    private val context: Context, private val pc: String?, val uuid: UUID?,
    name: String, networks: Int, options: Map<String, Any>,
) {
    private val preset = SettingsProfile(uuid ?: UUID.randomUUID(), name, 0, 0, LinkedHashMap(options))

    var name by mutableStateOf(name)
    var networks by mutableIntStateOf(networks)
        private set
    /** A new object after every change, so the rows read again. */
    var settings by mutableStateOf(read())
        private set

    private val startName = name
    private val startNetworks = networks
    private val startOptions = options()

    val changed: Boolean
        get() = name.trim() != startName.trim() || networks != startNetworks || options() != startOptions
    val valid: Boolean get() = name.isNotBlank() && networks != 0

    fun isFor(network: Int): Boolean = networks and (1 shl network) != 0
    fun toggle(network: Int) { networks = networks xor (1 shl network) }

    /** Returns the new bitrate when it changed along (see [ScopedSettings.set]). */
    fun set(spec: SettingSpec, value: Any): Int? = settings.set(spec, value).also { settings = read() }

    fun reset(spec: SettingSpec) {
        settings.reset(spec)
        settings = read()
    }

    /** To compare: a preset read from JSON has doubles where the editors store whole numbers. */
    private fun options() = settings.presetOptions().mapValues { (_, value) -> (value as? Number)?.toDouble() ?: value }

    private fun read() = ScopedSettings(context, pc?.let { StreamTarget.pc(it) }, null, preset)
}
