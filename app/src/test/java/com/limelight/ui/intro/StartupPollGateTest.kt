package com.limelight.ui.intro

import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for [StartupPollGate]. */
class StartupPollGateTest {
    private fun pc(
        uuid: String = "pc-1",
        name: String = "Jipmupkin",
        state: ComputerDetails.State = ComputerDetails.State.ONLINE,
        pairState: PairState = PairState.PAIRED,
        runningGameId: Int = 42,
        mac: String = "AA:BB:CC:DD:EE:FF",
        localIp: String = "192.168.0.10",
    ): ComputerDetails = ComputerDetails().apply {
        this.uuid = uuid
        this.name = name
        this.state = state
        this.pairState = pairState
        this.runningGameId = runningGameId
        this.runningGameUUID = "game-42"
        this.macAddress = mac
        this.localAddress = ComputerDetails.AddressTuple(localIp, 47989)
        this.remoteAddress = ComputerDetails.AddressTuple("203.0.113.5", 47989)
        this.activeAddress = ComputerDetails.AddressTuple(localIp, 47989)
        this.httpsPort = 47984
        this.nvidiaServer = false
        this.serverCommands = mutableListOf("cmd-1")
    }

    @Test
    fun `first real pc sighting emits isolated unknown copy while buffering latest snapshot`() {
        val gate = StartupPollGate(isDebugPc = { it.uuid == "debug" }, holdInitially = true)
        val live = pc(state = ComputerDetails.State.ONLINE, runningGameId = 99)

        val shown = gate.onUpdate(live)!!
        assertNotSame(live, shown)
        assertEquals(ComputerDetails.State.UNKNOWN, shown.state)
        assertEquals(0, shown.runningGameId)
        assertNull(shown.runningGameUUID)
        assertEquals("pc-1", shown.uuid)
        assertEquals("Jipmupkin", shown.name)
        assertEquals("AA:BB:CC:DD:EE:FF", shown.macAddress)
        assertEquals("192.168.0.10:47989", shown.localAddress.toString())
        assertEquals(PairState.PAIRED, shown.pairState)
        assertEquals(47984, shown.httpsPort)
        assertEquals(listOf("cmd-1"), shown.serverCommands)

        // Original shared object is untouched
        assertEquals(ComputerDetails.State.ONLINE, live.state)
        assertEquals(99, live.runningGameId)

        // Mutate the shared object after polling — buffered snapshot must stay isolated
        live.state = ComputerDetails.State.OFFLINE
        live.runningGameId = 0
        live.remoteAddress.port = 50000
        live.serverCommands.add("cmd-2")

        assertTrue(gate.isHolding())
        assertEquals(1, gate.pendingCount())
        val flushed = gate.flush()
        assertFalse(gate.isHolding())
        assertEquals(0, gate.pendingCount())
        assertEquals(1, flushed.size)
        assertEquals(ComputerDetails.State.ONLINE, flushed[0].state)
        assertEquals(99, flushed[0].runningGameId)
        assertEquals("game-42", flushed[0].runningGameUUID)
        assertEquals(47989, flushed[0].remoteAddress.port)
        assertEquals(listOf("cmd-1"), flushed[0].serverCommands)
    }

    @Test
    fun `subsequent updates while holding replace buffered state and suppress ui update`() {
        val gate = StartupPollGate(isDebugPc = { false }, holdInitially = true)
        val live = pc(state = ComputerDetails.State.UNKNOWN, runningGameId = 0)

        val first = gate.onUpdate(live)!!
        assertEquals(ComputerDetails.State.UNKNOWN, first.state)

        live.state = ComputerDetails.State.OFFLINE
        assertNull(gate.onUpdate(live))

        live.state = ComputerDetails.State.ONLINE
        live.runningGameId = 7
        live.pairState = PairState.PAIRED
        assertNull(gate.onUpdate(live))

        val flushed = gate.flush()
        assertEquals(1, flushed.size)
        assertEquals(ComputerDetails.State.ONLINE, flushed[0].state)
        assertEquals(7, flushed[0].runningGameId)
        assertEquals(PairState.PAIRED, flushed[0].pairState)

        // After flush, updates flow through immediately
        live.state = ComputerDetails.State.OFFLINE
        assertSame(live, gate.onUpdate(live))
        assertTrue(gate.flush().isEmpty())
    }

    @Test
    fun `debug pc bypasses gate completely`() {
        val gate = StartupPollGate(isDebugPc = { it.uuid == "debug" }, holdInitially = true)
        val debugPc = pc(uuid = "debug", name = "Debug PC", state = ComputerDetails.State.ONLINE, runningGameId = 1)

        assertSame(debugPc, gate.onUpdate(debugPc))
        assertEquals(0, gate.pendingCount())
        assertTrue(gate.flush().isEmpty())
    }

    @Test
    fun `disabled gate passes updates straight through`() {
        val gate = StartupPollGate(isDebugPc = { false }, holdInitially = false)
        val live = pc(state = ComputerDetails.State.ONLINE)

        assertFalse(gate.isHolding())
        assertSame(live, gate.onUpdate(live))
        assertEquals(0, gate.pendingCount())
    }

    @Test
    fun `remove drops buffered pc so flush cannot resurrect it`() {
        val gate = StartupPollGate(isDebugPc = { false }, holdInitially = true)
        val p1 = pc(uuid = "pc-1", name = "One", state = ComputerDetails.State.ONLINE)
        val p2 = pc(uuid = "pc-2", name = "Two", state = ComputerDetails.State.OFFLINE)

        gate.onUpdate(p1)
        gate.onUpdate(p2)
        assertEquals(2, gate.pendingCount())

        gate.onRemove("pc-1")
        assertEquals(1, gate.pendingCount())

        val flushed = gate.flush()
        assertEquals(listOf("pc-2"), flushed.map { it.uuid })

        // Re-adding pc-1 after flush passes through directly
        assertSame(p1, gate.onUpdate(p1))
    }

    @Test
    fun `copy handles nullable fields without throwing`() {
        val gate = StartupPollGate(isDebugPc = { false }, holdInitially = true)
        val sparse = ComputerDetails().apply {
            uuid = "pc-sparse"
            name = null
            state = null
            pairState = null
            activeAddress = null
            localAddress = null
            remoteAddress = null
            manualAddress = null
            ipv6Address = null
            vpnAddress = null
            macAddress = null
            serverCommands = null
        }

        val placeholder = gate.onUpdate(sparse)!!
        assertEquals("pc-sparse", placeholder.uuid)
        assertEquals(ComputerDetails.State.UNKNOWN, placeholder.state)
        assertNull(placeholder.name)
        assertNull(placeholder.pairState)
        assertNull(placeholder.serverCommands)
        assertEquals(1, gate.flush().size)
    }

    @Test
    fun `copyAddress ignores mutated null address tuple`() {
        val broken = pc()
        broken.localAddress = ComputerDetails.AddressTuple("192.168.0.10", 47989).apply {
            address = null
        }

        val copy = StartupPollGate.copyAsUnknown(broken)
        assertNull(copy.localAddress)
    }

    @Test
    fun `flush delay matches brief breathing constant`() {
        assertEquals(100L, StartupPollGate.FLUSH_DELAY_MS)
    }
}
