package com.limelight.profiles

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.shadows.ShadowGameManager
import com.limelight.shadows.ShadowMoonBridge
import com.limelight.ui.settings.AppChoice
import com.limelight.ui.settings.PcChoice
import com.limelight.ui.settings.ScopedSettings
import com.limelight.ui.settings.SettingsModel
import com.limelight.ui.settings.ValueSource
import com.limelight.utils.NetworkProfileDetector
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The new settings screen's scopes (liquid-glass-plan.md, step 4-2): a value changed for a PC or an
 * app is stored there only, and a stream prepared the way Game does it reads what the screen shows.
 * In this package to reset [ProfilesManager.instance].
 */
@Config(sdk = [33], shadows = [ShadowMoonBridge::class, ShadowGameManager::class])
@RunWith(RobolectricTestRunner::class)
class NewSettingsScopeTest {
    private lateinit var context: Context
    private lateinit var main: SharedPreferences
    private lateinit var layers: SettingsLayers
    private lateinit var model: SettingsModel

    private val pcA = PcChoice("pc-a", "PC A", null, 0)
    private val pcB = PcChoice("pc-b", "PC B", null, 0)
    private val app1 = AppChoice(ProfilesManager.appKey("pc-a", "app-1", 1), "App 1")
    private val app2 = AppChoice(ProfilesManager.appKey("pc-a", "app-2", 2), "App 2")

    private val local = NetworkProfileDetector.PROFILE_LOCAL
    private val remote = NetworkProfileDetector.PROFILE_REMOTE

    private fun spec(key: String) = SettingsRegistry.find(key)!!

