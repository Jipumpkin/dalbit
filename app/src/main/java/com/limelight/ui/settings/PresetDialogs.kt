// 참고: ui-prototype/glass/project/{NetQuality,NetPreset}.dc.html (배치), 옛 EditProfileActivity.java (규칙).
package com.limelight.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.ProfilesManager
import com.limelight.profiles.SettingsProfile
import com.limelight.ui.glass.*
import com.limelight.utils.NetworkPresetPicker
import com.limelight.utils.NetworkProfileDetector

private val TileShape = GlassShapes.Field
internal val DefaultStar = Color(0xFFFFD60A)

/** What a preset mostly decides, then the rest of ProfileKeys.NETWORK. */
private val MainKeys = listOf(
    "list_resolution", "list_fps", "seekbar_bitrate_kbps", "video_format", "frame_pacing",
    "checkbox_ultra_low_latency", "checkbox_prevent_packet_loss",
)
private val MoreKeys = listOf(
    "edit_diy_w_h", "custom_refresh_rate", "checkbox_auto_bitrate", "pref_low_latency_frame_balance",
)

/** Marks what opened a dialog on top of this one; the focus comes back to it. */
private fun Modifier.returnsTo(dialog: SettingsDialog.Base, item: Any): Modifier =
    if (dialog.opened == item) focusRequester(dialog.focus) else this

// ---- the presets of a PC ---------------------------------------------------------------------

@Composable
internal fun PresetsDialog(
    model: SettingsModel, dialog: SettingsDialog.Presets, compact: Boolean, show: (SettingsDialog?) -> Unit,
) {
    val book = dialog.book
    // The book reads from the manager, which Compose doesn't watch
    var changes by remember { mutableIntStateOf(0) }
    val shown = remember(changes) { Triple(book.onEverywhere, book.on, book.asks) }
    val (onEverywhere, on, asks) = shown
    val presets = remember(changes) { Networks.associateWith { book.of(it) } }
    val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun change(what: () -> Unit) {
        what()
        changes++
        model.refresh()
    }
    val open = { item: Any, next: SettingsDialog ->
        dialog.opened = item
        show(next)
    }
    val touch = rememberTouchBack()
    val title = stringResource(R.string.settings_presets)
    DialogFrame(
        title, width = 1060.dp, margin = if (compact) 12.dp else 24.dp,
        badge = {
            if (!compact) PresetOwner(model, book)
        },
        actions = { if (onEverywhere || book.pc == null) GlassToggle(on, { change { book.on = it } }, label = title) },
    ) {
        Column(
            Modifier.weight(1f, fill = false).onPlaced { viewport[0] = it }
                .scrollEdgeFade(dialog.scroll, 36.dp).verticalScroll(dialog.scroll),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (compact) PresetOwner(model, book)
            GlassText(stringResource(R.string.presets_about), GlassType.Body)
            if (!onEverywhere && book.pc != null) GlassCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(start = 18.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassText(stringResource(R.string.presets_off_everywhere), GlassType.Small, Modifier.weight(1f), color = GlassColors.T2)
                    GlassPill(stringResource(R.string.presets_turn_on), { change { book.onEverywhere = true } }, tone = ButtonTone.Accent)
                }
            }
            if (book.shared) GlassText(stringResource(R.string.presets_uses_shared), GlassType.Small, color = GlassColors.T2)
            val column: @Composable (Int, Modifier) -> Unit = { network, modifier ->
                val list = presets.getValue(network)
                val reorder = rememberReorder(list.size, dialog.scroll, { viewport[0] }) { from, to ->
                    change { book.move(list[from], network, to) }
                }
                NetworkPresets(
                    dialog, network, list, reorder, now = book.pc != null && model.settings.network == network, modifier, open,
                )
            }
            if (compact) Networks.forEach { column(it, Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Networks.forEach { column(it, Modifier.weight(1f)) } }
            GlassCard {
                val ask = stringResource(R.string.presets_ask)
                SettingRow(
                    ask, if (onEverywhere) Modifier else Modifier.alpha(0.45f), sub = stringResource(R.string.presets_ask_sub),
                    onClick = if (onEverywhere) ({ touch.switched(!asks); change { book.asks = !asks } }) else null,
                    shape = GlassShapes.Card, joined = true,
                ) { GlassToggle(asks, { if (onEverywhere) change { book.asks = it } }, label = ask) }
            }
        }
        DialogActions { GlassPill(stringResource(R.string.custom_resolution_done), { show(dialog.back()) }, tone = ButtonTone.Accent) }
    }
}

