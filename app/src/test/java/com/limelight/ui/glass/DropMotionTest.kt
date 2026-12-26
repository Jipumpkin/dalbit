package com.limelight.ui.glass

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The numbers are those of ui-prototype/drop/sim.js, `PRESETS.d`; how much higher both get, of ui-prototype/2차/drop/sim.js, `PRESETS.e`. */
class DropMotionTest {
    private val frame = 1 / 120.0

    /** A pill that is 126 wide alone and 140 with the round button beside it. */
    private fun motion(out: Boolean) = DropMotion(out).apply { wideTo = if (out) 140.0 else 126.0; settle() }
    private fun DropMotion.go(out: Boolean) { turn(out); wideTo = if (out) 140.0 else 126.0 }

    @Test fun movesAsThePrototype() {
        // Frame, distance, radius, half the neck, what sticks out of the pill and the drop, width, room, bulge, swing
        val outwards = listOf(
            listOf(6.0, 10.2188, 17.4144, 6.0686, 0.0, 0.0, 128.1084, 2.0705, 0.0010, 0.0),
            listOf(18.0, 26.1926, 20.5504, 20.0372, 0.0, 0.0, 135.1557, 23.9533, 0.0424, 0.0),
            listOf(30.0, 50.6078, 21.6452, 13.3660, 0.0, 0.0, 138.9442, 49.2403, 0.0406, 0.0),
            listOf(48.0, 62.2536, 21.9636, 1.8454, 0.0, 0.0, 140.1376, 58.9315, -0.0016, 0.0),
            listOf(49.0, 62.6040, 21.9681, 0.0, 33.0332, 28.7821, 139.9905, 59.0666, 0.0011, -0.0084),
            listOf(54.0, 64.2386, 22.0143, 0.0, 29.4437, 24.9309, 139.1932, 59.5280, 0.0133, -0.0488),
            listOf(66.0, 62.1870, 23.7117, 0.0, 26.1307, 0.0, 140.2356, 60.0633, -0.0014, 0.0086),
        )
        val inwards = listOf(
            listOf(6.0, 60.0, 26.0, 0.0, 27.4352, 27.4352, 137.8916, 60.0, 0.0, 0.0),
            listOf(12.0, 59.4424, 25.9594, 6.2121, 0.0, 0.0, 134.3642, 59.6403, 0.0036, 0.0),
            listOf(18.0, 47.3981, 24.5105, 14.8973, 0.0, 0.0, 131.1535, 47.8393, 0.0058, 0.0),
            listOf(30.0, 20.6863, 20.4781, 20.4646, 0.0, 0.0, 126.9992, 20.3893, -0.0007, 0.0),
            listOf(42.0, 8.0312, 0.0, 0.0, 0.0, 0.0, 125.9783, 7.0650, 0.0001, 0.0),
        )
        for ((out, all) in listOf(true to outwards, false to inwards)) {
            val motion = motion(!out)
            motion.go(out)
            var n = 0
            for (expected in all) {
                while (n < expected[0]) { motion.step(frame); n++ }
                val s = motion.shape()
                val now = listOf(n.toDouble(), s.d, s.r, s.neck?.neck ?: 0.0, s.pill?.end ?: 0.0, s.drop?.end ?: 0.0, motion.width, motion.beside, s.fat, s.wob)
                for (i in expected.indices) assertEquals("out $out, frame $n, number $i", expected[i], now[i], 0.001)
            }
        }
    }

    @Test fun bothGetHigherAsInThePrototype() {
        val outwards = mapOf(12 to 0.0008, 18 to 0.0203, 30 to 0.1286, 40 to 0.1973, 48 to 0.2091, 49 to 0.2084, 54 to 0.1103, 66 to 0.0036)
        val inwards = mapOf(6 to 0.0, 12 to 0.0974, 18 to 0.1279, 30 to 0.0061)
        for ((out, all) in listOf(true to outwards, false to inwards)) {
            val motion = motion(!out)
            motion.go(out)
            for (n in 1..all.keys.max()) {
                motion.step(frame)
                all[n]?.let { assertEquals("out $out, frame $n", it, motion.shape().tall, 0.001) }
            }
            while (motion.moving) motion.step(frame)
            assertEquals("as high as before at the end", 0.0, motion.shape().tall, 0.0)
        }
    }