    companion object {
        @BeforeClass @JvmStatic fun suppressLogs() = TestLogSuppressor.install()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ProfilesManager.instance = null
        File(context.filesDir, "profiles").deleteRecursively()
        main = PreferenceManager.getDefaultSharedPreferences(context)
        main.edit().clear().commit()
        context.getSharedPreferences(SettingsLayers.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        layers = SettingsLayers.of(context)
        model = SettingsModel(context)
    }

    @After
    fun tearDown() {
        ProfilesManager.instance = null
    }

    /** What a stream reads, prepared as Game.selectSessionTarget and selectNetworkPreset do. */
    private fun stream(pc: String, appUuid: String, appId: Int, network: Int? = null): SharedPreferences {
        val manager = ProfilesManager.getInstance()
        manager.setSessionTarget(StreamTarget.app(pc, appUuid, appId))
        manager.setSessionProfile(network?.let { manager.getDefaultPresetForNetwork(pc, it)?.uuid })
        return manager.getOverlayingSharedPreferences(context)
    }

    /** Another value than [now], of the setting's type. */
    private fun other(spec: SettingSpec, now: Any?): Any = when (spec.kind) {
        SettingKind.TOGGLE -> now != true
        SettingKind.CHOICE -> context.resources.getStringArray(spec.valuesRes).first { it != now }
        SettingKind.SLIDER -> spec.range!!.let { if (now == it.min) it.max else it.min }
        else -> "77"
    }

    private fun preset(network: Int, options: Map<String, Any>) {
        val profile = SettingsProfile(UUID.randomUUID(), "Preset $network", 1, 1, options)
        profile.kind = SettingsProfile.KIND_NETWORK
        profile.networkMask = 1 shl network
        profile.defaultNetworkMask = 1 shl network
        ProfilesManager.getInstance().add(profile)
    }

    private fun presetsOn() =
        main.edit().putBoolean(PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, true).commit()

    @Test
    fun everyOverridableSettingIsStoredInItsScopeOnly() {
        val specs = SettingsRegistry.all.filter { it.overridable }
        assertTrue(specs.size > 30)
        for (spec in specs) {
            for (forApp in listOf(false, true)) {
                setUp()
                val mainBefore = main.all
                model.openPc(pcA)
                if (forApp) model.openApp(app1)
                val value = other(spec, model.settings.value(spec))
                model.set(spec, value)

                val own = if (forApp) SettingsLayers.Layer.app(app1.key) else SettingsLayers.Layer.pc("pc-a")
                assertEquals(spec.key, mapOf(spec.key to value), layers.values(own))
                assertEquals(spec.key, 1, context.getSharedPreferences(SettingsLayers.FILE, 0).all.size)
                assertEquals(spec.key, mainBefore, main.all)

                // The stream of this app reads it; the other app only when it is the PC's; PC B never
                assertEquals(spec.key, value, stream("pc-a", "app-1", 1).all[spec.key])
                assertEquals(spec.key, if (forApp) null else value, stream("pc-a", "app-2", 2).all[spec.key])
                assertNull(spec.key, stream("pc-b", "app-1", 1).all[spec.key])
            }
        }
    }

    @Test
    fun theStreamConfigurationHasTheAppsValues() {
        model.openPc(pcA)
        model.set(spec("list_resolution"), "1920x1080")
        model.set(spec("list_fps"), "120")
        model.openApp(app1)
        model.set(spec("list_fps"), "60")

        stream("pc-a", "app-1", 1)
        val config = PreferenceConfiguration.readPreferences(context)
        assertEquals(1920, config.width)
        assertEquals(1080, config.height)
        assertEquals(60f, config.fps.toFloat(), 0.01f)
        // Nobody set a bitrate: the row shows the one the stream works out for this size
        assertEquals(config.bitrate, model.settings.value(spec("seekbar_bitrate_kbps")))

        stream("pc-b", "app-1", 1)
        assertEquals(1280, PreferenceConfiguration.readPreferences(context).width)
    }

    @Test
    fun badgesAndCountsFollowTheScopes() {
        val fps = spec("list_fps")
        val second = SettingsRegistry.all.first {
            it.overridable && it.key != fps.key && it.requires == null && it.group == SettingGroup.VIDEO
        }
        assertEquals(ValueSource.DEFAULT, model.settings.source(fps))
        model.openPc(pcA)
        assertEquals(ValueSource.GLOBAL, model.settings.source(fps))
        model.set(fps, "120")
        model.set(second, other(second, model.settings.value(second)))
        assertEquals(ValueSource.PC, model.settings.source(fps))
        assertEquals(2, model.changedTotal)
        assertEquals(2, model.changed(SettingGroup.VIDEO))

        model.openApp(app1)
        assertEquals(ValueSource.PC, model.settings.source(fps))
        assertFalse(model.settings.canReset(fps))
        assertEquals(0, model.changedTotal)
        model.set(fps, "30")
        assertEquals(ValueSource.APP, model.settings.source(fps))
        model.reset(fps)
        assertEquals("120", model.settings.value(fps))

        model.openApp(app2)
        assertEquals("120", model.settings.value(fps))
        model.openPc(pcB)
        assertNull(model.app)
        assertEquals("60", model.settings.value(fps))
        model.openGlobal()
        assertEquals(0, model.changedTotal)
    }

    @Test
    fun thePresetOfTheCurrentNetworkIsShownAndLocked() {
        presetsOn()
        // An older profile may still hold a usage setting; the stream ignores it, so must the screen
        val usage = SettingsRegistry.all.first {
            it.overridable && !it.presetControlled && it.kind == SettingKind.TOGGLE
        }
        preset(local, mapOf("list_fps" to "120", "seekbar_bitrate_kbps" to 80000, usage.key to true))
        preset(remote, mapOf("list_fps" to "30", "video_format" to "forceh265"))
        val fps = spec("list_fps")
        val pcLayer = SettingsLayers.Layer.pc("pc-a")
        layers.put(pcLayer, "list_fps", "90")

        model.openPc(pcA)
        assertTrue("undecided until the network is known", model.settings.locked(fps))
        model.showNetwork(pcA, local)
        assertEquals("120", model.settings.value(fps))
        assertEquals(80000, model.settings.value(spec("seekbar_bitrate_kbps")))
        assertEquals("120", stream("pc-a", "app-1", 1, local).getString("list_fps", null))
        assertEquals(ValueSource.PRESET, model.settings.source(fps))
        assertFalse(model.settings.locked(usage))
        assertFalse("only the other network's preset has it", model.settings.locked(spec("video_format")))
        assertEquals("behind a preset it is not a changed setting", 0, model.changedTotal)
        model.set(fps, "30")
        assertEquals("90", layers.values(pcLayer)["list_fps"])

        model.showNetwork(pcA, remote)
        assertEquals("30", model.settings.value(fps))
        assertTrue(model.settings.locked(spec("video_format")))

        layers.setPresetsEnabled("pc-a", false)
        model.refresh()
        assertEquals("90", model.settings.value(fps))
        assertEquals("90", stream("pc-a", "app-1", 1, remote).getString("list_fps", null))
    }

    @Test
    fun aSavedPcIsLocatedAtTheAddressThatAnswers() {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val closed = ServerSocket(0).use { it.localPort }
            val saved = ComputerDetails().apply {
                uuid = "pc-a"
                name = "PC A"
                localAddress = ComputerDetails.AddressTuple("127.0.0.1", closed)
                remoteAddress = ComputerDetails.AddressTuple("127.0.0.1", server.localPort)
            }
            val pc = PcChoice.of(saved)
            assertEquals("the first guess", closed, pc.port)
            assertEquals(server.localPort, model.locate(pc).port)

            saved.remoteAddress = ComputerDetails.AddressTuple("127.0.0.2", closed)
            assertEquals("none answers", closed, model.locate(PcChoice.of(saved)).port)
        }
    }

