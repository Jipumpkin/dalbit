package com.limelight.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.profiles.SettingsLayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The settings table: its own consistency, and its defaults against PreferenceConfiguration
 * (liquid-glass-plan.md, step 4-1).
 */
@Config(
    sdk = [33],
    shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class],
)
@RunWith(RobolectricTestRunner::class)
class SettingsRegistryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun rowsAreConsistent() {
        val all = SettingsRegistry.all
        assertEquals(all.map { it.key }.distinct(), all.map { it.key })
        val problems = mutableListOf<String>()
        for (spec in all) {
            val parent = spec.dependency?.let { SettingsRegistry.find(it) }
            if (spec.dependency != null && parent?.kind != SettingKind.TOGGLE) {
                problems += "${spec.key}: depends on ${spec.dependency}, which is no switch"
            }
            if (spec.kind == SettingKind.CHOICE) {
                val values = context.resources.getStringArray(spec.valuesRes)
                val names = context.resources.getStringArray(spec.entriesRes)
                if (values.size != names.size) problems += "${spec.key}: ${names.size} names, ${values.size} values"
                if (spec.default != null && spec.default !in values) problems += "${spec.key}: ${spec.default} is no choice"
            }
            if (spec.kind == SettingKind.SLIDER && spec.range == null) problems += "${spec.key}: no range"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun matchesTheDefaultsOfTheStreamSettings() {
        val read = codeDefaults()
        val problems = read.mapNotNull { (key, value) ->
            val spec = SettingsRegistry.find(key) ?: return@mapNotNull null
            if (spec.computed != null) return@mapNotNull null
            // No fallback in the code: the default PcView saves with storeDefaults applies.
            if (value == null) return@mapNotNull null
            if (spec.default == value) null else "$key: code=$value table=${spec.default}"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun storesTheDefaultsOnce() {
        val done = PreferenceManager.KEY_HAS_SET_DEFAULT_VALUES
        val mark = context.getSharedPreferences(done, Context.MODE_PRIVATE)
        // Some readers have no fallback of their own for these. Read first: reading stores values too.
        val needed = codeDefaults().filterValues { it == null }.keys
            .mapNotNull { SettingsRegistry.find(it) }.filter { it.default != null }
        assertTrue(needed.isNotEmpty())
        mark.edit().clear().commit()
        val prefs = emptyPrefs()
        prefs.edit().putString("list_fps", "90").commit()
        SettingsRegistry.storeDefaults(context)
        assertTrue(mark.getBoolean(done, false))
        assertEquals("90", prefs.getString("list_fps", null))
        for (spec in needed - SettingsRegistry.find("list_fps")!!) assertEquals(spec.key, spec.default, prefs.all[spec.key])
        // Sliders and computed defaults are left to the readers
        val left = SettingsRegistry.all.filter { it.kind == SettingKind.SLIDER || it.computed != null }.map { it.key }
        assertEquals(emptySet<String>(), prefs.all.keys intersect left.toSet())

        // Only once: a value removed later stays away
        emptyPrefs()
        SettingsRegistry.storeDefaults(context)
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun joyConSwitchReachesTheStreamSettings() {
        val prefs = emptyPrefs()
        prefs.edit().putBoolean("checkbox_enable_joyconfix", true).commit()
        assertTrue(PreferenceConfiguration.readPreferences(context, prefs).enableJoyConFix)
    }

    @Test
    fun scopeFlagsComeFromTheLayers() {
        val keys = SettingsRegistry.all.map { it.key }.toSet()
        // The Deck profile choice is stored per PC and app but has no row of its own.
        assertEquals(setOf("current_config_id", SettingsLayers.RETIRED), SettingsLayers.OVERRIDABLE - keys)
        assertEquals(11, SettingsRegistry.all.count { it.presetControlled })
    }

    private fun emptyPrefs(): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context).also { it.edit().clear().commit() }

    /** The default PreferenceConfiguration passes for each key it reads from empty settings. */
    private fun codeDefaults(): Map<String, Any?> {
        val recorder = Recorder(emptyPrefs())
        PreferenceConfiguration.readPreferences(context, recorder)
        // The only read of this key from these settings is the warp mode probe, with "" as the fallback.
        recorder.defaults.remove("frame_pacing")
        return recorder.defaults
    }

    private class Recorder(private val real: SharedPreferences) : SharedPreferences by real {
        val defaults = linkedMapOf<String, Any?>()

        private fun <T> record(key: String?, value: T): T {
            if (key != null && defaults[key] == null) defaults[key] = value
            return value
        }

        override fun getString(key: String?, defValue: String?) = real.getString(key, record(key, defValue))
        override fun getInt(key: String?, defValue: Int) = real.getInt(key, record(key, defValue))
        override fun getBoolean(key: String?, defValue: Boolean) = real.getBoolean(key, record(key, defValue))
    }
}
