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
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.InputFilter
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.limelight.R
import com.limelight.binding.input.advance_setting.DeckKeys
import com.limelight.ui.glass.SquirclePath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The look of a button, to be given to others. What is null, a button of its kind doesn't have. */
data class CrownElementStyle(
    val glassTint: Int,
    val glassOpacity: Int,
    val radius: Int? = null,
    val textSizePercent: Int? = null
)

abstract class Element(attributesMap: Map<String, Any>, elementController: ElementController, context: Context) : View(context) {
    companion object {
        const val COLUMN_LONG_CONFIG_ID = "config_id"
        const val COLUMN_LONG_ELEMENT_ID = "element_id"
        const val COLUMN_INT_ELEMENT_TYPE = "element_type"
        const val COLUMN_STRING_ELEMENT_VALUE = "element_value"
        const val COLUMN_STRING_ELEMENT_MIDDLE_VALUE = "element_middle_value"
        const val COLUMN_STRING_ELEMENT_UP_VALUE = "element_up_value"
        const val COLUMN_STRING_ELEMENT_DOWN_VALUE = "element_down_value"
        const val COLUMN_STRING_ELEMENT_LEFT_VALUE = "element_left_value"
        const val COLUMN_STRING_ELEMENT_RIGHT_VALUE = "element_right_value"
        const val COLUMN_STRING_ELEMENT_TEXT = "element_text"
        const val COLUMN_INT_ELEMENT_WIDTH = "element_width"
        const val COLUMN_INT_ELEMENT_HEIGHT = "element_height"
        const val COLUMN_INT_ELEMENT_LAYER = "element_layer"
        const val COLUMN_INT_ELEMENT_MODE = "element_mode"
        const val COLUMN_INT_ELEMENT_SENSE = "element_sense"
        const val COLUMN_INT_ELEMENT_CENTRAL_X = "element_central_x"
        const val COLUMN_INT_ELEMENT_CENTRAL_Y = "element_central_y"
        const val COLUMN_INT_ELEMENT_RADIUS = "element_radius"
        const val COLUMN_INT_ELEMENT_OPACITY = "element_opacity"
        const val COLUMN_INT_ELEMENT_THICK = "element_thick"
        const val COLUMN_INT_ELEMENT_NORMAL_COLOR = "element_color"
        const val COLUMN_INT_ELEMENT_PRESSED_COLOR = "element_pressed_color"
        const val COLUMN_INT_ELEMENT_BACKGROUND_COLOR = "element_background_color"
        const val COLUMN_INT_ELEMENT_FLAG1 = "element_flag1"
        const val COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR = "normalTextColor"
        const val COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR = "pressedTextColor"
        const val COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT = "textSizePercent"
        const val COLUMN_STRING_EXTRA_ATTRIBUTES = "extra_attributes"
        const val ELEMENT_TYPE_DIGITAL_COMMON_BUTTON = 0
        const val ELEMENT_TYPE_DIGITAL_SWITCH_BUTTON = 1
        const val ELEMENT_TYPE_DIGITAL_MOVABLE_BUTTON = 2
        const val ELEMENT_TYPE_DIGITAL_COMBINE_BUTTON = 3
        const val ELEMENT_TYPE_GROUP_BUTTON = 4
        const val ELEMENT_TYPE_DIGITAL_PAD = 20
        const val ELEMENT_TYPE_ANALOG_STICK = 30
        const val ELEMENT_TYPE_DIGITAL_STICK = 31
        const val ELEMENT_TYPE_INVISIBLE_ANALOG_STICK = 32
        const val ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK = 33
        const val ELEMENT_TYPE_SIMPLIFY_PERFORMANCE = 50
        const val EDIT_COLOR_EDIT = 0xf0ece8e1.toInt()
        /** The dashed outline every button gets while the layout is edited (`Editor.html` in the prototype). */
        const val EDIT_OUTLINE = 0x8CFFFFFF.toInt()
        const val EDIT_OUTLINE_WIDTH_DP = 1.5f
        const val EDIT_OUTLINE_DASH_DP = 4.5f
        /** The frame round a selected button: `--accent-2` in the kit. */
        private const val SELECTION = 0xFF64AFFF.toInt()
        const val EDIT_COLOR_SELECT = EDIT_OUTLINE
        const val EDIT_COLOR_SELECTED = SELECTION
        const val ELEMENT_TYPE_WHEEL_PAD = 54

        private const val DRAG_EDIT_LONG_PRESS_TIMEOUT = 250L

        private const val CORNER_NONE = 0
        private const val CORNER_TOP_LEFT = 1
        private const val CORNER_TOP_RIGHT = 2
        private const val CORNER_BOTTOM_LEFT = 3
        private const val CORNER_BOTTOM_RIGHT = 4

        const val CROWN_EXTRA_MATERIAL_PRESET = "materialPreset"
        /** The colour of the glass with its strength as alpha, 0 for none. */
        const val CROWN_EXTRA_GLASS_TINT = "glassTint"
        /** 0..100. A button without it is from before the glass: [CrownMaterialTheme.shownBefore]. */
        const val CROWN_EXTRA_GLASS_OPACITY = "glassOpacity"
        const val CROWN_EXTRA_ICON = "iconId"
        const val CROWN_EXTRA_CONTENT_MODE = "contentMode"
        const val CROWN_EXTRA_ASPECT_LOCK = "aspectLock"
        const val CROWN_EXTRA_EDGE_CLICK = "edgeClick"
        const val CROWN_EXTRA_EDGE_CLICK_VALUE = "edgeClickValue"
        const val CROWN_EXTRA_EDGE_CLICK_IN = "edgeClickIn"
        const val CROWN_EXTRA_EDGE_CLICK_OUT = "edgeClickOut"
        const val CROWN_EXTRA_STICK_FOLLOW = "followCenter"
        const val CROWN_EXTRA_STICK_FOLLOW_GAIN = "followGain"
        const val CROWN_EXTRA_STICK_FOLLOW_AT = "followAt"
        const val CROWN_EXTRA_GROUND_OPACITY = "groundOpacity"
        const val CROWN_EXTRA_STICK_INPUT_MODE = "stickInputMode"
        const val CROWN_EXTRA_REF_WIDTH = "refW"
        const val CROWN_EXTRA_REF_HEIGHT = "refH"
        const val CROWN_EXTRA_ANCHOR_X = "anchorX"
        const val CROWN_EXTRA_ANCHOR_Y = "anchorY"
        const val CROWN_EXTRA_REL_WIDTH = "relW"
        const val CROWN_EXTRA_REL_HEIGHT = "relH"

        const val CROWN_CONTENT_MODE_AUTO = -1
        const val CROWN_CONTENT_MODE_TEXT = 0
        const val CROWN_CONTENT_MODE_ICON = 1
        const val CROWN_CONTENT_MODE_KEY = 2
    }

    private var longPressDetected = false
    private val longPressRunnable: Runnable = Runnable {
        longPressDetected = true
        editColor = 0xff00f91a.toInt()
        invalidate()
    }

    fun interface ElementSelectedCallBack {
        fun elementSelected(element: Element)
    }

