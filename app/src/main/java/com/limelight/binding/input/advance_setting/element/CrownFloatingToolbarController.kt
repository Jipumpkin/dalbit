/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.doOnLayout
import com.limelight.R
import com.limelight.ui.DeckScale
import com.limelight.ui.UiDismissKeyHandler
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintBar
import com.limelight.ui.tint.TintUi
import com.limelight.utils.AppSwitchStyle
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * What floats over the stream while the layout is edited:
 * 1) The toolbar (panel, several, quick keys, grid, theme, undo, redo, done)
 * 2) The bar at the selected button (key, size, icon, copy style, duplicate, delete, more)
 * 3) Compact Size / Aspect / Corner / Opacity popover
 * 4) Multi-select alignment / distribute / mirror / scale bar
 * 5) Material theme & canvas visuals popover (4 themes, Auto-Color, Idle Fade, Safe Area)
 * 6) Bottom tap-to-bind keyboard/mouse/gamepad key strip
 */
/** The icon picker shows every icon at once, this many to a row. */
private const val ICON_COLUMNS = 10

class CrownFloatingToolbarController(
    screen: Context,
    private val elementController: ElementController
) {
    private val ui = TintUi.over(screen)
    /** For the parts that are not made of the tint kit yet: all of it smaller on phones. */
    private val context = DeckScale.context(screen)

    private data class QuickKeyChip(val label: String, val tag: String)
    private data class ElementEdit(
        val element: Element,
        val before: ContentValues?,
        val width: Int = element.getElementWidth(),
        val height: Int = element.getElementHeight()
    )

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

    // Compact Size / Corner / Opacity popover
    private lateinit var sizePopover: LinearLayout
    private lateinit var sizeValueLabel: TextView
    private lateinit var sizeSeekBar: SeekBar
    private lateinit var aspectLockBtn: TextView
    private lateinit var cornerRow: LinearLayout
    private lateinit var opacityValueLabel: TextView
    private lateinit var opacitySeekBar: SeekBar
    private var sizePopoverVisible = false
    private var popoverElement: Element? = null

    // Theme & Visuals popover
    private lateinit var themePopover: LinearLayout
    private lateinit var themePopoverScroll: ScrollView
    private val themeChipMap = LinkedHashMap<CrownMaterialTheme, TextView>()
    private lateinit var idleFadeSwitch: SwitchCompat
    private lateinit var safeAreaSwitch: SwitchCompat
    private lateinit var upgradeClassicChip: TextView
    private var themePopoverVisible = false

    // Icon & content mode popover
    private lateinit var iconPopover: LinearLayout
    private val iconModeChips = LinkedHashMap<Int, TextView>()
    private var iconPopoverVisible = false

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
        buildSizePopover()
        buildThemePopover()
        buildIconPopover()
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
        var changed = false
        if (sizePopoverVisible) {
            sizePopoverVisible = false
            sizePopover.visibility = View.GONE
            changed = true
        }
        if (themePopoverVisible) {
            themePopoverVisible = false
            themePopoverScroll.visibility = View.GONE
            changed = true
        }
        if (iconPopoverVisible) {
            iconPopoverVisible = false
            fadeOut(iconPopover)
            changed = true
        }
        if (::multiAlignPopup.isInitialized && isAnyMultiPopupVisible()) {
            hideMultiPopups()
            changed = true
        }
        if (changed) {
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

    private fun capturePopoverEdit(): ElementEdit? = popoverElement?.let {
        ElementEdit(it, elementController.captureSnapshot(it))
    }

    private fun savePopoverEdit(edit: ElementEdit) {
        if (edit.element !== popoverElement) return
        edit.element.save()
        edit.element.persistCrownLayoutExtras()
        elementController.commitElementChange(edit.element, edit.before)
    }

    fun hasOpenPopovers(): Boolean = sizePopoverVisible || themePopoverVisible || iconPopoverVisible ||
        (::multiAlignPopup.isInitialized && isAnyMultiPopupVisible())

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

        if (selected != null && !multi && !tapBind && !isDraggingElement && !inspectorOpen &&
            !sizePopoverVisible && !iconPopoverVisible && !themePopoverVisible) {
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
                if (sizePopoverVisible) {
                    repositionSizePopover()
                }
                if (iconPopoverVisible) {
                    repositionIconPopover()
                }
            }
        } else {
            barElement = null
            // Popovers and dragging replace the bar at once; otherwise it fades out
            if (sizePopoverVisible || iconPopoverVisible || isDraggingElement) {
                contextualBar.animate().cancel()
                fadingOut.remove(contextualBar)
                contextualBar.alpha = 1f
                contextualBar.visibility = View.GONE
            } else {
                fadeHide(contextualBar)
            }
            if ((sizePopoverVisible && (selected !== popoverElement || multi || tapBind || inspectorOpen)) ||
                (iconPopoverVisible && (selected !== popoverElement || multi || tapBind))) {
                dismissPopovers()
            }
        }

        if (themePopoverVisible) {
            syncThemePopover()
        }
    }

    private fun updateTopBarStates() {
        // The panel's button is lit only while the layout editor panel is open
        panelItem.on = elementController.isEditPanelOpen()
        multiItem.on = elementController.isMultiSelectMode()
        tapBindItem.on = elementController.isTapToBindMode()
        gridItem.on = elementController.isGridSnapVisible()
        themeItem.on = themePopoverVisible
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

    private fun repositionSizePopover() {
        val selected = elementController.getSelectedElement() ?: return
        val hostW = overlayRoot.width
        val hostH = overlayRoot.height
        if (hostW <= 0 || hostH <= 0) return

        sizePopover.measure(
            View.MeasureSpec.makeMeasureSpec(dp(264), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(hostH, View.MeasureSpec.AT_MOST)
        )
        val popW = sizePopover.measuredWidth
        val popH = sizePopover.measuredHeight
        val topSafe = popoverTop()

        val elCenterX = selected.x + selected.width * 0.5f
        val leftSide = (selected.x - popW - dp(12)).roundToInt()
        val rightSide = (selected.x + selected.width + dp(12)).roundToInt()
        // Keep clear of an open side panel: the popover must not slide under it.
        val span = elementController.superPagesController.visiblePanelSpan()
        val minLeft = if (span != null && span.first < hostW / 2) span.last + 1 + dp(12) else dp(12)
        val maxLeft = (if (span != null && span.first >= hostW / 2) span.first - dp(12) else hostW - dp(12)) - popW
        fun fits(x: Int) = x in minLeft..maxLeft
        val preferredLeft = when {
            elCenterX > hostW * 0.5f && fits(leftSide) -> leftSide
            elCenterX <= hostW * 0.5f && fits(rightSide) -> rightSide
            fits(leftSide) -> leftSide
            fits(rightSide) -> rightSide
            else -> maxLeft
        }
        val left = preferredLeft.coerceIn(dp(12), (hostW - popW - dp(12)).coerceAtLeast(dp(12)))
        val top = (selected.y + selected.height * 0.5f - popH * 0.5f)
            .roundToInt()
            .coerceIn(topSafe, (hostH - popH - dp(14)).coerceAtLeast(topSafe))

        val lp = sizePopover.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = left
        lp.topMargin = top
        sizePopover.layoutParams = lp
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
            placeThemePopover()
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
            dismissPopovers()
            elementController.undo()
        }
        redoItem = topBar.mark(R.drawable.gl_ic_redo, str(R.string.crown_toolbar_redo)) {
            dismissPopovers()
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
                placeThemePopover()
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
        ctxSize = contextualBar.text(str(R.string.crown_ctx_size)) { toggleSizePopover() }
        ctxIcon = contextualBar.text(str(R.string.crown_ctx_icon)) { toggleIconPopover() }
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

    private fun buildSizePopover() {
        sizePopover = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(12).toFloat()
            visibility = View.GONE
            isClickable = true
        }
        // Header like the theme popover's: the title, and a close mark back to the selection bar
        val sizeTitleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sizeTitleRow.addView(TextView(context).apply {
            text = context.getString(R.string.crown_ctx_size)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.crown_text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sizeTitleRow.addView(android.widget.ImageView(context).apply {
            setImageResource(R.drawable.phc_action_close)
            setColorFilter(color(R.color.crown_text_secondary))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, null)
            contentDescription = context.getString(R.string.crown_back)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dismissPopovers()
                refresh()
            }
        }, LinearLayout.LayoutParams(dp(26), dp(26)))
        sizePopover.addView(sizeTitleRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        // Row 1: Size header + aspect lock toggle
        val sizeHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sizeValueLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(color(R.color.crown_text_primary))
            setTypeface(typeface, Typeface.BOLD)
        }
        aspectLockBtn = createTextChip(context.getString(R.string.crown_popover_aspect_lock)) {
            val selected = elementController.getSelectedElement() ?: return@createTextChip
            val before = elementController.captureSnapshot(selected)
            val next = !selected.isAspectRatioLocked()
            selected.setAspectRatioLocked(next)
            elementController.commitElementChange(selected, before)
            val w = selected.getElementWidth()
            val h = selected.getElementHeight()
            updatingSliderProgrammatically = true
            sizeSeekBar.max = (selected.getSliderWidthLimit(w, h) - 40).coerceAtLeast(0)
            sizeSeekBar.progress = (w - 40).coerceIn(0, sizeSeekBar.max)
            updatingSliderProgrammatically = false
            aspectLockBtn.setBackgroundResource(
                if (next) R.drawable.crown_chip_selected_bg else R.drawable.crown_chip_bg
            )
        }
        sizeHeader.addView(sizeValueLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sizeHeader.addView(aspectLockBtn)
        sizePopover.addView(sizeHeader)

        sizeSeekBar = SeekBar(context).apply {
            max = 360
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var tracking: ElementEdit? = null

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    tracking = capturePopoverEdit()
                }

                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser || updatingSliderProgrammatically) return
                    val edit = tracking ?: capturePopoverEdit() ?: return
                    val selected = edit.element
                    if (selected !== popoverElement) return
                    selected.resizeFromWidth(progress + 40, edit.width, edit.height)
                    sizeValueLabel.text = "${context.getString(R.string.crown_popover_size)}: ${selected.getElementWidth()}×${selected.getElementHeight()}"
                    repositionContextualBar()
                    if (tracking == null) savePopoverEdit(edit)
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    val edit = tracking
                    tracking = null
                    edit?.let(::savePopoverEdit)
                }
            })
        }
        sizePopover.addView(sizeSeekBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(8) })

        // Row 2: Corner presets (Sharp / Soft / Round)
        cornerRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val cornerChips = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cornerLabel = TextView(context).apply {
            text = context.getString(R.string.crown_popover_radius)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(color(R.color.crown_text_secondary))
        }
        cornerRow.addView(cornerLabel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        cornerRow.addView(cornerChips)
        val presets = listOf(
            0 to R.string.crown_radius_sharp,
            1 to R.string.crown_radius_pill,
            2 to R.string.crown_radius_round
        )
        for ((presetId, resId) in presets) {
            val chip = createTextChip(context.getString(resId)) {
                val selected = elementController.getSelectedElement() ?: return@createTextChip
                val before = elementController.captureSnapshot(selected)
                selected.setRoundedPreset(presetId)
                selected.save()
                elementController.commitElementChange(selected, before)
                updateTopBarStates()
            }.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
            cornerChips.addView(chip, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { if (presetId > 0) marginStart = dp(6) })
        }
        sizePopover.addView(cornerRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Row 3: Opacity
        opacityValueLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(color(R.color.crown_text_primary))
            setTypeface(typeface, Typeface.BOLD)
        }
        sizePopover.addView(opacityValueLabel)

        opacitySeekBar = SeekBar(context).apply {
            max = 90
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var tracking: ElementEdit? = null
                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    tracking = capturePopoverEdit()
                }

                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser || updatingSliderProgrammatically) return
                    val edit = tracking ?: capturePopoverEdit() ?: return
                    val selected = edit.element
                    if (selected !== popoverElement) return
                    val percent = (progress + 10).coerceIn(10, 100)
                    selected.setOverallOpacityPercent(percent)
                    opacityValueLabel.text = "${context.getString(R.string.crown_popover_opacity)}: $percent%"
                    if (tracking == null) savePopoverEdit(edit)
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    val edit = tracking
                    tracking = null
                    edit?.let(::savePopoverEdit)
                }
            })
        }
        sizePopover.addView(opacitySeekBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        val params = FrameLayout.LayoutParams(
            dp(268),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        )
        overlayRoot.addView(sizePopover, params)
    }

    private fun toggleSizePopover() {
        val selected = elementController.getSelectedElement() ?: return
        val show = !sizePopoverVisible
        dismissPopovers()
        if (show) {
            sizePopoverVisible = true
            popoverElement = selected
            updatingSliderProgrammatically = true
            val w = selected.getElementWidth()
            val h = selected.getElementHeight()
            sizeSeekBar.max = (selected.getSliderWidthLimit(w, h) - 40).coerceAtLeast(0)
            sizeValueLabel.text = "${context.getString(R.string.crown_popover_size)}: ${w}×${h}"
            sizeSeekBar.progress = (w - 40).coerceIn(0, sizeSeekBar.max)
            aspectLockBtn.setBackgroundResource(
                if (selected.isAspectRatioLocked()) R.drawable.crown_chip_selected_bg else R.drawable.crown_chip_bg
            )
            cornerRow.visibility = if (selected.getCrownStyle()?.radius != null) View.VISIBLE else View.GONE
            val opacity = selected.getOverallOpacityPercent() ?: 85
            opacityValueLabel.text = "${context.getString(R.string.crown_popover_opacity)}: $opacity%"
            opacitySeekBar.progress = (opacity - 10).coerceIn(0, opacitySeekBar.max)
            updatingSliderProgrammatically = false

            sizePopover.visibility = View.VISIBLE
            contextualBar.visibility = View.GONE
            focusPopover(sizePopover, ctxSize.view)
            overlayRoot.post { repositionSizePopover() }
        }
        updateTopBarStates()
    }

    private fun buildThemePopover() {
        themePopover = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(12).toFloat()
            isClickable = true
        }

        val header = TextView(context).apply {
            text = context.getString(R.string.crown_theme_section)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.crown_text_primary))
        }
        themePopover.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        // 2x2 grid of 4 material theme chips
        val themes = CrownMaterialTheme.values()
        for (rowIdx in 0 until 2) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (colIdx in 0 until 2) {
                val idx = rowIdx * 2 + colIdx
                val theme = themes[idx]
                val chip = createTextChip(context.getString(theme.labelRes)) {
                    elementController.applyMaterialThemeToAll(theme)
                    syncThemePopover()
                }.apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                themeChipMap[theme] = chip
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (colIdx == 0) marginEnd = dp(4) else marginStart = dp(4)
                }
                row.addView(chip, lp)
            }
            themePopover.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }

        // Screen auto-color button
        val autoColorBtn = createIconTextChip(
            R.drawable.phc_action_auto_color,
            context.getString(R.string.crown_auto_color_all_action),
            false
        ) {
            dismissPopovers()
            elementController.applyCrownAutoColorsToAllFromToolbar()
        }
        themePopover.addView(autoColorBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        upgradeClassicChip = createTextChip(context.getString(R.string.crown_theme_upgrade_classic)) {
            dismissPopovers()
            elementController.upgradeClassicElements()
        }
        themePopover.addView(upgradeClassicChip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        // Idle fade toggle row
        idleFadeSwitch = SwitchCompat(context).apply {
            AppSwitchStyle.apply(this)
            setOnCheckedChangeListener { _, isChecked ->
                elementController.setIdleFadeEnabled(isChecked)
            }
        }
        themePopover.addView(
            createToggleRow(context.getString(R.string.crown_idle_fade_switch), idleFadeSwitch),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(4) }
        )

        // Safe area toggle row
        safeAreaSwitch = SwitchCompat(context).apply {
            AppSwitchStyle.apply(this)
            setOnCheckedChangeListener { _, isChecked ->
                elementController.setSafeAreaEnabled(isChecked)
            }
        }
        themePopover.addView(
            createToggleRow(context.getString(R.string.crown_safe_area_switch), safeAreaSwitch),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        themePopoverScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            // Drawn above the selection bar (10dp) like the other popovers; no shadow of its own
            elevation = dp(12).toFloat()
            outlineProvider = null
            addView(themePopover)
        }
        overlayRoot.addView(themePopoverScroll, FrameLayout.LayoutParams(dp(268),
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
    }

    private fun buildIconPopover() {
        iconPopover = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(12).toFloat()
            visibility = View.GONE
            isClickable = true
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(context).apply {
            text = context.getString(R.string.crown_icon_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.crown_text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // Close: a bare × at the top right, no chip behind it.
        headerRow.addView(ImageView(context).apply {
            setImageResource(R.drawable.phc_action_close)
            imageTintList = android.content.res.ColorStateList.valueOf(color(R.color.crown_text_secondary))
            setPadding(dp(6), dp(6), dp(6), dp(6))
            contentDescription = context.getString(R.string.crown_close)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dismissPopovers()
                refresh()
            }
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        iconPopover.addView(headerRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val modes = listOf(
            Element.CROWN_CONTENT_MODE_TEXT to R.string.crown_content_mode_text,
            Element.CROWN_CONTENT_MODE_ICON to R.string.crown_content_mode_icon,
            Element.CROWN_CONTENT_MODE_ICON_TEXT to R.string.crown_content_mode_icon_text
        )
        for ((mode, labelRes) in modes) {
            val chip = createTextChip(context.getString(labelRes)) {
                val selected = elementController.getSelectedElement() ?: return@createTextChip
                val before = elementController.captureSnapshot(selected)
                selected.setCrownContentMode(mode)
                elementController.commitElementChange(selected, before)
                syncIconPopover()
            }
            iconModeChips[mode] = chip
            modeRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(4) })
        }
        iconPopover.addView(modeRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // Every icon at once (ten to a row): no scrolling, so no card is ever cut off.
        for (rowIcons in CrownSurfaceRenderer.ALL_ICONS.chunked(ICON_COLUMNS)) {
            // No vertical centring here: with a bottom margin it shifts each card
            // up past the row's top edge and clips the card's top border.
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (icon in rowIcons) {
                row.addView(IconChipView(icon), LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    marginEnd = dp(4)
                    bottomMargin = dp(4)
                })
            }
            grid.addView(row)
        }
        // Scrolls only when the screen is too short for all rows.
        val scroller = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(grid)
        }
        iconPopover.addView(scroller, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        )
        overlayRoot.addView(iconPopover, params)
    }

    private fun fadeIn(view: View) {
        view.animate().cancel()
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate().alpha(1f).setDuration(160).withEndAction(null).start()
    }

    private fun fadeOut(view: View) {
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(120).withEndAction {
            view.visibility = View.GONE
            view.alpha = 1f
        }.start()
    }

    private fun repositionIconPopover() {
        val selected = elementController.getSelectedElement() ?: return
        val hostW = overlayRoot.width
        val hostH = overlayRoot.height
        if (hostW <= 0 || hostH <= 0) return
        iconPopover.measure(
            View.MeasureSpec.makeMeasureSpec(hostW - dp(24), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(hostH, View.MeasureSpec.AT_MOST)
        )
        val popW = iconPopover.measuredWidth
        val popH = iconPopover.measuredHeight
        val topSafe = popoverTop()
        val elCenterX = selected.x + selected.width * 0.5f
        val leftSide = (selected.x - popW - dp(12)).roundToInt()
        val rightSide = (selected.x + selected.width + dp(12)).roundToInt()
        // Keep clear of an open side panel: the popover must not slide under it.
        val span = elementController.superPagesController.visiblePanelSpan()
        val minLeft = if (span != null && span.first < hostW / 2) span.last + 1 + dp(12) else dp(12)
        val maxLeft = (if (span != null && span.first >= hostW / 2) span.first - dp(12) else hostW - dp(12)) - popW
        fun fits(x: Int) = x in minLeft..maxLeft
        val preferredLeft = when {
            elCenterX > hostW * 0.5f && fits(leftSide) -> leftSide
            elCenterX <= hostW * 0.5f && fits(rightSide) -> rightSide
            fits(leftSide) -> leftSide
            fits(rightSide) -> rightSide
            else -> maxLeft
        }
        val left = preferredLeft.coerceIn(dp(12), (hostW - popW - dp(12)).coerceAtLeast(dp(12)))
        val top = (selected.y + selected.height * 0.5f - popH * 0.5f)
            .roundToInt()
            .coerceIn(topSafe, (hostH - popH - dp(14)).coerceAtLeast(topSafe))
        val lp = iconPopover.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = left
        lp.topMargin = top
        iconPopover.layoutParams = lp
    }

    fun showIconPicker() {
        if (elementController.getMode() != ElementController.Mode.Edit) return
        if (elementController.getSelectedElement()?.supportsCrownIcon() != true) return
        if (!iconPopoverVisible) {
            toggleIconPopover()
        } else {
            syncIconPopover()
        }
    }

    private fun toggleIconPopover() {
        val selected = elementController.getSelectedElement() ?: return
        val opener = overlayRoot.rootView.findFocus()?.takeIf { elementController.isInfoPageVisible() }
            ?: ctxIcon.view
        val show = !iconPopoverVisible
        dismissPopovers()
        if (show) {
            popoverElement = selected
            iconPopoverVisible = true
            syncIconPopover()
            fadeIn(iconPopover)
            contextualBar.visibility = View.GONE
            focusPopover(iconPopover, opener)
            overlayRoot.post { repositionIconPopover() }
        }
        updateTopBarStates()
    }

    private fun syncIconPopover() {
        val selected = elementController.getSelectedElement() ?: return
        val mode = selected.crownContentMode()
        for ((chipMode, chip) in iconModeChips) {
            val active = chipMode == mode ||
                (mode == Element.CROWN_CONTENT_MODE_AUTO && chipMode == Element.CROWN_CONTENT_MODE_ICON_TEXT)
            chip.setBackgroundResource(
                if (active) R.drawable.crown_chip_selected_bg else R.drawable.crown_chip_bg
            )
        }
    }

    private inner class IconChipView(private val icon: String) : View(context) {
        init {
            setBackgroundResource(R.drawable.crown_chip_bg)
            contentDescription = icon.replace('_', ' ')
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val selected = elementController.getSelectedElement() ?: return@setOnClickListener
                val before = elementController.captureSnapshot(selected)
                selected.setCrownIcon(icon)
                if (selected.crownContentMode() == Element.CROWN_CONTENT_MODE_AUTO) {
                    selected.setCrownContentMode(Element.CROWN_CONTENT_MODE_ICON_TEXT)
                }
                elementController.commitElementChange(selected, before)
                syncIconPopover()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val density = resources.displayMetrics.density
            elementController.surfaceRenderer.drawIcon(
                canvas, icon, width / 2f, height / 2f,
                minOf(width, height).toFloat(), density, color(R.color.crown_text_primary)
            )
        }
    }

    private fun toggleThemePopover() {
        val show = !themePopoverVisible
        dismissPopovers()
        if (show) {
            themePopoverVisible = true
            syncThemePopover()
            themePopoverScroll.visibility = View.VISIBLE
            placeThemePopover()
            fadeHide(contextualBar)
            focusPopover(themePopoverScroll, themeItem.view)
        }
        updateTopBarStates()
    }

    /** Under the toolbar's theme button, or over it where there is more room. */
    private fun placeThemePopover() {
        if (themePopoverVisible) placeByToolbar(themePopoverScroll, themeItem.view)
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

    private fun syncThemePopover() {
        val activeTheme = elementController.materialTheme
        for ((theme, chip) in themeChipMap) {
            chip.setBackgroundResource(
                if (theme == activeTheme) R.drawable.crown_chip_selected_bg else R.drawable.crown_chip_bg
            )
        }
        idleFadeSwitch.setOnCheckedChangeListener(null)
        idleFadeSwitch.isChecked = CrownMaterialTheme.isIdleFadeEnabled(context)
        idleFadeSwitch.setOnCheckedChangeListener { _, isChecked ->
            elementController.setIdleFadeEnabled(isChecked)
        }
        safeAreaSwitch.setOnCheckedChangeListener(null)
        safeAreaSwitch.isChecked = CrownMaterialTheme.isSafeAreaEnabled(context)
        safeAreaSwitch.setOnCheckedChangeListener { _, isChecked ->
            elementController.setSafeAreaEnabled(isChecked)
        }
        upgradeClassicChip.visibility = if (elementController.hasClassicElements()) View.VISIBLE else View.GONE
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

    private fun createIconTextChip(iconRes: Int, label: String, accentBg: Boolean, onClick: () -> Unit): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundResource(if (accentBg) R.drawable.crown_chip_selected_bg else R.drawable.crown_chip_bg)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            isFocusable = true
            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(color(R.color.crown_text_primary))
            }
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.crown_text_primary))
                maxLines = 1
            }
            addView(icon, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(4) })
            addView(tv)
            setOnClickListener { onClick() }
        }
    }

    private fun createToggleRow(label: String, toggle: SwitchCompat): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { toggle.isChecked = !toggle.isChecked }
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(color(R.color.crown_text_primary))
            }
            toggle.minimumWidth = dp(56)
            toggle.minimumHeight = dp(40)
            addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(toggle)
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
