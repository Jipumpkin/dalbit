package com.limelight.ui.pcs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.limelight.TestLogSuppressor
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvHTTP
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.ui.intro.isExistingPairedPc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [33],
    shadows = [com.limelight.shadows.ShadowMoonBridge::class, com.limelight.shadows.ShadowGameManager::class],
)
class PcDetailsNullSafetyTest {
    private lateinit var context: Context

    companion object {
        private const val NONE = "—"

        @BeforeClass @JvmStatic fun suppressLogs() = TestLogSuppressor.install()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `status texts fall back when state and pairState are both null`() {
        val pc = ComputerDetails().apply {
            state = null
            pairState = null
            name = null
            uuid = null
            activeAddress = null
            macAddress = null
        }

        val (stateText, pairText) = pcDetailStatusTexts(pc, NONE)
        assertEquals(NONE, stateText)
        assertEquals(NONE, pairText)
    }

    @Test
    fun `status texts fall back when state is UNKNOWN or OFFLINE and pairState is null`() {
        val unknownPc = ComputerDetails().apply {
            state = ComputerDetails.State.UNKNOWN
            pairState = null
        }
        assertEquals("UNKNOWN" to NONE, pcDetailStatusTexts(unknownPc, NONE))

        val offlinePc = ComputerDetails().apply {
            state = ComputerDetails.State.OFFLINE
            pairState = null
        }
        assertEquals("OFFLINE" to NONE, pcDetailStatusTexts(offlinePc, NONE))
    }

    @Test
    fun `status texts format online paired pc`() {
        val pc = ComputerDetails().apply {
            state = ComputerDetails.State.ONLINE
            pairState = PairState.PAIRED
        }
        assertEquals("ONLINE" to "PAIRED", pcDetailStatusTexts(pc, NONE))
    }

    @Test
    fun `edit address text handles null and mutated null address`() {
        assertEquals("", pcDetailEditText(null))
        assertEquals("192.168.0.10", pcDetailEditText(ComputerDetails.AddressTuple("192.168.0.10", NvHTTP.DEFAULT_HTTP_PORT)))
        assertEquals("192.168.0.10:48000", pcDetailEditText(ComputerDetails.AddressTuple("192.168.0.10", 48000)))
        val mutatedNull = ComputerDetails.AddressTuple("192.168.0.10", NvHTTP.DEFAULT_HTTP_PORT).apply {
            address = null
        }
        assertEquals("", pcDetailEditText(mutatedNull))
    }

    @Test
    fun `pc card and list model handle nullable fields safely`() {
        val nullFields = ComputerDetails().apply {
            state = null
            pairState = null
            name = null
            uuid = null
            activeAddress = null
            macAddress = null
        }
        val card = PcCard(nullFields)
        assertEquals("", card.uuid)
        assertEquals(PowerMode.WAKE, PcCard.modeOf(nullFields))
        assertFalse(isExistingPairedPc(nullFields, isDebugPc = false))

        val unknownNullPair = ComputerDetails().apply {
            uuid = "pc-1"
            name = null
            state = ComputerDetails.State.UNKNOWN
            pairState = null
        }
        assertEquals(PowerMode.WAKE, PcCard.modeOf(unknownNullPair))
        assertFalse(isExistingPairedPc(unknownNullPair, isDebugPc = false))

        val model = PcListModel(context)
        // Missing UUID is ignored instead of crashing on upsert
        model.upsert(nullFields)
        assertTrue(model.pcs.isEmpty())

        // Multiple PCs with null name sort safely without NPE
        model.upsert(unknownNullPair)
        model.upsert(ComputerDetails().apply {
            uuid = "pc-2"
            name = null
            state = ComputerDetails.State.OFFLINE
            pairState = null
        })
        model.upsert(ComputerDetails().apply {
            uuid = "pc-3"
            name = "Alpha"
            state = ComputerDetails.State.ONLINE
            pairState = PairState.PAIRED
        })
        assertEquals(3, model.pcs.size)
        assertTrue(isExistingPairedPc(model.find("pc-3")!!.details, isDebugPc = false))
    }
}
