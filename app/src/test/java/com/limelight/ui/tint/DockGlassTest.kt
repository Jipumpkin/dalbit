package com.limelight.ui.tint

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import kotlin.math.abs
import kotlin.math.roundToInt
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
        DockValues.set("best")
    }

    private class Piece(val name: String, val w: Float, val h: Float, val corner: Float, val far: Float = 1f, val rest: Float = 32f)

    private val shapes = listOf(
        Piece("pane", 400f, 132f, 32f),
        Piece("pane on a phone", 400f, 96f, 32f),
        Piece("pill", 150f, 48f, 24f, rest = 24f),
        Piece("half way", 210f, 85f, 32f, far = 0.9f),
        Piece("just out of the button", 70f, 56f, 28f, far = 0.5f),
        Piece("button", 48f, 48f, 24f, far = 0f),
    )

    private fun shader() = DockShade(d, DockShade.TEXT.replace(Regex("(\\w+)\\.eval\\((\\w+)\\)"), "sample($1, $2)"))

    /** [shade]: as from Android 13 on. The Skia of these tests has another word for looking at a picture. */
    private fun drawn(p: Piece, shade: Boolean, ground: Int): Bitmap {
        GlassSupport.most = 1
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val glass = DockGlass(activity, StreamBackdrop(activity) { null })
        val room = 24 * d
        val l = room + 0.4f
        val t = room + 0.7f
        val r = room + p.w * d - 0.3f
        val b = room + p.h * d - 0.6f
        return onGpu((p.w * d + 2 * room).toInt(), (p.h * d + 2 * room).toInt(), ground) {
            if (shade) shader().draw(it, l, t, r, b, SquircleCurve(r - l, b - t, p.corner * d), null, 0f, DockLook.PLAIN.paint(0f), DockLook.PLAIN.paint(1f), true, 1f, p.far)
            else glass.draw(it, View(activity), l, t, r, b, p.corner * d, p.rest * d, DockLook.PLAIN, 1f, p.far)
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

    /** A piece with a picture behind it, which is as large as the pixels it is on. The piece begins [ROOM] dp from its corner. */
    private fun over(p: Piece, look: DockLook = DockLook.PLAIN, pane: Boolean = true, film: RectF = RectF(-1e6f, -1e6f, 1e6f, 1e6f), seen: Float = 1f,
                     alpha: Float = 1f, picture: (Int, Int) -> Int): Bitmap {
        val w = ((p.w + 2 * ROOM) * d).toInt()
        val h = ((p.h + 2 * ROOM) * d).toInt()
        val behind = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        behind.setPixels(IntArray(w * h) { picture(it % w, it / w) }, 0, w, 0, 0, w, h)
        val soft = BitmapShader(behind, Shader.TileMode.DECAL, Shader.TileMode.DECAL)
        val fine = BitmapShader(behind, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val l = ROOM * d
        return onGpu(w, h, Color.BLACK) {
            shader().draw(it, l, l, l + p.w * d, l + p.h * d, SquircleCurve(p.w * d, p.h * d, p.corner * d), DockPicture(soft, fine, film), seen,
                look.paint(0f), look.paint(1f), pane, alpha, alpha, look == DockLook.PANEL)
        }
    }

    private fun contrast(color: Int) = 1.05f / (androidx.compose.ui.graphics.Color(color).luminance() + 0.05f)

    /** The values as they are chosen, over the brightest there is. Words come up to 10 dp to the edge of the pane, and 5 dp to that of a pill. */
    @Test fun `white words can be read wherever they are`() {
        var least = 99f
        for (i in 0..100 step 10) {
            GlassLook.set((i - 50) / 50f)
            for (look in DockLook.entries) for (pane in listOf(true, false)) {
                if (pane && look != DockLook.PLAIN && look != DockLook.PANEL) continue
                val p = if (pane) shapes[1] else shapes[2]
                val a = over(p, look, pane) { _, _ -> Color.WHITE }
                val curve = SquircleCurve(p.w * d, p.h * d, p.corner * d)
                for (y in 0 until a.height step 2) for (x in 0 until a.width step 7) {
                    val out = curve.outside(abs(x + 0.5f - a.width / 2f) - p.w * d / 2, abs(y + 0.5f - a.height / 2f) - p.h * d / 2)
                    if (out > -(if (pane) 10 else 5) * d) continue
                    val c = contrast(a.getPixel(x, y))
                    least = minOf(least, c)
                    assertTrue("$look at $i, $x $y: $c", c >= 4.5f)
                }
            }
            // Any colour, not only white, and on the way from the tint
            val tone = DockValues.Tone(GlassLook.clear)
            for (r in 0..8) for (g in 0..8) for (b in 0..8) for (seen in listOf(0.3f, 0.7f, 1f)) {
                val (x, y, z) = tone.of(r / 8f, g / 8f, b / 8f)
                val tint = DockLook.PLAIN.paint(0f).compositeOver(androidx.compose.ui.graphics.Color.White)
                fun mix(from: Float, to: Float) = from + (to - from) * seen
                val c = 1.05f / (androidx.compose.ui.graphics.Color(mix(tint.red, x), mix(tint.green, y), mix(tint.blue, z)).luminance() + 0.05f)
                assertTrue("$r $g $b at $i, $seen of it: $c", c >= 4.5f)
            }
        }
        println("the least contrast is $least")
    }

    /** Those that are fainter lie on a pill only. */
    @Test fun `fainter words can be read too`() {
        val white = androidx.compose.ui.graphics.Color.White
        for (i in 0..100 step 5) {
            GlassLook.set((i - 50) / 50f)
            for (seen in 0..10) {
                val ground = DockLook.PLAIN.paint(seen / 10f).compositeOver(white)
                val words = androidx.compose.ui.graphics.Color(Dock.soft).compositeOver(ground)
                val c = (words.luminance() + 0.05f) / (ground.luminance() + 0.05f)
                assertTrue("at $i, $seen of the picture: $c", c >= 4.5f)
            }
        }
    }

    /** On a panel or a notice there are cards, fainter words and coloured buttons. While the picture comes it is not worse than the tint. */
    @Test fun `every word on a panel can be read`() {
        val white = androidx.compose.ui.graphics.Color.White
        fun over(color: Int, ground: androidx.compose.ui.graphics.Color) = androidx.compose.ui.graphics.Color(color).compositeOver(ground)
        fun words(ink: Int, ground: androidx.compose.ui.graphics.Color) = (over(ink, ground).luminance() + 0.05f) / (ground.luminance() + 0.05f)
        for (i in 0..100 step 5) {
            GlassLook.set((i - 50) / 50f)
            val top = DockValues.Tone(GlassLook.clear, deep = true).of(1f, 1f, 1f)[0]
            // As the shader paints it, and evenly as on Android 12
            for (pane in listOf(androidx.compose.ui.graphics.Color(top, top, top), DockLook.PANEL.paint(1f).compositeOver(white))) {
                val card = over(Tint.FILL, pane)
                val bar = over(Tint.DARK, card)
                val all = mapOf("on the pane" to words(Tint.TEXT2, pane), "on a card" to words(Tint.TEXT2, card),
                    "the row in use" to words(Tint.ON_CHOSEN, over(Tint.PRESS, card)), "a choice" to words(Tint.TEXT2, bar),
                    "the choice in use" to words(Tint.TEXT, over(0x33FFFFFF, bar)), "a badge" to words(Tint.TEXT, over(0x38FF9F0A, card)),
                    "a warning" to words(Tint.TEXT2, over(Tint.WARN_FILL, pane)), "danger" to words(Tint.TEXT, over(Tint.DANGER_FILL, pane)))
                for ((name, c) in all) assertTrue("$name at $i: $c", c >= 4.5f)
            }
        }
        GlassLook.set(0f)
        assertEquals(TintDrawable.DEFAULT_FILL, DockLook.PANEL.paint(0f).toArgb())
    }

    /** The shader paints a panel with the darker of the two. */
    @Test fun `a panel is darker than the dock`() {
        for (clear in listOf(0f, 1f)) {
            GlassLook.set(clear)
            val p = shapes[0]
            val a = over(p, DockLook.PANEL) { _, _ -> Color.WHITE }
            assertEquals(DockValues.Tone(clear, true).of(1f, 1f, 1f)[1] * 255, Color.green(a.getPixel(a.width / 2, a.height / 2)).toFloat(), 1.5f)
        }
    }

    @Test fun `the paint keeps the order of what is bright, and makes nothing dark lighter`() {
        for (i in 0..100 step 10) {
            GlassLook.set((i - 50) / 50f)
            val tone = DockValues.Tone(GlassLook.clear)
            var last = -1f
            for (v in 0..255) {
                val now = tone.of(v / 255f, v / 255f, v / 255f)[0]
                assertTrue(now >= last)
                last = now
                val before = DockLook.PLAIN.paint(1f).compositeOver(androidx.compose.ui.graphics.Color(v, v, v)).red
                if (v <= 40) assertTrue("$v at $i: $before to $now", now <= before + 1.5f / 255)
            }
        }
        // Where it is painted it is one colour
        assertEquals(30f, DockValues.Tone(-1f).of(0.2f, 0.9f, 0.4f)[1] * 255, 0.01f)
    }

    @Test fun `the shader paints as the numbers say`() {
        for (clear in listOf(-0.5f, 0f, 1f)) for (color in listOf(Color.WHITE, Color.BLACK, Color.rgb(200, 90, 30), Color.rgb(20, 60, 180))) {
            GlassLook.set(clear)
            val a = over(shapes[0]) { _, _ -> color }.let { it.getPixel(it.width / 2, it.height / 2) }
            val to = DockValues.Tone(clear).of(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f).map { (it * 255).roundToInt() }
            assertEquals(to[0].toFloat(), Color.red(a).toFloat(), 1.5f)
            assertEquals(to[1].toFloat(), Color.green(a).toFloat(), 1.5f)
            assertEquals(to[2].toFloat(), Color.blue(a).toFloat(), 1.5f)
        }
    }

    /** A picture that gets lighter slowly has bands, each of one colour. The grain mixes the two colours where they meet, and adds no other. */
    @Test fun `bands are broken up`() {
        val a = over(shapes[0]) { x, _ -> (30 + x / 40).let { Color.rgb(it, it, it) } }
        val y = a.height / 2
        val row = (a.width / 4 until a.width * 3 / 4).map { Color.green(a.getPixel(it, y)) }
        val changes = row.zipWithNext().count { (p, q) -> p != q }
        println("grain: $changes changes in ${row.size}, ${row.min()} to ${row.max()}")
        assertTrue("$changes", changes > row.size / 8)
        assertTrue(row.zipWithNext().all { (p, q) -> abs(p - q) <= 1 })
    }

    /** A line across the picture 20 dp in is there, and seen again close to the edge; and further in than the bend goes nothing moves. */
    @Test fun `the picture is bent at the edge and only there`() {
        val under = (ROOM + shapes[0].h) * d // The lower edge
        fun seen(line: Int): List<Int> {
            val a = over(shapes[0]) { _, y -> if (abs(y + 0.5f - (under - line * d)) < 1.5f * d) Color.WHITE else Color.BLACK }
            return (0..40).filter { Color.green(a.getPixel(a.width / 2, (under - it * d).toInt())) > 60 }
        }
        val at = seen(20)
        assertTrue("$at", 20 in at && (2 in at || 3 in at) && at.none { it in 5..17 || it > 21 })
        assertEquals(listOf(29, 30, 31), seen(30).filter { it > 0 })
    }

    /** Else a small piece would show below what is above it. */
    @Test fun `the bend does not reach over the middle`() {
        for (p in shapes) for (pane in listOf(true, false)) {
            val middle = (ROOM + p.h / 2) * d
            val a = over(p, pane = pane) { _, y -> if (abs(y + 0.5f - middle) < 2f) Color.BLACK else if (y < middle) Color.RED else Color.BLUE }
            for (y in 0 until a.height) for (x in 0 until a.width step 3) {
                val c = a.getPixel(x, y)
                val off = if (y < middle) Color.blue(c) - Color.red(c) else Color.red(c) - Color.blue(c)
                assertTrue("${p.name} $x $y ${Integer.toHexString(c)}", off <= 8)
            }
        }
    }

    @Test fun `one thin line of light, less at the sides and over black`() {
        val p = shapes[0]
        val top = (ROOM * d).toInt()
        fun line(color: Int): Pair<List<Float>, Float> {
            val a = over(p) { _, _ -> color }
            val inside = Color.green(a.getPixel(a.width / 2, a.height / 2)) / 255f
            fun light(x: Int, y: Int) = (Color.green(a.getPixel(x, y)) / 255f - inside) / (1 - inside)
            return (0..12).map { light(a.width / 2, top + it) } to light(top, a.height / 2)
        }
        val (down, side) = line(Color.WHITE)
        // The pixels are half a dp here, and their middles a quarter from the edge
        for (i in 0..4) assertEquals("$i", DockValues.shine * DockValues.line((i + 0.5f) / d), down[i], 0.02f)
        assertEquals(DockValues.shine / 2, DockValues.shine * DockValues.line(DockValues.rim), 0.01f)
        for (i in 5..12) assertEquals(0f, down[i], 0.01f)
        assertEquals(DockValues.side, side / down[0], 0.03f)
        assertEquals(0.4f, line(Color.BLACK).first[0] / down[0], 0.03f)
        DockValues.set("shine=0")
        assertEquals(0f, line(Color.WHITE).first[1], 0.01f)
    }

    /** What is above it does not come down over the black under the stream, and there is no hard line across the pane where that begins. */
    @Test fun `nothing is fetched from the stream into the black beside it`() {
        val p = shapes[0]
        val end = (ROOM + p.h - 12) * d
        val a = over(p, film = RectF(-1e6f, -1e6f, 1e6f, end)) { _, y -> if (y < end) Color.WHITE else Color.BLACK }
        for (dp in 3..7) assertTrue("$dp", Color.green(a.getPixel(a.width / 2, ((ROOM + p.h - dp) * d).toInt())) < 12)
    }

    /** With the switch off it is the glass that Android 12 has. */
    @Test fun `without the new edge it is as it was`() {
        DockValues.set("off")
        val color = Color.rgb(180, 120, 60)
        for (clear in listOf(-0.4f, 0f, 1f)) {
            GlassLook.set(clear)
            val a = over(shapes[0]) { _, _ -> color }
            val to = DockLook.PLAIN.paint(1f).compositeOver(androidx.compose.ui.graphics.Color(color))
            assertEquals(to.green * 255, Color.green(a.getPixel(a.width / 2, a.height / 2)).toFloat(), 1.5f)
            assertTrue(Color.green(a.getPixel(a.width / 2, (ROOM * d).toInt())) > to.green * 255 + 50)
        }
        assertTrue(!DockValues.fine)
        DockValues.set("best")
        assertTrue(DockValues.fine)
    }

    /** More contrast has the wide rim whatever is behind it. */
    @Test fun `more contrast keeps its rim`() {
        GlassLook.set(-0.9f, 1f)
        val a = over(shapes[0]) { _, _ -> Color.WHITE }
        assertTrue(Color.green(a.getPixel(a.width / 2, (ROOM * d).toInt() + 1)) > 180)
    }

    private companion object { const val ROOM = 24 }
}
