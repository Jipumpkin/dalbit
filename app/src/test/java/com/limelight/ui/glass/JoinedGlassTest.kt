package com.limelight.ui.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader as AndroidShader
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color as Ground
import androidx.compose.ui.unit.Density
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.PressMove
import com.limelight.ui.glass.liquid.pressMove
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The buttons of the top bar as one glass. A dp is two pixels here. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class JoinedGlassTest {
    private val density = Density(2f)
    private val w = 760
    private val h = 264
    private val chip = Rect(Offset(0f, 0f), Size(300f, 104f))
    private val gear = Rect(Offset(324f, 0f), Size(104f, 104f))
    private val more = Rect(Offset(452f, 0f), Size(104f, 104f))
    private val still = PressMove(0f, 0f, 1f, 1f)
    /** Around the buttons. */
    private val room = 80f

    /** The red of each pixel: how much glass there is, which is white, on black. */
    private fun shaded(near: Float, vararg all: JoinedLook): IntArray {
        // The Skia of these tests knows neither colours nor a picture's `eval`
        val real = RuntimeShader(JoinShader.replace("layout(color) ", "").replace("content.eval(", "sample(content, "))
        val shader = object : RuntimeShader by real {
            override fun setColorUniform(name: String, color: Ground) = real.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
        }
        shader.show(all.toList(), near, 45f, density)
        shader.setFloatUniform("line", 1f, 0f, 1f, 0f)
        shader.setFloatUniform("dark", 1f, 0f)
        shader.setFloatUniform("fill", 1f, 1f, 1f, 1f)
        val white = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val android = real.asComposeShader() as AndroidShader
        android.setInputShader("content", BitmapShader(white, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return covers(onGpu(w, h) { it.drawPaint(Paint().apply { this.shader = android }) })
    }

    private fun covers(b: Bitmap) = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h); for (i in it.indices) it[i] = Color.green(it[i]) }

    private fun capsules(vararg all: Rect) = covers(onGpu(w, h) { canvas ->
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        for (one in all) canvas.drawPath(Path().also { squircle(it, one.left + room, one.top + room, one.right + room, one.bottom + room, -1f) }, white)
    })

    @Test fun `nothing changes when one glass takes the place of three`() {
        val a = shaded(0f, JoinedLook(chip, still), JoinedLook(gear, still), JoinedLook(more, still))
        val b = capsules(chip, gear, more)
        val off = a.indices.maxOf { abs(a[it] - b[it]) } / 255f
        val where = a.indices.filter { abs(a[it] - b[it]) > 153 }
        assertTrue("$off at ${where.size}: ${where.take(12).map { "${it % w},${it / w}: ${a[it]} ${b[it]}" }}", off < 0.6f)
    }

    /** How thick the glass is halfway between the two on the right, in dp, while the last one is pressed by [progress]. */
    private fun neck(progress: Float): Float {
        val move = density.pressMove(PressFeel.Button, progress, Offset.Zero, more.size)
        val a = shaded((progress * 3).coerceAtMost(1f), JoinedLook(gear, still), JoinedLook(more, move))
        val x = ((gear.right + more.center.x - more.width * move.scaleX / 2) / 2 + room).toInt()
        return (0 until h).sumOf { a[it * w + x] } / 255f / 2f
    }

    @Test fun `a pressed button joins the next one only when it is near`() {
        assertEquals(0f, neck(0f), 0f)
        assertEquals(0f, neck(0.3f), 0f)
        println("neck ${neck(0.6f)}, ${neck(1f)}")
        assertTrue(neck(1f) > 12f)
        // Never as thick as the button itself
        assertTrue(neck(1f) < 30f)
    }

    @Test fun `what is between them stays dark`() {
        val move = density.pressMove(PressFeel.Button, 1f, Offset.Zero, more.size)
        val lit = JoinedLook(more, move, Offset(52f, 52f), 1f)
        val dark = JoinedLook(more, move)
        fun seen(one: JoinedLook): IntArray {
            val real = RuntimeShader(JoinShader.replace("layout(color) ", "").replace("content.eval(", "sample(content, "))
            real.let { it2 ->
                object : RuntimeShader by it2 {
                    override fun setColorUniform(name: String, color: Ground) = it2.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
                }.show(listOf(JoinedLook(gear, still), one), 1f, 45f, density)
            }
            val black = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            val android = real.asComposeShader() as AndroidShader
            android.setInputShader("content", BitmapShader(black, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            return covers(onGpu(w, h) { it.drawPaint(Paint().apply { this.shader = android }) })
        }
        val a = seen(lit)
        val b = seen(dark)
        val y = (more.center.y + room).toInt()
        val between = ((gear.right + more.center.x - more.width * move.scaleX / 2) / 2 + room).toInt()
        assertEquals(b[y * w + between], a[y * w + between])
        assertEquals(b[y * w + (gear.center.x + room).toInt()], a[y * w + (gear.center.x + room).toInt()])
        assertTrue(a[y * w + (more.center.x + room).toInt()] > b[y * w + (more.center.x + room).toInt()] + 50)
    }
}
