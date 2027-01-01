package com.limelight.binding.input.advance_setting.element

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelPadGeometryTest {
    private val eps = 1e-4f

    @Test fun resolvesShapesAndLegacyInteractions() {
        assertEquals(WheelPadGeometry.WheelShape.CIRCLE, WheelPadGeometry.WheelShape.fromWire(null))
        assertEquals(WheelPadGeometry.WheelShape.CIRCLE, WheelPadGeometry.WheelShape.fromWire("circle"))
        assertEquals(WheelPadGeometry.WheelShape.SQUARE4, WheelPadGeometry.WheelShape.fromWire("square4"))

        assertEquals(WheelPadGeometry.WheelInteraction.HOLD, WheelPadGeometry.WheelInteraction.resolveInteraction(null))
        assertEquals(WheelPadGeometry.WheelInteraction.HOLD, WheelPadGeometry.WheelInteraction.resolveInteraction("direct"))
        assertEquals(WheelPadGeometry.WheelInteraction.HOLD, WheelPadGeometry.WheelInteraction.resolveInteraction("hold"))
        assertEquals(WheelPadGeometry.WheelInteraction.TOGGLE, WheelPadGeometry.WheelInteraction.resolveInteraction("toggle"))
    }

    @Test fun quadrantMappingHandlesDeadzoneAndBounds() {
        assertEquals(0, WheelPadGeometry.quadrantIndexForVector(-50f, -50f, 100f, 100f, 20f, requireInsideBounds = true))
        assertEquals(1, WheelPadGeometry.quadrantIndexForVector(50f, -50f, 100f, 100f, 20f, requireInsideBounds = true))
        assertEquals(2, WheelPadGeometry.quadrantIndexForVector(-50f, 50f, 100f, 100f, 20f, requireInsideBounds = true))
        assertEquals(3, WheelPadGeometry.quadrantIndexForVector(50f, 50f, 100f, 100f, 20f, requireInsideBounds = true))

        // Inside deadzone cancels
        assertEquals(-1, WheelPadGeometry.quadrantIndexForVector(10f, 10f, 100f, 100f, 20f, requireInsideBounds = true))

        // Outside bounds cancels when required (direct/toggle), persists when not required (hold)
        assertEquals(-1, WheelPadGeometry.quadrantIndexForVector(120f, -50f, 100f, 100f, 20f, requireInsideBounds = true))
        assertEquals(1, WheelPadGeometry.quadrantIndexForVector(120f, -50f, 100f, 100f, 20f, requireInsideBounds = false))
    }

    @Test fun clampExpandCenterKeepsMenuInsideCanvas() {
        val (cx1, cy1) = WheelPadGeometry.clampExpandCenter(50f, 60f, 300f, 1920f, 1080f)
        assertEquals(150f, cx1, eps)
        assertEquals(150f, cy1, eps)

        val (cx2, cy2) = WheelPadGeometry.clampExpandCenter(1900f, 1060f, 300f, 1920f, 1080f)
        assertEquals(1770f, cx2, eps)
        assertEquals(930f, cy2, eps)

        // Menu larger than canvas centers on canvas
        val (cx3, cy3) = WheelPadGeometry.clampExpandCenter(10f, 10f, 500f, 400f, 300f)
        assertEquals(200f, cx3, eps)
        assertEquals(150f, cy3, eps)
    }

    @Test fun circularSegmentCountsFromTwoToSixteen() {
        for (count in 2..16) {
            assertEquals(360f / count, WheelPadGeometry.sweepAngleDegrees(count), eps)
            assertEquals(0, WheelPadGeometry.segmentIndexForVector(0f, -100f, count, alignSegmentEdge = false))
        }
    }

    @Test fun scaleProportionallyHasNoRoundingDriftAcrossRepeatedResizes() {
        val ratio = 400f / 130f
        var (trigger, wheel) = 130 to 400
        for (step in listOf(143, 159, 173, 191, 205, 168, 141, 112, 95, 130)) {
            val scaled = WheelPadGeometry.scaleProportionally(
                targetTrigger = step,
                wheelToTriggerRatio = ratio,
                minTrigger = 60,
                maxTrigger = 300,
                minWheel = 150,
                maxWheel = 1080,
            )
            trigger = scaled.first
            wheel = scaled.second
        }
        assertEquals(130, trigger)
        assertEquals(400, wheel)
    }

    @Test fun scaleProportionallyStopsBothAtWheelLimits() {
        val (maxT, maxW) = WheelPadGeometry.scaleProportionally(
            targetTrigger = 290,
            wheelToTriggerRatio = 400f / 130f,
            minTrigger = 60,
            maxTrigger = 300,
            minWheel = 150,
            maxWheel = 720,
        )
        assertEquals(234, maxT)
        assertEquals(720, maxW)

        val (minT, minW) = WheelPadGeometry.scaleProportionally(
            targetTrigger = 60,
            wheelToTriggerRatio = 2f,
            minTrigger = 60,
            maxTrigger = 300,
            minWheel = 150,
            maxWheel = 1080,
        )
        assertEquals(75, minT)
        assertEquals(150, minW)
    }

    @Test fun scaleProportionallyPreservesCustomInspectorRatio() {
        val customRatio = 500f / 100f
        val (upT, upW) = WheelPadGeometry.scaleProportionally(
            targetTrigger = 150,
            wheelToTriggerRatio = customRatio,
            minTrigger = 60,
            maxTrigger = 300,
            minWheel = 150,
            maxWheel = 1080,
        )
        assertEquals(150, upT)
        assertEquals(750, upW)

        val (downT, downW) = WheelPadGeometry.scaleProportionally(
            targetTrigger = 80,
            wheelToTriggerRatio = customRatio,
            minTrigger = 60,
            maxTrigger = 300,
            minWheel = 150,
            maxWheel = 1080,
        )
        assertEquals(80, downT)
        assertEquals(400, downW)
    }
}
