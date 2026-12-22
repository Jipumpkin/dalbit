package com.limelight.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.R
import com.limelight.profiles.SettingsLayers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * The settings table against preferences.xml and PreferenceConfiguration
 * (liquid-glass-plan.md, step 4-1). Writes the comparison to build/reports/dalbit/settings-registry.md.
 */
@Config(
    sdk = [33],
    shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class],
)
@RunWith(RobolectricTestRunner::class)
class SettingsRegistryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class XmlRow(val tag: String, val section: String, val attrs: Map<String, Pair<String, Int>>) {
        fun text(name: String) = attrs[name]?.first
        fun res(name: String) = attrs[name]?.second ?: 0
        fun int(name: String, fallback: Int) = text(name)?.toInt() ?: fallback
    }

    private var categories = mutableListOf<String>()

    private fun readXml(): List<XmlRow> {
        val parser = context.resources.getXml(R.xml.preferences)
        val rows = mutableListOf<XmlRow>()
        categories = mutableListOf()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name == "PreferenceScreen") continue
            val attrs = (0 until parser.attributeCount).associate { i ->
                val res = parser.getAttributeResourceValue(i, 0)
                val value = if (res != 0) "@$res" else parser.getAttributeValue(i)
                parser.getAttributeName(i) to (value to res)
            }
            val tag = parser.name.substringAfterLast('.')
            if (tag == "CollapsiblePreferenceCategory") {
                categories += attrs.getValue("key").first
                continue
            }
            rows += XmlRow(tag, categories.last(), attrs)
        }
        return rows
    }

    private fun kindOf(row: XmlRow): SettingKind = when (row.tag) {
        "CheckBoxPreference", "SmallIconCheckboxPreference" -> SettingKind.TOGGLE
        "ListPreference", "LanguagePreference" -> SettingKind.CHOICE
        "SeekBarPreference" -> SettingKind.SLIDER
        "EditTextPreference" -> SettingKind.TEXT
        "WebLauncherPreference" -> SettingKind.LINK
        "TrackpadStepsPreference" -> SettingKind.TRACKPAD_STEPS
        // A plain row that stores a value of its own
        "Preference" -> if (row.text("key") == "edit_diy_w_h") SettingKind.TEXT else SettingKind.ACTION
        else -> error("Unknown preference type ${row.tag}")
    }

    @Test
    fun matchesTheXml() {
        val xml = readXml()
        assertEquals(xml.map { it.text("key") }, SettingsRegistry.all.map { it.key })
        assertEquals(categories, SettingSection.values().map { it.xmlKey })

        val problems = mutableListOf<String>()
        fun check(key: String, what: String, expected: Any?, actual: Any?) {
            if (expected != actual) problems += "$key $what: xml=$expected table=$actual"
        }
        for (row in xml) {
            val spec = SettingsRegistry.find(row.text("key")!!)!!
            check(spec.key, "kind", kindOf(row), spec.kind)
            check(spec.key, "section", row.section, spec.section.xmlKey)
            check(spec.key, "title", row.res("title"), spec.titleRes)
            check(spec.key, "summary", row.res("summary"), spec.summaryRes)
            check(spec.key, "dependency", row.text("dependency"), spec.dependency)
            check(spec.key, "entries", row.res("entries"), spec.entriesRes)
            check(spec.key, "entryValues", row.res("entryValues"), spec.valuesRes)

            val xmlDefault = row.text("defaultValue")
            if (xmlDefault != null) {
                val value = spec.defaultValue(context, emptyPrefs())
                check(spec.key, "default", xmlDefault, value?.toString())
            }
            if (spec.kind == SettingKind.SLIDER) {
                val range = spec.range!!
                check(spec.key, "min", row.int("min", 1), range.min)
                check(spec.key, "max", row.int("max", 100), range.max)
                check(spec.key, "step", row.int("step", 1), range.step)
                check(spec.key, "divisor", row.int("divisor", 1), range.divisor)
                check(spec.key, "keyStep", row.int("keyStep", 0), range.keyStep)
                check(spec.key, "manualMax", row.int("manualMax", 0), range.manualMax)
                check(spec.key, "unit res", row.res("text"), range.unitRes)
                if (row.res("text") == 0) check(spec.key, "unit", row.text("text") ?: "", range.unit)
            }
            if (spec.kind == SettingKind.LINK) {
                check(spec.key, "url res", row.res("url"), spec.urlRes)
                if (row.res("url") == 0) check(spec.key, "url", row.text("url"), spec.url)
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun matchesTheDefaultsOfTheStreamSettings() {
        val read = codeDefaults()
        val problems = read.mapNotNull { (key, value) ->
            val spec = SettingsRegistry.find(key) ?: return@mapNotNull null
            if (spec.computed != null) return@mapNotNull null
            // No fallback in the code: the XML default, saved by setDefaultValues (PcView), applies.
            if (value == null) return@mapNotNull null
            if (spec.default == value) null else "$key: code=$value table=${spec.default}"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** For step 4-7: the table can store the defaults once the XML is gone. */
    @Test
    fun storesTheDefaultsTheXmlStores() {
        val done = PreferenceManager.KEY_HAS_SET_DEFAULT_VALUES
        val mark = context.getSharedPreferences(done, Context.MODE_PRIVATE)
        fun stored(store: () -> Unit): Map<String, Any?> {
            mark.edit().clear().commit()
            emptyPrefs().edit().putString("list_fps", "90").commit()
            store()
            assertTrue(mark.getBoolean(done, false))
            return PreferenceManager.getDefaultSharedPreferences(context).all.toSortedMap()
        }
        val xml = stored { PreferenceManager.setDefaultValues(context, R.xml.preferences, false) }
        val table = stored { SettingsRegistry.storeDefaults(context) }
        assertEquals("90", table["list_fps"])
        // Computed in the table; readPreferences works it out when nothing is stored
        assertEquals(xml - "checkbox_gamepad_motion_sensors", table)

        // Only once: a value removed later stays away, as with the XML
        emptyPrefs()
        SettingsRegistry.storeDefaults(context)
        assertTrue(PreferenceManager.getDefaultSharedPreferences(context).all.isEmpty())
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
        // The Deck profile choice is stored per PC and app but has no row in the XML.
        assertEquals(setOf("current_config_id"), SettingsLayers.OVERRIDABLE - keys)
        assertEquals(11, SettingsRegistry.all.count { it.presetControlled })
    }

    @Test
    fun writeComparison() {
        val xml = readXml().associateBy { it.text("key")!! }
        val code = codeDefaults()
        val all = SettingsRegistry.all
        val out = StringBuilder()
        out.appendLine("# 설정 등록표 대조\n")
        out.appendLine("| 항목 | xml | 등록표 |\n|---|---|---|")
        out.appendLine("| 키가 있는 항목 | ${xml.size} | ${all.size} |")
        out.appendLine("| 범주 | ${categories.size} | ${SettingSection.values().size} |")
        for (kind in SettingKind.values()) {
            out.appendLine("| $kind | ${xml.values.count { kindOf(it) == kind }} | ${all.count { it.kind == kind }} |")
        }
        out.appendLine("\n| 새 범주 | 항목 | 범위 가능 | 프리셋이 정함 |\n|---|---|---|---|")
        for (group in listOf<SettingGroup?>(*SettingGroup.values(), null)) {
            val rows = all.filter { it.group == group }
            out.appendLine("| ${group ?: "(프로필 편집 전용)"} | ${rows.size} | " +
                "${rows.count { it.overridable }} | ${rows.count { it.presetControlled }} |")
        }
        out.appendLine("\n코드 기본값은 `PreferenceConfiguration.readPreferences`가 실제로 읽는 값이다. `-`는 그 경로에서 읽지 않는 키.\n")
        out.appendLine("| 키 | 범주 | 종류 | xml 기본값 | 코드 기본값 | 등록표 | 범위 | 프리셋 |\n|---|---|---|---|---|---|---|---|")
        for (spec in all) {
            val stored = spec.kind != SettingKind.ACTION && spec.kind != SettingKind.LINK
            val table = when {
                !stored -> "-"
                spec.computed != null -> "계산(${spec.defaultValue(context, emptyPrefs())})"
                else -> "`${spec.default}`"
            }
            out.appendLine("| ${spec.key} | ${spec.group ?: "-"} | ${spec.kind} | " +
                "${xml.getValue(spec.key).text("defaultValue")?.let { "`$it`" } ?: "-"} | " +
                "${if (spec.key in code) "`${code[spec.key]}`" else "-"} | $table | " +
                "${if (spec.overridable) "O" else ""} | ${if (spec.presetControlled) "O" else ""} |")
        }
        File("build/reports/dalbit").apply { mkdirs() }.resolve("settings-registry.md").writeText(out.toString())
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
