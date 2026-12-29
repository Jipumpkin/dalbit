// No reference: nothing in Kyant's catalog or DELOS-STREAM turns a button into a menu. This is ui-prototype/morph/sim.js, which the user
// approved on 2026-12-27. Its springs were fitted, frame by frame, to a menu of iOS 26 that the user had recorded at 60 frames a second
// (docs/ui/애플-글래스-분석.md 3.2): it is at most 11 points from it, 3 on average.
package com.limelight.ui.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** How one number of a menu goes: how long it [waits], then a response in seconds and a damping. */
internal class Way(val waits: Double, val response: Double, val damping: Double)

/** What is only a matter of taste. */
internal object MenuFeel {
    /** Its shorter and its longer side, how far down it is, and how large its text is: each goes its own way. */
    val OpenShort = Way(0.040, 0.38, 0.725)
    val OpenLong = Way(0.055, 0.38, 0.70)
    val OpenFall = Way(0.030, 0.32, 0.55)
    val OpenText = Way(0.050, 0.38, 0.50)
    val ShutShort = Way(0.0, 0.54, 0.75)
    val ShutLong = Way(0.0, 0.42, 0.85)
    val ShutFall = Way(0.020, 0.42, 0.80)
    /** What takes a low menu further down for a moment: it would not get away from its button otherwise. */
    val Dip = Way(0.030, 0.30, 0.60)
    /** On its way back it first goes on for a little: by this many times its way in a second. */
    const val Kick = 7.5
    /** To another place, with other content in it. */
    val Moves = Way(0.0, 0.39, 0.82)
    /** How far it gets from its button, in dp, and from how far they stick together. */
    const val Gap = 10.0
    const val Neck = 34.0
    /** How white it gets as it leaves the button. */
    const val Flash = 1.0
    /** How far the text of the menu and the icon of the button are blurred at most, in dp. */
    const val Haze = 8.0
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

    /** For what goes along with it. */
    fun spring(open: Boolean): SpringSpec<Float> {
        val turns = 2 * Math.PI / if (open) 0.39 else 0.33
        return spring(if (open) 0.82f else 0.79f, (turns * turns).toFloat(), 0.001f)
    }
}

/**
 * The glass that is a button, a menu, or on its way. [r] is the radius of its corners. [egg]: 1 for a glass that is all round, 0 for one
 * with these corners. [drop]: the glass where the button is, [neck] from how far the two stick together. [size]: how large the text of
 * the menu is, which is in the middle of the glass; [ink] how much of it is there, [haze] how blurred it is in pixels. [own] and
 * [ownHaze] are the same for the icon of the button. [body]: 0 is clear glass, 1 that of a menu. [tone]: how much of it is the glass of
 * the button. [glow]: how much white is over it. [gone] and [goneHaze]: the same as [ink] and [haze] for the text that was there before.
 * [ask]: 0 is as dark behind the text as for a menu, 1 as for a question. [there]: how much there is of all of it. [wide] and [high]: how
 * much a finger has stretched it, and its text with it.
 */
internal class MenuShape(
    val box: Rect, val r: Float, val egg: Float, val drop: Rect?, val neck: Float, val size: Float, val ink: Float, val haze: Float,
    val body: Float, val tone: Float, val glow: Float, val own: Float, val ownHaze: Float, val gone: Float = 0f, val goneHaze: Float = 0f,
    val ask: Float = 0f, val there: Float = 1f, val wide: Float = 1f, val high: Float = 1f,
) {
    /** The same with the menu stretched to [box]. */
    fun to(box: Rect) = if (box == this.box) this else MenuShape(
        box, r, egg, drop, neck, size, ink, haze, body, tone, glow, own, ownHaze, gone, goneHaze, ask, there, box.width / this.box.width, box.height / this.box.height,
    )

    /** All of the glass. Where the two stick together it swells by up to a sixth of [neck] (see MenuDroplet.kt), beyond the edges of both. */
    val all: Rect get() = drop?.let {
        Rect(minOf(box.left, it.left), minOf(box.top, it.top), maxOf(box.right, it.right), maxOf(box.bottom, it.bottom)).inflate(neck / 6)
    } ?: box
}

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
 * A menu that leaves its button, swells, and goes back into it, or into other content on its way. Only numbers. It can turn round at
 * any time.
 */
