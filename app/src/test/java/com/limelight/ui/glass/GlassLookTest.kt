package com.limelight.ui.glass

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.SettingsLayers
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.DockLook
import com.limelight.ui.tint.TintDrawable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The setting for how clear the glass is (docs/ui/글래스-규칙.md 2, GlassLook): nothing changes in the middle, and text can be read all the way. */
@Config(sdk = [33], shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class])
@RunWith(RobolectricTestRunner::class)
class GlassLookTest {
    private lateinit var prefs: SharedPreferences

    companion object {
        @BeforeClass @JvmStatic fun suppressLogs() = TestLogSuppressor.install()
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
        GlassLook.start(context)
    }

    @After
    fun tearDown() = GlassLook.set(0f)

    private fun contrast(text: Color, ground: Color) = (text.luminance() + 0.05f) / (ground.luminance() + 0.05f)

    @Test
    fun theNormalLookIsTheKits() {
        assertEquals(0f, GlassLook.clear)
        for (kind in GlassKind.entries) {
            assertEquals(kind.fill, kind.paint)
            assertEquals(kind.blurDp, kind.haze)
            assertEquals(kind.fallback, kind.flat)
        }
        assertEquals(0.12f, MenuMix.Sharp)
        assertEquals(0.23f, MenuMix.Soft)
        assertEquals(0.45f, GlassLook.dim(PopupLook.Menu.glassDim, PopupLook.Menu.clearDim))
        assertEquals(GlassColors.Accent.copy(alpha = 0.75f), GlassLook.dye(GlassColors.Accent, 0.75f))
        for (fill in listOf(Dock.FILL, Dock.DANGER, Dock.WARN, TintDrawable.DEFAULT_FILL)) assertEquals(fill, GlassLook.tint(fill))
        assertEquals(0.86f, GlassLook.shade(0.86f))
        assertEquals(GlassColors.Line, GlassLook.line(GlassColors.Line))
        assertEquals(0.5f, GlassLook.lineWide(0.5f))
    }

    @Test
    fun paintedNothingShowsThrough() {
        GlassLook.set(-1f)
        for (kind in GlassKind.entries) {
            assertEquals(kind.name, 1f, kind.paint.alpha)
            assertEquals(1f, kind.flat.alpha)
            assertEquals(0f, kind.haze)
        }
        assertEquals(0f, MenuMix.Sharp)
        assertEquals(1f, GlassLook.dye(GlassColors.Danger, 0.22f).alpha)
        // A delete keeps its red text on a dark ground
        assertTrue(contrast(GlassColors.DangerText, GlassLook.dye(GlassColors.Danger, 0.22f)) > 3f)
        assertEquals(0xFF1E1E1E.toInt(), GlassLook.tint(Dock.FILL))
    }

    @Test
    fun itGoesOneWay() {
        var last = -1f
        for (i in 0..100) {
            GlassLook.set((i - 50) / 50f)
            for (kind in listOf(GlassKind.Panel, GlassKind.Menu, GlassKind.Dialog)) assertTrue(kind.paint.alpha in 0.1f..1f)
            assertTrue(GlassKind.Card.paint.alpha in 0.1f..1f)
            val through = 1f - GlassKind.Menu.paint.alpha
            assertTrue(through >= last)
            last = through
        }
    }

    /** docs/ui/ux-기준.md, V1: over the brightest there can be. */
    @Test
    fun textCanBeReadOverWhite() {
        for (i in 0..100 step 5) {
            GlassLook.set((i - 50) / 50f)
            for ((kind, look) in listOf(GlassKind.Menu to PopupLook.Menu, GlassKind.Dialog to PopupLook.Window)) {
                val behind = 1f - GlassLook.dim(look.glassDim, look.clearDim)
                val ground = kind.paint.compositeOver(Color(behind, behind, behind))
                assertTrue("$kind at $i: ${contrast(Color.White, ground)}", contrast(Color.White, ground) >= 4.5f)
            }
            // The lit edge of the wallpaper's moon (107) is the brightest behind a panel: white text stays well above 4.5:1
            val panel = contrast(Color.White, GlassKind.Panel.paint.compositeOver(Color(107, 107, 107)))
            assertTrue("panel at $i: $panel", panel >= 4.5f)
            val dock = Color(GlassLook.tint(Dock.FILL)).compositeOver(Color.White)
            assertTrue("dock at $i: ${contrast(Color.White, dock)}", contrast(Color.White, dock) >= 4.5f)
        }
    }

    /** The lit edge of the wallpaper's moon is the brightest behind a PC's card. How bright it is, blurred that much, was measured at 50 and 100. */
    @Test
    fun textOnACardCanBeReadOverTheMoon() {
        for ((at, grey) in listOf(50 to 81, 55 to 83, 62 to 85, 75 to 91, 88 to 97, 95 to 103, 100 to 107)) {
            GlassLook.set((at - 50) / 50f)
            val ground = GlassKind.Card.paint.compositeOver(Color(grey, grey, grey))
            fun check(what: String, text: Color, on: Color) =
                contrast(text.compositeOver(on), on).let { assertTrue("$what at $at: $it", it >= 4.5f) }
            check("caption", CardInk.Caption, ground)
            for (tone in listOf(BadgeTone.Neutral, BadgeTone.Teal)) check("$tone", CardInk.badge(tone), tone.fill.compositeOver(ground))
        }
        GlassLook.set(0f)
        assertEquals(GlassColors.T3, CardInk.Caption)
        assertEquals(BadgeTone.Neutral.text, CardInk.badge(BadgeTone.Neutral))
    }

