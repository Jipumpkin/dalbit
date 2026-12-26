package com.limelight.ui.glass.liquid

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.onGpu
import com.limelight.ui.glass.squircle
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The edge and the corners of glass are pieces that surfaces of one kind share. All of them have to be where the outline is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = android.app.Application::class)
class GlassEdgeTest {
    private val density = Density(394f / 160f)

    /** Capsules of one height and many widths, one after the other: each finds the pieces of those before it. */
    private val sizes = listOf(
        GlassShapes.Pill to Size(400f, 128f), GlassShapes.Pill to Size(233f, 128f), GlassShapes.Pill to Size(151f, 128f),
        GlassShapes.Pill to Size(128f, 128f), GlassShapes.Pill to Size(300f, 128f), GlassShapes.Pill to Size(301f, 69f), GlassShapes.Pill to Size(69f, 301f),
        RoundedRectangle(36.dp) to Size(500f, 420f), RoundedRectangle(36.dp) to Size(500f, 220f), RoundedRectangle(36.dp) to Size(700f, 220f),
    )

    private fun picture(size: Size, draw: (android.graphics.Canvas) -> Unit): IntArray {
        val w = size.width.toInt()
        val h = size.height.toInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(android.graphics.Canvas(bitmap))
        return IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h); for (i in it.indices) it[i] = Pixel.alpha(it[i]) }
    }

    private fun drawn(size: Size, draw: DrawScope.() -> Unit) = picture(size) {
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(it), size, draw)
    }

    private fun outline(shape: Shape, size: Size, deep: Float = 0f) = AndroidPath().also {
        val r = if (shape is RoundedRectangle) with(density) { shape.cornerRadius.toPx() } - deep else -1f
        squircle(it, deep, deep, size.width - deep, size.height - deep, r)
    }

    /** The renderer of these tests knows few steps of an edge that is almost level, and not the same ones for an outline and for its mirror image. */
    private fun check(what: String, a: IntArray, b: IntArray, most: Float) {
        val off = a.indices.maxOf { abs(a[it] - b[it]) } / 255f
        assertTrue("$what: $off", off < most)
    }

    @Test fun `what is left without the corners is the shape`() {
        for ((shape, size) in sizes) check(
            "$shape $size",
            drawn(size) { drawRect(Color.White); takeCorners(shape) },
            picture(size) { it.drawPath(outline(shape, size), AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)) },
            most = 0.3f,
        )
    }

    /** On the GPU: a shader draws the corners of capsules there. The renderer of these tests does not draw the four corners of a path alike, so the middle of them is compared. */
    private fun shown(size: Size, draw: (android.graphics.Canvas) -> Unit): IntArray {
        val w = size.width.toInt()
        val h = size.height.toInt()
        val b = onGpu(w, h, draw = draw)
        return IntArray(w * h) {
            val x = it % w
            val y = it / w
            (Pixel.green(b.getPixel(x, y)) + Pixel.green(b.getPixel(w - 1 - x, y)) + Pixel.green(b.getPixel(x, h - 1 - y)) + Pixel.green(b.getPixel(w - 1 - x, h - 1 - y))) / 4
        }
    }

    private fun lines(what: String) {
        val wide = 3f
        for ((shape, size) in sizes) check(
            "$what of $shape $size",
            shown(size) {
                CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(it), size) {
                    with(EdgeLine(shape)) { draw(0f, wide, Paint().apply { color = Color.White; blendMode = BlendMode.Plus }) }
                }
            },
            shown(size) {
                val ring = outline(shape, size).apply { op(outline(shape, size, wide), AndroidPath.Op.DIFFERENCE) }
                it.drawPath(ring, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = Pixel.WHITE })
            },
            most = 0.55f,
        )
    }

    @Test fun `the line is all around and in one piece`() = lines("line")

    @Test fun `without shaders too`() {
        GlassSupport.most = 1
        try { lines("path") } finally { GlassSupport.most = 2 }
    }
}