internal class MenuMotion {
    var open = false
        private set
    /** It has left its button and is not back yet. */
    private var away = false
    /** Its size and its middle, how much further it is than that for now, and the size of its text. */
    private val wide = Swing()
    private val high = Swing()
    private val x = Swing()
    private val y = Swing()
    private val dip = Swing()
    private val text = Swing(0.0008, 0.02)
    /** Since it turned. On a way that did not begin at the button nothing has to wait. */
    private var time = 0.0
    private var fresh = false
    /** The glass in the place of the button. Below 0 there is less than nothing of it. */
    private var drop = 1.0
    private var egg = 0.0
    private var ink = 0.0
    private var sharp = 0.0
    private var body = 0.0
    private var glow = 0.0
    private var own = 1.0
    private var clear = 1.0
    private var gone = 0.0
    /** The text came into a glass that was there, and still waits for this long. */
    private var second = false
    private var wait = 0.0
    /** The glass goes to another place while it is out. */
    private var moves = false
    /** It goes where it is. */
    private var melts = false
    private var there = 1.0
    /** Its text asks something. */
    var asks = false
    private var ask = 0.0

    private var button = Rect.Zero
    private var place = Rect.Zero
    private var unit = 1.0

    /** How much of its way back a finger holds it. */
    private var pulled = 0.0
    /** The text is as small as the glass, which else would cut it off for as long as the finger stays. */
    private var snug = 0.0
    private val stay get() = open || melts
    private val stays get() = if (melts) 0.0 else 1.0
    private val asked get() = if (asks) 1.0 else 0.0

    // Smaller than the button, it goes into the drop that is there by then
    private val dot get() = 0.2 * button.height
    private val wideTo get() = if (stay) mix(place.width, button.width, pulled) else dot
    private val highTo get() = if (stay) mix(place.height, button.height, pulled) else dot
    private val xTo get() = if (stay) mix(place.center.x, button.center.x, pulled) else button.center.x.toDouble()
    private val yTo get() = if (stay) mix(place.center.y, button.center.y, pulled) else button.center.y.toDouble()

    private val arrived
        get() = wide.still(wideTo) && high.still(highTo) && x.still(xTo) && y.still(yTo) && dip.still(0.0)
    val still: Boolean
        get() = gone == 0.0 && if (!away) !open else arrived && there == stays &&
            (melts || text.still(1.0) && egg == 0.0 && glow == 0.0 && wait == 0.0 && ink == 1.0 && sharp == 1.0 && body == 1.0 && ask == asked)
    /** Nothing of it has been seen yet. */
    val unseen: Boolean get() = !away

    /** Where the [button] is and where the menu is to be, in pixels, and how many of them are a dp. */
    fun lay(button: Rect, place: Rect, unit: Float = 1f) {
        this.button = button
        this.place = place
        this.unit = unit.toDouble()
    }

    /** @param melts for the way out: there is no button any more */
    fun turn(open: Boolean, melts: Boolean = false) {
        pulled = 0.0
        if (open == this.open && melts == this.melts) return
        fresh = open && !away
        leaves = fresh
        this.open = open
        time = 0.0
        this.melts = melts && !open && away
        moves = false
        if (fresh) ask = asked else go()
    }

    /** It is to leave the button with the next step: by then it is known where it goes. */
    private var leaves = false

    private fun go() {
        val hold = if (fresh || !open) 1.0 else 0.0
        val short = if (open) MenuFeel.OpenShort else MenuFeel.ShutShort
        val long = if (open) MenuFeel.OpenLong else MenuFeel.ShutLong
        val lies = place.width > place.height
        wide.go(if (lies) long else short, hold)
        high.go(if (lies) short else long, hold)
        x.go(if (lies) long else short, hold)
        y.go(if (open) MenuFeel.OpenFall else MenuFeel.ShutFall, hold)
        dip.go(MenuFeel.Dip, hold)
        text.go(MenuFeel.OpenText, hold)
        if (open || melts) return
        val far = abs(place.center.y - button.center.y) / unit
        y.kick = MenuFeel.Kick * minOf(1.0, 200 / maxOf(1.0, far) + 0.3) * (y.x - button.center.y)
    }

    private fun leave() {
        leaves = false
        away = true
        wide.rest(button.width.toDouble())
        high.rest(button.height.toDouble())
        x.rest(button.center.x.toDouble())
        y.rest(button.center.y.toDouble())
        dip.rest(0.0)
        text.rest(0.6)
        egg = 1.0
        // All of a long button leaves: what is left of one would look like the brim of a hat
        drop = if (button.width > button.height * 1.5f) -1.0 else 1.0
        clear = 0.0
        go()
        // By the time it could be clear of the button, .12 s, it is to be
        val fall = place.center.y - button.center.y
        val then = mix(button.height, place.height, if (place.width > place.height) 0.53 else 0.40)
        val gap = abs(fall) * 0.69 - then / 2 - button.height / 2
        dip.kick = 42 * (MenuFeel.Gap * unit - gap).coerceIn(0.0, 70 * unit) * if (fall < 0) -1 else 1
    }

