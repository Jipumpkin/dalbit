// 참고: ui/apps의 화면 상태 모델, 시안 Settings.html (전역 › PC › 앱).
package com.limelight.ui.settings

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.limelight.AppView
import com.limelight.LimeLog
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingRequirements
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.LayerMigration
import com.limelight.profiles.SettingsLayers
import com.limelight.profiles.StreamTarget
import com.limelight.utils.DebugStream
import com.limelight.utils.NetworkProfileDetector
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

enum class Scope { GLOBAL, PC, APP }

/** [address] is the best guess until [SettingsModel.locate] has asked; [addresses] are all it can ask, best first. */
class PcChoice(
    val uuid: String, val name: String, val address: String?, val port: Int,
    val addresses: List<ComputerDetails.AddressTuple> = emptyList(),
) {
    fun at(found: ComputerDetails.AddressTuple) = PcChoice(uuid, name, found.address, found.port, addresses)

    companion object {
        @JvmStatic
        fun of(d: ComputerDetails): PcChoice {
            // The pretend PC has no address to try; the app list shows this one too
            if (DebugStream.isDebugPc(d.uuid)) return PcChoice(d.uuid, d.name ?: d.uuid, DebugStream.LAN_ADDRESS, 0)
            // The order ComputerManagerService polls in
            val all = listOfNotNull(
                d.activeAddress, d.localAddress, d.manualAddress, d.remoteAddress, d.ipv6Address, d.vpnAddress,
            ).distinct()
            val first = all.firstOrNull()
            return PcChoice(d.uuid, d.name ?: d.uuid, first?.address, first?.port ?: 0, all)
        }
    }
}
class AppChoice(val key: String, val name: String)
/** An app whose settings another can take over. [pc]: the name of its PC. */
class ImportSource(val target: StreamTarget, val name: String, val pc: String)

/** What the settings screen shows: the scope, the category and the settings as that scope has them. */
@Stable
class SettingsModel(private val context: Context) {
    private val requirements = SettingRequirements(context)

    var pcs by mutableStateOf<List<PcChoice>>(emptyList())
        private set

    var scope by mutableStateOf(Scope.GLOBAL)
        private set
    var pc by mutableStateOf<PcChoice?>(null)
        private set
    /** The app whose menu opened the settings. They offer no other: here one could not tell apps of the same name apart. */
    var app by mutableStateOf<AppChoice?>(null)
        private set
    var group by mutableStateOf(SettingGroup.VIDEO)
    /** What is searched for; null while the search is closed. Not kept after that. */
    var query: String? by mutableStateOf(null)

    /** The settings of the scope. A new object after every change, so the rows read again. */
    var settings by mutableStateOf(ScopedSettings(context, null, null))
        private set

    /** The connection to [pc]; null until [detectNetwork] answers. */
    private var network: Int? = null

    /** The open dialog. Here, so that a preset being edited survives turning the device. */
    internal var dialog: SettingsDialog? by mutableStateOf(null)
    /** Shared Presets dialog pre-warmed as a waiting GlassPopup layer while the settings screen waits unseen. */
    internal var soonPresets: SettingsDialog.Presets? by mutableStateOf(null)

    /** The presets this scope uses: those of the PC, or the shared ones. */
    fun presetBook() = PresetBook(context, if (scope == Scope.GLOBAL) null else pc?.uuid)

    /** Does this device have the setting at all? */
    fun available(spec: SettingSpec): Boolean = requirements.met(spec.requires)

    /** The categories that have a row in this scope. */
    val groups: List<SettingGroup> get() = SettingGroup.entries.filter { rows(it).isNotEmpty() }

    /** [group], or the first category when this scope has no row of it. */
    val shownGroup: SettingGroup get() = if (rows(group).isNotEmpty()) group else groups.first()

    fun rows(group: SettingGroup): List<SettingSpec> =
        SettingsRegistry.inGroup(group).filter { available(it) && settings.offers(it) }

    /** What this device can show, once it has been read. */
    var modes: DeviceModes? by mutableStateOf(null)

    /** The language when the settings were opened. */
    internal val languageAtStart: String = storedLanguage(context)

    /** The networks that count as home, which decide the kind of connection. */
    val homeWifi: String get() = settings.value(SettingsRegistry.find("edit_home_wifi_ssids")!!)?.toString().orEmpty()

    /** A row the device lists but cannot use: HDR on old SHIELD firmware, as in the old settings. */
    fun broken(spec: SettingSpec): Boolean = brokenHdr && spec.key == "checkbox_enable_hdr"
    private val brokenHdr = PreferenceConfiguration.isShieldAtvFirmwareWithBrokenHdr()

    fun changed(group: SettingGroup): Int = settings.changed(rows(group))

    /** The same rows as the categories' badges, so the two always add up. */
    val changedTotal: Int get() = SettingGroup.entries.sumOf { changed(it) }

