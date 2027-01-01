package com.limelight.ui.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader as AndroidShader
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as Ground
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.limelight.ui.glass.liquid.InteractiveHighlight
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A pill and the drop that parts from it: as the shader draws them, and as the path does where there is none. The size is a 13 inch tablet's. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class DropGlassTest {
    private val density = Density(394f / 160f)
    private val unit = with(density) { 128 / (2 * DropMotion.R.toFloat()) }

    private fun motion(out: Boolean) = DropMotion(out).apply { wideTo = if (out) 140.0 else 126.0; settle() }

    private fun moment(motion: DropMotion, toLeft: Boolean = false): Moment {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val scene = DropScene(motion, Ink(Ground.White) { Offset.Zero }, InteractiveHighlight(scope), InteractiveHighlight(scope), {}, toLeft)
        scene.own = Ground.White
        return with(scene) { density.now(unit, w.toFloat()) }
    }

    private val w = 780
    private val h = 340

    /** How much of each pixel the glass covers, 0 to 255: it is white, on black. */
    private fun shaded(now: Moment, surfaceOnly: Boolean = false): IntArray {
        // The Skia of these tests knows neither colours nor a picture's `eval`
        val source = if (surfaceOnly) DropSurfaceShader else DropShader
        val real = RuntimeShader(source.replace("layout(color) ", "").replace("content.eval(", "sample(content, "))
        val shader = object : RuntimeShader by real {
            override fun setColorUniform(name: String, color: Ground) = real.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
        }
        if (surfaceOnly) shader.showSurface(now, 45f, density) else shader.show(now, 45f, density)
        // Only the glass itself: no line around it, nothing but its colour in it
        shader.setFloatUniform("line", 1f, 0f, 1f, 0f)
        shader.setFloatUniform("dark", 1f, 0f)
        shader.setFloatUniform("dye", 1f)
        val white = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val android = real.asComposeShader() as AndroidShader
        android.setInputShader("content", BitmapShader(white, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return covers(onGpu(w, h) { it.drawPaint(Paint().apply { this.shader = android }) })
    }

    /**
     * Runs an [AndroidShader] through [onGpu]. Because [onGpu] drops the output alpha channel via [Color.rgb],
     * pass `inputColor = Color.WHITE, ground = Color.BLACK` to observe mask alpha via RGB brightness, or
     * `inputColor = Color.GREEN, ground = Color.RED` to verify the shader itself outputs opaque alpha (no red bleed).
     */
    private fun renderAndroid(
        source: String,
        inputColor: Int = Color.WHITE,
        ground: Int = Color.BLACK,
        setup: AndroidShader.() -> Unit,
    ): IntArray {
        val android = AndroidShader(source.replace("content.eval(", "sample(content, "))
        android.setup()
        val input = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(inputColor) }
        android.setInputShader("content", BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return IntArray(w * h).also { out ->
            onGpu(w, h, ground) { it.drawPaint(Paint().apply { this.shader = android }) }.getPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun drawn(path: Path): IntArray = covers(onGpu(w, h) { it.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }) })

    private fun covers(b: Bitmap) = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h); for (i in it.indices) it[i] = Color.green(it[i]) }

    private fun most(a: IntArray, b: IntArray) = a.indices.maxOf { abs(a[it] - b[it]) } / 255f

    @Test fun `at rest the pill has the outline of all capsules`() {
        for (out in listOf(false, true)) {
            val motion = motion(out)
            val now = moment(motion)
            val high = 2 * now.big * unit
            val right = now.at.x + high / 2
            val real = Path().also { squircle(it, right - now.width * unit, now.at.y - high / 2, right, now.at.y + high / 2, -1f) }
            if (out) real.addCircle(now.at.x + now.shape.d.toFloat() * unit, now.at.y, DropMotion.R.toFloat() * unit, Path.Direction.CW)
            val shaded = shaded(now)
            val path = DropOutline().also { it.make(now) }.all.asAndroidPath()
            println("out $out: shader ${most(shaded, drawn(real))}, path ${most(drawn(path), drawn(real))}")
            assertTrue("shader ${most(shaded, drawn(real))}", most(shaded, drawn(real)) < 0.6f)
            assertTrue("path ${most(drawn(path), drawn(real))}", most(drawn(path), drawn(real)) < 0.6f)
        }
    }

    /** Each is worked out in its own way: a step where the neck leaves the end of the pill, which is not round, would be in one of them only. */
    @Test fun `on the way the shader and the path are the same`() {
        for (out in listOf(true, false)) {
            val motion = motion(!out)
            motion.turn(out)
            motion.wideTo = if (out) 140.0 else 126.0
            for (n in 1..60) {
                motion.step(1 / 120.0)
                if (n % 8 != 0 && n !in 47..49) continue
                val now = moment(motion)
                val shaded = shaded(now)
                val path = drawn(DropOutline().also { it.make(now) }.all.asAndroidPath())
                val off = most(shaded, path)
                assertTrue("out $out, frame $n: $off", off < 0.6f)
            }
        }
    }

    /** Each row of a picture the other way round. */
    private fun mirrored(a: IntArray) = IntArray(w * h) { a[it / w * w + w - 1 - it % w] }

    @Test fun `a drop on the left is the mirror image of one on the right`() {
        for (out in listOf(true, false)) {
            val motion = motion(!out)
            motion.turn(out)
            motion.wideTo = if (out) 140.0 else 126.0
            for (n in 1..60) {
                motion.step(1 / 120.0)
                if (n % 8 != 0 && n !in 47..49) continue
                val right = moment(motion)
                val left = moment(motion, toLeft = true)
                val shader = most(shaded(left), mirrored(shaded(right)))
                assertTrue("shader, out $out, frame $n: $shader", shader < 0.02f)
                // The path is turned round and not its picture: a slanted edge is not smoothed the same way in both directions
                val turned = DropOutline().also { it.make(right) }.all.asAndroidPath().apply { transform(Matrix().apply { setScale(-1f, 1f); postTranslate(w.toFloat(), 0f) }) }
                val path = most(drawn(DropOutline().also { it.make(left) }.all.asAndroidPath()), drawn(turned))
                assertTrue("path, out $out, frame $n: $path", path < 0.1f)
            }
        }
    }

    /** The colour comes from the icon, and that is at the pill's left end on whichever side the drop is. */
    @Test fun `the colour of a pill comes from its icon on both sides`() {
        val motion = motion(true)
        for (toLeft in listOf(false, true)) {
            val now = moment(motion, toLeft)
            val left = minOf(now.x(now.big), now.x(now.big - now.width))
            assertEquals(33f, (now.x(now.icon) - left) / unit, 0.01f)
        }
    }

    @Test fun `depth mask shader grades from 0 outside to half curve in edge band to 1 inside`() {
        val edgePx = 20f
        val expectedHalf = 0.5f.pow(DepthBlurValues.CURVE)
        for (out in listOf(false, true)) {
            val now = moment(motion(out))
            val pixels = renderAndroid(DropDepthMaskShader) {
                setDropSdfUniforms(now)
                setFloatUniform("depth", edgePx, DepthBlurValues.CURVE)
            }
            val pillCenterX = (now.at.x + (now.big - now.width / 2f) * unit).toInt()
            val topY = now.at.y - now.big * unit
            val outsideMask = Color.green(pixels[(topY - 4f).toInt() * w + pillCenterX])
            val halfMask = Color.green(pixels[(topY + edgePx / 2f).toInt() * w + pillCenterX]) / 255f
            val insideMask = Color.green(pixels[now.at.y.toInt() * w + pillCenterX])
            assertEquals("out=$out outside", 0, outsideMask)
            assertEquals("out=$out half", expectedHalf, halfMask, 0.06f)
            assertEquals("out=$out inside", 255, insideMask)
            if (out) {
                val dropX = (now.at.x + now.shape.d.toFloat() * unit).toInt()
                val dropTop = now.at.y - now.shape.r.toFloat() * unit
                assertEquals("drop outside", 0, Color.green(pixels[(dropTop - 4f).toInt() * w + dropX]))
                assertEquals("drop half", expectedHalf, Color.green(pixels[(dropTop + edgePx / 2f).toInt() * w + dropX]) / 255f, 0.06f)
                assertEquals("drop inside", 255, Color.green(pixels[now.at.y.toInt() * w + dropX]))
            }
        }
    }

    @Test fun `surface shader matches drop shader silhouette at rest and mid split`() {
        for (out in listOf(false, true)) {
            val now = moment(motion(out))
            val off = most(shaded(now, surfaceOnly = true), shaded(now, surfaceOnly = false))
            assertTrue("rest out=$out: $off", off < 0.02f)
        }
        val motion = motion(false)
        motion.turn(true)
        motion.wideTo = 140.0
        for (n in 1..48) motion.step(1 / 120.0)
        val mid = moment(motion)
        val off = most(shaded(mid, surfaceOnly = true), shaded(mid, surfaceOnly = false))
        assertTrue("mid split: $off", off < 0.02f)
    }

    @Test fun `refract shader keeps pixels opaque outside the pill`() {
        val now = moment(motion(true))
        val pixels = renderAndroid(DropRefractShader, inputColor = Color.GREEN, ground = Color.RED) {
            setDropSdfUniforms(now)
            setFloatUniform("lens", GlassKind.Plain.lensHeightDp, GlassKind.Plain.lensAmountDp)
        }
        // Opaque green input over red ground stays pure green only when output alpha is 255.
        assertEquals(Color.GREEN, pixels[0])
        assertEquals(Color.GREEN, pixels[4 * w + w / 2])
        assertEquals(Color.GREEN, pixels[(h - 5) * w + w - 5])
    }
}
