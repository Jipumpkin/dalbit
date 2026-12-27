package com.limelight.ui.glass

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class GrainTest {
    private fun Bitmap.mean(from: Int) = (0 until 64).sumOf { Color.green(getPixel(from + it % 8, it / 8)) } / 64f

    /** What lies between two steps is seen as that much of both, and nothing is off by a whole one. */
    @Test fun `the shader has every shade in between`() {
        val paint = Paint().apply { shader = RuntimeShader(GrainShader + "half4 main(float2 at) { return half4(half3((30.0 + floor(at.x / 8.0) / 16.0) / 255.0 + grain(at)), 1.0); }") }
        val a = onGpu(128, 8) { it.drawRect(0f, 0f, 128f, 8f, paint) }
        for (i in 0 until 16) assertEquals("$i", 30 + i / 16f, a.mean(i * 8), 0.05f)
        for (x in 0 until 128) for (y in 0 until 8) assertTrue(Color.green(a.getPixel(x, y)) in 30..31)
    }

    /** The colour stays what it was on average, over steps that are there already too. */
    @Test fun `an even paint is as strong as before`() {
        val color = GlassColors.GlassPanel
        var mixed = 0
        for (under in 20..60 step 5) {
            val a = onGpu(16, 16, Color.rgb(under, under, under)) {
                CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(it), Size(16f, 16f)) { drawGrained(color) }
            }
            val to = color.green * 255 * color.alpha + under * (1 - color.alpha)
            assertEquals("$under", to, a.mean(4), 0.3f)
            for (x in 0 until 16) for (y in 0 until 16) assertTrue(abs(Color.green(a.getPixel(x, y)) - to) <= 1.1f)
            if ((0 until 64).map { a.getPixel(it % 8, it / 8) }.distinct().size > 1) mixed++
        }
        assertTrue("$mixed", mixed >= 6)
    }
}
