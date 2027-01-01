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
    fun `markAt returns exact slot index at each slot center`() {
        assertEquals(0f, markAt(24f, rows), 0.0001f)
        assertEquals(1f, markAt(74f, rows), 0.0001f)
        assertEquals(2f, markAt(124f, rows), 0.0001f)
    }

    @Test
    fun `markAt sits halfway between adjacent rows on their boundary`() {
        assertEquals(0.5f, markAt(49f, rows), 0.0001f)
    }

    @Test
    fun `markAt moves monotonically and smoothly across all slots`() {
        var prev = markAt(0f, rows)
        for (at in 1..148) {
            val curr = markAt(at.toFloat(), rows)
            assertTrue("not monotonic at $at: $prev -> $curr", curr >= prev)
            assertTrue("discontinuity at $at: $prev -> $curr", curr - prev <= 0.03f)
            prev = curr
        }
    }

    @Test
    fun `slotAt of markAt centers on finger for unequal slot widths`() {
        val items = mapOf(0 to (0f to 100f), 1 to (100f to 300f))
        for (at in 50..250) {
            val slot = slotAt(markAt(at.toFloat(), items), items)!!
            val center = slot.first + slot.second / 2f
            assertEquals("at $at", at.toFloat(), center, 0.01f)
        }
    }

    @Test
    fun `hidden slots are skipped cleanly`() {
        assertEquals(1, nearestSlot(140f, rows.filterKeys { it != 2 }))
        val stale = mapOf(0 to (0f to 48f), 1 to (999f to 10f), 2 to (100f to 48f))
        val visible = stale.filterKeys { it != 1 }
        assertEquals(1f, markAt(74f, visible), 0.0001f)
        val slot = slotAt(1f, visible)!!
        assertEquals(50f, slot.first, 0.0001f)
        assertEquals(48f, slot.second, 0.0001f)
    }

    @Test
    fun `markAt clamps cleanly outside first and last centers`() {
        assertEquals(0f, markAt(-300f, rows), 0.0001f)
        assertEquals(2f, markAt(900f, rows), 0.0001f)
    }
}
