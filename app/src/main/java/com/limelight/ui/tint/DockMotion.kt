// The way of the dock out of its button on the stream and back into it: ui-prototype/menu/sim.js, of which the user picked the values on
// 2026-12-25. The menus of the other screens went the same way until 2026-12-27; they have one of their own now (ui/glass/MenuMotion.kt).
package com.limelight.ui.tint

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The drop that is a button, a dock, or on its way. [r] is the radius of its corners, [ink] how much there is of what is on the dock, [own] of the icon of the button. */
internal class DockShape(val box: Rect, val r: Float, val ink: Float, val own: Float)

/** Only numbers. It can turn round at any time. */
internal class DockMotion {
    var open = false
        private set
    /** How far it is out. */
    private var p = 0.0
    private var speed = 0.0
    private var ink = 0.0
    private val end get() = if (open) 1.0 else 0.0
    private val inkTo get() = if (open) part(0.42, 0.62) else 0.0
    val still: Boolean get() = p == end && speed == 0.0 && ink == inkTo

    val far: Float get() = p.toFloat()
    /** How far it has left the button. */
    val away: Float get() = part(0.0, 0.22).toFloat()

    fun turn(open: Boolean) { this.open = open }

    /** At rest at once. */
    fun settle() {
        p = end
        speed = 0.0
        ink = inkTo
    }

    /** Goes on by [t] seconds. */
    fun step(t: Double) {
        if (p != end || speed != 0.0) swing(t, if (open) 0.39 else 0.33, if (open) 0.82 else 0.79)
        // What is on it comes in the middle of the way, and goes first of all
        ink += (inkTo - ink).coerceIn((if (open) -14 else -24) * t, (if (open) 14 else 24) * t)
    }

    /** Solved, so the length of a frame does not matter. */
    private fun swing(t: Double, response: Double, damping: Double) {
        val w = 2 * Math.PI / response
        val q = w * sqrt(1 - damping * damping)
        val d = p - end
        val v = speed
        val e = exp(-damping * w * t)
        val c = cos(q * t)
        val s = sin(q * t)
        p = end + e * (d * c + (v + damping * w * d) / q * s)
        speed = e * (v * c - (damping * w * v + w * w * d) / q * s)
        if (abs(p - end) < 0.0008 && abs(speed) < 0.02) {
            p = end
            speed = 0.0
        }
    }

    /** [button] is the button at rest and [pressed] as large as it is just now, [menu] where the dock is to be, [corner] the radius of its corners. */
    fun shape(button: Rect, pressed: Rect, menu: Rect, corner: Float): DockShape {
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
        return DockShape(
            box = Rect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()),
            r = minOf(mix(pressed.height / 2, corner, part(0.0, 0.25)), w / 2, h / 2).toFloat(),
            ink = ink.toFloat(), own = (1 - part(0.03, 0.2)).toFloat(),
        )
    }

    private fun part(from: Double, to: Double): Double = TintFeel.part(p, from, to)

    private fun mix(a: Float, b: Float, t: Double): Double = a + (b - a) * t
}
