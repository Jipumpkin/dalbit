// 참고 없음: 스플래시 동안 네트워크 폴링은 즉시 수행하되 UI 상태 반영만 버퍼링해 노출 직후 120Hz 연출을 보장하는 게이트(Y6-Refactor).
package com.limelight.ui.intro

import com.limelight.nvstream.http.ComputerDetails

/**
 * Buffers real PC online/offline UI transitions while the cold-start splash is active (and system
 * animations are on), without delaying background DB loading, LAN polling, or deep-link pairing.
 *
 * - First sighting of a real PC emits an isolated `UNKNOWN` copy (`runningGameId = 0`, metadata kept)
 *   so the card occupies its slot as "상태 확인중 / 깨우기" from the very first revealed frame and
 *   eager pre-warming (`CardMenu` / `PcDetails`) still runs normally.
 * - Subsequent updates replace the buffered isolated snapshot per UUID until [flush] is called.
 * - Debug PCs bypass the gate completely so automated test tooling (`open.py` / `nav.py`) sees
 *   immediate state.
 *
 * Main thread only.
 */
class StartupPollGate(
    private val isDebugPc: (ComputerDetails) -> Boolean,
    holdInitially: Boolean,
) {
    private var holding: Boolean = holdInitially
    private val buffered = LinkedHashMap<String, ComputerDetails>()
    private val seenUuids = HashSet<String>()

    fun isHolding(): Boolean = holding

    fun pendingCount(): Int = buffered.size

    /**
     * Filters a polled [details] update for the UI list model.
     * Never mutates [details]. Returns `null` when the update is buffered for a later [flush].
     */
    fun onUpdate(details: ComputerDetails): ComputerDetails? {
        if (!holding) return details
        if (isDebugPc(details)) return details
        val uuid = details.uuid ?: return details

        buffered[uuid] = copyComputerDetails(details)
        return if (seenUuids.add(uuid)) {
            copyAsUnknown(details)
        } else {
            null
        }
    }

    /** Drops any buffered update for a removed PC so [flush] cannot resurrect it. */
    fun onRemove(uuid: String?) {
        if (uuid == null) return
        buffered.remove(uuid)
        seenUuids.remove(uuid)
    }

    /** Releases the gate and returns the latest isolated snapshot for each buffered PC. */
    fun flush(): List<ComputerDetails> {
        holding = false
        if (buffered.isEmpty()) return emptyList()
        val out = buffered.values.toList()
        buffered.clear()
        return out
    }

    companion object {
        /** Short breathing room after [StartupPhase.REVEALED] so wake → open/sleep splits visibly at 120Hz. */
        const val FLUSH_DELAY_MS = 100L

        /** Creates an isolated copy of [src] so shared service objects are never mutated or read mid-write. */
        fun copyComputerDetails(src: ComputerDetails): ComputerDetails = ComputerDetails().apply {
            uuid = src.uuid
            name = src.name
            localAddress = copyAddress(src.localAddress)
            remoteAddress = copyAddress(src.remoteAddress)
            manualAddress = copyAddress(src.manualAddress)
            ipv6Address = copyAddress(src.ipv6Address)
            vpnAddress = copyAddress(src.vpnAddress)
            macAddress = src.macAddress
            serverCert = src.serverCert
            state = src.state
            permission = src.permission
            activeAddress = copyAddress(src.activeAddress)
            httpsPort = src.httpsPort
            externalPort = src.externalPort
            pairState = src.pairState
            runningGameId = src.runningGameId
            runningGameUUID = src.runningGameUUID
            rawAppList = src.rawAppList
            nvidiaServer = src.nvidiaServer
            vDisplaySupported = src.vDisplaySupported
            vDisplayDriverReady = src.vDisplayDriverReady
            serverCommands = src.serverCommands?.let(::ArrayList)
        }

        /** Creates an isolated initial placeholder copy with `state = UNKNOWN` and `runningGameId = 0`. */
        fun copyAsUnknown(src: ComputerDetails): ComputerDetails = copyComputerDetails(src).apply {
            state = ComputerDetails.State.UNKNOWN
            runningGameId = 0
            runningGameUUID = null
        }

        private fun copyAddress(src: ComputerDetails.AddressTuple?): ComputerDetails.AddressTuple? {
            if (src == null || src.address == null || src.port <= 0) return null
            return ComputerDetails.AddressTuple(src.address, src.port)
        }
    }
}
