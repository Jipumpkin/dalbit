package com.limelight.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The game's box art as the stream loading screen's ground: grey and blurred once into a small
 * bitmap, which the screen then only scales up. Nothing blurs while the panel moves over it, and
 * it looks the same on Android versions without a blur API.
 */
internal object GreyBackdrop {
    /** Wide enough for a blur this soft; the scaling smooths the rest. */
    private const val WIDTH = 160
    /** The prototype's blur, 60 px on a 1280 px screen, at [WIDTH]. */
    private const val SIGMA = 7.5f

    /** Off the main thread. Null when the file is missing or is not a picture. */
    fun load(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= WIDTH) sample *= 2
        val full = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null

        val h = max(1, (WIDTH.toFloat() * full.height / full.width).roundToInt())
        val small = Bitmap.createScaledBitmap(full, WIDTH, h, true)
        val pixels = IntArray(WIDTH * h)
        small.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, h)
        greyBlur(pixels, WIDTH, h, SIGMA)
        return Bitmap.createBitmap(pixels, WIDTH, h, Bitmap.Config.ARGB_8888)
    }

    /** Turns [pixels] grey and blurs them in place; the edges repeat, so they don't darken. */
    fun greyBlur(pixels: IntArray, w: Int, h: Int, sigma: Float) {
        var from = FloatArray(pixels.size) { i ->
            val p = pixels[i]
            // The weights of CSS grayscale()
            0.2126f * (p shr 16 and 0xFF) + 0.7152f * (p shr 8 and 0xFF) + 0.0722f * (p and 0xFF)
        }
        var to = FloatArray(pixels.size)
        // Three box blurs come close to a Gaussian: 3 * ((2r+1)^2 - 1) / 12 = sigma^2
        val r = max(1, ((kotlin.math.sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).roundToInt())
        repeat(3) {
            box(from, to, w, h, 1, w, r)
            box(to, from, h, w, w, 1, r)
        }
        for (i in pixels.indices) {
            val v = from[i].roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    /** One box blur along [lines] lines of [n] values, [step] apart, the lines [lineStep] apart. */
    private fun box(from: FloatArray, to: FloatArray, n: Int, lines: Int, step: Int, lineStep: Int, r: Int) {
        val size = (2 * r + 1).toFloat()
        for (line in 0 until lines) {
            val start = line * lineStep
            fun at(i: Int) = from[start + min(n - 1, max(0, i)) * step]
            var sum = 0f
            for (i in -r..r) sum += at(i)
            for (i in 0 until n) {
                to[start + i * step] = sum / size
                sum += at(i + r + 1) - at(i - r)
            }
        }
    }
}
