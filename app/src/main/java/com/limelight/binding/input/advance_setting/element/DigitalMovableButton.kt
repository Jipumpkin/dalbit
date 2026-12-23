/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//可移动按键
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

import com.limelight.Game
import com.limelight.R
import com.limelight.binding.input.advance_setting.PageDeviceController
import com.limelight.binding.input.advance_setting.TouchController

import java.lang.reflect.Type
import java.util.HashMap

/**
 * This is a digital button on screen element. It can function as a simple button,
 * a joystick-like mouse mover, or a mini-trackpad with tap and drag capabilities.
 */
class DigitalMovableButton(attributesMap: Map<String, Any>,
                           controller: ElementController,
                           touchController: TouchController,
                           pageDeviceController: PageDeviceController,
                           context: Context) : Element(attributesMap, controller, context) {
    companion object {
        // --- 定义用于存储 JSON 属性的新列名 ---
        const val COLUMN_STRING_EXTRA_ATTRIBUTES = "extra_attributes"

        // --- 触控板逻辑所需的常量 ---
        private const val DRAG_TIME_THRESHOLD = 300
        private const val TAP_MOVEMENT_THRESHOLD = 20

        // --- 定义鼠标左键的常量 ---
        private const val LEFT_MOUSE_VALUE = "m1"

        // Behaviour presets: the add menu creates this element in one of three roles
        const val MODE_AIM = 0
        const val MODE_TRACKPAD = 1
        const val MODE_TOUCH_VIEW = 2

        // Where a trackpad sends its movement
        const val OUTPUT_MOUSE = 0
        const val OUTPUT_RIGHT_STICK = 1
        const val OUTPUT_LEFT_STICK = 2

        private const val EXTRA_TRACKPAD_OUTPUT = "trackpadOutput"
        private const val EXTRA_STICK_MIN_PERCENT = "stickMinPercent"
        private const val DEFAULT_STICK_MIN_PERCENT = 20
        private const val MAX_STICK_MIN_PERCENT = 50

        // Stick output (after VoidLink's velocity stick pad, GPL-3.0): finger speed, not
        // distance, sets the tilt, so the stick behaves like a mouse. At sensitivity 100 a
        // finger moving this many dp per millisecond tilts the stick fully.
        private const val STICK_FULL_SPEED_DP_PER_MS = 1.2f
        private const val STICK_SMOOTHING = 0.6f
        private const val STICK_IDLE_MS = 45L
        private const val STICK_MIN_SAMPLE_MS = 4L

        @JvmStatic
        fun getInitialInfo(): ContentValues = getInitialInfo(MODE_AIM)

        @JvmStatic
        fun getInitialInfo(mode: Int): ContentValues {
            val contentValues = baseInitialInfo()
            when (mode) {
                MODE_TRACKPAD -> {
                    contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "")
                    contentValues.put(COLUMN_STRING_ELEMENT_VALUE, LEFT_MOUSE_VALUE)
                    contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 260)
                    contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 180)
                    contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES,
                        Gson().toJson(hashMapOf<String, Any>("isTrackpadMode" to true)))
                }
                MODE_TOUCH_VIEW -> {
                    contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "")
                    contentValues.put(COLUMN_INT_ELEMENT_MODE, 1)
                    contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 200)
                    contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 200)
                }
            }
            return contentValues
        }

        private fun baseInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_DIGITAL_MOVABLE_BUTTON)
            contentValues.put(COLUMN_STRING_ELEMENT_TEXT, "A")
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE, "k29")
            contentValues.put(COLUMN_INT_ELEMENT_MODE, 0) // 默认摇杆模式关闭
            contentValues.put(COLUMN_INT_ELEMENT_SENSE, 100)
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 100)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 100)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 100)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 100)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 24)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(contentValues)
            contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, 28)

            // --- 为 extra_attributes 设置默认的 JSON 值 ---
            val extraAttrs = HashMap<String, Any>()
            extraAttrs["isTrackpadMode"] = false // 默认触控板模式关闭
            contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES, Gson().toJson(extraAttrs))

            return contentValues
        }
    }

    /**
     * Listener interface to update registered observers.
     */
    interface DigitalMovableButtonListener {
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

    private var touchController: TouchController? = null
    private var pageDeviceController: PageDeviceController? = null
    private var digitalMovableButton: DigitalMovableButton? = null

    private var listener: DigitalMovableButtonListener? = null
    private var valueSendHandler: ElementController.SendEventHandler? = null
    private var text: String?
    private var value: String?
    private var radius: Int
    private var thick: Int
    private var normalColor: Int
    private var pressedColor: Int
    private var backgroundColor: Int
    // New member variables
    private var normalTextColor: Int
    private var pressedTextColor: Int
    private var textSizePercent: Int
    private val game: Game?

    private var enableTouch = 0 // 0 = 按钮, 1 = 摇杆。
    private var isTrackpadMode = false
    private var trackpadOutput = OUTPUT_MOUSE
    private var stickMinPercent = DEFAULT_STICK_MIN_PERCENT

    // Stick output state
    private var stickSendHandler: ElementController.SendEventHandler? = null
    private var stickLastTime = 0L
    private var stickVx = 0f
    private var stickVy = 0f
    private var stickPendingDx = 0f
    private var stickPendingDy = 0f
    private val stickIdleRunnable = Runnable { centerStick() }


    private var sense: Int


    private var lastX = 0f
    private var lastY = 0f

    // --- 用于摇杆模式 (Joystick Mode) ---
    private var isFirstTouch = true
    private var FirstTouchX = 0f
    private var FirstTouchY = 0f

    // --- 用于触控板模式 (Trackpad Mode) ---
    private val handler = Handler(Looper.getMainLooper())
    private var originalTouchX = 0f
    private var originalTouchY = 0f
    private var confirmedMove = false
    private var confirmedDrag = false
    private val dragTimerRunnable: Runnable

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
        this.touchController = touchController
        this.pageDeviceController = pageDeviceController
        this.digitalMovableButton = this
        this.game = context as? Game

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

        // Standard properties
        text = attributesMap.get(COLUMN_STRING_ELEMENT_TEXT) as String?
        radius = (attributesMap.get(COLUMN_INT_ELEMENT_RADIUS) as Long).toInt()
        thick = (attributesMap.get(COLUMN_INT_ELEMENT_THICK) as Long).toInt()
        normalColor = (attributesMap.get(COLUMN_INT_ELEMENT_NORMAL_COLOR) as Long).toInt()
        pressedColor = (attributesMap.get(COLUMN_INT_ELEMENT_PRESSED_COLOR) as Long).toInt()
        backgroundColor = (attributesMap.get(COLUMN_INT_ELEMENT_BACKGROUND_COLOR) as Long).toInt()
        value = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE) as String?
        sense = (attributesMap.get(COLUMN_INT_ELEMENT_SENSE) as Long).toInt()

        val modeObj = attributesMap.get(COLUMN_INT_ELEMENT_MODE)
        this.enableTouch = if (modeObj != null) (modeObj as Long).toInt() else 0

        // --- 读取并解析新的 extra_attributes JSON 列 ---
        val extraAttrObj = attributesMap.get(COLUMN_STRING_EXTRA_ATTRIBUTES)
        if (extraAttrObj is String) {
            val json = extraAttrObj as String
            // 使用 try-catch 块防止因 JSON 格式错误导致崩溃
            try {
                val gson = Gson()
                // 定义要解析的目标类型
                val type: Type = object : TypeToken<Map<String, Any>>() {}.type
                val extraAttrs: Map<String, Any>? = gson.fromJson(json, type)

                if (extraAttrs != null && extraAttrs.containsKey("isTrackpadMode")) {
                    // Gson 可能会将 JSON 的布尔值解析为 Boolean 对象
                    val trackpadValue = extraAttrs["isTrackpadMode"]
                    if (trackpadValue is Boolean) {
                        this.isTrackpadMode = trackpadValue
                    }
                }
                (extraAttrs?.get(EXTRA_TRACKPAD_OUTPUT) as? Number)?.let {
                    trackpadOutput = it.toInt().coerceIn(OUTPUT_MOUSE, OUTPUT_LEFT_STICK)
                }
                (extraAttrs?.get(EXTRA_STICK_MIN_PERCENT) as? Number)?.let {
                    stickMinPercent = it.toInt().coerceIn(0, MAX_STICK_MIN_PERCENT)
                }
            } catch (e: Exception) {
                // 如果 JSON 格式错误，打印错误日志并使用默认值继续运行
                e.printStackTrace()
            }
        }

        // 读取文本颜色等属性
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

        valueSendHandler = controller.getSendEventHandler(effectiveValue())
        stickSendHandler = stickHandlerFor(controller)
        listener = object : DigitalMovableButtonListener {
            override fun onClick() {
                valueSendHandler!!.sendEvent(true)
            }

            override fun onLongClick() {
            }

            override fun onRelease() {
                valueSendHandler!!.sendEvent(false)
            }
        }

        dragTimerRunnable = Runnable {
            if (confirmedMove) return@Runnable
            confirmedDrag = true
            listener!!.onClick()
            elementController.buttonVibrator()
            isPressed = true
            invalidate()
        }
    }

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
            canvas, w, h, density, text, effectiveValue(),
            textSizePercent, normalTextColor, pressedTextColor, pressProgress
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
        if (isTrackpadMode) {
            return handleTrackpadTouchEvent(event)
        } else if (enableTouch == 1) {
            return handleJoystickTouchEvent(event)
        } else { // enableTouch == 0
            return handleButtonTouchEvent(event)
        }
    }

    private fun handleTrackpadTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                originalTouchX = event.x
                originalTouchY = event.y
                confirmedMove = false
                confirmedDrag = false
                stickLastTime = event.eventTime
                stickVx = 0f
                stickVy = 0f
                handler.postDelayed(dragTimerRunnable, DRAG_TIME_THRESHOLD.toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.x - lastX
                val deltaY = event.y - lastY
                if (!confirmedMove && !confirmedDrag) {
                    val moveDistance = Math.hypot((event.x - originalTouchX).toDouble(), (event.y - originalTouchY).toDouble()).toFloat()
                    if (moveDistance > TAP_MOVEMENT_THRESHOLD) {
                        confirmedMove = true
                        handler.removeCallbacks(dragTimerRunnable)
                    }
                }
                if (confirmedMove || confirmedDrag) {
                    if (trackpadOutput == OUTPUT_MOUSE) {
                        touchController!!.mouseMove(deltaX, deltaY, 0.01 * sense)
                    } else {
                        feedStick(deltaX, deltaY, event.eventTime)
                    }
                } else {
                    stickLastTime = event.eventTime
                }
                lastX = event.x
                lastY = event.y
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(dragTimerRunnable)
                if (trackpadOutput != OUTPUT_MOUSE) centerStick()
                if (confirmedDrag) {
                    listener!!.onRelease()
                } else if (!confirmedMove) {
                    elementController.buttonVibrator()
                    listener!!.onClick()
                    handler.postDelayed({ listener!!.onRelease() }, 50)
                }
                isPressed = false
                invalidate()
                return true
            }
        }
        return false
    }

    /**
     * Turns finger speed into stick tilt, the way a mouse turns hand speed into camera
     * speed: faster swipes tilt further, and the stick springs back once the finger stops.
     * The minimum tilt lifts small movements past the game's own stick dead zone.
     */
    private fun feedStick(dx: Float, dy: Float, eventTime: Long) {
        val sendHandler = stickSendHandler ?: return
        // The same move can reach this element more than once, and touch samples can come
        // closer together than a millisecond or two. Gather movement until a few ms have
        // passed, so a repeated or too-close sample doesn't read as "finger stopped".
        stickPendingDx += dx
        stickPendingDy += dy
        val elapsed = eventTime - stickLastTime
        if (elapsed < STICK_MIN_SAMPLE_MS) return
        val density = resources.displayMetrics.density
        val dt = elapsed.coerceAtMost(50L).toFloat()
        stickLastTime = eventTime
        val moveX = stickPendingDx
        val moveY = stickPendingDy
        stickPendingDx = 0f
        stickPendingDy = 0f
        stickVx += (moveX / density / dt - stickVx) * STICK_SMOOTHING
        stickVy += (moveY / density / dt - stickVy) * STICK_SMOOTHING
        val fullSpeed = STICK_FULL_SPEED_DP_PER_MS * 100f / sense.coerceAtLeast(1)
        var x = stickVx / fullSpeed
        var y = -stickVy / fullSpeed
        val magnitude = Math.hypot(x.toDouble(), y.toDouble()).toFloat()
        if (magnitude < 0.01f) {
            x = 0f
            y = 0f
        } else {
            val min = stickMinPercent / 100f
            val target = (min + (1f - min) * magnitude).coerceAtMost(1f)
            x = x / magnitude * target
            y = y / magnitude * target
        }
        sendHandler.sendEvent((x * 0x7FFE).toInt(), (y * 0x7FFE).toInt())
        handler.removeCallbacks(stickIdleRunnable)
        handler.postDelayed(stickIdleRunnable, STICK_IDLE_MS)
    }

    private fun centerStick() {
        handler.removeCallbacks(stickIdleRunnable)
        stickVx = 0f
        stickVy = 0f
        stickPendingDx = 0f
        stickPendingDy = 0f
        stickSendHandler?.sendEvent(0, 0)
    }

    private fun stickHandlerFor(controller: ElementController): ElementController.SendEventHandler? =
        when (trackpadOutput) {
            OUTPUT_RIGHT_STICK -> controller.getSendEventHandler("RS")
            OUTPUT_LEFT_STICK -> controller.getSendEventHandler("LS")
            else -> null
        }

    /** The key a tap sends: a mouse trackpad always clicks the left button. */
    private fun effectiveValue(): String? =
        if (isTrackpadMode && trackpadOutput == OUTPUT_MOUSE) LEFT_MOUSE_VALUE else value

    private fun currentMode(): Int = when {
        isTrackpadMode -> MODE_TRACKPAD
        enableTouch == 1 -> MODE_TOUCH_VIEW
        else -> MODE_AIM
    }

    private fun refreshSendHandlers() {
        centerStick()
        valueSendHandler = elementController.getSendEventHandler(effectiveValue())
        stickSendHandler = stickHandlerFor(elementController)
    }

    private fun handleButtonTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                elementController.buttonVibrator()
                lastX = event.x
                lastY = event.y
                isPressed = true
                onClickCallback()
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.x - lastX
                val deltaY = event.y - lastY
                touchController!!.mouseMove(deltaX, deltaY, 0.01 * sense)
                lastX = event.x
                lastY = event.y
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                isPressed = false
                onReleaseCallback()
                invalidate()
                return true
            }
        }
        return true
    }

    private fun handleJoystickTouchEvent(event: MotionEvent): Boolean {
        val activeGame = game ?: return true
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                elementController.buttonVibrator()
                isPressed = true
                onClickCallback()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                isPressed = false
                onReleaseCallback()
                invalidate()
            }
        }
        if (isFirstTouch) {
            isFirstTouch = false
            FirstTouchX = event.x
            FirstTouchY = event.y
        }
        val touchXTemp: Float
        val touchYTemp: Float
        touchXTemp = (activeGame.streamView.width / 2 + (event.x - FirstTouchX) * sense * 0.01).toFloat()
        touchYTemp = (activeGame.streamView.height / 2 + (event.y - FirstTouchY) * sense * 0.01).toFloat()
        val EventTemp = MotionEvent.obtain(event.downTime, event.eventTime, action, touchXTemp, touchYTemp, event.pressure, event.size, event.metaState, event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags)
        if (touchXTemp < 0 || touchXTemp > activeGame.streamView.width || touchYTemp < 0 || touchYTemp > activeGame.streamView.height) {
            FirstTouchX = event.x
            FirstTouchY = event.y
            EventTemp.action = MotionEvent.ACTION_CANCEL
        }
        try {
            activeGame.getHandleMotionEvent(activeGame.streamView, EventTemp)
        } catch (e: NullPointerException) {
            println("NullPointerException")
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            FirstTouchX = 0f
            FirstTouchY = 0f
            isFirstTouch = true
        }
        return true
    }

    override fun save() {
        val contentValues = ContentValues()

        contentValues.put(COLUMN_STRING_ELEMENT_TEXT, text)
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE, value)
        contentValues.put(COLUMN_INT_ELEMENT_MODE, enableTouch)
        contentValues.put(COLUMN_INT_ELEMENT_SENSE, sense)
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
        contentValues.put(COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR, normalTextColor)
        contentValues.put(COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR, pressedTextColor)
        contentValues.put(COLUMN_INT_ELEMENT_TEXT_SIZE_PERCENT, textSizePercent)

        // --- 合并保存 extra_attributes，保留材质/图标/锚点等通用字段 ---
        setCrownExtra("isTrackpadMode", isTrackpadMode)
        setCrownExtra(EXTRA_TRACKPAD_OUTPUT, trackpadOutput)
        setCrownExtra(EXTRA_STICK_MIN_PERCENT, stickMinPercent)
        contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())

        elementController.updateElement(elementId!!, contentValues)
    }

    override fun kind() = when (currentMode()) {
        MODE_TRACKPAD -> Inspector.Kind(R.string.deck_add_trackpad, R.drawable.gl_ic_hand)
        MODE_TOUCH_VIEW -> Inspector.Kind(R.string.deck_add_touch_view, R.drawable.gl_ic_eye)
        else -> Inspector.Kind(R.string.deck_add_aim, R.drawable.gl_ic_move)
    }

    override fun Inspector.describe() {
        // A mouse trackpad always taps the left button, so its key can't be changed
        basics({ text }, { setElementText(it) }, ::effectiveValue, ::supportsPrimaryKeyBinding)
        card(R.string.movable_mode_label) {
            // In the order of MODE_* and OUTPUT_*
            pick(0, listOf(R.string.movable_mode_aim, R.string.movable_mode_trackpad, R.string.movable_mode_touch_view), ::currentMode, ::setMode)
            note {
                context.getString(when (currentMode()) {
                    MODE_TRACKPAD -> R.string.movable_mode_trackpad_hint
                    MODE_TOUCH_VIEW -> R.string.movable_mode_touch_view_hint
                    else -> R.string.movable_mode_aim_hint
                })
            }
            whenever({ isTrackpadMode }) {
                pick(R.string.movable_output_label, listOf(R.string.movable_output_mouse, R.string.movable_output_right_stick,
                    R.string.movable_output_left_stick), { trackpadOutput }) {
                    trackpadOutput = it
                    refreshSendHandlers()
                    invalidate()
                }
            }
            whenever({ isTrackpadMode && trackpadOutput != OUTPUT_MOUSE }) {
                note { context.getString(R.string.movable_output_stick_hint) }
                number(R.string.deck_in_min_tilt, 0..MAX_STICK_MIN_PERCENT, { stickMinPercent }, { "$it%" }) { stickMinPercent = it }
                note { context.getString(R.string.movable_stick_min_hint) }
            }
            number(R.string.deck_in_sense, 0..500, { sense }) { setElementSense(it) }
        }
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
        valueSendHandler = elementController.getSendEventHandler(effectiveValue())
    }

    private fun setMode(mode: Int) {
        isTrackpadMode = mode == MODE_TRACKPAD
        enableTouch = if (mode == MODE_TOUCH_VIEW) 1 else 0
        refreshSendHandlers()
        invalidate()
    }

    protected fun setElementSense(sense: Int) {
        this.sense = sense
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
        invalidate() // Added invalidate() for immediate visual feedback
    }

    fun setElementBackgroundColor(backgroundColor: Int) {
        this.backgroundColor = backgroundColor
        invalidate()
    }

    // New setters for text properties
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
        style.radius?.let { radius = it.coerceAtMost(minOf(getElementWidth(), getElementHeight()) / 2) }
        style.thick?.let { thick = it }
        style.textSizePercent?.let { textSizePercent = it }
        invalidate()
        updatePage()
    }

    override fun getOverallOpacityPercent(): Int {
        return ((Color.alpha(normalColor) * 100 + 127) / 255).coerceIn(10, 100)
    }

    override fun setOverallOpacityPercent(percent: Int) {
        val p = percent.coerceIn(10, 100)
        val borderAlpha = (p * 255f / 100f).toInt().coerceIn(25, 255)
        val pressedAlpha = maxOf(borderAlpha, (borderAlpha * 1.15f).toInt().coerceAtMost(255))
        val bgAlpha = if (Color.alpha(backgroundColor) == 0) 0 else groundAlpha(p, 0x48)
        val textAlpha = (p * 255f / 100f).toInt().coerceIn(50, 255)
        normalColor = (normalColor and 0x00FFFFFF) or (borderAlpha shl 24)
        pressedColor = (pressedColor and 0x00FFFFFF) or (pressedAlpha shl 24)
        backgroundColor = (backgroundColor and 0x00FFFFFF) or (bgAlpha shl 24)
        normalTextColor = (normalTextColor and 0x00FFFFFF) or (textAlpha shl 24)
        pressedTextColor = (pressedTextColor and 0x00FFFFFF) or (textAlpha shl 24)
        invalidate()
        updatePage()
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

    override fun supportsPrimaryKeyBinding(): Boolean = !(isTrackpadMode && trackpadOutput == OUTPUT_MOUSE)

    override fun bindPrimaryKey(valueTag: String, label: String) {
        if (supportsPrimaryKeyBinding()) {
            setElementValue(valueTag)
        }
        setElementText(label)
        updatePage()
        save()
    }

    override fun getPrimaryKeyValue(): String? = effectiveValue()
}
