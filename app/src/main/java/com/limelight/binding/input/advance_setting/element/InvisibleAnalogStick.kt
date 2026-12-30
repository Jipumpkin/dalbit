/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//隐藏式手柄摇杆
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
import com.limelight.binding.input.advance_setting.sqlite.SuperConfigDatabaseHelper

import java.util.ArrayList

class InvisibleAnalogStick(attributesMap: Map<String, Any>,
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

        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_INVISIBLE_ANALOG_STICK)
            contentValues.put(COLUMN_STRING_ELEMENT_VALUE, "LS")
            contentValues.put(COLUMN_STRING_ELEMENT_MIDDLE_VALUE, "g64")
            contentValues.put(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS, 30)
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 400)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 400)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 45)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 400)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 400)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 100)
            contentValues.put(COLUMN_INT_ELEMENT_THICK, 3)
            contentValues.put(COLUMN_INT_ELEMENT_NORMAL_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultNormalColor)
            contentValues.put(COLUMN_INT_ELEMENT_PRESSED_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultPressedColor)
            contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, 0x00FFFFFF)
            return contentValues
        }
    }

    /**
     * Listener interface to update registered observers.
     */
    interface InvisibleAnalogStickListener {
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
    private var circleCenterX = 0f
    private var circleCenterY = 0f

    private var superConfigDatabaseHelper: SuperConfigDatabaseHelper? = null
    private var invisibleAnalogStick: InvisibleAnalogStick? = null

    private var middleValueSendHandler: ElementController.SendEventHandler? = null
    private var edgeClickSendHandler: ElementController.SendEventHandler? = null
    private var valueSendHandler: ElementController.SendEventHandler? = null
    private var middleValue: String? = null
    private var value: String? = null
    private var radius = 0
    private var deadZoneRadius = 0 //dead zone radius
    private var thick = 0
    private var backgroundColor = 0


    private val paintStick = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintBackground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintBracketFrame = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintBracket = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var stick_state = InvisibleAnalogStick.STICK_STATE.NO_MOVEMENT
    private var click_state = InvisibleAnalogStick.CLICK_STATE.SINGLE

    private var listener: InvisibleAnalogStickListener? = null
    private val listeners = ArrayList<InvisibleAnalogStickListener>()
    private var timeLastClick: Long = 0
    private var doubleTapHeld = false
    private var middleSent = false
    private var edgeSent = false
    private var followCenterEnabled: Boolean = crownExtraBoolean(CROWN_EXTRA_STICK_FOLLOW) ?: false
    private var followGainPercent: Int = DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT
    private var followAtPercent: Int = DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT
    private var edgeClickEnabled: Boolean = crownExtraBoolean(CROWN_EXTRA_EDGE_CLICK) ?: false
    private var edgeClickValue: String? = crownExtraString(CROWN_EXTRA_EDGE_CLICK_VALUE)
    private var edgeClickInPercent: Int = StickEdgeClick.DEFAULT_IN_PERCENT
    private var edgeClickOutPercent: Int = StickEdgeClick.DEFAULT_OUT_PERCENT
    private val edgeClick = StickEdgeClick()

    init {
        // reset stick position
        circleCenterX = (width / 2).toFloat()
        circleCenterY = (height / 2).toFloat()
        position_stick_x = circleCenterX
        position_stick_y = circleCenterY

        this.invisibleAnalogStick = this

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
        paintBracketFrame.style = Paint.Style.STROKE
        paintBracketFrame.strokeWidth = 1f * resources.displayMetrics.density
        paintBracketFrame.color = 0x29FFFFFF
        paintBracket.style = Paint.Style.STROKE
        paintBracket.strokeWidth = 3f * resources.displayMetrics.density
        paintBracket.color = EDIT_COLOR_SELECTED
        paintBracket.strokeCap = Paint.Cap.ROUND
        paintBracket.strokeJoin = Paint.Join.ROUND

        radius = (attributesMap.get(COLUMN_INT_ELEMENT_RADIUS) as Long).toInt()
        deadZoneRadius = (attributesMap.get(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS) as Long).toInt()
        thick = (attributesMap.get(COLUMN_INT_ELEMENT_THICK) as Long).toInt()
        backgroundColor = (attributesMap.get(COLUMN_INT_ELEMENT_BACKGROUND_COLOR) as Long).toInt()
        value = attributesMap.get(COLUMN_STRING_ELEMENT_VALUE) as String?
        middleValue = attributesMap.get(COLUMN_STRING_ELEMENT_MIDDLE_VALUE) as String?
        followGainPercent = DynamicStickLogic.normalizeFollowGain(
            crownExtraInt(CROWN_EXTRA_STICK_FOLLOW_GAIN, DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT)
        )
        followAtPercent = DynamicStickLogic.normalizeFollowAt(
            crownExtraInt(CROWN_EXTRA_STICK_FOLLOW_AT, DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT)
        )
        val (inPct, outPct) = StickEdgeClick.normalizeThresholds(
            crownExtraInt(CROWN_EXTRA_EDGE_CLICK_IN, StickEdgeClick.DEFAULT_IN_PERCENT),
            crownExtraInt(CROWN_EXTRA_EDGE_CLICK_OUT, StickEdgeClick.DEFAULT_OUT_PERCENT)
        )
        edgeClickInPercent = inPct
        edgeClickOutPercent = outPct
        valueSendHandler = controller.getSendEventHandler(value)
        middleValueSendHandler = controller.getSendEventHandler(middleValue)
        edgeClickSendHandler = controller.getSendEventHandler(effectiveEdgeClickKey())

        listener = object : InvisibleAnalogStickListener {
            override fun onMovement(x: Float, y: Float) {
                valueSendHandler!!.sendEvent((x * 0x7FFE).toInt(), (y * 0x7FFE).toInt())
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

        updateStickGeometry()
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

    override fun kind() = Inspector.Kind(R.string.deck_add_hidden_analog_stick, R.drawable.gl_ic_eye_off)

    override fun Inspector.describe() {
        card(R.string.deck_in_basic) {
            pick(0, listOf(R.string.layout_page_analog_stick_text_4e6d6, R.string.layout_page_analog_stick_text_faf56),
                { if (value == "RS") 1 else 0 }) { setElementValue(if (it == 1) "RS" else "LS") }
            key(context.getString(R.string.deck_in_middle), { middleValue }) { value, _ -> setElementMiddleValue(value) }
            switch(R.string.deck_in_follow_center, R.string.deck_in_follow_center_hint, { followCenterEnabled }) {
                setFollowCenterEnabled(it)
            }
            whenever({ followCenterEnabled }) {
                number(
                    R.string.deck_in_follow_gain,
                    DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT..DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT,
                    { followGainPercent },
                    { "$it%" }
                ) { setFollowGainPercent(it) }
                number(
                    R.string.deck_in_follow_at,
                    DynamicStickLogic.MIN_FOLLOW_AT_PERCENT..DynamicStickLogic.MAX_FOLLOW_AT_PERCENT,
                    { followAtPercent },
                    { "$it%" }
                ) { setFollowAtPercent(it) }
            }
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
        card(R.string.deck_size_title, beside = true) {
            note { context.getString(if (followCenterEnabled) R.string.deck_in_follow_touch_area else R.string.deck_in_touch_area) }
            size(fullRange = { followCenterEnabled })
            number(R.string.deck_in_radius, { 10 }, { minOf(getElementWidth(), getElementHeight()) / 2 }, { radius }) { setElementRadius(it) }
            number(R.string.deck_in_dead_zone, 0..100, { deadZoneRadius }, { "$it%" }) { setElementDeadZoneRadius(it) }
            opacity()
            glass()
            ground({ backgroundColor }, CrownMaterialTheme.FROSTED_GLASS.defaultBackgroundColor) { backgroundColor = it }
            keepRatio()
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
        contentValues.put(COLUMN_STRING_ELEMENT_MIDDLE_VALUE, middleValue)
        contentValues.put(COLUMN_INT_ELEMENT_DEAD_ZONE_RADIUS, deadZoneRadius)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_RADIUS, radius)
        contentValues.put(COLUMN_INT_ELEMENT_THICK, thick)
        contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, backgroundColor)
        setCrownExtra(CROWN_EXTRA_STICK_FOLLOW, if (followCenterEnabled) true else null)
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_GAIN,
            followGainPercent.takeIf { followCenterEnabled && it != DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT }
        )
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_AT,
            followAtPercent.takeIf { followCenterEnabled && it != DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT }
        )
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK, if (edgeClickEnabled) true else null)
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_VALUE, edgeClickValue)
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_IN, edgeClickInPercent.takeIf { it != StickEdgeClick.DEFAULT_IN_PERCENT })
        setCrownExtra(CROWN_EXTRA_EDGE_CLICK_OUT, edgeClickOutPercent.takeIf { it != StickEdgeClick.DEFAULT_OUT_PERCENT })
        contentValues.put(COLUMN_STRING_EXTRA_ATTRIBUTES, crownExtrasJson())
        elementController.updateElement(elementId!!, contentValues)
    }

    override fun allowsFullCanvasResize(): Boolean = followCenterEnabled

    override fun isAspectRatioLockedDefault(): Boolean = !followCenterEnabled

    fun setFollowCenterEnabled(enabled: Boolean) {
        followCenterEnabled = enabled
        setCrownExtra(CROWN_EXTRA_STICK_FOLLOW, if (enabled) true else null)
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_GAIN,
            followGainPercent.takeIf { enabled && it != DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT }
        )
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_AT,
            followAtPercent.takeIf { enabled && it != DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT }
        )
        resetStickPosition()
        invalidate()
        updatePage()
    }

    fun isFollowCenterEnabled(): Boolean = followCenterEnabled

    fun setFollowGainPercent(percent: Int) {
        followGainPercent = DynamicStickLogic.normalizeFollowGain(percent)
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_GAIN,
            followGainPercent.takeIf { followCenterEnabled && it != DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT }
        )
        updatePage()
    }

    fun getFollowGainPercent(): Int = followGainPercent

    fun setFollowAtPercent(percent: Int) {
        followAtPercent = DynamicStickLogic.normalizeFollowAt(percent)
        setCrownExtra(
            CROWN_EXTRA_STICK_FOLLOW_AT,
            followAtPercent.takeIf { followCenterEnabled && it != DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT }
        )
        updatePage()
    }

    fun getFollowAtPercent(): Int = followAtPercent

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

    override fun onElementDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val outerR = radius_complete.coerceAtLeast(10f)

        if (Color.alpha(backgroundColor) > 0) {
            surfaceRenderer.drawButtonSurface(canvas, w, h, 16f * density, density, glassTint, opacity, 0f)
        }

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Edit || mode === ElementController.Mode.Select) {
            val isSelected = mode === ElementController.Mode.Edit &&
                (elementController.isSelectedElement(this) || elementController.isInMultiSelection(this))
            if (!isSelected) {
                val inset = 1.5f * density
                rect.set(inset, inset, w - inset, h - inset)
                if (followCenterEnabled) {
                    drawCornerBrackets(canvas, w, h, 16f * density, density)
                } else {
                    paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
                    drawEditOutline(canvas, rect, 16f * density, paintEdit)
                }
            }
            val cx = w * 0.5f
            val cy = h * 0.5f
            val previewOpacity = if (followCenterEnabled && !isSelected) opacity * 0.42f else opacity
            surfaceRenderer.drawStickBase(canvas, cx, cy, outerR, density, glassTint, previewOpacity)
            surfaceRenderer.drawStickDeadZone(canvas, cx, cy, radius_dead_zone, density, previewOpacity)
            surfaceRenderer.drawStickCap(canvas, cx, cy, maxOf(radius_analog_stick, outerR * 0.27f), density, previewOpacity)
        }

        if (!isPressed) return

        val isMoving = stick_state === InvisibleAnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE ||
            stick_state === InvisibleAnalogStick.STICK_STATE.MOVED_ACTIVE
        val knobX = if (isMoving) position_stick_x else circleCenterX
        val knobY = if (isMoving) position_stick_y else circleCenterY
        surfaceRenderer.drawStickBase(canvas, circleCenterX, circleCenterY, outerR, density, glassTint, opacity)
        surfaceRenderer.drawStickCap(canvas, knobX, knobY, maxOf(radius_analog_stick, outerR * 0.27f), density, opacity)
    }

    /** Option B editor indicator: subtle squircle frame with four blue L-shaped squircle corner brackets. */
    private fun drawCornerBrackets(canvas: Canvas, w: Float, h: Float, cornerRadius: Float, density: Float) {
        drawEditOutline(canvas, rect, cornerRadius, paintBracketFrame)
        val arm = minOf(24f * density, w * 0.22f, h * 0.22f).coerceAtLeast(10f * density)
        // Top-left
        drawBracketCorner(canvas, cornerRadius, 0f, 0f, arm, arm)
        // Top-right
        drawBracketCorner(canvas, cornerRadius, w - arm, 0f, w, arm)
        // Bottom-left
        drawBracketCorner(canvas, cornerRadius, 0f, h - arm, arm, h)
        // Bottom-right
        drawBracketCorner(canvas, cornerRadius, w - arm, h - arm, w, h)
    }

    private fun drawBracketCorner(canvas: Canvas, cornerRadius: Float, left: Float, top: Float, right: Float, bottom: Float) {
        val save = canvas.save()
        canvas.clipRect(left, top, right, bottom)
        drawEditOutline(canvas, rect, cornerRadius, paintBracket)
        canvas.restoreToCount(save)
    }

    private fun resetStickPosition() {
        circleCenterX = width / 2f
        circleCenterY = height / 2f
        position_stick_x = circleCenterX
        position_stick_y = circleCenterY
        relative_x = 0f
        relative_y = 0f
        movement_radius = 0.0
        movement_angle = 0.0
        stick_state = InvisibleAnalogStick.STICK_STATE.NO_MOVEMENT
    }

    private fun updatePosition(eventTime: Long, outputX: Float, outputY: Float, deflectionRatio: Double) {
        // Stay active even if we're back in the deadzone because we know the user is actively
        // giving analog stick input and we don't want to snap back into the deadzone.
        // We also release the deadzone if the user keeps the stick pressed for a bit to allow
        // them to make precise movements.
        stick_state = if (stick_state === InvisibleAnalogStick.STICK_STATE.MOVED_ACTIVE ||
            eventTime - timeLastClick > timeoutDeadzone ||
            movement_radius > radius_dead_zone
        ) InvisibleAnalogStick.STICK_STATE.MOVED_ACTIVE else InvisibleAnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE

        // trigger move event if state active
        if (stick_state === InvisibleAnalogStick.STICK_STATE.MOVED_ACTIVE) {
            notifyOnMovement(outputX, outputY)
        }
        if (edgeClick.update(edgeClickEnabled, deflectionRatio, edgeClickInPercent, edgeClickOutPercent)) syncHeldKeys()
    }

    private fun effectiveEdgeClickKey(): String = StickEdgeClick.resolveKey(edgeClickValue, value)

    private fun syncHeldKeys() {
        val sameKey = effectiveEdgeClickKey() == middleValue
        val wantMiddle = if (sameKey) doubleTapHeld || edgeClick.isActive else doubleTapHeld
        val wantEdge = if (sameKey) false else edgeClick.isActive
        if (wantMiddle != middleSent) {
            middleSent = wantMiddle
            middleValueSendHandler?.sendEvent(wantMiddle)
            if (wantMiddle) elementController.buttonVibrator()
        }
        if (wantEdge != edgeSent) {
            edgeSent = wantEdge
            edgeClickSendHandler?.sendEvent(wantEdge)
            if (wantEdge) elementController.buttonVibrator()
        }
    }

    override fun onModeChanged(newMode: ElementController.Mode) {
        if (newMode != ElementController.Mode.Normal) {
            doubleTapHeld = false
            edgeClick.release()
            syncHeldKeys()
            resetStickPosition()
        }
        super.onModeChanged(newMode)
    }

    override fun releaseLatchedInput() {
        doubleTapHeld = false
        edgeClick.release()
        syncHeldKeys()
        resetStickPosition()
    }

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (followCenterEnabled &&
                (event.x < 0f || event.x > width.toFloat() || event.y < 0f || event.y > height.toFloat())
            ) {
                return false
            }
            circleCenterX = event.x
            circleCenterY = event.y
            position_stick_x = circleCenterX
            position_stick_y = circleCenterY
            invalidate()
        } else if (!isPressed) {
            return false
        }

        // save last click state
        val lastClickState = click_state

        // handle event depending on action
        when (event.actionMasked) {
            // down event (touch event)
            MotionEvent.ACTION_DOWN -> {
                // set to dead zoned, will be corrected in update position if necessary
                stick_state = InvisibleAnalogStick.STICK_STATE.MOVED_IN_DEAD_ZONE
                // check for double click
                if (lastClickState === InvisibleAnalogStick.CLICK_STATE.SINGLE &&
                    event.eventTime - timeLastClick <= timeoutDoubleClick
                ) {
                    click_state = InvisibleAnalogStick.CLICK_STATE.DOUBLE
                    notifyOnDoubleClick()
                } else {
                    click_state = InvisibleAnalogStick.CLICK_STATE.SINGLE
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
            }
        }

        if (isPressed) {
            val travel = (radius_complete - radius_analog_stick).coerceAtLeast(0f)
            val step = DynamicStickLogic.step(
                pointerX = event.x,
                pointerY = event.y,
                currentCenterX = circleCenterX,
                currentCenterY = circleCenterY,
                outerRadius = radius_complete,
                travel = travel,
                areaWidth = width.toFloat(),
                areaHeight = height.toFloat(),
                followEnabled = followCenterEnabled,
                followGainPercent = followGainPercent,
                followAtPercent = followAtPercent,
            )
            circleCenterX = step.centerX
            circleCenterY = step.centerY
            position_stick_x = step.knobX
            position_stick_y = step.knobY
            relative_x = event.x - circleCenterX
            relative_y = event.y - circleCenterY
            movement_radius = step.clampedDistance.toDouble()
            updatePosition(event.eventTime, step.outputX, step.outputY, step.deflectionRatio)
        } else {
            resetStickPosition()
            notifyOnRevoke()

            // no longer pressed: reset analog stick
            notifyOnMovement(0f, 0f)
        }
        // refresh view
        invalidate()
        // accept the touch event
        return true
    }

    fun setElementValue(value: String?) {
        this.value = value
        valueSendHandler = elementController.getSendEventHandler(value)
        if (edgeClickValue == null) {
            edgeClickSendHandler = elementController.getSendEventHandler(effectiveEdgeClickKey())
            updatePage()
        }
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
        this.radius = radius.coerceAtMost(minOf(getElementWidth(), getElementHeight()) / 2)
        updateStickGeometry()
        invalidate()
    }

    fun setElementDeadZoneRadius(deadZoneRadius: Int) {
        this.deadZoneRadius = deadZoneRadius
        updateStickGeometry()
        invalidate()
    }

    fun setElementBackgroundColor(backgroundColor: Int) {
        this.backgroundColor = backgroundColor
        invalidate()
    }

    override fun maxWidthForCanvas(canvasW: Int): Int = canvasW

    override fun maxHeightForCanvas(canvasH: Int): Int = canvasH

    override fun portraitControlRole(): String? = null

    override val stickRadius: Int get() = radius

    override fun lendRadius(radius: Int) = setElementRadius(radius)

    override fun onCornerResized(newWidth: Int, newHeight: Int) {
        radius = radius.coerceAtMost(minOf(newWidth, newHeight) / 2)
        updateStickGeometry()
        invalidate()
    }

}
