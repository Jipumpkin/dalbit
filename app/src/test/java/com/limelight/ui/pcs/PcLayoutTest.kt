package com.limelight.ui.pcs

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PcLayoutTest {
    private fun of(width: Int, height: Int, largeText: Boolean = false) = pcLayout(width.dp, height.dp, largeText)

    @Test fun `only a wide upright window gets the two lines`() {
        assertEquals("13 inch, upright", PcLayout.Two, of(889, 1423))
        assertEquals("nearly square, upright", PcLayout.Two, of(841, 883))
        assertEquals("open foldable, upright", PcLayout.Stack, of(701, 841))
        assertEquals("8 inch, upright", PcLayout.Stack, of(601, 962))
        assertEquals("half of a 13 inch tablet", PcLayout.Stack, of(705, 889))
    }

    @Test fun `on its side everything stays as it was`() {
        assertEquals("13 inch", PcLayout.Line, of(1423, 889))
        assertEquals("open foldable", PcLayout.Line, of(841, 701))
        assertEquals("phone", PcLayout.Line, of(891, 411))
        assertEquals("small window", PcLayout.Stack, of(700, 400))
    }

    @Test fun `large text goes one under the other sooner`() {
        assertEquals(PcLayout.Stack, of(889, 1423, largeText = true))
        assertEquals(PcLayout.Stack, of(962, 601, largeText = true))
        assertEquals(PcLayout.Line, of(1423, 889, largeText = true))
    }
}
