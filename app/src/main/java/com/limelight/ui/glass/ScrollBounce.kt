// The numbers are what others measured on iOS (Apple publishes none): the rubber band curve from
// "How UIScrollView works" (Ilya Lobanov), the return from ktiays/fluid-scroll. Formulas only, no code copied.
package com.limelight.ui.glass

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** How much of the finger's movement the content follows when it starts to leave its end. */
private const val PULL = 0.55f

/** The return is a critically damped spring with a period of 0.575 s. */
private const val RETURN_RATE = (2 * PI / 0.575).toFloat()
private const val STIFFNESS = RETURN_RATE * RETURN_RATE

/** How far something is out when the finger is [pulled] past its end: less and less, never a whole [length]. */
internal fun rubber(pulled: Float, length: Float): Float {
    val x = abs(pulled) * PULL
    return if (length > 0f) sign(pulled) * length * x / (length + x) else 0f
}

/** The finger's distance for something that is [out]: [rubber] the other way round. */
internal fun unrubber(out: Float, length: Float): Float {
    val o = abs(out).coerceAtMost(length * 0.99f)
    return if (length > 0f) sign(out) * length * o / (length - o) / PULL else 0f
}

/** The way back of all that was pulled past its end. */
internal val BounceSpring = spring(stiffness = STIFFNESS, visibilityThreshold = 0.5f)

/**
 * What every scrolling list does at its ends: the content moves on as one piece, following the finger less
 * the further it goes, and comes back, instead of Android's stretching. [GlassScreen] provides it to
 * everything inside.
 */
internal object ScrollBounceFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = ScrollBounce()
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

internal class ScrollBounce : OverscrollEffect {
    /** The size of the visible part, along each axis; a taller list lets its content go further. */
    var size = IntSize.Zero

    /** Pixels past the end, along the axis that scrolls. Read only while placing. */
    var offset by mutableFloatStateOf(0f)
        private set
    private var vertical = true

    /** Raised to stop the return that is running. */
    private var turn = 0

    override val isInProgress get() = offset != 0f

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        if (source != NestedScrollSource.UserInput) return performScroll(delta)
        if (delta != Offset.Zero) vertical = abs(delta.y) >= abs(delta.x)
        val d = along(delta.x, delta.y)
        turn++

        // Going back first closes the gap, and only then scrolls.
        var used = 0f
        if (offset * d < 0f) {
            val pulled = pulled()
            used = if (abs(d) >= abs(pulled)) -pulled else d
            offset = shown(pulled + used)
        }
        val rest = if (vertical) Offset(delta.x, d - used) else Offset(d - used, delta.y)
        val scrolled = performScroll(rest)
        val left = rest - scrolled
        val past = along(left.x, left.y)
        if (abs(past) > 0.5f) offset = shown(pulled() + past)
        return if (vertical) scrolled + Offset(0f, used) else scrolled + Offset(used, 0f)
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        if (offset != 0f) {
            // The content was following only partly, so it leaves the finger at that part of its speed.
            comeBack(along(velocity.x, velocity.y) * follow())
            return
        }
        val left = velocity - performFling(velocity)
        if (left != Velocity.Zero) vertical = abs(left.y) >= abs(left.x)
        val v = along(left.x, left.y)
        if (abs(v) > 1f) comeBack(v)
    }

    private suspend fun comeBack(velocity: Float) {
        val mine = ++turn
        val side = sign(if (offset != 0f) offset else velocity)
        AnimationState(offset, velocity).animateTo(0f, BounceSpring) {
            // A flick back can carry the spring through the end; the content stops there.
            if (turn == mine && value * side >= 0f) offset = value else cancelAnimation()
        }
        if (turn == mine) offset = 0f
    }

    private fun shown(pulled: Float) = rubber(pulled, length)
    private fun pulled() = unrubber(offset, length)

    /** The slope of [shown] at the current [offset]. */
    private fun follow(): Float {
        val left = if (length > 0f) (1f - abs(offset) / length).coerceAtLeast(0f) else 0f
        return PULL * left * left
    }

    private val length get() = (if (vertical) size.height else size.width).toFloat()

    private fun along(x: Float, y: Float) = if (vertical) y else x

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            size = IntSize(placeable.width, placeable.height)
            return layout(placeable.width, placeable.height) {
                val o = offset.roundToInt()
                placeable.placeWithLayer(if (vertical) 0 else o, if (vertical) o else 0)
            }
        }
    }
}
