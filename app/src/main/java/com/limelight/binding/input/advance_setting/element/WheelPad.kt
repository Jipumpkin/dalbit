/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//轮盘按键
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View


import com.google.gson.Gson
import com.google.gson.JsonObject
import com.limelight.R

import java.util.ArrayList

class WheelPad(attributesMap: Map<String, Any>,
               controller: ElementController,
               context: Context) : Element(attributesMap, controller, context) {
    companion object {
        private const val EXTRA_SEGMENT_ALIGNMENT = "segmentAlignment"
        private const val SEGMENT_ALIGNMENT_CENTER = "center"
        private const val SEGMENT_ALIGNMENT_EDGE = "edge"
        private const val EXTRA_WHEEL_DIAMETER = "wheelDiameter"
        private const val EXTRA_TRIGGER_DIAMETER = "triggerDiameter"
        private const val EXTRA_SEGMENT_NAMES = "segmentNames"

        private const val WHEEL_MIN_DIAMETER = 150
        private const val TRIGGER_MIN_DIAMETER = 60
        private const val TRIGGER_MAX_DIAMETER = 300
        private const val GLASS_SEGMENT_GAP_DEG = 1.6f
        private const val MOST_SEGMENTS = 16
        private const val GROUPS = 100
        private const val GROUP_KEY = "gb"
        private const val NO_KEY = "null"

        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_WHEEL_PAD)
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE, "k51,k32,k47,k29,k45,k33,k46,k31")
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 400)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 400)
            contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "")
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 40)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 250)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 250)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            contentValues.put(COLUMN_INT_ELEMENT_NORMAL_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultNormalColor)
            contentValues.put(COLUMN_INT_ELEMENT_PRESSED_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultPressedColor)
            contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, 0x88111622.toInt())
            contentValues.put(COLUMN_INT_ELEMENT_MODE, 8)
            contentValues.put(COLUMN_INT_ELEMENT_SENSE, 30)
            contentValues.put(COLUMN_INT_ELEMENT_FLAG1, 1)

            val extraAttrs = JsonObject()
            extraAttrs.addProperty("normalTextColor", 0xFFFFFFFFL.toInt())
            extraAttrs.addProperty("pressedTextColor", 0xFFFFFFFFL.toInt())
            extraAttrs.addProperty("centerTextColor", 0xFFFFFFFFL.toInt())
            extraAttrs.addProperty("textSizePercent", 35)
            extraAttrs.addProperty("centerTextSizePercent", 60)
            extraAttrs.addProperty("triggerTextSizePercent", 40)
            extraAttrs.addProperty("previewGroupChildren", true)
            extraAttrs.addProperty(EXTRA_SEGMENT_ALIGNMENT, SEGMENT_ALIGNMENT_CENTER)
            extraAttrs.addProperty(EXTRA_WHEEL_DIAMETER, 400)
            extraAttrs.addProperty(EXTRA_TRIGGER_DIAMETER, 130)
            contentValues.put("extra_attributes", Gson().toJson(extraAttrs))

            return contentValues
        }
    }

    private var diameter: Int              // 轮盘自身直径
    private var triggerDiameter: Int = 0   // 屏幕中心弹出模式下触发按钮的独立直径（也作为 View 尺寸）
    private var segmentCount: Int
    private var innerRadiusPercent: Int
    private var isPopupMode: Boolean
    private var centerText: String
    private var segmentValues: MutableList<String>
    private var segmentNames: MutableList<String>
    private var thick: Int
    private var textSizePercent: Int = 0
    private var centerTextSizePercent: Int = 0
    private var triggerTextSizePercent: Int = 0

    private var screenWidth: Int
    private var screenHeight: Int

    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintCenterText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintSlice = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintLine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintAccentArc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintPointer = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textMeasurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val tempFontMetrics = Paint.FontMetrics()

    private val rect = RectF()
    private val tempOuterRect = RectF()
    private val tempInnerRect = RectF()
    private val segmentPath = Path()
    private val pointerPath = Path()

    private val openerPress = PressFade()

    // 动画过渡状态
    private var popupAnimProgress = 1.0f
    private var segPopProgress = FloatArray(16)
    private var lastPointerAngleDeg = -90f
    private var lastAnimTimestamp = 0L

    private var activeIndex = -1
    private var lastActiveIndex = -1
    private val heldHandlers = ArrayList<ElementController.SendEventHandler>()
    private var isWheelActive = false
    private var popupAtScreenCenter: Boolean
    private var previewGroupChildren = false
    private var alignSegmentEdge = false
    private var hoveredGroupButton: GroupButton? = null

    init {

        val displayMetrics = controlDisplayMetrics()
        this.screenWidth = displayMetrics.widthPixels
        this.screenHeight = displayMetrics.heightPixels

        centralXMax = displayMetrics.widthPixels
        centralXMin = 0
        centralYMax = displayMetrics.heightPixels
        centralYMin = 0
        widthMax = displayMetrics.widthPixels
        widthMin = TRIGGER_MIN_DIAMETER
        heightMax = displayMetrics.heightPixels
        heightMin = TRIGGER_MIN_DIAMETER

        paintText.setColor(0xFFFFFFFF.toInt())
        paintText.textSize = 30f
        paintText.textAlign = Paint.Align.CENTER
        paintEdit.style = Paint.Style.STROKE
        paintEdit.strokeWidth = EDIT_OUTLINE_WIDTH_DP * resources.displayMetrics.density
        paintEdit.pathEffect = DashPathEffect(FloatArray(2) { EDIT_OUTLINE_DASH_DP * resources.displayMetrics.density }, 0f)
        paintCenterText.setColor(0xFFFFFFFF.toInt())
        paintCenterText.textSize = 60f
        paintCenterText.textAlign = Paint.Align.CENTER
        paintCenterText.isFakeBoldText = true

        paintSlice.style = Paint.Style.FILL
        paintLine.style = Paint.Style.STROKE
        paintAccentArc.style = Paint.Style.STROKE
        paintAccentArc.strokeCap = Paint.Cap.ROUND
        paintPointer.style = Paint.Style.FILL

        // 历史数据里 width 就是轮盘直径；新数据在中心弹出模式下 width 只是触发按钮直径，
        // 真正的轮盘直径由 extra_attributes.wheelDiameter 保存。
        val savedViewWidth = (attributesMap.get(COLUMN_INT_ELEMENT_WIDTH) as Long).toInt()
        this.diameter = clampWheelDiameter(savedViewWidth)

        val textObj = attributesMap.get(COLUMN_STRING_ELEMENT_TEXT)
        this.centerText = if (textObj != null) textObj as String else ""
        this.isPopupMode = !this.centerText.isEmpty()

        thick = (attributesMap.get(COLUMN_INT_ELEMENT_THICK) as Long).toInt()
        segmentCount = Math.max(2, (attributesMap.get(COLUMN_INT_ELEMENT_MODE) as Long).toInt())
        innerRadiusPercent = (attributesMap.get(COLUMN_INT_ELEMENT_SENSE) as Long).toInt()

        val popupFlagObj = attributesMap.get(COLUMN_INT_ELEMENT_FLAG1)
        this.popupAtScreenCenter = popupFlagObj == null || (popupFlagObj as Long).toInt() == 1

        this.triggerDiameter = 0
        var segmentNamesFromExtra: List<String>? = null

        if (attributesMap.containsKey("extra_attributes")) {
            val extraAttrsJsonString = attributesMap.get("extra_attributes") as String?
            if (extraAttrsJsonString != null && !extraAttrsJsonString.isEmpty()) {
                try {
                    val extraAttrs = Gson().fromJson(extraAttrsJsonString, JsonObject::class.java)

                    this.textSizePercent = if (extraAttrs.has("textSizePercent"))
                        extraAttrs.get("textSizePercent").asInt else 35
                    this.centerTextSizePercent = if (extraAttrs.has("centerTextSizePercent"))
                        extraAttrs.get("centerTextSizePercent").asInt else 60
                    this.triggerTextSizePercent = if (extraAttrs.has("triggerTextSizePercent"))
                        extraAttrs.get("triggerTextSizePercent").asInt else 40
                    this.previewGroupChildren = !extraAttrs.has("previewGroupChildren") ||
                        extraAttrs.get("previewGroupChildren").asBoolean
                    this.alignSegmentEdge = extraAttrs.has(EXTRA_SEGMENT_ALIGNMENT) &&
                        SEGMENT_ALIGNMENT_EDGE == extraAttrs.get(EXTRA_SEGMENT_ALIGNMENT).asString

                    if (extraAttrs.has(EXTRA_WHEEL_DIAMETER)) {
                        this.diameter = clampWheelDiameter(extraAttrs.get(EXTRA_WHEEL_DIAMETER).asInt)
                    }
                    if (extraAttrs.has(EXTRA_TRIGGER_DIAMETER)) {
                        this.triggerDiameter = clampTriggerDiameter(extraAttrs.get(EXTRA_TRIGGER_DIAMETER).asInt)
                    }
                    segmentNamesFromExtra = if (extraAttrs.has(EXTRA_SEGMENT_NAMES) &&
                        extraAttrs.get(EXTRA_SEGMENT_NAMES).isJsonArray) {
                        extraAttrs.getAsJsonArray(EXTRA_SEGMENT_NAMES).map {
                            if (it.isJsonNull) "" else it.asString
                        }
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    initializeDefaultFontAttributes()
                }
            } else {
                initializeDefaultFontAttributes()
            }
        } else {
            initializeDefaultFontAttributes()
        }

        if (this.triggerDiameter <= 0) {
            this.triggerDiameter = computeDefaultTriggerDiameter()
        }

        val valuesString = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE) as String?
        val bindings = WheelPadBindings.load(valuesString, segmentNamesFromExtra, segmentCount)
        segmentValues = bindings.values
        segmentNames = bindings.names

        ensureSegPopCapacity(segmentCount)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 构造阶段还没有 LayoutParams，尺寸同步必须等 View 真正挂载后再做。
        syncViewSizeForCurrentMode()
    }

    private fun initializeDefaultFontAttributes() {
        this.textSizePercent = 35
        this.centerTextSizePercent = 60
        this.triggerTextSizePercent = 40
        this.previewGroupChildren = true
        this.alignSegmentEdge = false
    }

    private fun clampWheelDiameter(size: Int): Int {
        val max = Math.min(widthMax, heightMax)
        return Math.max(WHEEL_MIN_DIAMETER, Math.min(max, size))
    }

    private fun clampTriggerDiameter(size: Int): Int {
        val max = Math.min(TRIGGER_MAX_DIAMETER, Math.min(widthMax, heightMax))
        return Math.max(TRIGGER_MIN_DIAMETER, Math.min(max, size))
    }

    private fun computeDefaultTriggerDiameter(): Int {
        val outerR = Math.max(20f, (this.diameter / 2.0f) - this.thick)
        val innerR = outerR * (this.innerRadiusPercent / 100.0f)
        val visualRadius = innerR + Math.max(5f, this.thick.toFloat())
        return clampTriggerDiameter(Math.round(visualRadius * 2.0f))
    }

    private fun getExpectedViewSize(): Int {
        if (isPopupMode && popupAtScreenCenter) {
            return clampTriggerDiameter(this.triggerDiameter)
        }
        return clampWheelDiameter(this.diameter)
    }

    private fun syncViewSizeForCurrentMode() {
        val lp = layoutParams ?: return
        val targetSize = getExpectedViewSize()
        if (lp.width != targetSize || lp.height != targetSize) {
            setElementWidth(targetSize)
            setElementHeight(targetSize)
        }
    }

    private fun getWheelFillOuterRadius(): Float {
        val wheelRadius = this.diameter / 2.0f
        val popReserve = Math.min(12f, wheelRadius * 0.055f)
        return Math.max(0f, wheelRadius - popReserve - thick)
    }

    private fun getWheelInnerRadiusPx(): Float {
        return getWheelFillOuterRadius() * (innerRadiusPercent / 100.0f)
    }

    private fun shouldDrawCentralPreview(): Boolean = when (elementController.getMode()) {
        ElementController.Mode.Normal -> isWheelActive
        ElementController.Mode.Edit -> elementController.isSelectedElement(this)
        else -> false
    }

    private fun getTriggerRadius(): Float {
        if (isPopupMode && popupAtScreenCenter) {
            val inset = Math.max(4f, thick * 0.4f)
            val viewSize = if (width > 0) width.toFloat() else getExpectedViewSize().toFloat()
            return Math.max(10f, (viewSize / 2.0f) - inset)
        }
        return Math.max(10f, getWheelInnerRadiusPx())
    }

    private fun ensureSegPopCapacity(count: Int) {
        if (segPopProgress.size < count) {
            segPopProgress = segPopProgress.copyOf(Math.max(count, segPopProgress.size * 2))
        }
    }

    private fun invalidateWheel() {
        invalidate()
        // 中心弹出模式下轮盘绘制在 View 边界之外，只重绘自身不会刷新屏幕中心区域。
        (parent as? View)?.invalidate()
    }

    fun isBeingEdited(): Boolean {
        return openedInspector?.page === elementController.currentEditingPage
    }

    private fun getHandlersForValueNow(value: String?): List<ElementController.SendEventHandler> {
        val handlers = ArrayList<ElementController.SendEventHandler>()
        if (value == null || value.isEmpty() || value == "null") {
            return handlers
        }

        val keyValues = value.split("+")
        for (singleKeyValue in keyValues) {
            val handler = elementController.getSendEventHandler(singleKeyValue.trim())
            if (handler != null) {
                handlers.add(handler)
            }
        }
        return handlers
    }

    override fun onElementDraw(canvas: Canvas) {
        val currentMode = elementController.getMode()
        val isTheOneBeingEdited = isBeingEdited()

        if (isPopupMode && popupAtScreenCenter) {
            drawInactivePopupCenter(canvas)
            if (shouldDrawCentralPreview()) {
                canvas.save()
                val translateX = screenWidth / 2.0f - getElementCentralX()
                val translateY = screenHeight / 2.0f - getElementCentralY()
                canvas.translate(translateX, translateY)
                drawFullWheel(canvas)

                if (previewGroupChildren) {
                    drawHoveredGroupButtonChildren(canvas, translateX, translateY)
                }

                canvas.restore()
            }
        } else {
            val shouldDrawTriggerInsteadOfFullWheel = isPopupMode && !popupAtScreenCenter &&
                currentMode === ElementController.Mode.Normal && !isWheelActive
            if (shouldDrawTriggerInsteadOfFullWheel) {
                drawInactivePopupCenter(canvas)
            } else {
                drawFullWheel(canvas)
                val isActiveOnSitePopup = isPopupMode && !popupAtScreenCenter &&
                    currentMode === ElementController.Mode.Normal && isWheelActive
                if (previewGroupChildren && isActiveOnSitePopup) {
                    drawHoveredGroupButtonChildren(canvas, 0f, 0f)
                }
            }
        }

        if (currentMode === ElementController.Mode.Select ||
            (currentMode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val inset = 1.5f * resources.displayMetrics.density
            rect.left = inset
            rect.top = inset
            rect.right = width - inset
            rect.bottom = height - inset
            paintEdit.setColor(if (currentMode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor)
            val corner = minOf(width, height) * 0.5f
            drawEditOutline(canvas, rect, corner, paintEdit)
        }
    }

    private fun drawHoveredGroupButtonChildren(canvas: Canvas, wheelTranslateX: Float, wheelTranslateY: Float) {
        if (hoveredGroupButton == null) {
            return
        }

        val childIds = hoveredGroupButton!!.getChildIds()
        if (childIds.isEmpty()) {
            return
        }

        for (childId in childIds) {
            val child = elementController.findElementById(childId)
            if (child != null) {
                canvas.save()
                val childDrawX = child.left - (this@WheelPad.left + wheelTranslateX)
                val childDrawY = child.top - (this@WheelPad.top + wheelTranslateY)
                canvas.translate(childDrawX, childDrawY)
                child.onElementDraw(canvas)
                canvas.restore()
            }
        }
    }

    private fun drawInactivePopupCenter(canvas: Canvas) {
        val centerX = width / 2.0f
        val centerY = height / 2.0f
        val triggerRadius = getTriggerRadius()

        val density = resources.displayMetrics.density
        val triggerSize = triggerRadius * 2f
        val triggerSave = canvas.save()
        canvas.translate(centerX - triggerRadius, centerY - triggerRadius)
        // On this spot the wheel comes out of it; in the middle of the screen the opener stays and shows it is held
        val inUse = elementController.getMode() === ElementController.Mode.Normal
        if (openerPress.step(inUse && (isPressed || isWheelActive), SystemClock.uptimeMillis())) postInvalidateOnAnimation()
        val press = openerPress.value
        surfaceRenderer.drawButtonSurface(canvas, triggerSize, triggerSize, triggerRadius, density, glassTint, opacity, press)
        canvas.restoreToCount(triggerSave)

        paintCenterText.setColor(surfaceRenderer.inkColor(press, opacity))
        val triggerTextSize = (triggerRadius * 2f) * (this.triggerTextSizePercent / 100.0f)
        paintCenterText.setShadowLayer(Math.max(2f, thick * 0.35f), 0f, 1.5f, surfaceRenderer.shadeColor(0x99, press, opacity))
        drawFittedCenterText(canvas, centerText, centerX, centerY, triggerRadius, triggerTextSize, paintCenterText)
    }

    private fun drawFullWheel(canvas: Canvas) {
        val currentMode = elementController.getMode()
        val centerX = width / 2.0f
        val centerY = height / 2.0f

        // 轮盘尺寸始终由 this.diameter 决定（与 View 触发尺寸彻底解耦）
        val wheelRadius = this.diameter / 2.0f
        val popOutMax = Math.min(12f, wheelRadius * 0.055f)
        val fillOuterRadius = Math.max(0f, wheelRadius - popOutMax - thick)
        val fillInnerRadius = fillOuterRadius * (innerRadiusPercent / 100.0f)

        // 平滑过渡动画
        val now = SystemClock.uptimeMillis()
        val dt = if (lastAnimTimestamp == 0L) 16f
                 else Math.min(32f, Math.max(1f, (now - lastAnimTimestamp).toFloat()))
        lastAnimTimestamp = now
        val step = Math.min(1f, dt * 0.022f)

        var needNextFrame = false
        val isEditPreview = currentMode === ElementController.Mode.Edit && isBeingEdited()
        val targetPopup = if (isEditPreview || !isPopupMode || isWheelActive) 1f else 0f
        if (isEditPreview) {
            popupAnimProgress = 1f
        } else if (Math.abs(targetPopup - popupAnimProgress) > 0.01f) {
            popupAnimProgress += (targetPopup - popupAnimProgress) * Math.min(1f, step * 1.4f)
            needNextFrame = true
        } else {
            popupAnimProgress = targetPopup
        }

        for (i in 0 until segmentCount) {
            val targetPop = if (i == activeIndex) 1f else 0f
            if (isEditPreview) {
                segPopProgress[i] = targetPop
            } else if (Math.abs(targetPop - segPopProgress[i]) > 0.01f) {
                segPopProgress[i] += (targetPop - segPopProgress[i]) * Math.min(1f, step * 1.6f)
                needNextFrame = true
            } else {
                segPopProgress[i] = targetPop
            }
        }

        canvas.save()
        val scale = 0.86f + 0.14f * popupAnimProgress
        canvas.scale(scale, scale, centerX, centerY)

        val sweepAngle = WheelPadGeometry.sweepAngleDegrees(segmentCount)
        val halfGap = GLASS_SEGMENT_GAP_DEG / 2.0f
        val drawSweep = Math.max(1f, sweepAngle - halfGap * 2f)
        val density = resources.displayMetrics.density

        // One plate of glass for the whole wheel, the slices parted by thin lines
        surfaceRenderer.drawStickBase(canvas, centerX, centerY, fillOuterRadius, density, glassTint, opacity)
        val innerDiscR = Math.max(0f, fillInnerRadius - 1.5f)

        // The chosen slice gets as light as a pressed button, and the others darker, as on a white scene the light alone is easily missed
        var most = 0f
        for (i in 0 until segmentCount) most = Math.max(most, segPopProgress[i])
        for (i in 0 until segmentCount) {
            val chosen = segPopProgress[i]
            if (most <= 0f) break
            buildAnnularSectorPath(segmentPath, centerX, centerY, innerDiscR, fillOuterRadius,
                WheelPadGeometry.segmentStartAngleDegrees(i, segmentCount, alignSegmentEdge), sweepAngle)
            paintSlice.color = Color.argb((255 * DeckGlass.NOT_CHOSEN * (most - chosen) * opacity).toInt(), 0, 0, 0)
            if (chosen < most) canvas.drawPath(segmentPath, paintSlice)
            paintSlice.color = whiteOf(DeckGlass.HELD * chosen)
            if (chosen > 0f) canvas.drawPath(segmentPath, paintSlice)
        }

        paintLine.strokeWidth = Math.max(1f, density)
        paintLine.color = whiteOf(0.15f)
        for (i in 0 until segmentCount) {
            val angle = Math.toRadians(WheelPadGeometry.segmentStartAngleDegrees(i, segmentCount, alignSegmentEdge).toDouble())
            val dx = Math.cos(angle).toFloat()
            val dy = Math.sin(angle).toFloat()
            canvas.drawLine(centerX + dx * innerDiscR, centerY + dy * innerDiscR,
                centerX + dx * fillOuterRadius, centerY + dy * fillOuterRadius, paintLine)
        }
        if (innerDiscR > 0f) canvas.drawCircle(centerX, centerY, innerDiscR, paintLine)
        // And as with a button there is more light along its edge: bands that all begin there, each narrower and on top of the last
        for (i in 0 until segmentCount) {
            if (segPopProgress[i] <= 0f) continue
            val start = WheelPadGeometry.segmentStartAngleDegrees(i, segmentCount, alignSegmentEdge)
            var have = 0f
            for (wide in DeckGlass.HELD_RIM_WIDE downTo 1) {
                val want = DeckGlass.heldRim(wide - 0.5f)
                val half = wide * density / 2f
                // Where its two sides are that far apart, if it begins in the very middle
                val inner = Math.max(innerDiscR + half, half / Math.sin(Math.toRadians(sweepAngle / 2.0)).toFloat())
                if (fillOuterRadius - half <= inner) continue
                buildAnnularSectorPath(segmentPath, centerX, centerY, inner, fillOuterRadius - half, start, sweepAngle, half)
                paintLine.strokeWidth = wide * density
                paintLine.color = whiteOf((1f - (1f - want) / (1f - have)) * segPopProgress[i])
                canvas.drawPath(segmentPath, paintLine)
                have = want
            }
        }

        // 3. 中心随动方向指针
        if (activeIndex != -1 && innerDiscR > 14f) {
            drawCenterDirectionPointer(canvas, centerX, centerY, innerDiscR, lastPointerAngleDeg)
        }

        // 4. 分区文字（1~2 行智能自适应，按扇区真实径向空间限宽）
        val ringThickness = fillOuterRadius - fillInnerRadius
        val baseSegmentTextSize = ringThickness * (this.textSizePercent / 100.0f)

        for (i in 0 until segmentCount) {
            if (i >= segmentValues.size) continue
            val pop = segPopProgress[i]
            val startAngle = WheelPadGeometry.segmentStartAngleDegrees(i, segmentCount, alignSegmentEdge) + halfGap
            val textAngle = WheelPadGeometry.segmentStartAngleDegrees(i, segmentCount, alignSegmentEdge) + sweepAngle / 2.0f

            val displayName = if (i < segmentNames.size && segmentNames[i].isNotEmpty()) {
                segmentNames[i]
            } else {
                getDisplayStringForValue(segmentValues[i])
            }

            paintText.color = surfaceRenderer.inkColor(pop, opacity)
            paintText.setShadowLayer(3f, 0f, 1.5f, surfaceRenderer.shadeColor(0xAA, pop, opacity))
            paintText.isFakeBoldText = (i == activeIndex)

            val drawInnerR = fillInnerRadius + 1.5f
            val drawOuterR = fillOuterRadius.coerceAtLeast(drawInnerR + 1f)
            // 内边距随可绘环带厚度缩放，极薄环不会被固定 2.5px 挤没
            val radialInset = minOf(2.5f, (drawOuterR - drawInnerR) * 0.12f)
            val segInnerR = drawInnerR + radialInset
            val segOuterR = (drawOuterR - radialInset).coerceAtLeast(segInnerR + 0.5f)
            // 放到环带中线，内外两侧留白对称
            val textRadius = fillInnerRadius + ringThickness * 0.50f
            val maxHeight = ((segOuterR - segInnerR) * 0.90f).coerceAtLeast(2f)

            val textRad = Math.toRadians(textAngle.toDouble())
            val tx = (textRadius * Math.cos(textRad)).toFloat()
            val ty = (textRadius * Math.sin(textRad)).toFloat()

            drawAdaptiveSectorText(
                canvas, displayName, centerX, centerY, tx, ty,
                segInnerR, segOuterR, drawInnerR, drawOuterR,
                startAngle, drawSweep, baseSegmentTextSize, maxHeight
            )
        }

        // 5. 中心预览文字
        val showCenterTextInNormalMode = isPopupMode && activeIndex != -1 &&
            currentMode === ElementController.Mode.Normal
        if (showCenterTextInNormalMode || isEditPreview) {
            val displayName: String
            if (showCenterTextInNormalMode && activeIndex < segmentValues.size) {
                if (activeIndex < segmentNames.size && segmentNames[activeIndex].isNotEmpty()) {
                    displayName = segmentNames[activeIndex]
                } else {
                    displayName = getDisplayStringForValue(segmentValues[activeIndex])
                }
            } else {
                displayName = context.getString(R.string.crown_preview)
            }

            paintCenterText.setColor(surfaceRenderer.inkColor(0f, opacity))
            val centerTextSize = fillInnerRadius * 2f * (this.centerTextSizePercent / 100.0f)
            paintCenterText.setShadowLayer(Math.max(2f, centerTextSize * 0.06f), 0f,
                Math.max(1f, centerTextSize * 0.04f), surfaceRenderer.shadeColor(0x99, 0f, opacity))
            drawFittedCenterText(canvas, displayName, centerX, centerY, innerDiscR, centerTextSize, paintCenterText)
        }

        canvas.restore()

        if (needNextFrame) {
            postOnAnimation { invalidateWheel() }
        }
    }

    private fun whiteOf(part: Float) = Color.argb((255 * part * opacity).toInt(), 255, 255, 255)

    /** [inset]: how far its two sides are inside of the angles. */
    private fun buildAnnularSectorPath(path: Path, cx: Float, cy: Float,
                                       innerR: Float, outerR: Float,
                                       startAngle: Float, sweepAngle: Float, inset: Float = 0f) {
        fun off(r: Float) = if (inset <= 0f) 0f else Math.toDegrees(Math.asin(Math.min(1.0, (inset / r).toDouble()))).toFloat()
        val outer = off(outerR)
        val inner = off(innerR)
        path.reset()
        tempOuterRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        tempInnerRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        path.arcTo(tempOuterRect, startAngle + outer, sweepAngle - 2 * outer, true)
        path.arcTo(tempInnerRect, startAngle + sweepAngle - inner, 2 * inner - sweepAngle, false)
        path.close()
    }

    private fun drawCenterDirectionPointer(canvas: Canvas, cx: Float, cy: Float, innerR: Float, angleDeg: Float) {
        val arcR = Math.max(4f, innerR - 3f)
        tempInnerRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        paintAccentArc.strokeWidth = 3.2f
        paintAccentArc.color = whiteOf(0.93f)
        canvas.drawArc(tempInnerRect, angleDeg - 18f, 36f, false, paintAccentArc)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        pointerPath.reset()
        pointerPath.moveTo(innerR + 2f, 0f)
        pointerPath.lineTo(innerR - 6f, -4.5f)
        pointerPath.lineTo(innerR - 6f, 4.5f)
        pointerPath.close()
        paintPointer.color = whiteOf(1f)
        canvas.drawPath(pointerPath, paintPointer)
        canvas.restore()
    }

    private fun computeCircleChordWidth(safeRadius: Float, blockHeight: Float): Float {
        val halfH = Math.min(safeRadius * 0.76f, blockHeight * 0.44f)
        return (2.0 * Math.sqrt(Math.max(1f, safeRadius * safeRadius - halfH * halfH).toDouble())).toFloat()
    }

    private fun computeSectorLineMaxWidth(
        tx: Float,
        lineCenterYOffset: Float,
        lineHeight: Float,
        innerR: Float,
        outerR: Float,
        startAngleDeg: Float,
        sweepAngleDeg: Float
    ): Float {
        if (sweepAngleDeg <= 0f || outerR <= innerR) return 0f
        val halfH = (lineHeight * 0.45f).coerceAtLeast(0.5f)
        val a1 = Math.toRadians(startAngleDeg.toDouble())
        val a2 = Math.toRadians((startAngleDeg + sweepAngleDeg).toDouble())
        val cos1 = Math.cos(a1).toFloat()
        val sin1 = Math.sin(a1).toFloat()
        val cos2 = Math.cos(a2).toFloat()
        val sin2 = Math.sin(a2).toFloat()

        var minW = Float.MAX_VALUE
        val ys = floatArrayOf(
            lineCenterYOffset - halfH,
            lineCenterYOffset,
            lineCenterYOffset + halfH
        )
        for (y in ys) {
            val w = scanlineCenteredWidthInSector(tx, y, innerR, outerR, cos1, sin1, cos2, sin2)
            if (w < minW) minW = w
        }
        return if (minW == Float.MAX_VALUE) 0f else minW * 0.94f
    }

    private fun scanlineCenteredWidthInSector(
        tx: Float,
        y: Float,
        innerR: Float,
        outerR: Float,
        cos1: Float,
        sin1: Float,
        cos2: Float,
        sin2: Float
    ): Float {
        val absY = Math.abs(y)
        if (absY >= outerR) return 0f

        val xOuter = Math.sqrt((outerR * outerR - y * y).toDouble()).toFloat()
        var xMin = -xOuter
        var xMax = xOuter

        val eps = 1e-5f
        // 边 1：y * cos1 - x * sin1 >= 0
        if (Math.abs(sin1) < eps) {
            if (y * cos1 < -1e-4f) return 0f
        } else if (sin1 > 0f) {
            xMax = minOf(xMax, (y * cos1) / sin1)
        } else {
            xMin = maxOf(xMin, (y * cos1) / sin1)
        }

        // 边 2：x * sin2 - y * cos2 >= 0
        if (Math.abs(sin2) < eps) {
            if (-y * cos2 < -1e-4f) return 0f
        } else if (sin2 > 0f) {
            xMin = maxOf(xMin, (y * cos2) / sin2)
        } else {
            xMax = minOf(xMax, (y * cos2) / sin2)
        }

        if (xMax <= xMin) return 0f

        if (absY < innerR) {
            val xInner = Math.sqrt((innerR * innerR - y * y).toDouble()).toFloat()
            if (tx >= 0f) {
                xMin = maxOf(xMin, xInner)
            } else {
                xMax = minOf(xMax, -xInner)
            }
        }

        if (tx < xMin || tx > xMax) return 0f
        return 2f * minOf(tx - xMin, xMax - tx)
    }

    private fun computeLineGlyphHeight(paint: Paint): Float {
        paint.getFontMetrics(tempFontMetrics)
        return (tempFontMetrics.descent - tempFontMetrics.ascent).coerceAtLeast(1f)
    }

    private fun computeTwoLineStep(paint: Paint): Float = computeLineGlyphHeight(paint) * 1.08f

    /** 带内边距的扫描线算不出宽度时，回退到真实可绘环带重试一次。 */
    private fun computeSectorLineMaxWidthWithFallback(
        tx: Float,
        lineCenterYOffset: Float,
        lineHeight: Float,
        segInnerR: Float,
        segOuterR: Float,
        drawInnerR: Float,
        drawOuterR: Float,
        startAngleDeg: Float,
        sweepAngleDeg: Float
    ): Float {
        val padded = computeSectorLineMaxWidth(
            tx, lineCenterYOffset, lineHeight, segInnerR, segOuterR, startAngleDeg, sweepAngleDeg)
        if (padded > 0f) return padded
        return computeSectorLineMaxWidth(
            tx, lineCenterYOffset, lineHeight, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
    }

    private fun drawAdaptiveSectorText(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        tx: Float,
        ty: Float,
        segInnerR: Float,
        segOuterR: Float,
        drawInnerR: Float,
        drawOuterR: Float,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        targetSize: Float,
        maxHeight: Float
    ) {
        if (text.isEmpty() || drawOuterR <= drawInnerR) return

        val bandThickness = (segOuterR - segInnerR).coerceAtLeast(0.5f)
        val minSize = minOf(targetSize, maxOf(2f, minOf(20f, bandThickness * 0.75f)))

        var size1 = minOf(targetSize, maxHeight)
        paintText.textSize = size1
        var glyphH1 = computeLineGlyphHeight(paintText)
        var maxW1 = computeSectorLineMaxWidthWithFallback(
            tx, ty, glyphH1, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
        var measured1 = paintText.measureText(text)

        if (measured1 > maxW1) {
            if (maxW1 > 1f) {
                size1 = maxOf(minSize, size1 * ((maxW1 * 0.94f) / measured1))
                paintText.textSize = size1
                glyphH1 = computeLineGlyphHeight(paintText)
                maxW1 = computeSectorLineMaxWidthWithFallback(
                    tx, ty, glyphH1, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                measured1 = paintText.measureText(text)
                if (measured1 > maxW1 && size1 > minSize && maxW1 > 1f) {
                    size1 = maxOf(minSize, size1 * ((maxW1 * 0.94f) / measured1))
                    paintText.textSize = size1
                    glyphH1 = computeLineGlyphHeight(paintText)
                    maxW1 = computeSectorLineMaxWidthWithFallback(
                        tx, ty, glyphH1, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                    measured1 = paintText.measureText(text)
                }
            } else {
                size1 = minSize
                paintText.textSize = size1
                glyphH1 = computeLineGlyphHeight(paintText)
                maxW1 = computeSectorLineMaxWidthWithFallback(
                    tx, ty, glyphH1, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                measured1 = paintText.measureText(text)
            }
        }

        val drawX = cx + tx
        val drawY = cy + ty
        val canTryTwoLines = text.length >= 4 && maxHeight >= minSize * 2.4f
        val preferOneLine = measured1 <= maxW1 && size1 >= targetSize * 0.65f
        if (!canTryTwoLines || preferOneLine) {
            val finalOne = ellipsizeWithFallback(text, paintText, maxW1)
            drawSingleLineCentered(canvas, finalOne, drawX, drawY, paintText)
            return
        }

        val lines = splitBalancedTwoLines(text)
        if (lines[1].isEmpty()) {
            val finalOne = ellipsizeWithFallback(text, paintText, maxW1)
            drawSingleLineCentered(canvas, finalOne, drawX, drawY, paintText)
            return
        }

        var size2 = minOf(targetSize * 0.85f, maxHeight / 2.45f)
        paintText.textSize = size2
        var glyphH2 = computeLineGlyphHeight(paintText)
        var step2 = computeTwoLineStep(paintText)
        var wLine1 = computeSectorLineMaxWidthWithFallback(
            tx, ty - step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
        var wLine2 = computeSectorLineMaxWidthWithFallback(
            tx, ty + step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
        var maxW2 = minOf(wLine1, wLine2)
        var maxLineW2 = maxOf(paintText.measureText(lines[0]), paintText.measureText(lines[1]))

        if (maxLineW2 > maxW2) {
            if (maxW2 > 1f) {
                size2 = maxOf(minSize, size2 * ((maxW2 * 0.94f) / maxLineW2))
                paintText.textSize = size2
                glyphH2 = computeLineGlyphHeight(paintText)
                step2 = computeTwoLineStep(paintText)
                wLine1 = computeSectorLineMaxWidthWithFallback(
                    tx, ty - step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                wLine2 = computeSectorLineMaxWidthWithFallback(
                    tx, ty + step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                maxW2 = minOf(wLine1, wLine2)
                maxLineW2 = maxOf(paintText.measureText(lines[0]), paintText.measureText(lines[1]))
                if (maxLineW2 > maxW2 && size2 > minSize && maxW2 > 1f) {
                    size2 = maxOf(minSize, size2 * ((maxW2 * 0.94f) / maxLineW2))
                    paintText.textSize = size2
                    glyphH2 = computeLineGlyphHeight(paintText)
                    step2 = computeTwoLineStep(paintText)
                    wLine1 = computeSectorLineMaxWidthWithFallback(
                        tx, ty - step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                    wLine2 = computeSectorLineMaxWidthWithFallback(
                        tx, ty + step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                }
            } else {
                size2 = minSize
                paintText.textSize = size2
                glyphH2 = computeLineGlyphHeight(paintText)
                step2 = computeTwoLineStep(paintText)
                wLine1 = computeSectorLineMaxWidthWithFallback(
                    tx, ty - step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
                wLine2 = computeSectorLineMaxWidthWithFallback(
                    tx, ty + step2 / 2f, glyphH2, segInnerR, segOuterR, drawInnerR, drawOuterR, startAngleDeg, sweepAngleDeg)
            }
        }

        if (size2 > size1 * 1.15f || measured1 > maxW1) {
            val l1 = ellipsizeWithFallback(lines[0], paintText, wLine1)
            val l2 = ellipsizeWithFallback(lines[1], paintText, wLine2)
            drawTwoLinesCentered(canvas, l1, l2, drawX, drawY, step2, paintText)
        } else {
            paintText.textSize = size1
            val finalOne = ellipsizeWithFallback(text, paintText, maxW1)
            drawSingleLineCentered(canvas, finalOne, drawX, drawY, paintText)
        }
    }

    private fun drawFittedCenterText(canvas: Canvas, text: String, cx: Float, cy: Float,
                                     discRadius: Float, targetSize: Float, paint: Paint) {
        if (text.isEmpty() || discRadius <= 4f) return

        val safeRadius = discRadius * 0.86f
        val maxHeight = safeRadius * 1.50f
        val minSize = minOf(targetSize, maxOf(12f, minOf(18f, discRadius * 0.16f)))

        var size1 = minOf(targetSize, maxHeight)
        paint.textSize = size1
        var glyphH1 = computeLineGlyphHeight(paint)
        var maxW1 = computeCircleChordWidth(safeRadius, glyphH1)
        var measured1 = paint.measureText(text)

        if (measured1 > maxW1 && maxW1 > 4f) {
            size1 = maxOf(minSize, size1 * ((maxW1 * 0.94f) / measured1))
            paint.textSize = size1
            glyphH1 = computeLineGlyphHeight(paint)
            maxW1 = computeCircleChordWidth(safeRadius, glyphH1)
            measured1 = paint.measureText(text)
            if (measured1 > maxW1 && size1 > minSize) {
                size1 = maxOf(minSize, size1 * ((maxW1 * 0.94f) / measured1))
                paint.textSize = size1
                glyphH1 = computeLineGlyphHeight(paint)
                maxW1 = computeCircleChordWidth(safeRadius, glyphH1)
                measured1 = paint.measureText(text)
            }
        }

        val canTryTwoLines = text.length >= 4 && maxHeight >= minSize * 2.4f
        val preferOneLine = measured1 <= maxW1 && size1 >= targetSize * 0.65f
        if (!canTryTwoLines || preferOneLine) {
            val finalOne = ellipsizeWithFallback(text, paint, maxW1)
            drawSingleLineCentered(canvas, finalOne, cx, cy, paint)
            return
        }

        val lines = splitBalancedTwoLines(text)
        if (lines[1].isEmpty()) {
            val finalOne = ellipsizeWithFallback(text, paint, maxW1)
            drawSingleLineCentered(canvas, finalOne, cx, cy, paint)
            return
        }

        var size2 = minOf(targetSize * 0.85f, maxHeight / 2.45f)
        paint.textSize = size2
        var glyphH2 = computeLineGlyphHeight(paint)
        var step2 = computeTwoLineStep(paint)
        // 两行文本总高度 = 行距 + 单行字形高
        var maxW2 = computeCircleChordWidth(safeRadius, step2 + glyphH2)
        var maxLineW2 = maxOf(paint.measureText(lines[0]), paint.measureText(lines[1]))

        if (maxLineW2 > maxW2 && maxW2 > 4f) {
            size2 = maxOf(minSize, size2 * ((maxW2 * 0.94f) / maxLineW2))
            paint.textSize = size2
            glyphH2 = computeLineGlyphHeight(paint)
            step2 = computeTwoLineStep(paint)
            maxW2 = computeCircleChordWidth(safeRadius, step2 + glyphH2)
            maxLineW2 = maxOf(paint.measureText(lines[0]), paint.measureText(lines[1]))
            if (maxLineW2 > maxW2 && size2 > minSize) {
                size2 = maxOf(minSize, size2 * ((maxW2 * 0.94f) / maxLineW2))
                paint.textSize = size2
                glyphH2 = computeLineGlyphHeight(paint)
                step2 = computeTwoLineStep(paint)
                maxW2 = computeCircleChordWidth(safeRadius, step2 + glyphH2)
            }
        }

        if (size2 > size1 * 1.15f || measured1 > maxW1) {
            val l1 = ellipsizeWithFallback(lines[0], paint, maxW2)
            val l2 = ellipsizeWithFallback(lines[1], paint, maxW2)
            drawTwoLinesCentered(canvas, l1, l2, cx, cy, step2, paint)
        } else {
            paint.textSize = size1
            val finalOne = ellipsizeWithFallback(text, paint, maxW1)
            drawSingleLineCentered(canvas, finalOne, cx, cy, paint)
        }
    }

    private fun splitBalancedTwoLines(text: String): Array<String> {
        val len = text.length
        val mid = len / 2
        var bestSplit = -1
        var bestDist = Int.MAX_VALUE

        val minIdx = Math.max(1, len / 4)
        val maxIdx = Math.min(len - 1, len * 3 / 4)
        for (i in minIdx..maxIdx) {
            val prev = text[i - 1]
            val cur = text[i]
            val breakAfter = prev == ' ' || prev == ']' || prev == '+' || prev == '-' ||
                prev == '|' || prev == '/'
            val breakBefore = cur == ' ' || cur == '['
            if (breakAfter || breakBefore) {
                val dist = Math.abs(i - mid)
                if (dist < bestDist) {
                    bestDist = dist
                    bestSplit = i
                }
            }
        }

        if (bestSplit == -1) {
            bestSplit = mid
        }
        if (bestSplit > 0 && bestSplit < len && Character.isLowSurrogate(text[bestSplit])) {
            bestSplit++
        }
        if (bestSplit <= 0 || bestSplit >= len) {
            return arrayOf(text, "")
        }

        val l1 = text.substring(0, bestSplit).trim()
        val l2 = text.substring(bestSplit).trim()
        if (l1.isEmpty() || l2.isEmpty()) {
            return arrayOf(text, "")
        }
        return arrayOf(l1, l2)
    }

    private fun ellipsizeWithFallback(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text

        textMeasurePaint.set(paint)
        val result = TextUtils.ellipsize(text, textMeasurePaint, maxWidth, TextUtils.TruncateAt.END).toString()
        if (result.isEmpty()) {
            // 按完整码点截取，避免把 Emoji 的代理对劈成半个乱码
            val firstCharCount = Character.charCount(text.codePointAt(0))
            val firstGlyph = text.substring(0, firstCharCount)
            val singleW = paint.measureText(firstGlyph)
            if (singleW > maxWidth && singleW > 0f) {
                // 两行共用 Paint，以上一行处理后的实际字号为上限，禁止兜底反向放大。
                val currentSize = paint.textSize
                paint.textSize = minOf(currentSize, maxOf(6f, currentSize * ((maxWidth * 0.92f) / singleW)))
            }
            return if (paint.measureText(firstGlyph) <= maxWidth) firstGlyph else ""
        }
        return result
    }

    private fun drawSingleLineCentered(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
        val fm = paint.fontMetrics
        val baselineY = cy - (fm.ascent + fm.descent) / 2.0f
        canvas.drawText(text, cx, baselineY, paint)
    }

    private fun drawTwoLinesCentered(canvas: Canvas, l1: String, l2: String, cx: Float, cy: Float,
                                    lineStep: Float, paint: Paint) {
        paint.getFontMetrics(tempFontMetrics)
        val baseCenter = cy - (tempFontMetrics.ascent + tempFontMetrics.descent) / 2.0f
        canvas.drawText(l1, cx, baseCenter - lineStep / 2.0f, paint)
        canvas.drawText(l2, cx, baseCenter + lineStep / 2.0f, paint)
    }

    override fun onModeChanged(newMode: ElementController.Mode) {
        super.onModeChanged(newMode)
        if (newMode !== ElementController.Mode.Normal) {
            resetWheelState()
            releaseHeldHandlers()
        }
    }

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        if (elementController.getMode() !== ElementController.Mode.Normal) {
            return true
        }

        if (!isPopupMode) {
            handleDirectModeTouchEvent(event)
            return true
        }

        if (isWheelActive) {
            handlePopupModeTouchEvent(event)
            return true
        }

        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val dx = event.x - width / 2.0f
            val dy = event.y - height / 2.0f
            if (Math.hypot(dx.toDouble(), dy.toDouble()) <= getTriggerRadius()) {
                handlePopupModeTouchEvent(event)
                return true
            }
        }
        return false
    }

    private fun handleDirectModeTouchEvent(event: MotionEvent) {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (action == MotionEvent.ACTION_DOWN) {
                elementController.buttonVibrator()
            }
            val dx = event.x - width / 2.0f
            val dy = event.y - height / 2.0f
            val distance = Math.hypot(dx.toDouble(), dy.toDouble())

            val outerRadius = getWheelFillOuterRadius()
            val innerRadius = getWheelInnerRadiusPx()

            if (distance > innerRadius && distance < outerRadius) {
                activeIndex = WheelPadGeometry.segmentIndexForVector(dx, dy, segmentCount, alignSegmentEdge)
                lastPointerAngleDeg = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
            } else {
                activeIndex = -1
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (activeIndex != -1 && action == MotionEvent.ACTION_UP) elementController.buttonReleased()
            activeIndex = -1
        }
        updateSendingState()
        invalidateWheel()
    }

    private fun handlePopupModeTouchEvent(event: MotionEvent) {
        val dx = event.x - width / 2.0f
        val dy = event.y - height / 2.0f
        val distance = Math.hypot(dx.toDouble(), dy.toDouble())
        val triggerRadius = getTriggerRadius()
        // 原地模式的触发半径本身就是 max(10f, 轮盘内圈)，统一用它做选区边界，
        // 避免内圈设 0% 时触发圆内部（0~10px）被误判为选中扇区。
        val segmentInnerRadius = triggerRadius

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (distance <= triggerRadius) {
                    isWheelActive = true
                    popupAnimProgress = 0.0f
                    // 复位时间戳，否则首帧 dt 会被夹到上限，弹出动画一帧就结束了。
                    lastAnimTimestamp = 0L
                    elementController.buttonVibrator()
                    invalidateWheel()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (isWheelActive) {
                    hoveredGroupButton = null
                    lastPointerAngleDeg = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()

                    if (distance > segmentInnerRadius) {
                        activeIndex = WheelPadGeometry.segmentIndexForVector(dx, dy, segmentCount, alignSegmentEdge)

                        if (activeIndex != -1 && activeIndex < segmentValues.size) {
                            val value = segmentValues[activeIndex]
                            if (value.startsWith("gb")) {
                                try {
                                    val groupId = value.substring(2).toLong()
                                    val element = elementController.findElementById(groupId)
                                    if (element is GroupButton) {
                                        hoveredGroupButton = element as GroupButton
                                    }
                                } catch (e: Exception) {
                                    hoveredGroupButton = null
                                }
                            }
                        }
                    } else {
                        activeIndex = -1
                    }
                    invalidateWheel()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (isWheelActive) elementController.buttonReleased()
                if (isWheelActive && activeIndex != -1 && activeIndex < segmentValues.size) {
                    val value = segmentValues[activeIndex]
                    val handlers = getHandlersForValueNow(value)

                    for (handler in handlers) {
                        handler.sendEvent(true)
                    }

                    if (!handlers.isEmpty()) {
                        elementController.getHandler().postDelayed({
                            for (i in handlers.indices.reversed()) {
                                handlers[i].sendEvent(false)
                            }
                        }, 30L)
                    }
                }
                resetWheelState()
            }
            MotionEvent.ACTION_CANCEL -> resetWheelState()
        }
    }

    private fun resetWheelState() {
        isWheelActive = false
        activeIndex = -1
        hoveredGroupButton = null
        invalidateWheel()
    }

    private fun updateSendingState() {
        if (activeIndex == lastActiveIndex) return

        releaseHeldHandlers()
        val index = activeIndex
        if (index !in segmentValues.indices ||
            elementController.getMode() !== ElementController.Mode.Normal) return

        lastActiveIndex = index
        for (handler in getHandlersForValueNow(segmentValues[index])) {
            // A binding can synchronously enter edit mode. Record only the handlers
            // reached so far so mode cleanup never releases an unpressed binding.
            heldHandlers.add(handler)
            handler.sendEvent(true)
            if (lastActiveIndex != index ||
                elementController.getMode() !== ElementController.Mode.Normal) break
        }
    }

    private fun releaseHeldHandlers() {
        val handlers = heldHandlers.toList()
        heldHandlers.clear()
        lastActiveIndex = -1
        for (i in handlers.indices.reversed()) {
            handlers[i].sendEvent(false)
        }
    }

    override fun kind() = Inspector.Kind(R.string.deck_add_wheel, R.drawable.gl_ic_refresh)

    override fun Inspector.describe() {
        card(R.string.deck_in_basic) {
            words(R.string.layout_page_wheel_pad_text_c814c, { centerText }, { context.getString(R.string.layout_page_wheel_pad_hint_84265) }) { setCenterText(it) }
            whenever({ isPopupMode }) {
                switch(R.string.layout_page_wheel_pad_text_43868, get = { popupAtScreenCenter }) {
                    popupAtScreenCenter = it
                    syncViewSizeForCurrentMode()
                    invalidateWheel()
                }
                switch(R.string.layout_page_wheel_pad_text_91286, get = { previewGroupChildren }) { previewGroupChildren = it }
            }
        }
        card(R.string.deck_in_slices) {
            number(R.string.apptext_pg_wheel_pad_163a1, 2..MOST_SEGMENTS, { segmentCount }) { setSegmentCount(it) }
            pick(R.string.wheel_alignment_title, listOf(R.string.deck_in_align_middle, R.string.deck_in_align_edge), { if (alignSegmentEdge) 1 else 0 }) {
                alignSegmentEdge = it == 1
                invalidateWheel()
            }
            note { context.getString(R.string.deck_in_slices_hint) }
            for (i in 0 until MOST_SEGMENTS) whenever({ i < segmentCount }) {
                choose(context.getString(R.string.wheel_section_title, i + 1), { segmentTitle(i) }, icon = R.drawable.gl_ic_chev) { open(i + 1) }
            }
        }
        card(R.string.deck_size_title, beside = true) {
            number(R.string.deck_in_diameter, { WHEEL_MIN_DIAMETER }, { reach(minOf(widthMax, heightMax), diameter) }, { diameter },
                most = { minOf(widthMax, heightMax) }) { setDiameter(it) }
            number(R.string.deck_in_hub, 0..90, { innerRadiusPercent }, { "$it%" }) { setInnerRadiusPercent(it) }
            whenever({ isPopupMode && popupAtScreenCenter }) {
                number(R.string.deck_in_opener, { TRIGGER_MIN_DIAMETER }, { minOf(TRIGGER_MAX_DIAMETER, widthMax, heightMax) }, { triggerDiameter }) { setTriggerDiameter(it) }
            }
            opacity()
            glass()
        }
        advanced {
            position()
            layer()
            number(R.string.deck_in_slice_text, 10..100, { textSizePercent }, { "$it%" }) {
                textSizePercent = it
                invalidateWheel()
            }
            whenever({ isPopupMode }) {
                number(R.string.deck_in_hub_text, 10..150, { centerTextSizePercent }, { "$it%" }) {
                    centerTextSizePercent = it
                    invalidateWheel()
                }
                number(R.string.deck_in_opener_text, 5..150, { triggerTextSizePercent }, { "$it%" }) {
                    triggerTextSizePercent = it
                    invalidateWheel()
                }
            }
            styles()
        }
    }

    // --- The settings of one slice; those from GROUPS on choose a group for it ---

    override fun hasPart(part: Int): Boolean = part % GROUPS in 1..segmentCount

    override fun partTitle(part: Int): CharSequence =
        if (part > GROUPS) context.getString(R.string.wheel_select_group_title) else context.getString(R.string.wheel_section_title, part)

    override fun Inspector.describePart(part: Int) {
        val i = part % GROUPS - 1
        if (part > GROUPS) return chooseGroup(i)
        val value = segmentValues[i]
        follow { segmentValues.getOrNull(i) }
        card(R.string.deck_in_basic) {
            name({ segmentNames.getOrNull(i) }) {
                segmentNames[i] = it
                invalidateWheel()
            }
        }
        card(R.string.deck_in_key) {
            if (value.startsWith(GROUP_KEY)) {
                choose(context.getString(R.string.deck_in_group), { getDisplayStringForValue(value) }, onRemove = { once { setSegmentValue(i, NO_KEY) } }) { open(GROUPS + part) }
                (value.removePrefix(GROUP_KEY).toLongOrNull()?.let(elementController::findElementById) as? GroupButton)?.let { group ->
                    action(R.string.deck_in_group_settings, R.drawable.gl_ic_gear) { elementController.openSettings(group, this@WheelPad) }
                }
                return@card
            }
            val keys = if (value.isEmpty() || value == NO_KEY) emptyList() else value.split('+')
            fun set(keys: List<String>) = setSegmentValue(i, keys.joinToString("+").ifEmpty { NO_KEY })
            note { context.getString(if (keys.isEmpty()) R.string.deck_in_slice_empty else R.string.deck_in_slice_hint) }
            keys.forEachIndexed { n, key ->
                key(context.getString(R.string.deck_in_slice_key, n + 1), { key }, onRemove = { once { set(keys.filterIndexed { at, _ -> at != n }) } }) { picked, _ ->
                    set(if (picked == NO_KEY) keys.filterIndexed { at, _ -> at != n } else keys.mapIndexed { at, old -> if (at == n) picked else old })
                }
            }
            action(R.string.wheel_add_key, R.drawable.gl_ic_plus) {
                elementController.pickKey(null) { picked, _ -> if (picked != NO_KEY) once { set(keys + picked) } }
            }
            action(R.string.deck_in_slice_group, R.drawable.gl_ic_grid) { open(GROUPS + part) }
        }
    }

    private fun Inspector.chooseGroup(i: Int) = card(R.string.deck_add_group) {
        for (group in elementController.elements.filterIsInstance<GroupButton>()) {
            action(group.getText().orEmpty(), R.drawable.gl_ic_grid, context.getString(R.string.deck_in_children_count, group.childCount)) {
                once { setSegmentValue(i, GROUP_KEY + group.elementId) }
                back()
            }
        }
        action(R.string.wheel_create_new_group, R.drawable.gl_ic_plus) {
            elementController.addGroupFor(this@WheelPad) { setSegmentValue(i, GROUP_KEY + it.elementId) }
            back()
        }
    }

    /** What a slice is called and what it sends. */
    private fun segmentTitle(i: Int): String {
        val name = segmentNames.getOrNull(i).orEmpty()
        val keys = getDisplayStringForValue(segmentValues.getOrNull(i))
        return if (name.isEmpty()) keys else "$name · $keys"
    }

    private var valuesBefore: List<String> = emptyList()
    private var namesBefore: List<String> = emptyList()

    override fun beginEdit() {
        valuesBefore = segmentValues.toList()
        namesBefore = segmentNames.toList()
    }

    override fun save() {
        val viewSize = getExpectedViewSize()
        val contentValues = ContentValues()
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, viewSize)
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, viewSize)
        contentValues.put(COLUMN_STRING_ELEMENT_TEXT, this.centerText)
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_THICK, thick)
        contentValues.put(COLUMN_INT_ELEMENT_MODE, segmentCount)
        contentValues.put(COLUMN_INT_ELEMENT_SENSE, innerRadiusPercent)
        contentValues.put(COLUMN_INT_ELEMENT_FLAG1, if (popupAtScreenCenter) 1 else 0)

        putExtras()
        contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())

        contentValues.put(COLUMN_STRING_ELEMENT_VALUE, serializeSegmentValues())
        elementController.updateElement(elementId!!, contentValues)
    }

    protected fun setDiameter(newDiameter: Int) {
        this.diameter = clampWheelDiameter(newDiameter)
        syncViewSizeForCurrentMode()
        invalidateWheel()
    }

    protected fun setTriggerDiameter(newTriggerDiameter: Int) {
        this.triggerDiameter = clampTriggerDiameter(newTriggerDiameter)
        syncViewSizeForCurrentMode()
        invalidateWheel()
    }

    /** Next to what [Element] keeps there; the old colours of the letters stay as they are. */
    private fun putExtras() {
        setCrownExtra("textSizePercent", this.textSizePercent)
        setCrownExtra("centerTextSizePercent", this.centerTextSizePercent)
        setCrownExtra("triggerTextSizePercent", this.triggerTextSizePercent)
        setCrownExtra("previewGroupChildren", this.previewGroupChildren)
        setCrownExtra(EXTRA_SEGMENT_ALIGNMENT,
            if (this.alignSegmentEdge) SEGMENT_ALIGNMENT_EDGE else SEGMENT_ALIGNMENT_CENTER)
        setCrownExtra(EXTRA_WHEEL_DIAMETER, this.diameter)
        setCrownExtra(EXTRA_TRIGGER_DIAMETER, this.triggerDiameter)
        // 名称单独存 JSON 数组，避免用户输入逗号把 element_value 的分区结构撑坏
        setCrownExtra(EXTRA_SEGMENT_NAMES, List(segmentCount) { segmentNames.getOrElse(it) { "" } })
    }

    /** element_value 只存纯键位，空位保留为空串，保证索引与分区一一对应。 */
    private fun serializeSegmentValues(): String = segmentValues.joinToString(",")

    protected fun setSegmentCount(count: Int) {
        var count = count
        if (count < 2) count = 2
        this.segmentCount = count
        ensureSegPopCapacity(count)
        // Down to a few slices and up again in one go, and all of them are what they were
        segmentValues = valuesBefore.toMutableList()
        segmentNames = namesBefore.toMutableList()
        WheelPadBindings.resize(segmentValues, segmentNames, count)
        invalidateWheel()
    }

    protected fun setSegmentValue(index: Int, value: String?) {
        if (index >= 0 && index < segmentValues.size) {
            segmentValues[index] = value!!
            invalidateWheel()
        }
    }

    protected fun setInnerRadiusPercent(percent: Int) {
        this.innerRadiusPercent = percent
        invalidateWheel()
    }

    override fun updateCanvasBounds(canvasW: Int, canvasH: Int) {
        if (canvasW <= 0 || canvasH <= 0) return
        screenWidth = canvasW
        screenHeight = canvasH
        super.updateCanvasBounds(canvasW, canvasH)
    }

    override fun maxWidthForCanvas(canvasW: Int): Int = canvasW

    override fun maxHeightForCanvas(canvasH: Int): Int = canvasH

    override fun onCornerResized(newWidth: Int, newHeight: Int) {
        val size = minOf(newWidth, newHeight)
        if (isPopupMode && popupAtScreenCenter) {
            setTriggerDiameter(size)
        } else {
            setDiameter(size)
        }
    }

    override fun getCrownStyle(): CrownElementStyle = super.getCrownStyle().copy(textSizePercent = textSizePercent)

    override fun applyCrownStyle(style: CrownElementStyle) {
        style.textSizePercent?.let { textSizePercent = it }
        super.applyCrownStyle(style)
        invalidateWheel()
    }

    override fun setGlassTint(tint: Int) {
        super.setGlassTint(tint)
        invalidateWheel()
    }

    override fun setOverallOpacityPercent(percent: Int) {
        super.setOverallOpacityPercent(percent)
        invalidateWheel()
    }

    protected fun setCenterText(text: String?) {
        this.centerText = text ?: ""
        this.isPopupMode = !this.centerText.isEmpty()
        syncViewSizeForCurrentMode()
        invalidateWheel()
    }

    private fun getDisplayStringForValue(value: String?): String {
        if (value == null || value.isEmpty() || value == "null") {
            return context.getString(R.string.empty_value)
        }

        if (value.startsWith("gb")) {
            try {
                val elementId = value.substring(2).toLong()
                val element = elementController.findElementById(elementId)
                if (element is GroupButton) {
                    return context.getString(R.string.wheel_value_group, (element as GroupButton).getText())
                } else {
                    return context.getString(R.string.wheel_value_invalid_group)
                }
            } catch (e: NumberFormatException) {
                return context.getString(R.string.wheel_value_bad_group_id)
            }
        }

        val singleKeyValues = value.split("+")
        val keyNames = ArrayList<String>()
        for (singleKeyValue in singleKeyValues) {
            keyNames.add(elementController.keyName(singleKeyValue))
        }
        return keyNames.joinToString(" + ")
    }
}
