// 참고 없음: Kyant catalog의 AdaptiveLuminanceGlassContent는 그려진 뒤에만 밝기를 잰다. DELOS-STREAM, vplus-ref에는 밝기에 맞추는 글래스가 없다.
package com.limelight.ui.glass

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * How bright a picture is in each part, where it fills a surface as `ContentScale.Crop` does. Glass on it takes its first
 * look from here ([rememberGlassLuminance]); to see for itself it has to be drawn first.
 */
@Immutable
internal class PictureLight(private val cells: FloatArray) {
    /** The mean of a part of the surface, in fractions of its size. */
    fun mean(left: Float, top: Float, right: Float, bottom: Float): Float {
        val x = cellsIn(left, right, Columns)
        val y = cellsIn(top, bottom, Rows)
        var sum = 0f
        for (row in y) for (column in x) sum += cells[row * Columns + column]
        return sum / (x.count() * y.count())
    }

    private fun cellsIn(from: Float, to: Float, count: Int): IntRange {
        val first = (from * count).roundToInt().coerceIn(0, count - 1)
        return first..((to * count).roundToInt() - 1).coerceIn(first, count - 1)
    }

    companion object {
        const val Columns = 32
        const val Rows = 48
        /** Pixels looked at in each cell, across and down. */
        private const val Samples = 3

        /** Not on the main thread: it reads the picture back. [aspect]: width by height of the surface. */
        fun of(picture: Bitmap, aspect: Float): PictureLight {
            val hardware = Build.VERSION.SDK_INT >= 26 && picture.config == Bitmap.Config.HARDWARE
            val readable = if (hardware) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
            val line = IntArray(readable.width)
            var y = -1
            return of(readable.width, readable.height, aspect) { px, py ->
                if (py != y) readable.getPixels(line, 0, line.size, 0, py, line.size, 1)
                y = py
                line[px]
            }.also { if (hardware) readable.recycle() }
        }

        /** [pixel] is asked row by row. */
        fun of(width: Int, height: Int, aspect: Float, pixel: (x: Int, y: Int) -> Int): PictureLight {
            // What the surface shows of it: the middle
            val shownWidth = minOf(width.toFloat(), height * aspect)
            val shownHeight = minOf(height.toFloat(), width / aspect)
            val left = (width - shownWidth) / 2
            val top = (height - shownHeight) / 2
            val across = Columns * Samples
            val down = Rows * Samples
            val cells = FloatArray(Columns * Rows)
            for (j in 0 until down) {
                val y = (top + shownHeight * (j + 0.5f) / down).toInt().coerceIn(0, height - 1)
                for (i in 0 until across) {
                    val x = (left + shownWidth * (i + 0.5f) / across).toInt().coerceIn(0, width - 1)
                    cells[j / Samples * Columns + i / Samples] += luminance(pixel(x, y)) / (Samples * Samples)
                }
            }
            return PictureLight(cells)
        }
    }
}

internal fun luminance(argb: Int): Float =
    (0.2126f * (argb shr 16 and 0xFF) + 0.7152f * (argb shr 8 and 0xFF) + 0.0722f * (argb and 0xFF)) / 255f