    @Test
    fun presetsTurnedOffEverywhereLockNothing() {
        preset(local, mapOf("list_fps" to "120"))
        model.openPc(pcA)
        model.showNetwork(pcA, local)
        assertFalse(model.settings.locked(spec("list_fps")))
        assertEquals("60", model.settings.value(spec("list_fps")))
    }

    @Test
    fun resetAllKeepsTheOtherScopesAndTheControlDeck() {
        val pc = SettingsLayers.Layer.pc("pc-a")
        val app = SettingsLayers.Layer.app(app1.key)
        layers.put(pc, "list_fps", "120")
        layers.putAll(app, mapOf("list_fps" to "30", "current_config_id" to 5L))
        model.openPc(pcA)
        model.openApp(app1)
        model.resetAll()
        assertEquals(mapOf<String, Any>("current_config_id" to 5L), layers.values(app))
        assertFalse(model.settings.hasOwnValues)
        assertEquals("120", layers.values(pc)["list_fps"])
    }

    @Test
    fun globalResetWritesTheDefaultBack() {
        val rate = spec("custom_refresh_rate")
        val default = rate.defaultValue(context, main)
        model.set(rate, "75")
        assertEquals(ValueSource.GLOBAL, model.settings.source(rate))
        model.reset(rate)
        // Read without a fallback by the stream, so it must stay stored
        assertEquals(default, main.getString("custom_refresh_rate", null))
        assertEquals(ValueSource.DEFAULT, model.settings.source(rate))
    }

    @Test
    fun aNewResolutionBringsItsBitrateToTheSameScope() {
        val bitrate = spec("seekbar_bitrate_kbps")
        val pc = SettingsLayers.Layer.pc("pc-a")
        main.edit().putInt(bitrate.key, 77000).putString("list_fps", "60").commit()
        val expected = PreferenceConfiguration.getDefaultBitrate("3840x2160", "60")
        model.openPc(pcA)
        assertEquals(expected, model.set(spec("list_resolution"), "3840x2160"))
        assertEquals(mapOf("list_resolution" to "3840x2160", bitrate.key to expected), layers.values(pc))
        assertEquals(77000, main.getInt(bitrate.key, 0))
        assertEquals(77000, model.settings.inherited(bitrate))
        // Choosing the same again changes nothing
        model.set(bitrate, 33000)
        assertNull(model.set(spec("list_resolution"), "3840x2160"))
        assertEquals(33000, layers.values(pc)[bitrate.key])
    }

    @Test
    fun resettingTheResolutionTakesOnlyItsOwnBitrateAlong() {
        val resolution = spec("list_resolution")
        val bitrate = spec("seekbar_bitrate_kbps")
        val pc = SettingsLayers.Layer.pc("pc-a")
        main.edit().putInt(bitrate.key, 77000).commit()
        model.openPc(pcA)
        model.set(resolution, "3840x2160")
        model.reset(resolution)
        assertTrue(layers.values(pc).isEmpty())

        model.set(resolution, "3840x2160")
        model.set(bitrate, 33000)
        model.reset(resolution)
        assertEquals(mapOf(bitrate.key to 33000), layers.values(pc))
    }

