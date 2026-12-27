package com.limelight.ui.apps

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLayoutTest {
    private fun grid(width: Int, height: Int, apps: Int, infoRoom: Int = 248) =
        appGrid(height > width, width.dp, height.dp, apps, infoRoom.dp)

    @Test fun `an upright 13 inch tablet has three columns, and the text at their left edge`() {
        val grid = grid(889, 1423, 3)!!
        assertEquals(3, grid.columns)
        assertEquals(100.5f, grid.left.value, 0.01f)
        assertEquals("right under the row", 462f, grid.infoTop!!.value, 0.01f)
    }

    @Test fun `the text stays at the bottom when the cards leave no room for it`() {
        assertNotNull(grid(889, 1423, 9)!!.infoTop)
        assertNull(grid(889, 1423, 10)!!.infoTop)
        assertNull("large text needs more", grid(889, 1423, 9, 80 + 168 * 2)!!.infoTop)
    }

    @Test fun `smaller windows have fewer columns`() {
        assertEquals("8 inch", 2, grid(601, 962, 12)!!.columns)
        assertEquals("open foldable", 2, grid(701, 841, 12)!!.columns)
        assertEquals("nearly square", 3, grid(841, 883, 12)!!.columns)
        assertEquals("half of a 13 inch tablet", 2, grid(705, 889, 12)!!.columns)
        assertEquals(1, grid(400, 889, 12)!!.columns)
        for (width in 300..1000) grid(width, 1423, 12)!!.let { assertTrue("$width", it.columns == 1 || it.left >= 40.dp) }
    }

    @Test fun `one row on its side, and upright without the height for a row and its text`() {
        assertNull(grid(1423, 889, 12))
        assertNull(grid(500, 675, 12))
        assertNotNull(grid(500, 676, 12))
    }

    @Test fun `the one row is as it was`() {
        val large = appRow(889.dp)
        assertEquals(116.dp, large.top)
        assertEquals(1f, large.shrink)
        val phone = appRow(411.dp)
        assertTrue(phone.low)
        assertEquals(104.dp, phone.top)
        assertEquals((411f - 104 - 16 - 44) / 296, phone.shrink, 0.001f)
        assertEquals("cards never get smaller than this", 0.6f, appRow(300.dp).shrink)
    }
}
