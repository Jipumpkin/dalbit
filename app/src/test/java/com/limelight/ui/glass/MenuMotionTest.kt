// The numbers are those of ui-prototype/menu/sim.js, which the user approved on 2026-12-25, for frames of 1/120 s.
package com.limelight.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MenuMotionTest {
    /** One of the prototype's buttons, and the size of its menu. */
    private class Spot(x: Float, y: Float, w: Float, h: Float, menu: Size) {
        val button = Rect(Offset(x, y), Size(w, h))
        val menu = Rect(overButton(button, menu, Screen, 24f), menu)
    }

    private val more = Spot(492f, 48f, 52f, 52f, Size(300f, 160f))
    private val chip = Spot(268f, 48f, 148f, 52f, Size(340f, 284f))
    private val card = Spot(194f, 374f, 44f, 44f, Size(350f, 398f))

    private fun MenuMotion.at(spot: Spot) = shape(spot.button, spot.button, spot.menu, 38f)

    private fun MenuShape.numbers() =
        listOf(box.left, box.top, box.width, box.height, r, size, ink, haze, body, glow, own, ownHaze)

    /** Each row: a frame, then x, y, width, height and radius of the glass, and what [numbers] has after them, then the button left behind. */
    private fun follow(spot: Spot, open: String, shut: String) {
        val motion = MenuMotion()
        for ((way, table) in listOf(true to open, false to shut)) {
            motion.turn(way)
            var frame = 0
            for (line in table.trim().lines()) {
                val row = line.split(",").map { it.trim().toFloat() }
                while (frame < row[0]) { motion.step(1 / 120.0); frame++ }
                val now = motion.at(spot).numbers() + motion.away
                for (i in 1 until row.size) assertEquals("open $way, frame $frame, number $i", row[i], now[i - 1], 0.02f)
            }
        }
        while (!motion.still) motion.step(1 / 120.0)
        assertRect(spot.button, motion.at(spot).box)
    }

    @Test fun growsAsInThePrototype() = follow(
        more,
        """
        2, 491.0288, 50.6019, 52.3312, 55.36, 26.1656, 0.0523, 0, 6, 0, 0.28, 0.9999, 0.4936, 0.0543
        5, 482.1317, 63.6, 59.1414, 68.8122, 29.5707, 0.25, 0, 6, 0.0125, 0.2544, 0.1685, 4.9892, 0.7935
        9, 449.0937, 63.0278, 90.1576, 92.4782, 38, 0.55, 0, 6, 0.4065, 0.1232, 0, 5, 1
        14, 385.1219, 55.679, 154.2327, 119.8632, 38, 0.8141, 0.4735, 5.3706, 0.9899, 0.0021, 0, 5, 1
        20, 312.3426, 49.2323, 228.9875, 142.4912, 38, 0.9546, 1, 1.1706, 1, 0, 0, 5, 1
        30, 250.5156, 48, 293.2064, 158.4386, 38, 0.9993, 1, 0, 1, 0, 0, 5, 1
        45, 239.5145, 48, 304.6794, 161.0637, 38, 1.0098, 1, 0, 1, 0, 0, 5, 1
        120, 244, 48, 300, 160, 38, 1, 1, 0, 1, 0, 0, 5, 1
        """,
        """
        2, 262.9393, 48, 280.2648, 155.405, 38, 0.9953, 0.6, 2.4, 1, 0, 0, 5, 1
        6, 352.6949, 52.2137, 187.3901, 130.632, 38, 0.8907, 0, 6, 1, 0, 0, 5, 1
        12, 453.7864, 63.3315, 85.59, 89.8608, 38, 0.5199, 0, 6, 1, 0, 0, 5, 1
        18, 485.949, 63.487, 55.9424, 64.3123, 27.9712, 0.186, 0, 6, 0.6132, 0, 0.5088, 3.9979, 0.5273
        26, 492.7405, 48, 51.2595, 51.6775, 25.6297, 0, 0, 6, 0, 0, 1, 0, 0
        34, 496.1921, 48, 47.8079, 50.1744, 23.904, 0, 0, 6, 0, 0, 1, 0, 0
        """,
    )

    @Test fun aLongButtonDrawsItselfTogether() = follow(
        chip,
        """
        2, 267.889, 50.6019, 146.4802, 59.2177, 26.5112
        5, 275.2299, 63.6, 130.4439, 88.1151, 34.1638
        9, 259.0668, 63.0278, 139.3991, 138.9533, 38
        14, 204.4739, 55.679, 195.6356, 197.7801, 38
        20, 144.6271, 49.2323, 260.9404, 246.3886, 38
        30, 83.0256, 48, 331.7921, 280.6458, 38
        45, 71.1062, 48, 345.7291, 286.285, 38
        120, 76, 48, 340, 284, 38
        """,
        """
        2, 96.1465, 48, 316.5214, 274.1293, 38
        6, 179.6014, 52.2137, 222.1016, 220.9132, 38
        12, 261.9314, 63.3315, 137.0321, 133.3306, 38
        18, 273.4791, 63.487, 134.9073, 78.4486, 31.2102
        26, 268.5733, 48, 147.4267, 51.3073, 25.6536
        34, 271.2455, 48, 144.7545, 48.0784, 24.0392
        """,
    )

    @Test fun aHighMenuGrowsEvenly() = follow(
        card,
        """
        2, 194, 376.2016, 53.5199, 55.0132, 22.6817
        5, 194, 387.2, 91.6345, 99.1066, 32.8851
        9, 194, 386.7158, 158.6883, 176.6787, 38
        14, 194, 380.4976, 236.2789, 266.4403, 38
        20, 194, 375.0427, 300.3918, 340.6101, 38
        30, 194, 374, 345.5759, 392.8819, 38
        45, 194, 374, 353.0138, 401.4866, 38
        120, 194, 374, 350, 398, 38
        """,
        """
        2, 194, 374, 336.9809, 382.9387, 38
        6, 194, 377.5655, 266.7906, 301.7382, 38
        12, 194, 386.9728, 151.2722, 168.0993, 38
        18, 194, 387.1044, 78.8847, 84.3568, 28.947
        26, 194, 374, 43.0863, 42.943, 21.4715
        34, 194, 374, 38.8275, 38.0162, 19.0081
        """,
    )

    @Test fun atRestItIsTheButtonOrTheMenu() {
        for (spot in listOf(more, chip, card)) {
            val motion = MenuMotion()
            assertTrue(motion.still)
            assertRect(spot.button, motion.at(spot).box)
            assertEquals(spot.button.height / 2, motion.at(spot).r, 0.01f)
            motion.turn(true)
            motion.settle()
            assertTrue(motion.still)
            assertRect(spot.menu, motion.at(spot).box)
            assertEquals(listOf(38f, 1f, 1f, 0f, 1f, 0f, 0f), motion.at(spot).numbers().subList(4, 11))
        }
    }

    @Test fun turnsRoundAtAnyMomentWithoutAJump() {
        for (spot in listOf(more, chip, card)) {
            // How much each number changes in a 240th of a second on a way without a turn; with one it may be half as much again
            val most = FloatArray(12)
            fun MenuMotion.go(steps: Int, look: (Int, Float) -> Unit) {
                var last = at(spot).numbers()
                repeat(steps) {
                    step(1 / 240.0)
                    val now = at(spot).numbers()
                    for (i in now.indices) look(i, abs(now[i] - last[i]))
                    last = now
                }
            }
            MenuMotion().run { for (way in listOf(true, false)) { turn(way); go(400) { i, much -> most[i] = maxOf(most[i], much) } } }
            for (first in 0..160 step 3) for (second in listOf(1, 7, 20, 45)) {
                val motion = MenuMotion()
                fun go(steps: Int) = motion.go(steps) { i, much ->
                    assertTrue("$first, $second: number $i changed by $much, ${most[i]} without a turn", much <= most[i] * 1.5f + 0.01f)
                }
                motion.turn(true); go(first)
                motion.turn(false); go(second)
                motion.turn(true); go(5)
                motion.turn(false); go(600)
                assertTrue(motion.still)
                assertRect(spot.button, motion.at(spot).box)
            }
        }
    }

    /** A question in the place of the menu, as [MenuGrowth] does it. */
    private fun MenuMotion.asks(spot: Spot, question: Rect) {
        moved(spot.menu, question)
        swap()
        asks = true
    }

    @Test fun turnsIntoAQuestionAndBackAtAnyMomentWithoutAJump() {
        for (spot in listOf(more, chip, card)) {
            val question = Rect(overButton(spot.button, Question, Screen, 24f), Question)
            // The old text and the new one count together: at the change one takes the place of the other
            fun MenuShape.all() = listOf(box.left, box.top, box.right, box.bottom, r, ink + gone, body, glow, own, ask, there)
            val most = FloatArray(11)
            fun MenuMotion.go(steps: Int, place: Rect, look: (Int, Float) -> Unit) {
                var last = shape(spot.button, spot.button, place, 38f).all()
                repeat(steps) {
                    step(1 / 240.0)
                    val now = shape(spot.button, spot.button, place, 38f).all()
                    for (i in now.indices) look(i, abs(now[i] - last[i]))
                    last = now
                }
            }
            MenuMotion().run {
                val watch = { i: Int, much: Float -> most[i] = maxOf(most[i], much) }
                turn(true); go(400, spot.menu, watch)
                asks(spot, question); go(400, question, watch)
                turn(false); go(400, question, watch)
            }
            for (first in 1..160 step 5) for (second in listOf(1, 7, 20, 45, 90)) for (melts in listOf(false, true)) {
                val motion = MenuMotion()
                fun go(steps: Int, place: Rect) = motion.go(steps, place) { i, much ->
                    // To melt is not on the way that was watched
                    val limit = if (i == 10) 0.04f else most[i] * 1.6f + 0.02f
                    assertTrue("$first, $second, $melts: number $i changed by $much, not more than $limit", much <= limit)
                }
                motion.turn(true); go(first, spot.menu)
                val before = motion.at(spot).box
                motion.asks(spot, question)
                assertRect(before, motion.shape(spot.button, spot.button, question, 38f).box, 0.6f)
                go(second, question)
                motion.turn(false, melts); go(3, question)
                motion.turn(true); go(6, question)
                motion.turn(false, melts); go(700, question)
                assertTrue(motion.still)
                if (melts) assertEquals(0f, motion.shape(spot.button, spot.button, question, 38f).there, 0f)
                motion.again()
                assertRect(spot.button, motion.shape(spot.button, spot.button, question, 38f).box)
            }
        }
    }

    /** Why [MenuFeel.WaryDeaf] is there: the second tap of a double one on "End session", the last item but one, could hit the red button. */
    @Test fun theRedButtonCanBeWhereTheItemWas() {
        val room = Size(1423f, 889f)
        val menu = Size(320f, 420f)
        val hit = listOf(Offset(60f, 60f), Offset(1310f, 60f), Offset(60f, 780f), Offset(1310f, 780f)).map { corner ->
            val button = Rect(corner, Size(52f, 52f))
            val item = Rect(overButton(button, menu, room, 24f) + Offset(8f, menu.height - 8 - 52 * 2), Size(menu.width - 16, 52f))
            val red = Rect(overButton(button, Question, room, 24f) + Offset(22f, Question.height - 22 - 52 * 2 - 10), Size(Question.width - 44, 52f))
            red.overlaps(item)
        }
        assertEquals(listOf(false, false, true, true), hit)
        assertTrue(MenuFeel.WaryDeaf >= 500)
    }

    @Test fun aSwipePullsAtItAndItGoesOnFromThere() {
        for (letsGo in listOf(true, false)) {
            val motion = MenuMotion()
            motion.turn(true)
            motion.settle()
            var last = motion.at(more)
            fun go(steps: Int, most: Float) = repeat(steps) {
                motion.step(1 / 120.0)
                val now = motion.at(more)
                assertTrue("the glass jumped", kotlin.math.abs(now.box.height - last.box.height) <= most * more.menu.height)
                assertTrue("the text jumped by ${now.size - last.size}", now.ink < 0.05f || kotlin.math.abs(now.size - last.size) <= most)
                last = now
            }
            for (i in 1..10) { motion.pull(i / 10f); go(2, 0.05f) }
            go(120, 0.05f)
            // It stays where the finger is, small enough for its text and as sharp as before
            assertTrue(motion.still)
            assertTrue(last.box.height < 0.85f * more.menu.height)
            assertTrue(last.size * more.menu.height <= last.box.height + 0.5f && last.size * more.menu.width <= last.box.width + 0.5f)
            assertEquals(listOf(1f, 0f), listOf(last.ink, last.haze))
            if (letsGo) motion.turn(false) else motion.pull(0f)
            go(240, 0.08f)
            assertTrue(motion.still)
            assertRect(if (letsGo) more.button else more.menu, motion.at(more).box)
        }
    }

    @Test fun aPressedButtonGoesOnFromTheSizeItHas() {
        val motion = MenuMotion()
        val pressed = more.button.inflate(4f)
        assertRect(pressed, motion.shape(more.button, pressed, more.menu, 38f).box)
        // Its light goes over into the flash
        assertEquals(0.16f, motion.shape(more.button, pressed, more.menu, 38f, light = 0.16f).glow, 0.001f)
    }

    @Test fun coversItsButtonOnTheSideThatHasRoom() {
        val menu = Size(320f, 300f)
        fun at(x: Float, y: Float) = overButton(Rect(Offset(x, y), Size(52f, 52f)), menu, Size(1400f, 850f), 24f)
        assertEquals(Offset(100f, 100f), at(100f, 100f))
        assertEquals(Offset(1300f + 52 - 320, 100f), at(1300f, 100f))
        assertEquals(Offset(100f, 700f + 52 - 300), at(100f, 700f))
        assertEquals(Offset(1300f + 52 - 320, 700f + 52 - 300), at(1300f, 700f))
    }

    @Test fun staysAwayFromTheEdges() {
        val room = Size(700f, 400f)
        // Partly beyond the end of a list, and higher than there is room on either side
        assertEquals(Offset(700f - 24 - 320, 24f), overButton(Rect(Offset(690f, 150f), Size(52f, 52f)), Size(320f, 352f), room, 24f))
        assertEquals(Offset(24f, 24f), overButton(Rect(Offset(-20f, 10f), Size(52f, 52f)), Size(320f, 200f), room, 24f))
    }

    private fun assertRect(expected: Rect, actual: Rect, near: Float = 0.02f) {
        assertEquals(expected.left, actual.left, near)
        assertEquals(expected.top, actual.top, near)
        assertEquals(expected.right, actual.right, near)
        assertEquals(expected.bottom, actual.bottom, near)
    }

    private companion object {
        val Screen = Size(568f, 880f)
        /** That of a question with one line of text. */
        val Question = Size(320f, 214f)
    }
}