@Composable
private fun PresetOwner(model: SettingsModel, book: PresetBook) {
    if (book.pc == null) GlassBadge(stringResource(R.string.presets_shared))
    else GlassBadge(
        stringResource(R.string.settings_scope_named, stringResource(R.string.settings_scope_pc), model.pc?.name.orEmpty()),
        BadgeTone.Teal,
    )
}

@Composable
private fun NetworkPresets(
    dialog: SettingsDialog.Presets, network: Int, presets: List<SettingsProfile>, reorder: Reorder, now: Boolean, modifier: Modifier,
    open: (Any, SettingsDialog) -> Unit,
) {
    val context = LocalContext.current
    val book = dialog.book
    val name = NetworkPresetPicker.getNetworkName(context, network)
    val look = NetworkLooks.getValue(network)
    val fill = if (now) GlassColors.Ok.copy(alpha = 0.16f) else GlassColors.Fill
    Column(
        modifier.clip(GlassShapes.Card)
            .background(fill)
            .then(if (now) Modifier.border(1.5.dp, GlassColors.Ok.copy(alpha = 0.6f), GlassShapes.Card) else Modifier)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassIcon(look.icon, 20.dp, tint = look.color)
            GlassText(name, GlassType.H3, Modifier.weight(1f))
            if (now) GlassBadge(stringResource(R.string.presets_now), BadgeTone.Ok)
        }
        GlassText(stringResource(look.about), GlassType.Small, Modifier.padding(horizontal = 6.dp), color = GlassColors.T2)
        val default = book.default(network)
        presets.forEachIndexed { i, preset ->
            // By place: the first change to a shared list gives the presets new ids
            PresetTile(
                preset, isDefault = preset.uuid == default?.uuid, reorder, place = i, movable = presets.size > 1, under = fill,
                Modifier.returnsTo(dialog, "$network/$i"), Modifier.returnsTo(dialog, "$network/$i/menu"),
                onOpen = { open("$network/$i", SettingsDialog.PresetEdit(book, book.edit(preset), dialog)) },
                onMenu = { open("$network/$i/menu", SettingsDialog.PresetMenu(preset, network, dialog)) },
            )
        }
        val base = stringResource(R.string.presets_new_name, name)
        GlassPill(
            stringResource(R.string.presets_add),
            { open("$network/add", SettingsDialog.PresetEdit(book, book.create(network, base), dialog)) },
            Modifier.fillMaxWidth().returnsTo(dialog, "$network/add")
                .semantics { contentDescription = "$name, ${context.getString(R.string.presets_add)}" },
            icon = R.drawable.gl_ic_plus, tone = ButtonTone.Fill2,
        )
    }
}

internal class NetworkLook(val icon: Int, val color: Color, @StringRes val about: Int)

internal val NetworkLooks = mapOf(
    NetworkProfileDetector.PROFILE_LOCAL to NetworkLook(R.drawable.gl_ic_wifi, GlassColors.Ok, R.string.presets_local_about),
    NetworkProfileDetector.PROFILE_REMOTE to NetworkLook(R.drawable.gl_ic_globe, Color(0xFF64B5FF), R.string.presets_remote_about),
    NetworkProfileDetector.PROFILE_METERED to NetworkLook(R.drawable.gl_ic_cellular, Color(0xFFFFC24A), R.string.presets_metered_about),
)

