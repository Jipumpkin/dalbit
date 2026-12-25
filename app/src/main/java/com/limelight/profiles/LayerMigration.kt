package com.limelight.profiles

import android.content.Context
import com.limelight.LimeLog
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.nvstream.http.NvHTTP
import com.limelight.utils.CacheHelper
import java.io.StringReader
import java.util.UUID

/**
 * One-time move from settings presets linked to apps (usage profiles) to per-app settings
 * layers (liquid-glass-plan.md, step 1, "옮기기"):
 * - a preset linked to one app of one PC: its settings become that app's own settings;
 * - a preset linked to every app of a name: the same, for each known PC that has an app of
 *   that name (from the cached app lists); the link is then dropped;
 * - the active profile (a usage profile, or a network profile used on every network, a
 *   feature that was removed): its settings go into the main settings, so streams keep them;
 * - the other network profiles of that feature, those for no network at all, are deleted: nothing
 *   shows or uses them any more (docs/ui/디자인-결정.md). The backup keeps them.
 * Display presets (network profiles with a network) are not touched, nor is the active profile itself.
 *
 * [plan] only computes the result, so nothing is written if it fails; [ProfilesManager]
 * backs up the old files, then writes it.
 */
object LayerMigration {
    /** Bumped when the migration changes; the main settings remember the version done. */
    const val VERSION = 1
    const val DONE_PREF = "settings_layers_migrated"

    class App(val uuid: String?, val id: Int, val name: String)

    /** The PCs and their apps, as last seen. Only asked when a preset is linked by name. */
    interface AppDirectory {
        fun pcUuids(): List<String>
        fun apps(pcUuid: String): List<App>
    }

    class Result(
        /** Settings to write, by layer. */
        val layers: Map<SettingsLayers.Layer, Map<String, Any>>,
        /** Settings to write into the main settings. */
        val mainSettings: Map<String, Any>,
        /** Whether there was an active profile, merged into the main settings. */
        val clearActive: Boolean,
        /** Name links that matched no known app; they are dropped (the backup keeps them). */
        val unmatchedNames: List<String>,
        /** The profiles to delete: once used on every network, and not the active one. */
        val unused: Set<UUID>,
    ) {
        val isEmpty get() = layers.isEmpty() && mainSettings.isEmpty() && !clearActive && unused.isEmpty()
    }

    @JvmStatic
    fun plan(
        profiles: Map<UUID, SettingsProfile>,
        appPresets: Map<String, String>,
        activeProfileId: UUID?,
        directory: AppDirectory,
    ): Result {
        fun usagePreset(id: String?): SettingsProfile? = try {
            id?.let { profiles[UUID.fromString(it)] }?.takeIf { it.kind == SettingsProfile.KIND_USAGE }
        } catch (e: IllegalArgumentException) {
            null
        }

        val layers = LinkedHashMap<SettingsLayers.Layer, MutableMap<String, Any>>()
        fun copy(appKey: String, preset: SettingsProfile) {
            layers.getOrPut(SettingsLayers.Layer.app(appKey)) { LinkedHashMap() }.putAll(usageOptions(preset))
        }

        // Every app of a name first, so a link to this app of this PC wins (as presetForApp did)
        val unmatched = ArrayList<String>()
        val byName = appPresets.filterKeys { it.startsWith("*/") }
        if (byName.isNotEmpty()) {
            val known = directory.pcUuids().associateWith { directory.apps(it) }
            for ((key, id) in byName) {
                val preset = usagePreset(id) ?: continue
                val name = key.removePrefix("*/")
                var matched = false
                for ((pc, apps) in known) {
                    apps.filter { it.name == name }.forEach {
                        copy(ProfilesManager.appKey(pc, it.uuid, it.id), preset)
                        matched = true
                    }
                }
                if (!matched) unmatched += name
            }
        }
        for ((key, id) in appPresets) {
            if (key.startsWith("*/")) continue
            val preset = usagePreset(id) ?: continue
            copy(key, preset)
        }

        val active = activeProfileId?.let { profiles[it] }
        return Result(
            layers = layers.filterValues { it.isNotEmpty() },
            mainSettings = active?.let { kindOptions(it) } ?: emptyMap(),
            clearActive = active != null,
            unmatchedNames = unmatched,
            // A preset in a PC's own list came after the feature was gone
            unused = profiles.values.filter {
                it.kind == SettingsProfile.KIND_NETWORK && it.networkMask == 0 && it.pcUuid == null && it.uuid != activeProfileId
            }.mapTo(LinkedHashSet()) { it.uuid },
        )
    }

    private fun usageOptions(preset: SettingsProfile): Map<String, Any> =
        preset.options.orEmpty().filter { (key, value) -> value != null && key in ProfileKeys.USAGE }.mapValues { it.value!! }

    /** The settings a profile's kind may hold (ProfileKeys). */
    private fun kindOptions(profile: SettingsProfile): Map<String, Any> {
        val allowed = ProfileKeys.forKind(profile.kind)
        return profile.options.orEmpty().filter { (key, value) -> value != null && key in allowed }.mapValues { it.value!! }
    }

    /** The PCs saved on this device and their cached app lists. */
    class CachedAppDirectory(private val context: Context) : AppDirectory {
        override fun pcUuids(): List<String> = try {
            val db = ComputerDatabaseManager(context)
            try {
                db.allComputers.mapNotNull { it.uuid }
            } finally {
                db.close()
            }
        } catch (e: Exception) {
            LimeLog.warning("Settings layers: could not read the PC list: $e")
            emptyList()
        }

        override fun apps(pcUuid: String): List<App> = try {
            val raw = CacheHelper.openCacheFileForInput(context.cacheDir, "applist", pcUuid).use {
                CacheHelper.readInputStreamToString(it)
            }
            NvHTTP.getAppListByReader(StringReader(raw)).map { App(it.appUUID, it.appId, it.appName) }
        } catch (e: Exception) {
            // No cached list (never opened) or a broken one
            emptyList()
        }
    }
}