    /** At rest at once. */
    fun settle() {
        leaves = false
        away = stay
        fits()
        gone = 0.0; second = false; wait = 0.0; snug = 0.0; glow = 0.0
        val out = if (stay) 1.0 else 0.0
        ink = out; sharp = out; body = out
        egg = 0.0
        drop = if (stay) -1.0 else 1.0
        own = 1 - out; clear = own
        there = stays; ask = asked
    }

    /** See [WindowMotion.pull]. */
    fun pull(by: Float) {
        if (!open) return
        pulled = WindowFeel.Pull * by
        moves = true
        // At rest it makes no difference
        if (egg == 0.0 && text.still(1.0)) snug = 1.0
    }

    /** It has gone where it was: the next time it comes out of its button again. */
    fun again() {
        melts = false
        settle()
    }

    /** It is where it is to be at once. */
    fun fits() {
        wide.rest(wideTo)
        high.rest(highTo)
        x.rest(xTo)
        y.rest(yTo)
        dip.rest(0.0)
        text.rest(1.0)
        moves = false
    }

    /** It is to be somewhere else now. The glass stays where it is, and goes there. */
    fun moved() { if (stay) moves = true }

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
        if (leaves && place != Rect.Zero) leave()
        gone = chase(gone, 0.0, t / MenuFeel.Gone)
        if (!away) return
        time += t
        val now = if (fresh) time else 9.0
        val all = if (pulled > 0) Pull else if (moves) MenuFeel.Moves else null
        // Nobody sees the last of its way back
        val near = if (open) 1.0 else 6.0
        wide.step(t, wideTo, all, near)
        high.step(t, highTo, all, near)
        x.step(t, xTo, all, near)
        y.step(t, yTo, all, near)
        dip.step(t, 0.0, null, near)
        text.step(t, 1.0, if (stay) all else null)
        if (stay) {
            glow = if (now < 0.05) chase(glow, MenuFeel.Flash, 70 * t) else chase(glow, 0.0, 17 * t)
            own = chase(own, 0.0, 40 * t)
            clear = 0.0
            if (now > 0.045) drop = chase(drop, -1.0, 22 * t)
            if (now > 0.10) body = chase(body, 1.0, 11 * t)
            // The text comes in the middle of the way, blurred
            wait = maxOf(0.0, wait - t)
            if (wait < 1e-9) wait = 0.0
            if (wait == 0.0) {
                if (now > 0.11) ink = chase(ink, 1.0, t * if (second) 1 / MenuFeel.Coming else 8.0)
                if (now > 0.13) sharp = chase(sharp, 1.0, t * if (second) 1 / MenuFeel.Coming else 7.5)
            }
            if (sharp == 1.0) second = false
            if (now > 0.17) egg = chase(egg, 0.0, 5.2 * t)
            ask = chase(ask, asked, 6 * t)
            there = chase(there, stays, t / MenuFeel.Melts)
            return
        }
        glow = chase(glow, 0.0, 17 * t)
        // It goes first of all
        ink = chase(ink, 0.0, 16 * t)
        sharp = chase(sharp, 0.0, 14 * t)
        body = chase(body, 0.0, 18 * t)
        egg = chase(egg, 1.0, 6.5 * t)
        there = chase(there, 1.0, t / MenuFeel.Melts)
        snug = chase(snug, 0.0, 10 * t)
        // When it is about half way back a drop forms where the button was
        if ((high.x - dot) / maxOf(1.0, place.height - dot) < 0.37) {
            drop = maxOf(drop, 0.12)
            drop += (1 - drop) * (1 - exp(-t / 0.048))
            own = chase(own, 1.0, 9 * t)
            if (own > 0.35) clear = chase(clear, 1.0, 13 * t)
        }
        if (drop > 0.985 && own == 1.0 && clear == 1.0 && wide.x < button.height * 0.6 && y.still(yTo) && dip.still(0.0)) {
            val last = gone
            settle()
            gone = last
        }
    }

    /**
     * What there is to draw. [pressed] is the button as large as it is just now, [corner] the radius of the corners of the menu, [light]
     * how much a finger lights the button up.
     */
    fun shape(pressed: Rect, corner: Float, light: Float = 0f): MenuShape {
        if (!away) return MenuShape(
            pressed, minOf(pressed.width, pressed.height) / 2, 0f, null, 0f, 0.6f, 0f, (MenuFeel.Haze * unit).toFloat(), 0f, 1f, light, 1f, 0f, gone.toFloat(), 0f, ask.toFloat(),
        )
        val out = ((high.x - button.height) / maxOf(1f, place.height - button.height)).coerceIn(0.0, 1.0)
        val e = smooth(egg)
        // Just before it leaves it draws itself together. And it goes on from the size a finger has given the button
        val less = if (open && fresh) 1 - 0.13 * part(time, 0.02, 0.05) * (1 - part(out, 0.0, 0.15)) else 1.0
        val held = 1 + (pressed.height / button.height - 1) * (1 - part(out, 0.0, 0.2))
        val w = maxOf(2.0, wide.x) * less * held
        val h = maxOf(2.0, high.x) * less * held
        val lean = 1 - part(out, 0.0, 0.2)
        val cx = x.x + (pressed.center.x - button.center.x) * lean
        val cy = y.x + dip.x + (pressed.center.y - button.center.y) * lean
        // What comes back too far takes the button along
        val way = place.center.y - button.center.y
        val over = if (stay || (y.x - button.center.y) * way >= 0) 0f else (y.x - button.center.y).toFloat()
        val part = maxOf(drop, 0.0) * if (open) less else 1.0
        val at = if (drop <= 0.0) null else Rect(
            Offset((pressed.center.x - pressed.width * part / 2).toFloat(), (pressed.center.y - pressed.height * part / 2).toFloat() + over),
            Size((pressed.width * part).toFloat(), (pressed.height * part).toFloat()),
        )
        val far = hypot(cx - button.center.x, cy - button.center.y)
        val fit = minOf(w / place.width, h / place.height)
        return MenuShape(
            box = Rect((cx - w / 2).toFloat(), (cy - h / 2).toFloat(), (cx + w / 2).toFloat(), (cy + h / 2).toFloat()),
            r = minOf(corner.toDouble(), w / 2, h / 2).toFloat(), egg = e.toFloat(),
            drop = at, neck = if (at == null) 0f else (MenuFeel.Neck * unit * part(far, button.height * 0.12, button.height * 0.75)).toFloat(),
            size = (text.x + (fit - text.x) * snug).toFloat(),
            ink = ink.toFloat(), haze = (MenuFeel.Haze * (1 - sharp) * unit).toFloat(),
            // A large glass as light as the button of a card would dazzle
            body = body.toFloat(), tone = ((1 - part(out, 0.0, 0.12)) * if (open) 1.0 else part(drop, 0.35, 0.9)).toFloat(),
            glow = maxOf(glow, own * light).toFloat(),
            own = (own * (1 - glow)).toFloat(), ownHaze = (MenuFeel.FaceHaze * (1 - clear) * unit).toFloat(),
            gone = gone.toFloat(), goneHaze = (MenuFeel.Haze * (1 - gone) * unit).toFloat(), ask = ask.toFloat(),
            there = smooth(there).toFloat(),
        )
    }

    private fun part(p: Double, from: Double, to: Double): Double = smooth((p - from) / (to - from))

    private fun smooth(p: Double): Double = p.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    private fun mix(a: Float, b: Float, t: Double): Double = a + (b - a) * t

    /** Goes after [to], by no more than [most]: so nothing jumps when it turns round. */
    private fun chase(v: Double, to: Double, most: Double): Double = v + (to - v).coerceIn(-most, most)

    private companion object {
        val Pull = Way(0.0, WindowFeel.PullResponse, 0.95)
    }
}

