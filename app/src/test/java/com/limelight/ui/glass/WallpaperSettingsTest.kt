package com.limelight.ui.glass

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.geometry.Size
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.preferences.SettingsRegistry
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(
    sdk = [33],
    shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class],
)
@RunWith(RobolectricTestRunner::class)
class WallpaperSettingsTest {
    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences

    companion object {
        @BeforeClass @JvmStatic fun suppressLogs() = TestLogSuppressor.install()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
        WallpaperState.customFile(context).delete()
        WallpaperState.start(context)
    }

    // ---- preset persistence & backward compatibility -----------------------------------------

    @Test
    fun legacyEmptyPrefsDefaultToEclipseAndPreserveOtherSettings() {
        prefs.edit()
            .putString("list_resolution", "2560x1440")
            .putInt(GlassLook.PREF, 70)
            .commit()
        WallpaperState.start(context)

        assertEquals(WallpaperPreset.ECLIPSE, WallpaperState.preset)
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperState.effectivePreset)
        assertTrue(WallpaperState.motionEnabled)
        assertEquals(-1, WallpaperState.scrimOverride)
        assertEquals(0, WallpaperState.effectiveScrimPercent)
        // Existing unrelated prefs remain untouched.
        assertEquals("2560x1440", prefs.getString("list_resolution", null))
        assertEquals(70, prefs.getInt(GlassLook.PREF, -1))
    }

    @Test
    fun unknownStoredPresetFallsBackToEclipse() {
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperPreset.fromKey(null))
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperPreset.fromKey(""))
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperPreset.fromKey("removed_preset"))
        assertEquals(WallpaperPreset.AURORA, WallpaperPreset.fromKey("aurora"))
        assertEquals(WallpaperPreset.NEBULA, WallpaperPreset.fromKey("nebula"))
        assertEquals(WallpaperPreset.OBSIDIAN, WallpaperPreset.fromKey("obsidian"))
        assertEquals(WallpaperPreset.CUSTOM, WallpaperPreset.fromKey("custom"))
    }

    @Test
    fun customPresetWithoutFileFallsBackAndRestoresAfterSave() {
        prefs.edit().putString(WallpaperState.PREF_PRESET, WallpaperPreset.CUSTOM.key).commit()
        WallpaperState.start(context)
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperState.effectivePreset)

        val file = WallpaperState.customFile(context)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        prefs.edit()
            .putInt(WallpaperState.PREF_AUTO_SCRIM, 42)
            .putInt(WallpaperState.PREF_SCRIM_OVERRIDE, -1)
            .commit()
        WallpaperState.start(context)

        assertEquals(WallpaperPreset.CUSTOM, WallpaperState.effectivePreset)
        assertEquals(42, WallpaperState.effectiveScrimPercent)

        WallpaperState.setScrimOverride(context, 60)
        assertEquals(60, WallpaperState.effectiveScrimPercent)

        WallpaperState.selectPreset(context, WallpaperPreset.AURORA)
        assertEquals(WallpaperPreset.AURORA, WallpaperState.preset)
        assertEquals(0, WallpaperState.effectiveScrimPercent)

        WallpaperState.setMotionEnabled(context, false)
        assertFalse(WallpaperState.motionEnabled)
        assertFalse(prefs.getBoolean(WallpaperState.PREF_MOTION, true))

        WallpaperState.resetToDefault(context)
        assertEquals(WallpaperPreset.ECLIPSE, WallpaperState.preset)
        assertEquals(-1, WallpaperState.scrimOverride)
        assertFalse(file.exists())
        // Motion toggle is preserved separately unless user changes it.
        assertFalse(WallpaperState.motionEnabled)
    }

    // ---- image downsampling ------------------------------------------------------------------

    @Test
    fun downsamplingBoundsHugeImagesAndNeverUpscalesSmallOnes() {
        assertEquals(1, computeSampleSize(1280, 720))
        assertEquals(1280 to 720, computeScaledSize(1280, 720))

        // 48 MP portrait image (6000x8000): safe intermediate pixels & exact long side cap.
        val sample48 = computeSampleSize(6000, 8000)
        assertTrue("sample48=$sample48", sample48 >= 2)
        assertTrue((6000L / sample48) * (8000L / sample48) <= 8_000_000L)
        val (sw48, sh48) = computeScaledSize(6000, 8000)
        assertEquals(2560, max(sw48, sh48))
        assertEquals(1920, sw48)
        assertEquals(2560, sh48)

        // 108 MP landscape image (12000x9000): bounded cleanly.
        val sample108 = computeSampleSize(12000, 9000)
        assertTrue("sample108=$sample108", sample108 >= 4)
        assertTrue((12000L / sample108) * (9000L / sample108) <= 8_000_000L)
        val (sw108, sh108) = computeScaledSize(12000, 9000)
        assertEquals(2560, sw108)
        assertEquals(1920, sh108)
    }

    // ---- auto scrim readability (>= 4.5:1) ---------------------------------------------------

    private fun solidPixels(w: Int, h: Int, argb: Int): IntArray = IntArray(w * h) { argb }

    private fun gradientPixels(w: Int, h: Int, pixelAt: (x: Int, y: Int) -> Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) out[y * w + x] = pixelAt(x, y)
        }
        return out
    }

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun autoScrimProtectsWhiteTextAcrossBrightDarkAndVividPhotos() {
        // Pure white: contrast with white text must be >= 4.5:1 after auto scrim.
        val white = analyzeWallpaperPixels(solidPixels(128, 72, rgb(255, 255, 255)), 128, 72)
        val whiteContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(rgb(255, 255, 255), white.autoScrimPercent)))
        assertTrue("white scrim=${white.autoScrimPercent}% contrast=$whiteContrast", whiteContrast >= WALLPAPER_MIN_CONTRAST)
        assertTrue("white scrim shouldn't crush to black: ${white.autoScrimPercent}%", white.autoScrimPercent in 52..62)

        // Bright snow scene matching prototype gradient.
        val snowPx = gradientPixels(128, 72) { _, y ->
            val t = y / 71f
            rgb((144 + 100 * t).toInt(), (194 + 53 * t).toInt(), (240 + 11 * t).toInt())
        }
        val snow = analyzeWallpaperPixels(snowPx, 128, 72)
        val brightSnowSample = rgb(244, 247, 251)
        val snowContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(brightSnowSample, snow.autoScrimPercent)))
        assertTrue("snow scrim=${snow.autoScrimPercent}% contrast=$snowContrast", snowContrast >= WALLPAPER_MIN_CONTRAST)

        // Dark night scene with subtle/sparse neon accents: keeps 0% or minimal scrim while staying far above 4.5:1.
        val darkPx = gradientPixels(128, 72) { x, y ->
            if ((x * 3 + y * 5) % 41 == 0) rgb(10, 132, 255) else rgb(12, 16, 26)
        }
        val dark = analyzeWallpaperPixels(darkPx, 128, 72)
        assertTrue("dark scrim should stay light: ${dark.autoScrimPercent}%", dark.autoScrimPercent <= 10)
        assertTrue(contrastRatio(1.0, relativeLuminance(compositeBlackScrim(rgb(12, 16, 26), dark.autoScrimPercent))) >= WALLPAPER_MIN_CONTRAST)

        // Dark photo with >5% bright blue neon blocks still protects white text above 4.5:1.
        val neonBlocksPx = gradientPixels(128, 72) { x, y ->
            if ((x + y) % 17 == 0) rgb(10, 132, 255) else rgb(12, 16, 26)
        }
        val neonBlocks = analyzeWallpaperPixels(neonBlocksPx, 128, 72)
        val neonContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(rgb(10, 132, 255), neonBlocks.autoScrimPercent)))
        assertTrue("neonBlocks scrim=${neonBlocks.autoScrimPercent}% contrast=$neonContrast", neonContrast >= WALLPAPER_MIN_CONTRAST)

        // Pure black: 0% scrim.
        val black = analyzeWallpaperPixels(solidPixels(64, 36, rgb(0, 0, 0)), 64, 36)
        assertEquals(0, black.autoScrimPercent)

        // Vivid saturated sunset (#FF4E50 -> #F9952A -> #FFF4AA glow).
        val vividPx = gradientPixels(128, 72) { x, y ->
            if (x in 32..64 && y in 12..34) rgb(255, 244, 170)
            else if (y < 36) rgb(255, 78, 80)
            else rgb(249, 149, 42)
        }
        val vivid = analyzeWallpaperPixels(vividPx, 128, 72)
        val vividContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(rgb(255, 244, 170), vivid.autoScrimPercent)))
        assertTrue("vivid scrim=${vivid.autoScrimPercent}% contrast=$vividContrast", vividContrast >= WALLPAPER_MIN_CONTRAST)

        // Top-bright / bottom-dark photo protects the glass-free top bar title.
        val topBrightPx = gradientPixels(128, 72) { _, y ->
            if (y < 14) rgb(255, 255, 255) else rgb(10, 10, 12)
        }
        val topBright = analyzeWallpaperPixels(topBrightPx, 128, 72)
        val topContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(rgb(255, 255, 255), topBright.autoScrimPercent)))
        assertTrue("topBright scrim=${topBright.autoScrimPercent}% contrast=$topContrast", topContrast >= WALLPAPER_MIN_CONTRAST)
    }

    // ---- split refresh timing & stop conditions ----------------------------------------------

    @Test
    fun splitRefreshUpdatesVisibleFasterThanBackdropAndStopsAfterIdleCycle() {
        var state = WallpaperMotionTiming.TickState()
        var visibleUpdates = 0
        var backdropUpdates = 0

        repeat(16) {
            val prevV = state.visibleTimeSec
            val prevB = state.backdropTimeSec
            state = WallpaperMotionTiming.advance(state, deltaMs = WallpaperMotionTiming.VISIBLE_INTERVAL_MS, idleElapsedMs = 500L)
            if (state.visibleTimeSec != prevV) visibleUpdates++
            if (state.backdropTimeSec != prevB) backdropUpdates++
        }

        assertEquals(16, visibleUpdates)
        assertEquals(4, backdropUpdates)
        assertFalse(state.timedOut)

        // Wraps seamlessly modulo 84s.
        val wrapped = WallpaperMotionTiming.advance(state.copy(elapsedMs = 83_950L), deltaMs = 100L, idleElapsedMs = 100L)
        assertTrue("wrapped=${wrapped.visibleTimeSec}", wrapped.visibleTimeSec in 0f..0.1f)

        // Stops after 84s without interaction.
        val timedOut = WallpaperMotionTiming.advance(state, deltaMs = 67L, idleElapsedMs = WallpaperMotionTiming.IDLE_TIMEOUT_MS)
        assertTrue(timedOut.timedOut)
    }

    @Test
    fun safetyStopConditionsWorkWhileInteractionNeverStopsAnimation() {
        fun ok(
            preset: WallpaperPreset = WallpaperPreset.ECLIPSE,
            motion: Boolean = true,
            powerSave: Boolean = false,
            anim: Boolean = true,
            resumed: Boolean = true,
            streaming: Boolean = false,
            idleOut: Boolean = false,
            hasCustom: Boolean = false,
        ) = shouldAnimateWallpaper(preset, motion, powerSave, anim, resumed, streaming, idleOut, hasCustom)

        assertTrue(ok(WallpaperPreset.ECLIPSE))
        assertTrue(ok(WallpaperPreset.AURORA))
        assertTrue(ok(WallpaperPreset.NEBULA))
        assertFalse(ok(WallpaperPreset.OBSIDIAN))
        assertFalse(ok(WallpaperPreset.CUSTOM, hasCustom = true))
        assertTrue(ok(WallpaperPreset.CUSTOM, hasCustom = false)) // falls back to eclipse

        assertFalse(ok(motion = false))
        assertFalse(ok(powerSave = true))
        assertFalse(ok(anim = false))
        assertFalse(ok(resumed = false))
        assertFalse(ok(streaming = true))
        assertFalse(ok(idleOut = true))

        // Interaction wakes idle timeout and never pauses the clock.
        val clock = WallpaperClock()
        clock.step(deltaMs = 67L, nowMs = WallpaperMotionTiming.IDLE_TIMEOUT_MS + 1000L)
        assertTrue(clock.idleTimedOut)
        clock.markInteraction()
        assertFalse(clock.idleTimedOut)
        clock.step(deltaMs = 67L)
        assertTrue(clock.visibleTime.floatValue > 0f)
    }

    @Test
    fun eclipseFlowMatchesPrototypeAndLoopsSeamlessly() {
        val tablet = Size(1423f, 889f)
        val stopped = eclipseFlow(tablet, 21f, flowing = false)
        assertEquals(1f, stopped.haloGain, 0.001f)
        assertEquals(1f, stopped.rimGain, 0.001f)
        assertEquals(0f, stopped.spotAlpha, 0.001f)

        val start = eclipseFlow(tablet, 0f, flowing = true)
        val end = eclipseFlow(tablet, WallpaperMotionTiming.CYCLE_SECONDS, flowing = true)
        assertEquals(0.80f, start.haloGain, 0.001f)
        assertEquals(0.48f, start.rimGain, 0.001f)
        assertEquals(0.62f, start.spotAlpha, 0.001f)
        assertEquals(0.075f, start.glowAlpha, 0.001f)
        assertTrue(abs(start.angleRad - end.angleRad) < 0.0005f)

        val quarter = eclipseFlow(tablet, WallpaperMotionTiming.CYCLE_SECONDS / 4f, flowing = true)
        assertEquals(-2.06f + 0.66f, quarter.angleRad, 0.001f)
    }

    @Test
    fun motionPreferenceStaysSyncedWithoutRegistryRow() {
        assertEquals(null, SettingsRegistry.find(WallpaperState.PREF_MOTION))
        assertTrue(WallpaperState.motionEnabled)

        // Existing saved false value survives start() without a registry entry.
        prefs.edit().putBoolean(WallpaperState.PREF_MOTION, false).commit()
        WallpaperState.start(context)
        assertFalse(WallpaperState.motionEnabled)

        // Writing via WallpaperState updates both memory and SharedPreferences.
        WallpaperState.setMotionEnabled(context, true)
        assertTrue(WallpaperState.motionEnabled)
        assertTrue(prefs.getBoolean(WallpaperState.PREF_MOTION, false))

        // External SharedPreferences change is observed through the registered listener.
        prefs.edit().putBoolean(WallpaperState.PREF_MOTION, false).commit()
        assertFalse(WallpaperState.motionEnabled)
    }
}
