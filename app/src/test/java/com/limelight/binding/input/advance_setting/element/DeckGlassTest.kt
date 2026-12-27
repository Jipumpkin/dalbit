package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import com.limelight.ui.glass.squircle
import kotlin.math.abs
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

    private fun bitmap(w: Int, h: Int, draw: (Canvas) -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    /** What [draw] looks like over a scene of one grey, with room for its shadow. */
    private fun over(scene: Int, draw: (Canvas) -> Unit) = bitmap(300, 300) {
        it.drawColor(Color.rgb(scene, scene, scene))
        it.translate(50f, 50f)
        draw(it)
    }

    @Test fun `a press lightens the button a little, and nothing around it`() {
        fun button(scene: Int, press: Float, lit: Boolean = false, opacity: Float = 1f) = over(scene) {
            CrownSurfaceRenderer().drawButtonSurface(it, 200f, 200f, 50f, 2f, 0, opacity, press, lit)
        }
        val outline = Path().also { squircle(it, 3f, 3f, 197f, 197f, 50f); it.offset(50f, 50f) }
        val mask = bitmap(300, 300) { it.drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG)) }
        for (scene in listOf(0, 128, 255)) {
            val rest = button(scene, 0f)
            val held = button(scene, 1f)
            val lit = button(scene, 0f, lit = true)
            val on = Color.red(lit.getPixel(150, 150))
            val by = Color.red(held.getPixel(150, 150)) - Color.red(rest.getPixel(150, 150))
            assertTrue("$scene: $by", by in 20..90)
            assertTrue("$scene, a switch that is on: $on", Color.red(held.getPixel(150, 150)) > on)
            // Just inside the edge it is not like at rest, nor like a switch that is on, whatever the scene
            for (other in listOf(rest, lit)) assertTrue("$scene", Color.red(held.getPixel(150, 56)) - Color.red(other.getPixel(150, 56)) > 20)
            // Where the edge runs through a pixel, the two may count it a little differently
            for (y in 0 until 300) for (x in 0 until 300) if (Color.alpha(mask.getPixel(x, y)) == 0)
                assertEquals("$scene: $x, $y", Color.red(rest.getPixel(x, y)).toFloat(), Color.red(held.getPixel(x, y)).toFloat(), 10f)
            assertTrue(button(scene, 1f, opacity = 0f).sameAs(over(scene) {}))
        }
    }

    @Test fun `only the arm that is held gets lighter`() {
        fun pad(vararg arms: Float) = over(0) { CrownSurfaceRenderer().drawPad(it, 200f, 200f, 2f, 0, 1f, arms) }
        val rest = pad(0f, 0f, 0f, 0f)
        val right = pad(0f, 0f, 1f, 0f)
        assertTrue(Color.red(right.getPixel(244, 135)) - Color.red(rest.getPixel(244, 135)) > 50)
        for (y in 0 until 300) for (x in 0 until 300) if (x < 180 || x >= 248 || y !in 102..197)
            assertEquals("$x, $y", rest.getPixel(x, y), right.getPixel(x, y))
    }

    /** The scene that is worst for white letters. Next to them is their shadow, which has to make up for the lighter glass. */
    @Test fun `letters read as well on a held button`() {
        fun contrast(press: Float): Double {
            val button = over(255) {
                CrownSurfaceRenderer().run {
                    drawButtonSurface(it, 200f, 200f, 50f, 2f, 0, 1f, press)
                    drawButtonContent(it, 200f, 200f, 2f, "A", null, null, 40, 1f, press, Element.CROWN_CONTENT_MODE_TEXT)
                }
            }
            val shades = (100 until 200).flatMap { y -> (100 until 200).map { x -> Color.luminance(button.getPixel(x, y)).toDouble() } }.sorted()
            val letter = shades.last()
            // Everything near them that is darker than the plain glass
            val near = shades.filter { it < Color.luminance(button.getPixel(70, 150)) - 0.02 }
            return (letter + 0.05) / (near.average() + 0.05)
        }
        val rest = contrast(0f)
        val held = contrast(1f)
        assertTrue("$rest at rest, $held held", held > rest * 0.9)
    }

    /** How many pixels of a painted piece of glass are not where [outline] is. Outside of it there is only the shadow. */
    private fun off(shape: DeckGlass.Shape, w: Int, h: Int, radius: Float, outline: Path): Int {
        val glass = bitmap(w, h) { DeckGlass(2f).draw(it, shape, w.toFloat(), h.toFloat(), radius, 0xFFFF0000.toInt(), false, 0f, 1f) }
        val mask = bitmap(w, h) { it.drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG)) }
        return (0 until w * h).count {
            val there = Color.alpha(glass.getPixel(it % w, it / w))
            when (Color.alpha(mask.getPixel(it % w, it / w))) {
                255 -> there < 250
                0 -> there > 160
                else -> false
            }
        }
    }

    @Test fun `buttons have continuous corners, and round ones are circles`() {
        for ((w, h, r) in listOf(Triple(300, 300, 90f), Triple(400, 200, 100f), Triple(200, 400, 100f), Triple(260, 200, 100f), Triple(300, 200, 0f))) {
            val outline = Path().also { squircle(it, 0f, 0f, w.toFloat(), h.toFloat(), r) }
            assertEquals("$w x $h, $r", 0, off(DeckGlass.Shape.BUTTON, w, h, r, outline))
        }
        val round = Path().apply { addRoundRect(0f, 0f, 400f, 200f, 100f, 100f, Path.Direction.CW) }
        assertTrue(off(DeckGlass.Shape.BUTTON, 400, 200, 100f, round) > 0)
        val circle = Path().apply { addCircle(100f, 100f, 100f, Path.Direction.CW) }
        for (shape in listOf(DeckGlass.Shape.BUTTON, DeckGlass.Shape.STICK_BASE)) assertEquals(0, off(shape, 200, 200, 100f, circle))
    }

    /** Of any size: where there is little room its corners reach less far, and never past each other. */
    @Test fun `the pad is a cross with continuous corners`() {
        for ((w, h) in listOf(320 to 320, 600 to 300, 300 to 600, 100 to 100, 60 to 60)) {
            val name = "$w x $h"
            val radius = minOf(w, h) * 0.08f
            val see = Paint().apply { color = Color.WHITE }
            val pad = bitmap(w, h) { DeckGlass(2f).draw(it, DeckGlass.Shape.PAD, w.toFloat(), h.toFloat(), radius, 0, false, 0f, 1f, see) }
            fun there(x: Int, y: Int) = Color.alpha(pad.getPixel(x, y)) == 255
            var wrong = 0
            for (y in 0 until h) for (x in 0 until w) {
                // Alike on all sides
                if (there(x, y) != there(w - 1 - x, y) || there(x, y) != there(x, h - 1 - y)) wrong++
                val dx = abs(x + 0.5f - w / 2f) / (w / 2f)
                val dy = abs(y + 0.5f - h / 2f) / (h / 2f)
                // The arms but for their corners, and nothing in the four empty places but for the bends
                val armX = dy < 0.34f * 0.4f && dx < 0.97f
                val armY = dx < 0.34f * 0.4f && dy < 0.97f
                if ((armX || armY) && !there(x, y)) wrong++
                if (dx > 0.34f + 24f / w && dy > 0.34f + 24f / h && there(x, y)) wrong++
            }
            // Pixels on the edge may fall to either side
            assertTrue("$name: $wrong", wrong <= 8)
        }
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