    @Test fun turnsRoundAtAnyMoment() {
        for (start in listOf(true, false)) for (cut in 1 until 150) for (again in listOf(0, 9)) {
            val motion = motion(!start)
            motion.go(start)
            var last: DoubleArray? = null
            var n = 0
            while (n < cut + 12 || motion.moving) {
                if (n == cut) motion.go(!start)
                if (again > 0 && n == cut + again) motion.go(start)
                motion.step(frame)
                val now = outline(motion)
                last?.let { assertTrue("start $start, cut $cut, again $again, frame $n: jumps by ${jump(it, now)}", jump(it, now) < 5.2 * (1 + max(motion.shape().tall, 0.0))) }
                last = now
                assertTrue("never stops", n++ < 700)
            }
            val out = if (again > 0) start else !start
            assertEquals(out, motion.out)
            assertEquals(!out, motion.joined)
            assertEquals(if (out) 140.0 else 126.0, motion.width, 0.0)
            assertEquals(if (out) 60.0 else 0.0, motion.beside, 0.0)
            assertEquals(if (out) 86.0 - 26.0 else 10.0, motion.shape().d, 0.001)
            assertEquals(if (out) 1.0 else 0.0, motion.tone, 0.0)
            assertEquals(out, motion.seen)
        }
    }

    @Test fun colourAndIconGoOnFromWhereTheyAre() {
        for (cut in 1 until 150) {
            val motion = motion(false)
            motion.go(true)
            var tone = 0.0
            var icon = 0.0
            for (n in 0 until 300) {
                if (n == cut) motion.go(false)
                if (n == cut + 20) motion.go(true)
                motion.step(frame)
                assertEquals(tone, motion.tone, 0.05)
                assertEquals(icon, motion.icon, 0.06)
                tone = motion.tone
                icon = motion.icon
            }
        }
    }

    @Test fun onlyTheWidthChanges() {
        val motion = motion(false)
        motion.wideTo = 180.0
        assertTrue(motion.moving)
        repeat(200) { motion.step(frame) }
        assertFalse(motion.moving)
        assertEquals(180.0, motion.width, 0.0)
        assertFalse(motion.seen)
    }

    @Test fun aHigherPillKeepsTheDropInItsPlace() {
        val motion = motion(true)
        motion.big = 34.0
        assertEquals(140 + 8 + 26.0, motion.dropAt, 1e-6)
        motion.go(false)
        while (motion.moving) motion.step(frame)
        assertFalse(motion.seen)
        motion.go(true)
        while (motion.moving) motion.step(frame)
        assertEquals(140 + 8 + 26.0, motion.dropAt, 1e-6)
    }

    /** How high the outline is at each half unit, from the right end of all of it. */
    private fun outline(motion: DropMotion): DoubleArray {
        val s = motion.shape()
        val at = 60 - motion.beside + s.end
        return DoubleArray(240) {
            val x = it * 0.5 - 30 - at
            val bulge = 1 + s.fat * exp(-(x + 8).pow(2) / 968)
            var high = if (x <= 0) 26 * bulge else if (x < 26) sqrt(26.0 * 26 - x * x) * bulge else 0.0
            fun circle(x: Double, r: Double) { if (abs(x) < r) high = max(high, sqrt(r * r - x * x)) }
            fun arc(arc: Arc, r1: Double, to: Double, r2: Double, x: Double) {
                if (x <= arc.x * r1 / (r1 + arc.r) || x >= to + (arc.x - to) * r2 / (r2 + arc.r)) return
                val q = arc.r * arc.r - (x - arc.x).pow(2)
                if (q > 0) high = max(high, arc.y - sqrt(q))
            }
            circle(x - s.d, s.r)
            val drops = ((x - s.middle + 2) / 4).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
            val tall = 1 + s.tall * (1 - drops / 2)
            s.neck?.let { n -> arc(n, 26.0, s.d, s.r, x) }
            s.pill?.let { l -> arc(l.arc, 26.0, l.at, l.tip, x); circle(x - l.at, l.tip) }
            s.drop?.let { l -> arc(l.arc, s.r, l.at, l.tip, s.d - x); circle(s.d - x - l.at, l.tip) }
            high * tall
        }
    }

    /** Ends move sideways: what counts is how far a place is from the outline before, up or a few units along. */
    private fun jump(a: DoubleArray, b: DoubleArray): Double = b.indices.maxOf { i ->
        listOf(0, -2, 2, -6, 6, -10, 10).minOf { abs(b[i] - (a.getOrNull(i + it) ?: 1e9)) }
    }
}
