// 참고: 동작(손잡이로 바로, 다른 곳은 길게 눌러 끌기, 화면 밖으로 끌면 스크롤)은 preferences/ControlDeckProfilesActivity.kt의 ItemTouchHelper.
// Compose 코드는 참고 없음: Kyant catalog(가로 끌기 DampedDragAnimation만 있음), DELOS-STREAM, vplus-ref를 찾아봄.
package com.limelight.ui.glass

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
    count: Int,
    scroll: ScrollState,
    viewport: () -> LayoutCoordinates?,
    grid: Boolean = false,
    onMove: (from: Int, to: Int) -> Unit,
): Reorder = rememberReorder(
    count = count,
    scroll = scroll,
    viewport = viewport,
    grid = grid,
    edgeTopPx = 0f,
    edgeBottomPx = 0f,
    onDraggingChange = null,
    onMove = onMove,
)

/**
 * [rememberReorder] with explicit auto-scroll edge insets and drag-state callback.
 * @param edgeTopPx inset from the top of [viewport] where upward auto-scroll begins (e.g. under a top bar)
 * @param edgeBottomPx inset from the bottom of [viewport] where downward auto-scroll begins (e.g. under a FAB)
 * @param onDraggingChange notified when a drag starts or ends (including cancel/dispose)
 */
@Composable
fun rememberReorder(
    count: Int,
    scroll: ScrollState,
    viewport: () -> LayoutCoordinates?,
    grid: Boolean = false,
    edgeTopPx: Float,
    edgeBottomPx: Float,
    onDraggingChange: ((Boolean) -> Unit)? = null,
    onMove: (from: Int, to: Int) -> Unit,
): Reorder {
    val scope = rememberCoroutineScope()
    val move by rememberUpdatedState(onMove)
    val window by rememberUpdatedState(viewport)
    val draggingChange by rememberUpdatedState(onDraggingChange)
    val reorder = remember(count, scroll, grid) {
        Reorder(
            count = count,
            scroll = scroll,
            viewport = { window() },
            grid = grid,
            scope = scope,
            onDraggingChange = { draggingChange?.invoke(it) },
            onMove = { from, to -> move(from, to) },
        )
    }
    reorder.updateEdges(edgeTopPx, edgeBottomPx)
    DisposableEffect(reorder) {
        onDispose { reorder.dispose() }
    }
    return reorder
}