    /** Presets turned off for this PC, as opposed to everywhere. */
    val presetsOffForPc: Boolean get() = !SettingsLayers.of(context).presetsEnabled(pc?.uuid)

    /** Reads the saved PCs. Off the main thread. */
    fun readPcs(): List<PcChoice> = try {
        val db = ComputerDatabaseManager(context)
        val raw = try {
            db.allComputers.filter { it.uuid != null }.map(PcChoice::of)
        } finally {
            db.close()
        }
        com.limelight.ui.pcs.PcOrder.sort(context, raw, { it.name }, { it.uuid })
    } catch (e: Exception) {
        LimeLog.warning("Settings: could not read the PC list: $e")
        emptyList()
    }

    /** Works out the connection to a PC (a name look-up may take two seconds). Off the main thread. */
    fun detectNetwork(pc: PcChoice): Int = NetworkProfileDetector.detect(context, pc.address)

    /**
     * The PC at the address that answers now. A saved PC does not say which one that is, and away
     * from home its LAN address would pass for a local connection. Unchanged when none answers.
     * Off the main thread, about a second at most for plain addresses.
     */
    fun locate(pc: PcChoice): PcChoice {
        if (pc.addresses.size < 2) return pc
        val pool = Executors.newFixedThreadPool(pc.addresses.size)
        try {
            val answers = pc.addresses.map { a -> a to pool.submit(Callable { reachable(a) }) }
            val found = answers.firstOrNull { (_, answer) ->
                try { answer.get(2, TimeUnit.SECONDS) } catch (e: TimeoutException) { false }
            }
            return if (found != null) pc.at(found.first) else pc
        } finally {
            pool.shutdownNow()
        }
    }

    private fun reachable(a: ComputerDetails.AddressTuple): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(a.address.removeSurrounding("[", "]"), a.port), 1000) }
        true
    } catch (e: Exception) {
        false
    }

    fun showPcs(list: List<PcChoice>) {
        if (pcs.size == list.size && pcs.indices.all { i ->
                val a = pcs[i]; val b = list[i]
                a.uuid == b.uuid && a.name == b.name && a.address == b.address && a.port == b.port && a.addresses == b.addresses
            }
        ) return
        pcs = list
    }

    /** Ignored when the screen has moved to another PC since the look-up began; so is [showNetwork]. */
    fun showLocated(found: PcChoice) {
        if (pc?.uuid == found.uuid) pc = found
    }

    fun showNetwork(of: PcChoice, value: Int) {
        if (pc?.uuid != of.uuid || network == value) return
        network = value
        refresh()
    }

    fun openGlobal() {
        scope = Scope.GLOBAL
        refresh()
    }

    fun openPc(choice: PcChoice) {
        if (choice.uuid != pc?.uuid) {
            pc = choice
            app = null
            network = null
        }
        scope = Scope.PC
        refresh()
    }

    /** An app of [pc]. */
    fun openApp(choice: AppChoice) {
        checkNotNull(pc)
        app = choice
        scope = Scope.APP
        refresh()
    }

    /** Returns the new bitrate when it changed along (see [ScopedSettings.set]). */
    fun set(spec: SettingSpec, value: Any): Int? {
        // The network can change under an open dialog and put the setting in a preset's hands
        val bitrate = if (!settings.locked(spec)) settings.set(spec, value) else null
        refresh()
        return bitrate
    }

    fun reset(spec: SettingSpec) {
        settings.reset(spec)
        refresh()
    }

    fun resetAll() {
        settings.resetAll()
        refresh()
    }

    /**
     * The apps with settings the shown app can take over, those of its PC first. Without the hidden
     * ones, as in the app list. Off the main thread.
     */
    fun readImportSources(): List<ImportSource> {
        val here = target()
        val settings = settings
        val directory = LayerMigration.CachedAppDirectory(context)
        val hidden = context.getSharedPreferences(AppView.HIDDEN_APPS_PREF_FILENAME, Context.MODE_PRIVATE)
        return (listOfNotNull(pc) + readPcs()).distinctBy { it.uuid }.flatMap { pc ->
            val hiddenIds = hidden.getStringSet(pc.uuid, null).orEmpty()
            directory.apps(pc.uuid).filter { it.id.toString() !in hiddenIds }.mapNotNull { app ->
                StreamTarget.app(pc.uuid, app.uuid, app.id)?.let { ImportSource(it, app.name, pc.name) }
            }
        }.distinctBy { it.target }.filter { it.target != here && settings.importable(it.target).isNotEmpty() }
    }

    fun importFrom(source: StreamTarget) {
        settings.importFrom(source)
        refresh()
    }

    /** Reads again, e.g. when the old settings or the presets may have changed something. */
    fun refresh() {
        settings = ScopedSettings(context, target(), network)
    }

    private fun target(): StreamTarget? = when (scope) {
        Scope.GLOBAL -> null
        Scope.PC -> pc?.let { StreamTarget.pc(it.uuid) }
        Scope.APP -> pc?.let { StreamTarget(it.uuid, app?.key) }
    }
}
