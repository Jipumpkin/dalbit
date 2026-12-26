// No reference: nothing in Kyant's catalog or DELOS-STREAM turns a button into a menu. This is ui-prototype/menu/sim.js with what the
// user picked there (2026-12-25): over the button, as fast as Apple's, with a weaker flash. The times and the springs were measured
// in Apple's own video (docs/ui/애플-글래스-분석.md 3.2).
package com.limelight.ui.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** What is only a matter of taste. */
internal object MenuFeel {
    /** Apple's: a response in seconds and a damping. It goes a hundredth too far and comes back. */
    const val OpenResponse = 0.39
    const val OpenDamping = 0.82
    const val ShutResponse = 0.33
    const val ShutDamping = 0.79
    /** How white it gets as it leaves the button. Apple's is about .62. */
    const val Flash = 0.28
    /** How far the text of the menu and the icon of the button are blurred at most, in dp. */
    const val Haze = 6.0
    const val FaceHaze = 5.0
    /** How far a menu stays from the edges, in dp. */
    const val Margin = 24
    /** How long a menu, a window or another page takes no press after it has come, in ms: Android's own time for a double tap. */
    const val Deaf = 300
    /** The same for what asks before something is lost: its red button may be where the first tap was. */
    const val WaryDeaf = 500
    /** When what is in it changes: how long the old text takes to go, when the new one starts to come and how long that takes, in seconds. */
    const val Gone = 0.08
    const val Comes = 0.10
    const val Coming = 0.16
    /** How long it takes to go where it is, when there is no button to go back to. */
    const val Melts = 0.20

    /** The same springs for what goes along with it. */
    fun spring(open: Boolean): SpringSpec<Float> {
        val turns = 2 * Math.PI / if (open) OpenResponse else ShutResponse
        return spring((if (open) OpenDamping else ShutDamping).toFloat(), (turns * turns).toFloat(), 0.001f)
    }
}

/**
 * The one piece of glass that is a button, a menu, or on its way. [r] is the radius of its corners, [smooth] how much of a squircle
 * they are over the stream, where the buttons are circles; elsewhere they are one all the way. [size]: how large the text of the menu is, which hangs at the top left corner; [ink] how much of it is there, [haze] how
 * blurred it is in dp. [own] and [ownHaze] are the same for the icon of the button, in the middle. [body]: 0 is the glass of a
 * button, 1 that of a menu. [glow]: how much white is over it. [gone] and [goneHaze]: the same as [ink] and [haze] for the text that was
 * there before. [ask]: 0 is as dark behind the text as for a menu, 1 as for a question. [there]: how much there is of all of it.
 */
internal class MenuShape(
    val box: Rect, val r: Float, val smooth: Float, val size: Float, val ink: Float, val haze: Float, val body: Float, val glow: Float,
    val own: Float, val ownHaze: Float, val gone: Float = 0f, val goneHaze: Float = 0f, val ask: Float = 0f, val there: Float = 1f,
)

/** Where a menu covers the button it comes from: corner on corner, to the side that has room, [margin] from the edges of [room]. */
internal fun overButton(button: Rect, menu: Size, room: Size, margin: Float): Offset {
    val x = if (button.left + menu.width <= room.width - margin) button.left else button.right - menu.width
    val y = if (button.top + menu.height <= room.height - margin) button.top else button.bottom - menu.height
    return Offset(
        x.coerceAtMost(room.width - margin - menu.width).coerceAtLeast(margin),
        y.coerceAtMost(room.height - margin - menu.height).coerceAtLeast(margin),
    )
}

/**
 * A menu that grows out of its button and goes back into it, or into other content on its way. Only numbers. It can turn round at
 * any time.
 */
internal class MenuMotion {
    var open = false
        private set
    /** How far it is out. */
    private val out = Swing(0.0008, 0.02)
    private val p get() = out.x
    /** How far its edges are from where they are to be. */
    private val edges = List(4) { Swing(0.05, 1.25) }
    private var ink = 0.0
    private var sharp = 0.0
    private var body = 0.0
    private var glow = 0.0
    private var gone = 0.0
    /** The text came into a glass that was there, and still waits for this long. */
    private var second = false
    private var wait = 0.0
    /** It goes where it is. */
    private var melts = false
    private var there = 1.0
    /** Its text asks something. */
    var asks = false
    private var ask = 0.0

