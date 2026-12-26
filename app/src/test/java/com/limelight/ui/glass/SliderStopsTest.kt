package com.limelight.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

class SliderStopsTest {
    /** How often it ticks for a finger that starts at the first of [path] and goes on over the others. */
    private fun ticks(rest: Float?, vararg path: Float): Int {
        val stops = SliderStops(rest)
        stops.start(path.first())
        return path.drop(1).count { stops.reaches(it) }
    }

    @Test fun theEnds() {
        assertEquals("once, however long it is pulled there", 1, ticks(null, 0.9f, 1f, 1f, 1f))
        assertEquals("again when it comes back", 2, ticks(null, 0.1f, 0f, 0.2f, 0f))
        assertEquals("not where it starts", 0, ticks(null, 1f, 1f, 0.8f))
    }

    @Test fun theDefault() {
        assertEquals("on it", 1, ticks(0.5f, 0.4f, 0.495f, 0.5f, 0.505f, 0.6f))
        assertEquals("over it", 1, ticks(0.5f, 0.4f, 0.6f, 0.7f))
        assertEquals("there and back", 2, ticks(0.5f, 0.4f, 0.6f, 0.4f))
        assertEquals("not where it starts", 0, ticks(0.5f, 0.5f, 0.52f, 0.6f))
        assertEquals("one that is an end counts once", 1, ticks(1f, 0.9f, 0.995f, 1f, 1f))
    }
}
