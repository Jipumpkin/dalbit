// The springs of ui/glass/WindowMotion.kt and the press of ui/glass/liquid/LiquidPress.kt, for Views.
// How the dock grows out of the button is ui-prototype/stream/sim.js, "방울이 퍼진다".
package com.limelight.ui.tint

import android.content.Context
import android.graphics.RectF
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import com.limelight.ui.glass.WindowFeel
import com.limelight.ui.glass.WindowMotion
import com.limelight.ui.glass.WindowMotion.Calm
import com.limelight.ui.glass.liquid.InteractiveHighlight
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** What is only a matter of taste. */
internal object TintFeel {
    /** Responses in seconds. Nothing that comes over the stream bounces. */
    const val OpenResponse = 0.36
    const val ShutResponse = 0.26

    fun response(open: Boolean) = if (open) OpenResponse else ShutResponse

    /** 0 before [from], 1 after [to], and smooth in between. */
    fun part(p: Double, from: Double, to: Double): Double = ((p - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

    /** What there is of [by] when it may never get to [most]. Below 0 it is as it was. */
    fun little(by: Float, most: Float): Float = if (by <= 0) by else by * most / (by + most)
}

/** How dark it is behind a page. Only numbers. [brisk]: behind a window in the middle, and as quick as that ([WindowFeel.dims]). */
internal class Dim(private val brisk: Boolean) {
    private val calm = Calm(0.004)
    private var at = 0.0
    var on = false
        set(value) { field = value; calm.to = to }
    private val to get() = if (on) 1.0 else 0.0
    val still get() = if (brisk) at == to else calm.still
    val x: Double get() = if (brisk) TintFeel.part(at, 0.0, 1.0) else calm.x

    fun settle() { at = to; calm.settle() }

    fun step(t: Double) {
        if (!brisk) return calm.step(t, TintFeel.response(on))
        val most = t / if (on) WindowFeel.Shows else WindowFeel.Hides
        at += (to - at).coerceIn(-most, most)
    }
}

/** How far a dock or a panel at the side is in; a window in the middle has a [WindowMotion]. Only numbers. It can turn round at any time. */
internal class SheetMotion {
    /** How much there is of it, and how close it is to its place. */
    private val seen = Calm(NEAR)
    private val near = Calm(NEAR)

    val still get() = seen.still && near.still
    val gone get() = seen.still && seen.x == 0.0
    /** At rest in its place. */
    val there get() = still && seen.x == 1.0

    /** How much there is of the page. */
    val all get() = seen.x.toFloat()
    /** The part of its way that it still has to go. */
    val off get() = (1 - near.x).toFloat()

    fun turn(open: Boolean) {
        for (one in arrayOf(seen, near)) {
            one.to = if (open) 1.0 else 0.0
            // Nobody sees the last of it, and what comes after waits for the end
            one.near = if (open) NEAR else LAST
        }
    }

    /** Another page takes its place: it fades where it is. */
    fun fade() {
        seen.to = 0.0
        seen.near = LAST
    }

    fun settle() {
        seen.settle()
        near.settle()
    }

    fun step(t: Double) {
        seen.step(t, TintFeel.response(seen.to == 1.0))
        near.step(t, TintFeel.response(near.to == 1.0))
    }

    private companion object {
        const val NEAR = 0.003
        const val LAST = 0.02
    }
}

/**
 * A press, 0 to 1 and a little past both: it comes and goes on the springs the buttons of the other screens have
 * ([InteractiveHighlight]). Only numbers.
 */
internal class PressMotion {
    /** How far it has grown. */
    var x = 0.0
        private set
    private var speed = 0.0
    /** How bright its light is: there sooner, and gone more slowly. */
    var light = 0.0
        private set
    private var lightSpeed = 0.0
    private var bright = false
    private var lightWaits = false
    private var down = false
    /** Let go, but not up yet: a quick tap is shorter than the way there. */
    private var waits = false
    private var since = 0.0

    private val to get() = if (down) 1.0 else 0.0
    private val lightTo get() = if (bright) 1.0 else 0.0
    val still get() = !waits && !lightWaits && x == to && speed == 0.0 && light == lightTo && lightSpeed == 0.0

    fun press() {
        if (!down) since = 0.0
        down = true
        waits = false
        bright = true
        lightWaits = false
    }

    fun release() {
        waits = down
        lightWaits = bright
    }

    fun step(t: Double) {
        since += t
        if (waits && (x >= 0.95 || since >= 0.2)) {
            waits = false
            down = false
        }
        if (lightWaits && (light >= 0.95 || since >= 0.2)) {
            lightWaits = false
            bright = false
        }
        glow(t)
        val q = TURNS * sqrt(1 - DAMPING * DAMPING)
        val d = x - to
        val e = exp(-DAMPING * TURNS * t)
        val c = cos(q * t)
        val s = sin(q * t)
        x = to + e * (d * c + (speed + DAMPING * TURNS * d) / q * s)
        speed = e * (speed * c - (DAMPING * TURNS * speed + TURNS * TURNS * d) / q * s)
        if (abs(x - to) < 0.004 && abs(speed) < 0.1) {
            x = to
            speed = 0.0
        }
    }

    private fun glow(t: Double) {
        val turns = if (bright) COMES else GOES
        val d = light - lightTo
        val v = lightSpeed + turns * d
        val e = exp(-turns * t)
        light = lightTo + e * (d + v * t)
        lightSpeed = e * (lightSpeed - turns * v * t)
        if (abs(light - lightTo) < 0.01 && abs(lightSpeed) < 0.2) {
            light = lightTo
            lightSpeed = 0.0
        }
    }

    private companion object {
        /** `spring(0.5f, 300f)` */
        const val DAMPING = 0.5
        val TURNS = sqrt(300.0)
        val COMES = sqrt(InteractiveHighlight.Comes.toDouble())
        val GOES = sqrt(InteractiveHighlight.Goes.toDouble())
    }
}

/**
 * Calls [step] once a frame with the seconds since the last one, as long as that says there is more to do. With the system's
 * animations off everything is at its end at once; with another speed set there it goes by that.
 */
internal class Ticker(private val context: Context, private val step: (Double) -> Boolean) {
    private var running = false
    /** Asked for while [step] ran. */
    private var asked = false
    private var before = 0L
    private var pace = 1f

    /** The system's animations are off. */
    val off get() = speed() <= 0f

    private fun speed() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    private val frame = Choreographer.FrameCallback { now -> if (running) tick(now) }

    private fun tick(now: Long) {
        // The first frame shows a start already, and one that took long does not swallow the way
        val t = if (before == 0L) FIRST else ((now - before) / 1e9).coerceIn(0.0, MOST)
        before = now
        asked = false
        val more = step(if (pace > 0f) t / pace else DONE)
        // It may have been stopped in there
        if (!running) return
        running = more || asked
        if (running) Choreographer.getInstance().postFrameCallback(frame)
    }

    fun go() {
        asked = true
        if (running) return
        pace = speed()
        // What has no size yet is not at its end after that
        if (pace <= 0f && !step(DONE)) return
        running = true
        before = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frame)
    }

    private companion object {
        const val FIRST = 1 / 120.0
        const val MOST = 1 / 30.0
        /** More seconds than anything takes. */
        const val DONE = 10.0
    }
}

/**
 * Something at the lower edge of the screen that comes up over it and goes down again, as the system's keyboard does. Asked for
 * again on its way it turns round where it is. [rest]: how opaque it is when it is up.
 */
class EdgeSlide(private val view: View, private val rest: () -> Float) {
    private val up = Calm(0.003)
    private val ticker = Ticker(view.context) { t ->
        up.step(t, TintFeel.response(up.to == 1.0))
        show()
        !up.still
    }

