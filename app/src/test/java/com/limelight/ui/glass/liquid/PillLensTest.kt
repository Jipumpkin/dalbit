package com.limelight.ui.glass.liquid

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.onGpu
import com.limelight.ui.glass.squircle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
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

    /** Android's own blur of a capsule runs down in a strip at one end (tablet and emulator, 2026-12-27). */
    @Test fun `the shadow is the blur of a capsule on all sides`() {
        // A mark of a CapsuleBar and the knob of a switch: size, and how wide the blur is
        for ((w, h, wide) in listOf(Triple(264, 108, 34.6f), Triple(180, 108, 34.6f), Triple(98, 59, 6.2f))) {
            val room = ceil(3.4f * wide).toInt()
            val down = 0.29f * wide
            val curve = SquircleCurve(w.toFloat(), h.toFloat(), h / 2f)
            val shader = RuntimeShader(PillShader)
            shader.setFloatUniform("size", w.toFloat(), h.toFloat())
            shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
            shader.setFloatUniform("part", PillLight.SHADOW, down, wide, 1f)
            val drawn = onGpu(w + 2 * room, h + 2 * room, Color.WHITE) {
                it.translate(room.toFloat(), room.toFloat())
                it.drawPaint(Paint().apply { this.shader = shader })
            }
            val r = h / 2f
            /** Summed up pixel by pixel. */
            fun blur(x: Float, y: Float): Float {
                var sum = 0.0
                for (j in 0 until h) for (i in 0 until w) {
                    val a = i + 0.5f
                    val b = j + 0.5f
                    val along = maxOf(r - a, a - (w - r), 0f)
                    if (along * along + (b - r) * (b - r) > r * r) continue
                    sum += exp(-((a - x) * (a - x) + (b - y) * (b - y)) / (2.0 * wide * wide))
                }
                return (sum / (2 * PI * wide * wide)).toFloat()
            }
            var most = 0f
            for (y in 0 until h + 2 * room step 7) for (x in 0 until w + 2 * room step 7) {
                val atX = x + 0.5f - room
                val atY = y + 0.5f - room
                val outside = curve.outside(abs(atX - w / 2f) - w / 2f, abs(atY - h / 2f) - h / 2f)
                if (outside < 0f) continue
                most = maxOf(most, abs(1f - Color.green(drawn.getPixel(x, y)) / 255f - blur(atX, atY - down)))
            }
            println("$w x $h: $most")
            // The shadow is a tenth black at most: this is half a step of a colour
            assertTrue("$w x $h: $most", most < 0.02f)
        }
    }
}
