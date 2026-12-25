// The numbers are those of ui-prototype/window/sim.js ("맺히기", 크기 그대로, 애플 빠르기), for frames of 1/120 s.
package com.limelight.ui.glass

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WindowMotionTest {
    private val motion = WindowMotion()

    private fun go(frames: Int, each: (WindowShape) -> Unit = {}) = repeat(frames) { motion.step(1 / 120.0); each(motion.shape()) }

    /** Each row: a frame, then the edge, the body, the ink and the haze. */
    private fun follow(open: Boolean, table: String) {
        motion.turn(open)
        var frame = 0
        for (line in table.trim().lines()) {
            val row = line.split(",").map { it.trim().toFloat() }
            go(row[0].toInt() - frame)
            frame = row[0].toInt()
            val now = motion.shape().run { listOf(edge, body, ink, haze) }
            for (i in now.indices) assertEquals("open $open, frame $frame, number $i", row[i + 1], now[i], 0.002f)
        }
    }

    @Test fun gathersAndGoesAsInThePrototype() {
        follow(
            true,
            """
            2, 0.0213, 0.0048, 0, 6
            4, 0.2199, 0.0258, 0, 6
            8, 0.9864, 0.1176, 0, 6
            12, 1, 0.2496, 0.2727, 6
            20, 1, 0.5233, 1, 3.5562
            28, 1, 0.728, 1, 0.7374
            36, 1, 0.8545, 1, 0.0071
            60, 1, 0.9817, 1, 0
            150, 1, 1, 1, 0
            """,
        )
        assertTrue(motion.still)
        follow(
            false,
            """
            1, 1, 0.9871, 0.8667, 0.8
            3, 1, 0.9046, 0.6, 2.4
            6, 1, 0.7181, 0.2, 4.8
            10, 1, 0.4717, 0, 6
            18, 1, 0.1656, 0, 6
            26, 0.4929, 0.0502, 0, 6
            36, 0.0614, 0.0101, 0, 6
            """,
        )
        go(120)
        assertTrue(motion.still && motion.unseen)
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
                for ((a, b) in listOf(last.edge to now.edge, last.body to now.body, last.ink to now.ink)) assertTrue(abs(a - b) < 0.24f)
                last = now
            }
            go(away, near)
            motion.turn(false)
            go(back, near)
            motion.turn(true)
            motion.resized(0, 40)
            go(400, near)
            assertTrue(motion.still)
            assertEquals(1f, last.body, 0f)
        }
    }

    @Test fun otherTextWaitsForTheLast() {
        motion.turn(true)
        motion.settle()
        motion.swap()
        assertEquals(1f, motion.shape().gone, 0f)
        assertEquals(0f, motion.shape().ink, 0f)
        var both = 0f
        go(60) { both = maxOf(both, minOf(it.gone, it.ink)); assertEquals(1f, it.body, 0f) }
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
        assertTrue(motion.shape().body < 0.7f)
        assertEquals(listOf(1f, 0f), motion.shape().run { listOf(ink, haze) })
        motion.pull(0f)
        go(240)
        assertTrue(motion.still)
        assertEquals(rest.body, motion.shape().body, 0f)
        motion.pull(1f)
        go(60)
        motion.turn(false)
        go(240)
        assertTrue(motion.still)
        assertEquals(0f, motion.shape().body, 0f)
    }
}