    /** The quick menu's glass, with the game's picture behind it, while that comes, and without one. */
    @Test
    fun wordsOnTheDocksGlassCanBeReadOverWhite() {
        for (i in 0..100 step 5) for (look in DockLook.entries) for (shown in listOf(0f, 0.3f, 0.7f, 1f)) {
            GlassLook.set((i - 50) / 50f)
            val ground = look.paint(shown).compositeOver(Color.White)
            assertTrue("$look at $i, $shown of it: ${contrast(Color.White, ground)}", contrast(Color.White, ground) >= 4.5f)
        }
    }

    /** The button on the stream becomes that glass: until there is a picture both are the same tint, and painted nothing shows through. */
    @Test
    fun theDocksGlassBeginsAsATint() {
        assertEquals(Dock.FILL, DockLook.PLAIN.paint(0f).toArgb())
        assertTrue(DockLook.PLAIN.paint(1f).alpha < 0.7f)
        GlassLook.set(-1f)
        for (look in DockLook.entries) assertEquals(1f, look.paint(1f).alpha)
        GlassLook.set(1f)
        assertTrue(DockLook.PLAIN.paint(1f).alpha < 0.62f)
    }

    @Test
    fun moreContrastPaintsItWhateverTheSettingSays() {
        prefs.edit().putInt(GlassLook.PREF, 100).commit()
        GlassLook.set(-1f, 1f)
        assertTrue(GlassKind.Panel.paint.luminance() < 0.01f)
        assertEquals(1f, GlassKind.Panel.paint.alpha)
        assertTrue(GlassLook.lineWide(0.5f) > 1f)
        // Under black text it is white
        assertEquals(Color.White.toArgb(), GlassLook.paint(GlassColors.GlassPlain, LightSolid).toArgb())
        // Colours stay colours
        assertTrue(GlassLook.dye(GlassColors.Accent, 0.75f).run { blue > 0.5f && contrast(Color.White, this) > 4.5f })
    }

    @Test
    fun tintedButtonsStayBrightWithNarrowRange() {
        val brightTints = listOf(GlassColors.Accent, GlassColors.Ok, Color(0xFFFF9F0A))
        for (tint in brightTints) {
            val expectedBase = tint.copy(alpha = 0.75f).alpha
            GlassLook.set(0f)
            assertEquals(expectedBase, GlassLook.dye(tint, 0.75f).alpha, 0f)

            GlassLook.set(1f)
            val clearAlpha = GlassLook.dye(tint, 0.75f).alpha
            assertTrue("Expected $clearAlpha < $expectedBase", clearAlpha < expectedBase)
            assertTrue("Expected $clearAlpha >= 0.64f", clearAlpha >= 0.64f)
            assertEquals(expectedBase * 0.86f, clearAlpha, 1f / 255f)
        }

        val expectedDangerBase = GlassColors.Danger.copy(alpha = 0.22f).alpha
        GlassLook.set(0f)
        assertEquals(expectedDangerBase, GlassLook.dye(GlassColors.Danger, 0.22f).alpha, 0f)
        GlassLook.set(1f)
        val dangerClearAlpha = GlassLook.dye(GlassColors.Danger, 0.22f).alpha
        assertTrue("Expected $dangerClearAlpha < $expectedDangerBase", dangerClearAlpha < expectedDangerBase)
        assertTrue("Expected $dangerClearAlpha >= 0.18f", dangerClearAlpha >= 0.18f)
        assertEquals(expectedDangerBase * 0.86f, dangerClearAlpha, 1f / 255f)

        val cases = brightTints.map { it to 0.75f } + (GlassColors.Danger to 0.22f)
        for ((tint, baseAlpha) in cases) {
            var prev = Float.POSITIVE_INFINITY
            for (i in 0..100) {
                GlassLook.set((i - 50) / 50f)
                val alpha = GlassLook.dye(tint, baseAlpha).alpha
                assertTrue("Non-monotonic alpha at i=$i for $tint: $alpha > $prev", alpha <= prev)
                prev = alpha
            }
        }
    }

    /** It belongs to the device: no PC, app or display preset has one of its own. */
    @Test
    fun itIsASettingOfTheDevice() {
        val spec = SettingsRegistry.find(GlassLook.PREF)!!
        assertEquals(GlassLook.DEFAULT, spec.default)
        assertFalse(GlassLook.PREF in SettingsLayers.OVERRIDABLE)
        assertEquals(0, spec.range!!.min)
        assertEquals(100, spec.range!!.max)
    }
}
