package com.limelight.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.RectF
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout

/**
 * Artemis KR: PC list → app list. The PC card's monitor icon grows until its "screen" fills the
 * display, and the app list opens behind that screen. Coming back plays it in reverse, so the
 * app list seems to shrink back into the monitor.
 *
 * The screen of ic_computer is x 3..21, y 4..16 of its 24-unit viewport.
 */
class ScreenZoomTransition(private val activity: Activity) {
    private var overlay: View? = null
    private var lastIcon: View? = null
    private var running: ValueAnimator? = null

    /** Whether the system's animator scale allows animations ("remove animations" is off). */
    fun enabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return ValueAnimator.areAnimatorsEnabled()
        return Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }

    /** Zooms into [icon]'s screen, then runs [onCovered] (start the next activity without its own animation). */
    fun zoomIn(card: View, icon: View, onCovered: Runnable) {
        if (!enabled() || !icon.isAttachedToWindow) { onCovered.run(); return }
        cancel()
        lastIcon = icon
        val decor = activity.window.decorView as ViewGroup
        val content = contentRoot() ?: run { onCovered.run(); return }
        val from = screenRect(icon, decor)
        val ov = makeOverlay(decor)
        // A short press first, then the zoom.
        card.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).withEndAction {
            card.scaleX = 1f; card.scaleY = 1f
            run(content, ov, from, decor, forward = true) {
                onCovered.run()
            }
        }.start()
    }

    /** Back from the app list: the full-screen cover shrinks into the monitor icon again. */
    fun zoomOutIfCovered() {
        val ov = overlay ?: return
        val decor = activity.window.decorView as ViewGroup
        val content = contentRoot()
        val icon = lastIcon
        if (content == null || icon == null || !icon.isAttachedToWindow || !enabled()) {
            reset(); return
        }
        run(content, ov, screenRect(icon, decor), decor, forward = false) { reset() }
    }

    fun reset() {
        running?.cancel()
        running = null
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
        contentRoot()?.apply {
            scaleX = 1f; scaleY = 1f; translationX = 0f; translationY = 0f; alpha = 1f
        }
    }

    private fun cancel() {
        running?.cancel()
        running = null
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
    }

    private fun contentRoot(): View? =
        (activity.findViewById<ViewGroup>(android.R.id.content))?.getChildAt(0)

    private fun screenRect(icon: View, decor: View): RectF {
        val iconLoc = IntArray(2); icon.getLocationInWindow(iconLoc)
        val decorLoc = IntArray(2); decor.getLocationInWindow(decorLoc)
        val x = (iconLoc[0] - decorLoc[0]).toFloat()
        val y = (iconLoc[1] - decorLoc[1]).toFloat()
        val w = icon.width.toFloat()
        val h = icon.height.toFloat()
        return RectF(x + w * 3f / 24f, y + h * 4f / 24f, x + w * 21f / 24f, y + h * 16f / 24f)
    }

    private fun makeOverlay(decor: ViewGroup): View {
        val ov = View(activity).apply {
            setBackgroundColor(SCREEN_COLOR)
            pivotX = 0f; pivotY = 0f
            elevation = 1000f
            isClickable = true // swallow touches while covering
        }
        decor.addView(ov, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay = ov
        return ov
    }

    private fun run(content: View, ov: View, rect: RectF, decor: View, forward: Boolean, end: () -> Unit) {
        val fullW = decor.width.toFloat().coerceAtLeast(1f)
        val fullH = decor.height.toFloat().coerceAtLeast(1f)
        val c = IntArray(2); content.getLocationInWindow(c)
        val d = IntArray(2); decor.getLocationInWindow(d)
        val offX = (c[0] - d[0]).toFloat()
        val offY = (c[1] - d[1]).toFloat()
        // The content zooms about the monitor screen's centre and drifts so that centre ends mid-screen.
        content.pivotX = rect.centerX() - offX
        content.pivotY = rect.centerY() - offY
        val colors = ArgbEvaluator()
        val anim = ValueAnimator.ofFloat(if (forward) 0f else 1f, if (forward) 1f else 0f)
        anim.duration = if (forward) 340L else 300L
        anim.interpolator = if (forward) PathInterpolator(0.4f, 0f, 0.2f, 1f) else DecelerateInterpolator(1.5f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            val w = rect.width() + (fullW - rect.width()) * t
            val h = rect.height() + (fullH - rect.height()) * t
            val left = rect.left * (1 - t)
            val top = rect.top * (1 - t)
            ov.scaleX = w / fullW
            ov.scaleY = h / fullH
            ov.translationX = left
            ov.translationY = top
            ov.setBackgroundColor(colors.evaluate(t, SCREEN_COLOR, PAGE_COLOR) as Int)
            val k = w / rect.width()
            content.scaleX = k
            content.scaleY = k
            content.translationX = (fullW / 2f - rect.centerX()) * t
            content.translationY = (fullH / 2f - rect.centerY()) * t
            // The rest of the page fades out over the second half.
            content.alpha = (1f - (t - 0.35f) / 0.5f).coerceIn(0f, 1f)
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) { cancelled = true }
            override fun onAnimationEnd(animation: Animator) {
                if (running === animation) running = null
                if (!cancelled) end()
            }
        })
        running = anim
        anim.start()
    }

    companion object {
        /** The monitor's inside on a card: the page plus the card's 8% white. */
        private const val SCREEN_COLOR = 0xFF2B2B2B.toInt()
        /** The app list's background. */
        private const val PAGE_COLOR = 0xFF1A1A1A.toInt()
    }
}
