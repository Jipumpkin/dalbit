package com.limelight.profiles

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.preferences.SettingsRegistry
import com.limelight.shadows.ShadowGameManager
import com.limelight.shadows.ShadowMoonBridge
import com.limelight.ui.settings.PresetBook
import com.limelight.ui.settings.PresetDraft
import com.limelight.ui.settings.ValueSource
import com.limelight.utils.NetworkProfileDetector
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Editing display presets in the new settings (liquid-glass-plan.md, step 4-5): nothing is stored
 * before saving, and a change to one PC's presets never reaches the shared ones or another PC's.
 * In this package to reset [ProfilesManager.instance].
 */
@Config(sdk = [33], shadows = [ShadowMoonBridge::class, ShadowGameManager::class])
@RunWith(RobolectricTestRunner::class)
class PresetBookTest {
    private lateinit var context: Context
    private lateinit var main: SharedPreferences
    /** The main settings as the first start leaves them. */
    private lateinit var untouched: Map<String, Any?>

    private val local = NetworkProfileDetector.PROFILE_LOCAL
    private val remote = NetworkProfileDetector.PROFILE_REMOTE

    private val shared get() = PresetBook(context, null)
    private val pcA get() = PresetBook(context, "pc-a")
    private val pcB get() = PresetBook(context, "pc-b")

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
        ProfilesManager.getInstance().load(context)
        untouched = main.all.toMap()
    }

    @After
    fun tearDown() {
        ProfilesManager.instance = null
    }

    private fun PresetBook.add(name: String, network: Int, change: PresetDraft.() -> Unit = {}) =
        save(create(network, name).apply(change))

    private fun PresetBook.names() = presets.map { it.name }

    private fun reload() {
        ProfilesManager.instance = null
        ProfilesManager.getInstance().load(context)
    }

    @Test
    fun aNewPresetHoldsThePinnedValuesAndWhatWasSet() {
        pcA.add("Home", local) {
            assertNull(set(spec("video_format"), "forceh265"))
            assertEquals(ValueSource.PRESET, settings.source(spec("video_format")))
        }
        val preset = pcA.presets.single()
        assertEquals("pc-a", preset.pcUuid)
        assertEquals("forceh265", preset.options["video_format"])
        // Those the app has a value for without anything stored
        assertTrue(preset.options.keys.containsAll(listOf("list_resolution", "list_fps", "seekbar_bitrate_kbps")))
        assertTrue(ProfileKeys.NETWORK.containsAll(preset.options.keys))
        assertEquals(preset.uuid, pcA.default(local)?.uuid)
        assertTrue(shared.presets.isEmpty())
        assertEquals(untouched, main.all)
        assertTrue(context.getSharedPreferences(SettingsLayers.FILE, 0).all.isEmpty())
    }

    @Test
    fun nothingIsStoredBeforeSaving() {
        pcA.add("Home", local)
        val before = pcA.presets.single().options.toMap()
        val draft = pcA.edit(pcA.presets.single())
        assertFalse(draft.changed)
        draft.set(spec("list_fps"), "120")
        draft.name = "Other"
        assertTrue(draft.changed)
        assertEquals("120", draft.settings.value(spec("list_fps")))
        assertEquals(before, pcA.presets.single().options)
        assertEquals("Home", pcA.presets.single().name)
    }

    @Test
    fun aPresetReadBackFromItsFileIsUnchanged() {
        pcA.add("Home", local) { set(spec("list_resolution"), "2560x1440") }
        reload()
        val draft = pcA.edit(pcA.presets.single())
        assertFalse(draft.changed)
        assertEquals("2560x1440", draft.settings.value(spec("list_resolution")))
        draft.set(spec("checkbox_ultra_low_latency"), true)
        assertTrue(draft.changed)
        draft.reset(spec("checkbox_ultra_low_latency"))
        assertFalse(draft.changed)
    }

    @Test
    fun aResolutionTakesTheBitrateAlongInTheDraftOnly() {
        // A new preset has no bitrate of its own yet, so it follows without a word
        assertNull(pcA.create(local, "New").set(spec("list_resolution"), "3840x2160"))
        pcA.add("Home", local)
        val draft = pcA.edit(pcA.presets.single())
        val before = draft.settings.value(spec("seekbar_bitrate_kbps"))
        val bitrate = draft.set(spec("list_resolution"), "3840x2160")
        assertNotEquals(before, bitrate)
        assertEquals(bitrate, draft.settings.value(spec("seekbar_bitrate_kbps")))
        assertEquals(before, pcA.edit(pcA.presets.single()).settings.value(spec("seekbar_bitrate_kbps")))
        assertEquals(untouched, main.all)
    }

    @Test
    fun pinnedValuesCannotBeTakenOutAndOthersFollowThePc() {
        pcA.add("Home", local) { set(spec("checkbox_ultra_low_latency"), true) }
        val draft = pcA.edit(pcA.presets.single())
        assertFalse(draft.settings.canReset(spec("list_resolution")))
        assertTrue(draft.settings.canReset(spec("checkbox_ultra_low_latency")))
        SettingsLayers.of(context).putAll(SettingsLayers.Layer.pc("pc-a"), mapOf("checkbox_ultra_low_latency" to false, "video_format" to "forceav1"))
        draft.reset(spec("checkbox_ultra_low_latency"))
        assertEquals(false, draft.settings.value(spec("checkbox_ultra_low_latency")))
        assertEquals("forceav1", draft.settings.value(spec("video_format")))
        assertFalse(draft.settings.canReset(spec("video_format")))
    }

    @Test
    fun changingASharedPresetForAPcCopiesTheListAndKeepsItsOrder() {
        shared.add("One", local)
        shared.add("Two", local)
        shared.add("Three", remote)
        assertTrue(pcA.shared)

        pcA.save(pcA.edit(pcA.of(local)[1]).apply { name = "Mine" })

        assertEquals(listOf("One", "Two", "Three"), shared.names())
        assertEquals(listOf("One", "Two", "Three"), pcB.names())
        assertEquals(listOf("One", "Mine", "Three"), pcA.names())
        assertFalse(pcA.shared)
        assertTrue(pcA.presets.none { own -> shared.presets.any { it.uuid == own.uuid } })
        reload()
        assertEquals(listOf("One", "Mine", "Three"), pcA.names())
    }

    @Test
    fun movingAPresetKeepsItsOrderForThatPcOnly() {
        shared.add("One", local)
        shared.add("Away", remote)
        shared.add("Two", local)
        shared.add("Three", local)
        pcB.add("Other", local)
        val others = pcB.names()

        // To the end, which also gives the PC its own presets
        pcA.move(pcA.of(local)[0], local, 2)
        assertEquals(listOf("Two", "Three", "One"), pcA.of(local).map { it.name })
        assertEquals("One", pcA.default(local)!!.name)
        pcA.move(pcA.of(local)[2], local, 1)
        pcA.move(pcA.of(local)[1], local, 5)

        reload()
        assertEquals(listOf("Two", "One", "Three"), pcA.of(local).map { it.name })
        assertEquals(listOf("Away"), pcA.of(remote).map { it.name })
        assertEquals("One", pcA.default(local)!!.name)
        assertEquals(listOf("One", "Away", "Two", "Three"), shared.names())
        assertEquals(others, pcB.names())
    }

    @Test
    fun movingAPresetLeavesTheOrderOfTheOthers() {
        shared.add("One", local) { toggle(remote) }
        shared.add("Two", remote)
        shared.add("Three", local) { toggle(remote) }

        shared.move(shared.of(local)[1], local, 0)

        assertEquals(listOf("Three", "One"), shared.of(local).map { it.name })
        // The list has one order for all networks
        assertEquals(listOf("Three", "One", "Two"), shared.of(remote).map { it.name })
    }

    @Test
    fun theFirstNewPresetOfAPcKeepsTheSharedOnes() {
        shared.add("One", local)
        pcA.add("Mine", local)
        assertEquals(listOf("One", "Mine"), pcA.names())
        assertEquals(listOf("One"), shared.names())
    }

    @Test
    fun theDefaultIsChosenPerPc() {
        shared.add("One", local)
        shared.add("Two", local)
        pcA.makeDefault(pcA.of(local)[1], local)
        assertEquals("Two", pcA.default(local)?.name)
        assertEquals("One", shared.default(local)?.name)
        assertEquals("One", pcB.default(local)?.name)
    }

    @Test
    fun takingANetworkAwayGivesItsDefaultToAnother() {
        pcA.add("One", local)
        pcA.add("Two", local)
        pcA.save(pcA.edit(pcA.default(local)!!).apply { toggle(remote); toggle(local) })
        assertEquals("One", pcA.default(remote)?.name)
        assertEquals("Two", pcA.default(local)?.name)
    }

    @Test
    fun deletingTheLastOwnPresetBringsTheSharedOnesBack() {
        shared.add("One", local)
        pcA.save(pcA.edit(pcA.presets.single()).apply { name = "Mine" })
        val mine = pcA.presets.single()
        assertTrue(pcA.lastOwn(mine))
        pcA.delete(mine)
        assertEquals(listOf("One"), pcA.names())
        assertTrue(pcA.shared)
    }

    @Test
    fun aCopyGetsAFreeNameAndIsNotTheDefault() {
        pcA.add("Home", local)
        pcA.save(pcA.duplicate(pcA.presets.single()))
        pcA.save(pcA.duplicate(pcA.presets.first()))
        assertEquals(listOf("Home", "Home 2", "Home 3"), pcA.names())
        assertEquals("Home", pcA.default(local)?.name)
    }

    @Test
    fun aPresetNeedsANameAndANetwork() {
        val draft = pcA.create(local, "Home")
        assertTrue(draft.valid)
        draft.toggle(local)
        assertFalse(draft.valid)
        draft.toggle(remote)
        draft.name = " "
        assertFalse(draft.valid)
    }

    @Test
    fun aPresetInUseDoesNotLockTheOneBeingEdited() {
        shared.onEverywhere = true
        pcA.add("Home", local) { set(spec("checkbox_ultra_low_latency"), true) }
        for (draft in listOf(pcA.create(local, "New"), pcA.edit(pcA.presets.single()), shared.create(local, "Shared"))) {
            assertTrue(ProfileKeys.NETWORK.none { draft.settings.locked(spec(it)) })
            draft.set(spec("video_format"), "forceh265")
            assertEquals("forceh265", draft.settings.value(spec("video_format")))
        }
        // The preset in use must not leak into a new one
        assertEquals(false, pcA.create(local, "New").settings.value(spec("checkbox_ultra_low_latency")))
        assertNotEquals(ValueSource.PRESET, pcA.create(local, "New").settings.source(spec("video_format")))
    }

    @Test
    fun theSwitchesOfAPcAndOfAll() {
        assertFalse(pcA.on)
        shared.onEverywhere = true
        assertTrue(pcA.on)
        pcA.on = false
        assertFalse(pcA.on)
        assertTrue(pcB.on)
        assertTrue(pcA.asks)
        pcA.asks = false
        assertFalse(pcB.asks)
    }
}
