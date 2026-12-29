// 참고: docs/ui/디자인-결정.md 4절 (PC 카드의 슬라이더 버튼, 앱 메뉴의 "이 앱의 스트리밍 설정").
package com.limelight.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.limelight.nvstream.http.ComputerDetails

/** Opens the settings: the ones for everything, those of a PC, or those of an app of it. */
object SettingsEntry {
    private const val PC_UUID = "pcUuid"
    private const val PC_NAME = "pcName"
    private const val PC_ADDRESS = "pcAddress"
    private const val PC_PORT = "pcPort"
    private const val PC_ADDRESSES = "pcAddresses"
    private const val PC_PORTS = "pcPorts"
    private const val APP_KEY = "appKey"
    private const val APP_NAME = "appName"
    private const val PRESETS = "presets"

    /** The settings for everything. */
    @JvmStatic
    fun open(context: Context) = start(context, null, null, presets = false)

    @JvmStatic
    fun open(context: Context, pc: PcChoice, app: AppChoice?) = start(context, pc, app, presets = false)

    /** With the display presets open: those of the PC, or the shared ones without a PC. */
    @JvmStatic
    fun openPresets(context: Context, pc: PcChoice?) = start(context, pc, null, presets = true)

    private fun start(context: Context, pc: PcChoice?, app: AppChoice?, presets: Boolean) {
        val intent = Intent(context, SettingsActivity::class.java).putExtra(PRESETS, presets)
        if (pc != null) {
            intent.putExtra(PC_UUID, pc.uuid).putExtra(PC_NAME, pc.name)
                .putExtra(PC_ADDRESS, pc.address).putExtra(PC_PORT, pc.port)
                .putExtra(PC_ADDRESSES, pc.addresses.map { it.address }.toTypedArray())
                .putExtra(PC_PORTS, pc.addresses.map { it.port }.toIntArray())
                .putExtra(APP_KEY, app?.key).putExtra(APP_NAME, app?.name)
        }
        // In the window of the activity where that has room for them, which is all that open them now
        val over = (context as? Activity)?.let(SettingsOver::of)
        if (over != null) over.open(pc, app, presets, intent) else context.startActivity(intent)
    }

    /** Moves the model to the scope the intent names; stays global when it names none. */
    fun apply(intent: Intent, model: SettingsModel) {
        pcOf(intent)?.let(model::openPc)
        // After the PC: the book is that of the scope
        if (intent.getBooleanExtra(PRESETS, false)) model.dialog = SettingsDialog.Presets(model.presetBook())
        if (model.pc == null) return
        val key = intent.getStringExtra(APP_KEY) ?: return
        model.openApp(AppChoice(key, intent.getStringExtra(APP_NAME) ?: key))
    }

    private fun pcOf(intent: Intent): PcChoice? {
        val uuid = intent.getStringExtra(PC_UUID) ?: return null
        val addresses = intent.getStringArrayExtra(PC_ADDRESSES).orEmpty()
            .zip((intent.getIntArrayExtra(PC_PORTS) ?: IntArray(0)).toList())
            .map { (address, port) -> ComputerDetails.AddressTuple(address, port) }
        return PcChoice(
            uuid, intent.getStringExtra(PC_NAME) ?: uuid,
            intent.getStringExtra(PC_ADDRESS), intent.getIntExtra(PC_PORT, 0), addresses,
        )
    }
}
