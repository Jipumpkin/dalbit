package com.limelight.ui.glass.liquid

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyAngleTest {
    private val step = 66_000_000L

    @Test fun standsStillOnNoise() {
        val random = Random(1)
        val light = SteadyAngle(45f)
        var now = 1_000_000_000_000L
        // It finds the tablet's angle first
        repeat(60) { now += step; light.follow(70f + random.nextGaussian().toFloat() * 0.6f, now) }
        val changes = (0 until 1000).count { now += step; light.follow(70f + random.nextGaussian().toFloat() * 0.6f, now) }
        assertEquals(0, changes)
        assertEquals(70f, light.value, 2.5f)
    }

    @Test fun followsATurn() {
        val light = SteadyAngle(45f)
        var now = 1_000_000_000_000L
        for (i in 0..90) {
            now += step
            light.follow(45f + i, now)
            // It takes a moment to tell a turn from noise
            if (i >= 15) assertEquals(45f + i, light.value, 0.6f)
        }
    }

    @Test fun startsAtOnceWhenTurnedFast() {
        val light = SteadyAngle(45f)
        light.follow(45f, 1_000_000_000_000L)
        assertTrue(light.follow(80f, 1_000_000_000_000L + step))
        assertEquals(80f, light.value, 0f)
    }

    @Test fun takesTheShortWayRound() {
        val light = SteadyAngle(170f)
        assertTrue(light.follow(-155f, step))
        assertEquals(-155f, light.value, 0f)
    }
}
