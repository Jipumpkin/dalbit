package com.limelight.ui.glass

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastForEach
import com.limelight.ui.glass.liquid.DampedDragAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Where a list scrolls, a finger rests this long on an item before the highlight comes: a shorter one scrolls. */
private const val RestMillis = 200L
/** How far the highlight leans to a finger that slides over the item it is on, as a part of the way to the next one. */
private const val Lean = 0.08f
/** This close to its item, as a part of the way between two, the highlight has arrived. */
private const val Near = 0.03f

/** The item nearest to [at], or -1. [slots] has where each one starts and how long it is. */
internal fun nearestSlot(at: Float, slots: Map<Int, Pair<Float, Float>>): Int =
    slots.minByOrNull { (_, slot) -> maxOf(slot.first - at, at - slot.first - slot.second, 0f) }?.key ?: -1

/** Where the highlight is for a finger that slides at [at]: on the nearest item, leaning a little to the finger. */
internal fun markAt(at: Float, slots: Map<Int, Pair<Float, Float>>): Float {
    val item = nearestSlot(at, slots)
    val (start, length) = slots[item] ?: return 0f
    val half = (length / 2f).coerceAtLeast(1f)
    return item + ((at - start - half) / half).fastCoerceIn(-1f, 1f) * Lean
}

/**
 * The glass highlight on one of several items, and the finger that moves it ([CapsuleBar], [GlassMarkColumn]). It comes to
 * the item nearest to the finger as soon as that is down, and stays with it until it is let go (user, 2026-12-24). Only
 * then the item opens, and not before the highlight is there: what opens can take a long frame, which would show in it.
 */
@Stable
internal class GlassMark(
    private val scope: CoroutineScope, count: Int, marked: Int,
    /** Where each item starts and how long it is. */
    private val slots: Map<Int, Pair<Float, Float>>,
    initialScale: Float, pressedScale: Float,
    private val current: () -> Int,
    private val selectable: (Int) -> Boolean = { true },
    private val onOpen: (Int) -> Unit,
) {
    /** Its value is the place among the items, with fractions between two. */
    val motion = DampedDragAnimation(
        scope, marked.toFloat(), 0f..(count - 1).coerceAtLeast(1).toFloat(), visibilityThreshold = 0.001f,
        initialScale = initialScale, pressedScale = pressedScale,
    )
    private var item = marked
    /** A tap on the item that is open already. */
    private var again = false
    private var opening: Job? = null
    /** True while a finger is holding or dragging this highlight. */
    var active = false
        private set

    private fun activeSlots(): Map<Int, Pair<Float, Float>> = slots.filterKeys(selectable)

    fun down(at: Float) {
        opening?.cancel()
        val target = nearestSlot(at, activeSlots())
        if (target < 0) return
        active = true
        item = target
        again = item == current() && motion.targetValue == item.toFloat()
        motion.press()
        motion.updateValue(item.toFloat())
    }

    fun slide(at: Float) {
        val visible = activeSlots()
        val target = nearestSlot(at, visible)
        if (target < 0) return
        again = false
        item = target
        motion.updateValue(markAt(at, visible))
    }

    fun up() {
        active = false
        if (!selectable(item)) cancel()
        else if (again || item != current()) open(item)
        else motion.animateToValue(item.toFloat())
    }

    /** Goes back to the item that is open. */
    fun cancel() {
        active = false
        motion.animateToValue(current().coerceAtLeast(0).toFloat())
    }

    /** Goes to [item] and opens it there. */
    fun open(item: Int) {
        if (!selectable(item)) {
            cancel()
            return
        }
        opening?.cancel()
        opening = scope.launch {
            motion.press()
            motion.updateValue(item.toFloat())
            snapshotFlow { motion.value }.first { abs(it - item) < Near }
            if (selectable(item)) onOpen(item)
            steadyFrames()
            motion.release()
        }
    }

    /** Another item was opened from elsewhere. */
    fun follow(marked: Int) {
        if (!active && marked >= 0 && motion.targetValue != marked.toFloat()) motion.animateToValue(marked.toFloat())
    }
}

/**
 * The finger on all the items of a [GlassMark]. It gets the touches before them, so they need no gesture of their own, only
 * a click for the keyboard and TalkBack.
 * @param place where a position is along the items.
 * @param scrolls a finger that moves on from there scrolls the list, unless it rests first.
 * @param enabled false while another control owns the gesture, so simultaneous touches do not fight.
 * @param onActive called when a finger begins or ends holding this highlight.
 * @param onSlide where the finger is while it slides, and null when it is gone.
 */
internal fun Modifier.marks(
    mark: GlassMark, place: (Offset) -> Float, scrolls: (Offset) -> Boolean = { false },
    enabled: () -> Boolean = { true }, onActive: (Boolean) -> Unit = {}, onSlide: (Offset?) -> Unit,
): Modifier = pointerInput(mark) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!enabled()) {
            down.consume()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.fastFirstOrNull { it.id == down.id }
                event.changes.fastForEach { it.consume() }
                if (change == null || !change.pressed) break
            }
            return@awaitEachGesture
        }
        if (scrolls(down.position)) {
            if (!rests(down)) return@awaitEachGesture
            if (!enabled()) return@awaitEachGesture
        } else down.consume()
        onActive(true)
        mark.down(place(down.position))
        var letGo = false
        var slides = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.fastFirstOrNull { it.id == down.id }
                // Taken by the system
                if (change == null || change.isConsumed) break
                event.changes.fastForEach { it.consume() }
                if (change.changedToUpIgnoreConsumed()) {
                    letGo = true
                    break
                }
                slides = slides || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                if (slides) {
                    mark.slide(place(change.position))
                    onSlide(change.position)
                }
            }
        } finally {
            onSlide(null)
            onActive(false)
            if (letGo) mark.up() else mark.cancel()
        }
    }
}

/** False when it is let go or moves on before [RestMillis]. */
private suspend fun AwaitPointerEventScope.rests(down: PointerInputChange): Boolean = withTimeoutOrNull(RestMillis) {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.fastFirstOrNull { it.id == down.id }
        if (change == null || !change.pressed || change.isConsumed) break
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
    }
} == null
