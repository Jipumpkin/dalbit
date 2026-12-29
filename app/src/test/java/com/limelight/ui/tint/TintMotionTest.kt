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

    @Test fun aWidePaneSwingsOnlyALittleToTheSide() {
        assertEquals(-3f, TintFeel.little(-3f, 10f), 0f)
        assertEquals(0f, TintFeel.little(0f, 10f), 0f)
        assertTrue(TintFeel.little(40f, 10f) in 7f..9f)
        assertTrue(TintFeel.little(4000f, 10f) < 10f)
    }

    @Test fun aPageComesWithoutGoingTooFar() {
        sheet.turn(true)
        var before = 1f
        go(120) {
            assertTrue("goes on towards its place", sheet.off in 0f..before)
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

    /** Behind a window it is as dark as that is there; behind the dock and the panels it goes with them. */
    @Test fun itGetsDarkWithTheWindow() {
        val brisk = Dim(true)
        val calm = Dim(false)
        fun go(frames: Int) = repeat(frames) { brisk.step(1 / 120.0); calm.step(1 / 120.0) }
        brisk.on = true
        calm.on = true
        go(10)
        assertTrue(!brisk.still && brisk.x > 0.9 && calm.x < 0.7)
        go(1)
        assertTrue("there in 0.09 s", brisk.still && brisk.x == 1.0)
        brisk.on = false
        go(6)
        val at = brisk.x
        brisk.on = true
        go(1)
        assertTrue("turns round where it is", at in 0.3..0.9 && brisk.x > at && brisk.x - at < 0.2)
        go(20)
        brisk.on = false
        go(16)
        assertTrue("gone in 0.13 s", brisk.still && brisk.x == 0.0)
        go(200)
        assertTrue(calm.still && calm.x == 1.0)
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

    /** iOS 26.1: docs/ui/애플-자료.md 3.1 */
    @Test fun theLightIsQuicklyThereAndSlowlyGone() {
        press.press()
        repeat(10) {
            press.step(1 / 120.0)
            assertTrue("never brighter than it stays", press.light <= 1.0)
        }
        assertTrue("there in 0.08 s", press.light >= 0.95)
        repeat(110) { press.step(1 / 120.0) }
        press.release()
        repeat(24) { press.step(1 / 120.0) }
        assertTrue("still to be seen after 0.2 s", press.light in 0.2..0.4)
        repeat(24) { press.step(1 / 120.0) }
        assertTrue("gone after 0.4 s", press.light < 0.06)
        repeat(60) { press.step(1 / 120.0) }
        assertTrue(press.still && press.light == 0.0)
    }

    @Test fun quickTapsDoNotFlicker() {
        repeat(6) { tap ->
            press.press()
            var before = press.light
            repeat(5) {
                press.step(1 / 120.0)
                assertTrue("a new tap only makes it brighter", press.light >= before - 0.02)
                before = press.light
            }
            press.release()
            repeat(12) { press.step(1 / 120.0) }
            assertTrue("tap $tap: not dark between two", press.light > 0.5)
        }
    }

    @Test fun cardRowPressStaysInsideCardPaddingAndCorners() {
        val density = 2f
        val cardPad = 6f
        val cardRadius = 26f
        val rowRadius = 18f
        val rowWidths = listOf(352f, 320f, 160f) // DeckPanel single-col, Inspector, 2-col
        for (rowW in rowWidths) {
            val rowH = 54f
            val swell = TintPress.swellFor((rowW * density).toInt(), (rowH * density).toInt(), TintPress.HIGH, TintPress.ROW, density)
            val dx = rowW * swell * TintPress.PEAK_HALF
            val dy = rowH * swell * TintPress.PEAK_HALF
            assertTrue("row ${rowW}dp overflows card pad: dx=$dx", dx < cardPad)
            assertTrue("row ${rowW}dp overflows card pad: dy=$dy", dy < cardPad)
            val rScaled = rowRadius * (1f + swell * 2f * TintPress.PEAK_HALF)
            val cornerCenterX = (cardPad - dx) + rScaled
            val cornerCenterY = (cardPad - dy) + rScaled
            val dist = kotlin.math.hypot((cardRadius - cornerCenterX).toDouble(), (cardRadius - cornerCenterY).toDouble())
            assertTrue("row ${rowW}dp pokes past card corner: ${dist + rScaled}", dist + rScaled < cardRadius)
        }
        // Footer edit button (TIGHT) + 52dp power button (MOST) fit inside 10dp gap
        val editSwell = TintPress.swellFor((302f * density).toInt(), (52f * density).toInt(), TintPress.HIGH, TintPress.TIGHT, density)
        val powerSwell = TintPress.swellFor((52f * density).toInt(), (52f * density).toInt(), TintPress.HIGH, TintPress.WIDE, density)
        val editGrow = 302f * editSwell * TintPress.PEAK_HALF
        val powerGrow = 52f * powerSwell * TintPress.PEAK_HALF
        assertTrue("footer buttons overlap: $editGrow + $powerGrow", editGrow + powerGrow < 10f)
    }
}
