/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import com.limelight.R
import com.limelight.ui.UiDismissKeyHandler
import com.limelight.ui.glass.WindowMotion.Calm
import com.limelight.ui.tint.Ticker
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintBar
import com.limelight.ui.tint.TintFeel
import com.limelight.ui.tint.TintUi
import kotlin.math.roundToInt

/**
 * What floats over the stream while the layout is edited:
 * 1) The toolbar (panel, several, quick keys, grid, theme, undo, redo, done)
 * 2) The bar at the selected button (key, size, icon, copy style, duplicate, delete, more)
 * 3) The bar for several buttons at once, at the bottom
 * 4) The keys to give to one button after another, at the bottom too
 * 5) The small windows that open from any of the bars ([EditPopovers])
 */
class CrownFloatingToolbarController(
    private val context: Context,
    private val elementController: ElementController
) {
    private val ui = TintUi.over(context)

    private data class QuickKeyChip(val label: String, val tag: String)

    private var activePopover: ViewGroup? = null
    private var popoverOpener: View? = null
    private val popoverFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, focus ->
        val popover = activePopover ?: return@OnGlobalFocusChangeListener
        if (!isWithin(focus, popover)) requestPopoverFocus(popover)
    }

    private val overlayRoot = object : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (activePopover != null && UiDismissKeyHandler.handle(event.action, event.keyCode, ::dismissPopovers)) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnGlobalFocusChangeListener(popoverFocusListener)
            stopAllSprings()
            super.onDetachedFromWindow()
        }
    }.apply {
        visibility = View.GONE
        isClickable = false
        isFocusable = false
    }

    // The toolbar
    private val topBar = TintBar(ui)
    private lateinit var topGrip: TintBar.Item
    private lateinit var panelItem: TintBar.Item
    private lateinit var multiItem: TintBar.Item
    private lateinit var tapBindItem: TintBar.Item
    private lateinit var gridItem: TintBar.Item
    private lateinit var glassItem: TintBar.Item
    private lateinit var undoItem: TintBar.Item
    private lateinit var redoItem: TintBar.Item
    private var topBarFolded = false
    /** Where the toolbar was dragged to, by the middle of its top edge; null: it goes where there is room. */
    private var topBarPlace: PointF? = null
    /** Where the toolbar is, or is on its way to. */
    private val topBarAt = Rect()

    // The bar at the selected button
    private val contextualBar = TintBar(ui)
    private lateinit var ctxKey: TintBar.Item
    private lateinit var ctxSize: TintBar.Item
    private lateinit var ctxIcon: TintBar.Item
    private lateinit var ctxBrush: TintBar.Item

    /** The small window that is open, and the button it is about. */
    private var popover: EditPopovers.Window? = null
    private var popoverItem: TintBar.Item? = null
    private var popoverElement: Element? = null
    private val popovers = EditPopovers(context, elementController)

    /** One of the two bars at the bottom of the screen, which can be dragged away from there. */
    private class BottomBar(val view: View) {
        /** How far it was dragged. */
        val moved = PointF()
        /** Where it is, or will be once it is shown. */
        val at = Rect()
        /** Faded out while a button is dragged; it fades back in rather than sliding up again. */
        var hiddenForDrag = false
    }

    // The bar for several buttons at once
    private val multiItems = TintBar(ui)
    private val multiBar = BottomBar(multiItems)
    private lateinit var multiCount: TextView
    /** Those that need two buttons to do anything, and those that need one. */
    private val forTwo = ArrayList<TintBar.Item>()
    private val forOne = ArrayList<TintBar.Item>()
    private val multiWindows = ArrayList<TintBar.Item>()

    // The keys to give to one button after another
    private val keyHint = TintBar(ui)
    private val keyStrip = TintBar(ui)
    private val keyBar = BottomBar(ui.column(8).apply { gravity = Gravity.CENTER_HORIZONTAL })
    private val keyItems = ArrayList<Pair<String, TintBar.Item>>()
    private val quickKeyChips = listOf(
        QuickKeyChip("W", "k${KeyEvent.KEYCODE_W}"),
        QuickKeyChip("A", "k${KeyEvent.KEYCODE_A}"),
        QuickKeyChip("S", "k${KeyEvent.KEYCODE_S}"),
        QuickKeyChip("D", "k${KeyEvent.KEYCODE_D}"),
        QuickKeyChip("Space", "k${KeyEvent.KEYCODE_SPACE}"),
        QuickKeyChip("Shift", "k${KeyEvent.KEYCODE_SHIFT_LEFT}"),
        QuickKeyChip("Ctrl", "k${KeyEvent.KEYCODE_CTRL_LEFT}"),
        QuickKeyChip("Alt", "k${KeyEvent.KEYCODE_ALT_LEFT}"),
        QuickKeyChip("E", "k${KeyEvent.KEYCODE_E}"),
        QuickKeyChip("F", "k${KeyEvent.KEYCODE_F}"),
        QuickKeyChip("R", "k${KeyEvent.KEYCODE_R}"),
        QuickKeyChip("Q", "k${KeyEvent.KEYCODE_Q}"),
        QuickKeyChip("C", "k${KeyEvent.KEYCODE_C}"),
        QuickKeyChip("Tab", "k${KeyEvent.KEYCODE_TAB}"),
        QuickKeyChip("Esc", "k${KeyEvent.KEYCODE_ESCAPE}"),
        QuickKeyChip("LMB", "m1"),
        QuickKeyChip("RMB", "m3"),
        QuickKeyChip("MMB", "m2"),
        QuickKeyChip("Wheel↑", "SU"),
        QuickKeyChip("Wheel↓", "SD"),
        QuickKeyChip("GP A", "g4096"),
        QuickKeyChip("GP B", "g8192"),
        QuickKeyChip("GP X", "g16384"),
        QuickKeyChip("GP Y", "g32768"),
        QuickKeyChip("LB", "g256"),
        QuickKeyChip("RB", "g512"),
        QuickKeyChip("LT", "lt"),
        QuickKeyChip("RT", "rt"),
        QuickKeyChip("↑", "g1"),
        QuickKeyChip("↓", "g2"),
        QuickKeyChip("←", "g4"),
        QuickKeyChip("→", "g8"),
        QuickKeyChip("Start", "g16"),
        QuickKeyChip("Back", "g32"),
        QuickKeyChip("LS", "g64"),
        QuickKeyChip("RS", "g128"),
        QuickKeyChip("KB", "PKS")
    )

    // While the buttons of a group are chosen
    private val groupItems = TintBar(ui)
    private val groupBar = BottomBar(groupItems)
    private lateinit var groupCount: TextView
    private var choosing = false

    private var isDraggingElement = false
    private var contextualOffsetX = 0f
    private var contextualOffsetY = 0f

    init {
        buildTopBar()
        buildContextualBar()
        buildMultiBar()
        buildKeyBar()
        buildGroupBar()
    }

    fun attachTo(hostContainer: ViewGroup, insertIndex: Int) {
        val currentParent = overlayRoot.parent as? ViewGroup
        if (currentParent === hostContainer) return
        currentParent?.removeView(overlayRoot)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        val safeIndex = insertIndex.coerceIn(0, hostContainer.childCount)
        hostContainer.addView(overlayRoot, safeIndex, params)
    }

    fun onModeChanged(mode: ElementController.Mode) {
        val was = choosing
        choosing = mode == ElementController.Mode.Select && elementController.pickingFor != null
        if (choosing) {
            dismissPopovers()
            barElement = null
            fadeHide(topBar)
            fadeHide(contextualBar)
            show(multiBar, false)
            show(keyBar, false)
            refresh()
            if (!overlayRoot.isInTouchMode) overlayRoot.post { takeFocus() }
        } else if (was && mode == ElementController.Mode.Edit) {
            show(groupBar, false)
            fadeShow(topBar)
            refresh()
        } else if (mode == ElementController.Mode.Edit) {
            val rootSpring = springOf(overlayRoot)
            val returning = rootSpring.hiding && overlayRoot.visibility == View.VISIBLE
            overlayRoot.visibility = View.VISIBLE
            if (returning) {
                rootSpring.animateTo(0f, 0f, 1f, open = true)
            } else {
                rootSpring.cancel()
                rootSpring.jumpTo(0f, 0f, 1f)
            }
            isDraggingElement = false
            contextualOffsetX = 0f
            contextualOffsetY = 0f
            topBarPlace = null
            multiBar.moved.set(0f, 0f)
            keyBar.moved.set(0f, 0f)
            groupBar.moved.set(0f, 0f)
            foldTopBar(false)
            refresh()
            dropInTopBar()
            overlayRoot.doOnLayout {
                if (overlayRoot.isShown && !elementController.isInfoPageVisible() &&
                    activePopover == null && !overlayRoot.hasFocus()) {
                    takeFocus()
                }
            }
        } else {
            dismissPopovers()
            // The menu can be anywhere on screen, so it fades out where it is
            if (overlayRoot.visibility == View.VISIBLE) {
                springOf(overlayRoot).animateTo(targetAlpha = 0f, open = false, isHiding = true) {
                    overlayRoot.visibility = View.GONE
                    springOf(overlayRoot).jumpTo(0f, 0f, 1f)
                    foldTopBar(false)
                }
            } else {
                foldTopBar(false)
                overlayRoot.visibility = View.GONE
            }
        }
    }

    // Spring physics shared across all editor bars and popovers so mid-flight reversals stay smooth.
    private val springs = HashMap<View, ViewSpring>()

    private class ViewSpring(private val view: View) {
        private val tx = Calm(0.25)
        private val ty = Calm(0.25)
        private val a = Calm(0.004)
        private var response = TintFeel.OpenResponse
        private var onEnd: (() -> Unit)? = null
        var hiding = false
            private set

        private val ticker = Ticker(view.context) { t ->
            tx.step(t, response)
            ty.step(t, response)
            a.step(t, response)
            view.translationX = tx.x.toFloat()
            view.translationY = ty.x.toFloat()
            view.alpha = a.x.toFloat().coerceIn(0f, 1f)
            val done = tx.still && ty.still && a.still
            if (done) {
                val end = onEnd
                onEnd = null
                hiding = false
                end?.invoke()
            }
            !done
        }

        fun syncFromView() {
            tx.x = view.translationX.toDouble(); tx.to = tx.x; tx.settle()
            ty.x = view.translationY.toDouble(); ty.to = ty.x; ty.settle()
            a.x = view.alpha.toDouble(); a.to = a.x; a.settle()
        }

        fun jumpTo(translationX: Float = view.translationX, translationY: Float = view.translationY, alpha: Float = view.alpha) {
            tx.to = translationX.toDouble(); tx.settle()
            ty.to = translationY.toDouble(); ty.settle()
            a.to = alpha.toDouble(); a.settle()
            view.translationX = translationX
            view.translationY = translationY
            view.alpha = alpha.coerceIn(0f, 1f)
        }

        fun shiftBy(dx: Float, dy: Float) {
            tx.x += dx
            ty.x += dy
            view.translationX = tx.x.toFloat()
            view.translationY = ty.x.toFloat()
        }

        fun animateTo(
            targetX: Float = tx.to.toFloat(),
            targetY: Float = ty.to.toFloat(),
            targetAlpha: Float = a.to.toFloat(),
            open: Boolean = true,
            isHiding: Boolean = false,
            end: (() -> Unit)? = null
        ) {
            response = TintFeel.response(open)
            tx.to = targetX.toDouble()
            ty.to = targetY.toDouble()
            a.to = targetAlpha.toDouble()
            hiding = isHiding
            onEnd = end
            ticker.go()
        }

        fun cancel(resetEnd: Boolean = true) {
            ticker.stop()
            hiding = false
            if (resetEnd) onEnd = null
            tx.x = view.translationX.toDouble(); tx.to = tx.x; tx.settle()
            ty.x = view.translationY.toDouble(); ty.to = ty.x; ty.settle()
            a.x = view.alpha.toDouble(); a.to = a.x; a.settle()
        }
    }

    private fun springOf(view: View): ViewSpring = springs.getOrPut(view) {
        ViewSpring(view).also { it.syncFromView() }
    }

    private fun stopAllSprings() {
        springs.values.forEach { it.cancel() }
    }

    /** The button the contextual bar was last shown for. */
    private var barElement: Any? = null

    /** Fades [view] in with a spring, reversing smoothly if it was fading out. */
    private fun fadeShow(view: View) {
        val spring = springOf(view)
        if (view.visibility == View.VISIBLE && !spring.hiding) return
        if (view.visibility != View.VISIBLE) {
            spring.jumpTo(alpha = 0f)
            view.visibility = View.VISIBLE
        }
        spring.animateTo(targetAlpha = 1f, open = true)
    }

    /** Fades [view] out where it is with a spring, then hides it. */
    private fun fadeHide(view: View) {
        val spring = springOf(view)
        if (view.visibility != View.VISIBLE || spring.hiding) return
        spring.animateTo(targetAlpha = 0f, open = false, isHiding = true) {
            view.visibility = View.GONE
            spring.jumpTo(alpha = 1f)
        }
    }

    /** The toolbar drops in from above with a spring when the editor opens. */
    private fun dropInTopBar() {
        val spring = springOf(topBar)
        spring.cancel()
        topBar.alpha = 0f
        topBarAt.setEmpty()
        overlayRoot.doOnLayout {
            placeTopBar(false)
            spring.jumpTo(0f, -(topBarAt.bottom + ui.dp(16)).toFloat(), 0f)
            spring.animateTo(0f, 0f, 1f, open = true)
        }
    }

    /** Puts a keyboard's or gamepad's focus on the toolbar. */
    fun takeFocus(): Boolean = (if (choosing) groupItems else topBar).firstItem?.requestFocus() == true

    fun hasFocus(): Boolean = overlayRoot.hasFocus()

    /** The screen without the open panel. */
    private fun freeArea(): Rect {
        val area = Rect(0, 0, overlayRoot.width, overlayRoot.height)
        val panel = elementController.superPagesController.visiblePanelArea() ?: return area
        when {
            // A sheet across the screen
            panel.width() > area.width() * 0.8f && panel.height() < area.height() * 0.8f ->
                if (panel.centerY() >= area.centerY()) area.bottom = panel.top else area.top = panel.bottom
            panel.centerX() >= area.centerX() -> area.right = panel.left
            else -> area.left = panel.right
        }
        return area
    }

    /** A bar at the bottom slides up from below the screen with a spring, reversing smoothly if interrupted. */
    private fun slideIn(bar: BottomBar) {
        val view = bar.view
        val spring = springOf(view)
        val wasVisible = view.visibility == View.VISIBLE
        placeBottom(bar)
        if (!wasVisible) {
            view.visibility = View.VISIBLE
            spring.jumpTo(0f, (overlayRoot.height - bar.at.top).toFloat(), 0f)
        }
        spring.animateTo(0f, 0f, 1f, open = true)
    }

    /** In the middle of the bottom edge, or where it was dragged from there; clear of the panel and the toolbar. */
    private fun placeBottom(bar: BottomBar) {
        val area = freeArea().apply { inset(ui.dp(12), ui.dp(12)) }
        if (area.width() <= 0 || area.height() <= 0) return
        multiItems.maxWidthPx = area.width()
        keyHint.maxWidthPx = area.width()
        keyStrip.maxWidthPx = area.width()
        groupItems.maxWidthPx = area.width()
        bar.view.measure(View.MeasureSpec.makeMeasureSpec(area.width(), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val w = bar.view.measuredWidth
        val h = bar.view.measuredHeight
        val baseLeft = area.centerX() - w / 2
        var baseTop = area.bottom - h
        if (Rect.intersects(topBarAt, Rect(baseLeft, baseTop, baseLeft + w, baseTop + h))) baseTop = topBarAt.top - ui.dp(8) - h
        val left = (baseLeft + bar.moved.x.roundToInt()).coerceIn(area.left, maxOf(area.left, area.right - w))
        val top = (baseTop + bar.moved.y.roundToInt()).coerceIn(area.top, maxOf(area.top, area.bottom - h))
        // Not further than the bar can go, or it would hang back when it is dragged the other way
        if (bar.moved.x != 0f) bar.moved.x = (left - baseLeft).toFloat()
        if (bar.moved.y != 0f) bar.moved.y = (top - baseTop).toFloat()
        bar.at.set(left, top, left + w, top + h)
        moveTo(bar.view, left, top)
    }

    /** Shows or hides [bar], which slides in the first time and after a drag just fades back. */
    private fun show(bar: BottomBar, wanted: Boolean) {
        val view = bar.view
        when {
            !wanted -> {
                bar.hiddenForDrag = false
                if (isDraggingElement) view.visibility = View.GONE else fadeHide(view)
            }
            bar.hiddenForDrag -> {
                bar.hiddenForDrag = false
                if (view.visibility != View.VISIBLE) springOf(view).jumpTo(0f, 0f, 0f)
                else springOf(view).jumpTo(0f, 0f, view.alpha)
                placeBottom(bar)
                fadeShow(view)
            }
            view.visibility != View.VISIBLE || springOf(view).hiding ->
                if (overlayRoot.width > 0) slideIn(bar) else overlayRoot.doOnLayout { slideIn(bar) }
            else -> placeBottom(bar)
        }
    }

    fun onElementDragStarted() {
        if (isDraggingElement) return
        isDraggingElement = true
        dismissPopovers()
        springOf(contextualBar).cancel()
        springOf(contextualBar).jumpTo(alpha = 1f)
        contextualBar.visibility = View.GONE
        for (bar in listOf(multiBar, keyBar)) {
            if (bar.view.visibility == View.VISIBLE) bar.hiddenForDrag = true
            fadeOutForDrag(bar.view)
        }
    }

    private fun fadeOutForDrag(view: View) {
        if (view.visibility != View.VISIBLE) return
        springOf(view).animateTo(targetAlpha = 0f, open = false, isHiding = true) {
            if (isDraggingElement) {
                view.visibility = View.GONE
                springOf(view).jumpTo(alpha = 1f)
            }
        }
    }

    fun onElementDragFinished() {
        isDraggingElement = false
        refresh()
    }

    fun dismissPopovers() {
        val opener = clearPopoverFocus()
        popoverElement = null
        val window = popover
        popover = null
        popoverItem?.on = false
        popoverItem = null
        window?.view?.let { view ->
            springOf(view).animateTo(targetAlpha = 0f, open = false, isHiding = true) {
                springs.remove(view)
                overlayRoot.removeView(view)
            }
        }
        if (window != null) {
            refresh()
            restorePopoverFocus(opener)
        }
    }

    private fun clearPopoverFocus(): View? {
        val opener = popoverOpener
        activePopover = null
        popoverOpener = null
        overlayRoot.viewTreeObserver.removeOnGlobalFocusChangeListener(popoverFocusListener)
        return opener
    }

    private fun restorePopoverFocus(opener: View?) {
        opener?.post {
            if (activePopover == null && opener.isShown) opener.requestFocus()
        }
    }

    private fun focusPopover(popover: ViewGroup, opener: View?) {
        activePopover = popover
        popoverOpener = opener
        overlayRoot.viewTreeObserver.addOnGlobalFocusChangeListener(popoverFocusListener)
        requestPopoverFocus(popover)
    }

    private fun isWithin(view: View?, parent: ViewGroup): Boolean {
        var current = view
        while (current != null) {
            if (current === parent) return true
            current = current.parent as? View
        }
        return false
    }

    private fun requestPopoverFocus(popover: ViewGroup) {
        popover.post {
            if (activePopover === popover && popover.isShown && !popover.hasFocus() && !popover.isInTouchMode) {
                popover.getFocusables(View.FOCUS_FORWARD).firstOrNull()?.requestFocus()
            }
        }
    }

    fun hasOpenPopovers(): Boolean = popover != null

    fun refresh() {
        if (choosing) {
            groupCount.text = context.getString(R.string.deck_group_pick, elementController.pickingFor?.childCount ?: 0)
            return show(groupBar, true)
        }
        if (elementController.getMode() != ElementController.Mode.Edit) return
        val inspectorOpen = elementController.isInfoPageVisible()
        placeTopBar(true)
        updateTopBarStates()

        val multi = elementController.isMultiSelectMode()
        val tapBind = elementController.isTapToBindMode()
        val selected = elementController.getSelectedElement()

        if (multi) {
            val count = elementController.getMultiSelectionCount()
            multiCount.text = context.getString(R.string.crown_multi_count, count)
            forOne.forEach { it.enabled = count >= 1 }
            forTwo.forEach { it.enabled = count >= 2 }
        } else if (popoverItem in multiWindows) {
            dismissPopovers()
        }
        if (tapBind) {
            val key = selected?.getPrimaryKeyValue()
            keyItems.forEach { (tag, item) -> item.on = tag == key }
        }
        show(multiBar, multi && !inspectorOpen)
        show(keyBar, tapBind && !multi && !inspectorOpen)

        if (selected != null && !multi && !tapBind && !isDraggingElement && !inspectorOpen && popover == null) {
            // Another button picked while the bar shows: fade out here, fade in by the new one
            val ctxSpring = springOf(contextualBar)
            val switching = contextualBar.visibility == View.VISIBLE && !ctxSpring.hiding &&
                barElement != null && barElement !== selected
            barElement = selected
            if (switching) {
                ctxSpring.animateTo(targetAlpha = 0f, open = false, isHiding = true) {
                    if (barElement !== selected || contextualBar.visibility != View.VISIBLE) return@animateTo
                    bindContextualActions(selected)
                    repositionContextualBar()
                    ctxSpring.animateTo(targetAlpha = 1f, open = true)
                }
            } else {
                bindContextualActions(selected)
                fadeShow(contextualBar)
            }
            overlayRoot.post {
                if (!switching) repositionContextualBar()
            }
        } else {
            barElement = null
            // Popovers and dragging replace the bar at once; otherwise it fades out
            if (popoverElement != null || isDraggingElement) {
                springOf(contextualBar).cancel()
                springOf(contextualBar).jumpTo(alpha = 1f)
                contextualBar.visibility = View.GONE
            } else {
                fadeHide(contextualBar)
            }
            if (popoverElement != null && (selected !== popoverElement || multi || tapBind)) dismissPopovers()
        }
        popover?.ui?.sync()
    }

    private fun updateTopBarStates() {
        // The panel's button is lit only while the layout editor panel is open
        panelItem.on = elementController.isEditPanelOpen()
        multiItem.on = elementController.isMultiSelectMode()
        tapBindItem.on = elementController.isTapToBindMode()
        gridItem.on = elementController.gridOn
        undoItem.enabled = elementController.canUndo()
        redoItem.enabled = elementController.canRedo()
    }

    private fun bindContextualActions(element: Element) {
        ctxKey.shown = element.supportsPrimaryKeyBinding()
        ctxIcon.shown = element.supportsCrownIcon()
        ctxBrush.on = elementController.isStyleBrushArmed()
    }

    /** Over the selected button or, without room there, under it; never under the panel or the toolbar. */
    fun repositionContextualBar() {
        val selected = elementController.getSelectedElement() ?: return
        if (contextualBar.visibility != View.VISIBLE) return
        if (overlayRoot.width <= 0 || overlayRoot.height <= 0) return
        val area = freeArea().apply { inset(ui.dp(12), ui.dp(12)) }
        val (barW, barH) = measure(contextualBar, area.width())
        // Past the handles round the button
        val gap = ui.dp(20)

        val baseLeft = (selected.x + selected.width * 0.5f - barW * 0.5f).roundToInt()
        val left = (baseLeft + contextualOffsetX.roundToInt()).coerceIn(area.left, maxOf(area.left, area.right - barW))
        // Not further than the bar can go, or it would hang back when it is dragged the other way
        contextualOffsetX = (left - baseLeft).toFloat().takeIf { contextualOffsetX != 0f } ?: 0f

        val toolbar = Rect(topBarAt).apply { inset(-ui.dp(8), -ui.dp(8)) }
        fun free(top: Int) = top >= area.top && top + barH <= area.bottom &&
            !Rect.intersects(toolbar, Rect(left, top, left + barW, top + barH))
        val above = (selected.y - barH - gap).roundToInt()
        val below = (selected.y + selected.height + gap).roundToInt()
        val baseTop = listOf(above, below, area.bottom - barH, area.top).firstOrNull(::free) ?: (area.bottom - barH)
        val top = (baseTop + contextualOffsetY.roundToInt()).coerceIn(area.top, maxOf(area.top, area.bottom - barH))
        contextualOffsetY = (top - baseTop).toFloat()

        moveTo(contextualBar, left, top)
    }

    /** By its margins: a keyboard's focus finds its way by those, and knows nothing of a translation. */
    private fun moveTo(view: View, left: Int, top: Int) {
        val lp = view.layoutParams as FrameLayout.LayoutParams
        if (lp.leftMargin == left && lp.topMargin == top) return
        lp.leftMargin = left
        lp.topMargin = top
        view.layoutParams = lp
    }

    /** The size [bar] takes with [room] to spare from side to side. */
    private fun measure(bar: TintBar, room: Int): Pair<Int, Int> {
        bar.maxWidthPx = room
        bar.measure(View.MeasureSpec.makeMeasureSpec(maxOf(1, room), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        return bar.measuredWidth to bar.measuredHeight
    }

    /** Beside the button it is about, on the side with room, and clear of the panel and the toolbar. */
    private fun placeByButton(window: EditPopovers.Window, element: Element) {
        val area = freeArea().apply { inset(ui.dp(12), ui.dp(12)) }
        // The toolbar takes a strip off the edge it is near
        if (topBarAt.centerY() < overlayRoot.height / 4) area.top = maxOf(area.top, topBarAt.bottom + ui.dp(8))
        if (topBarAt.centerY() > overlayRoot.height * 3 / 4) area.bottom = minOf(area.bottom, topBarAt.top - ui.dp(8))
        if (area.width() <= 0 || area.height() <= 0) return
        val view = window.view
        view.measure(View.MeasureSpec.makeMeasureSpec(minOf(ui.dp(window.widthDp), area.width()), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(area.height(), View.MeasureSpec.AT_MOST))
        val w = view.measuredWidth
        val h = view.measuredHeight
        // Past the handles round the button
        val gap = ui.dp(20)
        val before = (element.x - w - gap).roundToInt()
        val after = (element.x + element.width + gap).roundToInt()
        val onRight = element.x + element.width / 2f > area.exactCenterX()
        val left = (if (onRight) listOf(before, after) else listOf(after, before))
            .firstOrNull { it >= area.left && it + w <= area.right }
            ?: if (onRight) area.left else area.right - w
        val top = (element.y + element.height / 2f - h / 2f).roundToInt().coerceIn(area.top, maxOf(area.top, area.bottom - h))
        view.layoutParams = (view.layoutParams as FrameLayout.LayoutParams).apply { width = w; height = h }
        moveTo(view, left, top)
    }

    // --- UI Builders ---

    private fun str(id: Int) = context.getString(id)

    private fun buildTopBar() {
        topGrip = topBar.grip(str(R.string.crown_collapse_toolbar), { foldTopBar(!topBarFolded) }) { dx, dy ->
            springOf(topBar).cancel()
            springOf(topBar).jumpTo(alpha = 1f)
            topBarPlace = PointF(topBarAt.exactCenterX() + dx, topBarAt.top + dy)
            placeTopBar(false)
            repositionContextualBar()
            placePopover()
        }
        panelItem = topBar.text(str(R.string.crown_toolbar_add), R.drawable.gl_ic_layers) {
            dismissPopovers()
            elementController.toggleAddDrawer()
        }
        multiItem = topBar.text(str(R.string.crown_toolbar_multiselect)) {
            dismissPopovers()
            elementController.closeInfoPage()
            elementController.toggleMultiSelectMode()
        }
        tapBindItem = topBar.text(str(R.string.crown_toolbar_tap_bind)) {
            dismissPopovers()
            elementController.closeInfoPage()
            elementController.toggleTapToBindMode()
        }
        gridItem = topBar.text(str(R.string.crown_toolbar_grid)) {
            dismissPopovers()
            elementController.switchGrid(!elementController.gridOn)
        }
        glassItem = topBar.text(str(R.string.deck_glass_tint), R.drawable.gl_ic_palette) { toggleGlassPopover() }
        undoItem = topBar.mark(R.drawable.gl_ic_undo, str(R.string.crown_toolbar_undo)) {
            // The window with the glass stays open: it is where one colour after another gets tried
            if (popoverElement != null) dismissPopovers()
            elementController.undo()
        }
        redoItem = topBar.mark(R.drawable.gl_ic_redo, str(R.string.crown_toolbar_redo)) {
            // The window with the glass stays open: it is where one colour after another gets tried
            if (popoverElement != null) dismissPopovers()
            elementController.redo()
        }
        topBar.pinned {
            topBar.text(str(R.string.crown_toolbar_done), accent = true) {
                dismissPopovers()
                elementController.finishEditModeFromToolbar()
            }
        }
        topBar.elevation = ui.dp(8).toFloat()
        overlayRoot.addView(topBar, wrap())
        // The screen turned or was resized, or the bar was folded
        overlayRoot.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) overlayRoot.post {
                placeTopBar(false)
                repositionContextualBar()
                for (bar in listOf(multiBar, keyBar)) if (bar.view.visibility == View.VISIBLE) placeBottom(bar)
                placePopover()
            }
        }
    }

    private fun wrap() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT)

    /**
     * The toolbar's place: the middle of the top edge, or the top corner away from an open panel. Dragged
     * somewhere else it stays there until editing ends, only never under the panel.
     */
    private fun placeTopBar(animate: Boolean) {
        val whole = overlayRoot.width
        if (whole <= 0 || overlayRoot.height <= 0) return
        val area = freeArea()
        val margin = ui.dp(12)
        val edge = ui.dp(if (ui.compact) 12 else 24)
        val (w, h) = measure(topBar, area.width() - 2 * margin)
        val place = topBarPlace
        val x = when {
            place != null -> (place.x - w / 2f).roundToInt()
            area.right < whole -> area.left + edge
            area.left > 0 -> area.right - edge - w
            else -> area.centerX() - w / 2
        }.coerceIn(area.left + margin, maxOf(area.left + margin, area.right - margin - w))
        val y = when {
            place != null -> place.y.roundToInt()
            // The panel is a sheet at the top
            area.top > 0 -> area.bottom - margin - h
            else -> margin
        }.coerceIn(area.top + ui.dp(4), maxOf(area.top + ui.dp(4), area.bottom - ui.dp(4) - h))
        val same = topBarAt.left == x && topBarAt.top == y
        val first = topBarAt.isEmpty
        topBarAt.set(x, y, x + w, y + h)
        if (animate && same) return
        val lp = topBar.layoutParams as FrameLayout.LayoutParams
        val dx = lp.leftMargin - x
        val dy = lp.topMargin - y
        val spring = springOf(topBar)
        moveTo(topBar, x, y)
        if (animate && !first) {
            spring.shiftBy(dx.toFloat(), dy.toFloat())
            spring.animateTo(0f, 0f, 1f, open = true)
        } else {
            spring.cancel()
            spring.jumpTo(0f, 0f, 1f)
        }
    }

    private fun foldTopBar(folded: Boolean) {
        topBarFolded = folded
        topGrip.view.contentDescription = str(if (folded) R.string.crown_expand_toolbar else R.string.crown_collapse_toolbar)
        topBar.fold(folded)
        // Folded or not, the dots stay under the finger that pressed them
        val left = topBarAt.left
        if (topBarPlace != null) {
            val (w, _) = measure(topBar, freeArea().width() - 2 * ui.dp(12))
            topBarPlace!!.x = left + w / 2f
        }
        placeTopBar(false)
    }

    private fun buildContextualBar() {
        fun withSelected(action: (Element) -> Unit): () -> Unit = {
            elementController.getSelectedElement()?.let {
                dismissPopovers()
                action(it)
            }
        }
        contextualBar.grip(str(R.string.crown_move_bar), null) { dx, dy ->
            contextualOffsetX += dx
            contextualOffsetY += dy
            repositionContextualBar()
        }
        ctxKey = contextualBar.text(str(R.string.crown_ctx_bind), R.drawable.gl_ic_key,
            onClick = withSelected { elementController.openQuickKeyPicker(it) })
        ctxSize = contextualBar.text(str(R.string.crown_ctx_size), onClick = withSelected { element ->
            openPopover(popovers.size(element, ::dismissPopovers), ctxSize, element)
        })
        ctxIcon = contextualBar.text(str(R.string.crown_ctx_icon), onClick = withSelected { showIconPicker() })
        ctxBrush = contextualBar.text(str(R.string.crown_ctx_brush),
            onClick = withSelected { elementController.toggleStyleBrushFrom(it) })
        contextualBar.text(str(R.string.crown_ctx_copy), R.drawable.gl_ic_copy,
            onClick = withSelected { elementController.duplicateElement(it) })
        contextualBar.text(str(R.string.crown_ctx_delete), R.drawable.gl_ic_trash, Tint.DANGER_TEXT,
            onClick = withSelected { it.askToDelete() })
        contextualBar.mark(R.drawable.gl_ic_more_h, str(R.string.crown_ctx_more),
            onClick = withSelected { elementController.toggleSettings(it) })
        contextualBar.elevation = ui.dp(8).toFloat()
        contextualBar.visibility = View.GONE
        overlayRoot.addView(contextualBar, wrap())
    }

    /** Opens [window] at [element] or, without one, at [item] of the toolbar. */
    private fun openPopover(window: EditPopovers.Window, item: TintBar.Item, element: Element?, opener: View = item.view) {
        dismissPopovers()
        popover = window
        popoverItem = item
        popoverElement = element
        item.on = true
        val view = window.view
        view.elevation = ui.dp(12).toFloat()
        view.alpha = 0f
        overlayRoot.addView(view, FrameLayout.LayoutParams(ui.dp(window.widthDp), ViewGroup.LayoutParams.WRAP_CONTENT))
        if (element != null) contextualBar.visibility = View.GONE else fadeHide(contextualBar)
        placePopover()
        springOf(view).jumpTo(alpha = 0f)
        springOf(view).animateTo(targetAlpha = 1f, open = true)
        focusPopover(view as ViewGroup, opener)
        updateTopBarStates()
    }

    private fun placePopover() {
        val window = popover ?: return
        val element = popoverElement
        val item = popoverItem ?: return
        when {
            element != null -> placeByButton(window, element)
            item in multiWindows -> placeByBar(window.view, item.view, multiBar.at)
            else -> placeByBar(window.view, item.view, topBarAt)
        }
    }

    fun showIconPicker() {
        if (elementController.getMode() != ElementController.Mode.Edit) return
        val element = elementController.getSelectedElement()?.takeIf { it.supportsCrownIcon() } ?: return
        if (popoverItem === ctxIcon) return
        val opener = overlayRoot.rootView.findFocus()?.takeIf { elementController.isInfoPageVisible() } ?: ctxIcon.view
        val room = freeArea().width() / context.resources.displayMetrics.density - 24
        openPopover(popovers.icon(element, room, ::dismissPopovers), ctxIcon, element, opener)
    }

    private fun toggleGlassPopover() {
        if (popoverItem === glassItem) dismissPopovers()
        else openPopover(popovers.glass(::dismissPopovers), glassItem, null)
    }

    /** Under [item] of the bar at [bar], or over it where there is more room. */
    private fun placeByBar(popover: View, item: View, bar: Rect) {
        val area = freeArea()
        if (area.width() <= 0 || area.height() <= 0) return
        val margin = ui.dp(12)
        val gap = ui.dp(8)
        val under = area.bottom - margin - bar.bottom - gap
        val over = bar.top - gap - area.top - margin
        val lp = popover.layoutParams as FrameLayout.LayoutParams
        popover.measure(View.MeasureSpec.makeMeasureSpec(if (lp.width > 0) minOf(lp.width, area.width() - 2 * margin) else area.width() - 2 * margin,
            if (lp.width > 0) View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val w = popover.measuredWidth
        val below = under >= popover.measuredHeight || under >= over
        val h = minOf(popover.measuredHeight, maxOf(under, over))
        if (lp.height != h) {
            lp.height = h
            popover.layoutParams = lp
        }
        val at = Rect(0, 0, item.width, item.height)
        overlayRoot.offsetDescendantRectToMyCoords(item, at)
        val center = at.centerX()
        moveTo(popover, (center - w / 2).coerceIn(area.left + margin, maxOf(area.left + margin, area.right - margin - w)),
            if (below) bar.bottom + gap else bar.top - gap - h)
    }

    private fun buildMultiBar() {
        val bar = multiItems
        bar.grip(str(R.string.crown_move_bar), null) { dx, dy ->
            multiBar.moved.offset(dx, dy)
            placeBottom(multiBar)
            placePopover()
        }
        multiCount = bar.add(ui.text("", 15f, Tint.REMOTE_TEXT, bold = true).apply {
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = ui.dp(76)
            setPadding(ui.dp(4), 0, ui.dp(8), 0)
        })
        fun act(label: Int, needs: ArrayList<TintBar.Item>, icon: Int = 0, ink: Int = Tint.TEXT, action: () -> Unit) {
            needs.add(bar.text(str(label), icon, ink) {
                dismissPopovers()
                action()
            })
        }
        fun window(label: Int, needs: ArrayList<TintBar.Item>, make: () -> EditPopovers.Window) {
            lateinit var item: TintBar.Item
            item = bar.text(str(label)) {
                if (popoverItem === item) dismissPopovers() else openPopover(make(), item, null)
            }
            needs.add(item)
            multiWindows.add(item)
        }
        act(R.string.crown_multi_layout_row, forTwo) { elementController.layoutMultiSelectionAsRow() }
        act(R.string.crown_multi_layout_col, forTwo) { elementController.layoutMultiSelectionAsColumn() }
        act(R.string.crown_multi_layout_grid, forTwo) { elementController.layoutMultiSelectionAsGrid() }
        window(R.string.crown_multi_popup_align, forTwo) { popovers.align(::dismissPopovers) }
        window(R.string.crown_multi_popup_size, forOne) { popovers.sizes(::dismissPopovers) }
        window(R.string.crown_multi_popup_appearance, forOne) { popovers.look(::dismissPopovers) }
        window(R.string.crown_multi_fill_short, forOne) { popovers.fill(::dismissPopovers) }
        act(R.string.crown_multi_copy, forOne, R.drawable.gl_ic_copy) { elementController.duplicateMultiSelection() }
        act(R.string.crown_multi_delete, forOne, R.drawable.gl_ic_trash, Tint.DANGER_TEXT) { elementController.deleteMultiSelection() }
        bar.pinned {
            bar.text(str(R.string.crown_multi_exit)) {
                dismissPopovers()
                elementController.toggleMultiSelectMode()
            }
        }
        add(multiBar)
    }

    private fun buildKeyBar() {
        keyHint.grip(str(R.string.crown_move_bar), null) { dx, dy ->
            keyBar.moved.offset(dx, dy)
            placeBottom(keyBar)
        }
        keyHint.add(ui.text(str(R.string.crown_bind_hint), 14f, Tint.TEXT2).apply {
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(4), 0, ui.dp(10), 0)
        })
        keyHint.pinned {
            keyHint.text(str(R.string.deck_bind_all_keys), R.drawable.gl_ic_keyboard) {
                val target = elementController.getSelectedElement()
                if (target != null) elementController.openQuickKeyPicker(target)
                else elementController.showToast(str(R.string.crown_bind_hint))
            }
            keyHint.text(str(R.string.crown_multi_exit)) { elementController.toggleTapToBindMode() }
        }
        for (key in quickKeyChips) {
            keyItems.add(key.tag to keyStrip.text(key.label) {
                elementController.applyQuickKeyToSelected(key.tag, key.label)
            })
        }
        (keyBar.view as LinearLayout).apply {
            addView(keyHint, wrapInLine())
            addView(keyStrip, wrapInLine())
        }
        add(keyBar)
    }

    private fun buildGroupBar() {
        groupItems.grip(str(R.string.crown_move_bar), null) { dx, dy ->
            groupBar.moved.offset(dx, dy)
            placeBottom(groupBar)
        }
        groupCount = groupItems.add(ui.text("", 15f).apply {
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(4), 0, ui.dp(12), 0)
        })
        groupItems.pinned {
            groupItems.text(str(R.string.crown_edit_done), accent = true) { elementController.endPicking() }
        }
        add(groupBar)
    }

    private fun wrapInLine() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun add(bar: BottomBar) {
        if (bar === multiBar) bar.view.elevation = ui.dp(8).toFloat()
        bar.view.visibility = View.GONE
        overlayRoot.addView(bar.view, wrap())
    }
}