    init {
        // With animations off it is up before it has been measured for the first time
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (up.still && up.x == 1.0) show() }
    }

    /** On its way out, though still to be seen. */
    val leaving get() = up.to == 0.0 && !up.still

    private fun show() {
        if (up.still && up.x == 0.0) {
            view.visibility = View.GONE
            return
        }
        // Not measured yet at the very first
        view.translationY = view.height * (1 - up.x).toFloat()
        view.alpha = if (view.height == 0) 0f else rest() * TintFeel.part(up.x, 0.0, 0.5).toFloat()
    }

    fun open() {
        if (view.visibility != View.VISIBLE) up.apply { to = 0.0; settle() }
        up.to = 1.0
        up.near = 0.0005
        show()
        view.visibility = View.VISIBLE
        ticker.go()
    }

    fun close() {
        if (view.visibility != View.VISIBLE) return
        up.to = 0.0
        up.near = 0.02
        ticker.go()
    }
}

/**
 * The press of something on a tint: under a finger, a mouse or the confirm key it gets larger and lighter, as what is pressed on
 * the other screens does ([com.limelight.ui.glass.liquid.PressFeel]). [ground] is in its background and draws the light.
 * @param highDp how much higher it gets, [wideDp] how much wider at most
 * @param grows what gets larger. If that is only something on [view], this stays as it is and has no light.
 */
