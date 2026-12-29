package com.limelight.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMarkTest {
    /** Three rows of 48 with 2 between them. */
    private val rows = mapOf(0 to (0f to 48f), 1 to (50f to 48f), 2 to (100f to 48f))

    @Test
    fun `the nearest item is the one under the finger`() {
        assertEquals(0, nearestSlot(47f, rows))
        assertEquals(1, nearestSlot(51f, rows))
        assertEquals(2, nearestSlot(140f, rows))
    }

    @Test
    fun `beside the items it is the closer one`() {
        assertEquals(0, nearestSlot(-300f, rows))
        assertEquals(2, nearestSlot(900f, rows))
        assertEquals(0, nearestSlot(48.5f, rows))
        assertEquals(1, nearestSlot(49.5f, rows))
        assertEquals(-1, nearestSlot(10f, emptyMap()))
    }

    @Test
    fun `items of different lengths change over at their border and not between their middles`() {
        val items = mapOf(0 to (0f to 100f), 1 to (100f to 300f))
        assertEquals(0, nearestSlot(99f, items))
        assertEquals(1, nearestSlot(101f, items))
    }

    @Test
    fun `it sits straight under a finger in the middle and only leans to one at the edge`() {
        assertEquals(1f, markAt(74f, rows), 0.0001f)
        for (at in 0..148) {
            val mark = markAt(at.toFloat(), rows)
            assertTrue("$at: $mark", kotlin.math.abs(mark - nearestSlot(at.toFloat(), rows)) <= 0.0801f)
        }
        assertTrue(markAt(52f, rows) < 1f)
        assertTrue(markAt(96f, rows) > 1f)
    }

    @Test
    fun `hidden slots are skipped when finding the nearest item`() {
        val visible = rows.filterKeys { it != 2 }
        assertEquals(1, nearestSlot(140f, visible))
        assertEquals(1f, markAt(140f, visible).coerceAtMost(1.08f), 0.0801f)
        assertTrue(markAt(140f, visible) <= 1.0801f)
    }
}
