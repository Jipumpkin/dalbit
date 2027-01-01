/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//手柄摇杆
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent

import com.limelight.R
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper

class AnalogStick(attributesMap: Map<String, Any>,
                  controller: ElementController,
                  context: Context) : Element(attributesMap, controller, context) {
    companion object {
        private const val COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS = Element.COLUMN_INT_ELEMENT_SENSE

        /**
         * outer radius size in percent of the ui element
         */
        const val SIZE_RADIUS_COMPLETE = 90
        /**
         * analog stick size in percent of the ui element
         */
        const val SIZE_RADIUS_ANALOG_STICK = 90
        /**
         * dead zone size in percent of the ui element
         */
        const val SIZE_RADIUS_DEADZONE = 90
        /**
         * time frame for a double click
         */
        const val timeoutDoubleClick = 350L

        /**
         * touch down time until the deadzone is lifted to allow precise movements with the analog sticks
         */
        const val timeoutDeadzone = 150L

        private const val MIDDLE_PULSE_MS = 180L
        private const val MIDDLE_PULSE_DEPTH = 0.10f

        private fun getMovementRadius(x: Float, y: Float): Double {
            return Math.sqrt((x * x + y * y).toDouble())
        }

        private fun getAngle(way_x: Float, way_y: Float): Double {
            // prevent divisions by zero for corner cases
            if (way_x == 0f) {
                return if (way_y < 0) 0.0 else Math.PI
            } else if (way_y == 0f) {
                if (way_x > 0) {
                    return Math.PI * 3 / 2
                } else if (way_x < 0) {
                    return Math.PI * 1 / 2
                }
            }
            // return correct calculated angle for each quadrant
            return if (way_x > 0) {
                if (way_y < 0) {
                    // first quadrant
                    3 * Math.PI / 2 + Math.atan((-way_y / way_x).toDouble())
                } else {
                    // second quadrant
                    Math.PI + Math.atan((way_x / way_y).toDouble())
                }
            } else {
                if (way_y > 0) {
                    // third quadrant
                    Math.PI / 2 + Math.atan((way_y / -way_x).toDouble())
                } else {
                    // fourth quadrant
                    0.0 + Math.atan((-way_x / -way_y).toDouble())
                }
            }
        }

        @JvmStatic
        @JvmOverloads
        fun getInitialInfo(digital: Boolean = false): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_ANALOG_STICK)
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE, "LS")
            contentValues.put(COLUMN_STRING_ELEMENT_UP_VALUE, "k51")
            contentValues.put(COLUMN_STRING_ELEMENT_DOWN_VALUE, "k47")
            contentValues.put(COLUMN_STRING_ELEMENT_LEFT_VALUE, "k29")
            contentValues.put(COLUMN_STRING_ELEMENT_RIGHT_VALUE, "k32")
            contentValues.put(COLUMN_STRING_ELEMENT_MIDDLE_VALUE, if (digital) "k59" else "g64")
            contentValues.put(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS, 30)
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 200)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 200)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 400)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 400)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 100)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            contentValues.put(COLUMN_INT_ELEMENT_NORMAL_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultNormalColor)
            contentValues.put(COLUMN_INT_ELEMENT_PRESSED_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultPressedColor)
            contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultBackgroundColor)
            contentValues.put(COLUMN_INT_ELEMENT_MODE, 0)
            if (digital) {
                contentValues.put(
                    COLUMN_STRING_EXTRA_ATTRIBUTES,
                    """{"$CROWN_EXTRA_STICK_INPUT_MODE":"${DynamicStickLogic.INPUT_MODE_DIGITAL}"}"""
                )
            }
            return contentValues
        }
    }

    /**
     * Listener interface to update registered observers.
     */
    interface AnalogStickListener {
        /**
         * onMovement event will be fired on real analog stick movement (outside of the deadzone).
         *
         * @param x horizontal position, value from -1.0 ... 0 .. 1.0
         * @param y vertical position, value from -1.0 ... 0 .. 1.0
         */
        fun onMovement(x: Float, y: Float)

        /**
         * onClick event will be fired on click on the analog stick
         */
        fun onClick()

        /**
         * onDoubleClick event will be fired on a double click in a short time frame on the analog
         * stick.
         */
        fun onDoubleClick()

        /**
         * onRevoke event will be fired on unpress of the analog stick.
         */
        fun onRevoke()
    }

    /**
     * Movement states of the analog sick.
     */
    private enum class STICK_STATE {
        NO_MOVEMENT,
        MOVED_IN_DEAD_ZONE,
        MOVED_ACTIVE
    }

    /**
     * Click type states.
     */
    private enum class CLICK_STATE {
        SINGLE,
        DOUBLE
    }

    private var moveMode = 0 // 0: 绝对位置模式, 1: 相对移动模式

    /**
     * configuration if the analog stick should be displayed as circle or square
     */
    private val circle_stick = true // TODO: implement square sick for simulations

    /**
     * outer radius, this size will be automatically updated on resize
     */
    private var radius_complete = 0f
    /**
     * analog stick radius, this size will be automatically updated on resize
     */
    private var radius_analog_stick = 0f
    /**
     * dead zone radius, this size will be automatically updated on resize
     */
    private var radius_dead_zone = 0f

    /**
     * horizontal position in relation to the center of the element
     */
    private var relative_x = 0f
    /**
     * vertical position in relation to the center of the element
     */
    private var relative_y = 0f

    private var movement_radius = 0.0
    private var movement_angle = 0.0

    private var position_stick_x = 0f
    private var position_stick_y = 0f

    private var isFirstTouch = true
    private var FirstTouchX = 0f
    private var FirstTouchY = 0f

    private var superConfigDatabaseHelper: SuperConfigDatabaseHelper? = null
    private var analogStick: AnalogStick? = null

    private var middleValueSendHandler: ElementController.SendEventHandler? = null
    private var edgeClickSendHandler: ElementController.SendEventHandler? = null
    private var valueSendHandler: ElementController.SendEventHandler? = null
    private var upValueSendHandler: ElementController.SendEventHandler? = null
    private var downValueSendHandler: ElementController.SendEventHandler? = null
    private var leftValueSendHandler: ElementController.SendEventHandler? = null
    private var rightValueSendHandler: ElementController.SendEventHandler? = null
    private var middleValue: String? = null
    private var value: String? = null
    private var upValue: String? = null
    private var downValue: String? = null
    private var leftValue: String? = null
    private var rightValue: String? = null
    private var text: String? = null
    private var radius = 0
    private var deadZoneRadius = 0 //dead zone radius
    private var thick = 0
    private var digitalMode: Boolean = false
    private var upIsPressed = false
    private var downIsPressed = false
    private var leftIsPressed = false
    private var rightIsPressed = false


    private val paintStick = Paint()
    private val paintBackground = Paint()
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var stick_state = AnalogStick.STICK_STATE.NO_MOVEMENT
    private var click_state = AnalogStick.CLICK_STATE.SINGLE

    private var listener: AnalogStickListener? = null
    private var timeLastClick: Long = 0
    private var doubleTapHeld = false
    private var middleSent = false
    private var edgeSent = false
    private var edgeClickEnabled: Boolean = crownExtraBoolean(CROWN_EXTRA_EDGE_CLICK) ?: false
    private var edgeClickValue: String? = crownExtraString(CROWN_EXTRA_EDGE_CLICK_VALUE)
    private var edgeClickInPercent: Int = StickEdgeClick.DEFAULT_IN_PERCENT
    private var edgeClickOutPercent: Int = StickEdgeClick.DEFAULT_OUT_PERCENT
    private val edgeClick = StickEdgeClick()
    private var middlePulseStartedAt = 0L

    init {
        // reset stick position
        position_stick_x = (width / 2).toFloat()
        position_stick_y = (height / 2).toFloat()

        this.analogStick = this

        val displayMetrics = controlDisplayMetrics()
        centralXMax = displayMetrics.widthPixels
        centralXMin = 0
        centralYMax = displayMetrics.heightPixels
        centralYMin = 0
        widthMax = displayMetrics.widthPixels
        widthMin = 100
        heightMax = displayMetrics.heightPixels
        heightMin = 100

        paintBackground.style = Paint.Style.FILL
        paintStick.style = Paint.Style.STROKE
        paintEdit.style = Paint.Style.STROKE
        paintEdit.strokeWidth = EDIT_OUTLINE_WIDTH_DP * resources.displayMetrics.density
        paintEdit.pathEffect = DashPathEffect(FloatArray(2) { EDIT_OUTLINE_DASH_DP * resources.displayMetrics.density }, 0f)
        radius = (attributesMap.get(COLUMN_INT_ELEMENT_RADIUS) as? Number)?.toInt() ?: 100
        deadZoneRadius = (attributesMap.get(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS) as? Number)?.toInt() ?: 30
        thick = (attributesMap.get(COLUMN_INT_ELEMENT_THICK) as? Number)?.toInt() ?: 5
        middleValue = attributesMap.get(COLUMN_STRING_ELEMENT_MIDDLE_VALUE) as? String
        value = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE) as? String
        upValue = attributesMap.get(COLUMN_STRING_ELEMENT_UP_VALUE) as? String
        downValue = attributesMap.get(COLUMN_STRING_ELEMENT_DOWN_VALUE) as? String
        leftValue = attributesMap.get(COLUMN_STRING_ELEMENT_LEFT_VALUE) as? String
        rightValue = attributesMap.get(COLUMN_STRING_ELEMENT_RIGHT_VALUE) as? String
        text = attributesMap.get(COLUMN_STRING_ELEMENT_TEXT) as? String
        moveMode = (attributesMap.get(COLUMN_INT_ELEMENT_MODE) as? Number)?.toInt() ?: 0
        if (radius == 0) radius = 100
        if (thick == 0) thick = 5
        if (middleValue == null) middleValue = if (elementType == ELEMENT_TYPE_DIGITAL_STICK) "k59" else "g64"
        digitalMode = DynamicStickLogic.isDigitalMode(
            crownExtraString(CROWN_EXTRA_STICK_INPUT_MODE),
            elementType == ELEMENT_TYPE_DIGITAL_STICK
        )
        if (value.isNullOrEmpty() || value == "null") value = "LS"
        if (digitalMode &&
            upValue.isNullOrEmpty() && downValue.isNullOrEmpty() &&
            leftValue.isNullOrEmpty() && rightValue.isNullOrEmpty()
        ) {
            upValue = "k51"
            downValue = "k47"
            leftValue = "k29"
            rightValue = "k32"
        }
        val (inPct, outPct) = StickEdgeClick.normalizeThresholds(
            crownExtraInt(CROWN_EXTRA_EDGE_CLICK_IN, StickEdgeClick.DEFAULT_IN_PERCENT),
            crownExtraInt(CROWN_EXTRA_EDGE_CLICK_OUT, StickEdgeClick.DEFAULT_OUT_PERCENT)
        )
        edgeClickInPercent = inPct
        edgeClickOutPercent = outPct
        middleValueSendHandler = controller.getSendEventHandler(middleValue)
        upValueSendHandler = controller.getSendEventHandler(upValue)
        downValueSendHandler = controller.getSendEventHandler(downValue)
        leftValueSendHandler = controller.getSendEventHandler(leftValue)
        rightValueSendHandler = controller.getSendEventHandler(rightValue)
        edgeClickSendHandler = controller.getSendEventHandler(effectiveEdgeClickKey())
        updateStickGeometry()

        valueSendHandler = controller.getSendEventHandler(value)

        listener = object : AnalogStickListener {
            override fun onMovement(x: Float, y: Float) {
                if (digitalMode) {
                    applyDigitalDirections(DynamicStickLogic.evaluateDigitalDirections(x, y, deadZoneRadius))
                } else {
                    valueSendHandler?.sendEvent((x * 0x7FFE).toInt(), (y * 0x7FFE).toInt())
                }
            }

            override fun onClick() {
                elementController.buttonVibrator()
            }

            override fun onDoubleClick() {
                doubleTapHeld = true
                syncHeldKeys()
            }

            override fun onRevoke() {
                doubleTapHeld = false
                edgeClick.release()
                syncHeldKeys()
            }
        }
    }

    private fun notifyOnMovement(x: Float, y: Float) {
        // notify listeners
        listener!!.onMovement(x, y)
    }

    private fun notifyOnClick() {
        // notify listeners
        listener!!.onClick()
    }

    private fun notifyOnDoubleClick() {
        // notify listeners
        listener!!.onDoubleClick()
    }

    private fun notifyOnRevoke() {
        // notify listeners
        listener!!.onRevoke()
    }

    override fun onElementDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val outerR = radius_complete.coerceAtLeast(10f)
        val isMoving = stick_state === AnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE ||
            stick_state === AnalogStick.STICK_STATE.MOVED_ACTIVE
        val knobX = if (isMoving) position_stick_x else cx
        val knobY = if (isMoving) position_stick_y else cy
        val showDeadZone = elementController.getMode() === ElementController.Mode.Edit

        surfaceRenderer.drawStickBase(canvas, cx, cy, outerR, density, glassTint, opacity)
        if (showDeadZone) surfaceRenderer.drawStickDeadZone(canvas, cx, cy, radius_dead_zone, density, opacity)
        val pulseT = middlePulseProgress()
        if (pulseT >= 0f) {
            surfaceRenderer.drawStickMiddlePulse(canvas, cx, cy, outerR, density, opacity, pulseT)
        }
        if (middleSent || edgeSent) {
            surfaceRenderer.drawStickMiddleHeldRing(canvas, cx, cy, outerR, density, opacity)
        }
        val capRadius = maxOf(radius_analog_stick, outerR * 0.27f)
        val capScale = if (pulseT >= 0f) 1f - MIDDLE_PULSE_DEPTH * Math.sin(pulseT * Math.PI).toFloat() else 1f
        surfaceRenderer.drawStickCap(canvas, knobX, knobY, capRadius, density, opacity, capScale)
        surfaceRenderer.drawStickKnobContent(
            canvas, knobX, knobY, capRadius * capScale, density,
            text, crownIconId(), resolvedContentMode(null), 38, opacity,
            keyLabel = if (digitalMode) null else value,
        )

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Select ||
            (mode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val inset = 1.5f * density
            rect.set(inset, inset, w - inset, h - inset)
            paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
            drawEditOutline(canvas, rect, outerR, paintEdit)
        }
    }

    private fun middlePulseProgress(): Float {
        if (middlePulseStartedAt <= 0L) return -1f
        val t = (SystemClock.uptimeMillis() - middlePulseStartedAt) / MIDDLE_PULSE_MS.toFloat()
        if (t >= 1f) return -1f
        postInvalidateOnAnimation()
        return t
    }

    private fun updatePosition(eventTime: Long) {
        // get 100% way
        val complete = radius_complete - radius_analog_stick

        // calculate relative way
        val correlated_y = (Math.sin(Math.PI / 2 - movement_angle) * movement_radius).toFloat()
        val correlated_x = (Math.cos(Math.PI / 2 - movement_angle) * movement_radius).toFloat()

        // update positions
        position_stick_x = width * 0.5f - correlated_x
        position_stick_y = height * 0.5f - correlated_y

        // Stay active even if we're back in the deadzone because we know the user is actively
        // giving analog stick input and we don't want to snap back into the deadzone.
        // We also release the deadzone if the user keeps the stick pressed for a bit to allow
        // them to make precise movements.
        stick_state = if (stick_state === AnalogStick.STICK_STATE.MOVED_ACTIVE ||
            movement_radius > radius_dead_zone
        ) AnalogStick.STICK_STATE.MOVED_ACTIVE else AnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE

        //  trigger move event if state active
        if (stick_state === AnalogStick.STICK_STATE.MOVED_ACTIVE) {
            notifyOnMovement(-correlated_x / complete, correlated_y / complete)
        }
        val ratio = if (complete > 0f) (movement_radius / complete).coerceIn(0.0, 1.0) else 0.0
        if (edgeClick.update(edgeClickEnabled, ratio, edgeClickInPercent, edgeClickOutPercent)) syncHeldKeys()
    }

    private fun effectiveEdgeClickKey(): String =
        if (digitalMode) {
            edgeClickValue ?: middleValue?.takeIf { it.isNotEmpty() && it != "null" } ?: "k59"
        } else {
            StickEdgeClick.resolveKey(edgeClickValue, value)
        }

    private fun applyDigitalDirections(dirs: DynamicStickLogic.DigitalDirections) {
        if (dirs.left != leftIsPressed) {
            leftValueSendHandler?.sendEvent(dirs.left)
            leftIsPressed = dirs.left
        }
        if (dirs.right != rightIsPressed) {
            rightValueSendHandler?.sendEvent(dirs.right)
            rightIsPressed = dirs.right
        }
        if (dirs.up != upIsPressed) {
            upValueSendHandler?.sendEvent(dirs.up)
            upIsPressed = dirs.up
        }
        if (dirs.down != downIsPressed) {
            downValueSendHandler?.sendEvent(dirs.down)
            downIsPressed = dirs.down
        }
    }

    private fun releaseDigitalDirections() {
        applyDigitalDirections(DynamicStickLogic.DigitalDirections())
    }

    private fun syncHeldKeys() {
        val sameKey = effectiveEdgeClickKey() == middleValue
        val wantMiddle = if (sameKey) doubleTapHeld || edgeClick.isActive else doubleTapHeld
        val wantEdge = if (sameKey) false else edgeClick.isActive
        var changed = false
        if (wantMiddle != middleSent) {
            middleSent = wantMiddle
            middleValueSendHandler?.sendEvent(wantMiddle)
            if (wantMiddle) {
                elementController.buttonVibrator()
                middlePulseStartedAt = SystemClock.uptimeMillis()
            }
            changed = true
        }
        if (wantEdge != edgeSent) {
            edgeSent = wantEdge
            edgeClickSendHandler?.sendEvent(wantEdge)
            if (wantEdge) {
                elementController.buttonVibrator()
                middlePulseStartedAt = SystemClock.uptimeMillis()
            }
            changed = true
        }
        if (changed) invalidate()
    }

    override fun onModeChanged(newMode: ElementController.Mode) {
        if (newMode != ElementController.Mode.Normal) {
            doubleTapHeld = false
            edgeClick.release()
            syncHeldKeys()
            releaseDigitalDirections()
            if (!digitalMode) valueSendHandler?.sendEvent(0, 0)
        }
        super.onModeChanged(newMode)
    }

    override fun releaseLatchedInput() {
        doubleTapHeld = false
        edgeClick.release()
        syncHeldKeys()
        releaseDigitalDirections()
        if (!digitalMode) valueSendHandler?.sendEvent(0, 0)
    }

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        // save last click state
        val lastClickState = click_state

        if (isFirstTouch) {
            isFirstTouch = false
            FirstTouchX = event.x
            FirstTouchY = event.y
        }

        // get absolute way for each axis
        if (moveMode == 1) {
            relative_x = event.x - FirstTouchX
            relative_y = event.y - FirstTouchY
        } else {
            relative_x = event.x - width * 0.5f
            relative_y = event.y - height * 0.5f
        }

        // get radius and angel of movement from center
        movement_radius = getMovementRadius(relative_x, relative_y)
        movement_angle = getAngle(relative_x, relative_y)

        // pass touch event to parent if out of outer circle
        if (movement_radius > radius_complete && !isPressed) return false

        // chop radius if out of outer circle or near the edge
        if (movement_radius > radius_complete - radius_analog_stick) {
            movement_radius = (radius_complete - radius_analog_stick).toDouble()
        }

        // handle event depending on action
        when (event.actionMasked) {
            // down event (touch event)
            MotionEvent.ACTION_DOWN -> {
                // set to dead zoned, will be corrected in update position if necessary
                stick_state = AnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE
                // check for double click
                if (lastClickState === AnalogStick.CLICK_STATE.SINGLE &&
                    event.eventTime - timeLastClick <= timeoutDoubleClick
                ) {
                    click_state = AnalogStick.CLICK_STATE.DOUBLE
                    notifyOnDoubleClick()
                } else {
                    click_state = AnalogStick.CLICK_STATE.SINGLE
                    notifyOnClick()
                }
                // reset last click timestamp
                timeLastClick = event.eventTime
                // set item pressed and update
                isPressed = true
            }
            // up event (revoke touch)
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                isPressed = false
                FirstTouchX = 0f
                FirstTouchY = 0f
                isFirstTouch = true
            }
        }

        if (isPressed) {
            // when is pressed calculate new positions (will trigger movement if necessary)
            updatePosition(event.eventTime)
        } else {
            stick_state = AnalogStick.STICK_STATE.NO_MOVEMENT
            notifyOnRevoke()

            // not longer pressed reset analog stick
            notifyOnMovement(0f, 0f)
        }
        // refresh view
        invalidate()
        // accept the touch event
        return true
    }

    override fun kind() = Inspector.Kind(R.string.deck_add_stick, R.drawable.gl_ic_gamepad)

    override fun Inspector.describe() {
        follow { digitalMode }
        card(R.string.deck_in_basic) {
            pick(
                R.string.deck_stick_mode,
                listOf(R.string.deck_stick_mode_analog, R.string.deck_stick_mode_digital),
                { if (digitalMode) 1 else 0 }
            ) { setDigitalMode(it == 1) }
            whenever({ !digitalMode }) {
                pick(0, listOf(R.string.layout_page_analog_stick_text_4e6d6, R.string.layout_page_analog_stick_text_faf56),
                    { if (value == "RS") 1 else 0 }) { setElementValue(if (it == 1) "RS" else "LS") }
            }
            words(R.string.deck_in_name, { text }, { if (digitalMode) "" else value }) { setElementText(it) }
            key(context.getString(R.string.deck_in_middle), { middleValue }) { value, _ -> setElementMiddleValue(value) }
            icon()
            switch(R.string.deck_in_from_touch, R.string.deck_in_from_touch_hint, { moveMode == 1 }) { moveMode = if (it) 1 else 0 }
            switch(R.string.deck_in_edge_click, R.string.deck_in_edge_click_hint, { edgeClickEnabled }) { setEdgeClickEnabled(it) }
            whenever({ edgeClickEnabled }) {
                key(context.getString(R.string.deck_in_edge_click_key), { effectiveEdgeClickKey() },
                    onRemove = { once { setEdgeClickValue(null) } }) { value, _ -> setEdgeClickValue(value) }
                number(R.string.deck_in_edge_click_in, StickEdgeClick.MIN_IN_PERCENT..StickEdgeClick.MAX_PERCENT,
                    { edgeClickInPercent }, { "$it%" }) { setEdgeClickInPercent(it) }
                number(R.string.deck_in_edge_click_out, { StickEdgeClick.MIN_OUT_PERCENT }, { edgeClickInPercent },
                    { edgeClickOutPercent }, say = { "$it%" }) { setEdgeClickOutPercent(it) }
            }
        }
        if (digitalMode) {
            card(R.string.deck_in_ways) {
                key(context.getString(R.string.direction_up), { upValue }) { value, _ -> setElementUpValue(value) }
                key(context.getString(R.string.direction_down), { downValue }) { value, _ -> setElementDownValue(value) }
                key(context.getString(R.string.direction_left), { leftValue }) { value, _ -> setElementLeftValue(value) }
                key(context.getString(R.string.direction_right), { rightValue }) { value, _ -> setElementRightValue(value) }
            }
        }
        card(R.string.deck_size_title, beside = true) {
            number(R.string.deck_in_radius, { minOf(widthRange.first, heightRange.first) / 2 }, { reach(minOf(widthMax, heightMax) / 2, radius) },
                { radius }, most = { minOf(widthMax, heightMax) / 2 }) { setElementRadius(it) }
            number(R.string.deck_in_dead_zone, 0..100, { deadZoneRadius }, { "$it%" }) { setElementDeadZoneRadius(it) }
            opacity()
            glass()
        }
        advanced {
            position()
            layer()
            styles()
        }
    }

    override fun save() {
        val contentValues = ContentValues()
        contentValues.put(COLUMN_STRING_ELEMENT_VALUE, value)
        contentValues.put(COLUMN_STRING_ELEMENT_UP_VALUE, upValue)
        contentValues.put(COLUMN_STRING_ELEMENT_DOWN_VALUE, downValue)
        contentValues.put(COLUMN_STRING_ELEMENT_LEFT_VALUE, leftValue)
        contentValues.put(COLUMN_STRING_ELEMENT_RIGHT_VALUE, rightValue)
        contentValues.put(COLUMN_STRING_ELEMENT_MIDDLE_VALUE, middleValue)
        contentValues.put(COLUMN_STRING_ELEMENT_TEXT, text)
        contentValues.put(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS, deadZoneRadius)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_RADIUS, radius)
        contentValues.put(COLUMN_INT_ELEMENT_THICK, thick)
        contentValues.put(COLUMN_INT_ELEMENT_MODE, moveMode)
        setCrownExtra(
            CROWN_EXTRA_STICK_INPUT_MODE,
            if (digitalMode) DynamicStickLogic.INPUT_MODE_DIGITAL else DynamicStickLogic.INPUT_MODE_ANALOG
        )
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK, if (edgeClickEnabled) true else null)
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_VALUE, edgeClickValue)
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_IN, edgeClickInPercent.takeIf { it != StickEdgeClick.DEFAULT_IN_PERCENT })
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_OUT, edgeClickOutPercent.takeIf { it != StickEdgeClick.DEFAULT_OUT_PERCENT })
        contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
        elementController.updateElement(elementId!!, contentValues)
    }

    fun setDigitalMode(digital: Boolean) {
        if (digitalMode == digital) return
        releaseDigitalDirections()
        if (!digitalMode) valueSendHandler?.sendEvent(0, 0)
        doubleTapHeld = false
        edgeClick.release()
        syncHeldKeys()
        digitalMode = digital
        if (digitalMode &&
            upValue.isNullOrEmpty() && downValue.isNullOrEmpty() &&
            leftValue.isNullOrEmpty() && rightValue.isNullOrEmpty()
        ) {
            setElementUpValue("k51")
            setElementDownValue("k47")
            setElementLeftValue("k29")
            setElementRightValue("k32")
        }
        setCrownExtra(
            CROWN_EXTRA_STICK_INPUT_MODE,
            if (digital) DynamicStickLogic.INPUT_MODE_DIGITAL else DynamicStickLogic.INPUT_MODE_ANALOG
        )
        edgeClickSendHandler = elementController.getSendEventHandler(effectiveEdgeClickKey())
        invalidate()
        updatePage()
    }

    fun isDigitalMode(): Boolean = digitalMode

    fun setElementUpValue(upValue: String?) {
        this.upValue = upValue
        upValueSendHandler = elementController.getSendEventHandler(upValue)
    }

    fun setElementDownValue(downValue: String?) {
        this.downValue = downValue
        downValueSendHandler = elementController.getSendEventHandler(downValue)
    }

    fun setElementLeftValue(leftValue: String?) {
        this.leftValue = leftValue
        leftValueSendHandler = elementController.getSendEventHandler(leftValue)
    }

    fun setElementRightValue(rightValue: String?) {
        this.rightValue = rightValue
        rightValueSendHandler = elementController.getSendEventHandler(rightValue)
    }

    fun setEdgeClickEnabled(enabled: Boolean) {
        edgeClickEnabled = enabled
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK, if (enabled) true else null)
        if (!enabled && edgeClick.release()) syncHeldKeys()
        updatePage()
    }

    fun isEdgeClickEnabled(): Boolean = edgeClickEnabled

    fun setEdgeClickValue(customKey: String?) {
        edgeClick.release()
        syncHeldKeys()
        val normalized = StickEdgeClick.readCustomKey(customKey)
        edgeClickValue = if (normalized == StickEdgeClick.defaultKey(value)) null else normalized
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_VALUE, edgeClickValue)
        edgeClickSendHandler = elementController.getSendEventHandler(effectiveEdgeClickKey())
        updatePage()
    }

    fun getEdgeClickValue(): String = effectiveEdgeClickKey()

    fun setEdgeClickInPercent(percent: Int) {
        val (safeIn, safeOut) = StickEdgeClick.normalizeThresholds(percent, edgeClickOutPercent)
        edgeClickInPercent = safeIn
        edgeClickOutPercent = safeOut
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_IN, safeIn.takeIf { it != StickEdgeClick.DEFAULT_IN_PERCENT })
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_OUT, safeOut.takeIf { it != StickEdgeClick.DEFAULT_OUT_PERCENT })
        updatePage()
    }

    fun getEdgeClickInPercent(): Int = edgeClickInPercent

    fun setEdgeClickOutPercent(percent: Int) {
        val (_, safeOut) = StickEdgeClick.normalizeThresholds(edgeClickInPercent, percent)
        edgeClickOutPercent = safeOut
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_OUT, safeOut.takeIf { it != StickEdgeClick.DEFAULT_OUT_PERCENT })
        updatePage()
    }

    fun getEdgeClickOutPercent(): Int = edgeClickOutPercent

    fun setElementValue(value: String?) {
        this.value = value
        valueSendHandler = elementController.getSendEventHandler(value)
        if (edgeClickValue == null) {
            edgeClickSendHandler = elementController.getSendEventHandler(effectiveEdgeClickKey())
            updatePage()
        }
    }

    fun setElementText(text: String) {
        this.text = text
        invalidate()
    }

    fun setElementMiddleValue(middleValue: String?) {
        this.middleValue = middleValue
        middleValueSendHandler = elementController.getSendEventHandler(middleValue)
    }

    private fun updateStickGeometry() {
        radius = radius.coerceAtLeast(1)
        radius_analog_stick = getPercent(radius.toFloat(), 20f)
        // Reserve travel beyond the cap even at the largest supported thickness.
        val maxThick = ((radius - radius_analog_stick - 1f) / 2f).toInt().coerceAtLeast(0)
        thick = thick.coerceIn(0, maxThick)
        radius_complete = radius.toFloat() - 2 * thick
        val travel = radius_complete - radius_analog_stick
        radius_dead_zone = getPercent(radius.toFloat(), deadZoneRadius.toFloat())
            .coerceIn(0f, (travel - 1f).coerceAtLeast(0f))
    }

    fun setElementRadius(radius: Int) {
        this.radius = radius
        updateStickGeometry()
        setElementWidth(this.radius * 2)
        setElementHeight(this.radius * 2)
        invalidate()
    }

    fun setElementDeadZoneRadius(deadZoneRadius: Int) {
        this.deadZoneRadius = deadZoneRadius
        updateStickGeometry()
        invalidate()
    }

    override fun maxWidthForCanvas(canvasW: Int): Int = canvasW

    override fun maxHeightForCanvas(canvasH: Int): Int = canvasH

    override fun portraitControlRole(): String? = if (digitalMode) null else value

    override val stickRadius: Int get() = radius

    override fun onCornerResized(newWidth: Int, newHeight: Int) {
        radius = minOf(newWidth, newHeight) / 2
        updateStickGeometry()
        invalidate()
    }

}
