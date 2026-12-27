package com.limelight.ui.glass.liquid

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.unit.Density
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The knob of a slider that is held. What is behind it is a picture larger than the knob, as the library makes it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class KnobLensTest {
    private companion object {
        const val DP = 6f
        const val W = 240
        const val H = 144
    }

    private val room = KnobRim.room(Density(DP), 1f)

    private fun lens(behind: (Canvas) -> Unit): Bitmap {
        val curve = SquircleCurve(W.toFloat(), H.toFloat(), H / 2f)
        // The Skia of these tests does not know a picture's `eval`
        val shader = RuntimeShader(KnobShader.replace("content.eval(", "sample(content, "))
        shader.setFloatUniform("size", W.toFloat(), H.toFloat())
        shader.setFloatUniform("room", room.toFloat())
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        shader.setFloatUniform("lens", 10 * DP, 14 * DP)
        shader.setFloatUniform("rim", KnobRim.Slider.value * DP, KnobRim.Out.value * DP)
        val picture = Bitmap.createBitmap(W + 2 * room, H + 2 * room, Bitmap.Config.ARGB_8888)
        Canvas(picture).let {
            it.translate(room.toFloat(), room.toFloat())
            behind(it)
        }
        // What is outside the picture is nothing at all in the app
        shader.setInputShader("content", BitmapShader(picture, Shader.TileMode.DECAL, Shader.TileMode.DECAL).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
        return onGpu(W, H, Color.RED) {
            it.translate(-room.toFloat(), -room.toFloat())
            it.drawPaint(Paint().apply { this.shader = shader })
        }
    }

    @Test fun `only the edge shows what is around the knob`() {
        // White around the knob, and black behind it
        val seen = lens {
            it.drawColor(Color.WHITE)
            it.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply { color = Color.BLACK })
        }
        fun light(x: Int, y: Int) = Color.green(seen.getPixel(x, y))
        for ((x, y) in listOf(W / 2 to 0, W / 2 to H - 1, 0 to H / 2, W - 1 to H / 2)) assertTrue("$x, $y: ${light(x, y)}", light(x, y) > 200)
        val deep = (KnobRim.Slider.value * DP).toInt()
        for (x in deep until W - deep) assertEquals("$x", 0, light(x, H / 2))
        for (y in deep until H - deep) assertEquals("$y", 0, light(W / 2, y))
    }

    /** At both ends of the knob the groove of a slider came to a point in the prototype: 2.4 dp wide, 6 dp out. */
    @Test fun `the groove of a slider narrows evenly`() {
        // The knob is drawn half as large again
        val half = 3f / 1.5f * DP
        val seen = lens { it.drawRect(-99f, H / 2 - half, W + 99f, H / 2 + half, Paint().apply { color = Color.WHITE }) }
        val high = (0 until W).map { x -> (0 until H).sumOf { Color.green(seen.getPixel(x, it)) } / 255f / 2 }
        println(high.take(90).filterIndexed { i, _ -> i % 5 == 0 }.map { it / half })
        // Nor may it look like the head of an arrow
        assertTrue("widest: ${high.subList(0, (12 * DP).toInt()).max() / half}", high.subList(0, (12 * DP).toInt()).max() < 1.4f * half)
        val from = (1 * DP).toInt()
        val to = (8 * DP).toInt()
        assertTrue("narrowest: ${high.subList(3, to).min() / half}", high.subList(3, to).min() > 0.8f * half)
        for (x in from until to) assertTrue("$x: ${high[x]} ${high[x + 1]}", abs(high[x + 1] - high[x]) < 1f)
    }

    @Test fun `it is even on both sides`() {
        val seen = lens { it.drawRect(-99f, H / 2 - 12f, W + 99f, H / 2 + 12f, Paint().apply { color = Color.WHITE }) }
        for (y in 0 until H step 5) for (x in 0 until W / 2 step 5) {
            assertEquals("$x, $y", Color.green(seen.getPixel(x, y)).toFloat(), Color.green(seen.getPixel(W - 1 - x, H - 1 - y)).toFloat(), 3f)
        }
    }
}
