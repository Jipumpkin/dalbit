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
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.PressMove
import com.limelight.ui.glass.liquid.pressMove
import kotlin.math.abs
import kotlin.math.pow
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
    private fun shaded(near: Float, vararg all: JoinedLook, surfaceOnly: Boolean = false): IntArray {
        // The Skia of these tests knows neither colours nor a picture's `eval`
        val source = if (surfaceOnly) JoinSurfaceShader else JoinShader
        val real = RuntimeShader(source.replace("layout(color) ", "").replace("content.eval(", "sample(content, "))
        val shader = object : RuntimeShader by real {
            override fun setColorUniform(name: String, color: Ground) = real.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
        }
        if (surfaceOnly) shader.showSurface(all.toList(), near, 45f, density) else shader.show(all.toList(), near, 45f, density)
        shader.setFloatUniform("line", 1f, 0f, 1f, 0f)
        shader.setFloatUniform("dark", 1f, 0f)
        shader.setFloatUniform("paint", FloatArray(16) { 1f })
        shader.setFloatUniform("isTint", 0f, 0f, 0f, 0f)
        val white = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val android = real.asComposeShader() as AndroidShader
        android.setInputShader("content", BitmapShader(white, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return covers(onGpu(w, h) { it.drawPaint(Paint().apply { this.shader = android }) })
    }

    /** Full ARGB pixels rendered with no rim or dark ring, over a flat [bg] backdrop. */
    private fun shadedPixels(near: Float, bg: Int, vararg all: JoinedLook, surfaceOnly: Boolean = false): IntArray {
        val source = if (surfaceOnly) JoinSurfaceShader else JoinShader
        val real = RuntimeShader(source.replace("layout(color) ", "").replace("content.eval(", "sample(content, "))
        val shader = object : RuntimeShader by real {
            override fun setColorUniform(name: String, color: Ground) = real.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
        }
        if (surfaceOnly) shader.showSurface(all.toList(), near, 45f, density) else shader.show(all.toList(), near, 45f, density)
        shader.setFloatUniform("line", 1f, 0f, 1f, 0f)
        shader.setFloatUniform("dark", 1f, 0f)
        val backdrop = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(bg) }
        val android = real.asComposeShader() as AndroidShader
        android.setInputShader("content", BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        val out = IntArray(w * h)
        onGpu(w, h) { it.drawPaint(Paint().apply { this.shader = android }) }.getPixels(out, 0, w, 0, 0, w, h)
        return out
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

    @Test fun `tinted and plain buttons join with smooth intermediate color`() {
        val left = Rect(Offset(0f, 0f), Size(200f, 104f))
        val right = Rect(Offset(216f, 0f), Size(104f, 104f)) // 8dp gap at density 2f
        val move = density.pressMove(PressFeel.beside(8.dp), 1f, Offset.Zero, left.size)
        val pixels = shadedPixels(
            near = 1f,
            bg = Color.rgb(64, 64, 64),
            JoinedLook(left, move, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha),
            JoinedLook(right, still),
        )
        val y = (left.center.y + room).toInt()
        val tintedPx = pixels[y * w + (left.center.x + room).toInt()]
        val neckX = ((left.center.x + move.x + left.width * move.scaleX / 2f + right.left) / 2f + room).toInt()
        val neckPx = pixels[y * w + neckX]
        val plainPx = pixels[y * w + (right.center.x + room).toInt()]

        // Tinted side is strongly blue (Accent), plain side stays nearly neutral
        assertTrue("tinted=$tintedPx", Color.blue(tintedPx) > Color.red(tintedPx) + 80)
        assertTrue("plain=$plainPx", abs(Color.blue(plainPx) - Color.red(plainPx)) < 15)
        // Neck is covered and smoothly between tinted and plain in blue-minus-red dominance
        val tintedBias = Color.blue(tintedPx) - Color.red(tintedPx)
        val neckBias = Color.blue(neckPx) - Color.red(neckPx)
        val plainBias = Color.blue(plainPx) - Color.red(plainPx)
        assertTrue("neck alpha=${Color.alpha(neckPx)}", Color.alpha(neckPx) > 200)
        assertTrue("bias tinted=$tintedBias neck=$neckBias plain=$plainBias", neckBias > plainBias + 15 && neckBias < tintedBias - 15)
    }

    @Test fun `two differently tinted buttons blend smoothly across the neck`() {
        val left = Rect(Offset(0f, 0f), Size(104f, 104f))
        val right = Rect(Offset(120f, 0f), Size(200f, 104f)) // 8dp gap at density 2f
        val move = density.pressMove(PressFeel.beside(8.dp), 1f, Offset.Zero, right.size)
        val pixels = shadedPixels(
            near = 1f,
            bg = Color.rgb(64, 64, 64),
            JoinedLook(left, still, tint = ButtonTone.Warn.glassTint, tintAlpha = ButtonTone.Warn.tintAlpha),
            JoinedLook(right, move, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha),
        )
        val y = (left.center.y + room).toInt()
        val warnPx = pixels[y * w + (left.center.x + room).toInt()]
        val neckX = ((left.right + right.center.x + move.x - right.width * move.scaleX / 2f) / 2f + room).toInt()
        val neckPx = pixels[y * w + neckX]
        val accentPx = pixels[y * w + (right.center.x + room).toInt()]

        // Warn is amber (red > blue), Accent is blue (blue > red), neck lies between them
        val warnLead = Color.red(warnPx) - Color.blue(warnPx)
        val neckLead = Color.red(neckPx) - Color.blue(neckPx)
        val accentLead = Color.red(accentPx) - Color.blue(accentPx)
        assertTrue("warn=$warnPx lead=$warnLead", warnLead > 80)
        assertTrue("accent=$accentPx lead=$accentLead", accentLead < -80)
        assertTrue("neck alpha=${Color.alpha(neckPx)}", Color.alpha(neckPx) > 200)
        assertTrue("lead warn=$warnLead neck=$neckLead accent=$accentLead", neckLead < warnLead - 20 && neckLead > accentLead + 20)
    }

    @Test fun `vertically stacked buttons join across an 8dp gap when pressed`() {
        val top = Rect(Offset(0f, 0f), Size(104f, 104f))
        val bottom = Rect(Offset(0f, 120f), Size(104f, 104f)) // 8dp vertical gap at density 2f
        val rest = shaded(0f, JoinedLook(top, still), JoinedLook(bottom, still))
        val move = density.pressMove(PressFeel.beside(8.dp), 1f, Offset.Zero, bottom.size)
        val pressed = shaded(1f, JoinedLook(top, still), JoinedLook(bottom, move))
        val restY = ((top.bottom + bottom.top) / 2f + room).toInt()
        val pressedY = ((top.bottom + bottom.center.y + move.y - bottom.height * move.scaleY / 2f) / 2f + room).toInt()
        val restThickness = (0 until w).sumOf { rest[restY * w + it] } / 255f / 2f
        val pressedThickness = (0 until w).sumOf { pressed[pressedY * w + it] } / 255f / 2f
        assertEquals(0f, restThickness, 0f)
        assertTrue("pressed vertical neck=$pressedThickness", pressedThickness > 12f && pressedThickness < 30f)
    }

    @Test fun `depth mask shader grades from 0 outside to intermediate edge band to 1 inside`() {
        val edgePx = 20f
        val expectedHalf = 0.5f.pow(DepthBlurValues.CURVE)
        // Separate shapes (near = 0)
        val separate = renderAndroid(JoinDepthMaskShader) {
            setJoinSdfUniforms(listOf(JoinedLook(chip, still), JoinedLook(gear, still)), 0f, density)
            setFloatUniform("depth", edgePx, DepthBlurValues.CURVE)
        }
        val chipCenterX = (chip.center.x + room).toInt()
        val topY = chip.top + room
        val gapX = ((chip.right + gear.left) / 2f + room).toInt()
        assertEquals(0, Color.green(separate[(topY - 6f).toInt() * w + chipCenterX]))
        assertEquals(0, Color.green(separate[(chip.center.y + room).toInt() * w + gapX]))
        assertEquals(expectedHalf, Color.green(separate[(topY + edgePx / 2f).toInt() * w + chipCenterX]) / 255f, 0.06f)
        assertEquals(255, Color.green(separate[(chip.center.y + room).toInt() * w + chipCenterX]))

        // Merged neck (near = 1)
        val move = density.pressMove(PressFeel.Button, 1f, Offset.Zero, more.size)
        val merged = renderAndroid(JoinDepthMaskShader) {
            setJoinSdfUniforms(listOf(JoinedLook(gear, still), JoinedLook(more, move)), 1f, density)
            setFloatUniform("depth", edgePx, DepthBlurValues.CURVE)
        }
        val neckX = ((gear.right + more.center.x - more.width * move.scaleX / 2f) / 2f + room).toInt()
        val neckY = (gear.center.y + room).toInt()
        assertEquals(0, Color.green(merged[(gear.top + room - 6f).toInt() * w + (gear.center.x + room).toInt()]))
        assertEquals(255, Color.green(merged[neckY * w + (gear.center.x + room).toInt()]))
        assertTrue("merged neck mask=${Color.green(merged[neckY * w + neckX])}", Color.green(merged[neckY * w + neckX]) > 0)
        // Walk upward from the merged neck center to verify an intermediate mask value exists in its edge band
        val neckCol = (0..neckY).map { Color.green(merged[it * w + neckX]) }
        assertTrue("expected intermediate mask value in merged neck edge band: $neckCol", neckCol.any { it in 1..254 })
    }

    @Test fun `surface shader matches join shader silhouette and plain tinted neck blending`() {
        val coverJoin = shaded(0f, JoinedLook(chip, still), JoinedLook(gear, still), JoinedLook(more, still), surfaceOnly = false)
        val coverSurface = shaded(0f, JoinedLook(chip, still), JoinedLook(gear, still), JoinedLook(more, still), surfaceOnly = true)
        val maxCoverDiff = coverJoin.indices.maxOf { abs(coverJoin[it] - coverSurface[it]) } / 255f
        assertTrue("cover diff=$maxCoverDiff", maxCoverDiff < 0.02f)

        val left = Rect(Offset(0f, 0f), Size(200f, 104f))
        val right = Rect(Offset(216f, 0f), Size(104f, 104f))
        val move = density.pressMove(PressFeel.beside(8.dp), 1f, Offset.Zero, left.size)
        val bg = Color.rgb(64, 64, 64)
        val pxJoin = shadedPixels(
            near = 1f,
            bg = bg,
            JoinedLook(left, move, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha),
            JoinedLook(right, still),
            surfaceOnly = false,
        )
        val pxSurface = shadedPixels(
            near = 1f,
            bg = bg,
            JoinedLook(left, move, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha),
            JoinedLook(right, still),
            surfaceOnly = true,
        )
        val maxPxDiff = pxJoin.indices.maxOf { i ->
            maxOf(
                abs(Color.alpha(pxJoin[i]) - Color.alpha(pxSurface[i])),
                abs(Color.red(pxJoin[i]) - Color.red(pxSurface[i])),
                abs(Color.green(pxJoin[i]) - Color.green(pxSurface[i])),
                abs(Color.blue(pxJoin[i]) - Color.blue(pxSurface[i])),
            )
        }
        assertTrue("max pixel diff=$maxPxDiff", maxPxDiff <= 1)
    }

    @Test fun `refract shader keeps pixels opaque outside the shapes`() {
        val pixels = renderAndroid(JoinRefractShader, inputColor = Color.GREEN, ground = Color.RED) {
            setJoinSdfUniforms(listOf(JoinedLook(chip, still), JoinedLook(gear, still)), 1f, density)
            with(density) {
                setFloatUniform("lens", GlassKind.Plain.lensHeightDp.dp.toPx(), GlassKind.Plain.lensAmountDp.dp.toPx())
            }
        }
        // Opaque green input over red ground stays pure green only when output alpha is 255.
        assertEquals(Color.GREEN, pixels[0])
        assertEquals(Color.GREEN, pixels[((chip.center.y + room).toInt()) * w + ((chip.right + gear.left) / 2f + room).toInt()])
        assertEquals(Color.GREEN, pixels[(h - 5) * w + w - 5])
    }

    @Test fun `4-button pc row only bridges the held button pair with zero bulge or bleed elsewhere`() {
        val gap = 16f // 8dp at density 2f
        val open = Rect(Offset(0f, 0f), Size(160f, 104f))
        val sleep = Rect(Offset(open.right + gap, 0f), Size(104f, 104f))
        val pcSettings = Rect(Offset(sleep.right + gap, 0f), Size(104f, 104f))
        val moreBtn = Rect(Offset(pcSettings.right + gap, 0f), Size(104f, 104f))
        val move = density.pressMove(PressFeel.beside(8.dp), 1f, Offset.Zero, open.size)
        val bg = Color.rgb(64, 64, 64)

        val held = shadedPixels(
            near = 1f,
            bg = bg,
            JoinedLook(open, move, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha, near = 1f),
            JoinedLook(sleep, still, tint = ButtonTone.Warn.glassTint, tintAlpha = ButtonTone.Warn.tintAlpha, near = 0f),
            JoinedLook(pcSettings, still, near = 0f),
            JoinedLook(moreBtn, still, near = 0f),
        )
        val rest = shadedPixels(
            near = 0f,
            bg = bg,
            JoinedLook(open, still, tint = ButtonTone.Accent.glassTint, tintAlpha = ButtonTone.Accent.tintAlpha, near = 0f),
            JoinedLook(sleep, still, tint = ButtonTone.Warn.glassTint, tintAlpha = ButtonTone.Warn.tintAlpha, near = 0f),
            JoinedLook(pcSettings, still, near = 0f),
            JoinedLook(moreBtn, still, near = 0f),
        )

        // open and sleep DO form a liquid bridge.
        val openRightPressed = open.center.x + move.x + open.width * move.scaleX / 2f
        val bridgeX = ((openRightPressed + sleep.left) / 2f + room).toInt()
        val midY = (open.center.y + room).toInt()
        val bridgeThickness = (0 until h).count { Color.alpha(held[it * w + bridgeX]) > 127 } / 2f
        assertTrue("expected open-sleep bridge, thickness=$bridgeThickness alpha=${Color.alpha(held[midY * w + bridgeX])}", Color.alpha(held[midY * w + bridgeX]) > 200 && bridgeThickness > 12f)

        // pcSettings (left & right edges) and more (left edge) match rest pixels cleanly: 0 bulge and 0 amber bleed.
        val checkStartX = ((sleep.right + pcSettings.left) / 2f + room).toInt()
        val checkEndX = (moreBtn.center.x + room).toInt()
        var maxDiff = 0
        var firstDiff = ""
        for (y in 0 until h) {
            for (x in checkStartX..checkEndX) {
                val a = held[y * w + x]
                val b = rest[y * w + x]
                val d = maxOf(
                    abs(Color.alpha(a) - Color.alpha(b)),
                    abs(Color.red(a) - Color.red(b)),
                    abs(Color.green(a) - Color.green(b)),
                    abs(Color.blue(a) - Color.blue(b)),
                )
                if (d > maxDiff) {
                    maxDiff = d
                    firstDiff = "at ($x,$y): held=${Integer.toHexString(a)} rest=${Integer.toHexString(b)}"
                }
            }
        }
        assertEquals("expected zero bulge/bleed on pcSettings and more, $firstDiff", 0, maxDiff)
    }

    @Test fun `holding more dragged away to gap of 7dp or more produces zero bulge on gear right edge`() {
        val baseMove = density.pressMove(PressFeel.Button, 1f, Offset.Zero, more.size)
        val pressedHalfW = more.width * baseMove.scaleX / 2f
        val minGapPx = with(density) { 7.dp.toPx() } // 14px
        // Place more's pressed left edge exactly 7dp to the right of gear's right edge.
        val dragX = (gear.right + minGapPx) - (more.center.x + baseMove.x - pressedHalfW)
        assertTrue("expected positive dragX=$dragX", dragX > 0f)
        val draggedMove = PressMove(baseMove.x + dragX, baseMove.y, baseMove.scaleX, baseMove.scaleY)

        val held = shaded(1f, JoinedLook(gear, still, near = 0f), JoinedLook(more, draggedMove, near = 1f))
        val rest = shaded(0f, JoinedLook(gear, still, near = 0f), JoinedLook(more, draggedMove, near = 0f))

        val startX = (gear.center.x + room).toInt()
        val endX = (gear.right + minGapPx / 2f + room).toInt()
        var maxDiff = 0
        var firstDiff = ""
        for (y in 0 until h) {
            for (x in startX..endX) {
                val d = abs(held[y * w + x] - rest[y * w + x])
                if (d > maxDiff) {
                    maxDiff = d
                    firstDiff = "at ($x,$y): held=${held[y * w + x]} rest=${rest[y * w + x]}"
                }
            }
        }
        assertEquals("expected zero bulge on gear right edge at 7dp gap, $firstDiff", 0, maxDiff)
    }
}
