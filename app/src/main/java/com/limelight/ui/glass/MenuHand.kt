// No reference: nothing in Kyant's catalog or DELOS-STREAM chooses in a menu with a finger that is still down. This is
// ui-prototype/press/sim.js (Flex, Mark), which the user approved on 2026-12-28. Its numbers are measured from a menu of iOS 26 that
// the user had recorded (docs/ui/애플-글래스-분석.md 3.7).
package com.limelight.ui.glass

import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import com.limelight.ui.glass.liquid.InteractiveHighlight
import kotlin.math.abs
import kotlin.math.exp

/** What the user chose for a finger on a menu, and what was measured. Lengths in dp, times in seconds. */
internal object HandFeel {
    /** How long a button is held until it is a menu, with the finger still down. */
    const val Hold = 0.18
    /** How far the glass gives way to a moving finger: 1 is as far as on an iPhone. */
    const val Flex = 0.7
    /** After it has opened under a finger, that has to go this far before it chooses: letting go at once leaves the menu there. */
    const val Moved = 10f
    /** The row under the finger. */
    const val Mark = 0.14f
    /** The light around it, over all of the menu. */
    const val Light = 0.10f
    const val Reach = 260f
}

/**
 * Glass goes with the way a finger moves, not with where it is: down makes the menu lower, longer and narrower. When the finger has
 * been still for a tenth of a second it goes back.
 */
internal class MenuFlex {
    private val x = Swing(0.002, 0.02)
    private val y = Swing(0.002, 0.02)
    private var pullX = 0.0
    private var pullY = 0.0
    private var idle = Rest

    val still: Boolean get() = idle >= Rest && x.still(0.0) && y.still(0.0)

    /** By this many dp. */
    fun move(dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        pullX = (pullX + dx).coerceIn(-Span, Span)
        pullY = (pullY + dy).coerceIn(-Span, Span)
        idle = 0.0
        x.go(Goes, 0.0)
        y.go(Goes, 0.0)
    }

    fun step(t: Double) {
        val was = idle
        idle += t
        if (was < Rest && idle >= Rest) {
            pullX = 0.0
            pullY = 0.0
            x.go(Comes, 0.0)
            y.go(Comes, 0.0)
        }
        x.step(t, pullX / Span)
        y.step(t, pullY / Span)
    }

    fun rest() {
        pullX = 0.0; pullY = 0.0; idle = Rest
        x.rest(0.0); y.rest(0.0)
    }

    /** What becomes of [box], whose [right] or left side stays where it is. [much]: 0 is nothing. [unit]: pixels to a dp. */
    fun of(box: Rect, right: Boolean, much: Double, unit: Float): Rect {
        val fx = x.x * much
        val fy = y.x * much
        if (fx == 0.0 && fy == 0.0) return box
        val w = box.width * (1 - 0.043 * fy + 0.004 * abs(fx))
        val h = box.height * (1 + 0.017 * fy - 0.003 * abs(fx))
        val left = box.left + (if (right) box.width - w else 0.0) + 3 * fx * unit
        val top = box.top + 7 * fy * unit
        return Rect(left.toFloat(), top.toFloat(), (left + w).toFloat(), (top + h).toFloat())
    }

    private companion object {
        const val Span = 150.0
        const val Rest = 0.1
        val Goes = Way(0.0, 0.28, 0.95)
        val Comes = Way(0.0, 0.36, 0.95)
    }
}

/** The light on the row under the finger. It slides from row to row, and where there is nothing to choose it fades. */
internal class MenuMark {
    private val y = Swing()
    private val h = Swing()
    private val a = Swing(0.004, 0.05)
    private var yTo = 0.0
    private var hTo = 0.0
    private var aTo = 0.0

    val still: Boolean get() = y.still(yTo) && h.still(hTo) && a.still(aTo)
    val top: Float get() = y.x.toFloat()
    val high: Float get() = h.x.toFloat()
    /** How much there is of it. */
    val there: Float get() = a.x.coerceIn(0.0, 1.0).toFloat()

    fun to(row: Rect?) {
        val to = if (row != null) 1.0 else 0.0
        if (to != aTo) {
            aTo = to
            a.go(if (row != null) Comes else Goes, 0.0)
        }
        if (row == null || row.top.toDouble() == yTo && row.height.toDouble() == hTo) return
        yTo = row.top.toDouble()
        hTo = row.height.toDouble()
        if (a.x < 0.05) { y.rest(yTo); h.rest(hTo) } else { y.go(Slides, 0.0); h.go(Grows, 0.0) }
    }

