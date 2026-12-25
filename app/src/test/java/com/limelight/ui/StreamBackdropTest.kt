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

    @Test fun `the choice counts only where it is offered`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).setSystemFeature("android.hardware.touchscreen", true)
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().clear().putString(PreferenceConfiguration.DECK_GLASS_PREF_STRING, "blur").commit()
        val offered = StreamBackdrop.isOffered(context)
        assertEquals(offered, PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
        assertEquals(offered, SettingRequirements(context).met(SettingRequirement.STREAM_BLUR))
        prefs.edit().putBoolean(StreamBackdrop.PREF_TRY, true).commit()
        assertTrue(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
        assertTrue(SettingRequirements(context).met(SettingRequirement.STREAM_BLUR))
        prefs.edit().putString(PreferenceConfiguration.DECK_GLASS_PREF_STRING, "clear").commit()
        assertFalse(PreferenceConfiguration.readPreferences(context, prefs).deckGlassBlur)
    }

    @Test @Config(sdk = [30]) fun `never before Android 12`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(StreamBackdrop.PREF_TRY, true).commit()
        assertFalse(StreamBackdrop.isOffered(context))
    }
}
