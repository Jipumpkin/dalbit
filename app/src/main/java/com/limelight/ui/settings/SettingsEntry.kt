// 참고: liquid-glass-plan.md 4단계 (PC 카드의 슬라이더 버튼, 앱 메뉴의 "이 앱의 스트리밍 설정").
package com.limelight.ui.settings

import android.content.Context
import android.content.Intent
import com.limelight.nvstream.http.ComputerDetails

/**
 * Opens the new settings at a PC or an app of it. The screen is in debug builds only until it
 * replaces StreamSettings (step 4-7), so callers ask [available] first.
 */
object SettingsEntry {
    private const val ACTIVITY = "com.limelight.ui.settings.NewSettingsActivity"
    private const val PC_UUID = "pcUuid"
    private const val PC_NAME = "pcName"
    private const val PC_ADDRESS = "pcAddress"
    private const val PC_PORT = "pcPort"
    private const val PC_ADDRESSES = "pcAddresses"
    private const val PC_PORTS = "pcPorts"
    private const val APP_KEY = "appKey"
    private const val APP_NAME = "appName"
    private const val PRESETS = "presets"

    private fun intent(context: Context) = Intent().setClassName(context, ACTIVITY)

    @JvmStatic
    fun available(context: Context): Boolean =
        intent(context).resolveActivity(context.packageManager) != null

    @JvmStatic
    fun open(context: Context, pc: PcChoice, app: AppChoice?) = start(context, pc, app, presets = false)

    /** With the display presets of the PC open. */
    @JvmStatic
    fun openPresets(context: Context, pc: PcChoice) = start(context, pc, null, presets = true)

    private fun start(context: Context, pc: PcChoice, app: AppChoice?, presets: Boolean) {
        context.startActivity(
            intent(context)
                .putExtra(PC_UUID, pc.uuid).putExtra(PC_NAME, pc.name)
                .putExtra(PC_ADDRESS, pc.address).putExtra(PC_PORT, pc.port)
                .putExtra(PC_ADDRESSES, pc.addresses.map { it.address }.toTypedArray())
                .putExtra(PC_PORTS, pc.addresses.map { it.port }.toIntArray())
                .putExtra(APP_KEY, app?.key).putExtra(APP_NAME, app?.name)
                .putExtra(PRESETS, presets)
        )
    }

    /** Moves the model to the scope the intent names; stays global when it names none. */
    fun apply(intent: Intent, model: SettingsModel) {
        val uuid = intent.getStringExtra(PC_UUID) ?: return
        val addresses = intent.getStringArrayExtra(PC_ADDRESSES).orEmpty()
            .zip((intent.getIntArrayExtra(PC_PORTS) ?: IntArray(0)).toList())
            .map { (address, port) -> ComputerDetails.AddressTuple(address, port) }
        model.openPc(
            PcChoice(
                uuid, intent.getStringExtra(PC_NAME) ?: uuid,
                intent.getStringExtra(PC_ADDRESS), intent.getIntExtra(PC_PORT, 0), addresses,
            )
        )
        if (intent.getBooleanExtra(PRESETS, false)) model.dialog = SettingsDialog.Presets(model.presetBook())
        val key = intent.getStringExtra(APP_KEY) ?: return
        model.openApp(AppChoice(key, intent.getStringExtra(APP_NAME) ?: key))
    }
}
