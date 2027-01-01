/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//组合键
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.view.MotionEvent

import com.limelight.R

/**
 * This is a digital button on screen element. It is used to get click and double click user input.
 */
class DigitalCombineButton(attributesMap: Map<String, Any>,
                           controller: ElementController,
                           context: Context) : Element(attributesMap, controller, context) {
    companion object {
        private const val COLUMN_STRING_ELEMENT_VALUE_1 = Element.COLUMN_STRING_ELEMENT_VALUE
        private const val COLUMN_STRING_ELEMENT_VALUE_2 = Element.COLUMN_STRING_ELEMENT_UP_VALUE
        private const val COLUMN_STRING_ELEMENT_VALUE_3 = Element.COLUMN_STRING_ELEMENT_DOWN_VALUE
        private const val COLUMN_STRING_ELEMENT_VALUE_4 = Element.COLUMN_STRING_ELEMENT_LEFT_VALUE
        private const val COLUMN_STRING_ELEMENT_VALUE_5 = Element.COLUMN_STRING_ELEMENT_RIGHT_VALUE

        @JvmStatic
        fun getInitialInfo(context: Context): ContentValues {
            return getInitialInfo()
        }

        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_DIGITAL_COMBINE_BUTTON)
            contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE_1, "k29")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE_2, "null")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE_3, "null")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE_4, "null")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE_5, "null")
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 100)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 100)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 100)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 100)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 24)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(contentValues)
            contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, 26)
            return contentValues
        }
    }

    /**
     * Listener interface to update registered observers.
     */
    interface DigitalCombineButtonListener {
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

    private var digitalCombineButton: DigitalCombineButton? = null

    private var listener: DigitalCombineButtonListener? = null
    private var value1SendHandler: ElementController.SendEventHandler? = null
    private var value2SendHandler: ElementController.SendEventHandler? = null
    private var value3SendHandler: ElementController.SendEventHandler? = null
    private var value4SendHandler: ElementController.SendEventHandler? = null
    private var value5SendHandler: ElementController.SendEventHandler? = null
    private var text: String?
    private var value1: String?
    private var value2: String?
    private var value3: String?
    private var value4: String?
    private var value5: String?
    private var radius: Int
    // New member variables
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
        this.digitalCombineButton = this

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
        value1 = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE_1) as String?
        value2 = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE_2) as String?
        value3 = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE_3) as String?
        value4 = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE_4) as String?
        value5 = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE_5) as String?

        if (attributesMap.containsKey(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT)) {
            textSizePercent = (attributesMap.get(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT) as Long).toInt()
        } else {
            // Default based on original hardcoded logic
            textSizePercent = 25
        }

        value1SendHandler = controller.getSendEventHandler(value1)
        value2SendHandler = controller.getSendEventHandler(value2)
        value3SendHandler = controller.getSendEventHandler(value3)
        value4SendHandler = controller.getSendEventHandler(value4)
        value5SendHandler = controller.getSendEventHandler(value5)
        listener = object : DigitalCombineButtonListener {
            override fun onClick() {
                value1SendHandler!!.sendEvent(true)
                value2SendHandler!!.sendEvent(true)
                value3SendHandler!!.sendEvent(true)
                value4SendHandler!!.sendEvent(true)
                value5SendHandler!!.sendEvent(true)
            }

            override fun onLongClick() {
            }

            override fun onRelease() {
                // Release combinations in reverse order so modifiers remain held
                // until every non-modifier key has been released.
                value5SendHandler!!.sendEvent(false)
                value4SendHandler!!.sendEvent(false)
                value3SendHandler!!.sendEvent(false)
                value2SendHandler!!.sendEvent(false)
                value1SendHandler!!.sendEvent(false)
            }
        }
    }

    override fun onElementDraw(canvas: Canvas) {
        val comboKeyLabel = listOf(value1, value2, value3, value4, value5)
            .filter { !it.isNullOrEmpty() && it != "null" }
            .joinToString("+") { elementController.keyName(it) }
            .takeIf { it.isNotEmpty() }
        drawButton(canvas, radius, text, value1, textSizePercent, keyLabelOverride = comboKeyLabel)
        surfaceRenderer.drawCombineBadge(
            canvas, width.toFloat(), height.toFloat(), resources.displayMetrics.density,
            surfaceRenderer.inkColor(getPressVisualProgress(), opacity)
        )

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Select ||
            (mode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val density = resources.displayMetrics.density
            val w = width.toFloat()
            val h = height.toFloat()
            val inset = 1.5f * density
            rect.set(inset, inset, w - inset, h - inset)
            paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
            val corner = editOutlineRadius(radius, w, h, density)
            drawEditOutline(canvas, rect, corner, paintEdit)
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
                isPressed = true
                onClickCallback()
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (event.actionMasked == MotionEvent.ACTION_UP) elementController.buttonReleased()
                isPressed = false
                onReleaseCallback()
                invalidate()
                return true
            }
            else -> {
            }
        }
        return true
    }

    override fun save() {
        val contentValues = ContentValues()
        contentValues.put(COLUMN_STRING_ELEMENT_TEXT, text)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE_1, value1)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE_2, value2)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE_3, value3)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE_4, value4)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE_5, value5)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_RADIUS, radius)
        contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, textSizePercent)
        elementController.updateElement(elementId!!, contentValues)
    }

    override fun kind() = Inspector.Kind(R.string.deck_add_combo, R.drawable.gl_ic_layers)

    override fun Inspector.describe() {
        card(R.string.deck_in_basic) {
            name({ text }) { setElementText(it) }
            icon()
        }
        card(R.string.deck_in_together) {
            key(context.getString(R.string.layout_page_digital_combine_button_text_0c4af), { value1 }) { value, _ -> setElementValue1(value) }
            key(context.getString(R.string.layout_page_digital_combine_button_text_ec25a), { value2 }) { value, _ -> setElementValue2(value) }
            key(context.getString(R.string.layout_page_digital_combine_button_text_001d1), { value3 }) { value, _ -> setElementValue3(value) }
            key(context.getString(R.string.layout_page_digital_combine_button_text_2c072), { value4 }) { value, _ -> setElementValue4(value) }
            key(context.getString(R.string.layout_page_digital_combine_button_text_a388b), { value5 }) { value, _ -> setElementValue5(value) }
        }
        card(R.string.deck_size_title, beside = true) {
            size()
            corners({ radius }) { setElementRadius(it) }
            textSize({ textSizePercent }) { setElementTextSizePercent(it) }
            opacity()
            glass()
            keepRatio()
        }
        advanced {
            position()
            layer()
            styles()
        }
    }

    protected fun setElementText(text: String?) {
        this.text = text
        invalidate()
    }

    protected fun setElementValue1(value1: String?) {
        this.value1 = value1
        value1SendHandler = elementController.getSendEventHandler(value1)
    }

    protected fun setElementValue2(value2: String?) {
        this.value2 = value2
        value2SendHandler = elementController.getSendEventHandler(value2)
    }

    protected fun setElementValue3(value3: String?) {
        this.value3 = value3
        value3SendHandler = elementController.getSendEventHandler(value3)
    }

    protected fun setElementValue4(value4: String?) {
        this.value4 = value4
        value4SendHandler = elementController.getSendEventHandler(value4)
    }

    protected fun setElementValue5(value5: String?) {
        this.value5 = value5
        value5SendHandler = elementController.getSendEventHandler(value5)
    }

    fun setElementRadius(radius: Int) {
        this.radius = radius
        invalidate()
    }

    fun setElementTextSizePercent(textSizePercent: Int) {
        this.textSizePercent = textSizePercent
        invalidate()
    }

    override fun getCrownStyle(): CrownElementStyle = super.getCrownStyle().copy(radius = radius, textSizePercent = textSizePercent)

    override fun applyCrownStyle(style: CrownElementStyle) {
        style.radius?.let { radius = it.coerceAtMost(minOf(getElementWidth(), getElementHeight()) / 2) }
        style.textSizePercent?.let { textSizePercent = it }
        super.applyCrownStyle(style)
    }

    override fun setRoundedPreset(preset: Int) {
        val maxR = minOf(getElementWidth(), getElementHeight()) / 2
        radius = when (preset) {
            0 -> 6.coerceAtMost(maxR)
            1 -> (maxR * 0.48f).toInt().coerceAtLeast(10).coerceAtMost(maxR)
            else -> maxR
        }
        invalidate()
        updatePage()
    }

    override fun supportsPrimaryKeyBinding(): Boolean = true

    override fun bindPrimaryKey(valueTag: String, label: String) {
        setElementValue1(valueTag)
        updatePage()
        save()
    }

    override fun getPrimaryKeyValue(): String? = value1
}
