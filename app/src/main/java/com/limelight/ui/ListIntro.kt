package com.limelight.ui

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.widget.AbsListView

/**
 * Coming back from a stream: the stream is swept away by the lists' grey (Game), then the PC or
 * app list draws itself in on that grey: header items, the divider from the left, then the cards.
 */
object ListIntro {
    /** Set by the stream as it sweeps out; the list that comes up next plays the intro once. */
    @JvmField
    var pending = false

    private const val ITEM_MS = 260L
    private const val HEADER_STEP_MS = 40L
    private const val DIVIDER_DELAY_MS = 80L
    private const val DIVIDER_MS = 360L
    private const val CARDS_DELAY_MS = 180L
    private const val CARD_STEP_MS = 35L

    @JvmStatic
    fun playIfPending(header: ViewGroup?, divider: View?, gridContainer: ViewGroup?) {
        if (!pending) return
        pending = false
        val density = (header ?: divider ?: gridContainer)?.resources?.displayMetrics?.density ?: return
        val ease = DecelerateInterpolator(1.6f)

        header?.let {
            var delay = 0L
            for (i in 0 until it.childCount) {
                val child = it.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue
                child.alpha = 0f
                child.translationY = -6 * density
                child.animate().alpha(1f).translationY(0f).setStartDelay(delay)
                    .setDuration(ITEM_MS).setInterpolator(ease).start()
                delay += HEADER_STEP_MS
            }
        }
        divider?.let {
            it.pivotX = 0f
            it.scaleX = 0f
            it.animate().scaleX(1f).setStartDelay(DIVIDER_DELAY_MS).setDuration(DIVIDER_MS)
                .setInterpolator(DecelerateInterpolator(2f)).start()
        }
        gridContainer?.let { container ->
            // The cards may not be laid out yet: hide the grid now, stagger its cards on first draw
            container.alpha = 0f
            container.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    container.viewTreeObserver.removeOnPreDrawListener(this)
                    val grid = findList(container)
                    container.alpha = 1f
                    if (grid == null || grid.childCount == 0) {
                        container.alpha = 0f
                        container.animate().alpha(1f).setStartDelay(CARDS_DELAY_MS)
                            .setDuration(ITEM_MS).setInterpolator(ease).start()
                        return true
                    }
                    for (i in 0 until grid.childCount) {
                        val card = grid.getChildAt(i)
                        card.alpha = 0f
                        card.translationY = 12 * density
                        card.animate().alpha(1f).translationY(0f)
                            .setStartDelay(CARDS_DELAY_MS + i * CARD_STEP_MS)
                            .setDuration(ITEM_MS).setInterpolator(ease).start()
                    }
                    return true
                }
            })
        }
    }

    private fun findList(v: View): AbsListView? {
        if (v is AbsListView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findList(v.getChildAt(i))?.let { return it }
        return null
    }
}
