package com.limelight.ui.pcs

import androidx.compose.runtime.derivedStateOf
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PcCardTest {
    private val pc = ComputerDetails().apply {
        uuid = "a"
        name = "PC"
        state = ComputerDetails.State.UNKNOWN
        pairState = PairState.PAIRED
    }

    @Test
    fun `who reads the card is told of a change, though the service writes in the same object`() {
        val card = PcCard(pc)
        val state = derivedStateOf { card.details.state }
        val running = derivedStateOf { card.details.runningGameId }
        assertEquals(ComputerDetails.State.UNKNOWN, state.value)
        assertEquals(0, running.value)
        pc.state = ComputerDetails.State.ONLINE
        card.update(pc)
        assertEquals(ComputerDetails.State.ONLINE, state.value)
        pc.runningGameId = 7
        card.update(pc)
        assertEquals(7, running.value)
    }

    @Test
    fun `a poll that finds nothing new tells nobody`() {
        val card = PcCard(pc)
        var asked = 0
        val name = derivedStateOf { asked++; card.details.name }
        name.value
        card.update(pc)
        name.value
        assertEquals(1, asked)
    }
}
