package com.limelight.ui.pcs

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.preference.PreferenceManager
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.profiles.SettingsLayers
import com.limelight.ui.status.StatusPcs
import com.limelight.utils.PcAdder

/** When each PC was last streamed from (written when a stream starts). */
object LastConnect {
    private const val FILE = "dalbit_last_connect"

    @JvmStatic
    fun record(context: Context, pcUuid: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putLong(pcUuid, System.currentTimeMillis()).apply()
    }

    fun get(context: Context, pcUuid: String): Long =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getLong(pcUuid, 0L)
}

/** What the power button of a card does. */
enum class PowerMode { WAKE, PAIR, SLEEP, NONE }

/** What a card and its menu show of a PC. */
private data class Seen(
    val name: String?, val state: ComputerDetails.State?, val paired: PairState?, val running: Int, val mac: String?, val nvidia: Boolean,
) {
    constructor(d: ComputerDetails) : this(d.name, d.state, d.pairState, d.runningGameId, d.macAddress, d.nvidiaServer)
}

/** One PC of the list. The screen reads the state fields; PcView writes them. */
@Stable
class PcCard(details: ComputerDetails) {
    private var live = details
    private var seen by mutableStateOf(Seen(details))
    /**
     * As the computer service last gave it. The service hands over the same object each time and writes in it, so Compose
     * cannot tell a change by it: who reads this is told by [seen], and only when something changed that the card shows.
     */
    val details: ComputerDetails get() = seen.let { live }
    /** Settings changed for this PC only (its settings layer). */
    var custom by mutableIntStateOf(0)
    var presetsOn by mutableStateOf(true)
    /** Epoch millis, 0 if never. */
    var lastConnect by mutableLongStateOf(0L)

    val uuid: String get() = live.uuid
    var powerMode by mutableStateOf(modeOf(details))
        private set
    private var modeSince = SystemClock.uptimeMillis()

    fun update(d: ComputerDetails) {
        live = d
        seen = Seen(d)
        val m = modeOf(d)
        if (m != powerMode) {
            powerMode = m
            modeSince = SystemClock.uptimeMillis()
        }
    }

    /**
     * A tap that lands right after the button turned into the sleep button (the PC was just
     * found online) is ignored, so a wake tap aimed at a PC still being checked can never put
     * it to sleep.
     */
    fun powerArmed(): Boolean = powerMode != PowerMode.SLEEP || SystemClock.uptimeMillis() - modeSince >= SLEEP_ARM_DELAY_MS

    companion object {
        private const val SLEEP_ARM_DELAY_MS = 1500L

        fun modeOf(d: ComputerDetails): PowerMode = when {
            d.state == ComputerDetails.State.OFFLINE || d.state == ComputerDetails.State.UNKNOWN -> PowerMode.WAKE
            d.state == ComputerDetails.State.ONLINE && d.pairState != PairState.PAIRED -> PowerMode.PAIR
            d.state == ComputerDetails.State.ONLINE && !d.nvidiaServer -> PowerMode.SLEEP
            else -> PowerMode.NONE
        }
    }
}

/** What the card menu (and the long press) asks PcView to do. */
enum class PcAction {
    PAIR, PAIR_OTP, UNPAIR, WOL, DELETE, RESUME, QUIT, DETAILS, TEST_NETWORK, GAMESTREAM_EOL, MANAGEMENT_PAGE,
    SLEEP, QUIT_AND_SLEEP,
}

interface PcScreenActions {
    /** Opens the host's web page (to type the PIN) for the PC being paired. */
    fun openPairingWeb(uuid: String)

    fun openSettings()
    fun openPresets()
    fun openPcSettings(card: PcCard)
    fun addPc()
    /** Nothing goes on: its window can be made. */
    fun expectAddPc()
    /** The menu of [card] is open, from which its details may be asked for. Null when it is not any more. */
    fun expectDetails(card: PcCard?)
    fun updateCheck()
    fun help()
    fun hasHelp(): Boolean
    fun reportBug()
    /** A tap on the card. Returns true if the card's menu should open instead (offline PC). */
    fun tapCard(card: PcCard): Boolean
    /** The primary button: continue/open apps, pair or wake. */
    fun primary(card: PcCard)
    /** The orange sleep button (and wake/pair when the power button is asked for). */
    fun power(card: PcCard)
    /** What [power] would do that the settings want a question before, or null. */
    fun asksPower(card: PcCard): PcAction?
    /** Does it. What cannot be undone has been asked about by then. */
    fun action(card: PcCard, action: PcAction)
    /** Whether the PC is the debug PC (no power or pairing). */
    fun isDebug(card: PcCard): Boolean
}

/** The PC list as Compose state. */
@Stable
/** A pairing in progress: [pin] is shown to the user to type on the PC; null for the OTP flow. */
class PairingInfo(val name: String, val pin: String?, val uuid: String)

class PcListModel(private val context: Context) {
    val pcs = mutableStateListOf<PcCard>()

    /** Set while a pairing waits for the PC; the screen shows the PIN card over the list. */
    var pairing by mutableStateOf<PairingInfo?>(null)

    /** Set while the window to add a PC by its address is open. */
    var adding by mutableStateOf<PcAdder?>(null)
    /** The next one, whose window is made already. */
    var addingSoon by mutableStateOf<PcAdder?>(null)

    fun find(uuid: String): PcCard? = pcs.firstOrNull { it.uuid == uuid }

    /** Adds or replaces a PC, kept in name order. */
    fun upsert(details: ComputerDetails) {
        StatusPcs.update(details)
        val existing = find(details.uuid)
        if (existing != null) {
            existing.update(details)
            refreshMeta(existing)
            return
        }
        val card = PcCard(details)
        refreshMeta(card)
        val i = pcs.indexOfFirst { it.details.name.lowercase() > details.name.lowercase() }
        if (i < 0) pcs.add(card) else pcs.add(i, card)
    }

    fun remove(uuid: String) {
        pcs.removeAll { it.uuid == uuid }
        StatusPcs.remove(uuid)
    }

    /** Re-reads the per-PC settings count, preset switch and last connection (back from a screen). */
    fun refreshAll() {
        pcs.forEach(::refreshMeta)
    }

    private fun refreshMeta(card: PcCard) {
        val layers = SettingsLayers.of(context)
        card.custom = layers.count(SettingsLayers.Layer.pc(card.uuid))
        // The switch for every PC comes first; a PC can only turn presets off for itself
        card.presetsOn = layers.presetsEnabled(card.uuid) &&
            PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PreferenceConfiguration.NETWORK_PRESETS_PREF_STRING, false)
        card.lastConnect = LastConnect.get(context, card.uuid)
    }
}
