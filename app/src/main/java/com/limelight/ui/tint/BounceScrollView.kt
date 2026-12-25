// The same formulas and constants as ui/glass/ScrollBounce.kt (docs/ui/글래스-규칙.md 5), for Views.
package com.limelight.ui.tint

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.ScrollView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/** The rubber band at the ends of a scroll, along one axis. */
internal object Bounce {
    /** How much of the finger's movement the content follows when it starts to leave its end. */
    const val PULL = 0.55f

    /** The return is a critically damped spring with a period of 0.575 s. */
    val RATE = (2 * PI / 0.575).toFloat()

    /** How far the content is out when the finger is [pulled] past the end: less and less, never [length]. */
    fun shown(pulled: Float, length: Float): Float {
        val x = abs(pulled) * PULL
        return if (length > 0f) sign(pulled) * length * x / (length + x) else 0f
    }

    /** The finger's distance for an [offset] on show. */
    fun pulled(offset: Float, length: Float): Float {
        val o = abs(offset).coerceAtMost(length * 0.99f)
        return if (length > 0f) sign(offset) * length * o / (length - o) / PULL else 0f
    }

    /** The slope of [shown] at [offset]: the content's share of the finger's speed there. */
    fun follow(offset: Float, length: Float): Float {
        val left = if (length > 0f) (1f - abs(offset) / length).coerceAtLeast(0f) else 0f
        return PULL * left * left
    }

    /** The spring's place [t] seconds after it left [from] at [velocity] px/s. */
    fun at(from: Float, velocity: Float, t: Float): Float =
        (from + (velocity + RATE * from) * t) * exp(-RATE * t)
}

/**
 * A vertical scroll whose content moves on as one piece past its ends and comes back, instead of
 * stretching or glowing. Content that fits does not move.
 */
open class BounceScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    /** Pixels past the end; positive when the content is pushed down. */
    private var offset = 0f
        set(value) {
            field = value
            getChildAt(0)?.translationY = value
        }
    private var back: ValueAnimator? = null
    private var tracker: VelocityTracker? = null

    /** Speed of a running fling, px/s, and whether it has reached the end. */
    private var flingSpeed = 0f
    private var flingAt = 0L
    private var flingEnded = false

    init {
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength((18 * resources.displayMetrics.density).toInt())
        // The rows inside take the focus
        isFocusable = false
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }

    private val length get() = height.toFloat()

    /**
     * A pressed row that grows takes the clipping off the views around it ([TintPress]). What is scrolled
     * away still ends at the top and the bottom here; only the sides are open.
     */
    override fun dispatchDraw(canvas: Canvas) {
        val before = canvas.save()
        canvas.clipRect(-width, scrollY, 2 * width, scrollY + height)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(before)
    }

    @SuppressLint("Recycle")
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            back?.cancel()
            tracker?.recycle()
            tracker = VelocityTracker.obtain()
        }
        tracker?.addMovement(ev)
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            val speed = tracker?.let { it.computeCurrentVelocity(1000); it.yVelocity } ?: 0f
            tracker?.recycle()
            tracker = null
            // It was following only partly, so it leaves the finger at that part of its speed
            if (offset != 0f) comeBack(if (ev.actionMasked == MotionEvent.ACTION_UP)
                speed * Bounce.follow(offset, length) else 0f)
        }
        return handled
    }

    override fun fling(velocityY: Int) {
        flingEnded = false
        flingAt = 0L
        flingSpeed = velocityY.toFloat()
        // Out past the end, the spring takes it from here
        if (offset == 0f) super.fling(velocityY)
    }

    override fun overScrollBy(dx: Int, dy: Int, x: Int, y: Int, rangeX: Int, rangeY: Int,
                              maxX: Int, maxY: Int, touch: Boolean): Boolean {
        if (rangeY <= 0) return super.overScrollBy(dx, dy, x, y, rangeX, rangeY, maxX, maxY, touch)
        if (!touch) {
            val now = SystemClock.uptimeMillis()
            if (flingAt != 0L && now > flingAt && dy != 0) flingSpeed = dy * 1000f / (now - flingAt)
            flingAt = now
            val past = y + dy < 0 || y + dy > rangeY
            if (past && !flingEnded) {
                flingEnded = true
                comeBack(-flingSpeed)
            }
            return super.overScrollBy(dx, dy, x, y, rangeX, rangeY, maxX, maxY, false)
        }
        var d = dy.toFloat()
        // Going back first closes the gap, and only then scrolls
        if (offset != 0f && d * offset > 0f) {
            val pulled = Bounce.pulled(offset, length)
            val used = if (abs(d) >= abs(pulled)) pulled else d
            offset = Bounce.shown(pulled - used, length)
            d -= used
        }
        val to = y + d
        val past = if (to < 0f) to else if (to > rangeY) to - rangeY else 0f
        if (past != 0f) offset = Bounce.shown(Bounce.pulled(offset, length) - past, length)
        return super.overScrollBy(dx, d.toInt(), x, y, rangeX, rangeY, maxX, maxY, true)
    }

    private fun comeBack(velocity: Float) {
        back?.cancel()
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            offset = 0f
            return
        }
        val from = offset
        val side = sign(if (from != 0f) from else velocity)
        val start = SystemClock.uptimeMillis()
        back = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2000
            addUpdateListener {
                val t = (SystemClock.uptimeMillis() - start) / 1000f
                val at = Bounce.at(from, velocity, t)
                // Done when it is home, or when a flick back carries it through the end
                if (at * side < 0f || (t > 0.1f && abs(at) < 0.5f)) {
                    offset = 0f
                    cancel()
                } else {
                    offset = at
                }
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        back?.cancel()
        super.onDetachedFromWindow()
    }
}
