// No reference: nothing in Kyant's catalog or DELOS-STREAM lets glass gather. This is ui-prototype/window/sim.js, "맺히기" at the size
// it stays, as fast as Apple's. The times were measured in Apple's own video (docs/ui/애플-글래스-분석.md 3.5).
package com.limelight.ui.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/** What is only a matter of taste. */
internal object WindowFeel {
    /** Responses in seconds. Nothing of a window bounces. */
    const val OpenResponse = 0.50
    const val ShutResponse = 0.36
    /** For a window whose content gets larger or smaller. */
    const val ResizeResponse = 0.34
    /** For a window or a menu that a back swipe pulls at. */
    const val PullResponse = 0.10
    /** How much of its way back a swipe can take it before the finger lets go. */
    const val Pull = 0.30
    /** How far the text is blurred at most, in dp. */
    const val Haze = 6.0

    /** The same springs for what goes along with it. */
    fun spring(open: Boolean): SpringSpec<Float> = calmSpring((if (open) OpenResponse else ShutResponse).toFloat())
}

/**
 * What a window looks like just now. [edge]: how much there is of its rim and of the lens, which come first. [body]: how far its
 * glass blurs, darkens and is filled, and how much of its shadow there is. [ink]: how much of the text is there, [haze] how blurred
 * that is in pixels. [gone] and [goneHaze] are the same for the text that was there before. [more]: how much larger than its content
 * it is, and [rounder] how much more the radius of its corners. [low]: how far below its place its last row is. [there] is for where nothing can be blurred: how much there is of
 * the whole window.
 */
internal class WindowShape(
    val edge: Float, val body: Float, val ink: Float, val haze: Float, val gone: Float, val goneHaze: Float, val more: Size,
    val rounder: Float, val low: Float, val there: Float,
)

/** A window that gathers in its place, gets another size or other content, and goes. Only numbers. It can turn round at any time. */
internal class WindowMotion {
    var open = false
        private set
    /** How far it is out, and how much wider and higher than its content. */
    private val out = Calm(0.0008)
    private val wide = Calm()
    private val high = Calm()
    private val round = Calm()
    private val low = Calm()
    /** What goes to another place in it by itself. */
    private val slides = ArrayList<Calm>()
    private var ink = 0.0
    private var sharp = 0.0
    private var gone = 0.0
    /** The text came into a window that was there, which then had this much further to go to its new size. */
    private var second = false
    private var far = Size.Zero

    /** How much of its way back a finger holds it. */
    private var pulled = 0.0
    private val end get() = if (open) 1 - pulled else 0.0
    private val comes get() = open && gone < 0.3
    private val sized get() = if (second) 1 - maxOf(left(wide, far.width), left(high, far.height)) else 1.0
    private val inkTo get() = if (comes) minOf(part(out.x, 0.22, 0.62), part(sized, 0.6, 0.95)) else 0.0
    // What a finger holds can still be read
    private val sharpTo get() = if (comes && pulled > 0) 1.0 else if (comes) minOf(part(out.x, 0.40, 0.90), part(sized, 0.75, 1.0)) else 0.0
    val still: Boolean
        get() = out.still && wide.still && high.still && round.still && low.still && slides.all { it.still } &&
            ink == inkTo && sharp == sharpTo && gone == 0.0
    /** Nothing of it has been seen yet. */
    val unseen: Boolean get() = out.x == 0.0
    val more: Size get() = Size(wide.x.toFloat(), high.x.toFloat())

    fun turn(open: Boolean) {
        this.open = open
        pulled = 0.0
        out.to = end
        // Nobody sees the last of it, and what comes after takes a while: that is not to fall together with the end of the dim
        out.near = if (open) 0.0008 else 0.01
    }

    /** A back swipe has come this far, from 0 to 1: it goes a little of the way it would go, and stays there while the finger does. */
    fun pull(by: Float) {
        if (!open) return
        pulled = WindowFeel.Pull * by
        out.to = end
    }