    /** How much of its way back a finger holds it. */
    private var pulled = 0.0
    /** The text is as small as the glass, which else would cut it off for as long as the finger stays. */
    private var snug = 0.0
    private val end get() = if (open) 1 - pulled else if (melts) 1.0 else 0.0
    private val stay get() = open || melts
    private val here get() = stay && wait == 0.0
    private val inkTo get() = if (here) part(0.42, 0.62) else 0.0
    // What a finger holds can still be read
    private val sharpTo get() = if (here && pulled > 0) 1.0 else if (here) part(0.55, 0.94) else 0.0
    private val bodyTo get() = if (stay) part(0.12, 0.66) else part(0.0, 0.24)
    private val stays get() = if (melts) 0.0 else 1.0
    val still: Boolean
        get() = out.still(end) && edges.all { it.still(0.0) } && wait == 0.0 && ink == inkTo && sharp == sharpTo && body == bodyTo && glow == glowTo && gone == 0.0 &&
            there == stays && (!open || ask == asked)
    private val glowTo get() = if (open) MenuFeel.Flash * (1 - part(0.04, 0.66)) else 0.0
    private val asked get() = if (asks) 1.0 else 0.0
    /** Nothing of it has been seen yet. */
    val unseen: Boolean get() = p == 0.0

    /** How far it is out. */
    val far: Float get() = p.toFloat()
    /** How far it has left the button, and what is behind that. */
    val away: Float get() = part(0.0, 0.22).toFloat()
    /** How much there is of the empty button that stays where it was. Not under a menu that is out: its rounder corner would show beyond the menu's. */
    val under: Float get() = (part(0.0, 0.22) * (1 - part(0.8, 1.0))).toFloat()

    /** @param melts for the way out: there is no button any more */
    fun turn(open: Boolean, melts: Boolean = false) {
        this.open = open
        pulled = 0.0
        this.melts = melts && !open && !unseen
        if (unseen) ask = asked
    }

    /** At rest at once. */
    fun settle() {
        out.rest(end)
        fits()
        gone = 0.0; second = false; wait = 0.0; snug = 0.0
        ink = inkTo; sharp = sharpTo; body = bodyTo; glow = glowTo
        there = stays; ask = asked
    }

    /** See [WindowMotion.pull]. */
    fun pull(by: Float) {
        if (!open) return
        pulled = WindowFeel.Pull * by
        // At rest it makes no difference
        if (out.still(1.0)) snug = 1.0
    }

    /** It has gone where it was: the next time it comes out of its button again. */
    fun again() {
        melts = false
        settle()
    }

    /** It is to be at [to] now, no more at [from]. The glass stays where it is, and goes there. */
    fun moved(from: Rect, to: Rect) {
        edges[0].x += from.left - to.left
        edges[1].x += from.top - to.top
        edges[2].x += from.right - to.right
        edges[3].x += from.bottom - to.bottom
    }

    /** It is where it is to be at once. */
    fun fits() = edges.forEach { it.rest(0.0) }

    val moves: Boolean get() = edges.any { !it.still(0.0) }

    /** Other content takes the place of what is in it. */
    fun swap() {
        gone = ink
        ink = 0.0
        sharp = 0.0
        second = true
        wait = MenuFeel.Comes
    }

    /** Goes on by [t] seconds. */
    fun step(t: Double) {
        val response = if (open) MenuFeel.OpenResponse else MenuFeel.ShutResponse
        val damping = if (open) MenuFeel.OpenDamping else MenuFeel.ShutDamping
        if (pulled > 0) out.step(t, end, WindowFeel.PullResponse, 0.95) else out.step(t, end, response, damping)
        for (edge in edges) edge.step(t, 0.0, response, damping)
        // The text comes in the middle of the way, blurred, and goes first of all
        val pace = if (!stay) 24.0 else if (second) 1 / MenuFeel.Coming else 14.0
        ink = chase(ink, inkTo, pace * t)
        sharp = chase(sharp, sharpTo, pace * t)
        gone = chase(gone, 0.0, t / MenuFeel.Gone)
        if (!open) snug = chase(snug, 0.0, 10 * t)
        wait = maxOf(0.0, wait - t)
        if (wait < 1e-9) wait = 0.0
        if (sharp == 1.0) second = false
        body = chase(body, bodyTo, 14 * t)
        glow = chase(glow, glowTo, 22 * t)
        there = chase(there, stays, t / MenuFeel.Melts)
        // As the glass gets back to its button it does not matter any more
        if (open) ask = chase(ask, asked, 6 * t)
    }

