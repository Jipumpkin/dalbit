package com.limelight.ui.tint

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The quick menu's glass is one shader from Android 13 on, and pieces and bitmaps on 12. Both are the same glass. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "w1423dp-h889dp-land-xhdpi")
class DockGlassTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val d get() = context.resources.displayMetrics.density

    @After fun tearDown() {
        GlassSupport.most = 2
        GlassLook.set(0f)
    }

    private class Piece(val name: String, val w: Float, val h: Float, val corner: Float, val smooth: Float = 1f, val far: Float = 1f, val rest: Float = 32f)

    private val shapes = listOf(
        Piece("pane", 400f, 132f, 32f),
        Piece("pane on a phone", 400f, 96f, 32f),
        Piece("pill", 150f, 48f, 24f, rest = 24f),
        Piece("half way", 210f, 85f, 32f, far = 0.9f),
        Piece("just out of the button", 70f, 56f, 28f, smooth = 0.5f, far = 0.5f),
        Piece("button", 48f, 48f, 24f, smooth = 0f, far = 0f),
    )

    /** [shade]: as from Android 13 on. The Skia of these tests has another word for looking at a picture. */
    private fun drawn(p: Piece, shade: Boolean, ground: Int): Bitmap {
        GlassSupport.most = 1
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val glass = DockGlass(activity, StreamBackdrop(activity) { null })
        val shader = DockShade(d, DockShade.TEXT.replace("picture.eval(at)", "sample(picture, at)"))
        val room = 24 * d
        val l = room + 0.4f
        val t = room + 0.7f
        val r = room + p.w * d - 0.3f
        val b = room + p.h * d - 0.6f
        return onGpu((p.w * d + 2 * room).toInt(), (p.h * d + 2 * room).toInt(), ground) {
            if (shade) shader.draw(it, l, t, r, b, SquircleCurve(r - l, b - t, p.corner * d, p.smooth), null, DockLook.PLAIN.paint(0f).toArgb(), p.far)
            else glass.draw(it, View(activity), l, t, r, b, p.corner * d, p.smooth, p.rest * d, DockLook.PLAIN, 1f, p.far)
        }
    }

    @Test fun `both ways to draw it look alike`() {
        for (p in shapes) for (ground in listOf(Color.WHITE, Color.rgb(40, 90, 160))) {
            val a = drawn(p, true, ground)
            val b = drawn(p, false, ground)
            var most = 0
            var sum = 0L
            for (y in 0 until a.height) for (x in 0 until a.width) {
                val off = abs(Color.green(a.getPixel(x, y)) - Color.green(b.getPixel(x, y)))
                most = maxOf(most, off)
                sum += off
            }
            println("${p.name} on ${Integer.toHexString(ground)}: at most $most, on average ${sum.toFloat() / a.width / a.height}")
            assertTrue("${p.name}: $most", most <= 60)
        }
    }

    /** The middle is the paint, and there is nothing beyond the shadow. */
    @Test fun `only its edge is more than paint`() {
        val room = (24 * d).toInt()
        for (shade in listOf(true, false)) {
            val a = drawn(shapes[0], shade, Color.WHITE)
            assertEquals(Color.WHITE, a.getPixel(2, 2))
            assertEquals(Color.WHITE, a.getPixel(a.width / 2, room - (14 * d).toInt()))
            val fill = 255 - (1 - 30 / 255f) * 255 * (Dock.FILL ushr 24) / 255f
            assertEquals(fill, Color.green(a.getPixel(a.width / 2, a.height / 2)).toFloat(), 2f)
            // Light on the upper edge
            assertTrue(Color.green(a.getPixel(a.width / 2, room + 1)) > fill + 40)
        }
    }
}
