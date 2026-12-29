// The numbers are those of ui-prototype/press/sim.js with what the user approved on 2026-12-28.
package com.limelight.ui.glass.liquid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PressMoveTest {
    private val density = Density(1f)

    @Test fun isThatOfThePrototype() {
        // Width, height, how far it is dragged; then where its middle goes and how much larger it is
        for (row in listOf(
            listOf(52f, 52f, 0f, 0f, 0f, 0f, 1.365f, 1.365f),
            listOf(52f, 52f, 20f, 0f, 0.995f, 0f, 1.392f, 1.365f),
            listOf(52f, 52f, 300f, -400f, 4.782f, -6.375f, 1.429f, 1.478f),
            listOf(148f, 52f, 0f, 900f, 0f, 8f, 1.128f, 1.153f),
            listOf(148f, 52f, 50f, 50f, 2.349f, 2.349f, 1.141f, 1.133f),
            listOf(60f, 60f, 3000f, 0f, 8f, 0f, 1.507f, 1.317f),
        )) {
            val move = density.pressMove(PressFeel.Button, 1f, Offset(row[2], row[3]), Size(row[0], row[1]))
            listOf(move.x, move.y, move.scaleX, move.scaleY).forEachIndexed { i, it -> assertEquals("$row, number $i", row[4 + i], it, 0.002f) }
        }
    }

    @Test fun hasAnEndHoweverFarItIsDragged() {
        val size = Size(52f, 52f)
        val rest = density.pressMove(PressFeel.Button, 1f, Offset.Zero, size)
        for (far in 0..5000 step 50) {
            val move = density.pressMove(PressFeel.Button, 1f, Offset(far.toFloat(), 0f), size)
            assertTrue(move.x <= 8f)
            assertTrue((move.scaleX - rest.scaleX) * 52f <= 12f)
        }
    }

    @Test fun leavesRoomBesideTheNextOne() {
        assertEquals(19.dp, PressFeel.beside(12.dp))
        assertEquals(11.dp, PressFeel.beside(8.dp))
    }
}