    /**
     * What there is to draw. [button] is the button at rest and [pressed] as large as it is just now, [place] where the menu is to
     * be, [corner] the radius of its corners, [light] how much a finger lights the button up. [unit]: pixels to a dp.
     */
    fun shape(button: Rect, pressed: Rect, place: Rect, corner: Float, unit: Float = 1f, light: Float = 0f): MenuShape {
        val (l, t, r, b) = edges
        val menu = Rect(place.left + l.x.toFloat(), place.top + t.x.toFloat(), place.right + r.x.toFloat(), place.bottom + b.x.toFloat())
        // The same point of both stays the same point on the way
        val atX = ((button.center.x - menu.left) / menu.width).coerceIn(0f, 1f).toDouble()
        val atY = ((button.center.y - menu.top) / menu.height).coerceIn(0f, 1f).toDouble()
        // It is as square as it can be on the way: at .4 it is as wide as high. A high menu gets higher first, a low one grows evenly
        val square = mix(button.height, menu.height, 0.4).coerceIn(minOf(button.width, menu.width).toDouble(), menu.width.toDouble())
        val late = (ln(((square - button.width) / maxOf(1f, menu.width - button.width)).coerceAtLeast(0.001)) / ln(0.4)).coerceIn(1.0, 3.0)
        var w = mix(pressed.width, menu.width, if (p < 0) p else p.pow(late))
        val h = mix(pressed.height, menu.height, p)
        // A long button draws itself together a little
        if (button.width > button.height * 1.5f) w -= 0.13 * button.width * part(0.0, 0.18) * (1 - part(0.35, 0.6))
        val lift = 0.3 * button.height * part(0.0, 0.12) * (1 - part(0.3, 0.95)) * if (atY > 0.5) -1 else 1
        val x = mix(pressed.left + atX.toFloat() * pressed.width, menu.left + atX.toFloat() * menu.width, p) - atX * w
        val y = mix(pressed.top + atY.toFloat() * pressed.height, menu.top + atY.toFloat() * menu.height, p) - atY * h + lift
        val round = part(0.0, 0.25)
        val own = 1 - part(0.03, 0.2)
        val size = (if (p >= 1) p else 1 - (1 - p.coerceAtLeast(0.0)).pow(1.7)).toFloat()
        return MenuShape(
            box = Rect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()),
            r = minOf(mix(pressed.height / 2, corner, round), w / 2, h / 2).toFloat(),
            smooth = round.toFloat(),
            size = size + (minOf(w / menu.width, h / menu.height).toFloat() - size) * snug.toFloat(),
            ink = ink.toFloat(), haze = (MenuFeel.Haze * (1 - sharp) * unit).toFloat(),
            body = body.toFloat(), glow = maxOf(glow, own * light).toFloat(),
            own = own.toFloat(), ownHaze = (MenuFeel.FaceHaze * part(0.0, 0.16) * unit).toFloat(),
            gone = gone.toFloat(), goneHaze = (MenuFeel.Haze * (1 - gone) * unit).toFloat(), ask = ask.toFloat(),
            there = (there * there * (3 - 2 * there)).toFloat(),
        )
    }

    private fun part(from: Double, to: Double): Double = ((p - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    private fun mix(a: Float, b: Float, t: Double): Double = a + (b - a) * t

    /** Goes after [to], by no more than [most]: so nothing jumps when it turns round. */
    private fun chase(v: Double, to: Double, most: Double): Double = v + (to - v).coerceIn(-most, most)

    /** A spring that swings. It is there when it is as close as [near] and no faster than [slow]. */
    private class Swing(private val near: Double, private val slow: Double) {
        var x = 0.0
        private var speed = 0.0

        fun still(end: Double) = x == end && speed == 0.0
        fun rest(end: Double) { x = end; speed = 0.0 }

        /** Solved, so the length of a frame does not matter. */
        fun step(t: Double, end: Double, response: Double, damping: Double) {
            if (still(end)) return
            val w = 2 * Math.PI / response
            val q = w * sqrt(1 - damping * damping)
            val d = x - end
            val e = exp(-damping * w * t)
            val c = cos(q * t)
            val s = sin(q * t)
            x = end + e * (d * c + (speed + damping * w * d) / q * s)
            speed = e * (speed * c - (damping * w * speed + w * w * d) / q * s)
            if (abs(x - end) < near && abs(speed) < slow) rest(end)
        }
    }
}
