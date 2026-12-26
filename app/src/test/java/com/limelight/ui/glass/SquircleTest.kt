package com.limelight.ui.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.media.ImageReader
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What [draw] draws on [ground]. Only a canvas of the GPU's kind takes shaders. */
internal fun onGpu(w: Int, h: Int, ground: Int = Color.BLACK, draw: (Canvas) -> Unit): Bitmap {
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val node = RenderNode("test").apply { setPosition(0, 0, w, h) }
    val canvas = node.beginRecording()
    canvas.drawColor(ground)
    draw(canvas)
    node.endRecording()
    ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1).use { reader ->
        val renderer = HardwareRenderer()
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(node)
        renderer.createRenderRequest().syncAndDraw()
        reader.acquireLatestImage().use { image ->
            val plane = image.planes[0]
            // Here the renderer has blue first, whatever the format says
            fun part(x: Int, y: Int, i: Int) = plane.buffer.get(y * plane.rowStride + x * plane.pixelStride + i).toInt() and 0xFF
            for (y in 0 until h) for (x in 0 until w) bitmap.setPixel(x, y, Color.rgb(part(x, y, 2), part(x, y, 1), part(x, y, 0)))
        }
        renderer.destroy()
    }
    return bitmap
}

/** The curve that shaders cut glass along is the one paths are drawn with. Sizes are those of a 13 inch tablet (394 dpi). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class SquircleTest {
    private companion object {
        const val DP = 394f / 160f
        const val ROOM = 4
        const val RANGE = 4f
    }

    /** The outline as (x, y) pairs, clockwise. */
    private fun outline(w: Float, h: Float, r: Float): FloatArray {
        val path = Path().also { squircle(it, 0f, 0f, w, h, r) }
        val points = path.approximate(0.002f)
        return FloatArray(points.size / 3 * 2) { points[it / 2 * 3 + 1 + it % 2] }
    }

    /** How far outside the outline a place near it is. It bends one way only, so the side it is most outside of tells. */
    private fun outside(points: FloatArray, x: Float, y: Float): Float {
        var most = Float.NEGATIVE_INFINITY
        for (i in 0 until points.size / 2) {
            val j = (i + 1) % (points.size / 2)
            val dx = points[j * 2] - points[i * 2]
            val dy = points[j * 2 + 1] - points[i * 2 + 1]
            val l = hypot(dx, dy)
            if (l > 1e-3f) most = maxOf(most, ((x - points[i * 2]) * dy - (y - points[i * 2 + 1]) * dx) / l)
        }
        return most
    }

    /** The most the shader is off, of all pixels that the edge goes through, in pixels. It is the real shader that is drawn. */
    private fun off(w: Float, h: Float, radius: Float, power: Float? = null): Float {
        val points = outline(w, h, radius)
        val curve = SquircleCurve(w, h, if (radius < 0f) minOf(w, h) / 2f else radius)
        val shader = RuntimeShader(SquircleShader + """
            uniform float2 size;
            uniform float3 curve;
            half4 main(float2 at) {
                float d = outsideSquircle(abs(at - $ROOM.0 - size * 0.5) - size * 0.5, curve);
                return half4(half3(half(clamp(0.5 + d / (2.0 * $RANGE), 0.0, 1.0))), 1.0);
            }
        """)
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, power ?: curve.power)
        val bitmap = onGpu(ceil(w).toInt() + 2 * ROOM, ceil(h).toInt() + 2 * ROOM) { it.drawPaint(Paint().apply { this.shader = shader }) }
        var most = 0f
        var seen = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val real = outside(points, x + 0.5f - ROOM, y + 0.5f - ROOM)
            if (abs(real) > 0.75f) continue
            seen++
            most = maxOf(most, abs((Color.red(bitmap.getPixel(x, y)) / 255f - 0.5f) * 2f * RANGE - real))
        }
        assertTrue("the edge was not drawn", seen > (w + h))
        return most
    }

    @Test fun `the shader cuts along the outline`() {
        val sizes = mapOf(
            "pane" to floatArrayOf(560f, 132f, 32f),
            "pane on a phone" to floatArrayOf(420f, 96f, 32f),
            "capsule" to floatArrayOf(190f, 48f, -1f),
            "upright capsule" to floatArrayOf(48f, 190f, -1f),
            "short capsule" to floatArrayOf(60f, 48f, -1f),
            "circle" to floatArrayOf(48f, 48f, -1f),
        )
        for ((name, s) in sizes) {
            val off = off(s[0] * DP, s[1] * DP, if (s[2] < 0f) -1f else s[2] * DP)
            println("$name: $off px")
            assertTrue("$name: $off px", off < 0.5f)
        }
    }

    @Test fun `the comparison sees another curve`() {
        assertTrue(off(560f * DP, 132f * DP, 32f * DP, power = 2f) > 0.5f)
    }

    @Test fun `corners start further out than round ones`() {
        val r = 32f * DP
        val top = outline(560f * DP, 132f * DP, r).toList().chunked(2).filter { it[1] < 1e-5f }
        assertEquals(1.667f * r, top.minOf { it[0] }, 1.5f)
        // The ends of a capsule reach as far along its long sides, and there is no straight piece at all in the short ones
        val pill = outline(190f * DP, 48f * DP, -1f).toList().chunked(2)
        assertEquals(1.667f * 24f * DP, pill.filter { it[1] < 1e-5f }.minOf { it[0] }, 1.5f)
        assertEquals(24f * DP, pill.filter { it[0] < 1e-5f }.minOf { it[1] }, 1f)
    }

    @Test fun `a shape on its way from round corners starts round`() {
        val round = SquircleCurve(500f, 300f, 60f, 0f)
        assertEquals(60f, round.reachX, 0.001f)
        assertEquals(60f, round.reachY, 0.001f)
        assertEquals(2f, round.power, 0.001f)
    }

    /** What changes on every frame is drawn as pieces of a line. They have to meet, and to be where the outline is. */
    @Test fun `the pieces are the outline`() {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80FFFFFF.toInt() }
        for (s in listOf(floatArrayOf(200f, 132f, 32f), floatArrayOf(200f, 96f, 32f), floatArrayOf(150f, 48f, 24f), floatArrayOf(48f, 48f, 24f))) {
            val w = s[0] * DP
            val h = s[1] * DP
            val r = s[2] * DP
            val pieces = onGpu(w.toInt() + 12, h.toInt() + 12) { SquirclePieces().shape(4.3f, 5.6f, 4.3f + w, 5.6f + h, r).draw(it, fill) }
            val points = outline(w, h, r)
            var most = 0f
            for (y in 0 until pieces.height) for (x in 0 until pieces.width) {
                val cover = (0.5f - outside(points, x + 0.5f - 4.3f, y + 0.5f - 5.6f)).coerceIn(0f, 1f)
                most = maxOf(most, abs(Color.red(pieces.getPixel(x, y)) / 128f - cover))
            }
            println("pieces of ${s.toList()}: $most px")
            assertTrue("${s.toList()}: $most", most < 0.5f)
        }
    }

    @Test fun `the curve says the same as its shader`() {
        val curve = SquircleCurve(200f, 100f, 40f)
        val path = Path().also { curve.outline(it, 0f, 0f, 200f, 100f) }
        val points = path.approximate(0.002f)
        for (i in 0 until points.size / 3) assertEquals(0f, curve.outside(abs(points[i * 3 + 1] - 100f) - 100f, abs(points[i * 3 + 2] - 50f) - 50f), 0.1f)
    }
}
