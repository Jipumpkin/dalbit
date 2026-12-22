// After Kyant0/AndroidLiquidGlass, catalog AdaptiveLuminanceGlassContent (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes: a reusable holder instead of one demo
// screen, a pause between samples, no sample before the layer has been drawn, and the
// pixel work off the main thread, and no sample or animation when nothing changed.
package com.limelight.ui.glass

import android.graphics.Bitmap
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * How bright the picture behind one glass surface is. Pass it to [glass] or [GlassPanel]: the glass
 * gets brighter and flatter over a light picture, and its text and icons turn black there.
 * Use it only where a light picture can sit behind (cover art); each one reads back a tiny copy
 * of its backdrop about once a second.
 */
@Stable
class GlassLuminance internal constructor(internal val layer: GraphicsLayer) {
    internal val luminance = Animatable(0f)

    /**
     * Set when the glass redraws what is behind it. Reading pixels back forces a frame, so a
     * sample is taken only after a change: a still screen draws nothing.
     */
    @Volatile
    internal var dirty = true
    private val content = Animatable(Color.White)

    /** White over dark pictures, black over light ones; animates over one second. */
    val contentColor: Color get() = content.value

    internal suspend fun follow() {
        val buffer = IntArray(25)
        kotlinx.coroutines.coroutineScope {
            while (isActive) {
                if (layer.size == IntSize.Zero || !dirty) {
                    delay(250)
                    continue
                }
                dirty = false
                val image = layer.toImageBitmap()
                // Scaling and reading pixels off the main thread, so sampling never costs a frame.
                val average = withContext(Dispatchers.Default) {
                    // Copy out of the GPU first: scaling a hardware bitmap uploads the result back to it.
                    val pixels = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                    val thumbnail = Bitmap.createScaledBitmap(pixels, 5, 5, false)
                    thumbnail.getPixels(buffer, 0, 5, 0, 0, 5, 5)
                    buffer.sumOf { argb ->
                        val r = (argb shr 16 and 0xFF) / 255f
                        val g = (argb shr 8 and 0xFF) / 255f
                        val b = (argb and 0xFF) / 255f
                        0.2126 * r + 0.7152 * g + 0.0722 * b
                    } / buffer.size
                }
                // Animate only on a real change: an animation to the same value still draws
                // frames, which would keep a still screen redrawing.
                val color = if (average > 0.5) Color.Black else Color.White
                if (content.targetValue != color) launch { content.animateTo(color, tween(1000)) }
                if (abs(luminance.targetValue - average.toFloat()) > 0.02f) {
                    luminance.animateTo(average.toFloat(), tween(1000))
                }
                delay(1000)
            }
        }
    }
}

@Composable
fun rememberGlassLuminance(): GlassLuminance {
    val layer = rememberGraphicsLayer()
    val holder = remember(layer) { GlassLuminance(layer) }
    LaunchedEffect(holder) { holder.follow() }
    return holder
}
