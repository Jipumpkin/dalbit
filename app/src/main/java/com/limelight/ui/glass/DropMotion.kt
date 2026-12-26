// No reference: nothing in Kyant's catalog or DELOS-STREAM parts or joins. This is ui-prototype/drop/sim.js with the feel the user
// picked there ("애플처럼", 2026-12-24), whose times were measured in Apple's own videos (docs/ui/애플-글래스-분석.md 3.1). How both get
// higher on the way is ui-prototype/2차/drop/sim.js ("부풀기 더하기", 2026-12-25).
// A neck gets thinner by the 2/3 power of the time that is left (arXiv physics/0403056) and thicker by the 1/2 power.
package com.limelight.ui.glass

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** What the user picked. Anything that is only a matter of taste is here. */
private object DropFeel {
    /** How long the neck is when it breaks, in dp. */
    const val Neck = 16.0
    /** How fast it breaks. */
    const val Snap = 1.5
    /** How long a broken end takes to sink into its button, in seconds. */
    const val Soak = 0.22
    /** How much gathers at a broken end. */
    const val Blob = 0.7
    /** How much the drop and the end of the pill swing. */
    const val Wobble = 0.8
    /** How much higher the pill is just before the neck breaks, and how fast it starts to rise when the two join. Both 0: it never does. */
    const val Tall = 0.21
    const val Rise = 12.0
    /** All that moves, not what fades or changes its colour. */
    const val Speed = 1.3
}

/** An arc that touches two circles from outside: its radius and its middle (and the same one below). */
internal class Arc(val r: Double, val x: Double, val y: Double) {
    /** Half of how thick the neck is between the two arcs. */
    val neck: Double get() = y - r
}

/** What sticks out of the end of a button: a smaller circle at [at] with the radius [tip], and the arc that leads to it. */
internal class Limb(val arc: Arc, val at: Double, val tip: Double) {
    val end: Double get() = at + tip
}

/**
 * What there is to draw. The middle of the pill's round end is 0, and the drop is [d] from it. [r] is 0 while there is no drop.
 * [neck]: the two are one. [pill] and [drop]: what is left of a neck, or reaches out for the other one; the drop's is measured from
 * its own middle, towards the pill. [middle] is where the one ends and the other begins. [end]: how far the end of the pill has
 * swung out, [fat]: how much it bulges, [wob]: how much longer than high the drop is. [tall]: how much higher the whole pill is; the
 * drop is by half of that.
 */
internal class DropShape(
    val d: Double, val r: Double, val neck: Arc?, val pill: Limb?, val drop: Limb?, val middle: Double,
    val end: Double, val fat: Double, val wob: Double, val tall: Double,
)

/**
 * A round button that parts from the end of a pill like a drop, and flows back into it. Only numbers: lengths are in dp (or in any
 * unit in which the round button is 52), times in seconds. It has no way to be in, only places and speeds, so it can turn round at any time.
 */
internal class DropMotion(out: Boolean, private val gap: Double = 8.0) {
    /** Half as high as the pill. More than the drop's when its text has two lines. */
    var big = R
        set(value) {
            far.at += value - field
            field = value
        }

    /** Where it is going: the round button beside the pill, or in it. */
    var out = out
        private set
    var moving = false
        private set
    /** Pill and drop are one. */
    var joined = !out
        private set
    private var pinching = false
    private var t = 0.0

    /** The far end of the drop, and its radius. */
    private val far = Swing()
    private val r = Swing()
    /** Half of how thick the neck is, how round the seam is while the two overlap, and how far the surface has given way. */
    private var w = 0.0
    private var seam = 0.0
    private var pull = 0.0
    /** The two broken ends: the arc and the thread they come from, and how far each has sunk in. */
    private var q = 12.0
    private var thread = Thread
    private var tailA = 1.0
    private var tailB = 1.0
    /** How far the ends reach out before they join. */
    private var reach = 0.0
    private val wob = Swing()
    private val end = Swing()
    private val fat = Swing()
    private val tall = Swing()
    private val room = Swing()
    private val wide = Swing()

