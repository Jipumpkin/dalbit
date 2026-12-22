package com.limelight.ui.pcs

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.GlassScrim
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.SectionHeader
import com.limelight.ui.glass.StatusDot
import com.limelight.utils.PcDetailsDialog
import com.limelight.utils.ServerHelper
import com.limelight.utils.VpnAddress

/*
 * PC details (prototype "PC 세부정보"): the PC's name and state, the five address slots in the
 * order they are tried (the typed and VPN ones editable), the host's facts, and copy / test.
 * Added over the running activity as its own Compose root, so PcView and AppView share it.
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
    if ((binder?.getComputer(uuid) ?: fallback) == null) return
    val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    val view = ComposeView(activity)
    view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    view.setContent { PcDetailsScreen(activity, binder, uuid, fallback) { root.removeView(view) } }
    root.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}

private class Edit(val slot: Int, val label: String, val editable: Boolean, val hasValue: Boolean)

@Composable
private fun PcDetailsScreen(
    activity: Activity,
    binder: ComputerManagerService.ComputerManagerBinder?,
    uuid: String,
    fallback: ComputerDetails?,
    close: () -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val polled = remember(version) { binder?.getComputer(uuid) }
    val computer = polled ?: fallback ?: return
    val canEdit = polled != null && binder != null
    var edit by remember { mutableStateOf<Edit?>(null) }
    BackHandler { if (edit != null) edit = null else close() }
    // The network test covers this window; the keyboard comes back to the button that started it
    val test = remember { FocusRequester() }
    var testing by remember { mutableStateOf(false) }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        GlassScrim(onDismiss = { if (edit != null) edit = null else close() }) {
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(16.dp)
                    .focusProperties {
                        onEnter = {
                            if (testing) test.requestFocus()
                            testing = false
                        }
                    }
                    .focusGroup(),
                contentAlignment = Alignment.Center,
            ) {
                val e = edit
                if (e != null && binder != null) {
                    EditCard(activity, binder, computer, uuid, e, onDone = { edit = null; version++ }, onCancel = { edit = null })
                } else {
                    DetailsCard(activity, computer, canEdit, close, { testing = true; ServerHelper.doNetworkTest(activity) }, test) { edit = it }
                }
            }
        }
    }
}

@Composable
private fun DetailsCard(
    activity: Activity,
    computer: ComputerDetails,
    canEdit: Boolean,
    close: () -> Unit,
    onTest: () -> Unit,
    test: FocusRequester,
    onEdit: (Edit) -> Unit,
) {
    val none = stringResource(R.string.pc_details_none)
    val stateText = computer.state.toString()
    val pairText = computer.pairState.toString()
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
        Modifier.widthIn(max = 660.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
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
        Column(
            Modifier.weight(1f, fill = false).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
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
                Toast.makeText(activity, copiedText, Toast.LENGTH_SHORT).show()
            }, icon = R.drawable.gl_ic_copy)
            GlassPill(stringResource(R.string.pcview_menu_test_network), onTest, Modifier.focusRequester(test), icon = R.drawable.gl_ic_wifi)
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
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.pointerInput(onClick) { detectTapGestures { onClick() } } else Modifier),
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
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val current = computer.getAddress(e.slot)
    var text by remember {
        mutableStateOf(
            if (current == null) "" else if (current.port == NvHTTP.DEFAULT_HTTP_PORT) current.address else current.toString()
        )
    }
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
            Toast.makeText(activity, savedText, Toast.LENGTH_SHORT).show()
            onDone()
        }
        if (raw == unanswered) { save(); return }
        checking = true
        message = R.string.pc_details_checking to false
        Thread {
            val answer = binder.probeAddress(computer, tuple)
            activity.runOnUiThread {
                checking = false
                if (answer != null) save() else {
                    unanswered = raw
                    message = R.string.pc_details_no_answer to true
                }
            }
        }.start()
    }

    GlassDialogCard(Modifier.widthIn(max = 520.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }) {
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
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
                    )
                }
            }
        } else {
            GlassText(current?.toString() ?: "", GlassType.Row)
        }
        message?.let { (res, error) ->
            GlassText(stringResource(res), GlassType.Small, color = if (error) GlassColors.Danger else GlassColors.T2)
        }
        DialogActions {
            if (e.hasValue) {
                GlassPill(stringResource(R.string.pc_details_remove), {
                    binder.setAddress(uuid, e.slot, null)
                    Toast.makeText(activity, removedText, Toast.LENGTH_SHORT).show()
                    onDone()
                }, icon = R.drawable.gl_ic_trash, tone = ButtonTone.Danger)
            }
            GlassPill(stringResource(R.string.cancel), onCancel, tone = ButtonTone.Ghost)
            if (e.editable) GlassPill(stringResource(R.string.save), { apply() }, tone = ButtonTone.Accent, enabled = !checking)
        }
    }
}