    fun step(t: Double) {
        y.step(t, yTo)
        h.step(t, hTo)
        a.step(t, aTo)
    }

    /** It is where it is to be at once. */
    fun settle() { y.rest(yTo); h.rest(hTo); a.rest(aTo) }

    fun rest() { aTo = 0.0; settle() }

    private companion object {
        val Slides = Way(0.0, 0.20, 0.85)
        val Grows = Way(0.0, 0.20, 0.95)
        // As good as without a swing, which the spring cannot do
        val Comes = Way(0.0, 0.14, 0.999)
        val Goes = Way(0.0, 0.25, 0.999)
    }
}

/** Something to choose in a menu. */
internal class MenuRow {
    var at: LayoutCoordinates? = null
    var choose: () -> Unit = {}
}

/** In a menu that comes out of a button: takes the touches of its rows. */
internal val LocalMenuHand = staticCompositionLocalOf<MenuHand?> { null }

/**
 * The finger on a menu that comes out of a button. It may be there since before there was a menu, when it still holds the button. All
 * places are in the layout of the menu, which does not move with the glass.
 */
internal class MenuHand {
    val flex = MenuFlex()
    val mark = MenuMark()
    private val rows = mutableListOf<MenuRow>()

    /** Where the menu is in the root when it is out, and how many pixels a dp is. */
    private var place = Rect.Zero
    private var unit = 1f
    /** The menu is there, or on its way. */
    private var open = false
    /** Something has to be drawn anew. */
    var wake: () -> Unit = {}
    /** The layout of the menu. */
    var area: LayoutCoordinates? = null
    /** It has more than fits: a finger on it scrolls. */
    var scrolls: () -> Boolean = { false }

    /** In the root. */
    private var at = Offset.Zero
    private var from = Offset.Zero
    private var held = false
    /** It has gone far enough to choose. */
    private var armed = false
    private var light = 0.0
    /** Something was chosen this long ago. */
    private var chosen = -1.0

    val still: Boolean get() = flex.still && mark.still && light == (if (held) 1.0 else 0.0) && chosen < 0

    fun lies(place: Rect, unit: Float) {
        this.place = place
        this.unit = unit
    }

    fun turn(open: Boolean) {
        this.open = open
        if (!open) held = false
    }

    /** The menu is back in its button. A finger may hold that already, for the next time. */
    fun rest() {
        flex.rest()
        mark.rest()
        light = 0.0
        chosen = -1.0
    }

    /** Where nothing is to move. */
    fun settle() {
        flex.rest()
        if (chosen >= 0) { chosen = -1.0; mark.to(null) }
        mark.settle()
        light = if (held) 1.0 else 0.0
    }

    /** Other content is in the menu now. */
    fun swap() { mark.rest(); chosen = -1.0 }

    /** A finger is down at [root]. [fresh]: the menu comes under it only now. */
    fun down(root: Offset, fresh: Boolean) {
        held = true
        armed = !fresh
        at = root
        from = root
        chosen = -1.0
        show()
        wake()
    }

    fun move(root: Offset) {
        if (!held || root == at) return
        flex.move((root.x - at.x) / unit, (root.y - at.y) / unit)
        at = root
        if ((at - from).getDistance() > HandFeel.Moved * unit) armed = true
        show()
        wake()
    }

    /** It chooses what it is over. Over nothing, or if it has not moved, the menu stays. */
    fun up(root: Offset) {
        if (!held) return
        at = root
        held = false
        val row = if (armed && open) rowAt(at) else null
        if (row == null) mark.to(null) else {
            // It goes with the menu. If that stays it fades
            chosen = 0.0
            row.choose()
        }
        wake()
    }

    fun gone() {
        if (!held) return
        held = false
        mark.to(null)
        wake()
    }

    fun step(t: Double) {
        // The rows may have come only after the finger
        if (held) show()
        flex.step(t)
        mark.step(t)
        val to = if (held) 1.0 else 0.0
        light = to + (light - to) * exp(-12 * t)
        if (abs(light - to) < 0.01) light = to
        if (chosen >= 0) {
            chosen += t
            if (chosen > 0.15) { chosen = -1.0; mark.to(null) }
        }
    }

    private fun show() { mark.to(if (armed && open) rowAt(at)?.let(::boundsOf) else null) }

    /** Whether there is something to choose at [local], in the menu. */
    fun over(local: Offset) = rows.any { boundsOf(it)?.contains(local) == true }

    private fun rowAt(root: Offset) = (root - place.topLeft).let { local -> rows.firstOrNull { boundsOf(it)?.contains(local) == true } }