    /** How wide the pill has to be. It is as wide at once the first time. */
    var wideTo = 0.0
        set(value) {
            if (field == value) return
            if (field == 0.0) wide.at = value else moving = true
            field = value
        }

    /** How wide the pill is now, and how much room there is beside it. */
    val width: Double get() = wide.at + end.at
    val beside: Double get() = room.at
    /** From the left end of the pill to the middle of the drop, and how much of it is out of the pill. */
    val dropAt: Double get() = wide.at - big + d
    val dropSize: Double get() = r.at / R
    val parted: Double get() = along(far.at, big, edge)
    /** How much of its own colour the drop has. It leaves in the pill's and gives its own back before it is in. */
    var tone = 0.0
        private set
    /** How sharp the icon on the drop is. */
    var icon = 0.0
        private set
    /** The words of the pill may change: not before the two are one again when they join. */
    val mayTalk: Boolean get() = out || joined
    /** There is something of the drop to be seen. */
    val seen: Boolean get() = far.at > big + 0.02

    private val whole get() = 2 * R + gap
    private val edge get() = big + whole
    private val small get() = (whole - DropFeel.Neck) / 2
    private val d get() = far.at - r.at

    init { settle() }

    /** At rest at once. */
    fun settle() {
        joined = !out; pinching = false; moving = false; t = 0.0
        far.rest(if (out) edge else big)
        r.rest(if (out) R else Hidden)
        w = if (out) 0.0 else Hidden
        seam = if (out) 0.0 else Seam
        pull = 0.0; tailA = 1.0; tailB = 1.0; reach = 0.0
        wob.rest(0.0); end.rest(0.0); fat.rest(0.0); tall.rest(0.0)
        room.rest(if (out) whole else 0.0)
        wide.rest(wideTo)
        tone = if (out) 1.0 else 0.0
        icon = tone
    }

    fun turn(out: Boolean) {
        if (out == this.out) return
        this.out = out; pinching = false; moving = true; t = 0.0; pull = 0.0
    }

    /** Goes on by [seconds]. */
    fun step(seconds: Double) {
        if (!moving) return
        val n = max(1, ceil(seconds * 1200).toInt())
        repeat(n) { tick(seconds * DropFeel.Speed / n, seconds / n) }
        t += seconds
        if (rests()) settle()
    }

    private fun tick(dt: Double, real: Double) {
        val k = DropFeel.Wobble
        tone = if (out && !joined) min(1.0, tone + real / 0.75) else max(0.0, tone - real / 0.22)
        wide.to(wideTo, 10.0, 0.82, dt)
        if (out) {
            if (joined) {
                // The surface holds at first: the end bulges, then the drop is pushed out
                pull = min(1.0, pull + dt / 0.24)
                far.to(edge, mix(3.5, 13.5, smooth(pull)), 1.0, dt)
                r.to(small, 14.0, 1.0, dt)
                seam = min(Seam, seam + dt * 100)
                if (!pinching) {
                    w += (calm() - w) * (1 - exp(-dt / 0.03))
                    if (d > edge - small - 6) pinching = true
                } else w -= dt * 115 * DropFeel.Snap / sqrt(max(w, 0.35))
                if (w <= Thread) tear(k)
            } else {
                far.to(edge, 17.0, swing(1.0, 0.5), dt)
                // It takes in its tail first and grows then. Both at once, and nobody sees the tail go
                r.to(R, mix(2.0, 14.0, smooth(along(tailB, 0.15, 0.8))), swing(1.0, 0.62), dt)
                sink(dt)
                reach = max(0.0, reach - dt / 0.12)
            }
        } else if (joined) {
            far.to(big - 8, 11.0, 1.0, dt)
            r.to(Hidden, 9.0, 1.0, dt)
            seam = min(Seam, seam + dt * 90)
            w = min(max(r.at * 0.98, calm()), w + dt * 1400 / max(w, 1.0))
            if (far.at <= big) {
                if (far.speed < -20) { end.speed += 30 * k; fat.speed += 0.5 * k }
                far.rest(big)
            }
        } else {
            // The buttons stay, only their ends reach out. What is left of the last neck sinks in first
            far.to(edge, 14.0, 1.0, dt)
            r.to(R, 14.0, 1.0, dt)
            if (tailA < 1 || tailB < 1) sink(dt)
            else {
                reach = min(1.0, reach + dt / 0.12)
                if (reach == 1.0) join(k)
            }
        }

        // The end bulges first and gets a little thinner when the drop has gone
        val leaving = if (joined && out) along(far.at, big, big + 18) * (1 - along(d, big + 4, big + 30)) else 0.0
        fat.to(0.07 * leaving, 26.0, swing(0.9, 0.3), dt)
        tall.to(if (joined && out) DropFeel.Tall * along(d, big - 14, big + 30) else 0.0, 26.0, 0.9, dt)
        end.to(0.0, 27.0, swing(0.8, 0.2), dt)
        wob.to(0.0, 31.0, swing(0.6, 0.13), dt)
        room.to(if (out) whole else 0.0, if (out) mix(4.0, 15.0, smooth(pull)) else 11.0, 1.0, dt)
        val need = (far.at - big).coerceIn(0.0, whole)
        if (room.at < need) { room.at = need; room.speed = max(room.speed, min(far.speed, 400.0)) }
        icon = (icon + if (out) (if (!joined || d > big + 4) real / 0.24 else 0.0) else if (joined) -real / 0.16 else 0.0).coerceIn(0.0, 1.0)
    }

