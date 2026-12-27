// The numbers are those of ui-prototype/morph/sim.js (table.js, "제자리에서 톡"), for frames of 1/120 s.
package com.limelight.ui.glass

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WindowMotionTest {
    private val motion = WindowMotion()

    private fun go(frames: Int, each: (WindowShape) -> Unit = {}) = repeat(frames) { motion.step(1 / 120.0); each(motion.shape()) }

    /** Each row: a frame, then how much there is of it and its size. */
    private fun follow(open: Boolean, table: String) {
        motion.turn(open)
        var frame = 0
        for (line in table.trim().lines()) {
            val row = line.split(",").map { it.trim().toFloat() }
            go(row[0].toInt() - frame)
            frame = row[0].toInt()
            val now = motion.shape().run { listOf(there, size) }
            for (i in now.indices) assertEquals("open $open, frame $frame, number $i", row[i + 1], now[i], 0.002f)
        }
    }

    @Test fun popsUpAndGoesAsInThePrototype() {
        follow(
            true,
            """
            2, 0.09, 0.867
            4, 0.31, 0.884
            8, 0.833, 0.928
            11, 1, 0.958
            16, 1, 0.99
            24, 1, 1.006
            40, 1, 1.001
            100, 1, 1
            """,
        )
        assertTrue(motion.still)
        follow(
            false,
            """
            1, 0.988, 0.999
            4, 0.836, 0.985
            8, 0.481, 0.964
            12, 0.135, 0.948
            """,
        )
        go(4)
        assertTrue(motion.still && motion.unseen)
    }

    /** All of it comes and goes at once: the text is never without the glass, nor the glass without the text. */
    @Test fun nothingEmptyIsLeft() {
        motion.turn(true)
        go(60) { assertEquals(1f, it.ink, 0f); assertEquals(0f, it.haze, 0f) }
        motion.turn(false)
        go(60) { assertEquals(1f, it.ink, 0f) }
        assertEquals(0f, motion.shape().there, 0f)
    }

    @Test fun growsAfterItsContent() {
        motion.turn(true)
        motion.settle()
        motion.resized(0, -40)
        assertEquals(Size(0f, -40f), motion.shape().more)
        var frame = 0
        for ((at, high) in listOf(2 to -38.4508f, 6 to -30.5476f, 12 to -17.9484f, 20 to -7.5006f, 30 to -2.2149f, 60 to 0f)) {
            go(at - frame)
            frame = at
            assertEquals("frame $at", high, motion.shape().more.height, 0.06f)
            // The last row is as far from its place
            assertEquals(motion.shape().more.height, motion.shape().low, 0.001f)
        }
        go(60)
        assertTrue(motion.still)
        assertEquals(Size.Zero, motion.more)
    }

    @Test fun theLastRowOfOtherContentStaysInItsPlace() {
        motion.turn(true)
        motion.settle()
        motion.swap()
        motion.resized(60, -200, 6f, other = true)
        assertEquals(6f, motion.shape().rounder, 0f)
        go(200) {
            assertEquals(0f, it.low, 0f)
            // Nothing is seen in it before it has gone most of the way, and nothing can be read before it is nearly there
            if (it.ink > 0.5f) assertTrue(abs(it.more.height) < 50f)
            if (it.haze < 3f) assertTrue(abs(it.more.height) < 30f)
        }
        assertTrue(motion.still)
    }

    @Test fun nothingJumpsWhenItTurnsRound() {
        for (away in 1..70 step 3) for (back in 1..50 step 3) {
            motion.turn(false)
            motion.settle()
            motion.turn(true)
            var last = motion.shape()
            val near = { now: WindowShape ->
                for ((a, b) in listOf(last.there to now.there, last.size to now.size, last.ink to now.ink)) assertTrue(abs(a - b) < 0.24f)
                last = now
            }
            go(away, near)
            motion.turn(false)
            go(back, near)
            motion.turn(true)
            motion.resized(0, 40)
            go(400, near)
            assertTrue(motion.still)
            assertEquals(1f, last.there, 0f)
        }
    }

    @Test fun otherTextWaitsForTheLast() {
        motion.turn(true)
        motion.settle()
        motion.swap()
        assertEquals(1f, motion.shape().gone, 0f)
        assertEquals(0f, motion.shape().ink, 0f)
        var both = 0f
        go(60) { both = maxOf(both, minOf(it.gone, it.ink)); assertEquals(1f, it.there, 0f) }
        assertTrue("$both", both < 0.15f)
        assertTrue(motion.still)
        // Another one while it comes, and away before that has come
        motion.swap()
        go(6)
        motion.swap()
        go(4)
        motion.turn(false)
        go(200)
        assertTrue(motion.still)
    }

    @Test fun aSwipePullsAtItAndItGoesOnFromThere() {
        motion.turn(true)
        motion.settle()
        val rest = motion.shape()
        motion.pull(1f)
        go(120)
        assertTrue(motion.still)
        assertEquals(WindowFeel.Last.toFloat(), motion.shape().size, 0f)
        assertEquals(listOf(1f, 0f), motion.shape().run { listOf(ink, haze) })
        motion.pull(0f)
        go(240)
        assertTrue(motion.still)
        assertEquals(rest.size, motion.shape().size, 0f)
        motion.pull(1f)
        go(60)
        motion.turn(false)
        go(240)
        assertTrue(motion.still)
        assertEquals(0f, motion.shape().there, 0f)
    }
}
