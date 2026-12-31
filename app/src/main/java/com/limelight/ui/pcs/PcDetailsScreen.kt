package com.limelight.ui.pcs

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.limelight.ui.status.Notice
import com.limelight.R
import com.limelight.computers.ComputerManagerService
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvHTTP
import com.limelight.ui.glass.BadgeTone
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.DialogActions
import com.limelight.ui.glass.DotTone
import com.limelight.ui.glass.GlassBadge
import com.limelight.ui.glass.GlassCard
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassFieldBox
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.comesLater
import com.limelight.ui.glass.pressable
import com.limelight.ui.glass.scrollEdgeFade
import com.limelight.ui.glass.GlassWindow
import com.limelight.ui.glass.SectionHeader
import com.limelight.ui.glass.StatusDot
import com.limelight.utils.PcDetailsDialog
import com.limelight.utils.ServerHelper
import com.limelight.utils.VpnAddress

/*
 * PC details (prototype "PC 세부정보"): the PC's name and state, the five address slots in the
 * order they are tried (the typed and VPN ones editable), the host's facts, and copy / test.
 * It stands over the running activity, so PcView and AppView share it.
 */

private val Slots = intArrayOf(
    ComputerDetails.SLOT_LOCAL, ComputerDetails.SLOT_MANUAL, ComputerDetails.SLOT_REMOTE,
    ComputerDetails.SLOT_IPV6, ComputerDetails.SLOT_VPN,
)
private val SlotLabels = intArrayOf(
    R.string.pc_details_slot_local, R.string.pc_details_slot_manual, R.string.pc_details_slot_remote,
    R.string.pc_details_slot_ipv6, R.string.pc_details_slot_vpn,
)

/** [fallback] is shown read only when the PC isn't polled (the debug PC). */
fun showPcDetails(
    activity: Activity,
    binder: ComputerManagerService.ComputerManagerBinder?,
    uuid: String,
    fallback: ComputerDetails?,
) {
    val computer = binder?.getComputer(uuid) ?: fallback ?: return
    val ready = waiting?.takeIf { it.shows(activity, binder, uuid, computer) }
    if (ready == null) waiting?.forget()
    waiting = null
    (ready ?: PcDetailsWindow(activity, binder, uuid, fallback)).open()
}

/** They may be asked for next: the menu that leads to them is open. Null when it has gone. */
internal fun expectPcDetails(activity: Activity, binder: ComputerManagerService.ComputerManagerBinder?, uuid: String?, fallback: ComputerDetails?) {
    val computer = if (uuid != null) binder?.getComputer(uuid) ?: fallback else null
    if (uuid != null && computer != null && waiting?.shows(activity, binder, uuid, computer) == true) return
    waiting?.forget()
    waiting = null
    if (uuid != null && computer != null) waiting = PcDetailsWindow(activity, binder, uuid, fallback).also { it.ahead() }
}

private var waiting by mutableStateOf<PcDetailsWindow?>(null)

internal fun hasExpectedPcDetails(): Boolean = waiting != null

private class Edit(val slot: Int, val label: String, val editable: Boolean, val hasValue: Boolean)

private class PcDetailsWindow(
    activity: Activity,
    val binder: ComputerManagerService.ComputerManagerBinder?,
    val uuid: String,
    val fallback: ComputerDetails?,
) : GlassWindow(activity) {
    /** The address that is being changed: its card takes the place of the details. */
    private var edit by mutableStateOf<Edit?>(null)
    private var version by mutableIntStateOf(0)

    /** What it was made of: the PC is asked all the time, and answers may have changed it since. */
    private val made = (binder?.getComputer(uuid) ?: fallback).toString()

    fun open() { show() }

    fun ahead() { expect() }

    fun forget() { if (!open) drop() }

    fun shows(activity: Activity, binder: ComputerManagerService.ComputerManagerBinder?, uuid: String, computer: ComputerDetails) =
        expected && activity === this.activity && binder === this.binder && uuid == this.uuid && computer.toString() == made

    override val step: Any? get() = edit

    override fun dismiss() = if (edit != null) edit = null else close()

    @Composable
    override fun Content(step: Any?) {
        val polled = remember(version) { binder?.getComputer(uuid) }
        val computer = polled ?: fallback ?: return
        val edit = step as Edit?
        if (edit != null && binder != null) EditCard(activity, binder, computer, uuid, edit, open = { this.edit === edit }, onDone = { this.edit = null; version++ }, onCancel = ::dismiss)
        else DetailsCard(activity, computer, polled != null && binder != null, ::close) { this.edit = it }
    }
}

