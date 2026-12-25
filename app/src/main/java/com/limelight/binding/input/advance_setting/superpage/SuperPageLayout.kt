/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.superpage

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import com.limelight.ui.glass.WindowMotion.Calm
import com.limelight.ui.tint.Ticker
import com.limelight.ui.tint.TintFeel
import com.limelight.ui.tint.TintWindow
import kotlin.math.abs

open class SuperPageLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    interface ReturnListener {
        fun returnCallBack()
    }

    private var startX = 0f
    private var startY = 0f
    private var isTwoFingerSwipe = false
    private var isSwipeActionDone = false
    /** Two fingers swept over the page: to the left or, on a sheet, up. */
    internal var onTwoFingerSwipe: ((toLeft: Boolean) -> Unit)? = null
    private var returnListener: ReturnListener? = null
    private var disableTouch = false
    /** How far off its place it is, in pixels, and how much of it is there. */
    private val place = Calm(0.5)
    private val seen = Calm(0.004).apply { x = 1.0; to = 1.0 }
    private val ticker = Ticker(context, ::step)
    private var coming = true
    /** What to do once it is there; null: it does not move. */
    private var onEnd: (() -> Unit)? = null
    var lastPage: SuperPageLayout? = null
    internal var fitToViewport = false
    /** As tall as its content (up to the screen) instead of the full screen height. */
    var wrapHeight = false
    /** Lies across the screen, at the bottom or the top, instead of at its side. */
    open val sheet: Boolean get() = false
    /** The side it was last opened on, where it also goes away. */
    internal var side = SuperPagesController.BoxPosition.Right

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (disableTouch) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> isTwoFingerSwipe = false
            MotionEvent.ACTION_POINTER_DOWN -> if (ev.pointerCount == 2) {
                isTwoFingerSwipe = true
                isSwipeActionDone = false
                startX = ev.getX(1)
                startY = ev.getY(1)
            }
            MotionEvent.ACTION_MOVE -> if (abs(swept(ev)) > SWIPE_THRESHOLD) return true
            MotionEvent.ACTION_POINTER_UP -> if (ev.pointerCount == 2) isTwoFingerSwipe = false
        }
        return super.onInterceptTouchEvent(ev)
    }

    /** Not for this page: a list on it that already scrolls would keep two fingers from moving a sheet. */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        parent?.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    private fun swept(ev: MotionEvent): Float = when {
        !isTwoFingerSwipe || ev.pointerCount != 2 -> 0f
        sheet -> ev.getY(1) - startY
        else -> ev.getX(1) - startX
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isTwoFingerSwipe || onTwoFingerSwipe == null) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val by = swept(event)
                if (abs(by) > SWIPE_THRESHOLD && !isSwipeActionDone) {
                    isSwipeActionDone = true
                    onTwoFingerSwipe!!(by < 0)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> isTwoFingerSwipe = false
        }
        return true
    }

    fun pageReturn() {
        returnListener?.returnCallBack()
    }

    fun setPageReturnListener(listener: ReturnListener?) {
        this.returnListener = listener
    }

    /**
     * Slides the page to so far off its place in the layout, from where it is just now and as fast as it goes. At rest that is 0,
     * so a keyboard's focus, which goes by the layout alone, finds the page where it is seen.
     */
    internal fun slide(to: Float, onEnd: () -> Unit) {
        seen.to = 1.0
        place.to = to.toDouble()
        coming = to == 0f
        move(onEnd)
    }

    /** Puts the page so far off its place, for a [slide] that begins there. */
    internal fun put(from: Float) {
        endAnimatorQuietly()
        place.to = from.toDouble()
        place.settle()
        show()
    }

    /** Fades in at its place from so far off it, as a page at the side of a [TintWindow] does. */
    internal fun appear(from: Float) {
        put(from)
        seen.x = 0.0
        slide(0f) {}
    }

    private fun move(end: () -> Unit) {
        onEnd = end
        disableTouch = true
        show()
        ticker.go()
    }

    private fun step(t: Double): Boolean {
        val response = TintFeel.response(coming)
        place.step(t, response)
        seen.step(t, response)
        show()
        // It takes a finger before the last of its way, which is long
        if (coming && abs(place.x) < SETTLED * resources.displayMetrics.density) disableTouch = false
        if (!place.still || !seen.still) return true
        finish()
        return false
    }

    private fun show() {
        val by = place.x.toFloat()
        translationX = if (sheet) 0f else by
        translationY = if (sheet) by else 0f
        alpha = seen.x.toFloat()
    }

    private fun finish() {
        val end = onEnd
        onEnd = null
        disableTouch = false
        end?.invoke()
    }

    /** Stops the running slide where it is, without its end actions. */
    fun endAnimatorQuietly() {
        if (onEnd == null) return
        ticker.stop()
        onEnd = null
        seen.x = 1.0
        seen.settle()
        place.to = place.x
        place.settle()
        alpha = 1f
        disableTouch = false
    }

    fun endAnimator() {
        if (onEnd == null) return
        ticker.stop()
        place.settle()
        seen.settle()
        show()
        finish()
    }

    companion object {
        private const val SWIPE_THRESHOLD = 70
        /** So close to its place, in dp, what is on it can be hit. */
        private const val SETTLED = 24
    }
}