@Composable
private fun PresetTile(
    preset: SettingsProfile, isDefault: Boolean, reorder: Reorder, place: Int, movable: Boolean, under: Color,
    modifier: Modifier, menuModifier: Modifier, onOpen: () -> Unit, onMenu: () -> Unit,
) {
    val defaultLabel = stringResource(R.string.presets_default)
    Row(
        modifier.fillMaxWidth().heightIn(min = 62.dp)
            .then(reorder.item(place))
            .pressable(onOpen, shape = TileShape)
            .clip(TileShape).then(reorder.cover(place, under)).background(GlassColors.Fill2)
            .padding(start = if (movable) 0.dp else 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The ⋮ menu does the same for the keyboard, gamepad and TalkBack
        if (movable) Box(Modifier.size(48.dp).dragsItem(reorder, place), contentAlignment = Alignment.Center) {
            GlassIcon(R.drawable.gl_ic_grip, 18.dp, tint = GlassColors.T3)
        }
        // Not the whole tile: a second drag on the handle or the button would end the first
        Column(
            Modifier.weight(1f).heightIn(min = 62.dp)
                .then(if (movable) Modifier.dragsItem(reorder, place, afterLongPress = true) else Modifier)
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GlassText(preset.name.orEmpty(), GlassType.Label, Modifier.weight(1f, fill = false), maxLines = 2)
                if (isDefault) GlassText("★", GlassType.Label, Modifier.semantics { contentDescription = defaultLabel }, color = DefaultStar)
            }
            GlassText(NetworkPresetPicker.describe(LocalContext.current, preset), GlassType.Small, color = GlassColors.T2)
        }
        GlassIconButton(
            R.drawable.gl_ic_more_v, stringResource(R.string.presets_more, preset.name.orEmpty()), onMenu, menuModifier,
            size = 48.dp, tone = ButtonTone.Ghost, iconSize = 18.dp,
        )
    }
}

/** What the ⋮ of a preset offers. */
@Composable
internal fun PresetMenuDialog(model: SettingsModel, dialog: SettingsDialog.PresetMenu, show: (SettingsDialog?) -> Unit) {
    val book = dialog.parent.book
    val preset = dialog.preset
    fun change(what: () -> Unit) {
        what()
        model.refresh()
        show(dialog.parent)
    }
    GlassMenu(Modifier.padding(24.dp).widthIn(max = 360.dp)) {
        GlassMenuTitle(preset.name.orEmpty())
        if (book.default(dialog.network)?.uuid != preset.uuid) GlassMenuItem(
            stringResource(R.string.presets_make_default, NetworkPresetPicker.getNetworkName(LocalContext.current, dialog.network)),
            { change { book.makeDefault(preset, dialog.network) } }, R.drawable.gl_ic_check,
        )
        val place = book.of(dialog.network).indexOfFirst { it.uuid == preset.uuid }
        val move = { to: Int ->
            // The focus goes back to the preset at its new place, to move it on
            dialog.parent.opened = "${dialog.network}/$to/menu"
            change { book.move(preset, dialog.network, to) }
        }
        if (place > 0) GlassMenuItem(stringResource(R.string.presets_move_up), { move(place - 1) }, R.drawable.gl_ic_chev_up)
        if (place in 0 until book.of(dialog.network).lastIndex) GlassMenuItem(
            stringResource(R.string.presets_move_down), { move(place + 1) }, R.drawable.gl_ic_chev_down,
        )
        GlassMenuItem(
            stringResource(R.string.presets_edit),
            { show(SettingsDialog.PresetEdit(book, book.edit(preset), dialog.parent)) }, R.drawable.gl_ic_edit,
        )
        GlassMenuItem(stringResource(R.string.presets_copy), { change { book.save(book.duplicate(preset)) } }, R.drawable.gl_ic_copy)
        GlassMenuSeparator()
        GlassMenuItem(
            stringResource(R.string.presets_delete), { show(SettingsDialog.PresetDelete(book, preset, dialog.parent)) },
            R.drawable.gl_ic_trash, danger = true,
        )
    }
}

