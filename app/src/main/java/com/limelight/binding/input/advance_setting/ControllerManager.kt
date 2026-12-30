/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import com.limelight.Game
import com.limelight.R
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.element.ElementController
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper
import com.limelight.binding.input.advance_setting.superpage.SuperPagesController

class ControllerManager(layout: FrameLayout, context: Context) {
    private val advanceSettingView: FrameLayout?
    private val fatherLayout: FrameLayout?
    var pageConfigController: PageConfigController? = null
        get() {
            if (field == null) {
                field = PageConfigController(this, context)
            }
            return field
        }
        private set
    var touchController: TouchController? = null
        get() {
            if (field == null) {
                val layerElement =
                    advanceSettingView!!.findViewById<FrameLayout>(R.id.layer_2_element)
                field = TouchController(
                    context as? Game,
                    this,
                    layerElement.findViewById<View>(R.id.element_touch_view)
                )
            }
            return field
        }
        private set
    var superPagesController: SuperPagesController? = null
        get() {
            if (field == null) {
                val superPagesBox =
                    advanceSettingView!!.findViewById<FrameLayout>(R.id.super_pages_box)
                field = SuperPagesController(superPagesBox, context)
            }
            return field
        }
        private set
    var superConfigDatabaseHelper: SuperConfigDatabaseHelper? = null
        get() {
            if (field == null) {
                field = SuperConfigDatabaseHelper(context)
            }
            return field
        }
        private set
    var elementController: ElementController? = null
        get() {
            if (field == null) {
                val layerElement =
                    advanceSettingView!!.findViewById<FrameLayout>(R.id.layer_2_element)!!
                field = ElementController(this, layerElement, context)
            }
            return field
        }
        private set
    val deckPanel: DeckPanel
    private val context: Context

    init {
        advanceSettingView = layout.findViewById<FrameLayout?>(R.id.advance_setting_view)
        this.fatherLayout = layout
        this.context = context
        deckPanel = DeckPanel(context, this)
    }


    fun refreshLayout() {
        this.pageConfigController!!.initConfig()
    }

    private var shownTarget = advanceSettingView?.visibility == View.VISIBLE
    private var fadeAnimator: ValueAnimator? = null

    /**
     * 隐藏王冠功能界面
     */
    @JvmOverloads
    fun hide(animate: Boolean = true) = setOverlayVisible(false, animate)

    /**
     * 显示王冠功能界面
     */
    @JvmOverloads
    fun show(animate: Boolean = true) = setOverlayVisible(true, animate)

    fun isVisible(): Boolean = shownTarget

    private fun setOverlayVisible(visible: Boolean, animate: Boolean) {
        val view = advanceSettingView ?: return
        val wasTarget = shownTarget
        shownTarget = visible
        val shouldAnimate = animate && animationsEnabled()
        if (!visible) {
            if (wasTarget && view.visibility == View.VISIBLE) cancelLayerTouches()
            (view as? DeckOverlayLayout)?.touchesBlocked = true
        } else {
            (view as? DeckOverlayLayout)?.touchesBlocked = false
        }
        val running = fadeAnimator
        if (running != null && wasTarget == visible) return
        // Clear before cancel() so the synchronous onAnimationEnd callback ignores the stale animator.
        fadeAnimator = null
        running?.cancel()

        val targetAlpha = if (visible) 1f else 0f
        if (!shouldAnimate) {
            view.alpha = targetAlpha
            view.visibility = if (visible) View.VISIBLE else View.GONE
            return
        }
        val startAlpha = if (view.visibility == View.VISIBLE) view.alpha else 0f
        if (visible && view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        } else if (!visible && view.visibility != View.VISIBLE) {
            view.alpha = 0f
            return
        }
        val distance = abs(targetAlpha - startAlpha)
        if (distance < 0.01f) {
            view.alpha = targetAlpha
            if (!visible) view.visibility = View.GONE
            return
        }
        val fullDuration = if (visible) FADE_IN_MS else FADE_OUT_MS
        val anim = ValueAnimator.ofFloat(startAlpha, targetAlpha).apply {
            duration = (fullDuration * distance).toLong().coerceAtLeast(1L)
            interpolator = if (visible) DecelerateInterpolator() else AccelerateDecelerateInterpolator()
            addUpdateListener { view.alpha = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (fadeAnimator !== animation) return
                    fadeAnimator = null
                    view.alpha = targetAlpha
                    if (!visible) view.visibility = View.GONE
                }
            })
        }
        fadeAnimator = anim
        anim.start()
    }

    private fun cancelLayerTouches() {
        val layer = advanceSettingView?.findViewById<View>(R.id.layer_2_element) ?: return
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        try {
            layer.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    private fun animationsEnabled(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ValueAnimator.areAnimatorsEnabled()
        else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    internal companion object {
        const val FADE_IN_MS = 180L
        const val FADE_OUT_MS = 160L
    }
}

/** Overlay container that stops taking touches while Control Deck is fading out. */
class DeckOverlayLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {
    var touchesBlocked = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean =
        if (touchesBlocked) false else super.dispatchTouchEvent(ev)
}
