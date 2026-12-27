package com.limelight.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.binding.input.advance_setting.element.CrownSurfaceRenderer
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingRequirement
import com.limelight.preferences.SettingRequirements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class])
class StreamBackdropTest {
    private fun picture(w: Int, h: Int, color: (Int, Int) -> Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { for (y in 0 until h) for (x in 0 until w) setPixel(x, y, color(x, y)) }

    @Test fun `one colour stays that colour, red red and blue blue`() {
        // Grey, as the colours are made stronger on purpose
        for (grey in intArrayOf(0, 1, 90, 200, 255)) {
            val soft = StreamBackdrop.Softener(2.5f).soften(picture(121, 80) { _, _ -> Color.rgb(grey, grey, grey) }).bitmap
            assertEquals(30, soft.width)
            assertEquals(20, soft.height)
            for (at in intArrayOf(0, 29)) assertEquals(Color.rgb(grey, grey, grey), soft.getPixel(at, 10))
        }
        val red = StreamBackdrop.Softener(2.5f).soften(picture(40, 40) { _, _ -> Color.RED }).bitmap.getPixel(5, 5)
        assertTrue(Color.red(red) == 255 && Color.blue(red) == 0)
    }

    @Test fun `the same picture is blurred again when it is to be softer`() {
        val softener = StreamBackdrop.Softener(2.5f)
        val edge = picture(160, 120) { x, _ -> if (x < 80) Color.BLACK else Color.WHITE }
        fun steps(b: Bitmap) = (0 until 40).count { Color.red(b.getPixel(it, 15)) in 3..252 }
        val little = steps(softener.soften(edge).bitmap)
        val more = softener.soften(edge, 28f)
        assertTrue(more.changed)
        assertTrue(steps(more.bitmap) > little)
        assertFalse(softener.soften(edge, 28f).changed)
    }

    @Test fun `black bars go into the blur, and only where they are`() {
        val white = picture(160, 120) { _, _ -> Color.WHITE }
        val over = StreamBackdrop.Softener(2.5f).soften(white, 14f, 2)
        assertEquals(40 + 2 * over.more, over.bitmap.width)
        assertEquals(30 + 2 * over.more, over.bitmap.height)
        val down = (0 until over.bitmap.height).map { Color.red(over.bitmap.getPixel(over.bitmap.width / 2, it)) }
        assertEquals(0, down.first())
        assertEquals(0, down.last())
        assertEquals(255, down[down.size / 2])
        // Half of it at the edge of the stream, from both sides
        assertEquals(255f, (down[over.more - 1] + down[over.more]).toFloat(), 4f)
        assertEquals(255, Color.red(over.bitmap.getPixel(0, over.bitmap.height / 2)))
        val beside = StreamBackdrop.Softener(2.5f).soften(white, 14f, 1).bitmap
        assertEquals(0, Color.red(beside.getPixel(0, beside.height / 2)))
        assertEquals(255, Color.red(beside.getPixel(beside.width / 2, 0)))
        // Without them there is nothing around it
        assertEquals(0, StreamBackdrop.Softener(2.5f).soften(white, 14f).more)
    }

    @Test fun `an edge becomes soft, and stays where it was`() {
        val soft = StreamBackdrop.Softener(2.5f).soften(picture(160, 120) { x, _ -> if (x < 80) Color.BLACK else Color.WHITE }).bitmap
        val row = (0 until 40).map { Color.red(soft.getPixel(it, 15)) }
        assertEquals(row.sorted(), row)
        assertTrue(row.first() == 0 && row.last() == 255)
        assertEquals(255f, (row[19] + row[20]).toFloat(), 4f)
        assertTrue(row[19] in 70..127)
        // The same downwards
        val down = StreamBackdrop.Softener(2.5f).soften(picture(160, 120) { _, y -> if (y < 60) Color.BLACK else Color.WHITE }).bitmap
        assertEquals(row.subList(10, 30), (5 until 25).map { Color.red(down.getPixel(20, it)) })
    }

    @Test fun `a still picture is not blurred again, and a new one leaves the last alone`() {
        val softener = StreamBackdrop.Softener(2.5f)
        val one = softener.soften(picture(40, 40) { _, _ -> Color.WHITE })
        assertTrue(one.changed)
        val again = softener.soften(picture(40, 40) { _, _ -> Color.WHITE })
        assertFalse(again.changed)
        assertTrue(one.bitmap === again.bitmap)
        val other = softener.soften(picture(40, 40) { _, _ -> Color.BLACK })
        assertTrue(other.changed && other.bitmap !== one.bitmap)
        assertEquals(Color.WHITE, one.bitmap.getPixel(5, 5))
    }

    @Test fun `the sharper picture is there when it is asked for`() {
        val softener = StreamBackdrop.Softener(2.5f)
        val edge = picture(160, 128) { x, _ -> if (x < 80) Color.BLACK else Color.WHITE }
        assertEquals(null, softener.soften(edge).fine)
        // Though the picture is the same
        val one = softener.soften(edge, bars = 0, fine = true)
        assertTrue(one.changed)
        val fine = one.fine!!
        assertEquals(80, fine.width)
        assertEquals(64, fine.height)
        assertEquals(listOf(0, 0, 255, 255), (38..41).map { Color.red(fine.getPixel(it, 30)) })
        val again = softener.soften(edge, fine = true)
        assertTrue(!again.changed && again.fine === fine)
        val other = softener.soften(picture(160, 128) { _, _ -> Color.RED }, fine = true)
        assertTrue(other.changed && other.fine !== fine)
        // Another size, and black beside it, which the sharper one has not
        val large = softener.soften(picture(320, 192) { _, _ -> Color.WHITE }, bars = 2, fine = true)
        assertEquals(160, large.fine!!.width)
        assertEquals(2, large.bars)
        assertTrue(large.more > 0 && Color.red(large.fine.getPixel(0, 0)) == 255)
        assertEquals(null, softener.soften(edge).fine)
    }

    @Test fun `what is behind is seen only within the glass and through it`() {
        fun draw(behind: Boolean): Bitmap {
            val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            val renderer = CrownSurfaceRenderer()
            if (behind) renderer.behind = { _, _ -> Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED } }
            renderer.drawButtonSurface(Canvas(bitmap), 120f, 120f, 24f, 2f, 0, 1f, 0f)
            return bitmap
        }
        val clear = draw(false)
        val blurred = draw(true)
        assertTrue(Color.alpha(clear.getPixel(60, 60)) < 200)
        assertEquals(255, Color.alpha(blurred.getPixel(60, 60)))
        assertTrue(Color.red(blurred.getPixel(60, 60)) in 140..190) // Red under black at 35%
        assertEquals(clear.getPixel(5, 5), blurred.getPixel(5, 5)) // Outside the round corner
    }

