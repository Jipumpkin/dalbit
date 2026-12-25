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

    /** The same springs for what goes along with it. */
    fun spring(open: Boolean): SpringSpec<Float> {
        val turns = 2 * Math.PI / if (open) OpenResponse else ShutResponse
        return spring((if (open) OpenDamping else ShutDamping).toFloat(), (turns * turns).toFloat(), 0.001f)
    }
}

/**
 * The one piece of glass that is a button, a menu, or on its way. [r] is the radius of its corners, [smooth] how much of a squircle
 * they are. [size]: how large the text of the menu is, which hangs at the top left corner; [ink] how much of it is there, [haze] how
 * blurred it is in dp. [own] and [ownHaze] are the same for the icon of the button, in the middle. [body]: 0 is the glass of a
 * button, 1 that of a menu. [glow]: how much white is over it.
 */
internal class MenuShape(
    val box: Rect, val r: Float, val smooth: Float, val size: Float, val ink: Float, val haze: Float, val body: Float, val glow: Float,
    val own: Float, val ownHaze: Float,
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

/** A menu that grows out of its button and goes back into it. Only numbers. It can turn round at any time. */
internal class MenuMotion {
    var open = false
        private set
    /** How far it is out, and how fast it goes. */
    private var p = 0.0
    private var speed = 0.0
    private var ink = 0.0
    private var sharp = 0.0
    private var body = 0.0
    private var glow = 0.0

    private val end get() = if (open) 1.0 else 0.0
    val still: Boolean get() = p == end && speed == 0.0 && ink == end && sharp == end && body == end && glow == 0.0

    /** How far it is out. */
    val far: Float get() = p.toFloat()
    /** How far it has left the button, and what is behind that. */
    val away: Float get() = part(0.0, 0.22).toFloat()
    /** How much there is of the empty button that stays where it was. Not under a menu that is out: its rounder corner would show beyond the menu's. */
    val under: Float get() = (part(0.0, 0.22) * (1 - part(0.8, 1.0))).toFloat()

    fun turn(open: Boolean) { this.open = open }

    /** At rest at once. */
    fun settle() {
        p = end; speed = 0.0; ink = end; sharp = end; body = end; glow = 0.0
    }

    /** Goes on by [t] seconds. */
    fun step(t: Double) {
        spring(t, if (open) MenuFeel.OpenResponse else MenuFeel.ShutResponse, if (open) MenuFeel.OpenDamping else MenuFeel.ShutDamping)
        // The text comes in the middle of the way, blurred, and goes first of all
        ink = chase(ink, if (open) part(0.42, 0.62) else 0.0, (if (open) 14 else 24) * t)
        sharp = chase(sharp, if (open) part(0.55, 0.94) else 0.0, (if (open) 14 else 24) * t)
        body = chase(body, if (open) part(0.12, 0.66) else part(0.0, 0.24), 14 * t)
        glow = chase(glow, if (open) MenuFeel.Flash * (1 - part(0.04, 0.66)) else 0.0, 22 * t)
    }

    /** Solved, so the length of a frame does not matter. */
    private fun spring(t: Double, response: Double, damping: Double) {
        val w = 2 * Math.PI / response
        val q = w * sqrt(1 - damping * damping)
        val d = p - end
        val e = exp(-damping * w * t)
        val c = cos(q * t)
        val s = sin(q * t)
        p = end + e * (d * c + (speed + damping * w * d) / q * s)
        speed = e * (speed * c - (damping * w * speed + w * w * d) / q * s)
        if (abs(p - end) < 0.0008 && abs(speed) < 0.02) { p = end; speed = 0.0 }
    }

    /**
     * What there is to draw. [button] is the button at rest and [pressed] as large as it is just now, [corner] the radius of the
     * menu's corners, [light] how much a finger lights the button up. [unit]: pixels to a dp.
     */
    fun shape(button: Rect, pressed: Rect, menu: Rect, corner: Float, unit: Float = 1f, light: Float = 0f): MenuShape {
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
        return MenuShape(
            box = Rect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()),
            r = minOf(mix(pressed.height / 2, corner, round), w / 2, h / 2).toFloat(),
            smooth = round.toFloat(),
            size = (if (p >= 1) p else 1 - (1 - p.coerceAtLeast(0.0)).pow(1.7)).toFloat(),
            ink = ink.toFloat(), haze = (MenuFeel.Haze * (1 - sharp) * unit).toFloat(),
            body = body.toFloat(), glow = maxOf(glow, own * light).toFloat(),
            own = own.toFloat(), ownHaze = (MenuFeel.FaceHaze * part(0.0, 0.16) * unit).toFloat(),
        )
    }

    private fun part(from: Double, to: Double): Double = ((p - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    private fun mix(a: Float, b: Float, t: Double): Double = a + (b - a) * t

    /** Goes after [to], by no more than [most]: so nothing jumps when it turns round. */
    private fun chase(v: Double, to: Double, most: Double): Double = v + (to - v).coerceIn(-most, most)
}
