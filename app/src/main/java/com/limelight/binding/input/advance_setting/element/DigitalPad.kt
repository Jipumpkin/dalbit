/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//十字键
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent

import com.limelight.R
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper

class DigitalPad(attributesMap: Map<String, Any>,
                 controller: ElementController,
                 context: Context) : Element(attributesMap, controller, context) {
    companion object {
        const val DIGITAL_PAD_DIRECTION_NO_DIRECTION = 0
        const val DIGITAL_PAD_DIRECTION_LEFT = 1
        const val DIGITAL_PAD_DIRECTION_UP = 2
        const val DIGITAL_PAD_DIRECTION_RIGHT = 4
        const val DIGITAL_PAD_DIRECTION_DOWN = 8
        /** In the order [CrownSurfaceRenderer.drawPad] takes them. */
        private val ARMS = intArrayOf(DIGITAL_PAD_DIRECTION_LEFT, DIGITAL_PAD_DIRECTION_UP, DIGITAL_PAD_DIRECTION_RIGHT, DIGITAL_PAD_DIRECTION_DOWN)

        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_DIGITAL_PAD)
            contentValues.put(COLUMN_STRING_ELEMENT_UP_VALUE, "k51")
            contentValues.put(COLUMN_STRING_ELEMENT_DOWN_VALUE, "k47")
            contentValues.put(COLUMN_STRING_ELEMENT_LEFT_VALUE, "k29")
            contentValues.put(COLUMN_STRING_ELEMENT_RIGHT_VALUE, "k32")
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 300)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 300)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 100)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 100)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            contentValues.put(COLUMN_INT_ELEMENT_NORMAL_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultNormalColor)
            contentValues.put(COLUMN_INT_ELEMENT_PRESSED_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultPressedColor)
            contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultBackgroundColor)
            return contentValues
        }
    }

    var direction = DIGITAL_PAD_DIRECTION_NO_DIRECTION
    private val armPress = Array(ARMS.size) { PressFade() }
    private val arms = FloatArray(ARMS.size)
    private var listener: DigitalPadListener? = null

    private var superConfigDatabaseHelper: SuperConfigDatabaseHelper? = null
    private var digitalPad: DigitalPad? = null

    private var upValueSenderHandler: ElementController.SendEventHandler? = null
    private var downValueSenderHandler: ElementController.SendEventHandler? = null
    private var leftValueSenderHandler: ElementController.SendEventHandler? = null
    private var rightValueSenderHandler: ElementController.SendEventHandler? = null
    private var upValue: String?
    private var downValue: String?
    private var leftValue: String?
    private var rightValue: String?


    //加上这个防止一些无用的按键多次触发，发送大量数据，导致卡顿
    private var lastDirection = 0
    private val paintBorder = Paint()
    private val paintBackground = Paint()
    private val pathBackground = Path()
    private val paintText = Paint()
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        this.digitalPad = this

        val displayMetrics = controlDisplayMetrics()
        centralXMax = displayMetrics.widthPixels
        centralXMin = 0
        centralYMax = displayMetrics.heightPixels
        centralYMin = 0
        widthMax = displayMetrics.widthPixels / 2
        widthMin = 150
        heightMax = displayMetrics.heightPixels / 2
        heightMin = 150

        paintText.textAlign = Paint.Align.CENTER
        paintBorder.style = Paint.Style.STROKE
        paintBackground.style = Paint.Style.FILL
        paintEdit.style = Paint.Style.STROKE
        paintEdit.strokeWidth = EDIT_OUTLINE_WIDTH_DP * resources.displayMetrics.density
        paintEdit.pathEffect = DashPathEffect(FloatArray(2) { EDIT_OUTLINE_DASH_DP * resources.displayMetrics.density }, 0f)

        upValue = attributesMap.get(COLUMN_STRING_ELEMENT_UP_VALUE) as String?
        downValue = attributesMap.get(COLUMN_STRING_ELEMENT_DOWN_VALUE) as String?
        leftValue = attributesMap.get(COLUMN_STRING_ELEMENT_LEFT_VALUE) as String?
        rightValue = attributesMap.get(COLUMN_STRING_ELEMENT_RIGHT_VALUE) as String?

        upValueSenderHandler = controller.getSendEventHandler(upValue)
        downValueSenderHandler = controller.getSendEventHandler(downValue)
        leftValueSenderHandler = controller.getSendEventHandler(leftValue)
        rightValueSenderHandler = controller.getSendEventHandler(rightValue)
        listener = object : DigitalPadListener {
            override fun onDirectionChange(direction: Int) {
                val directionChange = lastDirection xor direction
                if ((directionChange and DIGITAL_PAD_DIRECTION_LEFT) != 0) {
                    leftValueSenderHandler!!.sendEvent((direction and DIGITAL_PAD_DIRECTION_LEFT) != 0)
                }
                if ((directionChange and DIGITAL_PAD_DIRECTION_RIGHT) != 0) {
                    rightValueSenderHandler!!.sendEvent((direction and DIGITAL_PAD_DIRECTION_RIGHT) != 0)
                }
                if ((directionChange and DIGITAL_PAD_DIRECTION_UP) != 0) {
                    upValueSenderHandler!!.sendEvent((direction and DIGITAL_PAD_DIRECTION_UP) != 0)
                }
                if ((directionChange and DIGITAL_PAD_DIRECTION_DOWN) != 0) {
                    downValueSenderHandler!!.sendEvent((direction and DIGITAL_PAD_DIRECTION_DOWN) != 0)
                }
                lastDirection = direction
            }
        }
    }

    override fun onElementDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val now = SystemClock.uptimeMillis()
        for (i in ARMS.indices) {
            if (armPress[i].step(direction and ARMS[i] != 0, now)) postInvalidateOnAnimation()
            arms[i] = armPress[i].value
        }
        surfaceRenderer.drawPad(canvas, w, h, density, glassTint, opacity, arms)

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Select ||
            (mode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val inset = 1.5f * density
            rect.set(inset, inset, w - inset, h - inset)
            paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
            drawEditOutline(canvas, rect, 18f * density, paintEdit)
        }
    }

    private fun newDirectionCallback(direction: Int) {
        // notify listeners
        listener!!.onDirectionChange(direction)
    }

    interface DigitalPadListener {
        fun onDirectionChange(direction: Int)
    }

    override fun kind() = Inspector.Kind(R.string.deck_add_pad, R.drawable.gl_ic_gamepad)

    override fun Inspector.describe() {
        card(R.string.deck_in_ways) {
            key(context.getString(R.string.direction_up), { upValue }) { value, _ -> setElementUpValue(value) }
            key(context.getString(R.string.direction_down), { downValue }) { value, _ -> setElementDownValue(value) }
            key(context.getString(R.string.direction_left), { leftValue }) { value, _ -> setElementLeftValue(value) }
            key(context.getString(R.string.direction_right), { rightValue }) { value, _ -> setElementRightValue(value) }
        }
        card(R.string.deck_size_title, beside = true) {
            size()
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

    override fun portraitControlRole(): String = "DPAD"

    override fun save() {
        val contentValues = ContentValues()
        contentValues.put(COLUMN_STRING_ELEMENT_UP_VALUE, upValue)
        contentValues.put(COLUMN_STRING_ELEMENT_DOWN_VALUE, downValue)
        contentValues.put(COLUMN_STRING_ELEMENT_LEFT_VALUE, leftValue)
        contentValues.put(COLUMN_STRING_ELEMENT_RIGHT_VALUE, rightValue)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        elementController.updateElement(elementId!!, contentValues)
    }

    fun setElementUpValue(upValue: String?) {
        this.upValue = upValue
        upValueSenderHandler = elementController.getSendEventHandler(upValue)
    }

    fun setElementDownValue(downValue: String?) {
        this.downValue = downValue
        downValueSenderHandler = elementController.getSendEventHandler(downValue)
    }

    fun setElementLeftValue(leftValue: String?) {
        this.leftValue = leftValue
        leftValueSenderHandler = elementController.getSendEventHandler(leftValue)
    }

    fun setElementRightValue(rightValue: String?) {
        this.rightValue = rightValue
        rightValueSenderHandler = elementController.getSendEventHandler(rightValue)
    }

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        // get masked (not specific to a pointer) action
        when (event.actionMasked) {
            // ACTION_DOWN 在 Java 源实现中不带 break，落入 ACTION_MOVE 逻辑，这里保持等价行为
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    elementController.buttonVibrator()
                }
                direction = 0

                if (event.x < getPercent(width.toFloat(), 33f)) {
                    direction = direction or DIGITAL_PAD_DIRECTION_LEFT
                }
                if (event.x > getPercent(width.toFloat(), 66f)) {
                    direction = direction or DIGITAL_PAD_DIRECTION_RIGHT
                }
                if (event.y > getPercent(height.toFloat(), 66f)) {
                    direction = direction or DIGITAL_PAD_DIRECTION_DOWN
                }
                if (event.y < getPercent(height.toFloat(), 33f)) {
                    direction = direction or DIGITAL_PAD_DIRECTION_UP
                }
                newDirectionCallback(direction)
                invalidate()

                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (direction != 0 && event.actionMasked == MotionEvent.ACTION_UP) elementController.buttonReleased()
                direction = 0
                newDirectionCallback(direction)
                invalidate()

                return true
            }
            else -> {
            }
        }

        return true
    }
}
