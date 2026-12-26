package com.limelight.ui.glass.liquid

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import com.limelight.ui.glass.squircle
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the shader leaves of a lens is a capsule, as wide as it may be on its way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class PillLensTest {
    @Test fun `the lens is cut along the outline`() {
        for ((w, h) in listOf(309 to 108, 264 to 108, 180 to 108, 98 to 59)) {
            val curve = SquircleCurve(w.toFloat(), h.toFloat(), h / 2f)
            val shader = RuntimeShader(PillShader)
            shader.setFloatUniform("size", w.toFloat(), h.toFloat())
            shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
            shader.setFloatUniform("part", 0f, 0f, 1f, 0f)
            // What it cuts away is black
            val cut = onGpu(w, h, Color.WHITE) { it.drawPaint(Paint().apply { this.shader = shader }) }
            val path = Path().also { squircle(it, 0f, 0f, w.toFloat(), h.toFloat(), -1f) }
            val drawn = onGpu(w, h) { it.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }) }
            var most = 0
            // The renderer of these tests does not draw the four corners of a path alike: it is held against the middle of them
            fun four(b: Bitmap, x: Int, y: Int) = listOf(x to y, w - 1 - x to y, x to h - 1 - y, w - 1 - x to h - 1 - y).sumOf { Color.green(b.getPixel(it.first, it.second)) } / 4
            for (y in 0 until h) for (x in 0 until w) most = maxOf(most, abs(four(cut, x, y) - four(drawn, x, y)))
            println("$w x $h: ${most / 255f}")
            assertTrue("$w x $h: ${most / 255f}", most / 255f < 0.5f)
        }
    }
}
