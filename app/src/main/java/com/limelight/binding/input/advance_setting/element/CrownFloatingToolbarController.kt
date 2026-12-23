/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.doOnLayout
import com.limelight.R
import com.limelight.ui.DeckScale
import com.limelight.ui.UiDismissKeyHandler
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintBar
import com.limelight.ui.tint.TintUi
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * What floats over the stream while the layout is edited:
 * 1) The toolbar (panel, several, quick keys, grid, theme, undo, redo, done)
 * 2) The bar at the selected button (key, size, icon, copy style, duplicate, delete, more)
 * 3) The small windows for size, icon and theme ([EditPopovers])
 * 4) Multi-select alignment / distribute / mirror / scale bar
 * 5) Bottom tap-to-bind keyboard/mouse/gamepad key strip
 */
class CrownFloatingToolbarController(
    screen: Context,
    private val elementController: ElementController
) {
    private val ui = TintUi.over(screen)
    /** For the parts that are not made of the tint kit yet: all of it smaller on phones. */
    private val context = DeckScale.context(screen)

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
    private lateinit var themeItem: TintBar.Item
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
    private val popovers = EditPopovers(screen, elementController)

    // Multi-select batch bar
    private lateinit var multiSelectBar: LinearLayout
    private lateinit var multiSelectScroller: HorizontalScrollView
    private lateinit var multiCountChip: TextView
    private lateinit var multiOpacitySeek: SeekBar
    private lateinit var multiOpacityLabel: TextView
    private lateinit var multiAlignPopup: LinearLayout
    private lateinit var multiSizePopup: LinearLayout
    private lateinit var multiAppearancePopup: LinearLayout
    private lateinit var multiFillPopup: LinearLayout

    // Bottom tap-to-bind bar
    private lateinit var tapBindBar: LinearLayout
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

    private var isDraggingElement = false
    private var updatingSliderProgrammatically = false
    private var contextualOffsetX = 0f
    private var contextualOffsetY = 0f
    private var tapBindBottomDp = 12f
    private lateinit var tapBindParams: FrameLayout.LayoutParams
    private var multiBarOffsetX = 0f
    private var multiBarOffsetY = 0f
    /** The multi-select bar was faded out for an element drag; it fades back in rather than sliding. */
    private var multiBarHiddenForDrag = false
    private var multiBarSliding = false

    init {
        buildTopBar()
        buildContextualBar()
        buildMultiSelectBar()
        buildTapBindBar()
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
        if (mode == ElementController.Mode.Edit) {
            overlayRoot.animate().cancel()
            overlayRoot.alpha = 1f
            overlayRoot.visibility = View.VISIBLE
            isDraggingElement = false
            contextualOffsetX = 0f
            contextualOffsetY = 0f
            tapBindBottomDp = 12f
            topBarPlace = null
            multiBarOffsetX = 0f
            multiBarOffsetY = 0f
            if (::multiSelectScroller.isInitialized) {
                multiSelectScroller.translationX = 0f
                multiSelectScroller.translationY = 0f
            }
            if (::tapBindParams.isInitialized) {
                tapBindParams.bottomMargin = dp(12)
                tapBindBar.layoutParams = tapBindParams
            }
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
                overlayRoot.animate().cancel()
                overlayRoot.animate().alpha(0f).setDuration(200).withEndAction {
                    overlayRoot.visibility = View.GONE
                    overlayRoot.alpha = 1f
                    foldTopBar(false)
                }.start()
            } else {
                foldTopBar(false)
                overlayRoot.visibility = View.GONE
            }
        }
    }

    private val fadingOut = HashSet<View>()
    /** The button the contextual bar was last shown for. */
    private var barElement: Any? = null

    /** Fades [view] in, unless it is already showing. */
    private fun fadeShow(view: View) {
        if (view.visibility == View.VISIBLE && view !in fadingOut) return
        view.animate().cancel()
        fadingOut.remove(view)
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        }
        view.animate().alpha(1f).setDuration(160).start()
    }

    /** Fades [view] out where it is, then hides it. */
    private fun fadeHide(view: View) {
        if (view.visibility != View.VISIBLE || view in fadingOut) return
        fadingOut.add(view)
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(160).withEndAction {
            if (fadingOut.remove(view)) {
                view.visibility = View.GONE
                view.alpha = 1f
            }
        }.start()
    }

    /** The toolbar drops in from above when the editor opens. */
    private fun dropInTopBar() {
        topBar.animate().cancel()
        topBar.alpha = 0f
        topBarAt.setEmpty()
        overlayRoot.doOnLayout {
            placeTopBar(false)
            topBar.alpha = 0f
            topBar.translationY = -(topBarAt.bottom + ui.dp(16)).toFloat()
            topBar.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(280)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    /** Puts a keyboard's or gamepad's focus on the toolbar. */
    fun takeFocus(): Boolean = topBar.firstItem?.requestFocus() == true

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

    /** The multi-select bar slides up from below the screen, like the top bar drops in. */
    private fun slideInMultiBar() {
        val bar = multiSelectScroller
        bar.animate().cancel()
        multiBarSliding = false
        fadingOut.remove(bar)
        bar.alpha = 0f
        bar.visibility = View.VISIBLE
        bar.post {
            multiBarSliding = true
            bar.translationY = (bar.height + dp(24)).toFloat()
            bar.animate().translationY(multiBarOffsetY).alpha(1f).setDuration(280)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction { multiBarSliding = false }.start()
        }
    }

    private fun clampMultiBarPosition() {
        val bar = multiSelectScroller
        if (overlayRoot.width <= 0 || overlayRoot.height <= 0 || bar.width <= 0) return
        multiBarOffsetX = multiBarOffsetX.coerceIn(
            -bar.left.toFloat(), (overlayRoot.width - bar.right).coerceAtLeast(0).toFloat()
        )
        multiBarOffsetY = multiBarOffsetY.coerceIn(
            -bar.top.toFloat(), (overlayRoot.height - bar.bottom).coerceAtLeast(0).toFloat()
        )
        bar.translationX = multiBarOffsetX
        if (!multiBarSliding) bar.translationY = multiBarOffsetY
    }

    fun onElementDragStarted() {
        if (isDraggingElement) return
        isDraggingElement = true
        dismissPopovers()
        contextualBar.animate().cancel()
        contextualBar.alpha = 1f
        contextualBar.visibility = View.GONE
        if (multiSelectScroller.visibility == View.VISIBLE) multiBarHiddenForDrag = true
        fadeOutForDrag(multiSelectScroller)
        fadeOutForDrag(tapBindBar)
    }

    private fun fadeOutForDrag(view: View) {
        if (view.visibility != View.VISIBLE) return
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(120).withEndAction {
            if (isDraggingElement) {
                view.visibility = View.GONE
                view.alpha = 1f
            }
        }.start()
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
            view.animate().alpha(0f).setDuration(120).withEndAction { overlayRoot.removeView(view) }.start()
        }
        val multi = ::multiAlignPopup.isInitialized && isAnyMultiPopupVisible()
        if (multi) hideMultiPopups()
        if (window != null || multi) {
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

    fun hasOpenPopovers(): Boolean = popover != null || (::multiAlignPopup.isInitialized && isAnyMultiPopupVisible())

    fun refresh() {
        if (elementController.getMode() != ElementController.Mode.Edit) return
        val inspectorOpen = elementController.isInfoPageVisible()
        placeTopBar(true)
        tapBindBar.animate().cancel()
        tapBindBar.alpha = 1f
        updateTopBarStates()

        val multi = elementController.isMultiSelectMode()
        val tapBind = elementController.isTapToBindMode()
        val selected = elementController.getSelectedElement()

        val wantMultiBar = multi && !inspectorOpen
        if (wantMultiBar) {
            if (multiBarHiddenForDrag) {
                multiBarHiddenForDrag = false
                multiSelectScroller.animate().cancel()
                multiSelectScroller.visibility = View.GONE
                multiSelectScroller.translationY = multiBarOffsetY
                fadeShow(multiSelectScroller)
            } else if (multiSelectScroller.visibility != View.VISIBLE || multiSelectScroller in fadingOut) {
                slideInMultiBar()
            }
        } else {
            multiBarHiddenForDrag = false
            if (isDraggingElement) {
                multiSelectScroller.visibility = View.GONE
            } else {
                fadeHide(multiSelectScroller)
            }
        }
        if (multi) {
            val count = elementController.getMultiSelectionCount()
            multiCountChip.text = context.getString(R.string.crown_multi_count, count)
        } else {
            hideMultiPopups()
        }

        tapBindBar.visibility = if (tapBind && !multi && !inspectorOpen) View.VISIBLE else View.GONE

        if (selected != null && !multi && !tapBind && !isDraggingElement && !inspectorOpen && popover == null) {
            // Another button picked while the bar shows: fade out here, fade in by the new one
            val switching = contextualBar.visibility == View.VISIBLE && contextualBar !in fadingOut &&
                barElement != null && barElement !== selected
            barElement = selected
            if (switching) {
                contextualBar.animate().cancel()
                contextualBar.animate().alpha(0f).setDuration(110).withEndAction {
                    if (barElement !== selected || contextualBar.visibility != View.VISIBLE) return@withEndAction
                    bindContextualActions(selected)
                    repositionContextualBar()
                    contextualBar.animate().alpha(1f).setDuration(160).start()
                }.start()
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
                contextualBar.animate().cancel()
                fadingOut.remove(contextualBar)
                contextualBar.alpha = 1f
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
        gridItem.on = elementController.isGridSnapVisible()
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

    /** The highest a popover may start: clear of the toolbar where that is at the top, as it mostly is. */
    private fun popoverTop(): Int =
        if (topBarAt.top < ui.dp(24)) topBarAt.bottom + ui.dp(8) else ui.dp(12)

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
            topBar.animate().cancel()
            topBar.alpha = 1f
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
            elementController.toggleGridSnap()
        }
        themeItem = topBar.text(str(R.string.crown_toolbar_theme), R.drawable.gl_ic_palette) { toggleThemePopover() }
        undoItem = topBar.mark(R.drawable.gl_ic_undo, str(R.string.crown_toolbar_undo)) {
            // The theme window stays open: it is where one theme after another gets tried
            if (popoverElement != null) dismissPopovers()
            elementController.undo()
        }
        redoItem = topBar.mark(R.drawable.gl_ic_redo, str(R.string.crown_toolbar_redo)) {
            // The theme window stays open: it is where one theme after another gets tried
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
        val fromX = lp.leftMargin + topBar.translationX - x
        val fromY = lp.topMargin + topBar.translationY - y
        moveTo(topBar, x, y)
        topBar.animate().cancel()
        if (animate && !first) {
            topBar.translationX = fromX
            topBar.translationY = fromY
            topBar.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(280)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        } else {
            topBar.alpha = 1f
            topBar.translationX = 0f
            topBar.translationY = 0f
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
            onClick = withSelected { elementController.deleteElementWithHistory(it) })
        contextualBar.mark(R.drawable.gl_ic_more_h, str(R.string.crown_ctx_more),
            onClick = withSelected { elementController.toggleInfoPage(it.getInfoPage()) })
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
        view.animate().alpha(1f).setDuration(160).start()
        focusPopover(view as ViewGroup, opener)
        updateTopBarStates()
    }

    private fun placePopover() {
        val window = popover ?: return
        val element = popoverElement
        if (element != null) placeByButton(window, element) else popoverItem?.let { placeByToolbar(window.view, it.view) }
    }

    fun showIconPicker() {
        if (elementController.getMode() != ElementController.Mode.Edit) return
        val element = elementController.getSelectedElement()?.takeIf { it.supportsCrownIcon() } ?: return
        if (popoverItem === ctxIcon) return
        val opener = overlayRoot.rootView.findFocus()?.takeIf { elementController.isInfoPageVisible() } ?: ctxIcon.view
        val room = freeArea().width() / context.resources.displayMetrics.density - 24
        openPopover(popovers.icon(element, room, ::dismissPopovers), ctxIcon, element, opener)
    }

    private fun toggleThemePopover() {
        if (popoverItem === themeItem) dismissPopovers()
        else openPopover(popovers.theme(::dismissPopovers), themeItem, null)
    }

    private fun placeByToolbar(popover: View, item: View) {
        val area = freeArea()
        if (area.width() <= 0 || area.height() <= 0) return
        val margin = ui.dp(12)
        val gap = ui.dp(8)
        val under = area.bottom - margin - topBarAt.bottom - gap
        val over = topBarAt.top - gap - area.top - margin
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
            if (below) topBarAt.bottom + gap else topBarAt.top - gap - h)
    }

    private fun buildMultiSelectBar() {
        multiCountChip = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(color(R.color.ui_shell_accent))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        multiSelectBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            elevation = dp(10).toFloat()
        }
        val multiHandle = createDragHandle().apply {
            contentDescription = context.getString(R.string.crown_toolbar_multiselect)
        }
        multiSelectBar.addView(multiHandle)
        attachBarDrag(multiHandle) { dx, dy ->
            multiBarOffsetX += dx
            multiBarOffsetY += dy
            clampMultiBarPosition()
            hideMultiPopups()
        }
        multiSelectBar.addView(multiCountChip)
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_layout_row)) {
            elementController.layoutMultiSelectionAsRow()
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_layout_col)) {
            elementController.layoutMultiSelectionAsColumn()
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_layout_grid)) {
            elementController.layoutMultiSelectionAsGrid()
        }, chipMarginParams())

        multiAlignPopup = createMultiPopup()
        multiSizePopup = createMultiPopup()
        multiAppearancePopup = createMultiPopup()
        multiFillPopup = createMultiPopup()

        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_popup_align) + " ▴") {
            toggleMultiPopup(multiAlignPopup, multiSelectBar.findFocus())
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_popup_size) + " ▴") {
            toggleMultiPopup(multiSizePopup, multiSelectBar.findFocus())
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_popup_appearance) + " ▴") {
            toggleMultiPopup(multiAppearancePopup, multiSelectBar.findFocus())
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_fill_short) + " ▴") {
            toggleMultiPopup(multiFillPopup, multiSelectBar.findFocus())
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_copy)) {
            elementController.duplicateMultiSelection()
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_delete)) {
            elementController.deleteMultiSelection()
        }, chipMarginParams())
        multiSelectBar.addView(createMultiChip(context.getString(R.string.crown_multi_exit)) {
            hideMultiPopups()
            elementController.toggleMultiSelectMode()
        }, chipMarginParams())

        buildAlignPopup()
        buildSizePopup()
        buildAppearancePopup()
        buildFillPopup()

        val barParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START
        ).apply {
            bottomMargin = dp(10)
            marginStart = dp(16)
            marginEnd = dp(8)
        }
        multiSelectScroller = HorizontalScrollView(context).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            addView(multiSelectBar)
        }
        overlayRoot.addView(multiSelectScroller, barParams)
        multiSelectScroller.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> clampMultiBarPosition() }

        val popupParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(52) }
        overlayRoot.addView(multiAlignPopup, popupParams)
        overlayRoot.addView(multiSizePopup, FrameLayout.LayoutParams(popupParams))
        overlayRoot.addView(multiAppearancePopup, FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(52) })
        overlayRoot.addView(multiFillPopup, FrameLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(52) })
    }

    private fun createMultiPopup(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            elevation = dp(14).toFloat()
            visibility = View.GONE
            isClickable = true
        }
    }

    private fun isAnyMultiPopupVisible(): Boolean {
        return multiAlignPopup.visibility == View.VISIBLE ||
            multiSizePopup.visibility == View.VISIBLE ||
            multiAppearancePopup.visibility == View.VISIBLE ||
            multiFillPopup.visibility == View.VISIBLE
    }

    private fun hideMultiPopups() {
        if (!::multiAlignPopup.isInitialized) return
        val restore = if (activePopover === multiAlignPopup || activePopover === multiSizePopup ||
            activePopover === multiAppearancePopup || activePopover === multiFillPopup) clearPopoverFocus() else null
        multiAlignPopup.visibility = View.GONE
        multiSizePopup.visibility = View.GONE
        multiAppearancePopup.visibility = View.GONE
        multiFillPopup.visibility = View.GONE
        restorePopoverFocus(restore)
    }

    private fun toggleMultiPopup(target: LinearLayout, opener: View?) {
        val show = target.visibility != View.VISIBLE
        dismissPopovers()
        if (show) {
            if (target === multiAppearancePopup) {
                val percent = elementController.multiSelectionOpacityPercent()
                multiOpacitySeek.progress = (percent - 10).coerceIn(0, multiOpacitySeek.max)
                multiOpacityLabel.text = context.getString(R.string.crown_popover_opacity) + ": $percent%"
            }
            // The pop-up opens just above the bar, wherever the bar was dragged to.
            (target.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.gravity = Gravity.BOTTOM or Gravity.START
                lp.marginStart = dp(16)
                lp.bottomMargin = dp(10) + multiSelectScroller.height + dp(8)
                target.layoutParams = lp
            }
            target.translationX = multiBarOffsetX
            target.translationY = multiBarOffsetY
            target.visibility = View.VISIBLE
            focusPopover(target, opener)
        }
    }

    private fun addPopupRow(parent: LinearLayout, chips: List<View>) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (chip in chips) row.addView(chip, chipMarginParams())
        parent.addView(row)
    }

    private fun buildAlignPopup() {
        val left = createTextChip(context.getString(R.string.crown_multi_align_left)) {
            hideMultiPopups(); elementController.alignMultiSelectionLeft()
        }
        val top = createTextChip(context.getString(R.string.crown_multi_align_top)) {
            hideMultiPopups(); elementController.alignMultiSelectionTop()
        }
        val centerH = createTextChip(context.getString(R.string.crown_multi_center_h)) {
            hideMultiPopups(); elementController.alignMultiSelectionCenterH()
        }
        val centerV = createTextChip(context.getString(R.string.crown_multi_center_v)) {
            hideMultiPopups(); elementController.alignMultiSelectionCenterV()
        }
        val right = createTextChip(context.getString(R.string.crown_multi_align_right)) {
            hideMultiPopups(); elementController.alignMultiSelectionRight()
        }
        val bottom = createTextChip(context.getString(R.string.crown_multi_align_bottom)) {
            hideMultiPopups(); elementController.alignMultiSelectionBottom()
        }
        val distH = createTextChip(context.getString(R.string.crown_multi_distribute_h)) {
            hideMultiPopups(); elementController.distributeMultiSelectionHorizontally()
        }
        val distV = createTextChip(context.getString(R.string.crown_multi_distribute_v)) {
            hideMultiPopups(); elementController.distributeMultiSelectionVertically()
        }
        addPopupRow(multiAlignPopup, listOf(left, top, centerH, centerV))
        addPopupRow(multiAlignPopup, listOf(right, bottom, distH, distV))
    }

    private fun buildSizePopup() {
        val sameSize = createTextChip(context.getString(R.string.crown_multi_same_size)) {
            hideMultiPopups(); elementController.unifyMultiSelectionSize()
        }
        val mirror = createTextChip(context.getString(R.string.crown_multi_mirror)) {
            hideMultiPopups(); elementController.mirrorMultiSelectionHorizontally()
        }
        val shrink = createTextChip(context.getString(R.string.crown_multi_scale_down)) {
            hideMultiPopups(); elementController.scaleMultiSelectionBy(0.90f)
        }
        val grow = createTextChip(context.getString(R.string.crown_multi_scale_up)) {
            hideMultiPopups(); elementController.scaleMultiSelectionBy(1.10f)
        }
        addPopupRow(multiSizePopup, listOf(sameSize, mirror))
        addPopupRow(multiSizePopup, listOf(shrink, grow))
    }

    private fun buildAppearancePopup() {
        multiOpacityLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(color(R.color.crown_text_primary))
        }
        var opacityBefore: List<ContentValues>? = null
        multiOpacitySeek = SeekBar(context).apply {
            max = 90
            progress = 75
            multiOpacityLabel.text = context.getString(R.string.crown_popover_opacity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    opacityBefore = elementController.beginMultiBatch()
                }

                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val immediate = opacityBefore == null
                    val before = if (immediate) elementController.beginMultiBatch() else null
                    val percent = (progress + 10).coerceIn(10, 100)
                    elementController.previewMultiSelectionOpacity(percent)
                    multiOpacityLabel.text = context.getString(R.string.crown_popover_opacity) + ": $percent%"
                    if (immediate) elementController.commitMultiBatch(before)
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    elementController.commitMultiBatch(opacityBefore)
                    opacityBefore = null
                }
            })
        }
        multiAppearancePopup.addView(multiOpacityLabel)
        multiAppearancePopup.addView(multiOpacitySeek, LinearLayout.LayoutParams(dp(240), ViewGroup.LayoutParams.WRAP_CONTENT))

        val radiusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        radiusRow.addView(createTextChip(context.getString(R.string.crown_radius_sharp)) {
            elementController.applyRadiusPresetToMultiSelection(0)
        }, chipMarginParams())
        radiusRow.addView(createTextChip(context.getString(R.string.crown_radius_pill)) {
            elementController.applyRadiusPresetToMultiSelection(1)
        }, chipMarginParams())
        radiusRow.addView(createTextChip(context.getString(R.string.crown_radius_round)) {
            elementController.applyRadiusPresetToMultiSelection(2)
        }, chipMarginParams())
        multiAppearancePopup.addView(radiusRow)

        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        modeRow.addView(createTextChip(context.getString(R.string.crown_content_mode_text)) {
            elementController.applyContentModeToMultiSelection(Element.CROWN_CONTENT_MODE_TEXT)
        }, chipMarginParams())
        modeRow.addView(createTextChip(context.getString(R.string.crown_content_mode_icon)) {
            elementController.applyContentModeToMultiSelection(Element.CROWN_CONTENT_MODE_ICON)
        }, chipMarginParams())
        modeRow.addView(createTextChip(context.getString(R.string.crown_content_mode_icon_text)) {
            elementController.applyContentModeToMultiSelection(Element.CROWN_CONTENT_MODE_ICON_TEXT)
        }, chipMarginParams())
        multiAppearancePopup.addView(modeRow)

        val materialRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        materialRow.addView(createTextChip(context.getString(R.string.crown_multi_sync_style)) {
            hideMultiPopups()
            elementController.applyAnchorStyleToMultiSelection()
        }, chipMarginParams())
        for (theme in CrownMaterialTheme.values()) {
            materialRow.addView(createTextChip(context.getString(theme.labelRes)) {
                hideMultiPopups()
                elementController.applyMaterialThemeToSelection(theme)
            }, chipMarginParams())
        }
        multiAppearancePopup.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(materialRow)
        })
    }

    private fun buildFillPopup() {
        val sequences = listOf(
            "1-6" to listOf("k8" to "1", "k9" to "2", "k10" to "3", "k11" to "4", "k12" to "5", "k13" to "6"),
            context.getString(R.string.crown_fill_qwer) to listOf(
                "k45" to "Q", "k51" to "W", "k33" to "E", "k46" to "R"
            ),
            context.getString(R.string.crown_fill_f1f4) to listOf(
                "k131" to "F1", "k132" to "F2", "k133" to "F3", "k134" to "F4"
            ),
            context.getString(R.string.crown_fill_abxy) to listOf(
                "g4096" to "A", "g8192" to "B", "g16384" to "X", "g32768" to "Y"
            ),
            "Z-X-C-V" to listOf("k54" to "Z", "k52" to "X", "k31" to "C", "k50" to "V")
        )
        for ((label, entries) in sequences) {
            multiFillPopup.addView(createTextChip(label) {
                hideMultiPopups()
                elementController.applyQuickFillToSelection(entries)
            })
        }
    }

    private fun buildTapBindBar() {
        tapBindBar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(10), dp(6), dp(10), dp(8))
            elevation = dp(10).toFloat()
            visibility = View.GONE
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bindDragHandle = createDragHandle()
        attachBarDrag(bindDragHandle) { _, dy ->
            tapBindBottomDp = (tapBindBottomDp - dy / context.resources.displayMetrics.density)
                .coerceIn(4f, 320f)
            tapBindParams.bottomMargin = dp(tapBindBottomDp.roundToInt())
            tapBindBar.layoutParams = tapBindParams
        }
        topRow.addView(bindDragHandle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val hint = TextView(context).apply {
            text = context.getString(R.string.crown_bind_hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(color(R.color.crown_text_secondary))
        }
        val allKeysChip = createTextChip(context.getString(R.string.crown_bind_full_keyboard)) {
            val target = elementController.getSelectedElement()
            if (target != null) {
                elementController.openQuickKeyPicker(target)
            } else {
                elementController.showToast(context.getString(R.string.crown_bind_hint))
            }
        }
        topRow.addView(hint, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(allKeysChip)
        tapBindBar.addView(topRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        val keyStrip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (chipSpec in quickKeyChips) {
            val chip = createTextChip(chipSpec.label) {
                elementController.applyQuickKeyToSelected(chipSpec.tag, chipSpec.label)
            }
            keyStrip.addView(chip, chipMarginParams())
        }
        val scroller = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(keyStrip)
        }
        tapBindBar.addView(scroller, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        tapBindParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(12)
            leftMargin = dp(16)
            rightMargin = dp(16)
        }
        overlayRoot.addView(tapBindBar, tapBindParams)
    }

    private fun createDragHandle(): TextView {
        return TextView(context).apply {
            text = "⋮⋮"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(color(R.color.crown_text_secondary))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            minimumWidth = dp(44)
            minimumHeight = dp(40)
            isClickable = true
        }
    }

    private fun attachBarDrag(
        handle: View,
        onTap: (() -> Unit)? = null,
        onDelta: (Float, Float) -> Unit
    ) {
        var lastRawX = 0f
        var lastRawY = 0f
        var downX = 0f
        var downY = 0f
        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - lastRawX
                    val dy = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDelta(dx, dy)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = hypot((event.rawX - downX).toDouble(), (event.rawY - downY).toDouble())
                    if (moved <= slop) onTap?.invoke()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    // --- Small view factory helpers ---

    private fun createTextChip(label: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.crown_text_primary))
            setBackgroundResource(R.drawable.crown_chip_bg)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            maxLines = 1
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    /** The multi-select bar's chips: larger than the other bars' for easier tapping. */
    private fun createMultiChip(label: String, onClick: () -> Unit): TextView {
        return createTextChip(label, onClick).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
    }

    private fun chipMarginParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(5) }
    }

    private fun color(resId: Int): Int {
        return context.resources.getColor(resId)
    }

    private fun dp(value: Int): Int {
        return (value * context.resources.displayMetrics.density).roundToInt()
    }
}
