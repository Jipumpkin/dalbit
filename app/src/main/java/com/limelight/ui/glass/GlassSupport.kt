// Kyant's isRenderEffectSupported and isRuntimeShaderSupported, with a way to see an older Android's look on a new one.
package com.limelight.ui.glass

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.isRuntimeShaderSupported

/** What this device can draw. Blur needs Android 12, the lens and the light on a pressed button Android 13. */
object GlassSupport {
    /** 2: whatever the device can, 1: as Android 12, 0: as older ones. Set by DebugStream's adb switch, before a screen is up. */
    var most = 2

    val blur: Boolean get() = most >= 1 && isRenderEffectSupported()
    val shader: Boolean get() = most >= 2 && isRuntimeShaderSupported()
}

/**
 * [Modifier.clip][androidx.compose.ui.draw.clip] for what is in a layer that stays enlarged. Android 7 moves a clip that is not
 * a plain rounded rectangle along with such a layer but leaves its size, so the right and the bottom are cut off (seen on
 * 7.0; the same renderer drew until Android 8.1). There the content is drawn in its own size first and enlarged as a picture.
 */
internal fun Modifier.clipInScaled(shape: Shape): Modifier =
    graphicsLayer(
        shape = shape, clip = true,
        compositingStrategy = ClipInScaled,
    )

/** The same for a layer that clips by itself, or that is itself the enlarged one: what is outside such a layer, a shadow in it too, is lost. */
internal val ClipInScaled = if (Build.VERSION.SDK_INT < 28) CompositingStrategy.Offscreen else CompositingStrategy.Auto
