/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.superpage

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.drawToBitmap
import com.limelight.Game
import com.limelight.R
import com.limelight.ui.DeckScale
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.tint.EdgeGradientView
import com.limelight.ui.tint.TintWindow

/**
 * The layout editor's pages at the side of the stream, one at a time. A [DeckPage] lies on a gradient and is
 * a sheet at the bottom (Right) or the top (Left) of a screen that is taller than wide.
 */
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
    val pageNull: SuperPageLayout = LayoutInflater.from(context).inflate(R.layout.page_null, null) as SuperPageLayout
    var pageNow: SuperPageLayout = pageNull
        private set

    /** The side pages open on, while [boxPosition] is what the open one asked for ([openNewPage]). */
    private var home: BoxPosition? = null

    /** Called after a page opens or closes, e.g. to restyle the editor toolbar. */
    var onPageChanged: (() -> Unit)? = null

    // Pages still sliding out. Each finishes on its own, so a page that leaves through the
    // empty page (main panel → layout editor) keeps sliding while the next one comes in.
    private val closingPages = LinkedHashSet<SuperPageLayout>()

    private val ground = EdgeGradientView(context).apply {
        sheet = true
        alpha = 0f
        visibility = View.GONE
    }
    private val streamBackdrop: StreamBackdrop? = if (Build.VERSION.SDK_INT >= 31 && GlassSupport.blur) {
        var c: Context? = context
        while (c is android.content.ContextWrapper && c !is Game) c = c.baseContext
        (c as? Game)?.streamBackdrop
    } else null

    /** What a keyboard or gamepad was on when a page opened over the empty one. */
    private var opener: View? = null

    /** How much of the screen's height the keyboard takes that types into the open page. */
    private var typing = 0

    init {
        if (Build.VERSION.SDK_INT >= 30) superPagesBox.setOnApplyWindowInsetsListener { box, insets ->
            // A window over this one, with a field of its own, has nothing to do with the page
            val now = if (box.hasWindowFocus() && box.findFocus() is EditText) insets.getInsets(WindowInsets.Type.ime()).bottom else 0
            if (now != typing) {
                typing = now
                box.post { makeRoom() }
            }
            insets
        }
        superPagesBox.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if ((right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) && pageNow !== pageNull) {
                superPagesBox.post {
                    pageNow.endAnimator()
                    closingPages.toList().forEach { it.endAnimator() }
                    if (pageNow.parent === superPagesBox) {
                        settle(pageNow)
                        pageNow.translationX = 0f
                        pageNow.translationY = 0f
                    }
                    showGround()
                    onPageChanged?.invoke()
                }
            }
        }
    }

    /** Puts the shade of the pages right over [under], and so below what else lies over that. */
    fun shadeOver(under: View) {
        val host = under.parent as? ViewGroup ?: return
        if (ground.parent === host) return
        (ground.parent as? ViewGroup)?.removeView(ground)
        host.addView(ground, host.indexOfChild(under) + 1, FrameLayout.LayoutParams(0, 0))
    }

    /** Keeps the open page clear of the keyboard: a sheet goes up as it is, a page at the side gets shorter. */
    private fun makeRoom() {
        val page = pageNow as? DeckPage
        val up = if (page != null && page.sheet && page.side == BoxPosition.Right) -typing.toFloat() else 0f
        if (superPagesBox.translationY != up) superPagesBox.animate().translationY(up).setDuration(200)
            .setUpdateListener { ground.translationY = superPagesBox.translationY }.start()
        if (page != null && !page.sheet && page.parent === superPagesBox) settle(page)
    }

    /** Moves the open page, and those opened after it, to that side, the way the Control Deck panel goes there. */
    fun setPosition(position: BoxPosition) {
        if (position == boxPosition) return
        boxPosition = position
        val page = pageNow
        if (page === pageNull || page.parent !== superPagesBox) return
        fadeCopy(page)
        page.endAnimator()
        closingPages.toList().forEach { it.endAnimator() }
        settle(page)
        makeRoom()
        val by = TintWindow.SIDE_DP * context.resources.displayMetrics.density
        page.appear(if (position == BoxPosition.Right) by else -by)
        showGround(TintWindow.ENTER_MS)
        onPageChanged?.invoke()
    }

    /** Leaves a picture of [page] fading where it is, since the page itself goes elsewhere at once. */
    private fun fadeCopy(page: SuperPageLayout) {
        if (!page.isLaidOut || page.width == 0 || page.height == 0) return
        val copy = ImageView(context)
        copy.scaleType = ImageView.ScaleType.FIT_XY
        copy.setImageBitmap(page.drawToBitmap())
        copy.layout(page.left, page.top, page.right, page.bottom)
        copy.translationX = page.translationX
        copy.translationY = page.translationY
        copy.alpha = page.alpha
        superPagesBox.overlay.add(copy)
        copy.animate().alpha(0f).setDuration(TintWindow.LEAVE_MS).withEndAction { superPagesBox.overlay.remove(copy) }.start()
    }

    /** Opens [pageNew] on that side, whichever the others are on. */
    fun openNewPage(pageNew: SuperPageLayout, position: BoxPosition) {
        if (pageNew === pageNow) return
        if (home == null) home = boxPosition
        boxPosition = position
        openNewPage(pageNew)
    }

    /** Opens [page] on the side pages open on, whichever side the open one asked for. */
    fun openAtHome(page: SuperPageLayout) {
        home?.let { boxPosition = it }
        home = null
        openNewPage(page)
    }

    /** Puts [page] where the open one is, as if only what is on that had changed. */
    fun swap(page: SuperPageLayout) {
        val old = pageNow
        if (old === page) return
        if (old === pageNull) return openNewPage(page)
        val byKeys = old.hasFocus() && !superPagesBox.isInTouchMode
        stopTyping(old)
        old.endAnimatorQuietly()
        superPagesBox.removeView(old)
        page.lastPage = old.lastPage
        pageNow = page
        put(page, old.fitToViewport)
        page.put(0f)
        onPageChanged?.invoke()
        if (byKeys) takeFocus()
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

    private fun openPage(pageNew: SuperPageLayout, fitToViewport: Boolean, rememberCurrentPage: Boolean) {
        if (pageNew === pageNow) return

        if (pageNew === pageNull) {
            home?.let { boxPosition = it }
            home = null
        }
        val leaving = pageNow
        val byKeys = !superPagesBox.isInTouchMode
        if (leaving === pageNull) opener = if (byKeys) superPagesBox.rootView.findFocus() else null
        if (rememberCurrentPage) pageNew.lastPage = leaving
        pageNow = pageNew
        if (leaving !== pageNull) leave(leaving)
        if (pageNew !== pageNull) enter(pageNew, fitToViewport)
        showGround()
        onPageChanged?.invoke()
        if (byKeys) superPagesBox.post {
            if (pageNow !== pageNew) return@post
            if (pageNew !== pageNull) takeFocus() else opener?.takeIf { it.isShown }?.requestFocus()
        }
    }

    private fun leave(page: SuperPageLayout) {
        closingPages.add(page)
        stopTyping(page)
        page.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        // From where it is, even halfway in
        page.slide(away(page)) {
            closingPages.remove(page)
            if (page !== pageNow) superPagesBox.removeView(page)
        }
    }

    /** Takes the keyboard on screen away with [page]. */
    private fun stopTyping(page: SuperPageLayout) {
        if (page.findFocus() !is EditText) return
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(page.windowToken, 0)
        page.clearFocus()
    }

    private fun enter(page: SuperPageLayout, fitToViewport: Boolean) {
        // Still on its way out to the same side: it turns round where it is
        val back = page in closingPages && page.side == boxPosition
        if (!back) page.endAnimator()
        closingPages.remove(page)
        put(page, fitToViewport)
        if (!back) page.put(away(page))
        page.slide(0f) {}
    }

    private fun put(page: SuperPageLayout, fitToViewport: Boolean) {
        page.fitToViewport = fitToViewport
        page.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        page.onTwoFingerSwipe = { setPosition(if (it) BoxPosition.Left else BoxPosition.Right) }
        settle(page)
        // Long row descriptions go behind an ⓘ (compact on small screens)
        if (page !is DeckPage) com.limelight.ui.DeckInfoCollapser.attach(page)
    }

    /** Puts [page] in its place in the layout for the side in use and the shape of the screen. */
    private fun settle(page: SuperPageLayout) {
        val right = boxPosition == BoxPosition.Right
        page.side = boxPosition
        val params: FrameLayout.LayoutParams
        if (page is DeckPage) {
            val (w, h) = boxSize()
            page.fit(h > w)
            val hole = cutout()
            val edge = page.ui.dp(if (page.ui.compact) 16 else 28)
            val ends = page.ui.dp(if (page.ui.compact) 12 else 24)
            if (page.sheet) {
                page.maxHeightPx = (h * DeckPage.SHEET_SHARE).toInt()
                params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (right) Gravity.BOTTOM else Gravity.TOP)
                params.setMargins(edge, if (right) 0 else ends + hole.top, edge, if (right) ends else 0)
            } else {
                page.maxHeightPx = 0
                val left = edge + hole.left
                val end = edge + hole.right
                params = FrameLayout.LayoutParams(minOf(page.ui.dp(DeckPage.WIDTH), w - left - end),
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or if (right) Gravity.RIGHT else Gravity.LEFT)
                params.setMargins(left, ends + hole.top, end, maxOf(ends, typing))
            }
        } else {
            params = FrameLayout.LayoutParams(resolvePageWidth(page, page.fitToViewport),
                if (page.wrapHeight) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP or if (right) Gravity.RIGHT else Gravity.LEFT)
            val margin = dpToPx(PAGE_EDGE_MARGIN_DP)
            params.setMargins(margin, margin, margin, margin)
        }
        if (page.parent === superPagesBox) page.layoutParams = params else superPagesBox.addView(page, params)
    }

    /** How far [page] goes from its place to be out of sight. */
    private fun away(page: SuperPageLayout): Float {
        val params = page.layoutParams as? FrameLayout.LayoutParams ?: return 0f
        val by = when {
            !page.sheet -> params.width + params.leftMargin
            page.height > 0 -> page.height + maxOf(params.topMargin, params.bottomMargin)
            else -> (page as DeckPage).maxHeightPx
        }
        return (if (page.side == BoxPosition.Right) by else -by).toFloat()
    }

    /** The shade the open page's words are read on: solid as far as the page goes, then thinning out. */
    private fun showGround(time: Long = 260) {
        val page = pageNow as? DeckPage
        ground.animate().cancel()
        if (page == null) {
            ground.animate().alpha(0f).setDuration(260).withEndAction {
                ground.visibility = View.GONE
                ground.setBlurBackdrop(null, false)
            }.start()
            return
        }
        val right = page.side == BoxPosition.Right
        val edge = when {
            page.sheet -> if (right) EdgeGradientView.Edge.BOTTOM else EdgeGradientView.Edge.TOP
            else -> if (right) EdgeGradientView.Edge.RIGHT else EdgeGradientView.Edge.LEFT
        }
        val params = page.layoutParams as FrameLayout.LayoutParams
        val far = if (page.sheet) maxOf(params.topMargin, params.bottomMargin) + page.maxHeightPx
            else params.width + if (right) params.rightMargin else params.leftMargin
        val size = (far / EdgeGradientView.SOLID).toInt()
        val wide = ViewGroup.LayoutParams.MATCH_PARENT
        ground.layoutParams = FrameLayout.LayoutParams(if (page.sheet) wide else size, if (page.sheet) size else wide,
            when (edge) {
                EdgeGradientView.Edge.BOTTOM -> Gravity.BOTTOM
                EdgeGradientView.Edge.TOP -> Gravity.TOP
                EdgeGradientView.Edge.RIGHT -> Gravity.RIGHT
                EdgeGradientView.Edge.LEFT -> Gravity.LEFT
            })
        if (ground.edge != edge) {
            ground.edge = edge
            ground.alpha = 0f
        }
        ground.visibility = View.VISIBLE
        ground.setBlurBackdrop(streamBackdrop, true)
        ground.animate().alpha(1f).setDuration(time).withEndAction(null).start()
    }

    /** Where the open panel sits once it has slid in (box coordinates), or null when none is open. */
    fun visiblePanelSpan(): IntRange? = visiblePanelArea()?.let { it.left until it.right }

    fun visiblePanelArea(): Rect? {
        val page = pageNow
        if (page === pageNull || page.parent !== superPagesBox) return null
        val p = page.layoutParams as FrameLayout.LayoutParams
        val (w, h) = boxSize()
        if (page.sheet) {
            val tall = (page as DeckPage).maxHeightPx
            return if (page.side == BoxPosition.Right) Rect(p.leftMargin, h - p.bottomMargin - tall, w - p.rightMargin, h - p.bottomMargin)
                else Rect(p.leftMargin, p.topMargin, w - p.rightMargin, p.topMargin + tall)
        }
        val left = if (page.side == BoxPosition.Right) w - p.rightMargin - p.width else p.leftMargin
        return Rect(left, p.topMargin, left + p.width, h - p.bottomMargin)
    }

    /** A keyboard or gamepad is somewhere in the open panel. */
    fun hasFocus(): Boolean = superPagesBox.hasFocus()

    /** Puts a keyboard or gamepad on the first thing in the open panel. */
    fun takeFocus(): Boolean {
        val page = pageNow
        if (page === pageNull) return false
        return (page as? DeckPage)?.ui?.firstFocus?.requestFocus() == true ||
            page.getFocusables(View.FOCUS_FORWARD).firstOrNull()?.requestFocus() == true
    }

    fun returnOperation() {
        pageNow.pageReturn()
    }

    private fun boxSize(): Pair<Int, Int> {
        val screen = context.resources.displayMetrics
        return if (superPagesBox.width > 0) superPagesBox.width to superPagesBox.height
            else screen.widthPixels to screen.heightPixels
    }

    /** What the camera takes from each edge. */
    private fun cutout(): Rect {
        if (Build.VERSION.SDK_INT < 28) return Rect()
        val hole = superPagesBox.rootWindowInsets?.displayCutout ?: return Rect()
        return Rect(hole.safeInsetLeft, hole.safeInsetTop, hole.safeInsetRight, hole.safeInsetBottom)
    }

    private fun resolvePageWidth(page: SuperPageLayout, fitToViewport: Boolean): Int {
        val requestedWidth = dpToPx(page.tag.toString().toInt())
        if (!fitToViewport || superPagesBox.width <= 0) return requestedWidth

        val availableWidth = superPagesBox.width - dpToPx(PAGE_EDGE_MARGIN_DP * 2)
        return requestedWidth.coerceAtMost(availableWidth.coerceAtLeast(1))
    }

    private fun dpToPx(dp: Int): Int = DeckScale.dp(context, dp.toFloat()) // smaller on phones

    companion object {
        private const val PAGE_EDGE_MARGIN_DP = 20
    }
}
