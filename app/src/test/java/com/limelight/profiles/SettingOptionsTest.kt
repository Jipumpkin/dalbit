package com.limelight.profiles

import android.content.Context
import android.content.SharedPreferences
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.preferences.SettingsRegistry
import com.limelight.shadows.ShadowGameManager
import com.limelight.shadows.ShadowMoonBridge
import com.limelight.ui.ThemeMode
import com.limelight.ui.settings.DeviceModes
import com.limelight.ui.settings.ScopedSettings
import com.limelight.ui.settings.choices
import com.limelight.ui.settings.displayPixels
import com.limelight.ui.settings.readDeviceModes
import com.limelight.ui.settings.refreshRate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

/** The resolutions and frame rates the new settings offer on a device, as the old settings did. */
@Config(sdk = [33], shadows = [ShadowMoonBridge::class, ShadowGameManager::class])
@RunWith(RobolectricTestRunner::class)
class SettingOptionsTest {
    private lateinit var context: Context
    private lateinit var main: SharedPreferences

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
    }

    private fun list(key: String, modes: DeviceModes?) =
        choices(context, ScopedSettings(context, null, null), SettingsRegistry.find(key)!!, modes)

    private fun modes(vararg sizes: Pair<Int, Int>, maxWidth: Int = 3840, rate: Float = 60f, beside: Pair<Int, Int>? = null) =
        DeviceModes(beside, sizes.toList(), maxWidth, rate)

    @Test
    fun `a stored light theme counts as dark, stays stored, and cannot be chosen for now`() {
        for (stored in listOf("light", "system")) {
            main.edit().putString(ThemeMode.KEY, stored).commit()
            val theme = SettingsRegistry.find(ThemeMode.KEY)!!
            val settings = ScopedSettings(context, null, null)
            assertEquals("dark", settings.value(theme))
            assertFalse(settings.canReset(theme))
            assertEquals(listOf("dark" to true, "light" to false, "system" to false), list(ThemeMode.KEY, null).map { it.value to it.usable })
            ThemeMode.apply(context)
            assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
            assertEquals(stored, main.getString(ThemeMode.KEY, null))
        }
    }

    @Test
    fun `the device's own size is added and sizes it cannot show are left out`() {
        val list = list("list_resolution", modes(1920 to 1200, maxWidth = 1920))
        val values = list.map { it.value }
        assertTrue("1920x1080" in values)
        assertFalse("2560x1440" in values)
        assertFalse("3840x2160" in values)
        assertTrue(list.single { it.value == "1920x1200" }.added)
    }

    @Test
    fun `nothing is hidden while the device is unknown and 720p always stays`() {
        assertTrue("3840x2160" in list("list_resolution", null).map { it.value })
        assertTrue("3840x2160" in list("list_resolution", modes(maxWidth = 0)).map { it.value })
        assertTrue("1280x720" in list("list_resolution", modes(maxWidth = 1280)).map { it.value })
    }

    @Test
    fun `custom sizes come first and a size is listed once`() {
        main.edit().putString("edit_diy_w_h", "2000x1200, 1280x720").commit()
        val added = list("list_resolution", modes(2000 to 1200, 2800 to 1752, beside = 2700 to 1752)).filter { it.added }
        assertEquals(listOf("2000x1200", "2700x1752", "2800x1752"), added.map { it.value })
    }

    @Test
    fun `a value in use stays although the device cannot show it`() {
        main.edit().putString("list_resolution", "3840x2160").putString("list_fps", "120").commit()
        assertTrue("3840x2160" in list("list_resolution", modes(maxWidth = 1920)).map { it.value })
        assertTrue("120" in list("list_fps", modes()).map { it.value })
        assertEquals("3840x2160", main.getString("list_resolution", null))
    }

    @Test
    fun `frame rates follow the screen unless unlocked`() {
        // The custom rate has a default, which is offered like one the user typed
        assertEquals(listOf("30", "60", "59.94"), list("list_fps", modes()).map { it.value })
        main.edit().putString("custom_refresh_rate", "").commit()
        assertEquals(listOf("30", "60"), list("list_fps", modes()).map { it.value })
        assertEquals(listOf("30", "60", "90"), list("list_fps", modes(rate = 90f)).map { it.value })
        assertEquals(listOf("30", "60", "90", "120", "144"), list("list_fps", modes(rate = 144f)).map { it.value })
        main.edit().putBoolean("checkbox_unlock_fps", true).putString("custom_refresh_rate", "59.94").commit()
        assertEquals(listOf("30", "60", "90", "120", "59.94"), list("list_fps", modes()).map { it.value })
    }

    @Test
    fun `a typed frame rate is stored without needless zeros`() {
        assertEquals("59.94", refreshRate("59.940"))
        assertEquals("120", refreshRate(" 120 "))
        assertEquals("100", refreshRate("100.0"))
        for (bad in listOf("", "0", "-60", ".", "10000", "0.0001")) assertNull(bad, refreshRate(bad))
    }

    @Test
    fun `another screen of the device is told apart by its size, turning it is not`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, "w400dp-h800dp-port-mdpi")
        val outer = displayPixels(activity)
        assertEquals(outer, readDeviceModes(activity).pixels)
        ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, "w800dp-h400dp-land-mdpi")
        assertEquals(outer, displayPixels(activity))
        ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, "w900dp-h800dp-land-mdpi")
        assertEquals(900 * 800, displayPixels(activity))
        assertTrue(900 to 800 in readDeviceModes(activity).sizes)
    }
}
