package com.limelight.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

/** A 1000 px list with 200 px covered at the start and 100 px at the end. */
class FocusScrollTest {
    private fun scroll(offset: Float, size: Float) = insetScrollDistance(offset, size, 1000f, 200f, 100f)

    @Test fun clearItemStays() {
        assertEquals(0f, scroll(200f, 300f), 0f)
        assertEquals(0f, scroll(600f, 300f), 0f)
    }

    @Test fun itemUnderTheBarComesOut() = assertEquals(-200f, scroll(0f, 300f), 0f)

    @Test fun itemPastTheEndComesIn() = assertEquals(150f, scroll(750f, 300f), 0f)

    @Test fun tooBigItemShowsItsStart() {
        assertEquals(100f, scroll(300f, 800f), 0f)
        assertEquals(0f, scroll(200f, 800f), 0f)
    }
}
