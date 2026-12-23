/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.superpage

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

import com.limelight.R

class SuperPagesController(
    private val superPagesBox: FrameLayout,
    private val context: Context
) {
    enum class BoxPosition {
        Right,
        Left
    }

    var boxPosition = BoxPosition.Right
        private set
    private val rightListener: SuperPageLayout.DoubleFingerSwipeListener
    private val leftListener: SuperPageLayout.DoubleFingerSwipeListener
    val pageNull: SuperPageLayout
    var pageNow: SuperPageLayout
        private set

    /** Called after a page opens or closes, e.g. to restyle the editor toolbar. */
    var onPageChanged: (() -> Unit)? = null

    private var openingPage: SuperPageLayout? = null
    // Pages still sliding out. Each finishes on its own, so a page that leaves through the
    // empty page (main panel → layout editor) keeps sliding while the next one comes in.
    private val closingPages = LinkedHashSet<SuperPageLayout>()

    init {
        rightListener = object : SuperPageLayout.DoubleFingerSwipeListener {
            override fun onRightSwipe() {}
            override fun onLeftSwipe() {
                setPosition(BoxPosition.Left)
            }
        }
        leftListener = object : SuperPageLayout.DoubleFingerSwipeListener {
            override fun onRightSwipe() {
                setPosition(BoxPosition.Right)
            }
            override fun onLeftSwipe() {}
        }
        pageNull = LayoutInflater.from(context).inflate(R.layout.page_null, null) as SuperPageLayout
        pageNow = pageNull
        superPagesBox.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) &&
                pageNow.parent === superPagesBox) {
                openingPage?.endAnimator()
                closingPages.toList().forEach { it.endAnimator() }
                pageNow.layoutParams = pageNow.layoutParams.apply {
                    width = resolvePageWidth(pageNow, pageNow.fitToViewport)
                }
                pageNow.x = getVisiblePosition(pageNow).toFloat()
            }
        }
    }

    fun setPosition(position: BoxPosition) {
        openingPage?.endAnimator()
        closingPages.toList().forEach { it.endAnimator() }

        val previousPosition = getVisiblePosition(pageNow)
        boxPosition = position
        val nextPosition = getVisiblePosition(pageNow)
        openingPage = pageNow
        pageNow.startAnimator(previousPosition.toFloat(), nextPosition.toFloat(), object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                pageNow.x = nextPosition.toFloat()
                val doubleFingerSwipeListener = if (boxPosition == BoxPosition.Right) rightListener else leftListener
                pageNow.setDoubleFingerSwipeListener(doubleFingerSwipeListener)
                openingPage = null
            }
        })
        onPageChanged?.invoke()
    }

    fun openNewPage(pageNew: SuperPageLayout) {
        openNewPage(pageNew, fitToViewport = false)
    }

    fun openNewPage(pageNew: SuperPageLayout, fitToViewport: Boolean) {
        openPage(pageNew, fitToViewport, rememberCurrentPage = true)
    }

    fun returnToPreviousPage(page: SuperPageLayout) {
        if (page !== pageNow) return
        val previousPage = page.lastPage ?: return
        openPage(previousPage, fitToViewport = previousPage.fitToViewport, rememberCurrentPage = false)
    }

    private fun openPage(
        pageNew: SuperPageLayout,
        fitToViewport: Boolean,
        rememberCurrentPage: Boolean
    ) {
        if (pageNew === pageNow) return

        // A page coming back while it still slides out jumps to its end first
        if (pageNew in closingPages) pageNew.endAnimator()
        val leaving = pageNow
        // The page now leaving starts from where it is, even halfway in
        val closingPagePreviousPosition = leaving.x
        leaving.endAnimatorQuietly()
        if (openingPage === leaving) openingPage = null
        openingPage?.endAnimator()

        val closingPageNextPosition = getHidePosition(leaving)
        closingPages.add(leaving)
        leaving.startAnimator(closingPagePreviousPosition, closingPageNextPosition.toFloat(), object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                leaving.x = closingPageNextPosition.toFloat()
                closingPages.remove(leaving)
                if (leaving !== pageNow) superPagesBox.removeView(leaving)
            }
        })

        openingPage = pageNew
        pageNew.fitToViewport = fitToViewport
        val layoutParams = FrameLayout.LayoutParams(
            resolvePageWidth(openingPage!!, fitToViewport),
            if (pageNew.wrapHeight) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        ).apply {
            topMargin = dpToPx(20)
            bottomMargin = dpToPx(20)
        }
        if (openingPage!!.parent === superPagesBox) {
            openingPage!!.layoutParams = layoutParams
        } else {
            superPagesBox.addView(openingPage, layoutParams)
        }
        // Long row descriptions go behind an ⓘ (compact on small screens)
        com.limelight.ui.DeckInfoCollapser.attach(openingPage!!)
        openingPage!!.setDoubleFingerSwipeListener(if (boxPosition == BoxPosition.Right) rightListener else leftListener)
        val previousPosition = getHidePosition(openingPage!!)
        val nextPosition = getVisiblePosition(openingPage!!)
        openingPage!!.x = previousPosition.toFloat()

        val opening = openingPage!!
        opening.startAnimator(previousPosition.toFloat(), nextPosition.toFloat(), object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                opening.x = nextPosition.toFloat()
                if (openingPage === opening) openingPage = null
            }
        })

        if (rememberCurrentPage) {
            pageNew.lastPage = pageNow
        }
        pageNow = pageNew
        onPageChanged?.invoke()
    }

    /** Where the open panel sits once it has slid in (box coordinates), or null when none is open. */
    fun visiblePanelSpan(): IntRange? = visiblePanelArea()?.let { it.left until it.right }

    fun visiblePanelArea(): Rect? {
        if (pageNow === pageNull || pageNow.parent !== superPagesBox) return null
        val x = getVisiblePosition(pageNow)
        val margin = dpToPx(20)
        return Rect(x, margin, x + pageWidth(pageNow), superPagesBox.height - margin)
    }

    /** A keyboard or gamepad is somewhere in the open panel. */
    fun hasFocus(): Boolean = superPagesBox.hasFocus()

    /** Puts a keyboard or gamepad on the first thing in the open panel. */
    fun takeFocus(): Boolean = pageNow !== pageNull &&
        pageNow.getFocusables(View.FOCUS_FORWARD).firstOrNull()?.requestFocus() == true

    fun returnOperation() {
        pageNow.pageReturn()
    }

    private fun getHidePosition(page: SuperPageLayout): Int {
        return if (boxPosition == BoxPosition.Right) {
            superPagesBox.width
        } else {
            -pageWidth(page)
        }
    }

    private fun getVisiblePosition(page: SuperPageLayout): Int {
        return if (boxPosition == BoxPosition.Right) {
            superPagesBox.width - dpToPx(PAGE_EDGE_MARGIN_DP) - pageWidth(page)
        } else {
            dpToPx(PAGE_EDGE_MARGIN_DP)
        }
    }

    private fun resolvePageWidth(page: SuperPageLayout, fitToViewport: Boolean): Int {
        val requestedWidth = requestedPageWidth(page)
        if (!fitToViewport || superPagesBox.width <= 0) return requestedWidth

        val availableWidth = superPagesBox.width - dpToPx(PAGE_EDGE_MARGIN_DP * 2)
        return requestedWidth.coerceAtMost(availableWidth.coerceAtLeast(1))
    }

    private fun pageWidth(page: SuperPageLayout): Int {
        val layoutWidth = page.layoutParams?.width ?: 0
        return layoutWidth.takeIf { it > 0 } ?: requestedPageWidth(page)
    }

    private fun requestedPageWidth(page: SuperPageLayout): Int =
        dpToPx(page.tag.toString().toInt())

    private fun dpToPx(dp: Int): Int {
        return com.limelight.ui.DeckScale.dp(context, dp.toFloat()) // smaller on phones
    }

    companion object {
        private const val PAGE_EDGE_MARGIN_DP = 20
    }
}