    protected inner class HexInputFilter : InputFilter {
        override fun filter(source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
            for (i in start until end) {
                if (!Character.isDigit(source[i]) && (source[i] < 'A' || source[i] > 'F')) {
                    return ""
                }
            }
            return null
        }
    }

    @JvmField
    val elementId: Long? = attributesMap.get(Element.COLUMN_LONG_ELEMENT_ID) as Long?

    @JvmField
    val configId: Long? = attributesMap.get(Element.COLUMN_LONG_CONFIG_ID) as Long?

    @JvmField
    val elementType: Int = (attributesMap.get(Element.COLUMN_INT_ELEMENT_TYPE) as Long).toInt()

    @JvmField
    var layer: Int = (attributesMap.get(COLUMN_INT_ELEMENT_LAYER) as Long).toInt()

    private var baselineCentralX: Int =
        (attributesMap[COLUMN_INT_ELEMENT_CENTRAL_X] as? Number)?.toInt() ?: 0
    private var baselineCentralY: Int =
        (attributesMap[COLUMN_INT_ELEMENT_CENTRAL_Y] as? Number)?.toInt() ?: 0
    private var baselineWidth: Int =
        (attributesMap[COLUMN_INT_ELEMENT_WIDTH] as? Number)?.toInt() ?: 0
    private var baselineHeight: Int =
        (attributesMap[COLUMN_INT_ELEMENT_HEIGHT] as? Number)?.toInt() ?: 0
    private var portraitBaselineCentralX: Int = 0
    private var portraitBaselineCentralY: Int = 0
    private var portraitBaselineWidth: Int = 0
    private var portraitBaselineHeight: Int = 0
    private var portraitBaselineRadius: Int = 0
    private var runtimeScaled: Boolean = false
    private var drawnFromBaseW: Int = 0
    private var drawnFromBaseH: Int = 0

    /** A stick's radius. It goes with the size, and is lent and kept like that on a screen of another shape. */
    internal open val stickRadius: Int get() = 0
    private var baselineRadius: Int =
        (attributesMap[COLUMN_INT_ELEMENT_RADIUS] as? Number)?.toInt() ?: 0

    /** A stick within a larger area sees to it that its radius is [radius]; that of others is half their size. */
    protected open fun lendRadius(radius: Int) {}

    private fun lentRadius() = (baselineRadius.toFloat() * getElementWidth() / baselineWidth.coerceAtLeast(1)).roundToInt()

    private fun updateCrownBaseline() {
        if (stickRadius > 0) baselineRadius = stickRadius
        baselineCentralX = getElementCentralX()
        baselineCentralY = getElementCentralY()
        baselineWidth = getElementWidth()
        baselineHeight = getElementHeight()
    }

    private fun updatePortraitBaseline() {
        if (stickRadius > 0) portraitBaselineRadius = stickRadius
        portraitBaselineCentralX = getElementCentralX()
        portraitBaselineCentralY = getElementCentralY()
        portraitBaselineWidth = getElementWidth()
        portraitBaselineHeight = getElementHeight()
    }

    /** Updates drag and size limits when the canvas rotates or resizes. */
    open fun updateCanvasBounds(canvasW: Int, canvasH: Int) {
        if (canvasW <= 0 || canvasH <= 0) return
        centralXMin = 0
        centralXMax = canvasW
        centralYMin = 0
        centralYMax = canvasH
        widthMax = maxWidthForCanvas(canvasW)
        heightMax = maxHeightForCanvas(canvasH)
    }

    protected open fun maxWidthForCanvas(canvasW: Int): Int =
        if (allowsFullCanvasResize()) canvasW else canvasW / 2

    protected open fun maxHeightForCanvas(canvasH: Int): Int =
        if (allowsFullCanvasResize()) canvasH else canvasH / 2

    protected open fun enforceMinSizeOnRescale(): Boolean = true

    internal open fun portraitControlRole(): String? = getPrimaryKeyValue()

    internal fun hasPortraitLayoutSlot(): Boolean =
        CrownLayoutSlot.readSlot(crownExtras[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT]) != null

    internal fun layoutSnapshotForPortrait(inGroup: Boolean): CrownLayoutSlot.ElementInfo =
        CrownLayoutSlot.ElementInfo(
            elementId = elementId ?: -1L,
            elementType = elementType,
            role = portraitControlRole(),
            baseX = baselineCentralX,
            baseY = baselineCentralY,
            baseW = baselineWidth,
            baseH = baselineHeight,
            baseRadius = baselineRadius,
            landSlot = CrownLayoutSlot.readLandscapeSlot(crownExtras),
            hasPortraitSlot = hasPortraitLayoutSlot(),
            inGroup = inGroup,
            enforceMinDp = enforceMinSizeOnRescale(),
            widthMin = widthMin,
            widthMax = widthMax,
            heightMin = heightMin,
            heightMax = heightMax,
        )

    /** Render-time scaled corner radius so circles and rounded pills keep shape across screens without mutating DB values. */
    protected fun displayRadius(savedRadius: Int): Float {
        if (!runtimeScaled) return savedRadius.toFloat()
        return CrownLayoutSlot.scaleCornerRadius(savedRadius, drawnFromBaseW, drawnFromBaseH, width, height)
    }

    protected fun editOutlineRadius(savedRadius: Int, w: Float, h: Float, density: Float): Float =
        displayRadius(savedRadius).coerceIn(4f * density, minOf(w, h) * 0.5f)

    @JvmField
    protected val elementController: ElementController = elementController

    private val crownExtras: MutableMap<String, Any> =
        parseCrownExtras(attributesMap[COLUMN_STRING_EXTRA_ATTRIBUTES] as? String)

    protected val surfaceRenderer: CrownSurfaceRenderer
        get() = elementController.surfaceRenderer

    /** The colour the glass has, with its strength as alpha; 0 is clear glass. */
    var glassTint: Int = crownExtraInt(CROWN_EXTRA_GLASS_TINT)
        private set

    private var glassOpacity: Int = if (CROWN_EXTRA_GLASS_OPACITY in crownExtras) crownExtraInt(CROWN_EXTRA_GLASS_OPACITY, 100).coerceIn(0, 100)
        else CrownMaterialTheme.shownBefore(attributesMap, crownMaterialPresetId(), crownIconId())

    /** [glassOpacity] as what things are drawn with, 0..1. */
    protected val opacity: Float get() = glassOpacity / 100f

    /** Until [save]. A new strength of 0 takes the colour away. */
    open fun setGlassTint(tint: Int) {
        glassTint = if (Color.alpha(tint) == 0) 0 else tint
        setCrownExtra(CROWN_EXTRA_GLASS_TINT, glassTint.takeIf { it != 0 })
        invalidate()
    }

    fun getOverallOpacityPercent(): Int = glassOpacity

    /** Until [save]. */
    open fun setOverallOpacityPercent(percent: Int) {
        glassOpacity = percent.coerceIn(0, 100)
        setCrownExtra(CROWN_EXTRA_GLASS_OPACITY, glassOpacity)
        invalidate()
        updatePage()
    }

