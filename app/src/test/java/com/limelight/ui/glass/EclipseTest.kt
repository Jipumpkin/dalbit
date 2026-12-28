package com.limelight.ui.glass

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

/** The places are the prototype's (`ui-prototype/wall`). */
class EclipseTest {
    private fun check(w: Float, h: Float, x: Float, y: Float, r: Float) = Eclipse(Size(w, h)).run {
        assertEquals(x, center.x, 0.1f)
        assertEquals(y, center.y, 0.1f)
        assertEquals(r, radius, 0.1f)
    }

    @Test fun tablet() = check(1423f, 889f, 1138.4f, 956.9f, 725.7f)
    @Test fun uprightTablet() = check(889f, 1423f, 764.5f, 1138.4f, 668.8f)
    @Test fun phone() = check(891f, 411f, 712.8f, 561.3f, 454.4f)
}