internal class TintPress(
    private val view: View, private val ground: TintPressDrawable, private val highDp: Float, private val wideDp: Float,
    private val grows: View = view,
) {
    private val motion = PressMotion()
    private val density = view.resources.displayMetrics.density
    private var swell = 0f
    private val ticker = Ticker(view.context) { t ->
        motion.step(t)
        show()
        !motion.still
    }

    init {
        ground.onPress = { down -> if (down) press() else motion.release(); ticker.go() }
    }

    private fun press() {
        swell = swellFor(view.width, view.height, highDp, wideDp, density)
        if (swell > 0f && grows === view) letOut()
        motion.press()
    }

    private fun show() {
        if (grows === view) {
            ground.level = motion.light.toFloat()
            // Put into another drawable after it was the background itself, it has nobody to tell
            view.invalidate()
        }
        if (swell == 0f) return
        grows.scaleX = 1 + swell * motion.x.toFloat()
        grows.scaleY = grows.scaleX
    }

    /** What it lies in would cut it off where it grows beyond that. A scroll and what is cut to a shape go on doing so. */
    private fun letOut() {
        val x = view.width * swell * PEAK_HALF
        val y = view.height * swell * PEAK_HALF
        val r = RectF(view.left - x, view.top - y, view.right + x, view.bottom + y)
        var inside = view.parent as? ViewGroup ?: return
        while (true) {
            if (inside.clipToOutline || inside is HorizontalScrollView || inside is ScrollView && inside !is BounceScrollView) return
            r.offset(-inside.scrollX.toFloat(), -inside.scrollY.toFloat())
            if (r.left < inside.paddingLeft || r.top < inside.paddingTop || r.right > inside.width - inside.paddingRight ||
                r.bottom > inside.height - inside.paddingBottom) inside.clipToPadding = false
            if (r.left >= 0 && r.top >= 0 && r.right <= inside.width && r.bottom <= inside.height) return
            val around = inside.parent as? ViewGroup ?: return
            around.clipChildren = false
            r.offset(inside.left.toFloat(), inside.top.toFloat())
            inside = around
        }
    }

    companion object {
        /** `PressFeel.Swell`, `Wide`, `Row` and `Most` */
        const val HIGH = 8f
        const val WIDE = 16f
        /** Tighter horizontal swell for buttons inside cards or flush against panel edges. */
        const val TIGHT = 8f
        /** Row swell kept within a card's 6dp padding and 26dp squircle corners (peak 2.9dp/side). */
        const val ROW = 5f
        private const val MOST = 0.15f
        /** Peak half-overshoot of `spring(0.5f, 300f)`: `0.5 * (1 + exp(-pi*0.5/sqrt(0.75)))` ≈ 0.582. */
        internal const val PEAK_HALF = 0.6f

        internal fun swellFor(width: Int, height: Int, highDp: Float, wideDp: Float, density: Float): Float =
            if (width == 0 || height == 0) 0f
            else minOf(highDp * density / height, wideDp * density / width, MOST)
    }
}
