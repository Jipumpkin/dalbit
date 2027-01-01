/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import androidx.core.view.doOnLayout
import android.content.ContentValues
import android.content.Context
import kotlin.math.roundToInt
import android.preference.PreferenceManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

import com.limelight.ui.status.Notice
import com.limelight.Game
import com.limelight.LimeLog
import com.limelight.R
import com.limelight.binding.input.advance_setting.ControllerManager
import com.limelight.binding.input.advance_setting.DeckKeys
import com.limelight.binding.input.advance_setting.DirectConfigAction
import com.limelight.binding.input.advance_setting.DirectConfigSwitchState
import com.limelight.binding.input.advance_setting.KeyPicker
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.superpage.DeckPage
import com.limelight.binding.input.advance_setting.superpage.SuperPageLayout
import com.limelight.binding.input.advance_setting.superpage.SuperPagesController
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintWindow
import java.util.ArrayList
import java.util.HashMap

class ElementController(private val controllerManager: ControllerManager, layout: FrameLayout, context: Context) {

    // 空按键
    private val context: Context = context
    private val game: Game? = context as? Game
    private val handler: Handler = Handler(Looper.getMainLooper())
    private val directConfigSwitch = DirectConfigSwitchState()
    private var dispatchingElement: Element? = null


    private var gamepadInputContext = GamepadInputContext()

    private val elementList = ArrayList<Element>()

    val elements: List<Element>
        get() = elementList
    private var elementIds: List<Long>? = null
    private var keyEventRunnableMap: MutableMap<Short, Runnable> = HashMap()
    private var mouseEventRunnableMap: MutableMap<Int, Runnable> = HashMap()
    private var elementsLayout: FrameLayout = layout
    private var mode: Mode = Mode.Normal
    private var returnToGameMenuAfterEdit: (() -> Unit)? = null
    private val editPanel = EditPanel(context, this)
    private val pageEdit: SuperPageLayout get() = editPanel.page
    private val bottomViewAmount: Int
    private var editGridView: EditGridView
    private lateinit var resizeOverlay: CrownResizeOverlayView
    private var currentConfigId: Long = 0
    private var selectedElement: Element? = null
    private var gameVibrator = false
    private var buttonVibrator = false

    // 滚轮按住事件管理
    private var mouseScrollRunnableMap: MutableMap<Int, Runnable> = HashMap()
    private var alignmentSnapEnabled = true

    /** A dragged button stops on the lines of a grid, which are on show. */
    var gridOn = false
        private set(value) {
            field = value
            editGridView.setGrid(if (value) gridSpacing else 0)
        }

    /** How many pixels apart those lines are. */
    var gridSpacing = GRID_DEFAULT
        set(value) {
            field = value.coerceIn(GRID_MIN, GRID_MAX)
            if (gridOn) editGridView.setGrid(field)
        }

    // 拖动编辑开关变量（默认直接拖动）
    private var dragEditEnabled = false

    val surfaceRenderer = CrownSurfaceRenderer()

    /** The game's picture for blurred glass, null where the glass is clear. */
    private val backdrop: StreamBackdrop? = game?.takeIf { Build.VERSION.SDK_INT >= 31 && it.prefConfig.deckGlassBlur }
        ?.streamBackdrop?.also { it.add(this, redraw = ::redrawGlass) }

    private val transientOverlays = ArrayList<View>()

    private fun redrawGlass() {
        for (element in elementList) if (element.isShown) element.invalidate()
        for (overlay in transientOverlays) if (overlay.isShown) overlay.invalidate()
    }

    /** Lets [draw], by which [element] draws itself, show the game's picture through its glass. Not while the layout is edited. */
    internal fun overPicture(element: Element, draw: () -> Unit) = overPictureView(element, draw)

    /** Same as [overPicture] for transient overlay views attached above elements. */
    internal fun overPictureView(view: View, draw: () -> Unit) {
        if (backdrop != null && mode === Mode.Normal) {
            surfaceRenderer.behind = { canvas, opacity -> backdrop.behind(view, canvas, opacity, veilNow, button = true) }
        }
        draw()
        surfaceRenderer.behind = null
    }

    fun attachTransientOverlay(view: View, params: FrameLayout.LayoutParams) {
        (view.parent as? ViewGroup)?.removeView(view)
        transientOverlays.remove(view)
        elementsLayout.addView(view, params)
        transientOverlays.add(view)
    }

    fun updateTransientOverlay(view: View, params: FrameLayout.LayoutParams) {
        if (view.parent === elementsLayout) {
            view.layoutParams = params
        }
    }

    fun removeTransientOverlay(view: View) {
        transientOverlays.remove(view)
        (view.parent as? ViewGroup)?.removeView(view)
    }

    fun clearTransientOverlays() {
        if (transientOverlays.isEmpty()) return
        val copy = transientOverlays.toList()
        transientOverlays.clear()
        for (overlay in copy) {
            (overlay.parent as? ViewGroup)?.removeView(overlay)
        }
    }

    /** For when the stream goes away. */
    fun closeBackdrop() {
        backdrop?.remove(this)
    }
    private val historyManager = CrownEditHistoryManager()
    private val multiSelection = LinkedHashSet<Element>()
    // Toolbars at the Control Deck scale (smaller on phones)
    private val floatingToolbarController = CrownFloatingToolbarController(context, this)

