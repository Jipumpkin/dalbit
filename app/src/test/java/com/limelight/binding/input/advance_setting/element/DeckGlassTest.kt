package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class DeckGlassTest {
    private val columns = with(Element) {
        listOf(COLUMN_INT_ELEMENT_NORMAL_COLOR, COLUMN_INT_ELEMENT_PRESSED_COLOR, COLUMN_INT_ELEMENT_BACKGROUND_COLOR,
            COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR, COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR)
    }

    private fun button(theme: CrownMaterialTheme, text: String? = "A", change: (Int) -> Int = { it }): Map<String, Any?> {
        val values = ContentValues().also(theme::applyColorsToContentValues)
        return columns.associateWith<String, Any?> { change(values.getAsInteger(it)).toLong() } + mapOf(
            Element.COLUMN_INT_ELEMENT_TYPE to Element.ELEMENT_TYPE_DIGITAL_COMMON_BUTTON.toLong(),
            Element.COLUMN_STRING_ELEMENT_TEXT to text, Element.COLUMN_STRING_ELEMENT_VALUE to "k29")
    }

    private fun faded(color: Int, part: Float) = (color and 0xFFFFFF) or (((color ushr 24) * part).toInt() shl 24)

    @Test fun `an untouched button of any theme is all there`() {
        for (theme in CrownMaterialTheme.values()) assertEquals(theme.id, 100, CrownMaterialTheme.shownBefore(button(theme), theme.id, null))
    }

    @Test fun `a button made half as strong stays so`() {
        for (theme in CrownMaterialTheme.values()) {
            assertEquals(theme.id, 50f, CrownMaterialTheme.shownBefore(button(theme) { faded(it, 0.5f) }, theme.id, null).toFloat(), 2f)
        }
    }

    @Test fun `a button nobody could see stays unseen`() {
        val theme = CrownMaterialTheme.FROSTED_GLASS
        // Without a name its letters' colour was never seen, nor is the one for being pressed at rest
        val hidden = button(theme, text = "") + mapOf(
            Element.COLUMN_INT_ELEMENT_NORMAL_COLOR to 0L, Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR to 0L)
        assertEquals(0, CrownMaterialTheme.shownBefore(hidden, theme.id, null))
        // With one, or with an icon, there was something to see
        assertEquals(100, CrownMaterialTheme.shownBefore(hidden + (Element.COLUMN_STRING_ELEMENT_TEXT to "A"), theme.id, null))
        assertEquals(100, CrownMaterialTheme.shownBefore(hidden, theme.id, CrownSurfaceRenderer.ICON_MENU))
    }

    @Test fun `a button from before the themes`() {
        val old = button(CrownMaterialTheme.FROSTED_GLASS) { 0xF0888888.toInt() } + (Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR to 0L)
        assertEquals(100, CrownMaterialTheme.shownBefore(old, null, null))
    }

    @Test fun `bright colours are darkened until white can be read on them`() {
        val yellow = 0x80FFD60A.toInt()
        val used = DeckGlass.readable(yellow)
        assertEquals(yellow ushr 24, used ushr 24)
        assertTrue(Color.green(used) < Color.green(yellow))
        val violet = 0x807C5CFF.toInt()
        assertTrue(Color.blue(DeckGlass.readable(violet)) >= Color.blue(violet) * 0.8f)
        assertEquals(0, DeckGlass.readable(0))
    }

    @Test fun `a press turns round where it is`() {
        val press = PressFade()
        assertFalse(press.step(false, 0))
        assertTrue(press.step(true, 1000))
        assertTrue(press.step(true, 1020))
        val halfway = press.value
        assertTrue(halfway > 0f && halfway < 1f)
        press.step(false, 1021)
        assertEquals(halfway, press.value, 0.05f)
        assertFalse(press.step(false, 1200))
        assertEquals(0f, press.value, 0f)
        press.step(true, 2000)
        assertFalse(press.step(true, 2045))
        assertEquals(1f, press.value, 0f)
    }

    @Test fun `a pressed button is white, an unseen one draws nothing`() {
        fun middle(press: Float, opacity: Float): Int {
            val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            CrownSurfaceRenderer().drawButtonSurface(Canvas(bitmap), 120f, 120f, 24f, 2f, 0, opacity, press)
            return bitmap.getPixel(60, 60)
        }
        assertTrue(Color.red(middle(1f, 1f)) > 230)
        assertTrue(Color.red(middle(0f, 1f)) < 120 && Color.alpha(middle(0f, 1f)) in 1..200)
        assertEquals(0, middle(1f, 0f))
    }

    @Test fun `an old profile keeps its colours and theme`() {
        val db = SuperConfigDatabaseHelper(RuntimeEnvironment.getApplication())
        val config = db.queryAllConfigIds().firstOrNull() ?: 0L
        val values = DigitalCommonButton.getInitialInfo().apply {
            CrownMaterialTheme.CYBER_GLOW.applyColorsToContentValues(this)
            put(Element.COLUMN_LONG_CONFIG_ID, config)
            put(Element.COLUMN_LONG_ELEMENT_ID, 77L)
            put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, """{"materialPreset":"cyber_glow"}""")
        }
        db.insertElement(values)
        val shared = db.exportConfig(config)
        assertEquals(0, db.importConfig(shared))
        val copy = db.queryAllConfigIds().last { it != config }
        val row = db.queryAllElementAttributes(copy, db.queryAllElementIds(copy).single())
        for (column in columns) assertEquals(column, values.getAsInteger(column).toLong(), row[column])
        assertEquals("""{"materialPreset":"cyber_glow"}""", row[Element.COLUMN_STRING_EXTRA_ATTRIBUTES])
        assertEquals(100, CrownMaterialTheme.shownBefore(row, "cyber_glow", null))
    }
}