// ---- one preset ------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PresetEditDialog(
    model: SettingsModel, actions: SettingActions, dialog: SettingsDialog.PresetEdit, compact: Boolean, show: (SettingsDialog?) -> Unit,
) {
    val draft = dialog.draft
    val context = LocalContext.current
    DialogFrame(
        stringResource(if (draft.uuid == null) R.string.presets_new else R.string.presets_one),
        width = 620.dp, margin = if (compact) 12.dp else 24.dp,
        badge = { PresetOwner(model, dialog.book) },
    ) {
        Column(
            Modifier.weight(1f, fill = false).scrollEdgeFade(dialog.scroll, 36.dp).verticalScroll(dialog.scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(stringResource(R.string.presets_name))
            Field(draft.name, { draft.name = it }, Modifier.fillMaxWidth(), KeyboardType.Text, stringResource(R.string.presets_name), onDone = {})
            SectionHeader(stringResource(R.string.presets_networks))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (network in Networks) NetworkChip(
                    NetworkPresetPicker.getNetworkName(context, network), draft.isFor(network),
                    isDefault = draft.uuid != null && dialog.book.default(network)?.uuid == draft.uuid,
                ) { draft.toggle(network) }
            }
            for ((header, keys) in listOf(R.string.presets_picture to MainKeys, R.string.presets_more_values to MoreKeys)) {
                SectionHeader(stringResource(header))
                GlassCard {
                    for (spec in keys.mapNotNull(SettingsRegistry::find).filter(model::available)) PresetValueRow(
                        model, draft, spec, compact, Modifier.returnsTo(dialog, spec.key),
                        onSet = { draft.set(spec, it)?.let(actions::tellBitrate) },
                        onOpen = { dialog.opened = spec.key; show(SettingsDialog.PresetValue(spec, dialog)) },
                        onInfo = { dialog.opened = spec.key; show(SettingsDialog.Info(spec, dialog)) },
                    )
                }
            }
            GlassText(stringResource(R.string.presets_wins), GlassType.Small, color = GlassColors.T2)
        }
        val missing = when {
            draft.name.isBlank() -> R.string.presets_need_name
            draft.networks == 0 -> R.string.presets_need_network
            else -> null
        }
        if (missing != null) GlassText(stringResource(missing), GlassType.Small, color = GlassColors.DangerText)
        val old = dialog.book.presets.find { it.uuid == draft.uuid }
        Actions(compact, if (old == null) null else ({
            GlassPill(
                stringResource(R.string.presets_delete),
                { dialog.opened = "delete"; show(SettingsDialog.PresetDelete(dialog.book, old, dialog)) },
                Modifier.returnsTo(dialog, "delete"), tone = ButtonTone.Danger,
            )
        })) {
            GlassPill(stringResource(R.string.cancel), { show(dialog.back()) })
            GlassPill(stringResource(R.string.save), { savePreset(model, dialog, show) }, tone = ButtonTone.Accent, enabled = draft.valid)
        }
    }
}

private fun savePreset(model: SettingsModel, dialog: SettingsDialog.PresetEdit, show: (SettingsDialog?) -> Unit) {
    dialog.book.save(dialog.draft)
    model.refresh()
    show(dialog.parent)
}

@Composable
private fun NetworkChip(name: String, on: Boolean, isDefault: Boolean, onClick: () -> Unit) {
    val state = stringResource(if (isDefault) R.string.presets_default else R.string.presets_one)
    Row(
        Modifier.heightIn(min = 48.dp)
            .pressable(onClick, role = Role.Checkbox)
            .semantics(mergeDescendants = true) {
                toggleableState = if (on) ToggleableState.On else ToggleableState.Off
                contentDescription = if (isDefault) "$name, $state" else name
            }
            .clip(GlassShapes.Pill)
            .background(if (on) GlassColors.Ok.copy(alpha = 0.22f) else GlassColors.Fill)
            .then(if (on) Modifier.border(1.5.dp, GlassColors.Ok.copy(alpha = 0.6f), GlassShapes.Pill) else Modifier)
            .padding(horizontal = 18.dp)
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (on) GlassIcon(R.drawable.gl_ic_check, 16.dp, tint = GlassColors.OkText)
        GlassText(name, GlassType.Label, color = if (on) GlassColors.OkText else GlassColors.T2)
        if (isDefault && on) GlassText("★", GlassType.Label, color = DefaultStar)
    }
}