    @Test
    fun aPresetsBitrateIsLeftAloneByANewResolution() {
        presetsOn()
        main.edit().putInt("seekbar_bitrate_kbps", 77000).commit()
        preset(local, mapOf("seekbar_bitrate_kbps" to 50000))
        model.openPc(pcA)
        model.showNetwork(pcA, local)
        assertNull(model.set(spec("list_resolution"), "3840x2160"))
        assertEquals(mapOf("list_resolution" to "3840x2160"), layers.values(SettingsLayers.Layer.pc("pc-a")))
    }

    @Test
    fun theInheritedValueIsThatOfTheScopeBelow() {
        val fps = spec("list_fps")
        assertEquals(fps.default, model.settings.inherited(fps))
        model.set(fps, "90")
        model.openPc(pcA)
        model.set(fps, "120")
        assertEquals("90", model.settings.inherited(fps))
        model.openApp(app1)
        model.set(fps, "30")
        assertEquals("120", model.settings.inherited(fps))
    }

    @Test
    fun aRowNeedsTheToggleItDependsOn() {
        val row = SettingsRegistry.all.first { r ->
            val on = r.dependency?.let(SettingsRegistry::find)
            on?.kind == SettingKind.TOGGLE && on.dependency == null
        }
        main.edit().putBoolean(row.dependency!!, false).commit()
        assertFalse(ScopedSettings(context, null, null).enabled(row))
        main.edit().putBoolean(row.dependency!!, true).commit()
        assertTrue(ScopedSettings(context, null, null).enabled(row))
    }

    @Test
    fun importTakesOverWhatAnotherAppChanged() {
        val audio = spec("checkbox_host_audio")
        val clipboard = spec("checkbox_smart_clipboard_sync")
        val toast = spec("checkbox_smart_clipboard_sync_toast")
        val app3 = StreamTarget("pc-b", ProfilesManager.appKey("pc-b", "app-3", 3))
        layers.putAll(app3.appLayer!!, mapOf(audio.key to true, clipboard.key to true, toast.key to false, "current_config_id" to "deck"))
        model.openPc(pcA)
        model.set(toast, false)
        model.openApp(app1)
        model.set(clipboard, false)
        model.set(audio, true)

        // The same already: audio. The PC's own toast is not the app's.
        val items = model.settings.importable(app3).associateBy { it.spec }
        assertEquals(setOf(clipboard, toast), items.keys)
        assertTrue(items[clipboard]!!.replaces)
        assertFalse(items[toast]!!.replaces)

        model.importFrom(app3)
        assertEquals(mapOf(audio.key to true, clipboard.key to true, toast.key to false), layers.values(StreamTarget("pc-a", app1.key).appLayer!!))
        assertTrue(model.settings.importable(app3).isEmpty())
        assertEquals("deck", layers.values(app3.appLayer!!)["current_config_id"])
        assertEquals(true, stream("pc-a", "app-1", 1).getBoolean(clipboard.key, false))
    }

    @Test
    fun importLeavesOutWhatAPresetDecides() {
        preset(local, mapOf("video_format" to "forceh265"))
        val source = StreamTarget("pc-a", app2.key)
        layers.putAll(source.appLayer!!, mapOf("video_format" to "neverh265", "checkbox_smart_clipboard_sync" to true))
        model.openPc(pcA)
        model.openApp(app1)
        assertEquals(setOf("video_format", "checkbox_smart_clipboard_sync"), model.settings.importable(source).map { it.spec.key }.toSet())

        presetsOn()
        model.refresh()
        assertEquals("network unknown", listOf("checkbox_smart_clipboard_sync"), model.settings.importable(source).map { it.spec.key })
        model.showNetwork(pcA, local)
        model.importFrom(source)
        assertEquals(mapOf<String, Any>("checkbox_smart_clipboard_sync" to true), layers.values(StreamTarget("pc-a", app1.key).appLayer!!))
    }
}