internal fun pcDetailStatusTexts(computer: ComputerDetails, none: String): Pair<String, String> =
    (computer.state?.toString() ?: none) to (computer.pairState?.toString() ?: none)

internal fun pcDetailEditText(current: ComputerDetails.AddressTuple?): String = when {
    current == null || current.address == null -> ""
    current.port == NvHTTP.DEFAULT_HTTP_PORT -> current.address
    else -> current.toString()
}

@Composable
private fun DetailsCard(
    activity: Activity,
    computer: ComputerDetails,
    canEdit: Boolean,
    close: () -> Unit,
    onEdit: (Edit) -> Unit,
) {
    val none = stringResource(R.string.pc_details_none)
    val (stateText, pairText) = pcDetailStatusTexts(computer, none)
    val facts = listOf(
        stringResource(R.string.pc_details_name) to computer.name,
        stringResource(R.string.pc_details_state) to stateText,
        stringResource(R.string.pc_details_pair) to pairText,
        stringResource(R.string.pc_details_mac) to computer.macAddress,
        stringResource(R.string.pc_details_https_port) to (if (computer.httpsPort != 0) computer.httpsPort.toString() else null),
        "UUID" to computer.uuid,
    )
    val copiedText = stringResource(R.string.pcs_details_copied)
    GlassDialogCard(
        Modifier.padding(16.dp).widthIn(max = 660.dp).fillMaxWidth(),
        padding = androidx.compose.foundation.layout.PaddingValues(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(GlassShapes.Row).background(GlassColors.Fill2), contentAlignment = Alignment.Center) {
                GlassIcon(R.drawable.gl_ic_monitor, 28.dp)
            }
            Column(Modifier.weight(1f)) {
                GlassText(computer.name ?: "", GlassType.H2, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDot(if (computer.state == ComputerDetails.State.ONLINE) DotTone.Online else DotTone.Offline)
                    GlassText("$stateText · $pairText", GlassType.Small, maxLines = 1)
                }
            }
            GlassIconButton(R.drawable.gl_ic_x, stringResource(R.string.game_menu_close), close, size = 44.dp, iconSize = 18.dp)
        }
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).heightIn(max = 520.dp).scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader(stringResource(R.string.pc_details_addresses))
            GlassText(stringResource(R.string.pc_details_addresses_note), GlassType.Small, Modifier.padding(horizontal = 6.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Slots.forEachIndexed { i, slot ->
                    val label = stringResource(SlotLabels[i])
                    val value = computer.getAddress(slot)
                    val active = value != null && value == computer.activeAddress
                    val editable = slot == ComputerDetails.SLOT_MANUAL || slot == ComputerDetails.SLOT_VPN
                    val tappable = canEdit && (editable || value != null)
                    DetailRow(
                        "${i + 1}. $label", value?.toString() ?: none,
                        badge = if (active) stringResource(R.string.pc_details_in_use) else null,
                        onClick = if (tappable) ({ onEdit(Edit(slot, label, editable, value != null)) }) else null,
                        last = i == Slots.lastIndex,
                    )
                }
            }
            SectionHeader(stringResource(R.string.pc_details_info))
            GlassCard(Modifier.fillMaxWidth()) {
                facts.forEachIndexed { i, (k, v) ->
                    DetailRow(k, v ?: none, last = i == facts.lastIndex)
                }
            }
        }
        DialogActions {
            GlassPill(stringResource(R.string.pcs_details_copy), {
                val text = buildString {
                    facts.forEach { (k, v) -> append(k).append(": ").append(v ?: none).append('\n') }
                    Slots.forEachIndexed { i, s ->
                        append(activity.getString(SlotLabels[i])).append(": ").append(computer.getAddress(s)?.toString() ?: none).append('\n')
                    }
                }
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("PC", text.trim()))
                Notice.done(activity, copiedText)
            }, icon = R.drawable.gl_ic_copy)
            GlassPill(stringResource(R.string.pcview_menu_test_network), { ServerHelper.doNetworkTest(activity) }, icon = R.drawable.gl_ic_wifi)
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    badge: String? = null,
    onClick: (() -> Unit)? = null,
    last: Boolean = false,
) {
    Column(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(onClick, shape = GlassShapes.Row, answers = false) else Modifier),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassText(label, GlassType.Small, Modifier.weight(0.45f), maxLines = 2)
            Row(Modifier.weight(0.55f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (badge != null) GlassBadge(badge, BadgeTone.Accent)
                GlassText(value, GlassType.Row, maxLines = 2)
            }
            if (onClick != null) GlassIcon(R.drawable.gl_ic_edit, 16.dp, GlassColors.T3)
        }
        if (!last) Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).size(1.dp).let { it }.background(Color_Line))
    }
}