    /** A neck that is pulled gets thinner; slowly up to here. */
    private fun calm(): Double = r.at * (1 - 0.62 * along(d, big - r.at + 4, edge - small - 4).pow(1.6))

    private fun tear(k: Double) {
        shape().neck?.let { q = it.r; thread = it.neck }
        joined = false; pinching = false; seam = 0.0; tailA = 0.0; tailB = 0.0
        wob.speed -= 3.4 * k; end.speed -= 62 * k; fat.speed += 0.9 * k
    }

    private fun join(k: Double) {
        joined = true; seam = 0.0; w = 3.2; tailA = 1.0; tailB = 1.0; reach = 0.0
        end.speed += 26 * k; fat.speed += 0.5 * k; tall.speed += DropFeel.Rise
    }

    /** The drop's end is a little quicker. On the way back both hurry, to be gone before the ends reach out. */
    private fun sink(dt: Double) {
        val by = dt / DropFeel.Soak * if (out) 1 else 2
        tailA = min(1.0, tailA + by)
        tailB = min(1.0, tailB + by * 1.2)
    }

    private fun rests(): Boolean =
        t >= 0.3 && tailA >= 1 && reach <= 0 && tone == (if (out) 1.0 else 0.0) && joined != out &&
            far.rests(if (out) edge else big, 0.05) && (!out || r.rests(R, 0.05)) && wob.rests(0.0, 0.001) && end.rests(0.0, 0.05) &&
            fat.rests(0.0, 0.001) && tall.rests(0.0, 0.001) && room.rests(if (out) whole else 0.0, 0.1) && wide.rests(wideTo, 0.1)

    fun shape(): DropShape {
        val d = d - end.at
        val r = r.at
        if (!seen) return DropShape(d, 0.0, null, null, null, FarOff, end.at, fat.at, wob.at, tall.at)
        if (joined) {
            val neck = fillet(d, r, w)
            return DropShape(d, r, neck, null, null, neck?.x ?: big, end.at, fat.at, wob.at, tall.at)
        }
        val a: Limb?
        val b: Limb?
        if (reach > 0) {
            // As far on both sides, until 0.8 is left between them
            val stick = reach.pow(1.5) * max(0.0, (d - big - r) / 2 - 0.4)
            a = beak(big, stick)
            b = beak(r, stick)
        } else {
            a = tail(big, tailA)
            b = tail(r, tailB)
        }
        return DropShape(d, r, null, a, b, ((a?.end ?: big) + d - (b?.end ?: r)) / 2, end.at, fat.at, wob.at, tall.at)
    }

