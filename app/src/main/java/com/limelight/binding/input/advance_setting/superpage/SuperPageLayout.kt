/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.superpage

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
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
    private var animator: ObjectAnimator? = null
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
     * Slides the page from so far off its place in the layout to so far off it. At rest that is 0, so a
     * keyboard's focus, which goes by the layout alone, finds the page where it is seen.
     */
    fun slide(from: Float, to: Float, onEnd: () -> Unit) {
        val property = if (sheet) View.TRANSLATION_Y else View.TRANSLATION_X
        if (sheet) translationX = 0f else translationY = 0f
        val next = ObjectAnimator.ofFloat(this, property, from, to).apply {
            duration = 300
            interpolator = AccelerateDecelerateInterpolator()
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) animator = null
                    disableTouch = false
                    property.set(this@SuperPageLayout, to)
                    onEnd()
                }
            })
        }
        property.set(this, from)
        animator = next
        disableTouch = true
        next.start()
    }

    /** Stops the running slide where it is, without its end actions. */
    fun endAnimatorQuietly() {
        val currentAnimator = animator ?: return
        animator = null
        currentAnimator.removeAllListeners()
        currentAnimator.cancel()
        disableTouch = false
    }

    fun endAnimator() {
        val currentAnimator = animator ?: return
        animator = null
        currentAnimator.end()
    }

    companion object {
        private const val SWIPE_THRESHOLD = 70
    }
}
