// 참고: 동작(손잡이로 바로, 다른 곳은 길게 눌러 끌기, 화면 밖으로 끌면 스크롤)은 preferences/ControlDeckProfilesActivity.kt의 ItemTouchHelper.
// Compose 코드는 참고 없음: Kyant catalog(가로 끌기 DampedDragAnimation만 있음), DELOS-STREAM, vplus-ref를 찾아봄.
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Dragging the items of a plain Column (not a lazy one) into another order. The list changes once, when the
 * item is let go; until then the items only move in their layers. Items are known by their place.
 * @param viewport the part of the screen that [scroll] scrolls in
 * @param grid the items lie in rows, all of them the same size and children of one layout
 */
@Composable
fun rememberReorder(
    count: Int, scroll: ScrollState, viewport: () -> LayoutCoordinates?, grid: Boolean = false, onMove: (from: Int, to: Int) -> Unit,
): Reorder {
    val scope = rememberCoroutineScope()
    val move by rememberUpdatedState(onMove)
    val window by rememberUpdatedState(viewport)
    return remember(count, scroll, grid) { Reorder(count, scroll, { window() }, grid, scope) { from, to -> move(from, to) } }
}

@Stable
class Reorder internal constructor(
    private val count: Int, private val scroll: ScrollState, private val viewport: () -> LayoutCoordinates?,
    private val grid: Boolean, private val scope: CoroutineScope, private val onMove: (Int, Int) -> Unit,
) {
    private val placed = arrayOfNulls<LayoutCoordinates>(count)

    /** The dragged item's place, or -1. */
    private var from by mutableIntStateOf(-1)
    /** The place it gets when let go now. */
    private var to = -1
    /** The item drawn over the others: the dragged one, also while it settles. */
    private var raised by mutableIntStateOf(-1)
    private val raise = Animatable(0f)

    /** How far each item is drawn from its place. Replaced when the list changes. */
    private var offsets by mutableStateOf(List(count) { still(Offset.Zero) })
    /** The same for the dragged item, which stays among the others; [finger] doesn't. */
    private var at by mutableStateOf(Offset.Zero)
    private var finger = Offset.Zero
    private var scrolling: Job? = null

    /** For the item at [place], before anything else that draws. */
    internal fun item(place: Int): Modifier {
        // Read here, not in the layer: they must change in the same frame as the list
        val dragged = from == place
        val over = raised == place
        val offset = offsets[place]
        return Modifier.onPlaced { placed[place] = it }.zIndex(if (over) 1f else 0f).graphicsLayer {
            val by = if (dragged) at else offset.value
            translationX = by.x
            translationY = by.y
            val scale = if (over) 1f + 0.03f * raise.value else 1f
            scaleX = scale
            scaleY = scale
            if (over) compositingStrategy = ClipInScaled
        }
    }

    /**
     * Hides what the item at [place] is dragged over. After the item's clip, before its own background.
     * @param under the see-through colour the items lie on, which the item keeps while it is dragged
     */
    internal fun cover(place: Int, under: Color): Modifier {
        if (raised != place) return Modifier
        val color = under.compositeOver(GlassColors.Lifted)
        return Modifier.drawBehind { if (raise.value > 0f) drawRect(color, alpha = raise.value.coerceAtMost(1f)) }
    }

    internal fun lift(place: Int) {
        from = place
        to = place
        raised = place
        finger = offsets[place].value
        at = finger
        scope.launch { raise.animateTo(1f, Raise) }
        scrolling?.cancel()
        scrolling = scope.launch {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                val outside = outside()
                if (outside != 0f) {
                    finger += Offset(0f, scroll.dispatchRawDelta(outside * ScrollPerSecond * (now - last) / 1e9f))
                    follow()
                }
                last = now
            }
        }
    }

    internal fun drag(by: Offset) {
        if (from < 0) return
        finger += by
        follow()
    }

    internal fun drop() {
        if (from < 0) return
        scrolling?.cancel()
        val old = from
        val new = to
        val landing = when {
            grid -> spot(new) - spot(old)
            new > old -> Offset(0f, bottom(new) - bottom(old))
            else -> Offset(0f, top(new) - top(old))
        }
        // Every item goes on from where it is drawn now
        val rest = MutableList(count) { if (it == old) at - landing else offsets[it].value - shift(it) }
        rest.add(new, rest.removeAt(old))
        offsets = rest.map(::still)
        raised = new
        from = -1
        if (new != old) onMove(old, new)
        offsets.forEach { it.moveTo(Offset.Zero) }
        scope.launch { raise.animateTo(0f, Raise) }
    }

    internal fun cancel() {
        to = from
        drop()
    }

    private fun follow() {
        val y = finger.y.coerceIn(top(0) - top(from), bottom(count - 1) - bottom(from))
        val now = if (grid) {
            val x = finger.x.coerceIn((0 until count).minOf { spot(it).x } - spot(from).x, (0 until count).maxOf { spot(it).x } - spot(from).x)
            at = Offset(x, y)
            // To the nearest place
            (0 until count).minBy { (spot(from) + at - spot(it)).getDistanceSquared() }
        } else {
            at = Offset(0f, y)
            // Past the middle of another item: to its place
            (from + 1 until count).lastOrNull { bottom(from) + y > middle(it) }
                ?: (0 until from).firstOrNull { top(from) + y < middle(it) } ?: from
        }
        if (now == to) return
        to = now
        offsets.forEachIndexed { i, offset -> if (i != from) offset.moveTo(shift(i)) }
    }

    /** How far the item at [place] makes way for the dragged one. */
    private fun shift(place: Int): Offset = when (place) {
        in from + 1..to -> if (grid) spot(place - 1) - spot(place) else Offset(0f, top(from) - top(from + 1))
        in to until from -> if (grid) spot(place + 1) - spot(place) else Offset(0f, bottom(from) - bottom(from - 1))
        else -> Offset.Zero
    }

    /** How far the dragged item is beyond the edge it is dragged to. */
    private fun outside(): Float {
        val view = viewport()?.takeIf { it.isAttached } ?: return 0f
        val y = at.y
        val item = placed[from]?.takeIf { it.isAttached } ?: return 0f
        val start = view.localPositionOf(item, Offset.Zero).y + y
        val end = start + item.size.height - view.size.height
        return if (y < 0f && start < 0f) start else if (y > 0f && end > 0f) end else 0f
    }

    private fun spot(place: Int) = placed[place]!!.positionInParent()
    private fun top(place: Int) = placed[place]!!.positionInParent().y
    private fun bottom(place: Int) = top(place) + placed[place]!!.size.height
    private fun middle(place: Int) = top(place) + placed[place]!!.size.height / 2f

    private fun still(at: Offset) = Animatable(at, Offset.VectorConverter)

    private fun Animatable<Offset, AnimationVector2D>.moveTo(target: Offset) {
        if (targetValue != target || value != target) scope.launch { animateTo(target, Move) }
    }

    private companion object {
        val Raise = spring<Float>(stiffness = Spring.StiffnessMediumLow)
        /** In pixels. */
        val Move = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Offset(0.5f, 0.5f))
        /** Speed for each pixel beyond the edge. */
        const val ScrollPerSecond = 8f
    }
}

/** Drags the item at [place]: at once, as its handle, or [afterLongPress], for an item that also takes a tap. */
@Composable
internal fun Modifier.dragsItem(reorder: Reorder, place: Int, afterLongPress: Boolean = false): Modifier {
    val haptics = LocalHapticFeedback.current
    return pointerInput(reorder, place, afterLongPress) {
        val onDrag = { change: PointerInputChange, by: Offset ->
            change.consume()
            reorder.drag(by)
        }
        if (afterLongPress) detectDragGesturesAfterLongPress(
            onDragStart = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                reorder.lift(place)
            },
            onDragEnd = reorder::drop, onDragCancel = reorder::cancel, onDrag = onDrag,
        ) else detectDragGestures(
            onDragStart = { reorder.lift(place) }, onDragEnd = reorder::drop, onDragCancel = reorder::cancel, onDrag = onDrag,
        )
    }
}