    /** The arc that touches the end of the pill and the drop and leaves a neck [w] thick (half of it). Null while the drop is in the pill. */
    private fun fillet(d: Double, r: Double, w: Double): Arc? {
        if (d <= big - r + 0.01) return null
        val between = d - big - r
        fun at(q: Double): Arc {
            val x = (d * d + (big + q).pow(2) - (r + q).pow(2)) / (2 * d)
            return Arc(q, x, sqrt(max((big + q).pow(2) - x * x, 0.0)))
        }
        val lo = max(max(between / 2, 0.0) + 1e-4, seam * (1 - between / 6).coerceIn(0.0, 1.0))
        if (w <= at(lo).neck) return at(lo)
        // Between circles of two sizes the neck is thickest for one radius, and gets thinner again beyond it
        var a = ln(lo)
        var b = ln(4000.0)
        repeat(40) {
            val m = a + (b - a) / 3
            val n = b - (b - a) / 3
            if (at(exp(m)).neck < at(exp(n)).neck) a = m else b = n
        }
        var hi = exp(a)
        if (w < at(hi).neck) {
            var low = lo
            repeat(40) {
                val m = sqrt(low * hi)
                if (at(m).neck < w) low = m else hi = m
            }
        }
        return at(hi)
    }

    /**
     * What is left of the neck on a button of the radius [r]. [time] 0: its tip is as small as the broken thread, 1: it is the end
     * of the button. What runs back gathers at the tip, which is thicker than the neck behind it at first: so it never looks pointed.
     */
    private fun tail(r: Double, time: Double): Limb? {
        if (time >= 1) return null
        val go = 1 - (1 - time).pow(1.8)
        val y = q + thread
        val x = sqrt(max((r + q).pow(2) - y * y, 0.0))
        val fits = thread * (r / thread).pow(go)
        val end = x - sqrt(max((q + fits).pow(2) - y * y, 0.0)) + fits
        val tip = fits * (1 + DropFeel.Blob * smooth(along(go, 0.0, 0.22)) * (1 - smooth(along(go, 0.3, 0.85))))
        val at = end - tip
        if (at < 0.1 || end - r < 0.01) return null
        // Its root gets wider as it sinks in, or a thin thorn would only get shorter
        return limb(r, at, tip, q * (1 + 2.2 * smooth(along(go, 0.25, 0.8))))
    }

    /** The end of a button of the radius [r] that reaches out by [stick]. */
    private fun beak(r: Double, stick: Double): Limb? {
        if (stick < 0.01) return null
        val tip = mix(12.0, 3.5, reach)
        return limb(r, r + stick - tip, tip, 40.0)
    }

    private fun limb(r: Double, at: Double, tip: Double, q: Double): Limb {
        val x = (at * at + (r + q).pow(2) - (tip + q).pow(2)) / (2 * at)
        return Limb(Arc(q, x, sqrt(max((r + q).pow(2) - x * x, 0.0))), at, tip)
    }

    /** A value on a spring. */
    private class Swing {
        var at = 0.0
        var speed = 0.0

        fun to(goal: Double, omega: Double, damping: Double, dt: Double) {
            speed += (-2 * damping * omega * speed - omega * omega * (at - goal)) * dt
            at += speed * dt
        }

        fun rest(value: Double) { at = value; speed = 0.0 }
        fun rests(goal: Double, near: Double) = abs(at - goal) < near && abs(speed) < near * 12
    }

    companion object {
        /** Half as high as a button. */
        const val R = 26.0
        /** The radius of the drop while it is in the pill. */
        private const val Hidden = 16.0
        /** The neck breaks when half of it is as thin as this. Down to nothing its ends would be needles. */
        private const val Thread = 0.7
        private const val Seam = 12.0
        private const val FarOff = 1e4

        private fun along(v: Double, a: Double, b: Double) = ((v - a) / (b - a)).coerceIn(0.0, 1.0)
        private fun smooth(t: Double) = t * t * (3 - 2 * t)
        private fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
        /** The damping between [calm] and the wildest the prototype had. */
        private fun swing(calm: Double, wild: Double) = mix(calm, wild, along(DropFeel.Wobble, 0.0, 1.5))
    }
}
