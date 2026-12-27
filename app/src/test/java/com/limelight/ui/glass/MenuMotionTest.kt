// The numbers are those of ui-prototype/morph/sim.js (table.js), which the user approved on 2026-12-27, for frames of 1/120 s.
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

    private fun MenuMotion.at(spot: Spot, place: Rect = spot.menu): MenuShape {
        lay(spot.button, place)
        return shape(spot.button, 38f)
    }

    private fun MenuShape.numbers() = listOf(
        box.left, box.top, box.width, box.height, egg, drop?.width ?: 0f, neck, size, ink, haze, body, tone, glow, own, ownHaze,
    )

    /** Each row: a frame, then what [numbers] has. */
    private fun follow(spot: Spot, open: String, shut: String) {
        val motion = MenuMotion()
        for ((way, table) in listOf(true to open, false to shut)) {
            motion.at(spot)
            motion.turn(way)
            var frame = 0
            for (line in table.trim().lines()) {
                val row = line.split(",").map { it.trim().toFloat() }
                while (frame < row[0]) { motion.step(1 / 120.0); frame++ }
                val now = motion.at(spot).numbers()
                for (i in 1 until row.size) assertEquals("open $way, frame $frame, number $i", row[i], now[i - 1], 0.06f)
            }
        }
        while (!motion.still) motion.step(1 / 120.0)
        assertRect(spot.button, motion.at(spot).box)
    }

    @Test fun growsAsInThePrototype() = follow(
        more,
        """
        3, 492.25, 48.25, 51.499, 51.499, 1, 51.499, 0, 0.6, 0, 8, 0, 1, 1, 0, 5
        6, 495.312, 88.509, 45.375, 46.564, 1, 37.057, 33.865, 0.6, 0, 8, 0, 0.969, 1, 0, 5
        10, 470.258, 110.828, 73.742, 71.389, 1, 4.333, 34, 0.65, 0, 8, 0, 0, 0.433, 0, 5
        14, 413.905, 106.961, 130.095, 97.571, 1, 0, 0, 0.758, 0.067, 8, 0.183, 0, 0, 0, 5
        18, 352.779, 90.49, 191.221, 122.08, 1, 0, 0, 0.876, 0.333, 6.5, 0.55, 0, 0, 0, 5
        24, 282.407, 64.793, 261.593, 147.77, 0.92, 0, 0, 1.007, 0.733, 3.5, 1, 0, 0, 0, 5
        34, 235.526, 45.253, 308.474, 163.22, 0.342, 0, 0, 1.064, 1, 0, 1, 0, 0, 0, 5
        60, 243.535, 48.006, 300.465, 160.178, 0, 0, 0, 0.99, 1, 0, 1, 0, 0, 0, 5
        150, 244, 48, 300, 160, 0, 0, 0, 1, 1, 0, 1, 0, 0, 0, 5
        """,
        """
        2, 251.253, 49.276, 292.185, 157.449, 0.033, 0, 0, 1, 0.733, 1.867, 0.7, 0, 0, 0, 5
        6, 293.203, 61.516, 246.99, 141.191, 0.248, 0, 0, 1, 0.2, 5.6, 0.1, 0, 0, 0, 5
        10, 347.246, 66.187, 188.765, 117.372, 0.562, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        14, 397.593, 67.069, 134.522, 92.01, 0.853, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        18, 438.085, 66.882, 90.896, 68.643, 0.998, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        24, 478.816, 66.878, 47.014, 40.825, 1, 35.853, 13.799, 1, 0, 8, 0, 0.673, 0, 0.45, 3.917
        30, 500.517, 67.684, 23.634, 22.521, 1, 46.302, 0.152, 1, 0, 8, 0, 0.999, 0, 0.9, 0.667
        """,
    )

    @Test fun aLongButtonLeavesAsAWhole() = follow(
        chip,
        """
        3, 268.713, 48.25, 146.575, 51.499, 1, 0, 0, 0.6, 0, 8, 0, 1, 1, 0, 5
        6, 277.427, 85.576, 129.145, 47.928, 1, 0, 0, 0.6, 0, 8, 0, 0.969, 1, 0, 5
        10, 251.167, 111.819, 164.833, 93.65, 1, 0, 0, 0.65, 0, 8, 0, 0, 0.433, 0, 5
        14, 207.539, 115.031, 208.461, 149.893, 1, 0, 0, 0.758, 0.067, 8, 0.183, 0, 0, 0, 5
        18, 160.216, 103.534, 255.784, 202.542, 1, 0, 0, 0.876, 0.333, 6.5, 0.55, 0, 0, 0, 5
        24, 105.734, 77.984, 310.266, 257.728, 0.92, 0, 0, 1.007, 0.733, 3.5, 1, 0, 0, 0, 5
        34, 69.44, 48.699, 346.56, 290.916, 0.342, 0, 0, 1.064, 1, 0, 1, 0, 0, 0, 5
        60, 75.64, 47.528, 340.36, 284.381, 0, 0, 0, 0.99, 1, 0, 1, 0, 0, 0, 5
        150, 76, 48, 340, 284, 0, 0, 0, 1, 1, 0, 1, 0, 0, 0, 5
        """,
        """
        2, 83.037, 50.333, 331.106, 279.334, 0.033, 0, 0, 1, 0.733, 1.867, 0.7, 0, 0, 0, 5
        6, 123.738, 74.031, 279.668, 249.6, 0.248, 0, 0, 1, 0.2, 5.6, 0.1, 0, 0, 0, 5
        10, 176.173, 80.262, 213.401, 206.038, 0.562, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        14, 225.021, 78.11, 151.666, 159.655, 0.853, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        18, 264.309, 73.978, 102.015, 116.919, 0.998, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        24, 303.827, 69.528, 52.071, 66.043, 1, 102.043, 28.933, 1, 0, 8, 0, 0.332, 0, 0.45, 3.917
        30, 324.882, 68.337, 25.462, 32.567, 1, 131.783, 2.341, 1, 0, 8, 0, 0.999, 0, 0.9, 0.667
        """,
    )

    @Test fun aHighMenuGetsHighLast() = follow(
        card,
        """
        3, 194.212, 374.212, 43.576, 43.576, 1, 43.576, 0, 0.6, 0, 8, 0, 1, 1, 0, 5
        6, 197.111, 390.302, 41.637, 38.28, 1, 31.262, 7.319, 0.6, 0, 8, 0, 1, 1, 0, 5
        10, 196.408, 425.886, 94.119, 71.382, 1, 3.488, 34, 0.65, 0, 8, 0, 0.179, 0.433, 0, 5
        14, 194, 441.944, 173.118, 155.475, 1, 0, 0, 0.758, 0.067, 8, 0.183, 0, 0, 0, 5
        18, 194, 442.289, 242.56, 242.727, 1, 0, 0, 0.876, 0.333, 6.5, 0.55, 0, 0, 0, 5
        24, 194, 421.676, 315.349, 343.178, 0.92, 0, 0, 1.007, 0.733, 3.5, 1, 0, 0, 0, 5
        34, 194, 380.194, 359.122, 410.096, 0.342, 0, 0, 1.064, 1, 0, 1, 0, 0, 0, 5
        60, 194, 372.786, 350.503, 398.664, 0, 0, 0, 0.99, 1, 0, 1, 0, 0, 0, 5
        150, 194, 374, 350, 398, 0, 0, 0, 1, 1, 0, 1, 0, 0, 0, 5
        """,
        """
        2, 194.3, 379.251, 344.181, 387.498, 0.033, 0, 0, 1, 0.733, 1.867, 0.7, 0, 0, 0, 5
        6, 196.213, 423.096, 307.1, 326.758, 0.248, 0, 0, 1, 0.2, 5.6, 0.1, 0, 0, 0, 5
        10, 199.015, 438.494, 252.776, 248.508, 0.562, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        14, 201.999, 436.272, 194.932, 175.611, 0.853, 0, 0, 1, 0, 8, 0, 0, 0, 0, 5
        18, 204.748, 426.677, 141.638, 116.981, 0.998, 20.999, 34, 1, 0, 8, 0, 0, 0, 0.225, 5
        24, 208.021, 410.56, 78.191, 58.006, 1, 35.884, 34, 1, 0, 8, 0, 0.698, 0, 0.675, 2.292
        30, 210.174, 398.914, 36.445, 26.585, 1, 41.136, 19.319, 1, 0, 8, 0, 1, 0, 1, 0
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
            motion.at(spot).run {
                assertTrue(plain)
                assertEquals(listOf(38f, 1f, 1f, 0f, 1f, 0f, 0f, 0f), listOf(r, size, ink, haze, body, tone, glow, own))
            }
        }
    }

    /** The two of them one after the other: a low menu gets clear of its button, and so does one above it. */
    @Test fun getsClearOfItsButton() {
        val low = Spot(0f, 0f, 52f, 52f, Size(320f, 110f))
        val up = Spot(24f, 800f, 52f, 52f, Size(320f, 160f))
        for (spot in listOf(more, chip, card, low, up)) {
            val motion = MenuMotion()
            motion.at(spot)
            motion.turn(true)
            repeat(14) { motion.step(1 / 120.0) }
            val box = motion.at(spot).box
            val gap = if (spot.menu.center.y > spot.button.center.y) box.top - spot.button.bottom else spot.button.top - box.bottom
            assertTrue("$gap", gap > 4f)
        }
    }

    /**
     * What can be seen of it. As small as a button it is round, whatever it is. The size of the text counts as far as that is there, and
     * how dark it is behind it as far as the glass is that of a menu. [whole]: with the drop, in which the menu ends.
     */
    private fun MenuShape.moving(whole: Boolean) = (if (whole) all else box).run { listOf(left, top, right, bottom) } + listOf(if (box.height < 60) 1f else egg, (size - 1) * (ink + gone), ink + gone, body, there, ask * body)

    /** How much each of the numbers may change in a 240th of a second. */
    private val most = listOf(30f, 30f, 30f, 30f, 0.08f, 0.07f, 0.1f, 0.1f, 0.05f, 0.1f)

    private fun MenuMotion.go(steps: Int, spot: Spot, place: Rect = spot.menu) {
        repeat(steps) {
            val out = !unseen
            val before = at(spot, place)
            step(1 / 240.0)
            val whole = out && unseen
            val last = before.moving(whole)
            val now = at(spot, place).moving(whole)
            for (i in now.indices) assertTrue("number $i changed by ${now[i] - last[i]}", abs(now[i] - last[i]) <= most[i])
        }
    }

    @Test fun turnsRoundAtAnyMomentWithoutAJump() {
        for (spot in listOf(more, chip, card)) for (first in 0..160 step 3) for (second in listOf(1, 7, 20, 45, 70)) {
            val motion = MenuMotion()
            motion.at(spot)
            motion.turn(true); motion.go(first, spot)
            motion.turn(false); motion.go(second, spot)
            motion.turn(true); motion.go(5, spot)
            motion.turn(false); motion.go(600, spot)
            assertTrue(motion.still)
            assertRect(spot.button, motion.at(spot).box)
            motion.turn(true); motion.go(600, spot)
            assertTrue(motion.still)
            assertRect(spot.menu, motion.at(spot).box)
        }
    }

    /** A question in the place of the menu, as [MenuGrowth] does it. */
    private fun MenuMotion.asks() {
        moved()
        swap()
        asks = true
    }

    @Test fun turnsIntoAQuestionAndBackAtAnyMomentWithoutAJump() {
        for (spot in listOf(more, chip, card)) {
            val question = Rect(overButton(spot.button, Question, Screen, 24f), Question)
            // Nothing in it can be pressed before that
            for (first in 240 * MenuFeel.Deaf / 1000..240 step 5) for (second in listOf(1, 7, 20, 45, 90)) for (melts in listOf(false, true)) {
                val motion = MenuMotion()
                motion.at(spot)
                motion.turn(true); motion.go(first, spot)
                val before = motion.at(spot).box
                motion.asks()
                assertRect(before, motion.at(spot, question).box, 0.6f)
                motion.go(second, spot, question)
                motion.turn(false, melts); motion.go(3, spot, question)
                motion.turn(true); motion.go(6, spot, question)
                motion.turn(false, melts); motion.go(700, spot, question)
                assertTrue(motion.still)
                if (melts) assertEquals(0f, motion.at(spot, question).there, 0f)
                motion.again()
                assertRect(spot.button, motion.at(spot, question).box)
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
            motion.at(more)
            motion.turn(true)
            motion.settle()
            var last = motion.at(more)
            fun go(steps: Int, most: Float) = repeat(steps) {
                motion.step(1 / 120.0)
                val now = motion.at(more)
                assertTrue("the glass jumped", kotlin.math.abs(now.all.height - last.all.height) <= most * more.menu.height)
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
            go(240, 0.12f)
            assertTrue(motion.still)
            assertRect(if (letsGo) more.button else more.menu, motion.at(more).box)
        }
    }

    @Test fun aPressedButtonGoesOnFromTheSizeItHas() {
        val motion = MenuMotion()
        val pressed = more.button.inflate(4f)
        motion.at(more)
        assertRect(pressed, motion.shape(pressed, 38f).box)
        assertEquals(0.16f, motion.shape(pressed, 38f, light = 0.16f).glow, 0.001f)
        motion.turn(true)
        motion.step(0.001)
        assertRect(pressed, motion.shape(pressed, 38f).box)
        assertRect(pressed, motion.shape(pressed, 38f).drop!!)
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