    /** A menu, a notice and the buttons can be there at the same time, and there is one picture. */
    @Test fun `one that goes takes nothing from the others`() {
        val backdrop = StreamBackdrop(ApplicationProvider.getApplicationContext()) { null }
        backdrop.add("buttons") {}
        assertEquals(StreamBackdrop.BUTTON_BLUR, backdrop.softness)
        backdrop.add("menu", 14f, true) {}
        backdrop.add("notice", 14f, true) {}
        backdrop.hold("menu", true)
        backdrop.hold("notice", true)
        backdrop.hold("notice", false)
        assertTrue(backdrop.held)
        backdrop.remove("menu")
        assertFalse(backdrop.held)
        assertTrue(backdrop.alsoFine)
        assertEquals(14f, backdrop.softness)
        backdrop.remove("notice")
        assertFalse(backdrop.alsoFine)
        assertEquals(StreamBackdrop.BUTTON_BLUR, backdrop.softness)
        // Of one that is not there it means nothing
        backdrop.hold("notice", true)
        assertFalse(backdrop.held)
    }

    /** One choice for the quick menu, the menus after it and the notices, for the device. */
    @Test fun `the menus are of glass unless the tint is chosen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
        assertTrue(PreferenceConfiguration.readPreferences(context, prefs).menuGlass)
        prefs.edit().putString(PreferenceConfiguration.STREAM_MENU_LOOK, "tint").commit()
        assertFalse(PreferenceConfiguration.readPreferences(context, prefs).menuGlass)
        val spec = com.limelight.preferences.SettingsRegistry.find(PreferenceConfiguration.STREAM_MENU_LOOK)!!
        assertEquals("liquid", spec.default)
        assertFalse(spec.key in com.limelight.profiles.SettingsLayers.OVERRIDABLE)
        assertTrue(SettingRequirements(context).met(SettingRequirement.STREAM_GLASS))
    }

    @Test @Config(sdk = [30]) fun `on Android 11 there is nothing to choose`() =
        assertFalse(SettingRequirements(ApplicationProvider.getApplicationContext()).met(SettingRequirement.STREAM_GLASS))

    /** As a notice comes and goes, the buttons stay as soft as they were. */
    @Test fun `the buttons have their own picture beside a softer one`() {
        val softener = StreamBackdrop.Softener(2.5f)
        val edge = picture(160, 120) { x, _ -> if (x < 80) Color.BLACK else Color.WHITE }
        fun row(b: Bitmap, more: Int) = (0 until 40).map { b.getPixel(it + more, 15 + more) }
        val alone = softener.soften(edge, bars = 3)
        val before = row(alone.bitmap, alone.more)
        assertEquals(null, alone.buttons)
        val both = softener.soften(edge, 28f, 3, buttons = true)
        assertTrue(both.changed)
        assertEquals(before, row(both.buttons!!, both.more))
        assertFalse(before == row(both.bitmap, both.more))
        assertTrue(both.buttons === softener.soften(edge, 28f, 3, buttons = true).buttons)
        // One that is less soft than the buttons
        val little = softener.soften(edge, 1f, 3, buttons = true)
        assertEquals(before, row(little.buttons!!, little.more))
    }

    @Test fun `the buttons ask for their own only beside other glass`() {
        val backdrop = StreamBackdrop(ApplicationProvider.getApplicationContext()) { null }
        backdrop.add("menu", 14f, true) {}
        assertFalse(backdrop.alsoButtons)
        backdrop.add("buttons") {}
        assertTrue(backdrop.alsoButtons)
        backdrop.remove("menu")
        assertFalse(backdrop.alsoButtons)
    }

    @Test fun `blurred buttons are there to be chosen, and clear ones without choosing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).setSystemFeature("android.hardware.touchscreen", true)
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().commit()
        assertTrue(SettingRequirements(context).met(SettingRequirement.STREAM_BLUR))
        assertFalse(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
        prefs.edit().putString(PreferenceConfiguration.DECK_GLASS_PREF_STRING, "blur").commit()
        assertTrue(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
        prefs.edit().putString(PreferenceConfiguration.DECK_GLASS_PREF_STRING, "clear").commit()
        assertFalse(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
    }

    @Test @Config(sdk = [30]) fun `never before Android 12`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString(PreferenceConfiguration.DECK_GLASS_PREF_STRING, "blur").commit()
        assertFalse(SettingRequirements(context).met(SettingRequirement.STREAM_BLUR))
        assertFalse(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
    }
}
