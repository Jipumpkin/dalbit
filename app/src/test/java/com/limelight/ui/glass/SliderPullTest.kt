package com.limelight.ui.glass

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderPullTest {
    private val pull = SliderPull(CoroutineScope(Dispatchers.Unconfined), give = 20f)

    @Test fun insideTheTrackTheValueIsWhereTheFingerIs() {
        pull.grab(0.5f, 1000f)
        assertEquals(0.6f, pull.move(100f, 1000f), 0.0001f)
        assertEquals(0f, pull.out)
    }

    @Test fun pastAnEndTheValueStaysAndTheTrackGivesLessAndLess() {
        pull.grab(0.9f, 1000f)
        assertEquals(1f, pull.move(120f, 1000f))
        val first = pull.out
        assertEquals(1f, pull.move(20f, 1000f))
        val second = pull.out - first
        assertTrue(first > 0f && second > 0f && second < first)
        repeat(100) { pull.move(500f, 1000f) }
        assertTrue(pull.out in 19f..20f)
    }

    @Test fun theStartGivesTheOtherWay() {
        pull.grab(0f, 1000f)
        assertEquals(0f, pull.move(-50f, 1000f))
        assertTrue(pull.out < 0f)
    }

    @Test fun theFingerComesBackToTheEndBeforeTheValueChanges() {
        pull.grab(1f, 1000f)
        pull.move(80f, 1000f)
        assertEquals(1f, pull.move(-70f, 1000f))
        assertEquals(0.99f, pull.move(-20f, 1000f), 0.0001f)
        assertEquals(0f, pull.out)
    }

    @Test fun grabbedOnItsWayBackItStaysWhereItIs() {
        pull.grab(1f, 1000f)
        pull.move(30f, 1000f)
        val out = pull.out
        pull.grab(1f, 1000f)
        pull.move(0f, 1000f)
        assertEquals(out, pull.out, 0.01f)
    }
}
