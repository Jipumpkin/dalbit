package com.limelight.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureLightTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun tellsThePartsApart() {
        // White in the lower right quarter
        val light = PictureLight.of(200, 200, 1f) { x, y -> if (x >= 100 && y >= 100) white else black }
        assertEquals(1f, light.mean(0.6f, 0.6f, 0.9f, 0.9f), 0.01f)
        assertEquals(0f, light.mean(0.1f, 0.6f, 0.4f, 0.9f), 0.01f)
        assertEquals(0.25f, light.mean(0f, 0f, 1f, 1f), 0.01f)
    }

    @Test fun seesOnlyWhatACropShows() {
        // A wide picture on a high card: its white sides are cut off
        val wide = PictureLight.of(400, 200, 0.5f) { x, _ -> if (x in 150..249) black else white }
        assertEquals(0f, wide.mean(0f, 0f, 1f, 1f), 0.01f)
        // A high one on a wide card: its white ends are
        val high = PictureLight.of(200, 400, 2f) { _, y -> if (y in 150..249) black else white }
        assertEquals(0f, high.mean(0f, 0f, 1f, 1f), 0.01f)
    }

    @Test fun nothingDrawnIsNotBlack() {
        assertNull(brightness(IntArray(25)))
        assertEquals(0f, brightness(IntArray(25) { black })!!, 0f)
        assertEquals(1f, brightness(IntArray(25) { white })!!, 0.01f)
    }

    @Test fun aPartSmallerThanACellStillHasAValue() {
        val light = PictureLight.of(100, 100, 1f) { _, _ -> white }
        assertEquals(1f, light.mean(0.5f, 0.5f, 0.501f, 0.501f), 0.01f)
        assertEquals(1f, light.mean(0.99f, 0.99f, 1.2f, 1.2f), 0.01f)
    }
}