    private fun boundsOf(row: MenuRow): Rect? {
        val area = area?.takeIf { it.isAttached } ?: return null
        val at = row.at?.takeIf { it.isAttached } ?: return null
        return area.localBoundingBoxOf(at)
    }

    /** On something to choose: the finger is no longer its own, the keyboard and TalkBack are. */
    @Composable
    fun row(choose: () -> Unit): Modifier {
        val now by rememberUpdatedState(choose)
        val row = remember(this) { MenuRow().also { it.choose = { now() } } }
        DisposableEffect(this, row) {
            rows += row
            onDispose { rows -= row }
        }
        return remember(row) { Modifier.onPlaced { row.at = it } }
    }

    /** The light on a row, under the text and as large as that. */
    fun mark(scope: DrawScope) = with(scope) {
        val lit = mark.there
        if (lit <= 0f) return@with
        val inset = GlassShapes.MenuInset.toPx() + 12.dp.toPx() * (1 - lit)
        val r = minOf(mark.high, size.width - 2 * inset) / 2f
        if (r <= 0f) return@with
        paint.shader = null
        paint.color = android.graphics.Color.argb((255 * HandFeel.Mark * lit).toInt(), 255, 255, 255)
        pieces.shape(inset, mark.top, size.width - inset, mark.top + mark.high, r).draw(drawContext.canvas.nativeCanvas, paint)
    }

    /** The light around the finger, on glass that is in [box] of the root just now, with corners of [r]. [much]: 1 is all of it. */
    fun glow(scope: DrawScope, box: Rect, r: Float, much: Float) = with(scope) {
        val a = (255 * HandFeel.Light * light * much).toInt()
        if (a <= 0 || box.width <= 0f || box.height <= 0f) return@with
        fun white(part: Float) = android.graphics.Color.argb((a * part).toInt(), 255, 255, 255)
        paint.color = android.graphics.Color.WHITE
        paint.shader = RadialGradient(
            at.x, at.y, HandFeel.Reach.dp.toPx(), intArrayOf(white(1f), white(0.844f), white(0.5f), white(0.156f), white(0f)),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP,
        )
        pieces.shape(box.left, box.top, box.right, box.bottom, r).draw(drawContext.canvas.nativeCanvas, paint)
        paint.shader = null
    }

    private companion object {
        /** Drawing is for the main thread only. */
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pieces by lazy(LazyThreadSafetyMode.NONE) { SquirclePieces() }
    }
}

/** On the layout of a menu that is out: a finger may go from row to row and chooses where it lets go. */
internal fun Modifier.chooses(hand: MenuHand, origin: () -> Offset): Modifier = pointerInput(hand) {
    awaitEachGesture {
        // Before the rows, which have the keyboard and TalkBack only. What is no row, as the buttons of a question, takes its own
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
        if (hand.scrolls() || !hand.over(down.position)) return@awaitEachGesture
        down.consume()
        hand.down(origin() + down.position, fresh = false)
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                val up = change.changedToUpIgnoreConsumed()
                if (!up && !change.pressed) break
                change.consume()
                val at = origin() + change.position
                if (up) { hand.up(at); break }
                hand.move(at)
            }
        } finally {
            hand.gone()
        }
    }
}

/**
 * On a button that turns into a menu, after all else that takes its touches: held for a moment it opens by itself, and the finger goes
 * on in the menu without being lifted.
 */
@Composable
internal fun Modifier.opensHeld(button: PopupButton, press: InteractiveHighlight, onClick: () -> Unit): Modifier {
    val open by rememberUpdatedState(onClick)
    val here = remember(button) { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { here[0] = it }.pointerInput(button, press) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            var last = down.position
            val over = withTimeoutOrNull((HandFeel.Hold * 1000).toLong()) {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed || change.isConsumed) break
                    last = change.position
                    // A list that starts to scroll takes it after this
                    if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) break
                }
            }
            if (over != null) return@awaitEachGesture
            fun root(at: Offset) = here[0]?.takeIf { it.isAttached }?.localToRoot(at)
            val hand = button.hand
            press.release()
            hand.down(root(last) ?: return@awaitEachGesture, fresh = true)
            open()
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val up = change.changedToUpIgnoreConsumed()
                    // Neither a tap on the button nor a scroll of what it is in
                    change.consume()
                    val at = root(change.position) ?: break
                    if (up) { hand.up(at); break }
                    if (!change.pressed) break
                    hand.move(at)
                }
            } finally {
                hand.gone()
            }
        }
    }
}
