// Ported from DELOS-STREAM (DELOS-android, StreamMenuSwipeTest.kt), GPL-3.0; with the width added.
package com.limelight.ui

import com.limelight.ui.StreamMenuSwipeGesture.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamMenuSwipeTest {
    private val zone = StreamMenuSwipe.zone(1920, 1080, 0, 24)

    @Test
    fun theBandSitsAboveTheSystemsStrip() {
        assertEquals(SwipeZone(480f, 885.6f, 1440f, 1056f), zone)
        assertEquals(1032f, StreamMenuSwipe.zone(1920, 1080, 48, 24).bottom, 0f)
        assertEquals(1056f, StreamMenuSwipe.zone(1920, 1080, 10, 24).bottom, 0f)
    }

    @Test
    fun startsInsideTheBandOnly() {
        assertTrue(StreamMenuSwipe.starts(zone, 960f, zone.top))
        assertFalse(StreamMenuSwipe.starts(zone, 960f, zone.top - 1f))
        assertFalse(StreamMenuSwipe.starts(zone, 960f, zone.bottom))
        assertFalse(StreamMenuSwipe.starts(zone, 300f, 1000f))
        assertFalse(StreamMenuSwipe.starts(zone, 1500f, 1000f))
        assertFalse(StreamMenuSwipe.starts(StreamMenuSwipe.zone(20, 20, 0, 24), 10f, 5f))
    }

    @Test
    fun opensFarEnoughUpAndMoreUpThanSideways() {
        assertTrue(StreamMenuSwipe.opens(900f, 1000f, 900f, 870f, 1080))
        assertFalse(StreamMenuSwipe.opens(900f, 1000f, 900f, 871f, 1080))
        assertFalse(StreamMenuSwipe.opens(900f, 1000f, 1200f, 800f, 1080))
        assertTrue(StreamMenuSwipe.opens(900f, 1000f, 950f, 800f, 1080))
    }

    @Test
    fun onlyTheSwipeIsTaken() {
        val gesture = StreamMenuSwipeGesture()
        gesture.down(zone, 900f, 1000f)
        assertEquals(Decision.PASS, gesture.move(900f, 900f, 1080))
        assertEquals(Decision.CAPTURE, gesture.move(900f, 870f, 1080))
        assertEquals(Decision.CONSUME, gesture.move(900f, 800f, 1080))
        assertEquals(Decision.CONSUME, gesture.dismiss())
        assertEquals(Decision.CONSUME, gesture.end())
        assertEquals(Decision.PASS, gesture.end())
    }

    @Test
    fun aSecondFingerMakesItSomethingElse() {
        val gesture = StreamMenuSwipeGesture()
        gesture.down(zone, 900f, 1000f)
        assertEquals(Decision.PASS, gesture.dismiss())
        assertEquals(Decision.PASS, gesture.move(900f, 500f, 1080))
        assertEquals(Decision.PASS, gesture.end())
    }

    @Test
    fun aTouchElsewhereNeverBecomesTheSwipe() {
        val gesture = StreamMenuSwipeGesture()
        gesture.down(zone, 900f, 500f)
        assertEquals(Decision.PASS, gesture.move(900f, 100f, 1080))
    }
}
