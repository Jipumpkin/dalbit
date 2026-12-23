// No reference: which PC the status panel speaks of is the user's own rule (liquid-glass-plan.md, small task 3).
package com.limelight.ui.status

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateMapOf
import com.limelight.binding.PlatformBinding
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.computers.IdentityManager
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvApp
import com.limelight.nvstream.http.NvHTTP
import com.limelight.ui.pcs.LastConnect
import com.limelight.utils.CacheHelper
import com.limelight.utils.DebugStream
import java.io.StringReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One PC as the status panel needs it. Equal while nothing shown changed, so a poll that finds nothing new draws nothing. */
@Immutable
data class StatusPc(
    val uuid: String,
    val name: String,
    val online: Boolean,
    /** Its address and HTTP port, null before it is known. */
    val target: Pair<String, Int>?,
    /** The app that runs on it, 0 for none. */
    val runningId: Int,
) {
    companion object {
        fun of(d: ComputerDetails) = StatusPc(
            d.uuid, d.name.orEmpty(), d.state == ComputerDetails.State.ONLINE,
            if (DebugStream.isDebugPc(d)) DebugStream.LAN_ADDRESS to NvHTTP.DEFAULT_HTTP_PORT
            else (d.activeAddress ?: d.localAddress ?: d.manualAddress ?: d.remoteAddress)?.let { it.address to it.port },
            if (d.state == ComputerDetails.State.ONLINE) d.runningGameId else 0,
        )
    }
}

/**
 * What the PC list and the app list last heard of the PCs. The status panel of every screen reads it, so the
 * screens without a PC of their own (settings, help) show the same as the PC list. Main thread only.
 */
object StatusPcs {
    private val pcs = mutableStateMapOf<String, StatusPc>()
    /** As the computer service gave them, and when. */
    private val heard = HashMap<String, Pair<ComputerDetails, Long>>()

    @JvmStatic
    fun update(details: ComputerDetails) {
        val pc = StatusPc.of(details)
        heard[pc.uuid] = details to SystemClock.uptimeMillis()
        if (pcs[pc.uuid] != pc) pcs[pc.uuid] = pc
    }

    @JvmStatic
    fun remove(uuid: String) {
        pcs.remove(uuid)
        heard.remove(uuid)
    }

    fun details(uuid: String): ComputerDetails? = heard[uuid]?.first

    /** Asks the PC itself, unless a list that is up just did: the screens over the lists do not poll. */
    suspend fun refresh(context: Context, pc: StatusPc) {
        val (known, at) = heard[pc.uuid] ?: return
        if (DebugStream.isDebugPc(pc.uuid) || at != 0L && SystemClock.uptimeMillis() - at < FRESH_MS) return
        val now = withContext(Dispatchers.IO) {
            val id = IdentityManager(context).uniqueId
            val crypto = PlatformBinding.getCryptoProvider(context)
            listOfNotNull(known.activeAddress, known.localAddress, known.manualAddress, known.remoteAddress).distinct().firstNotNullOfOrNull { address ->
                runCatching {
                    NvHTTP(address, if (address == known.activeAddress) known.httpsPort else 0, id, known.serverCert, crypto)
                        .getComputerDetails(false).takeIf { it.uuid == pc.uuid }?.also { it.activeAddress = address }
                }.getOrNull()
            }
        }
        // A list may have heard more meanwhile
        if (heard[pc.uuid]?.second != at) return
        update(if (now != null) ComputerDetails(known).apply { update(now) } else ComputerDetails(known).apply { state = ComputerDetails.State.OFFLINE })
    }

    /** After a session ended here, before the next poll says so. */
    fun ended(uuid: String) {
        pcs[uuid]?.let { pcs[uuid] = it.copy(runningId = 0) }
    }

    fun find(uuid: String): StatusPc? = pcs[uuid]

    private const val FRESH_MS = 3000L

    val isEmpty: Boolean get() = pcs.isEmpty()

    /** The PC for the screens that are not about one. */
    fun pick(context: Context): StatusPc? = pick(pcs.values) { LastConnect.get(context, it) }

    /** Runs an app, else was connected to last, else is online; among several the one connected to last, then by name. */
    internal fun pick(all: Collection<StatusPc>, lastConnect: (String) -> Long): StatusPc? {
        val byUse = all.sortedWith(compareByDescending<StatusPc> { lastConnect(it.uuid) }.thenBy { it.name.lowercase() })
        return byUse.firstOrNull { it.runningId != 0 }
            ?: byUse.firstOrNull { lastConnect(it.uuid) > 0 }
            ?: byUse.firstOrNull { it.online }
    }

    /** Fills in the [saved] PCs. They were not heard from yet. */
    fun fill(saved: List<ComputerDetails>) = saved.forEach {
        if (it.uuid in pcs) return@forEach
        update(it)
        heard[it.uuid] = it to 0L
    }

    /** The saved PCs, for a screen that is up before any list was (the app was restarted on it). Blocking. */
    fun saved(context: Context): List<ComputerDetails> = runCatching {
        val db = ComputerDatabaseManager(context)
        try { db.allComputers } finally { db.close() }
    }.getOrDefault(emptyList())

    /** The app as the PC's saved app list has it, null when that does not know it. Blocking. */
    fun app(context: Context, uuid: String, appId: Int): NvApp? = runCatching {
        if (uuid == DebugStream.PC_UUID) DebugStream.ensureApps(context)
        val xml = CacheHelper.readInputStreamToString(CacheHelper.openCacheFileForInput(context.cacheDir, "applist", uuid))
        NvHTTP.getAppListByReader(StringReader(xml)).firstOrNull { it.appId == appId }
    }.getOrNull()
}
