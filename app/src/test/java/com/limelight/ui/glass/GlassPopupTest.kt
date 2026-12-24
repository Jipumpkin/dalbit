package com.limelight.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassPopupTest {
    private val menu = Size(400f, 300f)

    @Test fun growsFromTheCornerNextToItsButton() {
        // Above the menu, a little inside its right edge, as the buttons of the top bar
        assertOrigin(0.975f, 0f, originTowards(Offset(1690f, 90f), Offset(1300f, 140f), menu))
        // Beyond its right edge
        assertOrigin(1f, 0f, originTowards(Offset(1720f, 90f), Offset(1300f, 140f), menu))
        // Below its left edge
        assertOrigin(0f, 1f, originTowards(Offset(100f, 900f), Offset(120f, 500f), menu))
    }

    @Test fun followsTheButtonWhenTheEdgeOfTheScreenPushedTheMenuAside() {
        // The button is beside the middle of the menu's edge, not at a corner
        assertOrigin(0.25f, 0f, originTowards(Offset(400f, 100f), Offset(300f, 150f), menu))
        assertOrigin(0f, 0.5f, originTowards(Offset(200f, 300f), Offset(300f, 150f), menu))
    }

    private fun assertOrigin(x: Float, y: Float, origin: androidx.compose.ui.graphics.TransformOrigin) {
        assertEquals(x, origin.pivotFractionX, 0.01f)
        assertEquals(y, origin.pivotFractionY, 0.01f)
    }
}
