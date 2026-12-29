// After Kyant0/AndroidLiquidGlass, catalog AdaptiveLuminanceGlassContent (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes: a reusable holder instead of one demo
// screen, no sample before the layer has been drawn, the pixel work off the main thread,
// no sample or animation when nothing changed, and one sample at a time, only once the screen is still and while it is shown.
package com.limelight.ui.glass

import android.graphics.Bitmap
import android.os.SystemClock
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * How bright the picture behind one glass surface is. Pass it to [glass] or [GlassPanel]: the glass
 * gets brighter and flatter over a light picture, and its text and icons turn black there.
 * Use it only where a light picture can sit behind (cover art); each one reads back a tiny copy
 * of its backdrop after it has changed.
 */
@Stable
class GlassLuminance internal constructor(internal val layer: GraphicsLayer, start: Float = 0f) {
    internal val luminance = Animatable(start)
    /** From -1 over black to 1 over white, and little in between. */
    internal val look: Float get() = (luminance.value * 2f - 1f).let { sign(it) * it * it }

    private val changes = Channel<Unit>(Channel.CONFLATED)
    @Volatile
    private var changedAt = 0L

    /** The glass has drawn what is behind it anew. Without a change nothing is read back, and a still screen draws nothing. */
    internal fun changed() {
        changedAt = SystemClock.uptimeMillis()
        changes.trySend(Unit)
    }

    private val content = Animatable(if (start > 0.5f) Color.Black else Color.White)

    /** White over dark pictures, black over light ones. */
    val contentColor: Color get() = content.value

    /** Only while the screen is shown: what is out of sight loses its drawing, and there is nothing to read (user, 2026-12-28). */
    internal suspend fun follow() {
        // Back again: once more, for a sample that was given up
        if (changedAt != 0L) changed()
        val buffer = IntArray(25)
        kotlinx.coroutines.coroutineScope {
            for (change in changes) {
                // A scroll or an opening panel redraws every card's glass on each frame, with the same picture behind it
                while (true) delay((changedAt + SETTLED - SystemClock.uptimeMillis()).takeIf { it > 0 } ?: break)
                quiet()
                changes.tryReceive()
                if (layer.size == IntSize.Zero) continue
                // Reading back holds the main thread until the render thread is done. All cards at once kept a panel
                // from moving for a second (emulator, 2026-12-24), so they take turns and let a frame through in between
                val image = reading.withLock { layer.toImageBitmap().also { delay(16) } }
                // Scaling and reading pixels off the main thread, so sampling never costs a frame.
                val average = withContext(Dispatchers.Default) {
                    // Copy out of the GPU first: scaling a hardware bitmap uploads the result back to it.
                    val pixels = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                    val thumbnail = Bitmap.createScaledBitmap(pixels, 5, 5, false)
                    thumbnail.getPixels(buffer, 0, 5, 0, 0, 5, 5)
                    brightness(buffer)
                } ?: continue
                // Animate only on a real change: an animation to the same value still draws
                // frames, which would keep a still screen redrawing.
                // A picture of middle brightness keeps the colour it began with: the first look is not exactly the same
                val color = if (average > if (content.targetValue == Color.Black) 0.45f else 0.55f) Color.Black else Color.White
                // One that was cut short is still on its way to what it was to become
                if (content.targetValue != color || !content.isRunning && content.value != color) launch { content.animateTo(color, tween(Flip)) }
                if (abs(luminance.value - average) > 0.02f) {
                    luminance.animateTo(average, tween(Flip))
                }
            }
        }
    }
}

/** The mean of [pixels]; null where nothing was drawn, which is not the same as a black picture. */
internal fun brightness(pixels: IntArray): Float? =
    if (pixels.all { it ushr 24 == 0 }) null else (pixels.sumOf { luminance(it).toDouble() } / pixels.size).toFloat()

/** How long nothing may have moved before a sample. */
private const val SETTLED = 400L
/** How long the change takes then, as Apple's does (docs/ui/애플-글래스-분석.md, 3.6 and 4.2). */
private const val Flip = 300
private val reading = Mutex()

/**
 * @param start how bright it is there, where that is known before the first frame ([PictureLight]). Without it the glass begins
 * as over black. Where there is no blur it is a dark colour of its own over any picture, and never sampled.
 */
@Composable
fun rememberGlassLuminance(start: Float? = null): GlassLuminance {
    val layer = rememberGraphicsLayer()
    val holder = remember(layer, start) { GlassLuminance(layer, start?.takeIf { GlassSupport.blur } ?: 0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(holder, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { holder.follow() } }
    return holder
}