private val Color_Line = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f)

/** Edit / remove one address; the PC must answer there before it is saved (a second Save keeps it anyway). */
@Composable
private fun EditCard(
    activity: Activity,
    binder: ComputerManagerService.ComputerManagerBinder,
    computer: ComputerDetails,
    uuid: String,
    e: Edit,
    open: () -> Boolean,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val current = computer.getAddress(e.slot)
    var text by remember { mutableStateOf(pcDetailEditText(current)) }
    var message by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var checking by remember { mutableStateOf(false) }
    var unanswered by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val savedText = stringResource(R.string.pc_details_saved, e.label)
    val removedText = stringResource(R.string.pc_details_removed, e.label)

    fun apply() {
        if (checking) return
        val raw = text.trim()
        val tuple = PcDetailsDialog.parse(raw)
        if (tuple == null) { message = R.string.pc_details_invalid to true; return }
        val tailscale = VpnAddress.isTailscale(tuple.address)
        if (e.slot == ComputerDetails.SLOT_MANUAL && tailscale) { message = R.string.pc_details_tailscale_in_manual to true; return }
        if (e.slot == ComputerDetails.SLOT_VPN && !tailscale) { message = R.string.pc_details_not_tailscale to true; return }
        val save = {
            binder.setAddress(uuid, e.slot, tuple)
            Notice.done(activity, savedText)
            onDone()
        }
        if (raw == unanswered) { save(); return }
        checking = true
        message = R.string.pc_details_checking to false
        Thread {
            val answer = binder.probeAddress(computer, tuple)
            activity.runOnUiThread {
                // Cancelled or removed while the PC was asked
                if (!open()) return@runOnUiThread
                checking = false
                if (answer != null) save() else {
                    unanswered = raw
                    message = R.string.pc_details_no_answer to true
                }
            }
        }.start()
    }

    GlassDialogCard(Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth()) {
        GlassText(e.label, GlassType.H2)
        if (e.editable) {
            GlassFieldBox(Modifier.fillMaxWidth(), focused = focused) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        GlassText(
                            stringResource(if (e.slot == ComputerDetails.SLOT_VPN) R.string.pc_details_hint_vpn else R.string.pc_details_hint_manual),
                            GlassType.Row, color = GlassColors.T3, maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = text, onValueChange = { text = it; message = null },
                        singleLine = true, textStyle = GlassType.Row, cursorBrush = SolidColor(GlassColors.Accent),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { apply() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }
                            .semantics { contentDescription = e.label },
                    )
                }
            }
        } else {
            GlassText(if (current?.address == null) "" else current.toString(), GlassType.Row)
        }
        message?.let { (res, error) ->
            GlassText(stringResource(res), GlassType.Small, Modifier.comesLater(), color = if (error) GlassColors.Danger else GlassColors.T2)
        }
        DialogActions {
            if (e.hasValue) {
                GlassPill(stringResource(R.string.pc_details_remove), {
                    binder.setAddress(uuid, e.slot, null)
                    Notice.done(activity, removedText)
                    onDone()
                }, icon = R.drawable.gl_ic_trash, tone = ButtonTone.Danger)
            }
            GlassPill(stringResource(R.string.cancel), onCancel, tone = ButtonTone.Ghost)
            if (e.editable) GlassPill(stringResource(R.string.save), { apply() }, tone = ButtonTone.Accent, enabled = !checking)
        }
    }
}
