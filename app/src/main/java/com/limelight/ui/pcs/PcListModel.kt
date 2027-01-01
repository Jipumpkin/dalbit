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
import com.limelight.utils.DebugStream
import com.limelight.utils.PcAdder
import org.json.JSONArray

/** Saved manual order of PCs (UUID list). Debug PCs are excluded so test runs never touch user order. */
object PcOrder {
    private const val FILE = "dalbit_pc_order"
    private const val KEY = "order"

    @JvmStatic
    fun read(context: Context): List<String> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val seen = LinkedHashSet<String>(array.length())
            for (i in 0 until array.length()) {
                val id = array.optString(i).trim()
                if (id.isNotEmpty() && !DebugStream.isDebugPc(id)) seen += id
            }
            seen.toList()
        }.getOrDefault(emptyList())
    }

    @JvmStatic
    fun save(context: Context, uuids: List<String>) {
        val cleaned = LinkedHashSet<String>(uuids.size)
        for (raw in uuids) {
            val id = raw.trim()
            if (id.isNotEmpty() && !DebugStream.isDebugPc(id)) cleaned += id
        }
        val editor = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY).apply()
        } else {
            val array = JSONArray()
            cleaned.forEach(array::put)
            editor.putString(KEY, array.toString()).apply()
        }
    }

    @JvmStatic
    fun remove(context: Context, uuid: String) {
        if (uuid.isBlank()) return
        val current = read(context)
        if (uuid !in current) return
        save(context, current.filterNot { it == uuid })
    }

    fun <T> comparator(order: List<String>, nameOf: (T) -> String, uuidOf: (T) -> String): Comparator<T> {
        val rank = order.withIndex().associate { (i, id) -> id to i }
        return Comparator { a, b ->
            val ra = rank[uuidOf(a)] ?: Int.MAX_VALUE
            val rb = rank[uuidOf(b)] ?: Int.MAX_VALUE
            if (ra != rb) return@Comparator ra.compareTo(rb)
            val byName = nameOf(a).lowercase().compareTo(nameOf(b).lowercase())
            if (byName != 0) byName else uuidOf(a).compareTo(uuidOf(b))
        }
    }

    fun <T> sort(context: Context, items: List<T>, nameOf: (T) -> String, uuidOf: (T) -> String): List<T> =
        items.sortedWith(comparator(read(context), nameOf, uuidOf))
}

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

    val uuid: String get() = live.uuid.orEmpty()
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
            d.state != ComputerDetails.State.ONLINE -> PowerMode.WAKE
            d.pairState != PairState.PAIRED -> PowerMode.PAIR
            !d.nvidiaServer -> PowerMode.SLEEP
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

    private var savedOrder: List<String> = PcOrder.read(context)
    private var dragging = false
    private val pendingUpserts = LinkedHashMap<String, ComputerDetails>()

    /** Set while a pairing waits for the PC; the screen shows the PIN card over the list. */
    var pairing by mutableStateOf<PairingInfo?>(null)

    /** Set while the window to add a PC by its address is open. */
    var adding by mutableStateOf<PcAdder?>(null)
    /** The next one, whose window is made already. */
    var addingSoon by mutableStateOf<PcAdder?>(null)

    fun find(uuid: String): PcCard? = pcs.firstOrNull { it.uuid == uuid }

    /** Defers insertions of brand-new PCs while the user drags so list structure stays stable. */
    fun setDragging(active: Boolean) {
        if (dragging == active) return
        dragging = active
        if (!active && pendingUpserts.isNotEmpty()) {
            val pending = pendingUpserts.values.toList()
            pendingUpserts.clear()
            pending.forEach(::upsert)
        }
    }

    /** Adds or replaces a PC, kept in saved manual order (or name order before any custom order is saved). */
    fun upsert(details: ComputerDetails) {
        val uuid = details.uuid ?: return
        StatusPcs.update(details)
        val existing = find(uuid)
        if (existing != null) {
            existing.update(details)
            refreshMeta(existing)
            return
        }
        if (dragging) {
            pendingUpserts[uuid] = details
            return
        }
        val card = PcCard(details)
        refreshMeta(card)
        val order = PcOrder.comparator<PcCard>(savedOrder, { it.details.name.orEmpty() }, { it.uuid })
        val i = pcs.indexOfFirst { order.compare(it, card) > 0 }
        if (i < 0) pcs.add(card) else pcs.add(i, card)
    }

    fun remove(uuid: String) {
        pendingUpserts.remove(uuid)
        pcs.removeAll { it.uuid == uuid }
        StatusPcs.remove(uuid)
    }

    fun move(from: Int, to: Int) {
        if (from !in pcs.indices || to !in pcs.indices || from == to) return
        val moved = pcs.removeAt(from)
        pcs.add(to, moved)
        val real = pcs.map { it.uuid }.filter { it.isNotBlank() && !DebugStream.isDebugPc(it) }
        if (real.isNotEmpty()) {
            savedOrder = real
            PcOrder.save(context, real)
        }
    }

    fun moveBy(uuid: String, delta: Int) {
        val from = pcs.indexOfFirst { it.uuid == uuid }
        if (from < 0) return
        move(from, from + delta)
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
