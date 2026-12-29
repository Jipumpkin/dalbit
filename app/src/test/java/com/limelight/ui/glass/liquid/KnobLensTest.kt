package com.limelight.ui.glass.liquid

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The held knob of a switch or slider: clean inward bevel lens matching iOS 26 Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class KnobLensTest {
    private companion object {
        const val DP = 6f
        const val W = 222
        const val H = 144
    }

    private fun lens(held: Float = 1f, deepDp: Float = 4.2f, amountDp: Float = 7.1f, behind: (Canvas) -> Unit): Bitmap {
        val curve = SquircleCurve(W.toFloat(), H.toFloat(), H / 2f)
        // The Skia of these tests does not know a picture's `eval`
        val shader = RuntimeShader(KnobShader.replace("content.eval(", "sample(content, "))
        shader.setFloatUniform("size", W.toFloat(), H.toFloat())
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        shader.setFloatUniform("lens", deepDp * DP * held, amountDp * DP * held)
        shader.setFloatUniform("shade", 1.8f * DP, held)
        val picture = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Canvas(picture).let(behind)
        shader.setInputShader("content", BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
        return onGpu(W, H, Color.RED) {
            it.drawPaint(Paint().apply { this.shader = shader })
        }
    }

    @Test fun `center of knob keeps track height and edges flare smoothly`() {
        val half = 3f / 1.56f * DP
        val seen = lens {
            it.drawColor(Color.BLACK)
            it.drawRect(0f, H / 2f - half, W.toFloat(), H / 2f + half, Paint().apply { color = Color.WHITE })
        }
        fun heightAt(x: Int) = (0 until H).sumOf { Color.green(seen.getPixel(x, it)) } / 255f
        val centerHeight = heightAt(W / 2)
        assertEquals("center track stays 1:1", half * 2f, centerHeight, 1.5f)
        val edgeMax = (2 until (4.2f * DP).toInt()).maxOf { heightAt(it) }
        assertTrue("edge flares track vertically: $edgeMax vs $centerHeight", edgeMax > centerHeight * 1.25f)
        // Zero red-only bleed from background clear colour
        for (y in 0 until H step 4) for (x in 0 until W step 4) {
            val px = seen.getPixel(x, y)
            assertTrue("$x, $y leaked red: $px", Color.red(px) - Color.green(px) < 10)
        }
    }

    @Test fun `held zero leaves content untouched`() {
        val seen = lens(held = 0f) {
            it.drawColor(Color.BLACK)
            it.drawRect(0f, H / 2f - 10f, W.toFloat(), H / 2f + 10f, Paint().apply { color = Color.WHITE })
        }
        assertEquals(255, Color.green(seen.getPixel(W / 2, H / 2)))
        assertEquals(0, Color.green(seen.getPixel(W / 2, 10)))
    }

    @Test fun `it is even on both sides`() {
        val seen = lens {
            it.drawColor(Color.BLACK)
            it.drawRect(0f, H / 2f - 12f, W.toFloat(), H / 2f + 12f, Paint().apply { color = Color.WHITE })
        }
        for (y in 0 until H step 5) for (x in 0 until W / 2 step 5) {
            assertEquals("$x, $y", Color.green(seen.getPixel(x, y)).toFloat(), Color.green(seen.getPixel(W - 1 - x, H - 1 - y)).toFloat(), 3f)
        }
    }
}