@Composable
private fun PresetValueRow(
    model: SettingsModel, draft: PresetDraft, spec: SettingSpec, compact: Boolean, modifier: Modifier,
    onSet: (Any) -> Unit, onOpen: () -> Unit, onInfo: () -> Unit,
) {
    val settings = draft.settings
    val touch = rememberTouchBack()
    val title = stringResource(spec.titleRes)
    val value = settings.value(spec)
    val usable = settings.enabled(spec) && !model.broken(spec)
    val toggle = spec.kind == SettingKind.TOGGLE
    SettingRow(
        title, if (usable) modifier else modifier.alpha(0.45f),
        // Presets always hold the pinned ones, so those never follow anything
        sub = if (settings.source(spec) == ValueSource.PRESET || spec.key in ProfilesManager.PINNED_KEYS) null
        else stringResource(if (settings.target == null) R.string.presets_follows_global else R.string.presets_follows_pc),
        value = if (toggle) null else valueText(settings, spec, value, model.modes),
        onClick = when {
            !usable -> null
            toggle -> ({ touch.switched(value != true); onSet(value != true) })
            else -> onOpen
        },
        shape = GlassShapes.Card, joined = true, valueBelow = compact,
        afterBadge = { if (spec.hasInfo) InfoButton(title, onInfo) },
    ) {
        if (toggle) GlassToggle(value == true, { if (usable) onSet(it) }, label = title)
        Pop(Unit.takeIf { settings.canReset(spec) }) {
            GlassIconButton(
                R.drawable.gl_ic_reset, stringResource(R.string.presets_take_out_one, title), { draft.reset(spec) },
                size = 48.dp, tone = ButtonTone.Fill2, iconSize = 18.dp,
            )
        }
        if (!toggle) GlassIcon(R.drawable.gl_ic_chev, 16.dp, tint = GlassColors.T3) else Spacer(Modifier.width(16.dp))
    }
}

/** The editor of one value in a preset; the preset itself is stored by its own save button. */
internal fun presetEditor(
    model: SettingsModel, actions: SettingActions, dialog: SettingsDialog.PresetValue, compact: Boolean, show: (SettingsDialog?) -> Unit,
): Editor {
    val draft = dialog.parent.draft
    return Editor(
        draft.settings, dialog.spec, model.modes, compact,
        follow = R.string.presets_take_out,
        below = if (dialog.parent.book.pc == null) R.string.settings_value_global else R.string.settings_value_pc,
        badge = { GlassBadge(stringResource(R.string.settings_scope_named, stringResource(R.string.presets_one), draft.name), BadgeTone.Ok) },
        store = { draft.set(dialog.spec, it)?.let(actions::tellBitrate) },
        drop = { draft.reset(dialog.spec) },
        close = { show(dialog.parent) },
    )
}

@Composable
internal fun PresetLeaveDialog(model: SettingsModel, dialog: SettingsDialog.PresetLeave, show: (SettingsDialog?) -> Unit) {
    DialogFrame(stringResource(R.string.presets_leave_title)) {
        GlassText(stringResource(R.string.presets_leave_message), GlassType.Body)
        DialogActions {
            GlassPill(stringResource(R.string.presets_leave_discard), { show(dialog.parent.parent) }, tone = ButtonTone.Danger)
            Box(Modifier.weight(1f))
            GlassPill(stringResource(R.string.presets_leave_stay), { show(dialog.parent) })
            if (dialog.parent.draft.valid) {
                GlassPill(stringResource(R.string.save), { savePreset(model, dialog.parent, show) }, tone = ButtonTone.Accent)
            }
        }
    }
}

@Composable
internal fun PresetDeleteDialog(model: SettingsModel, dialog: SettingsDialog.PresetDelete, show: (SettingsDialog?) -> Unit) {
    DialogFrame(stringResource(R.string.presets_delete_title, dialog.preset.name.orEmpty())) {
        GlassText(
            stringResource(if (dialog.book.lastOwn(dialog.preset)) R.string.presets_delete_last else R.string.presets_delete_message),
            GlassType.Body,
        )
        DialogActions {
            GlassPill(stringResource(R.string.cancel), { show(dialog.parent) })
            GlassPill(stringResource(R.string.presets_delete), {
                dialog.book.delete(dialog.preset)
                model.refresh()
                // From the editor: what it was editing is gone
                val back = (dialog.parent as? SettingsDialog.PresetEdit)?.let { it.parent } ?: dialog.parent as? SettingsDialog.Presets
                back?.opened = null
                show(back)
            }, tone = ButtonTone.Danger)
        }
    }
}