/** A spring that swings. It is there when it is as close as [near] and no faster than [slow]. */
internal class Swing(private val near: Double = 0.05, private val slow: Double = 1.25) {
    var x = 0.0
    private var speed = 0.0
    private var way = MenuFeel.Moves
    private var wait = 0.0
    /** What it gets as it starts. */
    var kick = 0.0

    fun still(end: Double) = x == end && speed == 0.0 && kick == 0.0
    fun rest(end: Double) { x = end; speed = 0.0; wait = 0.0; kick = 0.0 }

    /** @param hold 0: it does not wait */
    fun go(way: Way, hold: Double) {
        this.way = way
        wait = way.waits * hold
        kick = 0.0
    }

    /** Solved, so the length of a frame does not matter. [other]: for now it goes another way. */
    fun step(time: Double, end: Double, other: Way? = null, loose: Double = 1.0) {
        var t = time
        if (other != null) wait = 0.0
        if (wait > 0) {
            t = time - wait
            wait = maxOf(0.0, -t)
            if (t <= 0) return
        }
        speed += kick
        kick = 0.0
        if (x == end && speed == 0.0) return
        val way = other ?: way
        val w = 2 * Math.PI / way.response
        val q = w * sqrt(1 - way.damping * way.damping)
        val d = x - end
        val e = exp(-way.damping * w * t)
        val c = cos(q * t)
        val s = sin(q * t)
        val v = speed
        x = end + e * (d * c + (v + way.damping * w * d) / q * s)
        speed = e * (v * c - (way.damping * w * v + w * w * d) / q * s)
        if (abs(x - end) < near * loose && abs(speed) < slow * loose) rest(end)
    }
}
