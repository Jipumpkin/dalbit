// What a slider of iOS 26 does at its ends (docs/ui/애플-글래스-분석.md, G10), with the numbers of ScrollBounce.kt.
package com.limelight.ui.glass

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The most the track gives, however far the finger goes. */
private val Give = 9.dp
/** How much of that the other end follows. */
private const val Follows = 1f / 3f
/** How much thinner the track is at the most. */
private const val Thinner = 0.18f

/**
 * A slider that is pulled past its end: the value stays, the end and the knob go on after the finger, less and less, and the
 * track gets longer and thinner for it. Let go, it springs back.
 */
@Stable
internal class SliderPull(private val scope: CoroutineScope, private val give: Float) {
    /** Px the pulled end is out, negative at the start. Read while drawing. */
    var out by mutableFloatStateOf(0f)
        private set
    /** Where the finger is on the track, in px from its start, past the ends as well. */
    private var at = 0f
    private var run: Job? = null

    /** The finger is down at [value] (0..1) of a track of [width]. What is still on its way back stays where it is. */
    fun grab(value: Float, width: Float) {
        run?.cancel()
        at = value * width + unrubber(out, give)
    }

    /** The finger moved. The value for it. */
    fun move(by: Float, width: Float): Float = to(at + by, width)

    /** The finger is at [px]. The value for it. */
    fun to(px: Float, width: Float): Float {
        if (width <= 0f) return 0f
        run?.cancel()
        at = px
        out = rubber(px - px.coerceIn(0f, width), give)
        return (px / width).coerceIn(0f, 1f)
    }

    fun release() {
        if (out == 0f) return
        run?.cancel()
        run = scope.launch { AnimationState(out).animateTo(0f, BounceSpring) { out = value } }
    }

    /** On the track, which is [width] wide. */
    fun GraphicsLayerScope.track(width: Float) {
        if (out == 0f || width <= 0f) return
        translationX = out * (1f + Follows) / 2f
        scaleX = 1f + abs(out) * (1f - Follows) / width
        scaleY = 1f - Thinner * abs(out) / give
    }
}

@Composable
internal fun rememberSliderPull(): SliderPull {
    val scope = rememberCoroutineScope()
    val give = with(LocalDensity.current) { Give.toPx() }
    return remember(scope, give) { SliderPull(scope, give) }
}
