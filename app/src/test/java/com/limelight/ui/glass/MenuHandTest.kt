// The numbers are those of ui-prototype/press/sim.js with what the user approved on 2026-12-28, for frames of 1/120 s.
package com.limelight.ui.glass

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuHandTest {
    private val menu = Rect(100f, 50f, 400f, 450f)

    @Test fun glassGoesAlongAsInThePrototype() {
        val flex = MenuFlex()
        // A frame, then how far the left and the upper edge are from their places, the width and the height
        val table = mapOf(
            5 to floatArrayOf(0.223f, 0.118f, 299.785f, 400.112f), 20 to floatArrayOf(3.982f, 2.111f, 296.169f, 401.991f),
            30 to floatArrayOf(6.482f, 3.437f, 293.764f, 403.241f), 40 to floatArrayOf(4.371f, 2.318f, 295.794f, 402.186f),
            60 to floatArrayOf(0.433f, 0.230f, 299.584f, 400.216f),
        )
        for (i in 1..60) {
            if (i <= 20) flex.move(1f, 6f)
            flex.step(1 / 120.0)
            val row = table[i] ?: continue
            val now = flex.of(menu, right = true, HandFeel.Flex, 1f)
            val seen = floatArrayOf(now.left - menu.left, now.top - menu.top, now.width, now.height)
            for (n in row.indices) assertEquals("frame $i, number $n", row[n], seen[n], 0.02f)
        }
    }

    @Test fun glassComesBackAndThenRests() {
        val flex = MenuFlex()
        assertTrue(flex.still)
        repeat(1000) { flex.move(0f, 50f); flex.step(1 / 120.0) }
        // It has an end, however far the finger goes
        assertEquals(400 * (1 + 0.017 * 0.7), flex.of(menu, false, HandFeel.Flex, 1f).height.toDouble(), 0.1)
        assertFalse(flex.still)
        repeat(240) { flex.step(1 / 120.0) }
        assertTrue(flex.still)
        assertEquals(menu, flex.of(menu, false, HandFeel.Flex, 1f))
    }

    @Test fun lightSlidesFromRowToRow() {
        val mark = MenuMark()
        val table = mapOf(
            4 to floatArrayOf(8f, 48f, 0.441f), 20 to floatArrayOf(8f, 48f, 0.995f), 24 to floatArrayOf(39.519f, 50.885f, 1f),
            30 to floatArrayOf(92.062f, 55.586f, 1f), 50 to floatArrayOf(112.249f, 58f, 1f), 56 to floatArrayOf(112.045f, 58f, 0.642f),
        )
        for (i in 1..200) {
            when (i) {
                1 -> mark.to(Rect(0f, 8f, 100f, 56f))
                21 -> mark.to(Rect(0f, 112f, 100f, 170f))
                51 -> mark.to(null)
            }
            mark.step(1 / 120.0)
            val row = table[i] ?: continue
            val seen = floatArrayOf(mark.top, mark.high, mark.there)
            for (n in row.indices) assertEquals("frame $i, number $n", row[n], seen[n], 0.06f)
        }
        assertTrue(mark.still)
        assertEquals(0f, mark.there)
    }
}
