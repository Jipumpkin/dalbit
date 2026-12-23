package com.limelight.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GreyBackdropTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun flatColourBecomesItsGreyAndStaysFlatToTheEdges() {
        val pixels = IntArray(40 * 30) { rgb(200, 40, 90) }
        GreyBackdrop.greyBlur(pixels, 40, 30, 7.5f)
        val grey = 78 // 0.2126 * 200 + 0.7152 * 40 + 0.0722 * 90
        assertTrue(pixels.all { it == rgb(grey, grey, grey) })
    }

    @Test
    fun blurSpreadsAlikeAcrossAndDown() {
        val n = 41
        val pixels = IntArray(n * n) { rgb(0, 0, 0) }
        for (y in 15..25) for (x in 15..25) pixels[y * n + x] = rgb(255, 255, 255)
        GreyBackdrop.greyBlur(pixels, n, n, 4f)
        val mid = n / 2
        for (d in 0..mid) {
            assertEquals(pixels[mid * n + mid + d], pixels[(mid + d) * n + mid])
            assertEquals(pixels[mid * n + mid + d], pixels[mid * n + mid - d])
        }
        assertTrue(pixels[mid * n + mid] and 0xFF > pixels[mid * n + mid + 10] and 0xFF)
    }
}