    /**
     * Its content is smaller by this now, and has corners with a radius that is less by [corner]. The window stays as it was, and
     * goes after it. The last row stays at the lower edge, but not that of [other] content: it would lie over what is above it.
     */
    fun resized(width: Int, height: Int, corner: Float = 0f, other: Boolean = false) {
        wide.x += width
        high.x += height
        round.x += corner
        if (other) {
            low.settle()
            far = more
        } else low.x += height
    }

    fun slide() = Calm().also { slides += it }

    fun forget(slide: Calm) { slides -= slide }

    /** It has the size of its content at once. */
    fun fits() {
        wide.settle()
        high.settle()
        round.settle()
        low.settle()
        slides.forEach(Calm::settle)
    }

    /** Other content takes the place of what is in it. */
    fun swap() {
        gone = ink
        ink = 0.0
        sharp = 0.0
        second = true
        far = Size.Zero
    }

    /** At rest at once. */
    fun settle() {
        out.settle()
        fits()
        gone = 0.0
        second = false
        ink = inkTo
        sharp = sharpTo
    }

    /** Goes on by [t] seconds. */
    fun step(t: Double) {
        out.step(t, if (pulled > 0) WindowFeel.PullResponse else if (open) WindowFeel.OpenResponse else WindowFeel.ShutResponse)
        wide.step(t, WindowFeel.ResizeResponse)
        high.step(t, WindowFeel.ResizeResponse)
        round.step(t, WindowFeel.ResizeResponse)
        low.step(t, WindowFeel.ResizeResponse)
        for (slide in slides) slide.step(t, WindowFeel.ResizeResponse)
        // The text comes blurred when the glass is half there, and goes first of all
        gone = chase(gone, 0.0, 16 * t)
        // In a window that is there already it waits for that to have its size: it would be cut off at the sides
        ink = chase(ink, inkTo, (if (open) 14 else 16) * t)
        sharp = chase(sharp, sharpTo, (if (open) 14 else 16) * t)
        if (sharp == 1.0) second = false
    }

    /** @param unit pixels to a dp */
    fun shape(unit: Float = 1f): WindowShape {
        val p = out.x.coerceIn(0.0, 1.0)
        return WindowShape(
            edge = part(out.x, 0.0, 0.22).toFloat(), body = p.pow(1.35).toFloat(),
            ink = ink.toFloat(), haze = (WindowFeel.Haze * (1 - sharp) * unit).toFloat(),
            gone = gone.toFloat(), goneHaze = (WindowFeel.Haze * (1 - gone) * unit).toFloat(),
            more = more, rounder = round.x.toFloat(), low = low.x.toFloat(), there = part(out.x, 0.0, 0.5).toFloat(),
        )
    }

    private fun part(p: Double, from: Double, to: Double): Double = ((p - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    /** How much of its way [size] still has to go. */
    private fun left(size: Calm, far: Float): Double = if (abs(far) < 1f) 0.0 else abs(size.x / far)

    /** Goes after [to], by no more than [most]: so nothing jumps when it turns round. */
    private fun chase(v: Double, to: Double, most: Double): Double = v + (to - v).coerceIn(-most, most)

    /** A spring that does not bounce. It is there when it is as close as [near]. */
    class Calm(var near: Double = 0.05) {
        var x = 0.0
        var to = 0.0
        private var speed = 0.0
        val still get() = x == to && speed == 0.0

        fun settle() { x = to; speed = 0.0 }

        /** Solved, so the length of a frame does not matter. */
        fun step(t: Double, response: Double) {
            val w = 2 * Math.PI / response
            val d = x - to
            val e = exp(-w * t)
            val k = speed + w * d
            x = to + e * (d + k * t)
            speed = e * (speed - w * k * t)
            if (abs(x - to) < near && abs(speed) < near * 25) settle()
        }
    }
}
