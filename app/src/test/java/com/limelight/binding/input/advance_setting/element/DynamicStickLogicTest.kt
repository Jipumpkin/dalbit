package com.limelight.binding.input.advance_setting.element

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class DynamicStickLogicTest {
    private val eps = 1e-4f

    @Test fun disabledFollowKeepsCenterFixedAndOutputsNormalizedAxes() {
        // Right push beyond travel (+X)
        val right = DynamicStickLogic.step(
            pointerX = 350f, pointerY = 200f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = false,
        )
        assertEquals(200f, right.centerX, eps)
        assertEquals(200f, right.centerY, eps)
        assertEquals(280f, right.knobX, eps)
        assertEquals(200f, right.knobY, eps)
        assertEquals(1f, right.outputX, eps)
        assertEquals(0f, right.outputY, eps)
        assertEquals(1.0, right.deflectionRatio, 1e-4)

        // Up push (-Y in screen coords maps to +Y in Moonlight stick axes)
        val up = DynamicStickLogic.step(
            pointerX = 200f, pointerY = 160f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = false,
        )
        assertEquals(0f, up.outputX, eps)
        assertEquals(0.5f, up.outputY, eps)
        assertEquals(0.5, up.deflectionRatio, 1e-4)

        // Down push (+Y in screen coords maps to -Y)
        val down = DynamicStickLogic.step(
            pointerX = 200f, pointerY = 300f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = false,
        )
        assertEquals(0f, down.outputX, eps)
        assertEquals(-1f, down.outputY, eps)
    }

    @Test fun dynamicFollowMovesCenterPastThresholdAndMaintainsPositionOnPullback() {
        // Within travel: center does not move
        val within = DynamicStickLogic.step(
            pointerX = 260f, pointerY = 200f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 100,
            followAtPercent = 100,
        )
        assertEquals(200f, within.centerX, eps)
        assertEquals(200f, within.centerY, eps)
        assertEquals(0.75f, within.outputX, eps)

        // Past rim by 30px at 100% gain: center shifts +30px right, deflection remains 1.0
        val pushed = DynamicStickLogic.step(
            pointerX = 310f, pointerY = 200f,
            currentCenterX = within.centerX, currentCenterY = within.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 100,
            followAtPercent = 100,
        )
        assertEquals(230f, pushed.centerX, eps)
        assertEquals(200f, pushed.centerY, eps)
        assertEquals(310f, pushed.knobX, eps)
        assertEquals(1f, pushed.outputX, eps)
        assertEquals(1.0, pushed.deflectionRatio, 1e-4)

        // Pull back inside threshold: center stays at 230 until finger lifts
        val pullback = DynamicStickLogic.step(
            pointerX = 270f, pointerY = 200f,
            currentCenterX = pushed.centerX, currentCenterY = pushed.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 100,
            followAtPercent = 100,
        )
        assertEquals(230f, pullback.centerX, eps)
        assertEquals(0.5f, pullback.outputX, eps)
        assertEquals(0.5, pullback.deflectionRatio, 1e-4)
    }

    @Test fun followGainAndStartRatioScaleTrackingSmoothly() {
        // 50% gain moves center by half of the excess distance
        val halfGain = DynamicStickLogic.step(
            pointerX = 320f, pointerY = 200f, // dist=120, travel=80 -> excess=40
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 50,
            followAtPercent = 100,
        )
        assertEquals(220f, halfGain.centerX, eps)
        assertEquals(1f, halfGain.outputX, eps)

        // Start ratio 125% (threshold = 100px for travel=80) does not follow at 95px
        val lateNotYet = DynamicStickLogic.step(
            pointerX = 295f, pointerY = 200f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 100,
            followAtPercent = 125,
        )
        assertEquals(200f, lateNotYet.centerX, eps)
        assertEquals(1f, lateNotYet.outputX, eps)

        // Start ratio 85% (threshold = 68px for travel=80) starts following early
        val early = DynamicStickLogic.step(
            pointerX = 288f, pointerY = 200f, // dist=88, excess=20
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
            followGainPercent = 100,
            followAtPercent = 85,
        )
        assertEquals(220f, early.centerX, eps)
        assertEquals(0.85f, early.outputX, eps)
    }

    @Test fun centerClampsInsideTouchAreaBoundsAndDiagonalOutputIsUnitLength() {
        val pad = DynamicStickLogic.clampPadding(outerRadius = 100f, areaWidth = 400f, areaHeight = 300f)
        assertEquals(45f, pad, eps)

        val clampedRight = DynamicStickLogic.step(
            pointerX = 700f, pointerY = 150f,
            currentCenterX = 200f, currentCenterY = 150f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 300f,
            followEnabled = true,
        )
        assertEquals(400f - pad, clampedRight.centerX, eps)
        assertEquals(150f, clampedRight.centerY, eps)
        assertEquals(1f, clampedRight.outputX, eps)

        val clampedTopLeft = DynamicStickLogic.step(
            pointerX = -400f, pointerY = -400f,
            currentCenterX = 200f, currentCenterY = 150f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 300f,
            followEnabled = true,
        )
        assertEquals(pad, clampedTopLeft.centerX, eps)
        assertEquals(pad, clampedTopLeft.centerY, eps)
        val mag = hypot(clampedTopLeft.outputX.toDouble(), clampedTopLeft.outputY.toDouble())
        assertTrue(mag <= 1.0001)
        assertTrue(clampedTopLeft.outputX < 0f && clampedTopLeft.outputY > 0f)
    }

    @Test fun touchStartingInsidePaddingDoesNotJumpBackwards() {
        val pad = DynamicStickLogic.clampPadding(outerRadius = 100f, areaWidth = 400f, areaHeight = 400f)
        assertEquals(45f, pad, eps)

        // Finger starts at x=12 (< pad=45) and drags further left
        val dragOutward = DynamicStickLogic.step(
            pointerX = -150f, pointerY = 200f,
            currentCenterX = 12f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = true,
        )
        assertEquals(12f, dragOutward.centerX, eps)
        assertEquals(-1f, dragOutward.outputX, eps)

        // Dragging inward past pad moves center smoothly into the interior
        val dragInward = DynamicStickLogic.step(
            pointerX = 220f, pointerY = 200f,
            currentCenterX = 12f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = true,
        )
        assertEquals(140f, dragInward.centerX, eps)

        // Once inside, dragging back left stops cleanly at pad
        val dragBackLeft = DynamicStickLogic.step(
            pointerX = -200f, pointerY = 200f,
            currentCenterX = dragInward.centerX, currentCenterY = dragInward.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = true,
        )
        assertEquals(pad, dragBackLeft.centerX, eps)
    }

    @Test fun edgeClickIntegratesWithDynamicFollowAndReleasesOnPullback() {
        val edge = StickEdgeClick()

        // Slight push inside rim does not engage L3
        val s1 = DynamicStickLogic.step(
            pointerX = 270f, pointerY = 200f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
        )
        assertFalse(edge.update(enabled = true, ratio = s1.deflectionRatio))
        assertFalse(edge.isActive)

        // Full push past rim drags center while maintaining ratio = 1.0 -> L3 engages
        val s2 = DynamicStickLogic.step(
            pointerX = 360f, pointerY = 200f,
            currentCenterX = s1.centerX, currentCenterY = s1.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
        )
        assertEquals(280f, s2.centerX, eps)
        assertTrue(edge.update(enabled = true, ratio = s2.deflectionRatio))
        assertTrue(edge.isActive)

        // Pulling slightly back (ratio = 0.875) keeps L3 held via hysteresis while center stays at 280
        val s3 = DynamicStickLogic.step(
            pointerX = 350f, pointerY = 200f,
            currentCenterX = s2.centerX, currentCenterY = s2.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
        )
        assertEquals(280f, s3.centerX, eps)
        assertFalse(edge.update(enabled = true, ratio = s3.deflectionRatio))
        assertTrue(edge.isActive)

        // Pulling below 0.85 releases L3
        val s4 = DynamicStickLogic.step(
            pointerX = 340f, pointerY = 200f, // 60/80 = 0.75
            currentCenterX = s3.centerX, currentCenterY = s3.centerY,
            outerRadius = 100f, travel = 80f,
            areaWidth = 500f, areaHeight = 500f,
            followEnabled = true,
        )
        assertTrue(edge.update(enabled = true, ratio = s4.deflectionRatio))
        assertFalse(edge.isActive)
    }

    @Test fun legacyAndDynamicExtrasJsonRemainBackwardCompatible() {
        val gson = Gson()
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type

        // Pre-Y2 payload without follow keys keeps legacy behavior
        val legacy = gson.fromJson<MutableMap<String, Any>>(
            """{"edgeClick":true,"materialPreset":"frosted_glass","glassOpacity":100}""",
            type
        )
        assertFalse(DynamicStickLogic.readEnabled(legacy[Element.CROWN_EXTRA_STICK_FOLLOW]))
        assertEquals(
            100,
            DynamicStickLogic.readPercent(
                legacy[Element.CROWN_EXTRA_STICK_FOLLOW_GAIN],
                DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT,
            )
        )
        assertEquals(
            100,
            DynamicStickLogic.readPercent(
                legacy[Element.CROWN_EXTRA_STICK_FOLLOW_AT],
                DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_AT_PERCENT,
            )
        )
        assertTrue(StickEdgeClick.readEnabled(legacy[Element.CROWN_EXTRA_EDGE_CLICK]))

        // Empty payload
        val empty = gson.fromJson<MutableMap<String, Any>>("{}", type)
        assertFalse(DynamicStickLogic.readEnabled(empty[Element.CROWN_EXTRA_STICK_FOLLOW]))

        // Full Y2 payload round-trips cleanly
        val full = gson.fromJson<MutableMap<String, Any>>(
            """{"followCenter":true,"followGain":65,"followAt":110,"edgeClick":true,"edgeClickIn":90,"edgeClickOut":75}""",
            type
        )
        val roundTrip = gson.fromJson<MutableMap<String, Any>>(gson.toJson(full), type)
        assertTrue(DynamicStickLogic.readEnabled(roundTrip[Element.CROWN_EXTRA_STICK_FOLLOW]))
        assertEquals(
            65,
            DynamicStickLogic.readPercent(
                roundTrip[Element.CROWN_EXTRA_STICK_FOLLOW_GAIN],
                DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT,
            )
        )
        assertEquals(
            110,
            DynamicStickLogic.readPercent(
                roundTrip[Element.CROWN_EXTRA_STICK_FOLLOW_AT],
                DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_AT_PERCENT,
            )
        )
        assertTrue(StickEdgeClick.readEnabled(roundTrip[Element.CROWN_EXTRA_EDGE_CLICK]))

        // Out-of-range and malformed values are clamped / defaulted safely
        assertEquals(
            30,
            DynamicStickLogic.readPercent(
                5, DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT, DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT,
            )
        )
        assertEquals(
            125,
            DynamicStickLogic.readPercent(
                200, DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_AT_PERCENT, DynamicStickLogic.MAX_FOLLOW_AT_PERCENT,
            )
        )
        assertEquals(
            100,
            DynamicStickLogic.readPercent(
                "oops", DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT, DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT,
            )
        )
    }

    @Test fun zeroTravelNeverProducesNaN() {
        val result = DynamicStickLogic.step(
            pointerX = 250f, pointerY = 250f,
            currentCenterX = 200f, currentCenterY = 200f,
            outerRadius = 10f, travel = 0f,
            areaWidth = 400f, areaHeight = 400f,
            followEnabled = true,
        )
        assertEquals(200f, result.centerX, eps)
        assertEquals(0f, result.outputX, eps)
        assertEquals(0f, result.outputY, eps)
        assertEquals(0.0, result.deflectionRatio, 1e-4)
        assertFalse(result.outputX.isNaN())
        assertFalse(result.outputY.isNaN())
    }
}
