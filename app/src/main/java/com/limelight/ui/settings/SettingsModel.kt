// 참고: ui/apps의 화면 상태 모델, 시안 Settings.html (전역 › PC › 앱).
package com.limelight.ui.settings

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.limelight.LimeLog
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingRequirements
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.LayerMigration
import com.limelight.profiles.ProfilesManager
import com.limelight.profiles.SettingsLayers
import com.limelight.profiles.StreamTarget
import com.limelight.utils.NetworkProfileDetector

enum class Scope { GLOBAL, PC, APP }

class PcChoice(val uuid: String, val name: String, val address: String?, val port: Int)
class AppChoice(val key: String, val name: String)

/** What the settings screen shows: the scope, the category and the settings as that scope has them. */
@Stable
class SettingsModel(private val context: Context) {
    private val requirements = SettingRequirements(context)

    var pcs by mutableStateOf<List<PcChoice>>(emptyList())
        private set
    var apps by mutableStateOf<List<AppChoice>>(emptyList())
        private set

    var scope by mutableStateOf(Scope.GLOBAL)
        private set
    var pc by mutableStateOf<PcChoice?>(null)
        private set
    var app by mutableStateOf<AppChoice?>(null)
        private set
    var group by mutableStateOf(SettingGroup.VIDEO)

    /** The settings of the scope. A new object after every change, so the rows read again. */
    var settings by mutableStateOf(ScopedSettings(context, null, null))
        private set

    /** The connection to [pc]; null until [detectNetwork] answers. */
    private var network: Int? = null

    /** The categories that have a row in this scope. */
    val groups: List<SettingGroup> get() = SettingGroup.entries.filter { rows(it).isNotEmpty() }

    /** [group], or the first category when this scope has no row of it. */
    val shownGroup: SettingGroup get() = if (rows(group).isNotEmpty()) group else groups.first()

    fun rows(group: SettingGroup): List<SettingSpec> =
        SettingsRegistry.inGroup(group).filter { requirements.met(it.requires) && settings.offers(it) }

    fun changed(group: SettingGroup): Int = settings.changed(rows(group))

    /** The same rows as the categories' badges, so the two always add up. */
    val changedTotal: Int get() = SettingGroup.entries.sumOf { changed(it) }

    /** Presets turned off for this PC, as opposed to everywhere. */
    val presetsOffForPc: Boolean get() = !SettingsLayers.of(context).presetsEnabled(pc?.uuid)

    /** Reads the saved PCs. Off the main thread. */
    fun readPcs(): List<PcChoice> = try {
        val db = ComputerDatabaseManager(context)
        try {
            db.allComputers.filter { it.uuid != null }.map {
                val address = it.activeAddress ?: it.localAddress ?: it.manualAddress ?: it.remoteAddress
                PcChoice(it.uuid, it.name ?: it.uuid, address?.address, address?.port ?: 0)
            }
        } finally {
            db.close()
        }
    } catch (e: Exception) {
        LimeLog.warning("Settings: could not read the PC list: $e")
        emptyList()
    }

    /** Reads the apps last seen on a PC. Off the main thread. */
    fun readApps(pc: PcChoice): List<AppChoice> =
        LayerMigration.CachedAppDirectory(context).apps(pc.uuid)
            .map { AppChoice(ProfilesManager.appKey(pc.uuid, it.uuid, it.id), it.name) }

    /** Works out the connection to a PC (a name look-up may take two seconds). Off the main thread. */
    fun detectNetwork(pc: PcChoice): Int = NetworkProfileDetector.detect(context, pc.address)

    fun showPcs(list: List<PcChoice>) { pcs = list }

    /** Ignored when the screen has moved to another PC since the read began; so is [showNetwork]. */
    fun showApps(of: PcChoice, list: List<AppChoice>) {
        if (pc?.uuid == of.uuid) apps = list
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
            apps = emptyList()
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

    fun set(spec: SettingSpec, value: Any) {
        // The network can change under an open dialog and put the setting in a preset's hands
        if (!settings.locked(spec)) settings.set(spec, value)
        refresh()
    }

    fun reset(spec: SettingSpec) {
        settings.reset(spec)
        refresh()
    }

    fun resetAll() {
        settings.resetAll()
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