    private var safeAreaEnabled: Boolean = keptSafeArea(context)
    private var idleFadeEnabled: Boolean = PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_IDLE_FADE, false)
    private var lastGeneratedElementId = 0L

    private var multiSelectMode = false
    private var multiDragStartCenters: Map<Element, Pair<Int, Int>> = emptyMap()
    private var multiDragBeforeSnapshot: List<ContentValues>? = null
    private var multiBatchBeforeSnapshot: List<ContentValues>? = null
    private var armedStyle: CrownElementStyle? = null
    private var lastInspector: Inspector? = null

    /** Whether the rows a button's settings fold away are out. */
    var inspectorUnfolded = false
    val prompts = EditPrompts(context)
    private val keys = KeyPicker(context, controllerManager)
    internal val colors = ColorPicker(context)
    private var profileWindow: TintWindow? = null
    private var tapToBindMode = false

    private var lastTapElement: Element? = null
    private var lastTapTimeMs = 0L
    private var hazardHapticElement: Element? = null
    private var anchorSizeListenerAttached = false

    private val idleFadeRunnable = Runnable {
        if (mode === Mode.Normal && idleFadeEnabled) {
            applyIdleFadeToElements(true)
        }
    }

    init {
        controllerManager.superPagesController?.onPageChanged = {
            val now = openInspector()
            if (now !== lastInspector) lastInspector?.flush()
            lastInspector = now
            if (mode === Mode.Edit) floatingToolbarController.refresh()
            updateDeckVeil()
        }
        this.editGridView = EditGridView(context)
        this.resizeOverlay = CrownResizeOverlayView(context, this)
        this.editGridView.setMarqueeListener { left, top, right, bottom ->
            handleMarqueeFinished(left, top, right, bottom)
        }
        this.bottomViewAmount = elementsLayout.childCount
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        this.alignmentSnapEnabled = preferences.getBoolean(PREF_CROWN_ALIGNMENT_SNAP_ENABLED, true)
        gridSpacing = preferences.getInt(PREF_GRID_SPACING, GRID_DEFAULT)
        gridOn = preferences.getBoolean(PREF_GRID_ON, false)
    }

    interface SendEventHandler {
        fun sendEvent(down: Boolean)

        /**
         * Delivers a DigitalSwitchButton transition and identifies cleanup releases.
         * Existing handlers retain their normal press/release behavior by default.
         */
        fun sendDigitalSwitchEvent(down: Boolean, cleanup: Boolean) {
            sendEvent(down)
        }

        fun sendEvent(analog1: Int, analog2: Int)
    }

    enum class Mode {
        Normal,
        Edit,
        Select
    }

    class GamepadInputContext {
        @JvmField
        var inputMap: Short = 0x0000
        @JvmField
        var leftTrigger: Byte = 0x00
        @JvmField
        var rightTrigger: Byte = 0x00
        @JvmField
        var rightStickX: Short = 0x0000
        @JvmField
        var rightStickY: Short = 0x0000
        @JvmField
        var leftStickX: Short = 0x0000
        @JvmField
        var leftStickY: Short = 0x0000
    }

    class SnapResult(val centralX: Int, val centralY: Int)

    private class AxisSnap(center: Int) {
        private var center = center
        private var guideOffset = 0
        private var distance = Integer.MAX_VALUE
        private var matched = false

        fun consider(candidateCenter: Int, movingOffset: Int, targetGuide: Int, threshold: Int) {
            val candidateGuide = candidateCenter + movingOffset
            val candidateDistance = Math.abs(candidateGuide - targetGuide)
            if (candidateDistance > threshold || candidateDistance >= distance) {
                return
            }

            this.center = targetGuide - movingOffset
            guideOffset = movingOffset
            distance = candidateDistance
            matched = true
        }

        fun isMatched(): Boolean {
            return matched
        }

        fun getCenter(): Int {
            return center
        }

        fun getGuide(finalCenter: Int): Float {
            return if (matched) finalCenter + guideOffset.toFloat() else EditGridView.NO_GUIDE
        }
    }

    companion object {
        private const val PREF_IDLE_FADE = "crown_idle_fade_enabled"
        private const val PREF_SAFE_AREA = "crown_safe_area_enabled"

        internal fun keptSafeArea(context: Context): Boolean =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_SAFE_AREA, true)

        // 空按键
        private const val SPECIAL_KEY_NULL = "null"
        // 手柄左摇杆
        private const val SPECIAL_KEY_GAMEPAD_LEFT_STICK = "LS"
        // 手柄右摇杆
        private const val SPECIAL_KEY_GAMEPAD_RIGHT_STICK = "RS"
        // 手柄左触发器
        private const val SPECIAL_KEY_GAMEPAD_LEFT_TRIGGER = "lt"
        // 手柄右触发器
        private const val SPECIAL_KEY_GAMEPAD_RIGHT_TRIGGER = "rt"
        // 滚轮上滚
        private const val SPECIAL_KEY_MOUSE_SCROLL_UP = "SU"
        // 滚轮下滚
        private const val SPECIAL_KEY_MOUSE_SCROLL_DOWN = "SD"
        private const val SPECIAL_KEY_MOUSE_MODE_SWITCH = "MMS"
        private const val SPECIAL_KEY_CLASSIC_MOUSE_SWITCH = "CMS" // 经典鼠标
        private const val SPECIAL_KEY_TRACKPAD_MODE = "TPM"         // 触控板
        private const val SPECIAL_KEY_MULTI_TOUCH_MODE = "MTM"      // 多点触控
        private const val SPECIAL_KEY_MOUSE_ENABLE_SWITCH = "MES"
        private const val SPECIAL_KEY_PC_KEYBOARD_SWITCH = "PKS"
        private const val SPECIAL_KEY_ANDROID_KEYBOARD_SWITCH = "AKS"
        // 切换配置
        private const val SPECIAL_KEY_CONFIG_SWITCH = "CSW"
        private const val SPECIAL_KEY_PAN_ZOOM_MODE = "PZM"
        private const val SPECIAL_KEY_OPEN_GAME_MENU = "OGM"
        private const val SPECIAL_KEY_EDIT_MODE_SWITCH = "EMS" // 编辑模式
        private const val SPECIAL_KEY_MOUSE_MOVE_ONLY = "MMO" // 仅鼠标移动
        private const val SPECIAL_KEY_DS5_TOUCHPAD_CYCLE = "DSC" // DS5 触摸板 开/关

        private val PREF_CROWN_ALIGNMENT_SNAP_ENABLED = "crown_alignment_snap_enabled"
        private const val ALIGNMENT_SNAP_THRESHOLD_DP = 8
        private const val PREF_GRID_ON = "crown_grid_on"
        private const val PREF_GRID_SPACING = "crown_grid_spacing"
        const val GRID_MIN = 10
        const val GRID_MAX = 90
        /** In the middle of the slider. */
        const val GRID_DEFAULT = 50
        private const val IDLE_FADE_TIMEOUT_MS = 3000L
        private const val IDLE_FADE_ALPHA = 0.32f

        private const val MOUSE_SCROLL_INITIAL_DELAY = 150 // 初始延迟（毫秒）
        private var MOUSE_SCROLL_REPEAT_INTERVAL = 100 // 重复间隔（毫秒）

        @JvmStatic
        fun setMouseScrollRepeatInterval(interval: Int) {
            MOUSE_SCROLL_REPEAT_INTERVAL = interval
        }
    }

    val superPagesController: SuperPagesController
        get() = controllerManager.superPagesController!!

    // 设置拖动编辑开关的方法
    /** A button moves only once it has been held, not as soon as it is dragged. */
    fun isDragEditEnabled(): Boolean = dragEditEnabled

    fun setDragEditEnabled(enabled: Boolean) {
        this.dragEditEnabled = enabled
    }

    fun switchGrid(on: Boolean) {
        gridOn = on
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF_GRID_ON, on).apply()
        editPanel.page.sync()
        if (mode === Mode.Edit) floatingToolbarController.refresh()
    }

    fun saveGridSpacing() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(PREF_GRID_SPACING, gridSpacing).apply()
    }

    fun setSelectedElement(element: Element?) {
        if (selectedElement === element) return
        val previous = selectedElement
        selectedElement = element
        if (previous != null) previous.invalidate()
        if (element != null) element.invalidate()
        if (mode === Mode.Edit) {
            floatingToolbarController.refresh()
        }
    }

    fun getSelectedElement(): Element? = selectedElement

    fun isSelectedElement(element: Element): Boolean {
        return selectedElement === element
    }

    fun isSafeAreaEnabled(): Boolean = safeAreaEnabled

    fun isIdleFadeEnabled(): Boolean = idleFadeEnabled

    fun setSafeAreaEnabled(enabled: Boolean) {
        safeAreaEnabled = enabled
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF_SAFE_AREA, enabled).apply()
        editGridView.setSafeAreaEnabled(enabled)
        editPanel.page.sync()
        if (mode === Mode.Edit) {
            floatingToolbarController.refresh()
        }
    }

    fun setIdleFadeEnabled(enabled: Boolean) {
        idleFadeEnabled = enabled
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF_IDLE_FADE, enabled).apply()
        handler.removeCallbacks(idleFadeRunnable)
        applyIdleFadeToElements(false)
        if (enabled && mode === Mode.Normal) {
            scheduleIdleFade()
        }
        editPanel.page.sync()
        if (mode === Mode.Edit) {
            floatingToolbarController.refresh()
        }
    }

    fun notifyElementUserActivity() {
        handler.removeCallbacks(idleFadeRunnable)
        if (mode === Mode.Normal && idleFadeEnabled) {
            applyIdleFadeToElements(false)
            scheduleIdleFade()
        }
    }

    private fun scheduleIdleFade() {
        handler.removeCallbacks(idleFadeRunnable)
        if (idleFadeEnabled && mode === Mode.Normal) {
            handler.postDelayed(idleFadeRunnable, IDLE_FADE_TIMEOUT_MS)
        }
    }

    private fun applyIdleFadeToElements(fade: Boolean) {
        for (el in elementList) {
            if (el.visibility != View.VISIBLE) continue
            el.animate().cancel()
            if (fade) {
                el.animate().alpha(IDLE_FADE_ALPHA).setDuration(240L).start()
            } else {
                if (el.alpha != 1f) {
                    el.alpha = 1f
                }
            }
        }
    }

    fun isAlignmentSnapEnabled(): Boolean = alignmentSnapEnabled

    fun setAlignmentSnapEnabled(enabled: Boolean) {
        alignmentSnapEnabled = enabled
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(PREF_CROWN_ALIGNMENT_SNAP_ENABLED, enabled)
            .apply()
        if (!enabled) {
            clearAlignmentGuides()
        }
        editPanel.page.sync()
    }

    fun showToast(message: String) = Notice.show(context, message)

    /** Puts a new button of that kind where there is room for it, in the theme's look. */
    fun addFromTemplate(template: ContentValues) {
        val dbHelper = controllerManager.superConfigDatabaseHelper!!
        val before = historyManager.captureConfigSnapshot(dbHelper, currentConfigId)
        val created = place(template)
        val after = historyManager.captureConfigSnapshot(dbHelper, currentConfigId)
        historyManager.commitFullConfig(before, after, created.elementId)
        setSelectedElement(created)
        controllerManager.superPagesController?.let { pages ->
            pages.openNewPage(pages.pageNull)
        }
        floatingToolbarController.refresh()
    }

    /** Makes an empty group for [element], which [tie] connects with it, as one step to undo. */
    fun addGroupFor(element: Element, tie: (GroupButton) -> Unit) {
        val before = captureAll() ?: return
        val template = GroupButton.getInitialInfo()
        // Numbered, or a list of groups would be all the same name
        val name = template.getAsString(Element.COLUMN_STRING_ELEMENT_TEXT)
        val names = elementList.filterIsInstance<GroupButton>().map { it.getText() }
        template.put(Element.COLUMN_STRING_ELEMENT_TEXT, generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name $it" }.first { it !in names })
        tie(place(template) as GroupButton)
        element.save()
        commitAll(element, before)
        showToast(context.getString(R.string.wheel_new_group_created))
    }

    private fun place(template: ContentValues): Element {
        val cv = ContentValues(template)
        val elType = cv.getAsInteger(Element.COLUMN_INT_ELEMENT_TYPE)
        if (elType != Element.ELEMENT_TYPE_SIMPLIFY_PERFORMANCE) {
            val ground = cv.getAsInteger(Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR)
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(cv)
            // These two begin without any glass where they catch the finger
            if (elType == Element.ELEMENT_TYPE_INVISIBLE_ANALOG_STICK || elType == Element.ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK) {
                cv.put(Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR, ground)
            }
            if (cv.getAsInteger(Element.COLUMN_INT_ELEMENT_RADIUS) == 24) {
                cv.put(Element.COLUMN_INT_ELEMENT_RADIUS, dp(14))
            }
        }
        val mergedExtras = HashMap<String, Any>()
        val rawExtras = cv.getAsString(Element.COLUMN_STRING_EXTRA_ATTRIBUTES)
        if (!rawExtras.isNullOrBlank()) {
            runCatching {
                val type = object : TypeToken<Map<String, Any>>() {}.type
                Gson().fromJson<Map<String, Any>>(rawExtras, type)
            }.getOrNull()?.let { mergedExtras.putAll(it) }
        }
        mergedExtras[Element.CROWN_EXTRA_MATERIAL_PRESET] = CrownMaterialTheme.FROSTED_GLASS.id
        mergedExtras[Element.CROWN_EXTRA_GLASS_OPACITY] = 100
        cv.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, Gson().toJson(mergedExtras))
        val w = cv.getAsInteger(Element.COLUMN_INT_ELEMENT_WIDTH) ?: dp(56)
        val h = cv.getAsInteger(Element.COLUMN_INT_ELEMENT_HEIGHT) ?: dp(56)
        val (spawnX, spawnY) = findSmartSpawnCenter(w, h)
        cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, spawnX)
        cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, spawnY)
        return addElement(cv)
    }

    fun applyTemplateBundle(bundleType: CrownTemplateBundles.BundleType) {
        val dbHelper = controllerManager.superConfigDatabaseHelper!!
        val before = historyManager.captureConfigSnapshot(dbHelper, currentConfigId)
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val canvasH = elementsLayout.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels
        val created = CrownTemplateBundles.applyBundle(
            type = bundleType,
            context = context,
            screenWidth = canvasW,
            screenHeight = canvasH,
            density = context.resources.displayMetrics.density
        ) { cv -> addElement(cv) }
        if (created.isEmpty()) {
            showToast(context.getString(R.string.crown_bundle_canvas_too_small))
            return
        }
        for (element in created) {
            element.setCrownExtra(Element.CROWN_EXTRA_MATERIAL_PRESET, CrownMaterialTheme.FROSTED_GLASS.id)
            element.setOverallOpacityPercent(100)
            element.persistCrownExtras()
            element.persistCrownLayoutExtras()
        }
        val after = historyManager.captureConfigSnapshot(dbHelper, currentConfigId)
        historyManager.commitFullConfig(before, after, created.lastOrNull()?.elementId)
        setSelectedElement(created.lastOrNull())
        controllerManager.superPagesController?.let { pages ->
            pages.openNewPage(pages.pageNull)
        }
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_bundle_added, context.getString(bundleType.labelRes)))
    }

    /** For a new profile that begins with a set: as soon as there is a canvas to lay it out on. */
    fun beginWithBundle(bundleType: CrownTemplateBundles.BundleType) = elementsLayout.doOnLayout {
        it.post { if (isEditing()) applyTemplateBundle(bundleType) }
    }

    private fun findSmartSpawnCenter(targetW: Int, targetH: Int): Pair<Int, Int> {
        val canvasW = (elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels)
        val canvasH = (elementsLayout.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels)
        val halfW = targetW / 2
        val halfH = targetH / 2
        val startX = (canvasW / 2).coerceIn(halfW, (canvasW - halfW).coerceAtLeast(halfW))
        val startY = if (CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)) {
            val zone = CrownLayoutSlot.portraitControlZone(
                canvasW, canvasH, density = context.resources.displayMetrics.density
            )
            (zone.top + zone.height / 2).coerceIn(halfH, (canvasH - halfH).coerceAtLeast(halfH))
        } else {
            (canvasH / 2).coerceIn(halfH, (canvasH - halfH).coerceAtLeast(halfH))
        }
        val pad = dp(10)
        val step = dp(36).coerceAtLeast(24)

        fun collides(cx: Int, cy: Int): Boolean {
            val l = cx - halfW - pad
            val r = cx + halfW + pad
            val t = cy - halfH - pad
            val b = cy + halfH + pad
            for (el in elementList) {
                if (el.visibility != View.VISIBLE) continue
                val elL = el.getElementCentralX() - el.getElementWidth() / 2
                val elR = el.getElementCentralX() + el.getElementWidth() / 2
                val elT = el.getElementCentralY() - el.getElementHeight() / 2
                val elB = el.getElementCentralY() + el.getElementHeight() / 2
                if (l < elR && r > elL && t < elB && b > elT) {
                    return true
                }
            }
            return false
        }

        fun snapX(x: Int) = editGridHandle(x).coerceIn(halfW, (canvasW - (targetW - halfW)).coerceAtLeast(halfW))
        fun snapY(y: Int) = editGridHandle(y).coerceIn(halfH, (canvasH - (targetH - halfH)).coerceAtLeast(halfH))
        val center = Pair(snapX(startX), snapY(startY))
        if (!collides(center.first, center.second)) return center
        for (ring in 1..6) {
            for (dxRing in -ring..ring) {
                for (dyRing in -ring..ring) {
                    if (Math.abs(dxRing) != ring && Math.abs(dyRing) != ring) continue
                    val cx = snapX(startX + dxRing * step)
                    val cy = snapY(startY + dyRing * step)
                    if (!collides(cx, cy)) {
                        return Pair(cx, cy)
                    }
                }
            }
        }
        return center
    }

    private fun exitCrownEditMode(closePanel: Boolean = false) {
        if (mode !== Mode.Edit) return
        val returnToGameMenu = returnToGameMenuAfterEdit
        returnToGameMenuAfterEdit = null
        changeMode(Mode.Normal)
        val activeGame = game
        if (activeGame != null) {
            controllerManager.deckPanel.waitForBack()
        }
        val pages = controllerManager.superPagesController!!
        if (closePanel) {
            if (activeGame == null) {
                // The offline editor goes with it
                returnToGameMenu?.invoke()
                return
            }
            if (!activeGame.isCrownFeatureEnabled) {
                controllerManager.hide()
            }
            // open() above left the panel closed; just restore the Back key
            activeGame.setcurrentBackKeyMenu(
                if (returnToGameMenu != null || activeGame.getCurrentBackKeyMenuMode() === Game.BackKeyMenuMode.NO_MENU)
                    Game.BackKeyMenuMode.GAME_MENU else Game.BackKeyMenuMode.CROWN_MODE)
            return
        }
        if (returnToGameMenu != null) {
            activeGame?.setcurrentBackKeyMenu(Game.BackKeyMenuMode.GAME_MENU)
            returnToGameMenu()
            return
        }
        if (activeGame == null) return
        val returnMode = if (activeGame.getCurrentBackKeyMenuMode() === Game.BackKeyMenuMode.NO_MENU)
            Game.BackKeyMenuMode.GAME_MENU else Game.BackKeyMenuMode.CROWN_MODE
        activeGame.setcurrentBackKeyMenu(returnMode)
        // Back arrow: the main panel comes back whatever "Back opens this panel" is set to
        controllerManager.deckPanel.show()
    }

    /** Saves what is being changed on a settings page at once, for when the app may not come back. */
    fun flushSettings() {
        lastInspector?.flush()
    }

    fun dispose() {
        flushSettings()
        dismissWindows()
        clearTransientOverlays()
        closeBackdrop()
        handler.removeCallbacksAndMessages(null)
        game?.setLayoutEditing(false)
        removeAllElementsOnScreen()
    }

    /** At once, for when the screen under them goes away. */
    fun dismissWindows() {
        prompts.dismiss()
        keys.dismiss()
        colors.dismiss()
        profileWindow?.dismiss()
    }

    fun getHandler(): Handler {
        return handler
    }

    fun beginElementEvent(element: Element, action: Int) {
        dispatchingElement = element
        if (action == MotionEvent.ACTION_DOWN) directConfigSwitch.begin(element)
    }

    fun endElementEvent(element: Element, action: Int) {
        dispatchingElement = null
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            directConfigSwitch.finish(element, action == MotionEvent.ACTION_CANCEL)
        }
    }

    fun cancelDirectConfigSwitch() {
        directConfigSwitch.reset()
    }

    fun finishStreamTouch(action: Int) {
        if (action == MotionEvent.ACTION_CANCEL) {
            directConfigSwitch.reset()
        } else if (action == MotionEvent.ACTION_UP) {
            val target = directConfigSwitch.takeCompletedTarget()
            val activeGame = game
            if (target != null && activeGame != null && !activeGame.isFinishing && !activeGame.isDestroyed
                && mode === Mode.Normal && elementsLayout.isAttachedToWindow) {
                controllerManager.pageConfigController!!.switchDirectlyToConfig(target)
            }
        }
    }

    fun loadAllElement(configId: Long) {
        directConfigSwitch.reset()
        val profileChanged = currentConfigId != configId
        if (profileChanged) {
            historyManager.clear()
            multiSelectMode = false
            armedStyle = null
            tapToBindMode = false
            editGridView.setMarqueeEnabled(false)
            floatingToolbarController.dismissPopovers()
            if (mode === Mode.Edit) {
                controllerManager.superPagesController?.let { pages ->
                    if (pages.pageNow !== pageEdit) pages.openNewPage(pages.pageNull)
                }
            }
        }
        multiSelection.clear()
        selectedElement = null
        lastTapElement = null
        lastTapTimeMs = 0L
        hazardHapticElement = null
        multiDragStartCenters = emptyMap()
        multiDragBeforeSnapshot = null
        multiBatchBeforeSnapshot = null
        beforeOpacity = null
        clearAlignmentGuides()
        currentConfigId = configId
        removeAllElementsOnScreen()
        elementIds = controllerManager.superConfigDatabaseHelper!!.queryAllElementIds(configId)

        // 用于在第二阶段链接关系的 GroupButton 列表
        val groupButtonsToLink = ArrayList<GroupButton>()

        // --- 阶段一：创建所有 Element 对象 ---
        // 遍历所有 elementId，不区分类型，统一调用 loadElement 创建对象
        for (elementId in elementIds!!) {
            val newElement = loadElement(elementId)

            // 如果创建的是一个 GroupButton，将其添加到待链接列表
            if (newElement is GroupButton) {
                groupButtonsToLink.add(newElement as GroupButton)
            }
        }

        // --- 阶段二：链接 GroupButton 的子元素 ---
        // 此时，`elementList` 列表已经包含了当前配置下的所有 Element 对象
        for (gb in groupButtonsToLink) {
            // 调用我们将在 GroupButton 类中添加的新方法
            gb.linkChildElements(elementList)
        }

        applyIdleFadeToElements(false)
        if (mode === Mode.Normal && idleFadeEnabled) {
            scheduleIdleFade()
        }
        if (!anchorSizeListenerAttached) {
            anchorSizeListenerAttached = true
            elementsLayout.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    view: View,
                    left: Int, top: Int, right: Int, bottom: Int,
                    oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
                ) {
                    if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                        applyStoredAnchors()
                    }
                }
            })
        }
        elementsLayout.post { applyStoredAnchors() }
        if (mode === Mode.Edit) floatingToolbarController.onElementDragFinished()
    }

    /**
     * Re-derives runtime geometry from the stored basis. This never writes geometry back to the
     * database: a transient canvas (e.g. before the window rotates) can only misplace
     * elements for that frame, and the next size change restores them.
     */
    private fun applyStoredAnchors() {
        val canvasW = elementsLayout.width
        val canvasH = elementsLayout.height
        if (canvasW <= 0 || canvasH <= 0) return
        val isPortrait = CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)
        val defaultPortraitPlacements = if (isPortrait) {
            var topInset = 0
            var bottomInset = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                elementsLayout.rootWindowInsets?.displayCutout?.let { cutout ->
                    topInset = cutout.safeInsetTop
                    bottomInset = cutout.safeInsetBottom
                }
            }
            val groupedIds = elementList.filterIsInstance<GroupButton>()
                .flatMap { it.followers() }
                .mapNotNull { it.elementId }
                .toSet()
            elementList.forEach { it.updateCanvasBounds(canvasW, canvasH) }
            CrownLayoutSlot.computeDefaultPortraitPlacements(
                elements = elementList.map { it.layoutSnapshotForPortrait(it.elementId in groupedIds) },
                canvasW = canvasW,
                canvasH = canvasH,
                topInsetPx = topInset,
                bottomInsetPx = bottomInset,
                density = context.resources.displayMetrics.density,
                realDensity = com.limelight.ui.UiScale.realDensity(context),
            )
        } else {
            emptyMap()
        }
        for (element in elementList) {
            if (isPortrait) {
                element.applyStoredCrownAnchor(canvasW, canvasH, defaultPortraitPlacements[element.elementId])
            } else if (element.crownExtraInt(Element.CROWN_EXTRA_REF_WIDTH) <= 0) {
                element.updateCanvasBounds(canvasW, canvasH)
                element.noteCanvas(canvasW, canvasH)
            } else {
                element.applyStoredCrownAnchor(canvasW, canvasH)
            }
        }
    }

    private fun elementAddIndex(listIndex: Int): Int {
        val gridOffset = if (editGridView.parent === elementsLayout) 1 else 0
        return listIndex + bottomViewAmount + gridOffset
    }

    private fun nextUniqueElementId(): Long {
        val now = System.currentTimeMillis()
        lastGeneratedElementId = if (now > lastGeneratedElementId) now else lastGeneratedElementId + 1
        while (findElementById(lastGeneratedElementId) != null) {
            lastGeneratedElementId++
        }
        return lastGeneratedElementId
    }

    fun addElement(contentValues: ContentValues): Element {
        val configId = controllerManager.pageConfigController!!.currentConfigId
        val elementId = nextUniqueElementId()
        contentValues.put(Element.COLUMN_LONG_CONFIG_ID, configId)
        contentValues.put(Element.COLUMN_LONG_ELEMENT_ID, elementId)
        controllerManager.superConfigDatabaseHelper!!.insertElement(contentValues)

        val element = loadElement(elementId)
        element.persistCrownLayoutExtras()
        return element
    }

    /** Saves a button as it is; its place only if it was meant for this shape of screen ([Element.withoutBorrowedPlace]). */
    fun updateElement(elementId: Long, contentValues: ContentValues) {
        val element = findElementById(elementId) ?: return storeElement(elementId, contentValues)
        val values = ContentValues(element.withoutBorrowedPlace(contentValues))
        // Its glass is in there, which each kind of button would else have to save by itself
        if (!values.containsKey(Element.COLUMN_STRING_EXTRA_ATTRIBUTES)) {
            values.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, element.crownExtrasJson())
        }
        storeElement(elementId, values)
    }

    internal fun storeElement(elementId: Long, contentValues: ContentValues) {
        controllerManager.superConfigDatabaseHelper!!.updateElement(currentConfigId, elementId, contentValues)
    }

    fun deleteElement(element: Element) {
        if (element !in elementList) return
        controllerManager.superConfigDatabaseHelper!!.deleteElement(currentConfigId, element.elementId!!)
        detachElement(element)
        elementList.remove(element)
    }

    private fun removeAllElementsOnScreen() {
        clearTransientOverlays()
        for (element in elementList) detachElement(element)
        elementList.clear()
    }

    private fun detachElement(element: Element) {
        element.releaseLatchedInput()
        elementsLayout.removeView(element)
    }

    private fun loadElement(elementId: Long): Element {
        val attributesMap = controllerManager.superConfigDatabaseHelper!!.queryAllElementAttributes(currentConfigId, elementId)
        val type = (attributesMap.get(Element.COLUMN_INT_ELEMENT_TYPE) as Long).toInt()
        val element: Element = when (type) {
            Element.ELEMENT_TYPE_DIGITAL_COMMON_BUTTON -> DigitalCommonButton(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_DIGITAL_SWITCH_BUTTON -> DigitalSwitchButton(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_DIGITAL_MOVABLE_BUTTON -> DigitalMovableButton(attributesMap,
                this,
                controllerManager.touchController!!,
                context)
            Element.ELEMENT_TYPE_GROUP_BUTTON -> GroupButton(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_DIGITAL_PAD -> DigitalPad(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_ANALOG_STICK,
            Element.ELEMENT_TYPE_DIGITAL_STICK -> AnalogStick(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_INVISIBLE_ANALOG_STICK,
            Element.ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK -> InvisibleAnalogStick(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_SIMPLIFY_PERFORMANCE -> SimplifyPerformance(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_DIGITAL_COMBINE_BUTTON -> DigitalCombineButton(attributesMap,
                this,
                context)
            Element.ELEMENT_TYPE_WHEEL_PAD -> WheelPad(attributesMap,
                this,
                context)
            else -> DigitalCommonButton(attributesMap,
                this,
                context)
        }
        val elementWidth = (attributesMap.get(Element.COLUMN_INT_ELEMENT_WIDTH) as Long).toInt()
        val elementHeight = (attributesMap.get(Element.COLUMN_INT_ELEMENT_HEIGHT) as Long).toInt()
        val elementCentralX = (attributesMap.get(Element.COLUMN_INT_ELEMENT_CENTRAL_X) as Long).toInt()
        val elementCentralY = (attributesMap.get(Element.COLUMN_INT_ELEMENT_CENTRAL_Y) as Long).toInt()
        val layoutParams = FrameLayout.LayoutParams(elementWidth, elementHeight)
        layoutParams.leftMargin = elementCentralX - elementWidth / 2
        layoutParams.topMargin = elementCentralY - elementHeight / 2

        //对element的层级进行排序
        for (i in 0..elementList.size) {
            if (i == elementList.size) {
                elementList.add(i, element)
                elementsLayout.addView(element, elementAddIndex(i), layoutParams)
                break
            }
            val elementExist = elementList[i]
            if (elementExist.elementId!! + (elementExist.layer.toLong() shl 48) > element.elementId!! + (element.layer.toLong() shl 48)) {
                elementList.add(i, element)
                elementsLayout.addView(element, elementAddIndex(i), layoutParams)
                break
            }
        }

        //限制element的位置范围
        if (elementsLayout.width > 0 && elementsLayout.height > 0) {
            element.updateCanvasBounds(elementsLayout.width, elementsLayout.height)
        }
        element.setElementHeight(element.getElementHeight())
        element.setElementWidth(element.getElementWidth())

        return element
    }

    fun adjustLayer(element: Element) {
        val elementWidth = element.getElementWidth()
        val elementHeight = element.getElementHeight()
        val elementCentralX = element.getElementCentralX()
        val elementCentralY = element.getElementCentralY()

        elementsLayout.removeView(element)
        elementList.remove(element)

        val layoutParams = FrameLayout.LayoutParams(elementWidth, elementHeight)
        layoutParams.leftMargin = elementCentralX - elementWidth / 2
        layoutParams.topMargin = elementCentralY - elementHeight / 2
        //对element的层级进行排序
        for (i in 0..elementList.size) {
            if (i == elementList.size) {
                elementList.add(i, element)
                elementsLayout.addView(element, elementAddIndex(i), layoutParams)
                break
            }
            val elementExist = elementList[i]
            if (elementExist.elementId!! + (elementExist.layer.toLong() shl 48) > element.elementId!! + (element.layer.toLong() shl 48)) {
                elementList.add(i, element)
                elementsLayout.addView(element, elementAddIndex(i), layoutParams)
                break
            }
        }
    }

    fun editGridHandle(position: Int): Int {
        return if (gridOn) position - position % gridSpacing else position
    }

    fun snapElementPosition(movingElement: Element?, candidateCentralX: Int, candidateCentralY: Int): SnapResult {
        val snappedCentralX = editGridHandle(candidateCentralX)
        val snappedCentralY = editGridHandle(candidateCentralY)
        if (mode !== Mode.Edit || !alignmentSnapEnabled || movingElement == null || elementsLayout == null) {
            clearAlignmentGuides()
            return SnapResult(snappedCentralX, snappedCentralY)
        }

        val threshold = dp(ALIGNMENT_SNAP_THRESHOLD_DP)
        val xSnap = AxisSnap(snappedCentralX)
        val ySnap = AxisSnap(snappedCentralY)

        val halfWidth = movingElement.getElementWidth() / 2
        val halfHeight = movingElement.getElementHeight() / 2
        val movingXOffsets = intArrayOf(-halfWidth, 0, halfWidth)
        val movingYOffsets = intArrayOf(-halfHeight, 0, halfHeight)

        val layoutWidth = elementsLayout.width
        val layoutHeight = elementsLayout.height
        if (layoutWidth > 0) {
            considerAxisGuides(xSnap, snappedCentralX, movingXOffsets, intArrayOf(0, layoutWidth / 2, layoutWidth), threshold)
        }
        if (layoutHeight > 0) {
            considerAxisGuides(ySnap, snappedCentralY, movingYOffsets, intArrayOf(0, layoutHeight / 2, layoutHeight), threshold)
        }

        for (element in elementList) {
            if (element === movingElement || element.visibility != View.VISIBLE) {
                continue
            }

            val elementHalfWidth = element.getElementWidth() / 2
            val elementHalfHeight = element.getElementHeight() / 2
            val elementCentralX = element.getElementCentralX()
            val elementCentralY = element.getElementCentralY()
            considerAxisGuides(
                xSnap,
                snappedCentralX,
                movingXOffsets,
                intArrayOf(elementCentralX - elementHalfWidth, elementCentralX, elementCentralX + elementHalfWidth),
                threshold
            )
            considerAxisGuides(
                ySnap,
                snappedCentralY,
                movingYOffsets,
                intArrayOf(elementCentralY - elementHalfHeight, elementCentralY, elementCentralY + elementHalfHeight),
                threshold
            )
        }

        val finalCentralX = if (xSnap.isMatched()) xSnap.getCenter() else snappedCentralX
        val finalCentralY = if (ySnap.isMatched()) ySnap.getCenter() else snappedCentralY
        updateAlignmentGuides(xSnap.getGuide(finalCentralX), ySnap.getGuide(finalCentralY))
        return SnapResult(finalCentralX, finalCentralY)
    }

    fun clearAlignmentGuides() {
        editGridView.clearAlignmentGuides()
    }

    private fun considerAxisGuides(snap: AxisSnap,
                                   movingCenter: Int,
                                   movingOffsets: IntArray,
                                   targetGuides: IntArray,
                                   threshold: Int) {
        for (movingOffset in movingOffsets) {
            for (targetGuide in targetGuides) {
                snap.consider(movingCenter, movingOffset, targetGuide, threshold)
            }
        }
    }

    private fun updateAlignmentGuides(verticalGuide: Float, horizontalGuide: Float) {
        editGridView.setAlignmentGuides(verticalGuide, horizontalGuide)
    }

    fun isInfoPageVisible(): Boolean {
        val pages = controllerManager.superPagesController ?: return false
        return pages.pageNow !== pages.pageNull && pages.pageNow !== pageEdit
    }

    fun closeInfoPage() {
        val pages = controllerManager.superPagesController ?: return
        if (isInfoPageVisible()) pages.openNewPage(pages.pageNull)
    }

    /** The settings of a button that are open now. */
    private fun openInspector(): Inspector? = (controllerManager.superPagesController?.pageNow as? DeckPage)?.tag as? Inspector

    /** The side of the screen [element] isn't on. With settings open already it is theirs, unless they'd cover it. */
    private fun sideFor(element: Element): SuperPagesController.BoxPosition {
        val pages = controllerManager.superPagesController!!
        val w = elementsLayout.width
        val h = elementsLayout.height
        val x = element.getElementCentralX()
        val y = element.getElementCentralY()
        if (openInspector() != null) {
            val halfW = element.getElementWidth() / 2
            val halfH = element.getElementHeight() / 2
            val area = pages.visiblePanelArea()
            if (area == null || !area.intersects(x - halfW, y - halfH, x + halfW, y + halfH)) return pages.boxPosition
        }
        val far = if (h > w) y > h / 2 else x > w / 2
        return if (far) SuperPagesController.BoxPosition.Left else SuperPagesController.BoxPosition.Right
    }

    /** Opens the settings of [element]; Back goes to those of [from]. */
    fun openSettings(element: Element, from: Element) {
        setSelectedElement(element)
        openInspector(element.settings(), from)
    }

    /** Back in the settings that were opened from those of that button. */
    fun reopenSettings(elementId: Long): Boolean {
        val element = findElementById(elementId) ?: return false
        setSelectedElement(element)
        openInspector(element.settings(), anew = false)
        return true
    }

    private fun openInspector(inspector: Inspector, from: Element? = null, anew: Boolean = true) {
        if (anew) inspector.start(from)
        // Each of them is a hundred views; only what is on show, and what Back leads to, is kept
        for (element in elementList) if (element !== inspector.element && element !== from) element.forgetSettings()
        val pages = controllerManager.superPagesController!!
        val side = sideFor(inspector.element)
        floatingToolbarController.dismissPopovers()
        if (openInspector() != null && side == pages.boxPosition) pages.swap(inspector.page) else pages.openNewPage(inspector.page, side)
        floatingToolbarController.refresh()
    }

    fun keyName(value: String?): String = keys.name(value)

    /** The key's name and what it is on, for an A can be two things. */
    fun keyTitle(value: String?): String {
        val device = when {
            value == null -> 0
            DeckKeys.isNumpad(value) -> R.string.deck_keys_numpad
            DeckKeys.isKeyboard(value) -> R.string.crown_device_keyboard
            DeckKeys.isMouse(value) -> R.string.crown_device_mouse
            DeckKeys.isGamepad(value) -> R.string.crown_device_gamepad
            else -> 0
        }
        return if (device == 0) keyName(value) else "${context.getString(device)} ${keyName(value)}"
    }

    /** Lets the player pick a key in place of [now]. */
    fun pickKey(now: String?, onPick: (value: String, name: String) -> Unit) = keys.pick(now, onPick)

    /** What a button for switching profiles opens; the one picked is used at once. */
    private fun pickProfile() {
        if (game == null) return
        val config = controllerManager.pageConfigController!!
        val choices = config.profiles()
        val window = profileWindow ?: TintWindow(context).also { profileWindow = it }
        if (window.isOpen) return
        window.present(TintPage { ui ->
            ui.page(context.getString(R.string.layout_page_device_text_34842), 460, null, null, KeyPicker.profileCard(ui, choices, { it.isCurrent }) { choice ->
                window.close {
                    if (!choice.isCurrent) {
                        config.switchDirectlyToConfig(choice.configId)
                        showToast(context.getString(R.string.toast_switched_to_config, choice.name))
                    }
                }
            })
        })
    }

    /** Part of a change to [element] that somebody else saves: the key, its name, and an icon that goes with it. */
    fun bindKey(element: Element, value: String, name: String) {
        element.bindPrimaryKey(value, name)
        applySmartBindIcon(element, value, name)
    }

    fun openIconWindow(element: Element) {
        setSelectedElement(element)
        floatingToolbarController.showIconPicker()
    }

    /** Opens the settings of [element], or closes them. */
    fun toggleSettings(element: Element) {
        if (openInspector()?.element === element) closeInfoPage() else openInspector(element.settings())
    }

    private fun dp(value: Int): Int {
        return Math.round(value * context.resources.displayMetrics.density)
    }

    val currentEditingPage: SuperPageLayout
        get() = controllerManager.superPagesController!!.pageNow

    /** Starts a new edit session; reopening a detail page does not change its return destination. */
    fun enterEditMode(onReturnToGameMenu: (() -> Unit)? = null) {
        returnToGameMenuAfterEdit = onReturnToGameMenu
        historyManager.clear()
        multiSelectMode = false
        multiSelection.clear()
        armedStyle = null
        tapToBindMode = false
        changeMode(Mode.Edit)
        open()
        floatingToolbarController.onModeChanged(Mode.Edit)
    }

    fun open() {
        val superPagesController = controllerManager.superPagesController!!
        val pageNull = superPagesController.pageNull
        superPagesController.openNewPage(pageNull)
        pageNull.setPageReturnListener(object : SuperPageLayout.ReturnListener {
            override fun returnCallBack() {
                superPagesController.openNewPage(pageEdit)
            }
        })
        pageEdit.setPageReturnListener(object : SuperPageLayout.ReturnListener {
            override fun returnCallBack() {
                superPagesController.openNewPage(pageNull)
            }
        })
    }

    private var veilTarget = 0
    private var veilNow = 0
    private var veilFade: android.animation.ValueAnimator? = null
    private var panelDimTarget = 1f
    private var panelDimAnim: android.animation.ValueAnimator? = null

    /**
     * Lays a dark veil over the stream, under the buttons, so they and open panels stand out from a busy
     * game picture. Also softly dims Control Deck buttons while the main Control Deck panel is open.
     * Strength comes from the app settings (list_deck_veil); off during normal play.
     */
    fun updateDeckVeil() {
        val editing = mode !== Mode.Normal
        val deckPanelOpen = controllerManager.deckPanel.isOpen
        updatePanelButtonDim(dimButtons = deckPanelOpen && !editing)
        val veil = (elementsLayout.parent as? ViewGroup)
            ?.findViewById<View>(R.id.control_deck_veil) ?: return
        val setting = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getString("list_deck_veil", "weak")
        val strength = when (setting) {
            "strong" -> if (editing) 0.55f else 0.26f
            "weak" -> if (editing) 0.38f else 0.14f
            else -> 0f
        }
        val panelOpen = controllerManager.superPagesController?.visiblePanelSpan() != null || deckPanelOpen
        val show = strength > 0f && (panelOpen || editing)
        val ground = android.graphics.Color.BLACK
        val target = if (show) androidx.core.graphics.ColorUtils.setAlphaComponent(ground, (strength * 255).roundToInt()) else 0
        if (show) fitVeilToStream(veil)
        // Compare with where the veil is heading, not where it is: a fade-out still running
        // when the panel comes back must be turned around
        if (veilTarget == target) return
        veilTarget = target
        veilFade?.cancel()
        // Nothing yet, or nothing soon: only the strength changes, not the colour
        if (veilNow ushr 24 == 0) veilNow = target and 0xFFFFFF
        val to = if (show) target else veilNow and 0xFFFFFF
        veil.alpha = 1f
        if (show) veil.visibility = View.VISIBLE
        veilFade = android.animation.ValueAnimator.ofArgb(veilNow, to).apply {
            duration = 180
            addUpdateListener {
                veilNow = it.animatedValue as Int
                veil.setBackgroundColor(veilNow)
                if (backdrop != null) redrawGlass()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (veilTarget == 0) veil.visibility = View.GONE
                }
            })
            start()
        }
    }

    private fun updatePanelButtonDim(dimButtons: Boolean) {
        val target = if (dimButtons) 0.28f else 1f
        if (panelDimTarget == target) return
        panelDimTarget = target
        panelDimAnim?.cancel()
        val start = elementsLayout.alpha
        if (kotlin.math.abs(target - start) < 0.01f) {
            elementsLayout.alpha = target
            return
        }
        panelDimAnim = android.animation.ValueAnimator.ofFloat(start, target).apply {
            duration = 180L
            addUpdateListener { elementsLayout.alpha = it.animatedValue as Float }
            start()
        }
    }

    /** Covers only the picture, not the black bars around a letterboxed stream. */
    private fun fitVeilToStream(veil: View) {
        val stream = game?.streamView ?: return
        val parent = veil.parent as? View ?: return
        if (stream.width == 0 || stream.height == 0) return
        val streamPos = IntArray(2)
        val parentPos = IntArray(2)
        stream.getLocationInWindow(streamPos)
        parent.getLocationInWindow(parentPos)
        val lp = veil.layoutParams
        if (lp.width != stream.width || lp.height != stream.height) {
            lp.width = stream.width
            lp.height = stream.height
            veil.layoutParams = lp
        }
        veil.translationX = (streamPos[0] - parentPos[0]).toFloat()
        veil.translationY = (streamPos[1] - parentPos[1]).toFloat()
    }

    fun changeMode(mode: Mode) {
        if (this.mode === mode) {
            return
        }

        if (this.mode === Mode.Normal) {
            clearTransientOverlays()
            elementList.forEach { it.releaseLatchedInput() }
        }
        this.mode = mode
        if (mode !== Mode.Normal) {
            clearTransientOverlays()
        }
        updateDeckVeil()
        game?.setLayoutEditing(mode !== Mode.Normal)
        when (mode) {
            Mode.Normal -> {
                pickingFor?.let {
                    pickingFor = null
                    beforePicking = null
                    it.picking = false
                    it.save()
                }
                selectedElement = null
                multiSelectMode = false
                multiSelection.clear()
                armedStyle = null
                tapToBindMode = false
                controllerManager.touchController!!.enableTouch(
                    controllerManager.pageConfigController!!.isTouchEnabled())
                this.mode = Mode.Normal
                clearAlignmentGuides()
                editGridView.setOnClickListener(null)
                editGridView.setMarqueeEnabled(false)
                elementsLayout.removeView(editGridView)
                elementsLayout.removeView(resizeOverlay)
                lastTapElement = null
                hazardHapticElement = null
                for (element in elementList) {
                    element.invalidate()
                }
                applyIdleFadeToElements(false)
                if (idleFadeEnabled) {
                    scheduleIdleFade()
                }
            }
            Mode.Edit -> {
                selectedElement = null
                handler.removeCallbacks(idleFadeRunnable)
                applyIdleFadeToElements(false)
                controllerManager.touchController!!.enableTouch(false)
                this.mode = Mode.Edit
                val layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                layoutParams.leftMargin = 0
                layoutParams.topMargin = 0
                editGridView.setSafeAreaEnabled(safeAreaEnabled)
                editGridView.setMarqueeEnabled(false)
                editGridView.setOnClickListener {
                    handleEmptyCanvasTap()
                }
                elementsLayout.addView(editGridView, bottomViewAmount, layoutParams)
                elementsLayout.removeView(resizeOverlay)
                elementsLayout.addView(
                    resizeOverlay,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                lastTapElement = null
                hazardHapticElement = null
                val host = elementsLayout.parent as? ViewGroup
                if (host != null) {
                    floatingToolbarController.attachTo(host, host.indexOfChild(elementsLayout) + 1)
                    controllerManager.superPagesController?.shadeOver(elementsLayout)
                }
                for (element in elementList) {
                    element.setEditColor(Element.EDIT_COLOR_EDIT)
                    element.invalidate()
                }
            }
            Mode.Select -> {
                handler.removeCallbacks(idleFadeRunnable)
                applyIdleFadeToElements(false)
                multiSelectMode = false
                multiSelection.clear()
                armedStyle = null
                tapToBindMode = false
                clearAlignmentGuides()
                editGridView.setOnClickListener(null)
                editGridView.setMarqueeEnabled(false)
                elementsLayout.removeView(editGridView)
                elementsLayout.removeView(resizeOverlay)
                lastTapElement = null
                hazardHapticElement = null
                this.mode = Mode.Select
                for (element in elementList) {
                    element.setEditColor(Element.EDIT_COLOR_SELECT)
                    element.invalidate()
                }
            }
        }
        // 无论切换到什么模式，都通知所有元素，并让它们重绘
        for (element in elementList) {
            element.onModeChanged(mode) // <-- 调用新方法

            // 我们仍然需要根据模式设置颜色
            if (mode === Mode.Edit) {
                element.setEditColor(Element.EDIT_COLOR_EDIT)
            } else if (mode === Mode.Select) {
                element.setEditColor(Element.EDIT_COLOR_SELECT)
            }

            element.invalidate()
        }
        floatingToolbarController.onModeChanged(mode)
    }

    private fun handleEmptyCanvasTap() {
        if (floatingToolbarController.hasOpenPopovers()) {
            floatingToolbarController.dismissPopovers()
            floatingToolbarController.refresh()
            return
        }
        if (armedStyle != null) {
            disarmStyleBrush()
            return
        }
        val pages = controllerManager.superPagesController
        if (pages != null && pages.pageNow !== pages.pageNull) {
            pages.openNewPage(pages.pageNull)
        }
        if (!multiSelectMode && selectedElement != null) {
            setSelectedElement(null)
        }
        floatingToolbarController.refresh()
    }

    private fun disarmStyleBrush() {
        armedStyle = null
        editGridView.setMarqueeEnabled(multiSelectMode)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_brush_cancelled))
    }

    /** Back while the layout is edited: what was opened last closes; with nothing open, editing ends. */
    fun editBack() {
        val pages = controllerManager.superPagesController
        when {
            pickingFor != null -> endPicking()
            floatingToolbarController.hasOpenPopovers() -> {
                floatingToolbarController.dismissPopovers()
                floatingToolbarController.refresh()
            }
            pages != null && isInfoPageVisible() -> pages.returnOperation()
            armedStyle != null -> disarmStyleBrush()
            tapToBindMode -> toggleTapToBindMode()
            multiSelectMode -> toggleMultiSelectMode()
            else -> closeEditModeAndPanel()
        }
    }

    private var backKeyDown = false

    /**
     * A key or gamepad button while the layout is edited, once the view it was for has left it. The rest
     * goes on to Android, which moves the focus and presses what has it.
     */
    fun handleEditKey(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    backKeyDown = true
                } else if (event.action == KeyEvent.ACTION_UP && backKeyDown) {
                    backKeyDown = false
                    if (!event.isCanceled) editBack()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_TAB -> {
                val pages = controllerManager.superPagesController!!
                if (event.action != KeyEvent.ACTION_DOWN || floatingToolbarController.hasFocus() || pages.hasFocus()) return false
                return pages.takeFocus() || floatingToolbarController.takeFocus()
            }
        }
        return false
    }

    // --- Plan B Edit UX, History, Multi-select & Theme Integration ---

    fun captureSnapshot(element: Element): ContentValues? {
        if (element !in elementList) return null
        val db = controllerManager.superConfigDatabaseHelper ?: return null
        return historyManager.captureElementSnapshot(db, currentConfigId, element.elementId)
    }

    fun commitElementChange(element: Element, before: ContentValues?) {
        if (element !in elementList) return
        val after = captureSnapshot(element)
        historyManager.commitSingleElement(element.elementId, before, after)
        element.openedInspector?.sync()
        if (mode === Mode.Edit) {
            floatingToolbarController.refresh()
        }
    }

    /** All buttons as they are saved, for a change to more than one. */
    fun captureAll(): List<ContentValues>? =
        controllerManager.superConfigDatabaseHelper?.let { historyManager.captureConfigSnapshot(it, currentConfigId) }

    /** One step to undo for [element] and all that changed with it. */
    fun commitAll(element: Element, before: List<ContentValues>) {
        historyManager.commitFullConfig(before, captureAll() ?: return, element.elementId)
        element.openedInspector?.sync()
        if (mode === Mode.Edit) floatingToolbarController.refresh()
    }

    fun canUndo(): Boolean = historyManager.canUndo()

    fun canRedo(): Boolean = historyManager.canRedo()

    fun undo() {
        openInspector()?.flush()
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val result = historyManager.undo(db, currentConfigId) ?: return
        replayHistoryResult(result)
    }

    fun redo() {
        openInspector()?.flush()
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val result = historyManager.redo(db, currentConfigId) ?: return
        replayHistoryResult(result)
    }

    private fun replayHistoryResult(result: CrownEditHistoryManager.ReplayResult) {
        val selectedIds = multiSelection.mapNotNull { it.elementId }.toSet()
        val inspected = openInspector()
        loadAllElement(currentConfigId)
        for (el in elementList) {
            el.onModeChanged(mode)
            if (mode === Mode.Edit) {
                el.setEditColor(Element.EDIT_COLOR_EDIT)
            } else if (mode === Mode.Select) {
                el.setEditColor(Element.EDIT_COLOR_SELECT)
            }
            el.invalidate()
        }
        multiSelection.clear()
        if (multiSelectMode) {
            for (el in elementList) {
                val id = el.elementId
                if (id != null && selectedIds.contains(id)) {
                    multiSelection.add(el)
                }
            }
        }
        val focus = result.focusElementId?.let { findElementById(it) } ?: inspected?.element?.elementId?.let { findElementById(it) }
        controllerManager.superPagesController?.let { pages ->
            // The buttons are new ones now; the settings stay open with what became of theirs
            if (inspected != null && focus != null) {
                val place = inspected.scrollY
                val same = focus.elementId == inspected.element.elementId
                val inspector = focus.settings()
                if (same && inspector !== inspected) inspector.replace(inspected)
                pages.swap(inspector.page)
                inspector.scrollY = if (same) place else 0
            } else if (pages.pageNow !== pages.pageNull && pages.pageNow !== pageEdit) {
                pages.openNewPage(pages.pageNull)
            }
        }
        selectedElement = focus
        focus?.invalidate()
        floatingToolbarController.refresh()
    }

    fun isEditPanelOpen(): Boolean = controllerManager.superPagesController?.pageNow === pageEdit

    fun toggleAddDrawer() {
        val pages = controllerManager.superPagesController ?: return
        if (pages.pageNow === pageEdit) {
            pages.openNewPage(pages.pageNull)
        } else {
            pages.openAtHome(pageEdit)
        }
    }

    fun finishEditModeFromToolbar() {
        exitCrownEditMode()
    }

    fun isEditing(): Boolean = mode !== Mode.Normal

    // --- Choosing the buttons of a group ---

    /** Groups whose buttons don't move, and those whose buttons take on their looks, while the layout is edited. */
    internal val groupsMovedAlone = HashSet<Long>()
    internal val groupsStyledAlike = HashSet<Long>()

    /** The group whose buttons are being chosen by tapping them. */
    internal var pickingFor: GroupButton? = null
        private set

    internal fun isPicked(element: Element) = pickingFor?.holds(element) == true
    private var beforePicking: List<ContentValues>? = null

    internal fun pickChildren(group: GroupButton) {
        closeInfoPage()
        beforePicking = captureAll()
        pickingFor = group
        changeMode(Mode.Select)
        group.picking = true
        for (element in elementList) element.setElementSelectedCallBack { tapped ->
            group.pick(tapped)
            floatingToolbarController.refresh()
        }
    }

    /** The buttons are chosen: back to the group's settings. */
    internal fun endPicking() {
        val group = pickingFor ?: return
        pickingFor = null
        group.picking = false
        changeMode(Mode.Edit)
        group.save()
        beforePicking?.let { commitAll(group, it) }
        beforePicking = null
        setSelectedElement(group)
        toggleSettings(group)
    }

    /** Back during layout editing: leave edit mode and close the toolbars and the panel at once. */
    fun closeEditModeAndPanel() {
        floatingToolbarController.dismissPopovers()
        exitCrownEditMode(closePanel = true)
        val pages = controllerManager.superPagesController ?: return
        if (pages.pageNow !== pages.pageNull) pages.openNewPage(pages.pageNull)
    }

    fun isMultiSelectMode(): Boolean = multiSelectMode

    fun isInMultiSelection(element: Element): Boolean = multiSelection.contains(element)

    fun getMultiSelectionCount(): Int = multiSelection.size

    fun toggleMultiSelectMode() {
        multiSelectMode = !multiSelectMode
        if (multiSelectMode) {
            tapToBindMode = false
            armedStyle = null
            multiSelection.clear()
            selectedElement?.let { multiSelection.add(it) }
        } else {
            multiSelection.clear()
        }
        editGridView.setMarqueeEnabled(multiSelectMode)
        for (el in elementList) {
            el.invalidate()
        }
        floatingToolbarController.refresh()
    }

    fun isTapToBindMode(): Boolean = tapToBindMode

    fun toggleTapToBindMode() {
        tapToBindMode = !tapToBindMode
        if (tapToBindMode) {
            multiSelectMode = false
            multiSelection.clear()
            armedStyle = null
            editGridView.setMarqueeEnabled(false)
        }
        floatingToolbarController.refresh()
    }

    private fun handleMarqueeFinished(left: Float, top: Float, right: Float, bottom: Float) {
        if (armedStyle != null) {
            applyArmedStyleInRect(left, top, right, bottom)
        } else {
            selectElementsInRect(left, top, right, bottom)
        }
    }

    private fun applyArmedStyleInRect(left: Float, top: Float, right: Float, bottom: Float) {
        val brush = armedStyle ?: return
        if (right - left < 8f || bottom - top < 8f) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        var count = 0
        for (el in elementList) {
            val elLeft = el.getElementCentralX() - el.getElementWidth() / 2f
            val elTop = el.getElementCentralY() - el.getElementHeight() / 2f
            val elRight = elLeft + el.getElementWidth()
            val elBottom = elTop + el.getElementHeight()
            if (elLeft < right && elRight > left && elTop < bottom && elBottom > top) {
                el.applyCrownStyle(brush)
                el.updatePage()
                el.save()
                count++
            }
        }
        if (count == 0) return
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_brush_applied))
    }

    private fun selectElementsInRect(left: Float, top: Float, right: Float, bottom: Float) {
        if (right - left < 8f || bottom - top < 8f) return
        for (el in elementList) {
            val elLeft = el.getElementCentralX() - el.getElementWidth() / 2f
            val elTop = el.getElementCentralY() - el.getElementHeight() / 2f
            val elRight = elLeft + el.getElementWidth()
            val elBottom = elTop + el.getElementHeight()
            if (elLeft < right && elRight > left && elTop < bottom && elBottom > top) {
                multiSelection.add(el)
            }
        }
        multiSelection.lastOrNull()?.let { setSelectedElement(it) }
        for (el in elementList) {
            el.invalidate()
        }
        floatingToolbarController.refresh()
    }

    fun notifySafeHazard(element: Element) {
        val inHazard = isElementInSafeHazard(element)
        if (inHazard && hazardHapticElement !== element) {
            element.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        hazardHapticElement = if (inHazard) element else null
    }

    fun isStyleBrushArmed(): Boolean = armedStyle != null

    fun isElementInSafeHazard(element: Element): Boolean {
        if (mode !== Mode.Edit || !safeAreaEnabled) return false
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: return false
        val canvasH = elementsLayout.height.takeIf { it > 0 } ?: return false
        val insets = editGridView.computeSafeInsets()
        val left = element.getElementCentralX() - element.getElementWidth() / 2f
        val top = element.getElementCentralY() - element.getElementHeight() / 2f
        val right = left + element.getElementWidth()
        val bottom = top + element.getElementHeight()
        return left < insets.left || top < insets.top ||
            right > canvasW - insets.right || bottom > canvasH - insets.bottom
    }

    fun toggleStyleBrushFrom(element: Element) {
        if (armedStyle != null) {
            armedStyle = null
            editGridView.setMarqueeEnabled(multiSelectMode)
            floatingToolbarController.refresh()
            showToast(context.getString(R.string.crown_brush_cancelled))
            return
        }
        val style = element.getCrownStyle()
        armedStyle = style
        editGridView.setMarqueeEnabled(true)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_brush_armed))
    }

    fun handleElementTapInEditMode(element: Element) {
        if (floatingToolbarController.hasOpenPopovers()) {
            floatingToolbarController.dismissPopovers()
        }
        val now = SystemClock.uptimeMillis()
        val isDoubleTap = element === lastTapElement && now - lastTapTimeMs <= 320L
        lastTapElement = element
        lastTapTimeMs = now
        if (multiSelectMode) {
            if (!multiSelection.remove(element)) {
                multiSelection.add(element)
                setSelectedElement(element)
            } else {
                setSelectedElement(multiSelection.lastOrNull())
            }
            element.invalidate()
            floatingToolbarController.refresh()
            return
        }

        val brush = armedStyle
        if (brush != null) {
            if (element === selectedElement) {
                floatingToolbarController.refresh()
                showToast(context.getString(R.string.crown_brush_armed))
                return
            }
            val before = captureSnapshot(element)
            element.applyCrownStyle(brush)
            element.updatePage()
            element.save()
            commitElementChange(element, before)
            floatingToolbarController.refresh()
            showToast(context.getString(R.string.crown_brush_applied))
            return
        }

        setSelectedElement(element)
        if (isDoubleTap) {
            if (openInspector()?.element !== element) toggleSettings(element)
            element.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            floatingToolbarController.refresh()
            return
        }
        if (!tapToBindMode) {
            val pages = controllerManager.superPagesController
            if (pages != null && pages.pageNow !== pages.pageNull && pages.pageNow !== pageEdit && openInspector()?.element !== element)
                toggleSettings(element)
        }
        floatingToolbarController.refresh()
    }

    fun onBeginElementDrag(element: Element) {
        openInspector()?.flush()
        val isBatch = multiSelectMode && element in multiSelection
        val moving = linkedSetOf<Element>()
        fun collect(el: Element) {
            if (el !in elementList || !moving.add(el)) return
            (el as? GroupButton)?.positionFollowers()?.forEach(::collect)
        }
        if (isBatch) multiSelection.forEach(::collect) else collect(element)
        if (isBatch || moving.size > 1) {
            val db = controllerManager.superConfigDatabaseHelper
            multiDragBeforeSnapshot = db?.let { historyManager.captureConfigSnapshot(it, currentConfigId) }
            multiDragStartCenters = moving.associateWith { Pair(it.getElementCentralX(), it.getElementCentralY()) }
        } else {
            multiDragBeforeSnapshot = null
            multiDragStartCenters = emptyMap()
        }
        floatingToolbarController.onElementDragStarted()
    }

    fun isSharedElementDrag(): Boolean = multiDragStartCenters.isNotEmpty()

    fun moveMultiSelectionBy(dx: Int, dy: Int) {
        if (multiDragStartCenters.isEmpty()) return
        var adjustedDx = editGridHandle(dx)
        var adjustedDy = editGridHandle(dy)
        var xGuide = EditGridView.NO_GUIDE
        var yGuide = EditGridView.NO_GUIDE

        if (alignmentSnapEnabled && multiDragStartCenters.isNotEmpty()) {
            var minLeft = Int.MAX_VALUE
            var maxRight = Int.MIN_VALUE
            var minTop = Int.MAX_VALUE
            var maxBottom = Int.MIN_VALUE
            for ((el, start) in multiDragStartCenters) {
                minLeft = minOf(minLeft, start.first - el.getElementWidth() / 2)
                maxRight = maxOf(maxRight, start.first + el.getElementWidth() / 2)
                minTop = minOf(minTop, start.second - el.getElementHeight() / 2)
                maxBottom = maxOf(maxBottom, start.second + el.getElementHeight() / 2)
            }
            val threshold = dp(ALIGNMENT_SNAP_THRESHOLD_DP)
            val halfW = (maxRight - minLeft) / 2
            val halfH = (maxBottom - minTop) / 2
            val centerX = minLeft + halfW + dx
            val centerY = minTop + halfH + dy
            val xSnap = AxisSnap(centerX)
            val ySnap = AxisSnap(centerY)
            val xOffsets = intArrayOf(-halfW, 0, halfW)
            val yOffsets = intArrayOf(-halfH, 0, halfH)

            val layoutWidth = elementsLayout?.width ?: 0
            val layoutHeight = elementsLayout?.height ?: 0
            if (layoutWidth > 0) {
                considerAxisGuides(xSnap, centerX, xOffsets, intArrayOf(0, layoutWidth / 2, layoutWidth), threshold)
            }
            if (layoutHeight > 0) {
                considerAxisGuides(ySnap, centerY, yOffsets, intArrayOf(0, layoutHeight / 2, layoutHeight), threshold)
            }
            for (el in elementList) {
                if (el in multiDragStartCenters || el.visibility != View.VISIBLE) {
                    continue
                }
                val elementHalfWidth = el.getElementWidth() / 2
                val elementHalfHeight = el.getElementHeight() / 2
                val elementCentralX = el.getElementCentralX()
                val elementCentralY = el.getElementCentralY()
                considerAxisGuides(
                    xSnap, centerX, xOffsets,
                    intArrayOf(elementCentralX - elementHalfWidth, elementCentralX, elementCentralX + elementHalfWidth),
                    threshold
                )
                considerAxisGuides(
                    ySnap, centerY, yOffsets,
                    intArrayOf(elementCentralY - elementHalfHeight, elementCentralY, elementCentralY + elementHalfHeight),
                    threshold
                )
            }

            if (xSnap.isMatched()) {
                adjustedDx = dx + (xSnap.getCenter() - centerX)
                xGuide = xSnap.getGuide(xSnap.getCenter())
            }
            if (ySnap.isMatched()) {
                adjustedDy = dy + (ySnap.getCenter() - centerY)
                yGuide = ySnap.getGuide(ySnap.getCenter())
            }
        }

        // Keep each member's offset from the others, including linked group children.
        val minDx = multiDragStartCenters.maxOf { (el, start) -> minOf(0, el.centralXMin - start.first) }
        val maxDx = multiDragStartCenters.minOf { (el, start) -> maxOf(0, el.centralXMax - start.first) }
        val minDy = multiDragStartCenters.maxOf { (el, start) -> minOf(0, el.centralYMin - start.second) }
        val maxDy = multiDragStartCenters.minOf { (el, start) -> maxOf(0, el.centralYMax - start.second) }
        val clampedDx = adjustedDx.coerceIn(minDx, maxDx)
        val clampedDy = adjustedDy.coerceIn(minDy, maxDy)
        updateAlignmentGuides(
            if (clampedDx == adjustedDx) xGuide else EditGridView.NO_GUIDE,
            if (clampedDy == adjustedDy) yGuide else EditGridView.NO_GUIDE
        )
        for ((el, start) in multiDragStartCenters) {
            el.applySnappedCentralPosition(start.first + clampedDx, start.second + clampedDy)
            el.updatePage()
        }
    }

    fun saveMultiSelection() {
        for (el in multiDragStartCenters.keys) {
            el.save()
            el.persistCrownLayoutExtras()
        }
        val db = controllerManager.superConfigDatabaseHelper
        val before = multiDragBeforeSnapshot
        if (db != null && before != null) {
            val after = historyManager.captureConfigSnapshot(db, currentConfigId)
            historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        }
        multiDragBeforeSnapshot = null
        multiDragStartCenters = emptyMap()
        floatingToolbarController.refresh()
    }

    fun notifyElementTransformed(element: Element) {
        floatingToolbarController.onElementDragStarted()
    }

    fun notifyElementTransformFinished(element: Element) {
        floatingToolbarController.onElementDragFinished()
    }

    fun openQuickKeyPicker(element: Element) {
        if (!element.supportsPrimaryKeyBinding()) return
        pickKey(element.getPrimaryKeyValue()) { value, name -> applyQuickKey(element, value, name) }
    }

    fun applyQuickKeyToSelected(valueTag: String, label: String) {
        val target = selectedElement
        if (target == null) {
            showToast(context.getString(R.string.crown_bind_hint))
            return
        }
        applyQuickKey(target, valueTag, label)
    }

    private fun applyQuickKey(target: Element, valueTag: String, label: String) {
        if (target !in elementList) return
        if (!target.supportsPrimaryKeyBinding()) {
            showToast(context.getString(R.string.crown_bind_unsupported))
            return
        }
        val before = captureSnapshot(target)
        bindKey(target, valueTag, label)
        target.updatePage()
        target.save()
        commitElementChange(target, before)
        advanceTapBindSelection(target)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_bind_applied, label))
    }

    private fun applySmartBindIcon(element: Element, valueTag: String, label: String) {
        if (element.crownIconId() != null) return
        val icon = when (valueTag) {
            "m1" -> CrownSurfaceRenderer.ICON_MOUSE_LEFT
            "m2" -> CrownSurfaceRenderer.ICON_MOUSE_MIDDLE
            "m3" -> CrownSurfaceRenderer.ICON_MOUSE_RIGHT
            "SU" -> CrownSurfaceRenderer.ICON_SCROLL_UP
            "SD" -> CrownSurfaceRenderer.ICON_SCROLL_DOWN
            "g4096" -> CrownSurfaceRenderer.ICON_BUTTON_A
            "g8192" -> CrownSurfaceRenderer.ICON_BUTTON_B
            "g16384" -> CrownSurfaceRenderer.ICON_BUTTON_X
            "g32768" -> CrownSurfaceRenderer.ICON_BUTTON_Y
            "g256" -> CrownSurfaceRenderer.ICON_BUMPER_L
            "g512" -> CrownSurfaceRenderer.ICON_BUMPER_R
            "lt" -> CrownSurfaceRenderer.ICON_TRIGGER_L
            "rt" -> CrownSurfaceRenderer.ICON_TRIGGER_R
            "PKS", "AKS" -> CrownSurfaceRenderer.ICON_KEYBOARD
            "OGM" -> CrownSurfaceRenderer.ICON_MENU
            "PZM" -> CrownSurfaceRenderer.ICON_ZOOM
            "EMS" -> CrownSurfaceRenderer.ICON_EDIT
            else -> when (label.lowercase()) {
                "space" -> CrownSurfaceRenderer.ICON_JUMP
                "shift", "shift_l", "shift_r" -> CrownSurfaceRenderer.ICON_SPRINT
                "tab" -> CrownSurfaceRenderer.ICON_BACKPACK
                "esc" -> CrownSurfaceRenderer.ICON_MENU
                "r" -> CrownSurfaceRenderer.ICON_RELOAD
                "c" -> CrownSurfaceRenderer.ICON_CROUCH
                "f" -> CrownSurfaceRenderer.ICON_INTERACT
                else -> null
            }
        } ?: return
        element.setCrownIcon(icon)
        if (element.crownContentMode() == Element.CROWN_CONTENT_MODE_AUTO) {
            element.setCrownContentMode(Element.CROWN_CONTENT_MODE_ICON_TEXT)
        }
    }

    private fun advanceTapBindSelection(current: Element) {
        if (!tapToBindMode) return
        val ordered = elementList.filter { it.visibility == View.VISIBLE && it.supportsPrimaryKeyBinding() }
            .sortedWith(compareBy({ it.getElementCentralY() }, { it.getElementCentralX() }))
        val index = ordered.indexOf(current)
        val next = ordered.getOrNull(index + 1) ?: ordered.firstOrNull()
        if (next != null && next !== current) {
            setSelectedElement(next)
            next.invalidate()
        }
    }

    fun duplicateElement(element: Element) {
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val snapshot = captureSnapshot(element) ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val elW = element.getElementWidth()
        val shift = maxOf(elW + dp(12), dp(36))
        val candidateX = if (element.getElementCentralX() + shift + elW / 2 <= canvasW) {
            element.getElementCentralX() + shift
        } else {
            element.getElementCentralX() - shift
        }
        snapshot.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, candidateX.coerceIn(elW / 2, (canvasW - elW / 2).coerceAtLeast(elW / 2)))
        val open = openInspector() != null
        val created = addElement(snapshot)
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, created.elementId)
        setSelectedElement(created)
        if (open) toggleSettings(created)
        floatingToolbarController.refresh()
    }

    fun deleteElementWithHistory(element: Element) {
        if (element !in elementList) return
        (element as? GroupButton)?.release()
        deleteTogether(listOf(element))
    }

    /** Deletes all of [elements] in one step. */
    fun deleteTogether(elements: Collection<Element>) {
        val before = captureAll() ?: return
        if (openInspector()?.element in elements) closeInfoPage()
        for (element in elements) {
            multiSelection.remove(element)
            if (selectedElement === element) selectedElement = null
            deleteElement(element)
        }
        historyManager.commitFullConfig(before, captureAll() ?: return, null)
        floatingToolbarController.refresh()
    }

    /** The colour of the glass of all buttons, or of those picked out. One step to undo. */
    fun setGlassTint(tint: Int, onlySelection: Boolean) {
        val elements = if (onlySelection) multiSelection.toList() else elementList.toList()
        val before = captureAll() ?: return
        for (el in elements) {
            el.setGlassTint(tint)
            el.save()
        }
        historyManager.commitFullConfig(before, captureAll() ?: return, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    /** Clear glass begins with a blue that lets half of the picture through. */
    fun pickGlassTint(now: Int?, onPick: (Int) -> Unit) =
        colors.pick(context.getString(R.string.deck_glass_tint), now ?: 0, now?.takeIf { it != 0 } ?: 0x800A84FF.toInt(), onPick)

    /** The colour that all buttons have, or null if they differ. */
    fun glassTintOfAll(): Int? = elementList.map { it.glassTint }.distinct().let { if (it.size == 1) it[0] else null }

    fun applyStyleToAll(source: Element, sameTypeOnly: Boolean) {
        val style = source.getCrownStyle()
        val db = controllerManager.superConfigDatabaseHelper
        val before = db?.let { historyManager.captureConfigSnapshot(it, currentConfigId) }
        var count = 0
        for (el in elementList) {
            if (sameTypeOnly && el::class.java != source::class.java) continue
            el.applyCrownStyle(style)
            el.updatePage()
            el.save()
            count++
        }
        if (db != null && before != null) {
            val after = historyManager.captureConfigSnapshot(db, currentConfigId)
            historyManager.commitFullConfig(before, after, source.elementId)
        }
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_style_applied_count, count))
    }

    fun alignMultiSelectionLeft() {
        if (multiSelection.size < 2) return
        val left = multiSelection.minOf { it.getElementCentralX() - it.getElementWidth() / 2 }
        moveSelectedElements { el -> Pair(left + el.getElementWidth() / 2, el.getElementCentralY()) }
    }

    fun alignMultiSelectionBottom() {
        if (multiSelection.size < 2) return
        val bottom = multiSelection.maxOf { it.getElementCentralY() + (it.getElementHeight() + 1) / 2 }
        moveSelectedElements { el -> Pair(el.getElementCentralX(), bottom - (el.getElementHeight() + 1) / 2) }
    }

    fun alignMultiSelectionTop() {
        if (multiSelection.size < 2) return
        val top = multiSelection.minOf { it.getElementCentralY() - it.getElementHeight() / 2 }
        moveSelectedElements { el -> Pair(el.getElementCentralX(), top + el.getElementHeight() / 2) }
    }

    fun alignMultiSelectionRight() {
        if (multiSelection.size < 2) return
        val right = multiSelection.maxOf { it.getElementCentralX() + (it.getElementWidth() + 1) / 2 }
        moveSelectedElements { el -> Pair(right - (el.getElementWidth() + 1) / 2, el.getElementCentralY()) }
    }

    fun distributeMultiSelectionHorizontally() = distributeMultiSelection(horizontal = true)

    fun distributeMultiSelectionVertically() = distributeMultiSelection(horizontal = false)

    private fun distributeMultiSelection(horizontal: Boolean) {
        if (multiSelection.size < 3) return
        fun center(el: Element) = if (horizontal) el.getElementCentralX() else el.getElementCentralY()
        val sorted = multiSelection.sortedBy(::center)
        val start = center(sorted.first())
        val step = (center(sorted.last()) - start).toFloat() / sorted.lastIndex
        val targets = sorted.mapIndexed { index, el ->
            val target = (start + step * index).roundToInt()
            el to if (horizontal) Pair(target, el.getElementCentralY()) else Pair(el.getElementCentralX(), target)
        }.toMap()
        applyLayoutPositions(targets)
    }

    fun mirrorMultiSelectionHorizontally() {
        if (multiSelection.isEmpty()) return
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val byId = multiSelection.associateBy { it.elementId }
        val targets = CrownBatchOps.mirrorX(multiSelection.mapNotNull(::batchItem), canvasW)
        if (applyLayoutPositions(targets.mapNotNull { placement ->
                byId[placement.id]?.let { it to Pair(placement.centralX, placement.centralY) }
            }.toMap())) {
            showToast(context.getString(R.string.crown_multi_mirrored, multiSelection.size))
        }
    }

    private fun moveSelectedElements(position: (Element) -> Pair<Int, Int>) =
        applyLayoutPositions(multiSelection.associateWith(position))

    private fun batchItem(el: Element): CrownBatchOps.Item? {
        val id = el.elementId ?: return null
        return CrownBatchOps.Item(id, el.elementType, el.getElementCentralX(), el.getElementCentralY(),
            el.getElementWidth(), el.getElementHeight())
    }

    private fun applyLayoutPositions(targets: Map<Element, Pair<Int, Int>>): Boolean {
        if (targets.isEmpty()) return false
        val db = controllerManager.superConfigDatabaseHelper ?: return false
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        val visited = HashSet<Element>()
        fun move(el: Element, x: Int, y: Int) {
            if (!visited.add(el)) return
            val oldX = el.getElementCentralX()
            val oldY = el.getElementCentralY()
            el.applySnappedCentralPosition(x, y)
            val dx = el.getElementCentralX() - oldX
            val dy = el.getElementCentralY() - oldY
            if (dx == 0 && dy == 0) return
            el.updatePage()
            el.save()
            el.persistCrownLayoutExtras()
            (el as? GroupButton)?.positionFollowers()?.forEach { child ->
                // A selected child has its own target. Apply that target exactly once.
                if (child !in targets) move(child, child.getElementCentralX() + dx, child.getElementCentralY() + dy)
            }
        }
        for ((el, position) in targets) move(el, position.first, position.second)
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
        return true
    }

    fun unifyMultiSelectionOpacity() {
        if (multiSelection.size < 2) return
        val reference = (selectedElement ?: multiSelection.first()).getOverallOpacityPercent()
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            el.setOverallOpacityPercent(reference)
            el.updatePage()
            el.save()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun scaleMultiSelectionBy(factor: Float) {
        if (multiSelection.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            el.scaleBy(factor)
            el.save()
            el.persistCrownLayoutExtras()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun duplicateMultiSelection() {
        if (multiSelection.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        val sources = multiSelection.toList()
        val created = ArrayList<Element>()
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val canvasH = elementsLayout.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels
        for (source in sources) {
            val snapshot = captureSnapshot(source) ?: continue
            val width = source.getElementWidth()
            val height = source.getElementHeight()
            val cx = (source.getElementCentralX() + dp(20)).coerceIn(width / 2, (canvasW - width / 2).coerceAtLeast(width / 2))
            val cy = (source.getElementCentralY() + dp(20)).coerceIn(height / 2, (canvasH - height / 2).coerceAtLeast(height / 2))
            snapshot.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, cx)
            snapshot.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, cy)
            created.add(addElement(snapshot))
        }
        if (created.isEmpty()) return
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, created.lastOrNull()?.elementId)
        multiSelection.clear()
        multiSelection.addAll(created)
        setSelectedElement(created.lastOrNull())
        for (el in elementList) el.invalidate()
        floatingToolbarController.refresh()
    }

    fun deleteMultiSelection() {
        if (multiSelection.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        val targets = multiSelection.toList()
        multiSelection.clear()
        if (selectedElement != null && targets.contains(selectedElement)) {
            selectedElement = null
        }
        if (openInspector()?.element in targets) closeInfoPage()
        targets.forEach(::deleteElement)
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, null)
        floatingToolbarController.refresh()
    }

    fun centerMultiSelectionHorizontally() {
        if (multiSelection.size < 2) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val minLeft = multiSelection.minOf { it.getElementCentralX() - it.getElementWidth() / 2f }
        val maxRight = multiSelection.maxOf { it.getElementCentralX() + it.getElementWidth() / 2f }
        val delta = (canvasW / 2f - (minLeft + maxRight) / 2f).roundToInt()
        if (delta == 0) return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            el.setElementCentralX(el.getElementCentralX() + delta)
            el.updatePage()
            el.save()
            el.persistCrownLayoutExtras()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun centerMultiSelectionVertically() {
        if (multiSelection.size < 2) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val canvasH = elementsLayout.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels
        val minTop = multiSelection.minOf { it.getElementCentralY() - it.getElementHeight() / 2f }
        val maxBottom = multiSelection.maxOf { it.getElementCentralY() + it.getElementHeight() / 2f }
        val delta = (canvasH / 2f - (minTop + maxBottom) / 2f).roundToInt()
        if (delta == 0) return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            el.setElementCentralY(el.getElementCentralY() + delta)
            el.updatePage()
            el.save()
            el.persistCrownLayoutExtras()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun multiSelectionOpacityPercent(): Int = multiAnchor()?.getOverallOpacityPercent() ?: 100

    /** The one of several that shows what they are like: the last one picked. */
    fun multiAnchor(): Element? = selectedElement?.takeIf { it in multiSelection } ?: multiSelection.firstOrNull()

    fun beginMultiBatch(): List<ContentValues>? {
        val db = controllerManager.superConfigDatabaseHelper ?: return null
        return historyManager.captureConfigSnapshot(db, currentConfigId)
    }

    fun previewMultiSelectionOpacity(percent: Int) {
        val p = percent.coerceIn(10, 100)
        for (el in multiSelection) {
            el.setOverallOpacityPercent(p)
            el.invalidate()
        }
    }

    fun hasElements(): Boolean = elementList.isNotEmpty()

    /** How solid the buttons are, by the first. */
    fun opacityOfAll(): Int = elementList.firstOrNull()?.getOverallOpacityPercent() ?: 100

    private var beforeOpacity: List<ContentValues>? = null

    fun previewOpacityOfAll(percent: Int) {
        if (beforeOpacity == null) beforeOpacity = beginMultiBatch()
        for (el in elementList) {
            el.setOverallOpacityPercent(percent.coerceIn(10, 100))
            el.invalidate()
        }
    }

    fun commitOpacityOfAll() {
        commitBatch(beforeOpacity, elementList)
        beforeOpacity = null
    }

    fun previewOpacityOfSelection(percent: Int) {
        if (beforeOpacity == null) beforeOpacity = beginMultiBatch()
        previewMultiSelectionOpacity(percent)
    }

    fun commitOpacityOfSelection() {
        commitBatch(beforeOpacity, multiSelection)
        beforeOpacity = null
    }

    private fun commitBatch(before: List<ContentValues>?, elements: Collection<Element>) {
        if (before == null) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        for (el in elements) {
            el.updatePage()
            el.save()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun applyRadiusPresetToMultiSelection(preset: Int) {
        if (multiSelection.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            if (!CrownBatchOps.radiusEligible(el.elementType)) continue
            el.setRoundedPreset(preset)
            el.updatePage()
            el.save()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun applyContentModeToMultiSelection(mode: Int) {
        if (multiSelection.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            if (!CrownBatchOps.quickFillEligible(el.elementType)) continue
            if (mode != Element.CROWN_CONTENT_MODE_TEXT && el.crownIconId() == null) {
                val tag = el.getPrimaryKeyValue()
                if (tag != null) applySmartBindIcon(el, tag, "")
                if (el.crownIconId() == null) {
                    el.setCrownIcon(
                        if (tag?.startsWith("k") == true) CrownSurfaceRenderer.ICON_KEYBOARD
                        else CrownSurfaceRenderer.ICON_GAMEPAD
                    )
                }
            }
            el.setCrownContentMode(mode)
            el.updatePage()
            el.save()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
    }

    fun applyAnchorStyleToMultiSelection() {
        if (multiSelection.isEmpty()) return
        val anchor = selectedElement?.takeIf { multiSelection.contains(it) } ?: multiSelection.firstOrNull() ?: return
        val style = anchor.getCrownStyle()
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            el.applyCrownStyle(style)
            el.updatePage()
            el.save()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, anchor.elementId)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_brush_applied))
    }

    fun applyQuickFillToSelection(entries: List<Pair<String, String>>) {
        if (multiSelection.isEmpty() || entries.isEmpty()) return
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        val items = multiSelection.mapNotNull { el ->
            val id = el.elementId ?: return@mapNotNull null
            CrownBatchOps.Item(
                id, el.elementType, el.getElementCentralX(), el.getElementCentralY(),
                el.getElementWidth(), el.getElementHeight()
            )
        }
        val eligibleIds = multiSelection.filter { it.supportsPrimaryKeyBinding() }.mapNotNull { it.elementId }.toSet()
        val orderedIds = CrownBatchOps.visualOrder(items).map { it.id }.filter { it in eligibleIds }
        val byId = multiSelection.associateBy { it.elementId }
        var filled = 0
        orderedIds.forEachIndexed { index, id ->
            val el = byId[id] ?: return@forEachIndexed
            val (tag, label) = entries[index % entries.size]
            el.bindPrimaryKey(tag, label)
            applySmartBindIcon(el, tag, label)
            el.updatePage()
            el.save()
            filled++
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, selectedElement?.elementId)
        floatingToolbarController.refresh()
        showToast(context.getString(R.string.crown_multi_fill_applied, filled))
    }

    fun layoutMultiSelectionAsRow() = layoutMultiSelection(LayoutMode.ROW)

    fun layoutMultiSelectionAsColumn() = layoutMultiSelection(LayoutMode.COLUMN)

    fun layoutMultiSelectionAsGrid() = layoutMultiSelection(LayoutMode.GRID)

    private enum class LayoutMode { ROW, COLUMN, GRID }

    private fun layoutMultiSelection(mode: LayoutMode) {
        if (multiSelection.size < 2) return
        if (mode == LayoutMode.GRID && multiSelection.size < 4) return
        val canvasW = elementsLayout.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val canvasH = elementsLayout.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels
        val gap = dp(10)
        val items = multiSelection.mapNotNull(::batchItem)
        val placements = when (mode) {
            LayoutMode.ROW -> CrownBatchOps.layoutRow(items, canvasW, canvasH, gap)
            LayoutMode.COLUMN -> CrownBatchOps.layoutColumn(items, canvasW, canvasH, gap)
            LayoutMode.GRID -> CrownBatchOps.layoutGrid(items, canvasW, canvasH, gap)
        }
        val byId = multiSelection.associateBy { it.elementId }
        applyLayoutPositions(placements.mapNotNull { placement ->
            byId[placement.id]?.let { it to Pair(placement.centralX, placement.centralY) }
        }.toMap())
    }

    fun alignMultiSelectionCenterH() {
        if (multiSelection.size < 2) return
        val center = (multiSelection.minOf { it.getElementCentralX() - it.getElementWidth() / 2 } +
            multiSelection.maxOf { it.getElementCentralX() + (it.getElementWidth() + 1) / 2 }) / 2f
        moveSelectedElements { el -> Pair(center.roundToInt(), el.getElementCentralY()) }
    }

    fun alignMultiSelectionCenterV() {
        if (multiSelection.size < 2) return
        val center = (multiSelection.minOf { it.getElementCentralY() - it.getElementHeight() / 2 } +
            multiSelection.maxOf { it.getElementCentralY() + (it.getElementHeight() + 1) / 2 }) / 2f
        moveSelectedElements { el -> Pair(el.getElementCentralX(), center.roundToInt()) }
    }

    fun unifyMultiSelectionSize() {
        if (multiSelection.size < 2) return
        val reference = selectedElement?.takeIf { multiSelection.contains(it) } ?: multiSelection.first()
        val targetW = reference.getElementWidth()
        val targetH = reference.getElementHeight()
        val db = controllerManager.superConfigDatabaseHelper ?: return
        val before = historyManager.captureConfigSnapshot(db, currentConfigId)
        for (el in multiSelection) {
            if (el === reference) continue
            if (el.isAspectRatioLocked()) {
                val side = minOf(targetW, targetH)
                el.resizeTo(side, side)
            } else {
                el.resizeTo(targetW, targetH)
            }
            el.updatePage()
            el.save()
            el.persistCrownLayoutExtras()
        }
        val after = historyManager.captureConfigSnapshot(db, currentConfigId)
        historyManager.commitFullConfig(before, after, reference.elementId)
        floatingToolbarController.refresh()
    }

    fun getMode(): Mode {
        return mode
    }

    //其他辅助方法----------------------------------

    /**
     * 根据提供的元素ID查找并返回对应的 Element 对象。
     *
     * @param elementId 要查找的元素的ID。
     * @return 如果找到，则返回 Element 对象；否则返回 null。
     */
    fun findElementById(elementId: Long): Element? {
        // 直接遍历类成员 'elementList' 列表
        for (element in elementList) {
            if (element.elementId == elementId) {
                return element
            }
        }
        return null // 如果没有找到
    }

    // 添加开始滚轮按住的方法
    fun startMouseScrollHold(scrollDirection: Int) {
        val activeGame = game ?: return
        // 立即发送一次滚轮事件（按下事件）
        activeGame.mouseVScroll(scrollDirection.toByte())

        // 创建持续滚动的Runnable
        val direction = scrollDirection
        val scrollRunnable = object : Runnable {
            override fun run() {
                // 发送重复的滚轮事件（按住事件）
                activeGame.mouseVScroll(direction.toByte())
                // 继续安排下一次滚动
                handler.postDelayed(this, MOUSE_SCROLL_REPEAT_INTERVAL.toLong())
            }
        }

        // 取消之前相同方向的滚动任务
        mouseScrollRunnableMap[scrollDirection]?.let { handler.removeCallbacks(it) }

        // 存储新的滚动任务
        mouseScrollRunnableMap[scrollDirection] = scrollRunnable

        // 安排首次重复滚动（延迟执行，区分按下和按住）
        handler.postDelayed(scrollRunnable, MOUSE_SCROLL_INITIAL_DELAY.toLong())
    }

    // 添加停止滚轮按住的方法
    fun stopMouseScrollHold(scrollDirection: Int) {
        mouseScrollRunnableMap[scrollDirection]?.let { handler.removeCallbacks(it) }
        mouseScrollRunnableMap.remove(scrollDirection)
    }

    // 辅助方法，创建一个什么都不做的安全处理器
    private fun createEmptyHandler(): SendEventHandler {
        return object : SendEventHandler {
            override fun sendEvent(down: Boolean) {
            }

            override fun sendEvent(analog1: Int, analog2: Int) {
            }
        }
    }

    fun getSendEventHandler(key: String?): SendEventHandler? {
        if (key.isNullOrEmpty() || key == SPECIAL_KEY_NULL) return createEmptyHandler()
        if (key.startsWith(DirectConfigAction.PREFIX)) {
            val target = DirectConfigAction.parse(key)
            if (target == null) return createEmptyHandler()
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    // A toggle button also emits false on a click. The touch transaction,
                    // not the logical button level, confirms this one-shot action.
                    if (dispatchingElement != null && target != currentConfigId
                        && controllerManager.superConfigDatabaseHelper!!.queryAllConfigIds().contains(target)) {
                        directConfigSwitch.request(dispatchingElement!!, target)
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        }
        val key = key!!
        if (key.matches("k\\d+".toRegex())) {
            val keyCode = key.substring(1).toInt()
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    sendKeyEvent(down, keyCode.toShort())
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key.matches("m\\d+".toRegex())) {
            val mouseCode = key.substring(1).toInt()
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    sendMouseEvent(mouseCode, down)
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key.startsWith("gb")) {
            // 前缀是 "gb"，说明这一定是一个组按键的ID
            val idString = key.substring(2) // 从第3个字符开始截取 (跳过 "gb")
            try {
                val elementId = idString.toLong()
                val element = findElementById(elementId)

                if (element is GroupButton) {
                    val groupButton = element as GroupButton
                    return object : SendEventHandler {
                        override fun sendEvent(down: Boolean) {
                            if (down) {
                                // 在UI线程上执行按钮的动作
                                handler.post { groupButton.triggerAction() }
                            }
                        }

                        override fun sendEvent(analog1: Int, analog2: Int) {
                            // GroupButton 不处理模拟量事件
                        }
                    }
                } else {
                    // 找到了ID，但它不是GroupButton，或者在加载期间没找到（返回null）
                    // 这是一个无效的配置，返回一个安全的空处理器
                    LimeLog.warning("EventHandler:" + "Invalid GroupButton configuration for key: " + key)
                    return createEmptyHandler()
                }
            } catch (e: NumberFormatException) {
                // ID部分无法解析为long，无效配置
                LimeLog.warning("EventHandler:" + "Failed to parse GroupButton ID for key: " + key + e)
                return createEmptyHandler()
            }
        } else if (key.matches("g\\d+".toRegex())) {
            val padCode = key.substring(1).toInt()
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        gamepadInputContext.inputMap = (gamepadInputContext.inputMap.toInt() or padCode).toShort()
                    } else {
                        gamepadInputContext.inputMap = (gamepadInputContext.inputMap.toInt() and padCode.inv()).toShort()
                    }
                    sendGamepadEvent()
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_GAMEPAD_LEFT_STICK) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                    gamepadInputContext.leftStickX = analog1.toShort()
                    gamepadInputContext.leftStickY = analog2.toShort()
                    sendGamepadEvent()
                }
            }
        } else if (key == SPECIAL_KEY_GAMEPAD_RIGHT_STICK) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                    gamepadInputContext.rightStickX = analog1.toShort()
                    gamepadInputContext.rightStickY = analog2.toShort()
                    sendGamepadEvent()
                }
            }
        } else if (key == SPECIAL_KEY_GAMEPAD_LEFT_TRIGGER) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        gamepadInputContext.leftTrigger = 0xFF.toByte()
                    } else {
                        gamepadInputContext.leftTrigger = 0.toByte()
                    }
                    sendGamepadEvent()
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_GAMEPAD_RIGHT_TRIGGER) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        gamepadInputContext.rightTrigger = 0xFF.toByte()
                    } else {
                        gamepadInputContext.rightTrigger = 0.toByte()
                    }
                    sendGamepadEvent()
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_MOUSE_SCROLL_UP) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        startMouseScrollHold(1)  // 开始向上滚动按住
                    } else {
                        stopMouseScrollHold(1)   // 停止向上滚动按住
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_MOUSE_SCROLL_DOWN) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        startMouseScrollHold(-1) // 开始向下滚动按住
                    } else {
                        stopMouseScrollHold(-1)  // 停止向下滚动按住
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_NULL) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_MOUSE_MODE_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        // 获取当前设置
                        val touchMode = java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
                            .queryConfigAttribute(currentConfigId, PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, false.toString()) as String?)
                        val enhancedTouch = java.lang.Boolean.parseBoolean(controllerManager.superConfigDatabaseHelper!!
                            .queryConfigAttribute(currentConfigId, PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, false.toString()) as String?)

                        // 确定当前模式并切换到下一个模式
                        // 模式1: 经典鼠标模式 (touchMode=false, enhancedTouch=false)
                        // 模式2: 多点触控模式 (touchMode=false, enhancedTouch=true)
                        // 模式3: 触控板模式 (touchMode=true, enhancedTouch=false)

                        val contentValues = ContentValues()

                        if (!touchMode && !enhancedTouch) {
                            // 当前是经典鼠标模式 -> 切换到多点触控模式
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, false.toString())
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, true.toString())
                            controllerManager.touchController!!.setTouchMode(false)
                            controllerManager.touchController!!.setEnhancedTouch(true)
                            showToast(context.getString(R.string.touch_mode_multitouch))
                        } else if (!touchMode && enhancedTouch) {
                            // 当前是多点触控模式 -> 切换到触控板模式
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, true.toString())
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, false.toString())
                            controllerManager.touchController!!.setTouchMode(true)
                            controllerManager.touchController!!.setEnhancedTouch(false)
                            showToast(context.getString(R.string.touch_mode_trackpad))
                        } else {
                            // 当前是触控板模式 -> 切换到经典鼠标模式
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, false.toString())
                            contentValues.put(PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, false.toString())
                            controllerManager.touchController!!.setTouchMode(false)
                            controllerManager.touchController!!.setEnhancedTouch(false)
                            showToast(context.getString(R.string.touch_mode_classic_mouse))
                        }

                        // 保存到数据库中
                        controllerManager.superConfigDatabaseHelper!!.updateConfig(currentConfigId, contentValues)
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_CLASSIC_MOUSE_SWITCH) {
            return switchMouseMode(false, false, context.getString(R.string.touch_mode_classic_mouse))
        } else if (key == SPECIAL_KEY_TRACKPAD_MODE) {
            return switchMouseMode(true, false, context.getString(R.string.touch_mode_trackpad))
        } else if (key == SPECIAL_KEY_MULTI_TOUCH_MODE) {
            return switchMouseMode(false, true, context.getString(R.string.touch_mode_multitouch))
        } else if (key == SPECIAL_KEY_DS5_TOUCHPAD_CYCLE) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        // The on-screen DS5 touchpad is not part of Artemis KR
                        showToast(context.getString(R.string.toast_ds5_touchpad_off))
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_PC_KEYBOARD_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        game?.toggleVirtualKeyboard()
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_ANDROID_KEYBOARD_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        game?.toggleKeyboard()
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_CONFIG_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (!down) {
                        return
                    }

                    pickProfile()
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_PAN_ZOOM_MODE) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        val activeGame = game ?: return
                        Notice.show(activeGame, if (activeGame.getisTouchOverrideEnabled()) R.string.toast_pan_zoom_disabled_short else R.string.toast_pan_zoom_enabled_short)
                        activeGame.setisTouchOverrideEnabled(!activeGame.getisTouchOverrideEnabled())
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_OPEN_GAME_MENU) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        game?.showGameMenu(null)
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_EDIT_MODE_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        buttonVibrator()
                        game?.toggleBackKeyMenuType()
                        enterEditMode()
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_MOUSE_ENABLE_SWITCH) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        val enabled = controllerManager.pageConfigController!!.toggleTouchEnabled()
                        if (enabled) {
                            showToast(context.getString(R.string.toast_touch_enabled_short))
                        } else {
                            showToast(context.getString(R.string.toast_touch_disabled_short))
                        }
                    }
                }

                override fun sendDigitalSwitchEvent(down: Boolean, cleanup: Boolean) {
                    if (!cleanup) {
                        sendEvent(true)
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        } else if (key == SPECIAL_KEY_MOUSE_MOVE_ONLY) {
            return object : SendEventHandler {
                override fun sendEvent(down: Boolean) {
                    if (down) {
                        val activeGame = game ?: return
                        activeGame.toggleMouseMoveOnly()
                        if (activeGame.isMouseMoveOnlyEnabled) {
                            showToast(context.getString(R.string.layout_page_device_text_mmo_true_text))
                        } else {
                            showToast(context.getString(R.string.layout_page_device_text_mmo_false_text))
                        }
                    }
                }

                override fun sendEvent(analog1: Int, analog2: Int) {
                }
            }
        }
        return null
    }

    //鼠标模式切换
    private fun switchMouseMode(touchMode: Boolean, enhancedTouch: Boolean, toastMessage: String): SendEventHandler {
        return object : SendEventHandler {
            override fun sendEvent(down: Boolean) {
                if (down) {
                    val contentValues = ContentValues()
                    contentValues.put(PageConfigController.COLUMN_BOOLEAN_TOUCH_MODE, touchMode.toString())
                    contentValues.put(PageConfigController.COLUMN_BOOLEAN_ENHANCED_TOUCH, enhancedTouch.toString())
                    controllerManager.touchController!!.setTouchMode(touchMode)
                    controllerManager.touchController!!.setEnhancedTouch(enhancedTouch)
                    showToast(toastMessage)
                    controllerManager.superConfigDatabaseHelper!!
                        .updateConfig(currentConfigId, contentValues)
                }
            }

            override fun sendEvent(analog1: Int, analog2: Int) {
            }
        }
    }

    fun sendKeyEvent(buttonDown: Boolean, keyCode: Short) {
        val activeGame = game ?: return
        activeGame.keyboardEvent(buttonDown, keyCode)
        //如果map中有对应按键的runnable，则删除该按键的runnable。
        keyEventRunnableMap[keyCode]?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            activeGame.keyboardEvent(buttonDown, keyCode)
        }
        //把这个按键的runnable放到map中，以便这个按键重新发送的时候，重置runnable。
        keyEventRunnableMap[keyCode] = runnable

        handler.postDelayed(runnable, 50)
        handler.postDelayed(runnable, 75)
    }

    fun sendMouseEvent(mouseId: Int, down: Boolean) {
        val activeGame = game ?: return
        activeGame.mouseButtonEvent(mouseId, down)
        mouseEventRunnableMap[mouseId]?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            activeGame.mouseButtonEvent(mouseId, down)
        }
        //把这个按键的runnable放到map中，以便这个按键重新发送的时候，重置runnable。
        mouseEventRunnableMap[mouseId] = runnable

        handler.postDelayed(runnable, 50)
        handler.postDelayed(runnable, 75)
    }

    fun sendMouseScroll(scrollDirection: Int) {
        val activeGame = game ?: return
        activeGame.mouseVScroll(scrollDirection.toByte())
        val runnable = Runnable {
            activeGame.mouseVScroll(scrollDirection.toByte())
        }
        handler.postDelayed(runnable, 50)
        handler.postDelayed(runnable, 75)
    }

    fun sendGamepadEvent() {
        val activeGame = game ?: return
        activeGame.controllerHandler.reportOscState(
            gamepadInputContext.inputMap.toInt(),
            gamepadInputContext.leftStickX,
            gamepadInputContext.leftStickY,
            gamepadInputContext.rightStickX,
            gamepadInputContext.rightStickY,
            gamepadInputContext.leftTrigger,
            gamepadInputContext.rightTrigger
        )

        val runnable = Runnable {
            activeGame.controllerHandler.reportOscState(
                gamepadInputContext.inputMap.toInt(),
                gamepadInputContext.leftStickX,
                gamepadInputContext.leftStickY,
                gamepadInputContext.rightStickX,
                gamepadInputContext.rightStickY,
                gamepadInputContext.leftTrigger,
                gamepadInputContext.rightTrigger
            )
        }
        handler.postDelayed(runnable, 50)
        handler.postDelayed(runnable, 75)
    }

    fun setButtonVibrator(buttonVibrator: Boolean) {
        this.buttonVibrator = buttonVibrator
    }

    fun setGameVibrator(gameVibrator: Boolean) {
        this.gameVibrator = gameVibrator
        if (!gameVibrator) {
            game?.controllerHandler?.submitLegacyDeviceRumble(0.toShort(), 0.toShort())
        }
    }

    fun buttonVibrator() {
        // The device's own tick for a key, which can be felt in a game where the motor turned up to 1.5% could not
        if (buttonVibrator) tick(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** The finger let go of a button it had pressed; not for a stick, nor when it slid off. */
    fun buttonReleased() {
        if (buttonVibrator && Build.VERSION.SDK_INT >= 27) tick(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
    }

    @Suppress("DEPRECATION") // From Android 13 on the system decides whatever is asked for
    private fun tick(kind: Int) {
        elementsLayout.performHapticFeedback(kind,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    fun gameVibrator(lowFreqMotor: Short, highFreqMotor: Short) {
        if (gameVibrator) {
            game?.controllerHandler?.submitLegacyDeviceRumble(lowFreqMotor, highFreqMotor)
        }
    }

    fun rumbleSingleVibrator(lowFreqMotor: Short, highFreqMotor: Short, vibratorTime: Int) {
        game?.controllerHandler?.playDeviceTouchHaptic(lowFreqMotor, highFreqMotor, vibratorTime)
    }
}