    private fun parseCrownExtras(raw: String?): MutableMap<String, Any> {
        if (raw.isNullOrBlank()) return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, Any>>() {}.type
            Gson().fromJson<MutableMap<String, Any>>(raw, type) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    fun crownExtraString(key: String): String? = crownExtras[key]?.toString()?.takeIf { it.isNotEmpty() && it != "null" }

    fun crownExtraInt(key: String, defaultValue: Int = 0): Int = when (val value = crownExtras[key]) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull() ?: defaultValue
        is Boolean -> if (value) 1 else 0
        else -> defaultValue
    }

    fun crownExtraFloat(key: String): Float? = when (val value = crownExtras[key]) {
        is Number -> value.toFloat()
        is String -> value.toFloatOrNull()
        else -> null
    }

    fun crownExtraBoolean(key: String): Boolean? = when (val value = crownExtras[key]) {
        is Boolean -> value
        is String -> value.toBooleanStrictOrNull()
        is Number -> value.toInt() != 0
        else -> null
    }

    fun setCrownExtra(key: String, value: Any?) {
        if (value == null) crownExtras.remove(key) else crownExtras[key] = value
    }

    fun crownExtrasJson(): String = Gson().toJson(crownExtras)

    fun persistCrownExtras() {
        val id = elementId ?: return
        val values = ContentValues()
        values.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
        elementController.updateElement(id, values)
    }

    fun crownMaterialPresetId(): String? = crownExtraString(CROWN_EXTRA_MATERIAL_PRESET)

    fun crownIconId(): String? = crownExtraString(CROWN_EXTRA_ICON)

    fun setCrownIcon(iconId: String?) {
        setCrownExtra(CROWN_EXTRA_ICON, iconId)
        persistCrownExtras()
        invalidate()
    }

    fun crownContentMode(): Int = crownExtraInt(CROWN_EXTRA_CONTENT_MODE, CROWN_CONTENT_MODE_AUTO)

    fun resolvedContentMode(valueTag: String? = getPrimaryKeyValue()): Int = when (val mode = crownContentMode()) {
        CROWN_CONTENT_MODE_TEXT, CROWN_CONTENT_MODE_ICON, CROWN_CONTENT_MODE_KEY -> mode
        else -> when {
            valueTag != null && DeckKeys.isGamepad(valueTag) -> CROWN_CONTENT_MODE_ICON
            valueTag != null && DeckKeys.isKeyboard(valueTag) -> CROWN_CONTENT_MODE_KEY
            crownIconId() != null -> CROWN_CONTENT_MODE_ICON
            !valueTag.isNullOrEmpty() && valueTag != DeckKeys.NONE && valueTag != "group" -> CROWN_CONTENT_MODE_KEY
            else -> CROWN_CONTENT_MODE_TEXT
        }
    }

    fun setCrownContentMode(mode: Int) {
        setCrownExtra(CROWN_EXTRA_CONTENT_MODE, mode)
        persistCrownExtras()
        invalidate()
    }

    open fun supportsCrownIcon(): Boolean = when (elementType) {
        ELEMENT_TYPE_DIGITAL_COMMON_BUTTON,
        ELEMENT_TYPE_DIGITAL_SWITCH_BUTTON,
        ELEMENT_TYPE_DIGITAL_COMBINE_BUTTON,
        ELEMENT_TYPE_DIGITAL_MOVABLE_BUTTON,
        ELEMENT_TYPE_GROUP_BUTTON,
        ELEMENT_TYPE_ANALOG_STICK,
        ELEMENT_TYPE_DIGITAL_STICK -> true
        else -> false
    }

