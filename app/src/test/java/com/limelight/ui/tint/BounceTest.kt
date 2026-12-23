package com.limelight.ui.tint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BounceTest {
    @Test
    fun pulledUndoesShown() {
        for (x in listOf(-900f, -40f, 0f, 3f, 250f, 2000f)) {
            assertEquals(x, Bounce.pulled(Bounce.shown(x, 800f), 800f), 0.5f)
        }
    }

    @Test
    fun followsLessAndLessAndNeverALengthAway() {
        assertEquals(Bounce.PULL, Bounce.shown(1f, 10000f), 0.001f)
        assertTrue(Bounce.shown(400f, 800f) - Bounce.shown(300f, 800f) < Bounce.shown(100f, 800f))
        assertTrue(Bounce.shown(1e6f, 800f) < 800f)
        assertTrue(Bounce.follow(400f, 800f) < Bounce.follow(0f, 800f))
    }

    @Test
    fun comesHomeWithoutCrossing() {
        var last = 200f
        for (i in 1..100) {
            val at = Bounce.at(200f, 0f, i / 60f)
            assertTrue(at in 0f..last)
            last = at
        }
        assertTrue(last < 0.5f)
    }

    @Test
    fun nothingToMoveIn() {
        assertEquals(0f, Bounce.shown(100f, 0f), 0f)
        assertEquals(0f, Bounce.pulled(100f, 0f), 0f)
        assertEquals(0f, Bounce.follow(100f, 0f), 0f)
    }
}
