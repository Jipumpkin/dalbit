// No reference: Kyant's dialog and those of DELOS-STREAM only fade. This is ui-prototype/morph/sim.js, "제자리에서 톡", which the user
// approved on 2026-12-27. The glass gathered slowly before that, and an empty edge of it was left for .2 s when it went.
package com.limelight.ui.glass

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.exp

/** What is only a matter of taste. */
internal object WindowFeel {
    /** How large it is at first, and at last, and how it goes from there. */
    const val From = 0.86
    const val Last = 0.93
    val Open = Way(0.0, 0.30, 0.70)
    val Shut = Way(0.0, 0.24, 0.999)
    /** How long it takes to be there and to be gone, in seconds: all of it at once, so nothing empty is left. */
    const val Shows = 0.09
    const val Hides = 0.13
    /** For a window whose content gets larger or smaller. */
    const val ResizeResponse = 0.34
    /** For a window or a menu that a back swipe pulls at. */
    const val PullResponse = 0.10
    /** How much of its way back a swipe can take it before the finger lets go. */
    const val Pull = 0.30
    /** How far the text is blurred at most, in dp. */
    const val Haze = 6.0

    /** The same for how dark it gets behind it. */
    fun dims(open: Boolean): AnimationSpec<Float> = tween(((if (open) Shows else Hides) * 1000).toInt(), easing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f))
}

/**
 * What a window looks like just now. [there]: how much there is of all of it, and [size] how large it is. [ink]: how much of the text is
 * there, [haze] how blurred that is in pixels. [gone] and [goneHaze] are the same for the text that was there before. [more]: how much
 * larger than its content it is, and [rounder] how much more the radius of its corners. [low]: how far below its place its last row is.
 */
internal class WindowShape(
    val there: Float, val size: Float, val ink: Float, val haze: Float, val gone: Float, val goneHaze: Float, val more: Size,
    val rounder: Float, val low: Float,
) {
    /** It is on its way in or out. */
    val moves: Boolean get() = there < 1f || size != 1f
}

/** A window that pops up in its place, gets another size or other content, and goes. Only numbers. It can turn round at any time. */
internal class WindowMotion {
    var open = false
        private set
    private var there = 0.0
    private val size = Swing(0.0005, 0.0125)
    /** How much wider and higher than its content it is. */
    private val wide = Calm()
    private val high = Calm()
    private val round = Calm()
    private val low = Calm()
    /** What goes to another place in it by itself. */
    private val slides = ArrayList<Calm>()
    private var ink = 1.0
    private var sharp = 1.0
    private var gone = 0.0
    /** The text came into a window that was there, which then had this much further to go to its new size. */
    private var second = false
    private var far = Size.Zero

    /** How much of its way back a finger holds it. */
    private var pulled = 0.0
    private val end get() = 1 - (1 - WindowFeel.Last) * if (open) pulled else 1.0
    private val comes get() = gone < 0.3
    private val sized get() = if (second) 1 - maxOf(left(wide, far.width), left(high, far.height)) else 1.0
    private val inkTo get() = if (comes) part(sized, 0.6, 0.95) else 0.0
    private val sharpTo get() = if (comes) part(sized, 0.75, 1.0) else 0.0
    val still: Boolean
        get() = if (!open && unseen) true else there == 1.0 && open && size.still(end) && wide.still && high.still && round.still && low.still &&
            slides.all { it.still } && ink == inkTo && sharp == sharpTo && gone == 0.0
    /** Nothing of it has been seen yet. */
    val unseen: Boolean get() = there == 0.0
    val more: Size get() = Size(wide.x.toFloat(), high.x.toFloat())

    fun turn(open: Boolean) {
        if (open != this.open) size.go(if (open) WindowFeel.Open else WindowFeel.Shut, 0.0)
        if (unseen) size.rest(WindowFeel.From)
        this.open = open
        pulled = 0.0
    }

    /** A back swipe has come this far, from 0 to 1: it gets a little smaller, and stays so while the finger does. */
    fun pull(by: Float) {
        if (open) pulled = by.toDouble()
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
        there = if (open) 1.0 else 0.0
        size.rest(end)
        fits()
        gone = 0.0
        second = false
        ink = inkTo
        sharp = sharpTo
    }

    /** Goes on by [t] seconds. */
    fun step(t: Double) {
        if (!open && unseen) return
        size.step(t, end, if (pulled > 0) Pull else null)
        there = chase(there, if (open) 1.0 else 0.0, t / if (open) WindowFeel.Shows else WindowFeel.Hides)
        wide.step(t, WindowFeel.ResizeResponse)
        high.step(t, WindowFeel.ResizeResponse)
        round.step(t, WindowFeel.ResizeResponse)
        low.step(t, WindowFeel.ResizeResponse)
        for (slide in slides) slide.step(t, WindowFeel.ResizeResponse)
        gone = chase(gone, 0.0, 16 * t)
        // In a window that is there already it waits for that to have its size: it would be cut off at the sides
        ink = chase(ink, inkTo, 14 * t)
        sharp = chase(sharp, sharpTo, 14 * t)
        if (sharp == 1.0) second = false
        if (!open && unseen) settle()
    }

    /** @param unit pixels to a dp */
    fun shape(unit: Float = 1f) = WindowShape(
        there = part(there, 0.0, 1.0).toFloat(), size = size.x.toFloat(),
        ink = ink.toFloat(), haze = (WindowFeel.Haze * (1 - sharp) * unit).toFloat(),
        gone = gone.toFloat(), goneHaze = (WindowFeel.Haze * (1 - gone) * unit).toFloat(),
        more = more, rounder = round.x.toFloat(), low = low.x.toFloat(),
    )

    private companion object {
        val Pull = Way(0.0, WindowFeel.PullResponse, 0.95)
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
