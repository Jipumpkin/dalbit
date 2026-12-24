package com.limelight.ui.status

import androidx.compose.ui.unit.dp
import com.limelight.ui.glass.panelScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusPanelTest {
    private fun pc(name: String, online: Boolean = true, running: Int = 0) = StatusPc(name, name, online, null, running)

    @Test
    fun `the PC with a running app comes first, then the last one used, then one that is online`() {
        val used = mapOf("b" to 5L, "c" to 9L)
        fun pick(vararg all: StatusPc) = StatusPcs.pick(all.toList()) { used[it] ?: 0L }?.uuid
        assertEquals("a", pick(pc("c"), pc("b"), pc("a", running = 7)))
        assertEquals("c", pick(pc("b", running = 1), pc("c", running = 2)))
        assertEquals("c", pick(pc("a"), pc("b"), pc("c", online = false)))
        assertEquals("d", pick(pc("e"), pc("a", online = false), pc("d")))
        assertNull(pick(pc("a", online = false)))
        assertNull(pick())
    }

    @Test
    fun `jitter is the mean difference between neighbours`() {
        assertNull(Latency.of(emptyList()))
        assertEquals(Latency(4, 0), Latency.of(listOf(4f)))
        assertEquals(Latency(5, 2), Latency.of(listOf(4f, 6f, 4f, 6f)))
        assertEquals("less than a millisecond still shows as one", 1, Latency.of(listOf(0.2f, 0.3f))!!.mean)
        assertFalse(Latency(80, 10).poor)
        assertTrue(Latency(81, 0).poor)
        assertTrue(Latency(4, 11).poor)
    }

    @Test
    fun `bad values`() {
        assertTrue(DeviceStatus(controllerBattery = 20).batteryLow)
        assertFalse(DeviceStatus(controllerBattery = 21).batteryLow)
        assertTrue(DeviceStatus(wifiDbm = -70).signalWeak)
        assertFalse(DeviceStatus(wifiDbm = -69).signalWeak)
        assertTrue(DeviceStatus(refreshHz = 60, maxHz = 120).displaySlow)
        assertFalse(DeviceStatus(refreshHz = 120, maxHz = 120).displaySlow)
        assertTrue(DeviceStatus(thermal = 2).hot)
        assertFalse("what cannot be read is not bad", DeviceStatus().run { batteryLow || signalWeak || displaySlow || hot })
        assertEquals(listOf("2.4GHz", "5GHz", "6GHz", null), listOf(2437, 5180, 5955, 0).map { DeviceStatus.band(it) })
    }

    @Test
    fun `the pieces shrink together to fit a phone held sideways, but not below their text`() {
        assertEquals(1f, panelScale(900.dp, 800.dp, 1f), 0.001f)
        assertEquals(352f / 428f, panelScale(800.dp, 352.dp, 1f), 0.001f)
        assertEquals("the rest is scrolled", 0.76f, panelScale(800.dp, 200.dp, 1f), 0.001f)
        assertEquals(1f, panelScale(800.dp, 352.dp, 1.4f), 0.001f)
        assertEquals("never wider than the screen", 0.5f, panelScale(214.dp, 800.dp, 1f), 0.001f)
    }
}