    /** Notes which screen a button without such a note is on. Its place stays saved as it is, also where this screen is too small for it. */
    internal fun noteCanvas(canvasW: Int, canvasH: Int) {
        // Never stamp a portrait canvas as the legacy landscape basis.
        if (CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)) return
        updateCrownBaseline()
        recordCrownLayout(canvasW, canvasH, getElementCentralX(), getElementCentralY(), getElementWidth(), getElementHeight())
        persistCrownExtras()
    }

    /** Saves where the button is and how big, into the slot matching the current canvas orientation. */
    fun persistCrownLayoutExtras() {
        val id = elementId ?: return
        val parentView = parent as? View ?: return
        val canvasW = parentView.width
        val canvasH = parentView.height
        if (canvasW <= 0 || canvasH <= 0) return
        if (CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)) {
            updatePortraitBaseline()
            val slot = CrownLayoutSlot.writeSlot(
                refW = canvasW,
                refH = canvasH,
                cx = getElementCentralX(),
                cy = getElementCentralY(),
                w = getElementWidth(),
                h = getElementHeight(),
                radius = stickRadius.takeIf { it > 0 }
            )
            setCrownExtra(CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT, slot)
            drawnFromBaseW = portraitBaselineWidth
            drawnFromBaseH = portraitBaselineHeight
            runtimeScaled = false
            val values = ContentValues()
            values.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
            elementController.storeElement(id, values)
            return
        }
        updateCrownBaseline()
        recordCrownLayout(canvasW, canvasH, getElementCentralX(), getElementCentralY(), getElementWidth(), getElementHeight())
        drawnFromBaseW = baselineWidth
        drawnFromBaseH = baselineHeight
        runtimeScaled = false
        val values = ContentValues()
        values.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        values.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        values.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        values.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        if (stickRadius > 0) values.put(COLUMN_INT_ELEMENT_RADIUS, stickRadius)
        values.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
        elementController.storeElement(id, values)
    }

    /**
     * On a portrait screen or a screen of another shape than the button was placed on, it is where that was worked out to be.
     * Saving its look must not put that over its own landscape place, which stays untouched in the top-level columns.
     */
    internal fun withoutBorrowedPlace(values: ContentValues): ContentValues {
        val canvas = parent as? View ?: return values
        val radius = values.getAsInteger(COLUMN_INT_ELEMENT_RADIUS)?.takeIf { stickRadius > 0 }
        if (CrownLayoutSlot.isPortraitCanvas(canvas.width, canvas.height)) {
            if (radius != null) {
                portraitBaselineRadius = radius
                val existing = (crownExtras[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT] as? Map<*, *>)?.let {
                    LinkedHashMap<String, Any>().apply {
                        for ((k, v) in it) if (k is String && v != null) put(k, v)
                        put(CrownLayoutSlot.KEY_R, radius)
                    }
                }
                if (existing != null) setCrownExtra(CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT, existing)
            }
            return ContentValues(values).apply {
                if (radius != null) put(COLUMN_INT_ELEMENT_RADIUS, baselineRadius)
                remove(COLUMN_INT_ELEMENT_CENTRAL_X)
                remove(COLUMN_INT_ELEMENT_CENTRAL_Y)
                remove(COLUMN_INT_ELEMENT_WIDTH)
                remove(COLUMN_INT_ELEMENT_HEIGHT)
                put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
            }
        }
        val refW = crownExtraInt(CROWN_EXTRA_REF_WIDTH)
        val refH = crownExtraInt(CROWN_EXTRA_REF_HEIGHT)
        if (refW <= 0 || refH <= 0 || canvas.width <= 0 || (refW == canvas.width && refH == canvas.height)) {
            radius?.let { baselineRadius = it }
            return values
        }
        return ContentValues(values).apply {
            if (radius != null) {
                val visible = elementType != ELEMENT_TYPE_INVISIBLE_ANALOG_STICK && elementType != ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK
                if (!visible && radius != lentRadius()) {
                    baselineRadius = (radius.toFloat() * baselineWidth / getElementWidth().coerceAtLeast(1)).roundToInt()
                }
                put(COLUMN_INT_ELEMENT_RADIUS, baselineRadius)
            }
            remove(COLUMN_INT_ELEMENT_CENTRAL_X)
            remove(COLUMN_INT_ELEMENT_CENTRAL_Y)
            remove(COLUMN_INT_ELEMENT_WIDTH)
            remove(COLUMN_INT_ELEMENT_HEIGHT)
        }
    }

    internal fun writeCrownLayoutExtras(values: ContentValues) {
        val x = values.getAsInteger(COLUMN_INT_ELEMENT_CENTRAL_X) ?: return
        val y = values.getAsInteger(COLUMN_INT_ELEMENT_CENTRAL_Y) ?: return
        val width = values.getAsInteger(COLUMN_INT_ELEMENT_WIDTH) ?: return
        val height = values.getAsInteger(COLUMN_INT_ELEMENT_HEIGHT) ?: return
        val extraAttributes = values.getAsString(COLUMN_STRING_EXTRA_ATTRIBUTES)
        if (extraAttributes != null) crownExtras.putAll(parseCrownExtras(extraAttributes))
        val parentView = parent as? View
        if (parentView != null && parentView.width > 0 && parentView.height > 0 &&
            !CrownLayoutSlot.isPortraitCanvas(parentView.width, parentView.height)) {
            recordCrownLayout(parentView.width, parentView.height, x, y, width, height)
        } else if (extraAttributes == null) {
            return
        }
        values.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
    }

    private fun recordCrownLayout(canvasW: Int, canvasH: Int, x: Int, y: Int, width: Int, height: Int) {
        CrownLayoutSlot.writeLandscapeExtras(crownExtras, canvasW, canvasH, x, y, width, height)
    }

    fun applyStoredCrownAnchor(
        canvasW: Int,
        canvasH: Int,
        defaultPortraitPlacement: CrownLayoutSlot.Placement? = null
    ) {
        if (canvasW <= 0 || canvasH <= 0 || getElementWidth() <= 0 || getElementHeight() <= 0) return
        updateCanvasBounds(canvasW, canvasH)
        val realDensity = com.limelight.ui.UiScale.realDensity(context)

        if (CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)) {
            val portraitSlot = CrownLayoutSlot.readSlot(crownExtras[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT])
            val placement = if (portraitSlot != null) {
                val p = CrownLayoutSlot.resolvePlacementFromSlot(
                    slot = portraitSlot,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    realDensity = realDensity,
                    enforceMinDp = enforceMinSizeOnRescale(),
                    widthMin = widthMin,
                    widthMax = widthMax,
                    heightMin = heightMin,
                    heightMax = heightMax,
                    baseRadius = portraitSlot.r ?: baselineRadius,
                    baseWidthForRadius = portraitSlot.w ?: baselineWidth,
                )
                val sameCanvas = portraitSlot.refW == canvasW && portraitSlot.refH == canvasH
                runtimeScaled = !sameCanvas
                drawnFromBaseW = portraitSlot.w ?: baselineWidth
                drawnFromBaseH = portraitSlot.h ?: baselineHeight
                if (sameCanvas && portraitSlot.cx != null && portraitSlot.cy != null &&
                    portraitSlot.w != null && portraitSlot.h != null) {
                    portraitBaselineCentralX = portraitSlot.cx
                    portraitBaselineCentralY = portraitSlot.cy
                    portraitBaselineWidth = portraitSlot.w
                    portraitBaselineHeight = portraitSlot.h
                    portraitSlot.r?.let { portraitBaselineRadius = it }
                }
                p
            } else if (defaultPortraitPlacement != null) {
                runtimeScaled = true
                drawnFromBaseW = baselineWidth
                drawnFromBaseH = baselineHeight
                defaultPortraitPlacement
            } else {
                return
            }
            applyRuntimePlacement(placement)
            updatePage()
            return
        }

        val landSlot = CrownLayoutSlot.readLandscapeSlot(crownExtras) ?: return
        if (landSlot.refW == canvasW && landSlot.refH == canvasH) {
            // Same canvas as the baseline (including a resize back to it): restore the
            // stored geometry verbatim instead of skipping, since runtime may have been scaled.
            runtimeScaled = false
            restoreCrownBaselineGeometry(canvasW, canvasH)
            return
        }

        val placement = CrownLayoutSlot.resolvePlacementFromSlot(
            slot = landSlot,
            canvasW = canvasW,
            canvasH = canvasH,
            realDensity = realDensity,
            enforceMinDp = enforceMinSizeOnRescale(),
            widthMin = widthMin,
            widthMax = widthMax,
            heightMin = heightMin,
            heightMax = heightMax,
            baseRadius = baselineRadius,
            baseWidthForRadius = baselineWidth,
        )
        runtimeScaled = true
        drawnFromBaseW = baselineWidth
        drawnFromBaseH = baselineHeight
        applyRuntimePlacement(placement)
        // Restoring is runtime-only: never persist the derived geometry, otherwise a
        // transient canvas could overwrite the stored basis. User edits persist later.
        updatePage()
    }

    private fun applyRuntimePlacement(placement: CrownLayoutSlot.Placement) {
        if (this is GroupButton) {
            setLayoutWidth(placement.w)
            setLayoutHeight(placement.h)
        } else {
            resizeTo(placement.w, placement.h)
            if (stickRadius > 0) {
                val r = placement.radius ?: lentRadius()
                lendRadius(r)
            }
        }
        applySnappedCentralPosition(placement.cx, placement.cy)
    }

    private fun restoreCrownBaselineGeometry(canvasW: Int, canvasH: Int) {
        if (baselineWidth <= 0 || baselineHeight <= 0) return
        if (this is GroupButton) {
            setLayoutWidth(baselineWidth)
            setLayoutHeight(baselineHeight)
        } else {
            resizeTo(baselineWidth, baselineHeight)
            lendRadius(baselineRadius)
        }
        applySnappedCentralPosition(baselineCentralX, baselineCentralY)
        // Keep in-memory anchors aligned with the restored geometry for later rescales.
        recordCrownLayout(
            canvasW, canvasH, baselineCentralX, baselineCentralY,
            baselineWidth, baselineHeight
        )
        updatePage()
    }

    /** The glass of a button that fills the view, with its name, key label, or icon on it. */
    protected fun drawButton(
        canvas: Canvas,
        radius: Int,
        text: String?,
        valueTag: String?,
        textSizePercent: Int,
        lit: Boolean = false,
        keyLabelOverride: String? = null,
    ) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val press = getPressVisualProgress()
        val keyLabel = keyLabelOverride
            ?: valueTag?.takeIf { it.isNotEmpty() && it != DeckKeys.NONE && it != "group" }?.let(elementController::keyName)
        surfaceRenderer.drawButtonSurface(canvas, w, h, displayRadius(radius), density, glassTint, opacity, press, lit)
        surfaceRenderer.drawButtonContent(
            canvas, w, h, density, text, valueTag, crownIconId(), textSizePercent, opacity, press,
            resolvedContentMode(valueTag), keyLabel,
        )
    }

    private val paint = Paint()
    private val rect = RectF()
    private val editOutline = SquirclePath()
    private val sizeBadge = SquirclePath()
    private val editSelectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastLabelWidth = -1
    private var lastLabelHeight = -1
    private var sizeLabel = ""

    @JvmField
    var centralXMax = 0
    @JvmField
    var centralXMin = 0
    @JvmField
    var centralYMax = 0
    @JvmField
    var centralYMin = 0
    @JvmField
    protected var widthMax = 0
    @JvmField
    protected var widthMin = 0
    @JvmField
    protected var heightMax = 0
    @JvmField
    protected var heightMin = 0

    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragStartCentralX = 0
    private var dragStartCentralY = 0
    private var activeResizeCorner = CORNER_NONE
    private var resizeStartWidth = 0
    private var resizeStartHeight = 0
    private var resizeStartCentralX = 0
    private var resizeStartCentralY = 0
    private var editSnapshotBeforeGesture: android.content.ContentValues? = null
    private var tapCandidate = false
    private var editTransformStarted = false
    private var aspectLockedOverride: Boolean? = crownExtraBoolean(CROWN_EXTRA_ASPECT_LOCK)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(4f)

    private val press = PressFade()

    @JvmField
    var editColor = EDIT_COLOR_EDIT
    private var elementSelectedCallBack: ElementSelectedCallBack? = null

    /** Keep control bounds aligned with the full-screen stream and editor displays. */
    @Suppress("DEPRECATION")
    protected fun controlDisplayMetrics(): android.util.DisplayMetrics {
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        return android.util.DisplayMetrics().also { manager.defaultDisplay.getRealMetrics(it) }
    }

    fun getElementCentralX(): Int {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        return layoutParams.leftMargin + layoutParams.width / 2
    }

    fun getElementCentralY(): Int {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        return layoutParams.topMargin + layoutParams.height / 2
    }

    fun getElementWidth(): Int {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        return layoutParams.width
    }

    fun getElementHeight(): Int {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        return layoutParams.height
    }

    open fun setElementCentralX(centralX: Int) {
        var centralX = centralX
        centralX = elementController.editGridHandle(centralX)
        if (centralX > centralXMax) {
            centralX = elementController.editGridHandle(centralXMax)
        }
        innerSetElementCentralX(centralX)
    }

    open fun setElementCentralY(centralY: Int) {
        var centralY = centralY
        centralY = elementController.editGridHandle(centralY)
        if (centralY > centralYMax) {
            centralY = elementController.editGridHandle(centralYMax)
        }
        innerSetElementCentralY(centralY)
    }

    fun applySnappedCentralPosition(centralX: Int, centralY: Int) {
        innerSetElementCentralX(centralX)
        innerSetElementCentralY(centralY)
    }

    private fun innerSetElementCentralX(centralX: Int) {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        if (centralX > centralXMax) {
            layoutParams.leftMargin = centralXMax - layoutParams.width / 2
        } else if (centralX < centralXMin) {
            layoutParams.leftMargin = centralXMin - layoutParams.width / 2
        } else {
            layoutParams.leftMargin = centralX - layoutParams.width / 2
        }
        requestLayout()
    }

    private fun innerSetElementCentralY(centralY: Int) {
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        if (centralY > centralYMax) {
            layoutParams.topMargin = centralYMax - layoutParams.height / 2
        } else if (centralY < centralYMin) {
            layoutParams.topMargin = centralYMin - layoutParams.height / 2
        } else {
            layoutParams.topMargin = centralY - layoutParams.height / 2
        }
        requestLayout()
    }

    open fun setElementWidth(width: Int) {
        setLayoutWidth(width)
    }

    private fun setLayoutWidth(width: Int) {
        val centralPosX = getElementCentralX()
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        if (width > widthMax) {
            layoutParams.width = widthMax
        } else if (width < widthMin) {
            layoutParams.width = widthMin
        } else {
            layoutParams.width = width
        }
        innerSetElementCentralX(centralPosX)
    }

    open fun setElementHeight(height: Int) {
        setLayoutHeight(height)
    }

    private fun setLayoutHeight(height: Int) {
        val centralPosY = getElementCentralY()
        val layoutParams = layoutParams as FrameLayout.LayoutParams
        if (height > heightMax) {
            layoutParams.height = heightMax
        } else if (height < heightMin) {
            layoutParams.height = heightMin
        } else {
            layoutParams.height = height
        }
        innerSetElementCentralY(centralPosY)
    }

    open fun setElementLayer(layer: Int) {
        this.layer = layer
        elementController.adjustLayer(this)
    }

    fun setEditColor(editColor: Int) {
        this.editColor = editColor
    }

    fun setElementSelectedCallBack(elementSelectedCallBack: ElementSelectedCallBack?) {
        this.elementSelectedCallBack = elementSelectedCallBack
    }

    /** Whether it looks pressed, which for a switch is not the same as being on. */
    protected open val held: Boolean get() = isPressed

    protected fun getPressVisualProgress(): Float = press.value

    /** The buttons' light and shadow go beyond their box; drawn on a layer of that size to fade, they would be cut off. */
    override fun hasOverlappingRendering(): Boolean = false

    /** A picture of it elsewhere, drawn along with it. */
    internal var mirror: View? = null

    override fun onDraw(canvas: Canvas) {
        val inUse = elementController.getMode() == ElementController.Mode.Normal
        if (press.step(held && inUse, SystemClock.uptimeMillis())) postInvalidateOnAnimation()
        elementController.overPicture(this) { onElementDraw(canvas) }
        val mode = elementController.getMode()
        mirror?.invalidate()
        if (mode === ElementController.Mode.Edit) {
            val isPrimary = elementController.isSelectedElement(this)
            val isMultiSelected = elementController.isInMultiSelection(this)
            if (isPrimary || isMultiSelected) {
                drawEditSelection(canvas, isPrimary)
            }
        } else if (elementController.isPicked(this)) {
            drawEditSelection(canvas, false)
        }
        super.onDraw(canvas)
    }

    private fun resizeFrameExpand(): Float {
        val density = resources.displayMetrics.density
        val minSide = minOf(width, height).toFloat()
        return maxOf(4f * density, (52f * density - minSide) / 2f).coerceAtMost(6f * density)
    }

    fun hitTestResizeCornerGlobal(globalX: Float, globalY: Float): Int {
        if (!elementController.isSelectedElement(this) || elementController.isMultiSelectMode() ||
            elementController.isStyleBrushArmed() || elementController.isTapToBindMode()) {
            return CORNER_NONE
        }
        val left = getElementCentralX() - width / 2f
        val top = getElementCentralY() - height / 2f
        val x = globalX - left
        val y = globalY - top
        val density = resources.displayMetrics.density
        val minSide = minOf(width, height).toFloat()
        val centerProtect = minOf(16f * density, minSide * 0.24f)
        if (hypot((x - width / 2f).toDouble(), (y - height / 2f).toDouble()) <= centerProtect) {
            return CORNER_NONE
        }
        val expand = resizeFrameExpand()
        val hitRadius = 26f * density
        if (hypot((x + expand).toDouble(), (y + expand).toDouble()) <= hitRadius) return CORNER_TOP_LEFT
        if (hypot((x - width - expand).toDouble(), (y + expand).toDouble()) <= hitRadius) return CORNER_TOP_RIGHT
        if (hypot((x + expand).toDouble(), (y - height - expand).toDouble()) <= hitRadius) return CORNER_BOTTOM_LEFT
        if (hypot((x - width - expand).toDouble(), (y - height - expand).toDouble()) <= hitRadius) return CORNER_BOTTOM_RIGHT
        return CORNER_NONE
    }

    private var overlayRawStartX = 0f
    private var overlayRawStartY = 0f

    fun beginOverlayResize(corner: Int, rawX: Float, rawY: Float) {
        activeResizeCorner = corner
        editTransformStarted = false
        overlayRawStartX = rawX
        overlayRawStartY = rawY
        resizeStartWidth = getElementWidth()
        resizeStartHeight = getElementHeight()
        resizeStartCentralX = getElementCentralX()
        resizeStartCentralY = getElementCentralY()
        editSnapshotBeforeGesture = elementController.captureSnapshot(this)
        editColor = 0xff00f91a.toInt()
        elementController.notifyElementTransformed(this)
        invalidate()
    }

    fun updateOverlayResize(rawX: Float, rawY: Float) {
        if (activeResizeCorner == CORNER_NONE) return
        val dx = rawX - overlayRawStartX
        val dy = rawY - overlayRawStartY
        if (!editTransformStarted && hypot(dx, dy) < touchSlop) return
        editTransformStarted = true
        applyCornerResize(dx, dy)
        updatePage()
        elementController.notifySafeHazard(this)
        elementController.notifyElementTransformed(this)
        invalidate()
    }

    fun finishOverlayResize() {
        if (activeResizeCorner == CORNER_NONE) return
        if (editTransformStarted) {
            save()
            // On a screen of another shape than it was placed on, only this saves the size
            persistCrownLayoutExtras()
            elementController.commitElementChange(this, editSnapshotBeforeGesture)
        }
        editSnapshotBeforeGesture = null
        editTransformStarted = false
        activeResizeCorner = CORNER_NONE
        editColor = EDIT_COLOR_EDIT
        elementController.notifyElementTransformFinished(this)
        invalidate()
    }

    /** The dashed line around a button while the layout is edited or buttons are chosen. */
    protected fun drawEditOutline(canvas: Canvas, at: RectF, radius: Float, paint: Paint) =
        canvas.drawPath(editOutline.of(at.left, at.top, at.right, at.bottom, radius), paint)

    private fun drawEditSelection(canvas: Canvas, isPrimary: Boolean) {
        val density = resources.displayMetrics.density
        val expand = resizeFrameExpand()
        val inHazard = elementController.isElementInSafeHazard(this)
        val accent = when {
            inHazard -> 0xFFFF5252.toInt()
            else -> SELECTION
        }
        val selection = editSelectionPaint
        selection.reset()
        selection.isAntiAlias = true
        selection.style = Paint.Style.STROKE
        selection.strokeWidth = 1.5f * density
        selection.color = accent
        rect.set(-expand, -expand, width + expand, height + expand)
        canvas.drawRoundRect(rect, 4f * density, 4f * density, selection)

        if (isPrimary && !elementController.isMultiSelectMode()) {
            val handleRadius = 6f * density
            val ring = 2f * density
            val corners = arrayOf(
                floatArrayOf(-expand, -expand),
                floatArrayOf(width + expand, -expand),
                floatArrayOf(-expand, height + expand),
                floatArrayOf(width + expand, height + expand)
            )
            for (pt in corners) {
                selection.style = Paint.Style.FILL
                selection.color = accent
                canvas.drawCircle(pt[0], pt[1], handleRadius, selection)
                selection.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(pt[0], pt[1], handleRadius - ring, selection)
            }
        }

        if (isPrimary && activeResizeCorner != CORNER_NONE) {
            selection.reset()
            selection.isAntiAlias = true
            selection.style = Paint.Style.FILL
            selection.textSize = 10f * density
            selection.textAlign = Paint.Align.CENTER
            if (lastLabelWidth != width || lastLabelHeight != height) {
                lastLabelWidth = width
                lastLabelHeight = height
                sizeLabel = "$width × $height"
            }
            val badgeH = 16f * density
            val topY = getElementCentralY() - height / 2f
            val centerY = if (topY >= 40f * density) {
                -badgeH / 2f - 6f * density
            } else {
                height + badgeH / 2f + 6f * density
            }
            val textWidth = selection.measureText(sizeLabel)
            selection.color = 0xD90B0F17.toInt()
            canvas.drawPath(
                sizeBadge.of(
                    width / 2f - textWidth / 2f - 6f * density,
                    centerY - badgeH / 2f,
                    width / 2f + textWidth / 2f + 6f * density,
                    centerY + badgeH / 2f,
                    6f * density
                ),
                selection
            )
            selection.color = 0xFFF2F6FF.toInt()
            val baseline = centerY - (selection.fontMetrics.ascent + selection.fontMetrics.descent) / 2f
            canvas.drawText(sizeLabel, width / 2f, baseline, selection)
        }
    }

    private fun hitTestResizeCorner(x: Float, y: Float): Int {
        if (!elementController.isSelectedElement(this) || elementController.isMultiSelectMode()) {
            return CORNER_NONE
        }
        val density = resources.displayMetrics.density
        val minSide = minOf(width, height).toFloat()
        val centerProtect = maxOf(14f * density, minSide * 0.28f)
        if (hypot((x - width / 2f).toDouble(), (y - height / 2f).toDouble()) <= centerProtect) {
            return CORNER_NONE
        }
        val expand = resizeFrameExpand()
        val out = 4f * density
        val hitRadius = 22f * density
        val tl = Pair(-expand - out, -expand - out)
        val tr = Pair(width + expand + out, -expand - out)
        val bl = Pair(-expand - out, height + expand + out)
        val br = Pair(width + expand + out, height + expand + out)
        if (hypot((x - tl.first).toDouble(), (y - tl.second).toDouble()) <= hitRadius) return CORNER_TOP_LEFT
        if (hypot((x - tr.first).toDouble(), (y - tr.second).toDouble()) <= hitRadius) return CORNER_TOP_RIGHT
        if (hypot((x - bl.first).toDouble(), (y - bl.second).toDouble()) <= hitRadius) return CORNER_BOTTOM_LEFT
        if (hypot((x - br.first).toDouble(), (y - br.second).toDouble()) <= hitRadius) return CORNER_BOTTOM_RIGHT
        return CORNER_NONE
    }

    internal open fun allowsFullCanvasResize(): Boolean = elementType == ELEMENT_TYPE_WHEEL_PAD

    open fun isAspectRatioLockedDefault(): Boolean {
        return elementType == ELEMENT_TYPE_ANALOG_STICK ||
            elementType == ELEMENT_TYPE_DIGITAL_STICK ||
            elementType == ELEMENT_TYPE_DIGITAL_PAD ||
            elementType == ELEMENT_TYPE_INVISIBLE_ANALOG_STICK ||
            elementType == ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK ||
            elementType == ELEMENT_TYPE_WHEEL_PAD
    }

    fun isAspectRatioLocked(): Boolean {
        return aspectLockedOverride ?: isAspectRatioLockedDefault()
    }

    fun setAspectRatioLocked(locked: Boolean) {
        aspectLockedOverride = locked
        setCrownExtra(CROWN_EXTRA_ASPECT_LOCK, locked)
        persistCrownExtras()
    }

    open fun onModeChanged(newMode: ElementController.Mode) {
        tapCandidate = false
        elementController.getHandler().removeCallbacks(longPressRunnable)
        if (newMode != ElementController.Mode.Normal && isPressed) {
            isPressed = false
            press.reset()
        }
    }

    open fun releaseLatchedInput() {
    }

    private fun beginTap(event: MotionEvent) {
        lastRawX = event.rawX
        lastRawY = event.rawY
        tapCandidate = true
    }

    private fun updateTap(dx: Float, dy: Float) {
        if (tapCandidate && hypot(dx, dy) >= touchSlop) {
            tapCandidate = false
            elementController.getHandler().removeCallbacks(longPressRunnable)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (elementController.getMode() !== ElementController.Mode.Normal &&
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            tapCandidate = false
            elementController.getHandler().removeCallbacks(longPressRunnable)
            return true
        }
        if (event.actionIndex != 0) {
            return true
        }
        if (elementController == null) {
            return true
        }

        when (elementController.getMode()) {
            ElementController.Mode.Normal -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    elementController.notifyElementUserActivity()
                    // Moves of this touch arrive as they happen, not batched to the next frame
                    requestUnbufferedDispatch(event)
                }
                elementController.beginElementEvent(this, event.actionMasked)
                try {
                    return onElementTouchEvent(event)
                } finally {
                    elementController.endElementEvent(this, event.actionMasked)
                }
            }
            ElementController.Mode.Edit -> {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        beginTap(event)
                        dragStartCentralX = getElementCentralX()
                        dragStartCentralY = getElementCentralY()
                        resizeStartWidth = getElementWidth()
                        resizeStartHeight = getElementHeight()
                        resizeStartCentralX = dragStartCentralX
                        resizeStartCentralY = dragStartCentralY
                        editTransformStarted = false
                        longPressDetected = false
                        activeResizeCorner = if (elementController.isStyleBrushArmed() ||
                            elementController.isMultiSelectMode() ||
                            elementController.isTapToBindMode()) {
                            CORNER_NONE
                        } else {
                            hitTestResizeCorner(event.x, event.y)
                        }
                        editSnapshotBeforeGesture = elementController.captureSnapshot(this)
                        if (activeResizeCorner != CORNER_NONE) {
                            elementController.notifyElementTransformed(this)
                        }
                        if (activeResizeCorner != CORNER_NONE || !elementController.isDragEditEnabled()) {
                            editColor = 0xff00f91a.toInt()
                        } else {
                            editColor = 0xffece8e1.toInt()
                            elementController.getHandler().removeCallbacks(longPressRunnable)
                            elementController.getHandler().postDelayed(longPressRunnable, DRAG_EDIT_LONG_PRESS_TIMEOUT)
                        }
                        elementController.clearAlignmentGuides()
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val rawDx = event.rawX - lastRawX
                        val rawDy = event.rawY - lastRawY
                        updateTap(rawDx, rawDy)
                        if (!editTransformStarted && hypot(rawDx, rawDy) < touchSlop) return true
                        if (activeResizeCorner != CORNER_NONE) {
                            editTransformStarted = true
                            applyCornerResize(rawDx, rawDy)
                            updatePage()
                            elementController.notifySafeHazard(this)
                            elementController.notifyElementTransformed(this)
                            return true
                        }
                        if (!elementController.isDragEditEnabled() || longPressDetected) {
                            if (!editTransformStarted) {
                                editTransformStarted = true
                                elementController.onBeginElementDrag(this)
                            }
                            if (elementController.isSharedElementDrag()) {
                                elementController.moveMultiSelectionBy(rawDx.roundToInt(), rawDy.roundToInt())
                            } else {
                                val snapResult = elementController.snapElementPosition(
                                    this,
                                    dragStartCentralX + rawDx.roundToInt(),
                                    dragStartCentralY + rawDy.roundToInt()
                                )
                                applySnappedCentralPosition(snapResult.centralX, snapResult.centralY)
                                updatePage()
                                elementController.notifySafeHazard(this)
                                elementController.notifyElementTransformed(this)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            updateTap(event.rawX - lastRawX, event.rawY - lastRawY)
                        }
                        elementController.getHandler().removeCallbacks(longPressRunnable)
                        elementController.clearAlignmentGuides()
                        editColor = EDIT_COLOR_EDIT
                        invalidate()
                        if (editTransformStarted) {
                            if (elementController.isSharedElementDrag()) {
                                elementController.saveMultiSelection()
                            } else {
                                save()
                                // Keep the anchor baseline in sync with the edited geometry.
                                persistCrownLayoutExtras()
                                elementController.commitElementChange(this, editSnapshotBeforeGesture)
                            }
                            elementController.notifyElementTransformFinished(this)
                        } else if (activeResizeCorner != CORNER_NONE) {
                            elementController.notifyElementTransformFinished(this)
                        } else if (event.actionMasked == MotionEvent.ACTION_UP && tapCandidate) {
                            elementController.handleElementTapInEditMode(this)
                        }
                        tapCandidate = false
                        editTransformStarted = false
                        activeResizeCorner = CORNER_NONE
                        editSnapshotBeforeGesture = null
                        return true
                    }
                }
                return true
            }
            ElementController.Mode.Select -> {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> beginTap(event)
                    MotionEvent.ACTION_MOVE -> updateTap(event.rawX - lastRawX, event.rawY - lastRawY)
                    MotionEvent.ACTION_CANCEL -> tapCandidate = false
                    MotionEvent.ACTION_UP -> {
                        updateTap(event.rawX - lastRawX, event.rawY - lastRawY)
                        val tapped = tapCandidate
                        tapCandidate = false
                        if (tapped) elementSelectedCallBack?.elementSelected(this)
                    }
                }
                return true
            }
        }
    }

    private fun applyCornerResize(rawDx: Float, rawDy: Float) {
        val signX = if (activeResizeCorner == CORNER_TOP_LEFT || activeResizeCorner == CORNER_BOTTOM_LEFT) -1 else 1
        val signY = if (activeResizeCorner == CORNER_TOP_LEFT || activeResizeCorner == CORNER_TOP_RIGHT) -1 else 1
        val deltaW = (rawDx * signX).roundToInt()
        val deltaH = (rawDy * signY).roundToInt()
        val density = resources.displayMetrics.density
        val minW = widthRange.first
        val minH = heightRange.first
        val maxW = if (allowsFullCanvasResize()) widthMax
        else minOf(widthMax, (260f * density).roundToInt()).coerceAtLeast(minW)
        val maxH = if (allowsFullCanvasResize()) heightMax
        else minOf(heightMax, (260f * density).roundToInt()).coerceAtLeast(minH)

        var targetW = (resizeStartWidth + deltaW).coerceIn(minW, maxW)
        var targetH = (resizeStartHeight + deltaH).coerceIn(minH, maxH)
        if (isAspectRatioLocked() && resizeStartWidth > 0 && resizeStartHeight > 0) {
            val ratio = resizeStartHeight.toFloat() / resizeStartWidth.toFloat()
            if (abs(deltaW) >= abs(deltaH)) {
                targetH = (targetW * ratio).roundToInt().coerceIn(minH, maxH)
                targetW = (targetH / ratio).roundToInt().coerceIn(minW, maxW)
            } else {
                targetW = (targetH / ratio).roundToInt().coerceIn(minW, maxW)
                targetH = (targetW * ratio).roundToInt().coerceIn(minH, maxH)
            }
        } else if (abs(targetW - targetH) <= (4f * density).roundToInt()) {
            val side = (targetW + targetH) / 2
            targetW = side.coerceIn(minW, maxW)
            targetH = side.coerceIn(minH, maxH)
        }

        setElementWidth(targetW)
        setElementHeight(targetH)
        onCornerResized(getElementWidth(), getElementHeight())

        val width = getElementWidth()
        val height = getElementHeight()
        val left = resizeStartCentralX - resizeStartWidth / 2
        val top = resizeStartCentralY - resizeStartHeight / 2
        val newLeft = if (signX < 0) left + resizeStartWidth - width else left
        val newTop = if (signY < 0) top + resizeStartHeight - height else top
        applySnappedCentralPosition(newLeft + width / 2, newTop + height / 2)
    }

    fun getMaxWidthLimit(): Int = widthMax

    /** A finger still hits this. A button that is smaller already, as some of the templates' are, stays so until its size is changed. */
    // On the real screen: a phone drawn smaller (UiScale) still keeps its game buttons this big
    private val leastSide get() = (36f * com.limelight.ui.UiScale.realDensity(context)).roundToInt()

    /** What the corners, the sliders and a number typed in can make of it. */
    val widthRange: IntRange get() = maxOf(widthMin, leastSide).coerceAtMost(widthMax)..widthMax
    val heightRange: IntRange get() = maxOf(heightMin, leastSide).coerceAtMost(heightMax)..heightMax

    /** The least width [resizeFromWidth] goes to: with the ratio kept, the height may be there first. */
    open fun leastWidth(startWidth: Int, startHeight: Int): Int {
        if (!isAspectRatioLocked() || startWidth <= 0 || startHeight <= 0) return widthRange.first
        return maxOf(widthRange.first, kotlin.math.ceil(heightRange.first.toDouble() * startWidth / startHeight).toInt())
    }

    open fun getSliderWidthLimit(startWidth: Int, startHeight: Int): Int {
        if (!isAspectRatioLocked() || startWidth <= 0 || startHeight <= 0) return widthMax
        return minOf(widthMax, (heightMax.toLong() * startWidth / startHeight).toInt())
    }

    fun resizeFromWidth(targetWidth: Int, startWidth: Int, startHeight: Int) {
        if (!isAspectRatioLocked() || startWidth <= 0 || startHeight <= 0) {
            resizeTo(targetWidth.coerceAtLeast(widthRange.first), startHeight)
            return
        }
        val ratio = startHeight.toDouble() / startWidth
        val maxWidth = getSliderWidthLimit(startWidth, startHeight)
        val minWidth = leastWidth(startWidth, startHeight)
        if (maxWidth < minWidth) return
        val width = targetWidth.coerceIn(minWidth, maxWidth)
        resizeTo(width, (width * ratio).roundToInt())
    }

    /** Larger or smaller in its shape, until one side is as short as it can be made. */
    fun scaleBy(factor: Float) {
        val w = getElementWidth()
        val h = getElementHeight()
        if (w <= 0 || h <= 0) return
        val f = if (factor >= 1f) factor
            else maxOf(factor, widthRange.first.toFloat() / w, heightRange.first.toFloat() / h).coerceAtMost(1f)
        resizeTo((w * f).roundToInt(), (h * f).roundToInt())
    }

    /** Also brings back what was saved, so it does not mind how small that is. */
    fun resizeTo(targetWidth: Int, targetHeight: Int) {
        val maxW = widthMax.coerceAtLeast(widthMin.coerceAtLeast(36))
        val maxH = heightMax.coerceAtLeast(heightMin.coerceAtLeast(36))
        val clampedW = targetWidth.coerceIn(widthMin.coerceAtLeast(36), maxW)
        val clampedH = targetHeight.coerceIn(heightMin.coerceAtLeast(36), maxH)
        setElementWidth(clampedW)
        setElementHeight(clampedH)
        onCornerResized(getElementWidth(), getElementHeight())
        updatePage()
    }

    protected open fun onCornerResized(newWidth: Int, newHeight: Int) {
    }

    open fun getCrownStyle(): CrownElementStyle = CrownElementStyle(glassTint, glassOpacity)

    /** Until [save]. */
    open fun applyCrownStyle(style: CrownElementStyle) {
        // This button only: a group doesn't pass on what it is given here
        glassTint = style.glassTint
        glassOpacity = style.glassOpacity
        setCrownExtra(CROWN_EXTRA_GLASS_TINT, glassTint.takeIf { it != 0 })
        setCrownExtra(CROWN_EXTRA_GLASS_OPACITY, glassOpacity)
        invalidate()
        updatePage()
    }

    open fun setRoundedPreset(preset: Int) {
        // 0 = sharp, 1 = soft pill/rounded, 2 = full round
    }

    open fun bindPrimaryKey(valueTag: String, label: String) {}

    open fun supportsPrimaryKeyBinding(): Boolean = false

    open fun getPrimaryKeyValue(): String? = null

    private var inspector: Inspector? = null

    /** Its settings, if they were ever opened. */
    internal val openedInspector: Inspector? get() = inspector

    internal fun settings(): Inspector = inspector ?: Inspector(context, elementController, this).also { inspector = it }

    internal fun forgetSettings() { inspector = null }

    /** What kind of button it is, for the head of its settings. */
    internal open fun kind(): Inspector.Kind = Inspector.Kind(R.string.deck_add_button, R.drawable.gl_ic_key)

    /** Puts its settings on the page. */
    internal open fun Inspector.describe() {}

    /** Its settings can have parts with the page to themselves, by number ([Inspector.open]). */
    internal open fun hasPart(part: Int): Boolean = false

    internal open fun partTitle(part: Int): CharSequence = ""

    internal open fun Inspector.describePart(part: Int) {}

    /** Buttons that change along with this one. */
    internal open fun followers(): Collection<Element> = emptyList()

    /** A change to its settings begins, to end with [save]. */
    internal open fun beginEdit() {}

    /** Where its middle can go. */
    internal open val rangeX: IntRange get() = centralXMin..centralXMax
    internal open val rangeY: IntRange get() = centralYMin..centralYMax

    /** Delete was pressed. */
    open fun askToDelete() = elementController.deleteElementWithHistory(this)

    /** Something about it changed; its settings, if they are open, show it. */
    open fun updatePage() {
        inspector?.sync()
    }

    abstract fun save()

    abstract fun onElementDraw(canvas: Canvas)

    abstract fun onElementTouchEvent(event: MotionEvent): Boolean

    protected fun getPercent(value: Float, percent: Float): Float {
        return value / 100 * percent
    }
}
