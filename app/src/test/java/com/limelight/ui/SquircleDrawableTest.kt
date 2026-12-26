package com.limelight.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.limelight.R
import com.limelight.ui.glass.squircle
import com.limelight.ui.tint.TintDrawable
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The `<shape>` with continuous corners that the drawables in XML are made of. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "xhdpi")
class SquircleDrawableTest {
    private val context: Context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme)
    private val d = context.resources.displayMetrics.density

    private fun drawn(what: Drawable, w: Int = 200, h: Int = 100): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        what.setBounds(0, 0, w, h)
        what.draw(Canvas(it))
    }

    private fun attribute(id: Int) = TypedValue().also { assertTrue(context.theme.resolveAttribute(id, it, true)) }.data

    /** The colours that a drawable is mostly made of. */
    private fun middle(what: Drawable) = drawn(what).getPixel(100, 50)

    @Test fun `all that use it can be read and drawn`() {
        val dir = listOf("src/main/res/drawable", "app/src/main/res/drawable").map(::File).first { it.isDirectory }
        val names = dir.listFiles()!!.filter { it.extension == "xml" && "SquircleDrawable" in it.readText() }.map { it.nameWithoutExtension }
        assertTrue("$names", names.size > 30)
        for (name in names) {
            val id = R.drawable::class.java.getField(name).getInt(null)
            for (state in listOf(intArrayOf(), intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_selected))) {
                // The second time it comes out of the cache
                repeat(2) {
                    val a = ContextCompat.getDrawable(context, id)!!.apply { setState(state) }
                    val b = AppCompatResources.getDrawable(context, id)!!.apply { setState(state) }
                    assertTrue(name, drawn(a).sameAs(drawn(b)))
                }
            }
        }
    }

    @Test fun `it asks the theme for its colours`() {
        repeat(2) {
            val row = ContextCompat.getDrawable(context, R.drawable.app_dialog_list_item_bg)!!
            assertEquals(0, middle(row))
            row.setState(intArrayOf(android.R.attr.state_focused))
            assertEquals(Color.alpha(attribute(R.attr.appAccent10)), Color.alpha(middle(row)))
            val key = ContextCompat.getDrawable(context, R.drawable.keyboard_key_refined_selector)!!.apply { setState(intArrayOf(android.R.attr.state_pressed)) }
            // On the rim
            assertEquals(attribute(R.attr.appAccent), drawn(key).getPixel(100, 0))
        }
    }

    /** As a `<shape>` of the same numbers, but for the corners, which are cut along the outline of the library. */
    @Test fun `only the corners are not those of a shape`() {
        val fill = Color.rgb(30, 60, 90)
        val rim = Color.rgb(200, 210, 220)
        val r = 24 * d
        val new = drawn(SquircleDrawable(fill, r).apply { setStroke(d, rim) })
        val old = drawn(GradientDrawable().apply { setColor(fill); cornerRadius = r; setStroke(d.toInt(), rim) })
        val by = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val path = Path().also { squircle(it, d / 2, d / 2, 200 - d / 2, 100 - d / 2, r) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(by).apply {
            drawPath(path, paint.apply { color = fill })
            drawPath(path, paint.apply { color = rim; style = Paint.Style.STROKE; strokeWidth = d })
        }
        var other = 0
        for (y in 0 until 100) for (x in 0 until 200) {
            assertEquals(by.getPixel(x, y), new.getPixel(x, y))
            if (new.getPixel(x, y) == old.getPixel(x, y)) continue
            other++
            assertTrue("$x $y", minOf(x, 199 - x) < 1.7f * r + 1 && minOf(y, 99 - y) < 1.7f * r + 1)
        }
        assertTrue("$other", other > 20)
    }

    @Test fun `it leaves room and follows alpha and tint`() {
        val room = Rect()
        assertTrue(ContextCompat.getDrawable(context, R.drawable.deck_popup_menu_bg)!!.getPadding(room))
        assertEquals(Rect(0, (6 * d).toInt(), 0, (6 * d).toInt()), room)
        assertFalse(SquircleDrawable(-1, 4f).getPadding(room))

        val one = SquircleDrawable(Color.RED, 20f)
        one.alpha = 128
        assertEquals(128, Color.alpha(middle(one)))
        one.alpha = 255
        one.setTint(Color.BLUE)
        assertEquals(Color.BLUE, middle(one))
        one.setTintList(null)
        assertEquals(Color.RED, middle(one))
    }

    /** What is changed in one place is not changed in others that come from the same resource. */
    @Test fun `each is its own`() {
        val a = ContextCompat.getDrawable(context, R.drawable.crown_config_section_bg) as SquircleDrawable
        val before = a.color
        a.color = Color.GREEN
        assertEquals(Color.GREEN, a.color)
        assertEquals(before, (ContextCompat.getDrawable(context, R.drawable.crown_config_section_bg) as SquircleDrawable).color)
        val copy = a.constantState!!.newDrawable() as SquircleDrawable
        a.color = Color.RED
        assertEquals(Color.GREEN, copy.color)
        val key = ContextCompat.getDrawable(context, R.drawable.bg_ax_keyboard_button) as LayerDrawable
        assertTrue((key.constantState!!.newDrawable() as LayerDrawable).getDrawable(0) is SquircleDrawable)
    }

    private fun outlines() {
        val sizes = listOf(Rect(0, 0, 200, 100), Rect(0, 0, 100, 100), Rect(3, 5, 903, 107), Rect(0, 0, 0, 0))
        for (at in sizes) for (r in listOf(-1f, 0f, 12f, 40f, 500f)) for (what in listOf(SquircleDrawable(-1, r), TintDrawable(-1, r).apply { setDensity(2f) })) {
            what.bounds = at
            val outline = Outline().apply { alpha = 1f }
            what.getOutline(outline)
            assertEquals("$at $r", at.isEmpty, outline.isEmpty)
            assertEquals(1f, outline.alpha)
            if (at.isEmpty) continue
            // Android 13 cuts along it
            if (android.os.Build.VERSION.SDK_INT >= 33) assertTrue("$at $r", outline.canClip())
        }
        val clear = Outline()
        SquircleDrawable(0x80FFFFFF.toInt(), 9f).apply { setBounds(0, 0, 50, 40) }.getOutline(clear)
        assertEquals(0f, clear.alpha)
    }

    @Test fun `shadows and cutting follow it`() = outlines()

    /** Their outlines take less. It must not fall. */
    @Test @Config(sdk = [28]) fun `shadows on Android 9`() = outlines()

    @Test @Config(sdk = [30]) fun `shadows on Android 11`() = outlines()

    /** The corner of a capsule reaches less far out than a half circle, though its ends are as far out. */
    @Test fun `a radius below 0 is a capsule`() {
        val new = drawn(SquircleDrawable(-1, -1f))
        val old = drawn(GradientDrawable().apply { setColor(-1); cornerRadius = 500f })
        var less = 0
        for (y in 0 until 100) for (x in 0 until 200) less += abs(Color.alpha(old.getPixel(x, y)) - Color.alpha(new.getPixel(x, y)))
        assertTrue("$less", less > 255 * 10)
        assertEquals(255, Color.alpha(new.getPixel(1, 50)))
    }
}
