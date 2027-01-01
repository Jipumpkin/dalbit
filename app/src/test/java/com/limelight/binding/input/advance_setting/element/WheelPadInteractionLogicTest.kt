package com.limelight.binding.input.advance_setting.element

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelPadInteractionLogicTest {

    @Test fun holdSessionProtectsAgainstClampedCenterMisfireUntilSlop() {
        val hold = WheelPadInteractionLogic.HoldSession()
        // Trigger at x=40, menu clamped to expandCenter=200
        hold.onDown(touchX = 40f, touchY = 500f, expandCenterX = 200f, expandCenterY = 500f, touchSlop = 16f)
        assertTrue(hold.active)
        assertFalse(hold.movedPastSlop)

        // Small jitter (< 16px) does not accidentally select the left slice
        assertEquals(-1, hold.onMove(touchX = 48f, touchY = 502f) { dx, _ -> if (dx < 0) 3 else 1 })
        assertFalse(hold.movedPastSlop)

        // Dragging past slop starts resolving against expandCenter
        assertEquals(3, hold.onMove(touchX = 80f, touchY = 500f) { dx, _ -> if (dx < 0) 3 else 1 })
        assertTrue(hold.movedPastSlop)
        assertEquals(3, hold.onUp())
        assertFalse(hold.active)
    }

    @Test fun holdSessionCancelReturnsMinusOneAndResets() {
        val hold = WheelPadInteractionLogic.HoldSession()
        hold.onDown(touchX = 200f, touchY = 200f, expandCenterX = 200f, expandCenterY = 200f, touchSlop = 10f)
        assertEquals(1, hold.onMove(touchX = 250f, touchY = 200f) { _, _ -> 1 })
        assertEquals(-1, hold.onCancel())
        assertFalse(hold.active)
        assertEquals(-1, hold.activeIndex)
    }

    @Test fun toggleSessionOpensAndAllowsRepeatedSliceTapsWithoutClosing() {
        val toggle = WheelPadInteractionLogic.ToggleSession()
        assertEquals(WheelPadInteractionLogic.TriggerResult.OPEN, toggle.onTriggerDown(popupAtScreenCenter = false))
        assertTrue(toggle.expanded)
        assertTrue(toggle.openingTouchActive)

        // Releasing the opening touch keeps the menu open
        toggle.onTriggerUpOrCancel()
        assertTrue(toggle.expanded)
        assertFalse(toggle.openingTouchActive)

        // Press and release slice 2
        toggle.onOverlayDown(inCenterHub = false, sliceIndex = 2)
        assertEquals(2, toggle.activeSliceIndex)
        val firstUp = toggle.onOverlayUp(inCenterHub = false)
        assertFalse(firstUp.shouldClose)
        assertEquals(-1, firstUp.activeSliceIndex)
        assertTrue(toggle.expanded)

        // Slide from slice 0 across center hub and lift -> must NOT close
        toggle.onOverlayDown(inCenterHub = false, sliceIndex = 0)
        toggle.onOverlayMove(inCenterHub = true, sliceIndex = -1)
        assertEquals(-1, toggle.activeSliceIndex)
        val dragThroughCenter = toggle.onOverlayUp(inCenterHub = true)
        assertFalse(dragThroughCenter.shouldClose)
        assertTrue(toggle.expanded)

        // Press center hub, slide away, lift -> must NOT close
        toggle.onOverlayDown(inCenterHub = true, sliceIndex = -1)
        assertTrue(toggle.centerPressedVisual)
        toggle.onOverlayMove(inCenterHub = false, sliceIndex = 1)
        assertFalse(toggle.centerPressedVisual)
        assertFalse(toggle.onOverlayUp(inCenterHub = false).shouldClose)
        assertTrue(toggle.expanded)

        // Press and release cleanly inside center hub -> closes
        toggle.onOverlayDown(inCenterHub = true, sliceIndex = -1)
        assertTrue(toggle.centerPressedVisual)
        val closeUp = toggle.onOverlayUp(inCenterHub = true)
        assertTrue(closeUp.shouldClose)
        assertFalse(toggle.expanded)
    }

    @Test fun toggleSessionScreenCenterTriggerCanCloseExpandedMenu() {
        val toggle = WheelPadInteractionLogic.ToggleSession()
        assertEquals(WheelPadInteractionLogic.TriggerResult.OPEN, toggle.onTriggerDown(popupAtScreenCenter = true))
        // While opening finger is still down, second trigger event is ignored
        assertEquals(WheelPadInteractionLogic.TriggerResult.NONE, toggle.onTriggerDown(popupAtScreenCenter = true))
        toggle.onTriggerUpOrCancel()
        assertEquals(WheelPadInteractionLogic.TriggerResult.CLOSE, toggle.onTriggerDown(popupAtScreenCenter = true))
        assertFalse(toggle.expanded)
    }
}
