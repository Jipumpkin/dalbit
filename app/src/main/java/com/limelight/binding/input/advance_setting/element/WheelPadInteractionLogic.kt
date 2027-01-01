package com.limelight.binding.input.advance_setting.element

import kotlin.math.hypot

/**
 * Pure interaction state machines for collapsed WheelPad hold-to-select and toggle-to-keep-open modes.
 * Kept Android-free for direct JVM unit testing.
 */
object WheelPadInteractionLogic {

    class HoldSession {
        var active: Boolean = false
            private set
        var movedPastSlop: Boolean = false
            private set
        var activeIndex: Int = -1
            private set

        private var downX: Float = 0f
        private var downY: Float = 0f
        private var expandCenterX: Float = 0f
        private var expandCenterY: Float = 0f
        private var touchSlop: Float = 0f

        fun onDown(
            touchX: Float,
            touchY: Float,
            expandCenterX: Float,
            expandCenterY: Float,
            touchSlop: Float,
        ) {
            active = true
            movedPastSlop = false
            activeIndex = -1
            downX = touchX
            downY = touchY
            this.expandCenterX = expandCenterX
            this.expandCenterY = expandCenterY
            this.touchSlop = touchSlop.coerceAtLeast(0f)
        }

        fun onMove(touchX: Float, touchY: Float, resolveIndex: (Float, Float) -> Int): Int {
            if (!active) return -1
            if (!movedPastSlop) {
                val dist = hypot((touchX - downX).toDouble(), (touchY - downY).toDouble()).toFloat()
                if (dist < touchSlop) {
                    activeIndex = -1
                    return -1
                }
                movedPastSlop = true
            }
            activeIndex = resolveIndex(touchX - expandCenterX, touchY - expandCenterY)
            return activeIndex
        }

        fun onUp(): Int {
            val selected = if (active) activeIndex else -1
            reset()
            return selected
        }

        fun onCancel(): Int {
            reset()
            return -1
        }

        fun reset() {
            active = false
            movedPastSlop = false
            activeIndex = -1
            downX = 0f
            downY = 0f
            expandCenterX = 0f
            expandCenterY = 0f
            touchSlop = 0f
        }
    }

    enum class TriggerResult {
        NONE,
        OPEN,
        CLOSE,
    }

    data class OverlayUpResult(
        val shouldClose: Boolean,
        val activeSliceIndex: Int,
    )

    class ToggleSession {
        var expanded: Boolean = false
            private set
        var openingTouchActive: Boolean = false
            private set
        var centerPressStarted: Boolean = false
            private set
        var centerPressedVisual: Boolean = false
            private set
        var activeSliceIndex: Int = -1
            private set

        fun onTriggerDown(popupAtScreenCenter: Boolean): TriggerResult {
            return if (!expanded) {
                expanded = true
                openingTouchActive = true
                centerPressStarted = false
                centerPressedVisual = false
                activeSliceIndex = -1
                TriggerResult.OPEN
            } else if (!openingTouchActive && popupAtScreenCenter) {
                reset()
                TriggerResult.CLOSE
            } else {
                TriggerResult.NONE
            }
        }

        fun onTriggerUpOrCancel() {
            openingTouchActive = false
        }

        fun onOverlayDown(inCenterHub: Boolean, sliceIndex: Int) {
            if (!expanded) return
            if (inCenterHub) {
                centerPressStarted = true
                centerPressedVisual = true
                activeSliceIndex = -1
            } else {
                centerPressStarted = false
                centerPressedVisual = false
                activeSliceIndex = sliceIndex
            }
        }

        fun onOverlayMove(inCenterHub: Boolean, sliceIndex: Int) {
            if (!expanded) return
            if (centerPressStarted) {
                centerPressedVisual = inCenterHub
            } else {
                activeSliceIndex = if (inCenterHub) -1 else sliceIndex
            }
        }

        fun onOverlayUp(inCenterHub: Boolean): OverlayUpResult {
            if (!expanded) return OverlayUpResult(shouldClose = false, activeSliceIndex = -1)
            return if (centerPressStarted && inCenterHub) {
                reset()
                OverlayUpResult(shouldClose = true, activeSliceIndex = -1)
            } else {
                centerPressStarted = false
                centerPressedVisual = false
                activeSliceIndex = -1
                OverlayUpResult(shouldClose = false, activeSliceIndex = -1)
            }
        }

        fun onOverlayCancel() {
            centerPressStarted = false
            centerPressedVisual = false
            activeSliceIndex = -1
        }

        fun reset() {
            expanded = false
            openingTouchActive = false
            centerPressStarted = false
            centerPressedVisual = false
            activeSliceIndex = -1
        }
    }
}