@Stable
class Reorder internal constructor(
    private val count: Int,
    private val scroll: ScrollState,
    private val viewport: () -> LayoutCoordinates?,
    private val grid: Boolean,
    private val scope: CoroutineScope,
    private val onDraggingChange: (Boolean) -> Unit = {},
    private val uptimeMs: () -> Long = SystemClock::uptimeMillis,
    private val onMove: (Int, Int) -> Unit,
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

    private var activeToken = 0
    private var nextToken = 0
    private var lastDropUptimeMs = 0L

    private var edgeTop = 0f
    private var edgeBottom = 0f
    private var topScrollTrigger = 0f
    private var bottomScrollTrigger = 0f

    val isDragging: Boolean get() = from >= 0

    fun wasJustDropped(windowMs: Long = 180L): Boolean =
        from >= 0 || (lastDropUptimeMs > 0L && uptimeMs() - lastDropUptimeMs < windowMs)

    internal fun updateEdges(topPx: Float, bottomPx: Float) {
        edgeTop = topPx.coerceAtLeast(0f)
        edgeBottom = bottomPx.coerceAtLeast(0f)
    }

    /** For the item at [place], before anything else that draws. */
    internal fun item(place: Int): Modifier {
        if (place !in 0 until count) return Modifier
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
        if (place !in 0 until count || raised != place) return Modifier
        val color = under.compositeOver(GlassColors.Lifted)
        return Modifier.drawBehind { if (raise.value > 0f) drawRect(color, alpha = raise.value.coerceAtMost(1f)) }
    }

    internal fun lift(place: Int): Int {
        if (count <= 1 || from >= 0 || place !in 0 until count) return 0
        if (coord(place) == null || topOrNull(0) == null || bottomOrNull(count - 1) == null) return 0
        val token = ++nextToken
        activeToken = token
        from = place
        to = place
        raised = place
        val startOffset = offsets.getOrNull(place)?.value ?: Offset.Zero
        finger = startOffset
        at = startOffset
        initScrollTriggers(place)
        onDraggingChange(true)
        scope.launch {
            offsets.getOrNull(place)?.stop()
            raise.animateTo(1f, Raise)
        }
        scrolling?.cancel()
        scrolling = scope.launch {
            var last = withFrameNanos { it }
            while (activeToken == token) withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                if (activeToken != token || from < 0) return@withFrameNanos
                val outside = outside()
                if (outside != 0f) {
                    val maxStep = MaxScrollPxPerSec * dt
                    val delta = (outside * ScrollPerSecond * dt).coerceIn(-maxStep, maxStep)
                    val consumed = scroll.dispatchRawDelta(delta)
                    if (consumed != 0f) {
                        finger += Offset(0f, consumed)
                        follow()
                    }
                }
            }
        }
        return token
    }

    internal fun drag(token: Int, by: Offset): Boolean {
        if (token == 0 || token != activeToken || from < 0) return false
        finger += by
        follow()
        return true
    }

    internal fun drop(token: Int) {
        if (token == 0 || token != activeToken || from < 0) return
        finishDrag(commit = true)
    }

    internal fun cancel(token: Int) {
        if (token == 0 || token != activeToken || from < 0) return
        finishDrag(commit = false)
    }

    fun cancelActive() {
        if (from >= 0) finishDrag(commit = false)
    }

    internal fun dispose() {
        scrolling?.cancel()
        scrolling = null
        activeToken = 0
        if (from >= 0) {
            from = -1
            to = -1
            onDraggingChange(false)
        }
    }

    private fun finishDrag(commit: Boolean) {
        scrolling?.cancel()
        scrolling = null
        val old = from
        val new = if (commit && to in 0 until count) to else old
        val landing = landingOffset(old, new)
        // Every item goes on from where it is drawn now
        val rest = MutableList(count) { i ->
            val cur = offsets.getOrNull(i)?.value ?: Offset.Zero
            val s = if (new == old) Offset.Zero else shift(i)
            if (i == old) at - landing else cur - s
        }
        if (old != new && old in rest.indices && new in rest.indices) {
            rest.add(new, rest.removeAt(old))
        }
        offsets = rest.map(::still)
        raised = new
        from = -1
        to = -1
        activeToken = 0
        lastDropUptimeMs = uptimeMs()
        onDraggingChange(false)
        if (new != old) onMove(old, new)
        offsets.forEach { it.moveTo(Offset.Zero) }
        scope.launch { raise.animateTo(0f, Raise) }
    }

    private fun landingOffset(old: Int, new: Int): Offset {
        if (new == old) return Offset.Zero
        if (grid) {
            val sOld = spotOrNull(old) ?: return Offset.Zero
            val sNew = spotOrNull(new) ?: return Offset.Zero
            return sNew - sOld
        }
        return if (new > old) {
            val bOld = bottomOrNull(old) ?: return Offset.Zero
            val bNew = bottomOrNull(new) ?: return Offset.Zero
            Offset(0f, bNew - bOld)
        } else {
            val tOld = topOrNull(old) ?: return Offset.Zero
            val tNew = topOrNull(new) ?: return Offset.Zero
            Offset(0f, tNew - tOld)
        }
    }

    private fun follow() {
        val fromIdx = from
        if (fromIdx !in 0 until count) return
        val fromTop = topOrNull(fromIdx) ?: return
        val fromBottom = bottomOrNull(fromIdx) ?: return
        val firstTop = topOrNull(0) ?: return
        val lastBottom = bottomOrNull(count - 1) ?: return
        val minY = minOf(0f, firstTop - fromTop)
        val maxY = maxOf(0f, lastBottom - fromBottom)
        val y = finger.y.coerceIn(minY, maxY)
        val now = if (grid) {
            val fromSpot = spotOrNull(fromIdx) ?: return
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            for (i in 0 until count) {
                val s = spotOrNull(i) ?: continue
                if (s.x < minX) minX = s.x
                if (s.x > maxX) maxX = s.x
            }
            if (!minX.isFinite() || !maxX.isFinite()) return
            val x = finger.x.coerceIn(minOf(0f, minX - fromSpot.x), maxOf(0f, maxX - fromSpot.x))
            finger = Offset(x, y)
            at = finger
            var best = to.coerceIn(0, count - 1)
            var bestDist = Float.POSITIVE_INFINITY
            for (i in 0 until count) {
                val s = spotOrNull(i) ?: continue
                val d = (fromSpot + at - s).getDistanceSquared()
                if (d < bestDist) {
                    bestDist = d
                    best = i
                }
            }
            best
        } else {
            finger = Offset(0f, y)
            at = finger
            // Past the middle of another item: to its place
            var target = fromIdx
            for (i in fromIdx + 1 until count) {
                val mid = middleOrNull(i) ?: continue
                if (fromBottom + y > mid) target = i
            }
            if (target == fromIdx) {
                for (i in 0 until fromIdx) {
                    val mid = middleOrNull(i) ?: continue
                    if (fromTop + y < mid) {
                        target = i
                        break
                    }
                }
            }
            target
        }
        if (now == to) return
        to = now
        offsets.forEachIndexed { i, offset -> if (i != fromIdx) offset.moveTo(shift(i)) }
    }

    /** How far the item at [place] makes way for the dragged one. */
    private fun shift(place: Int): Offset = when (place) {
        in from + 1..to -> if (grid) {
            val prev = spotOrNull(place - 1)
            val cur = spotOrNull(place)
            if (prev != null && cur != null) prev - cur else Offset.Zero
        } else {
            val tFrom = topOrNull(from)
            val tNext = topOrNull(from + 1)
            if (tFrom != null && tNext != null) Offset(0f, tFrom - tNext) else Offset.Zero
        }
        in to until from -> if (grid) {
            val next = spotOrNull(place + 1)
            val cur = spotOrNull(place)
            if (next != null && cur != null) next - cur else Offset.Zero
        } else {
            val bFrom = bottomOrNull(from)
            val bPrev = bottomOrNull(from - 1)
            if (bFrom != null && bPrev != null) Offset(0f, bFrom - bPrev) else Offset.Zero
        }
        else -> Offset.Zero
    }

    private fun initScrollTriggers(place: Int) {
        val view = viewport()?.takeIf { it.isAttached }
        val item = coord(place)
        if (view == null || item == null) {
            topScrollTrigger = edgeTop
            bottomScrollTrigger = -edgeBottom
            return
        }
        val start = view.localPositionOf(item, Offset.Zero).y + at.y
        val end = start + item.size.height - view.size.height
        topScrollTrigger = minOf(edgeTop, start - 1f)
        bottomScrollTrigger = maxOf(-edgeBottom, end + 1f)
    }

    /** How far the dragged item is beyond the edge it is dragged to (negative scrolls up, positive scrolls down). */
    private fun outside(): Float {
        val view = viewport()?.takeIf { it.isAttached } ?: return 0f
        val item = coord(from) ?: return 0f
        val start = view.localPositionOf(item, Offset.Zero).y + at.y
        val end = start + item.size.height - view.size.height
        if (start >= edgeTop) topScrollTrigger = edgeTop
        if (end <= -edgeBottom) bottomScrollTrigger = -edgeBottom
        return when {
            start < topScrollTrigger && scroll.canScrollBackward -> start - topScrollTrigger
            end > bottomScrollTrigger && scroll.canScrollForward -> end - bottomScrollTrigger
            else -> 0f
        }
    }

    private fun coord(place: Int): LayoutCoordinates? = placed.getOrNull(place)?.takeIf { it.isAttached }
    private fun spotOrNull(place: Int): Offset? = coord(place)?.positionInParent()
    private fun topOrNull(place: Int): Float? = coord(place)?.positionInParent()?.y
    private fun bottomOrNull(place: Int): Float? = coord(place)?.let { it.positionInParent().y + it.size.height }
    private fun middleOrNull(place: Int): Float? = coord(place)?.let { it.positionInParent().y + it.size.height / 2f }

    private fun still(at: Offset) = Animatable(at, Offset.VectorConverter)

    private fun Animatable<Offset, AnimationVector2D>.moveTo(target: Offset) {
        if (targetValue != target || value != target) scope.launch { animateTo(target, Move) }
    }

    // Small internal hooks so ReorderTest exercises this exact class.
    internal fun placeForTest(place: Int, coordinates: LayoutCoordinates?) {
        if (place in placed.indices) placed[place] = coordinates
    }

    internal fun outsideForTest(): Float = outside()
    internal val activeAtForTest: Offset get() = at
    internal val activeToForTest: Int get() = to

    private companion object {
        val Raise = spring<Float>(stiffness = Spring.StiffnessMediumLow)
        /** In pixels. */
        val Move = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Offset(0.5f, 0.5f))
        /** Speed for each pixel beyond the edge. */
        const val ScrollPerSecond = 8f
        /** Upper bound on auto-scroll speed (px/s) for steady control. */
        const val MaxScrollPxPerSec = 1800f
    }
}

/** Drags the item at [place]: at once, as its handle, or [afterLongPress], for an item that also takes a tap. */
@Composable
internal fun Modifier.dragsItem(reorder: Reorder, place: Int, afterLongPress: Boolean = false): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentPlace by rememberUpdatedState(place)
    return pointerInput(reorder, afterLongPress) {
        var token = 0
        val onDrag = { change: PointerInputChange, by: Offset ->
            if (reorder.drag(token, by)) {
                change.consume()
            } else {
                token = 0
            }
        }
        val onEnd = {
            val finished = token
            token = 0
            reorder.drop(finished)
        }
        val onCancel = {
            val cancelled = token
            token = 0
            reorder.cancel(cancelled)
        }
        if (afterLongPress) detectDragGesturesAfterLongPress(
            onDragStart = {
                token = reorder.lift(currentPlace)
                if (token != 0) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDragEnd = onEnd,
            onDragCancel = onCancel,
            onDrag = onDrag,
        ) else detectDragGestures(
            onDragStart = { token = reorder.lift(currentPlace) },
            onDragEnd = onEnd,
            onDragCancel = onCancel,
            onDrag = onDrag,
        )
    }
}
