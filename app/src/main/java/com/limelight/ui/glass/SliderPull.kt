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
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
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
    internal val fingerPx: Float get() = at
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

internal val SliderKnobWidth = 37.dp
internal val SliderKnobHalf = 18.5.dp
internal val SliderCheckpoints = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)

private val CaptureDp = 6.dp
private val ReleaseDp = 12.dp

/** Width in px of the slider's active accent fill: 0 at start, knob center in the middle, full track at end. */
internal fun sliderFillWidth(progress: Float, trackWidth: Float, knobWidth: Float): Int {
    val p = progress.coerceIn(0f, 1f)
    if (trackWidth <= 0f || p <= 0f) return 0
    if (p >= 1f) return trackWidth.roundToInt()
    val knobHalf = knobWidth / 2f
    val travel = (trackWidth - knobWidth).coerceAtLeast(0f)
    val edge = 0.05f
    return when {
        p < edge -> lerp(0f, knobHalf + edge * travel, p / edge).roundToInt()
        p > 1f - edge -> lerp(knobHalf + (1f - edge) * travel, trackWidth, (p - (1f - edge)) / edge).roundToInt()
        else -> (knobHalf + p * travel).roundToInt()
    }
}

/**
 * Magnetic checkpoint pause/linger unified across the 5 equal slider stops (0%, 25%, 50%, 75%, 100%).
 * All positions and thresholds operate in linear knob [travel] coordinates (`trackWidth - knobWidth`)
 * so capture, linger, and release distances are identical at every stop including both ends.
 */
internal class SliderDetent(
    private val capturePx: Float,
    private val releasePx: Float,
    private val checkpoints: FloatArray = SliderCheckpoints,
) {
    private var locked: Float? = null
    private var lastRawPx: Float = 0f

    /** Checkpoint currently holding the knob, or null when free. */
    val lockedCheckpoint: Float? get() = locked

    fun start(value: Float, travel: Float) {
        val v = value.coerceIn(0f, 1f)
        lastRawPx = v * travel
        locked = checkpoints.firstOrNull { abs(v - it) <= 0.005f }
    }

    fun resolve(rawPx: Float, travel: Float): Float {
        if (travel <= 0f) return 0f
        val cap = min(capturePx, travel * 0.035f)
        val rel = min(releasePx, travel * 0.07f)
        val prevPx = lastRawPx
        lastRawPx = rawPx

        val currentLock = locked
        if (currentLock != null) {
            val stayLocked = when {
                currentLock <= 0f -> rawPx <= rel
                currentLock >= 1f -> rawPx >= travel - rel
                else -> abs(rawPx - currentLock * travel) <= rel
            }
            if (stayLocked) return currentLock
            locked = null
        }

        for (cp in checkpoints) {
            val cpPx = cp * travel
            val captured = when {
                cp <= 0f -> rawPx <= cap
                cp >= 1f -> rawPx >= travel - cap
                else -> abs(rawPx - cpPx) <= cap || ((prevPx - cpPx) * (rawPx - cpPx) <= 0f && abs(rawPx - cpPx) <= rel)
            }
            if (captured) {
                locked = cp
                return cp
            }
        }
        return (rawPx / travel).coerceIn(0f, 1f)
    }

    fun snapTap(rawPx: Float, travel: Float): Float {
        if (travel <= 0f) return 0f
        val cap = min(capturePx, travel * 0.035f)
        for (cp in checkpoints) {
            val hit = when {
                cp <= 0f -> rawPx <= cap
                cp >= 1f -> rawPx >= travel - cap
                else -> abs(rawPx - cp * travel) <= cap
            }
            if (hit) return cp
        }
        return (rawPx / travel).coerceIn(0f, 1f)
    }
}

@Composable
internal fun rememberSliderDetent(): SliderDetent {
    val density = LocalDensity.current
    val capturePx = with(density) { CaptureDp.toPx() }
    val releasePx = with(density) { ReleaseDp.toPx() }
    return remember(capturePx, releasePx) { SliderDetent(capturePx, releasePx) }
}
