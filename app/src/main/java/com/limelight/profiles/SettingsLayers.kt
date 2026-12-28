package com.limelight.profiles

import android.content.Context
import android.content.SharedPreferences

/**
 * Per-PC and per-app settings overrides: the layers between the main settings and the display
 * preset (docs/ui/디자인-결정.md 4). Each layer keeps only the settings that were changed
 * for it, so its size is the "N custom settings" a screen shows.
 *
 * Ported from DELOS-STREAM `GameSettingsStore` (GPL-3.0, same as this project): sparse
 * prefixed keys in one SharedPreferences, read back as a patch over the layer below. Dalbit
 * keeps the layers in their own file, adds the PC layer and keys apps by [ProfilesManager.appKey].
 *
 * A layer may hold any key of [OVERRIDABLE]; device settings (language, debug switches, the
 * values saved while streaming) come from the main settings only, as with profiles.
 */
class SettingsLayers(private val store: SharedPreferences) {

    /** The settings of one layer, by setting key. Only [OVERRIDABLE] keys. */
    fun values(layer: Layer): Map<String, Any> {
        val result = LinkedHashMap<String, Any>()
        for ((key, value) in store.all) {
            if (value == null || !key.startsWith(layer.prefix)) continue
            val setting = key.substring(layer.prefix.length)
            if (setting in OVERRIDABLE) result[setting] = value
        }
        return result
    }

    /** How many settings a layer changes. */
    fun count(layer: Layer): Int = values(layer).keys.count { it != RETIRED }

    fun has(layer: Layer, key: String): Boolean = store.contains(layer.prefix + key)

    fun put(layer: Layer, key: String, value: Any?) = putAll(layer, mapOf(key to value))

    /** Writes settings into a layer in one write; a null value removes the setting. */
    fun putAll(layer: Layer, values: Map<String, Any?>) {
        val editor = store.edit()
        for ((key, value) in values) {
            require(key in OVERRIDABLE) { "Not a layered setting: $key" }
            editor.putSetting(layer.prefix + key, value)
        }
        editor.apply()
    }

    fun remove(layer: Layer, key: String) {
        store.edit().remove(layer.prefix + key).apply()
    }

    /** Removes every setting of a layer ("reset all"). */
    fun clear(layer: Layer) {
        val editor = store.edit()
        store.all.keys.filter { it.startsWith(layer.prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    /**
     * Whether display presets decide resolution, frame rate and bitrate for this PC. On unless
     * turned off, which is how it worked before presets could be turned off per PC.
     */
    fun presetsEnabled(pcUuid: String?): Boolean =
        pcUuid == null || store.getBoolean(PRESETS_PREFIX + pcUuid, true)

    fun setPresetsEnabled(pcUuid: String, enabled: Boolean) {
        val editor = store.edit()
        if (enabled) editor.remove(PRESETS_PREFIX + pcUuid) else editor.putBoolean(PRESETS_PREFIX + pcUuid, false)
        editor.apply()
    }

    /** Forgets a PC: its layer, its apps' layers and its preset switch. */
    fun purgePc(pcUuid: String) {
        val prefixes = listOf(Layer.pc(pcUuid).prefix, APP + pcUuid + "/", PRESETS_PREFIX + pcUuid)
        val editor = store.edit()
        store.all.keys.filter { key -> prefixes.any { key.startsWith(it) } }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** One layer: a PC, or an app of a PC. */
    class Layer private constructor(val prefix: String) {
        override fun equals(other: Any?) = other is Layer && other.prefix == prefix
        override fun hashCode() = prefix.hashCode()
        override fun toString() = prefix

        companion object {
            @JvmStatic fun pc(pcUuid: String) = Layer("$PC$pcUuid|")

            /** An app, by [ProfilesManager.appKey] (`pcUuid/appUuid`, or `pcUuid/#appId`). */
            @JvmStatic fun app(appKey: String) = Layer("$APP$appKey|")
        }
    }

    companion object {
        const val FILE = "dalbit_settings_layers"
        private const val PC = "pc|"
        private const val APP = "app|"
        private const val PRESETS_PREFIX = "presets|"

        /** The settings a PC or an app can change. */
        /** "Optimize game settings", for GeForce Experience only. Nothing shows it any more, but what is stored is kept. */
        const val RETIRED = "checkbox_enable_sops"

        @JvmField val OVERRIDABLE: Set<String> = ProfileKeys.NETWORK + ProfileKeys.USAGE

        @JvmStatic fun of(context: Context) =
            SettingsLayers(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))

        /** Writes settings into any SharedPreferences (e.g. the main settings) with their types. */
        @JvmStatic fun writeSettings(prefs: SharedPreferences, values: Map<String, Any?>) {
            val editor = prefs.edit()
            values.forEach { (key, value) -> editor.putSetting(key, value) }
            editor.apply()
        }

        /**
         * Writes a value with the type it has. Numbers read from profile JSON come as doubles:
         * whole ones are stored as int (or long), the rest as float, as the settings read them.
         */
        internal fun SharedPreferences.Editor.putSetting(key: String, value: Any?): SharedPreferences.Editor = when (value) {
            null -> remove(key)
            // The id of a Control Deck profile is read as a long, however small it is
            is Number if key == "current_config_id" -> putLong(key, value.toLong())
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is Double -> when {
                value % 1.0 != 0.0 -> putFloat(key, value.toFloat())
                value >= Int.MIN_VALUE && value <= Int.MAX_VALUE -> putInt(key, value.toInt())
                else -> putLong(key, value.toLong())
            }
            is Number -> putLong(key, value.toLong())
            is Collection<*> -> putStringSet(key, value.mapTo(HashSet()) { it.toString() })
            else -> putString(key, value.toString())
        }
    }
}
