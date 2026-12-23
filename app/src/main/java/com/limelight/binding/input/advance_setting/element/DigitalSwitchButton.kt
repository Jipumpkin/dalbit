/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//开关按键
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.view.MotionEvent
import kotlin.math.roundToInt

import com.limelight.R
import com.limelight.binding.input.advance_setting.PageDeviceController
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper

/**
 * This is a digital button on screen element. It is used to get click and double click user input.
 */
class DigitalSwitchButton(attributesMap: Map<String, Any>,
                          controller: ElementController,
                          pageDeviceController: PageDeviceController,
                          context: Context) : Element(attributesMap, controller, context) {
    /**
     * Listener interface to update registered observers.
     */
    interface DigitalSwitchButtonListener {
        /**
         * onClick event will be fired on button click.
         */
        fun onClick()

        /**
         * onLongClick event will be fired on button long click.
         */
        fun onLongClick()

        /**
         * onRelease event will be fired on button unpress.
         */
        fun onRelease()
    }

    private var superConfigDatabaseHelper: SuperConfigDatabaseHelper? = null
    private var pageDeviceController: PageDeviceController? = null
    private var digitalSwitchButton: DigitalSwitchButton? = null

    private var listener: DigitalSwitchButtonListener? = null
    private var valueSendHandler: ElementController.SendEventHandler? = null
    private var text: String?
    private var value: String?
    private var radius: Int
    private var thick: Int
    private var normalColor: Int
    private var pressedColor: Int
    private var backgroundColor: Int

    // New member variables for text color and size
    private var normalTextColor: Int
    private var pressedTextColor: Int
    private var textSizePercent: Int


    private var timerLongClickTimeout = 3000L
    private val longClickRunnable: Runnable = object : Runnable {
        override fun run() {
            onLongClickCallback()
        }
    }
    private val paintBorder = Paint()
    private val paintBackground = Paint()
    private val paintText = Paint()
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        this.pageDeviceController = pageDeviceController
        this.digitalSwitchButton = this

        val displayMetrics = controlDisplayMetrics()
        centralXMax = displayMetrics.widthPixels
        centralXMin = 0
        centralYMax = displayMetrics.heightPixels
        centralYMin = 0
        widthMax = displayMetrics.widthPixels / 2
        widthMin = 50
        heightMax = displayMetrics.heightPixels / 2
        heightMin = 50

        paintEdit.style = Paint.Style.STROKE
        paintEdit.strokeWidth = EDIT_OUTLINE_WIDTH_DP * resources.displayMetrics.density
        paintEdit.pathEffect = DashPathEffect(FloatArray(2) { EDIT_OUTLINE_DASH_DP * resources.displayMetrics.density }, 0f)
        paintText.textAlign = Paint.Align.CENTER
        paintBorder.style = Paint.Style.STROKE
        paintBackground.style = Paint.Style.FILL

        text = attributesMap.get(COLUMN_STRING_ELEMENT_TEXT) as String?
        radius = (attributesMap.get(COLUMN_INT_ELEMENT_RADIUS) as Long).toInt()
        thick = (attributesMap.get(COLUMN_INT_ELEMENT_THICK) as Long).toInt()
        normalColor = (attributesMap.get(COLUMN_INT_ELEMENT_NORMAL_COLOR) as Long).toInt()
        pressedColor = (attributesMap.get(COLUMN_INT_ELEMENT_PRESSED_COLOR) as Long).toInt()
        backgroundColor = (attributesMap.get(COLUMN_INT_ELEMENT_BACKGROUND_COLOR) as Long).toInt()
        value = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE) as String?

        // Load new text properties with backward compatibility
        if (attributesMap.containsKey(COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR)) {
            normalTextColor = (attributesMap.get(COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR) as Long).toInt()
        } else {
            // Default to old behavior: use border color
            normalTextColor = normalColor
        }

        if (attributesMap.containsKey(COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR)) {
            pressedTextColor = (attributesMap.get(COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR) as Long).toInt()
        } else {
            // Default to old behavior: use border color
            pressedTextColor = pressedColor
        }

        if (attributesMap.containsKey(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT)) {
            textSizePercent = (attributesMap.get(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT) as Long).toInt()
        } else {
            // Default based on original hardcoded logic
            textSizePercent = 25
        }

        valueSendHandler = controller.getSendEventHandler(value)
        listener = object : DigitalSwitchButtonListener {
            override fun onClick() {
                valueSendHandler!!.sendDigitalSwitchEvent(true, false)
            }

            override fun onLongClick() {
            }

            override fun onRelease() {
                valueSendHandler!!.sendDigitalSwitchEvent(false, false)
            }
        }
    }

    override fun getPressVisualProgress(): Float = if (isPressed) 0.55f else 0f

    override fun onElementDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val pressProgress = getPressVisualProgress()

        surfaceRenderer.drawButtonSurface(
            canvas, w, h, radius.toFloat(), thick.toFloat(), density,
            normalColor, pressedColor, backgroundColor, pressProgress, currentMaterialTheme
        )
        drawCrownButtonContent(
            canvas, w, h, density, text, value,
            textSizePercent, normalTextColor, pressedTextColor, pressProgress
        )
        surfaceRenderer.drawSwitchIndicator(
            canvas, w, h, density, isPressed, normalColor, pressedColor
        )

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Select ||
            (mode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val inset = 1.5f * density
            rect.set(inset, inset, w - inset, h - inset)
            paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
            val corner = radius.toFloat().coerceIn(4f * density, minOf(w, h) * 0.5f)
            canvas.drawRoundRect(rect, corner, corner, paintEdit)
        }
    }

    private fun onClickCallback() {
        // notify listenersbuttonListener.onClick();
        println("onClickCallback")
        listener!!.onClick()
        elementController.getHandler().removeCallbacks(longClickRunnable)
        elementController.getHandler().postDelayed(longClickRunnable, timerLongClickTimeout)
    }

    private fun onLongClickCallback() {
        // notify listeners
        listener!!.onLongClick()
    }

    private fun onReleaseCallback() {
        // notify listeners
        println("onReleaseCallback")
        listener!!.onRelease()

        // We may be called for a release without a prior click
        elementController.getHandler().removeCallbacks(longClickRunnable)
    }

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        // get masked (not specific to a pointer) action
        val action = event.actionMasked

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                elementController.buttonVibrator()
                if (isPressed) {
                    isPressed = false
                    onReleaseCallback()
                } else {
                    isPressed = true
                    onClickCallback()
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                return true
            }
            else -> {
            }
        }
        return true
    }

    override fun releaseLatchedInput() {
        if (isPressed) {
            isPressed = false
            valueSendHandler!!.sendDigitalSwitchEvent(false, true)
            elementController.getHandler().removeCallbacks(longClickRunnable)
        }
    }

    override fun save() {
        val contentValues = ContentValues()
        contentValues.put(COLUMN_STRING_ELEMENT_TEXT, text)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE, value)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_RADIUS, radius)
        contentValues.put(COLUMN_INT_ELEMENT_THICK, thick)
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_NORMAL_COLOR, normalColor)
        contentValues.put(COLUMN_INT_ELEMENT_PRESSED_COLOR, pressedColor)
        contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, backgroundColor)
        // Save new text properties
        contentValues.put(COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR, normalTextColor)
        contentValues.put(COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR, pressedTextColor)
        contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, textSizePercent)
        elementController.updateElement(elementId!!, contentValues)
    }

    override fun kind() = Inspector.Kind(R.string.deck_add_toggle, R.drawable.gl_ic_lock)

    override fun Inspector.describe() {
        basics({ text }, { setElementText(it) }, { value })
        card(R.string.deck_size_title, beside = true) {
            size()
            corners({ radius }) { setElementRadius(it) }
            textSize({ textSizePercent }) { setElementTextSizePercent(it) }
            opacity()
            keepRatio()
        }
        advanced {
            position()
            border({ thick }) { setElementThick(it) }
            layer()
            colors(
                Inspector.Tone(R.string.deck_in_color_border, { normalColor }) { setElementNormalColor(it) },
                Inspector.Tone(R.string.deck_in_color_pressed, { pressedColor }) { setElementPressedColor(it) },
                Inspector.Tone(R.string.deck_in_color_ground, { backgroundColor }) { setElementBackgroundColor(it) },
                Inspector.Tone(R.string.deck_in_color_text, { normalTextColor }) { setElementNormalTextColor(it) },
                Inspector.Tone(R.string.deck_in_color_text_pressed, { pressedTextColor }) { setElementPressedTextColor(it) },
            )
            styles()
        }
    }

    protected fun setElementText(text: String?) {
        this.text = text
        invalidate()
    }

    protected fun setElementValue(value: String?) {
        this.value = value
        valueSendHandler = elementController.getSendEventHandler(value)
    }

    fun setElementRadius(radius: Int) {
        this.radius = radius
        invalidate()
    }

    fun setElementThick(thick: Int) {
        this.thick = thick
        invalidate()
    }

    fun setElementNormalColor(normalColor: Int) {
        this.normalColor = normalColor
        invalidate()
    }

    fun setElementPressedColor(pressedColor: Int) {
        this.pressedColor = pressedColor
        invalidate()
    }

    fun setElementBackgroundColor(backgroundColor: Int) {
        this.backgroundColor = backgroundColor
        invalidate()
    }

    fun setElementNormalTextColor(normalTextColor: Int) {
        this.normalTextColor = normalTextColor
        invalidate()
    }

    fun setElementPressedTextColor(pressedTextColor: Int) {
        this.pressedTextColor = pressedTextColor
        invalidate()
    }

    fun setElementTextSizePercent(textSizePercent: Int) {
        this.textSizePercent = textSizePercent
        invalidate()
    }

    override fun getCrownStyle(): CrownElementStyle {
        return CrownElementStyle(
            normalColor = normalColor,
            pressedColor = pressedColor,
            backgroundColor = backgroundColor,
            normalTextColor = normalTextColor,
            pressedTextColor = pressedTextColor,
            radius = radius,
            thick = thick,
            textSizePercent = textSizePercent
        )
    }

    override fun applyCrownStyle(style: CrownElementStyle) {
        normalColor = style.normalColor
        pressedColor = style.pressedColor
        backgroundColor = style.backgroundColor
        style.normalTextColor?.let { normalTextColor = it }
        style.pressedTextColor?.let { pressedTextColor = it }
        style.radius?.let { radius = it }
        style.thick?.let { thick = it }
        style.textSizePercent?.let { textSizePercent = it }
        invalidate()
    }

    override fun getOverallOpacityPercent(): Int {
        val alpha = maxOf(
            android.graphics.Color.alpha(normalColor),
            android.graphics.Color.alpha(backgroundColor)
        )
        return ((alpha * 100f) / 255f).roundToInt().coerceIn(10, 100)
    }

    override fun setOverallOpacityPercent(percent: Int) {
        val factor = percent.coerceIn(10, 100) / 100f
        normalColor = CrownMaterialTheme.FROSTED_GLASS.scaleColorAlpha(normalColor, (0xFF * factor).roundToInt())
        pressedColor = CrownMaterialTheme.FROSTED_GLASS.scaleColorAlpha(pressedColor, (0xFF * factor).toInt())
        if (android.graphics.Color.alpha(backgroundColor) != 0) {
            backgroundColor = CrownMaterialTheme.FROSTED_GLASS.scaleColorAlpha(backgroundColor, groundAlpha(percent.coerceIn(10, 100), 0x48))
        }
        normalTextColor = CrownMaterialTheme.FROSTED_GLASS.scaleColorAlpha(normalTextColor, (0xF2 * factor).toInt().coerceAtLeast(0x30))
        invalidate()
    }

    override fun setRoundedPreset(preset: Int) {
        val minDim = minOf(getElementWidth(), getElementHeight())
        radius = when (preset) {
            0 -> 4
            1 -> (minDim * 0.24f).toInt().coerceAtLeast(10)
            else -> minDim / 2
        }
        invalidate()
    }

    override fun supportsPrimaryKeyBinding(): Boolean = true

    override fun bindPrimaryKey(valueTag: String, label: String) {
        setElementValue(valueTag)
        setElementText(label)
        updatePage()
        save()
    }

    override fun getPrimaryKeyValue(): String? = value

    companion object {
        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_DIGITAL_SWITCH_BUTTON)
            contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "A")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE, "k29")
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 100)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 100)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 100)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 100)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 24)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(contentValues)
            contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, 28)
            return contentValues
        }
    }
}
