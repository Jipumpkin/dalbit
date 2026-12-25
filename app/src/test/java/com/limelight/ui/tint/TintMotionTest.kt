package com.limelight.ui.tint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TintMotionTest {
    private val sheet = SheetMotion()
    private val press = PressMotion()

    private fun go(frames: Int, each: () -> Unit = {}) = repeat(frames) { sheet.step(1 / 120.0); each() }

    @Test fun aPageComesWithoutGoingTooFar() {
        sheet.turn(true)
        var before = 1f
        go(120) {
            assertTrue("goes on towards its place", sheet.off in 0f..before)
            assertTrue("the ground is there before the words", sheet.face >= sheet.ink)
            before = sheet.off
        }
        assertTrue(sheet.there)
        assertEquals(1f, sheet.all, 0f)
        assertEquals(0f, sheet.off, 0f)
    }

    @Test fun aPageIsQuicklyThereAndQuickerGone() {
        sheet.turn(true)
        go(27)
        assertTrue("nine tenths in 0.23 s", sheet.off < 0.1f)
        go(120)
        sheet.turn(false)
        go(31)
        assertTrue("gone in 0.26 s", sheet.gone && sheet.still)
    }

    @Test fun aPageTurnsRoundWhereItIs() {
        sheet.turn(true)
        go(120)
        sheet.turn(false)
        go(8)
        val at = sheet.off
        assertTrue("under way", at in 0.2f..0.8f)
        sheet.turn(true)
        var before = at
        var furthest = at
        go(120) {
            assertTrue("does not jump", abs(sheet.off - before) < 0.09f)
            before = sheet.off
            furthest = maxOf(furthest, before)
        }
        assertTrue("does not start afresh", furthest < 0.95f)
        assertTrue(sheet.there)
    }

    @Test fun aPageThatAnotherFollowsFadesWhereItIs() {
        sheet.turn(true)
        go(120)
        sheet.fade()
        go(40) { assertEquals(0f, sheet.off, 0f) }
        assertTrue(sheet.gone)
        sheet.turn(true)
        go(120)
        assertTrue("and comes back", sheet.there)
    }

    @Test fun animationsThatAreOffEndAtOnce() {
        sheet.turn(true)
        sheet.step(10.0)
        assertTrue(sheet.there)
        press.press()
        press.step(10.0)
        assertEquals(1.0, press.x, 0.0)
        press.release()
        press.step(10.0)
        assertTrue(press.still && press.x == 0.0)
    }

    @Test fun aQuickTapIsSeen() {
        press.press()
        press.step(1 / 120.0)
        press.release()
        var most = 0.0
        repeat(240) {
            press.step(1 / 120.0)
            most = maxOf(most, press.x)
        }
        assertTrue("nearly all of the way: $most", most >= 0.9)
        assertTrue(press.still && press.x == 0.0)
    }

    @Test fun aPressStaysAsLongAsTheFinger() {
        press.press()
        repeat(240) { press.step(1 / 120.0) }
        assertTrue(press.still && press.x == 1.0)
        press.release()
        assertFalse(press.still)
        repeat(12) { press.step(1 / 120.0) }
        assertTrue("on its way back at once", press.x < 0.7)
    }
}
