// 참고: 시안 ui-prototype/build/src/Settings.html, 화면 틀은 ui/pcs/PcScreen.kt.
package com.limelight.ui.settings

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.profiles.ProfilesManager
import com.kyant.shapes.RoundedRectangle
import com.limelight.ui.glass.*
import com.limelight.utils.NetworkPresetPicker
import com.limelight.utils.NetworkProfileDetector
import java.text.DecimalFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Streaming settings (prototype "설정 3단계 구조"): the scope (global, PC, app) at the top right,
 * the categories with the number of changed settings on the left, the settings on the right.
 *
 * Step 4-2 is the frame: toggles and lists can be changed; sliders, text and actions show their
 * value and get their editors in 4-3 and 4-4. Presets are edited in 4-5, search and import in 4-6.
 */

fun showSettingsScreen(activity: ComponentActivity, model: SettingsModel) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { SettingsScreen(model, onClose = activity::finish) }
}

private sealed interface SettingsDialog {
    /** [thenApp]: go on to the apps of the PC once it is picked. */
    class PickPc(val thenApp: Boolean) : SettingsDialog
    data object PickApp : SettingsDialog
    class PickValue(val spec: SettingSpec) : SettingsDialog
    data object ResetAll : SettingsDialog
}

@get:DrawableRes
private val SettingGroup.icon: Int
    get() = when (this) {
        SettingGroup.VIDEO -> R.drawable.gl_ic_monitor
        SettingGroup.AUDIO -> R.drawable.gl_ic_volume
        SettingGroup.NETWORK -> R.drawable.gl_ic_wifi
        SettingGroup.INPUT -> R.drawable.gl_ic_mouse
        SettingGroup.CONTROLLER -> R.drawable.gl_ic_gamepad
        SettingGroup.DISPLAY -> R.drawable.gl_ic_display2
        SettingGroup.CONTROL_DECK -> R.drawable.gl_ic_grid
        SettingGroup.PERF -> R.drawable.gl_ic_chart
        SettingGroup.ADVANCED -> R.drawable.gl_ic_layers
    }

@Composable
fun SettingsScreen(model: SettingsModel, onClose: () -> Unit) {
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    // Narrow windows show the categories first, then the settings of the one tapped
    var inGroup by rememberSaveable { mutableStateOf(false) }
    val status = rememberDalbitStatus { model.pc?.let { pc -> pc.address?.let { it to pc.port } } }

    val pc = model.pc
    LaunchedEffect(Unit) { model.showPcs(withContext(Dispatchers.IO) { model.readPcs() }) }
    LaunchedEffect(pc?.uuid) {
        if (pc != null) model.showApps(pc, withContext(Dispatchers.IO) { model.readApps(pc) })
    }
    // Again when the device moves between Wi-Fi and mobile data: another preset applies then
    LaunchedEffect(pc?.uuid, status.transport) {
        if (pc != null) {
            val (found, network) = withContext(Dispatchers.IO) { model.locate(pc).let { it to model.detectNetwork(it) } }
            model.showLocated(found)
            model.showNetwork(found, network)
            // The status line asked with the first guess of the address
            status.refreshNetwork()
        }
    }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            val scopeBar: @Composable () -> Unit = {
                ScopeBar(
                    model,
                    onPickPc = { dialog = SettingsDialog.PickPc(thenApp = it) },
                    onPickApp = { dialog = SettingsDialog.PickApp },
                )
            }
            BackHandler(enabled = compact && inGroup) { inGroup = false }
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (compact) {
                    Column(
                        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 112.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        scopeBar()
                        if (inGroup) SettingList(model, Modifier.fillMaxWidth().weight(1f)) { dialog = it }
                        else Categories(model, Modifier.fillMaxWidth().weight(1f, fill = false), marked = false) { inGroup = true }
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 116.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Categories(model, Modifier.width(236.dp).fillMaxHeight(), marked = true) {}
                        SettingList(model, Modifier.weight(1f).fillMaxHeight()) { dialog = it }
                    }
                }
                DalbitTopBar(
                    status = status,
                    title = stringResource(if (compact && inGroup) model.shownGroup.titleRes else R.string.settings_title),
                    onBack = { if (compact && inGroup) inGroup = false else onClose() },
                    backLabel = stringResource(R.string.applist_back),
                ) { if (!compact) scopeBar() }
            }
            BackHandler(enabled = dialog != null) { dialog = null }
            dialog?.let { SettingsDialogs(model, it) { next -> dialog = next } }
        }
    }
}

// ---- scope -----------------------------------------------------------------------------------

@Composable
private fun ScopeBar(model: SettingsModel, onPickPc: (thenApp: Boolean) -> Unit, onPickApp: () -> Unit) {
    val choose = stringResource(R.string.settings_scope_choose)
    val label = stringResource(R.string.settings_scope)
    CapsuleBar(selected = model.scope.ordinal, modifier = Modifier.semantics { contentDescription = label }) {
        CapsuleItem(
            stringResource(R.string.settings_scope_global_name), 0, model.scope == Scope.GLOBAL,
            onClick = model::openGlobal, caption = stringResource(R.string.settings_scope_global),
        )
        // Tapping the scope one is already in picks another PC or app
        CapsuleItem(
            (model.pc?.name ?: choose).short(), 1, model.scope == Scope.PC,
            onClick = {
                val pc = model.pc ?: model.pcs.singleOrNull()
                if (pc != null && model.scope != Scope.PC) model.openPc(pc) else onPickPc(false)
            },
            caption = stringResource(R.string.settings_scope_pc),
        )
        CapsuleItem(
            (model.app?.name ?: choose).short(), 2, model.scope == Scope.APP,
            onClick = {
                val app = model.app
                when {
                    app != null && model.scope != Scope.APP -> model.openApp(app)
                    model.pc != null -> onPickApp()
                    else -> onPickPc(true)
                }
            },
            caption = stringResource(R.string.settings_scope_app),
        )
    }
}

/** The bar gives its items the width they ask for, so a long name would push the title away. */
private fun String.short(max: Int = 14) = if (length <= max) this else take(max - 1).trimEnd() + "…"

// ---- corners inside the two panels ----

private val CategoryInset = 12.dp
private val CategoryShape = GlassShapes.Panel.inner(CategoryInset)
private val ListInset = 20.dp
/** Cards and rows of the settings panel. */
private val ListItemShape = GlassShapes.Panel.inner(ListInset)
/** Not concentric on purpose: the card's padding is wider than its corner, which would make these square. */
private val PresetTileShape = RoundedRectangle(8.dp)

// ---- categories ------------------------------------------------------------------------------

@Composable
private fun Categories(model: SettingsModel, modifier: Modifier, marked: Boolean, onOpen: () -> Unit) {
    GlassPanel(modifier) {
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxWidth().scrollEdgeFade(scroll).verticalScroll(scroll).padding(CategoryInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val shown = model.shownGroup
            for (group in model.groups) {
                val on = marked && group == shown
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable({ model.group = group; onOpen() }, role = Role.Tab)
                        .clip(CategoryShape)
                        .background(if (on) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                        .height(46.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassIcon(group.icon, 18.dp)
                    GlassText(
                        stringResource(group.titleRes),
                        GlassType.Label.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        Modifier.weight(1f), maxLines = 1,
                    )
                    val changed = model.changed(group)
                    if (changed > 0) CountBadge(changed)
                }
            }
        }
    }
}

@Composable
private fun CountBadge(count: Int) {
    Box(
        Modifier
            .height(22.dp)
            .defaultMinSize(minWidth = 22.dp)
            .clip(GlassShapes.Pill)
            .background(GlassColors.Accent)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { GlassText(count.toString(), GlassType.Cap.copy(fontWeight = FontWeight.Bold), color = Color.White) }
}

// ---- settings --------------------------------------------------------------------------------

@Composable
private fun SettingList(model: SettingsModel, modifier: Modifier, openDialog: (SettingsDialog) -> Unit) {
    val group = model.shownGroup
    val rows = model.rows(group)
    val list = rememberLazyListState()
    LaunchedEffect(group, model.scope) { list.scrollToItem(0) }
    GlassPanel(modifier) {
        LazyColumn(
            Modifier.fillMaxSize().clip(GlassShapes.Panel),
            state = list,
            contentPadding = PaddingValues(ListInset),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("summary") { Summary(model) { openDialog(SettingsDialog.ResetAll) } }
            if (rows.any { it.presetControlled }) item("presets") { Presets(model) }
            settingRows(model, rows, openDialog)
        }
    }
}

private fun LazyListScope.settingRows(
    model: SettingsModel, rows: List<SettingSpec>, openDialog: (SettingsDialog) -> Unit,
) {
    for ((section, specs) in rows.groupBy { it.section }) {
        item("section ${section.name}") { SectionHeader(stringResource(section.titleRes)) }
        items(specs, key = { it.key }) { spec ->
            SettingItem(model, spec) { openDialog(SettingsDialog.PickValue(spec)) }
        }
    }
}

/** The PC or app the scope is about; null for the global scope. */
private fun SettingsModel.scopeName(): String? = when (scope) {
    Scope.GLOBAL -> null
    Scope.PC -> pc?.name
    Scope.APP -> app?.name
}

@Composable
private fun Summary(model: SettingsModel, onResetAll: () -> Unit) {
    val name = model.scopeName()
    val count = model.changedTotal
    val title = when {
        name == null -> stringResource(R.string.settings_sum_global)
        count == 0 -> stringResource(R.string.settings_sum_none, name)
        else -> pluralStringResource(R.plurals.settings_sum_count, count, name, count)
    }
    val follows = when (model.scope) {
        Scope.GLOBAL -> stringResource(R.string.settings_sum_global_sub)
        Scope.PC -> stringResource(R.string.settings_sum_pc_sub)
        Scope.APP -> stringResource(R.string.settings_sum_app_sub, model.pc?.name.orEmpty())
    }
    val sub = if (model.settings.presetsOn) follows + " " + stringResource(R.string.settings_sum_preset_sub) else follows
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.08f), shape = ListItemShape) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassText(title, GlassType.H2)
                GlassText(sub, GlassType.Small.copy(fontSize = 14.sp), color = GlassColors.T2)
            }
            if (model.settings.hasOwnValues) {
                GlassPill(stringResource(R.string.settings_reset_all), onResetAll, tone = ButtonTone.Danger)
            }
        }
    }
}

// ---- display presets -------------------------------------------------------------------------

@Composable
private fun Presets(model: SettingsModel) {
    val settings = model.settings
    val pc = model.pc
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.06f), shape = ListItemShape) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (model.scope == Scope.GLOBAL || pc == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassIcon(R.drawable.gl_ic_wifi, 18.dp, tint = GlassColors.T3)
                    GlassText(stringResource(R.string.settings_presets_global), GlassType.Small, color = GlassColors.T2)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIcon(R.drawable.gl_ic_wifi, 20.dp)
                    GlassText(stringResource(R.string.settings_presets), GlassType.H3, maxLines = 1)
                    GlassBadge(
                        stringResource(if (settings.presetsOn) R.string.settings_on else R.string.settings_off),
                        if (settings.presetsOn) BadgeTone.Ok else BadgeTone.Neutral,
                    )
                }
                GlassText(
                    stringResource(
                        when {
                            settings.presetsOn -> R.string.settings_presets_sub
                            model.presetsOffForPc -> R.string.settings_presets_off_pc
                            else -> R.string.settings_presets_off_all
                        }
                    ),
                    GlassType.Small,
                )
                if (settings.presetsOn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (network in Networks) PresetTile(pc.uuid, network, now = network == settings.network)
                    }
                }
            }
        }
    }
}

private val Networks = listOf(
    NetworkProfileDetector.PROFILE_LOCAL,
    NetworkProfileDetector.PROFILE_REMOTE,
    NetworkProfileDetector.PROFILE_METERED,
)

@Composable
private fun RowScope.PresetTile(pcUuid: String, network: Int, now: Boolean) {
    val context = LocalContext.current
    val manager = ProfilesManager.getInstance()
    val preset = manager.getDefaultPresetForNetwork(pcUuid, network)
    val name = NetworkPresetPicker.getNetworkName(context, network)
    Column(
        Modifier
            .weight(1f)
            .clip(PresetTileShape)
            .background(if (now) GlassColors.Ok.copy(alpha = 0.16f) else GlassColors.Fill)
            .then(if (now) Modifier.border(1.5.dp, GlassColors.Ok.copy(alpha = 0.6f), PresetTileShape) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (now) GlassText(stringResource(R.string.settings_presets_now, name), GlassType.Cap, color = GlassColors.OkText)
        else GlassText(name, GlassType.Cap)
        if (preset == null) {
            GlassText(stringResource(R.string.settings_presets_none), GlassType.H3.copy(fontSize = 15.sp))
        } else {
            val count = manager.getPresetsForNetwork(pcUuid, network).size
            GlassText("${preset.name} ★", GlassType.H3.copy(fontSize = 15.sp), maxLines = 1)
            GlassText(
                pluralStringResource(
                    R.plurals.settings_presets_detail, count, NetworkPresetPicker.describe(context, preset), count,
                ),
                GlassType.Cap,
            )
        }
    }
}

// ---- one setting -----------------------------------------------------------------------------

@Composable
private fun SettingItem(model: SettingsModel, spec: SettingSpec, onPick: () -> Unit) {
    val settings = model.settings
    val title = stringResource(spec.titleRes)
    val value = settings.value(spec)
    val stores = spec.kind != SettingKind.ACTION && spec.kind != SettingKind.LINK
    val locked = settings.locked(spec)
    val enabled = settings.enabled(spec)
    val toggles = spec.kind == SettingKind.TOGGLE && enabled && !locked
    val picks = spec.kind == SettingKind.CHOICE && enabled && !locked
    val (badge, tone) = badge(settings.source(spec), model.scope)
    val context = LocalContext.current
    val lockedText = settings.preset?.let { stringResource(R.string.settings_preset_locked, it.name.orEmpty()) }
        ?: stringResource(R.string.settings_preset_checking)

    SettingRow(
        title,
        if (enabled) Modifier else Modifier.alpha(0.45f),
        badge = if (stores) stringResource(badge) else null,
        badgeTone = tone,
        sub = subLine(settings, spec, locked),
        value = if (stores && !toggles) valueText(spec, value) else null,
        onClick = when {
            toggles -> ({ model.set(spec, value != true) })
            picks -> onPick
            // Until 4-3 adds "change in the preset", say why nothing happens
            locked -> ({ Toast.makeText(context, lockedText, Toast.LENGTH_SHORT).show() })
            else -> null
        },
        shape = ListItemShape,
    ) {
        if (toggles) GlassToggle(value == true, { model.set(spec, it) }, label = title)
        if (stores && settings.canReset(spec)) {
            GlassIconButton(
                R.drawable.gl_ic_reset, stringResource(R.string.settings_reset_one, title), { model.reset(spec) },
                size = 44.dp, tone = ButtonTone.Fill2, iconSize = 18.dp,
            )
        }
        if (picks) GlassIcon(R.drawable.gl_ic_chev, 16.dp, tint = GlassColors.T3)
    }
}

private fun badge(source: ValueSource, scope: Scope): Pair<Int, BadgeTone> = when (source) {
    ValueSource.DEFAULT -> R.string.settings_badge_default to BadgeTone.Neutral
    ValueSource.GLOBAL ->
        (if (scope == Scope.GLOBAL) R.string.settings_badge_changed else R.string.settings_badge_follows_global) to BadgeTone.Neutral
    ValueSource.PC ->
        if (scope == Scope.PC) R.string.settings_badge_pc to BadgeTone.Teal
        else R.string.settings_badge_follows_pc to BadgeTone.Neutral
    ValueSource.APP -> R.string.settings_badge_app to BadgeTone.Accent
    ValueSource.PRESET -> R.string.settings_badge_preset to BadgeTone.Ok
}

@Composable
private fun subLine(settings: ScopedSettings, spec: SettingSpec, locked: Boolean): String? {
    val network = settings.network
    return when {
        locked && network == null -> stringResource(R.string.settings_preset_checking)
        locked && network != null -> stringResource(
            R.string.settings_preset_row,
            NetworkPresetPicker.getNetworkName(LocalContext.current, network), settings.preset?.name.orEmpty(),
        )
        settings.target == null && spec.presetControlled -> stringResource(R.string.settings_preset_global_row)
        else -> null
    }
}

@Composable
private fun valueText(spec: SettingSpec, value: Any?): String {
    val range = spec.range
    return when {
        value == null -> "–"
        value is Boolean -> stringResource(if (value) R.string.settings_on else R.string.settings_off)
        value is Int && range != null -> {
            val number = DecimalFormat("0.##").format(value / range.divisor.toDouble())
            number + if (range.unitRes != 0) " " + stringResource(range.unitRes).trim() else range.unit
        }
        spec.entriesRes != 0 -> {
            // A size or rate typed by hand is not in the list: show it as stored
            val at = stringArrayResource(spec.valuesRes).indexOf(value.toString())
            stringArrayResource(spec.entriesRes).getOrNull(at) ?: value.toString()
        }
        else -> value.toString()
    }
}

// ---- dialogs ---------------------------------------------------------------------------------

@Composable
private fun SettingsDialogs(model: SettingsModel, dialog: SettingsDialog, show: (SettingsDialog?) -> Unit) {
    val close = { show(null) }
    when (dialog) {
        is SettingsDialog.PickPc -> PickDialog(
            stringResource(R.string.settings_choose_pc),
            model.pcs.map { it.name }, model.pcs.indexOfFirst { it.uuid == model.pc?.uuid },
            stringResource(R.string.settings_no_pcs), close,
        ) {
            model.openPc(model.pcs[it])
            show(if (dialog.thenApp) SettingsDialog.PickApp else null)
        }
        SettingsDialog.PickApp -> PickDialog(
            stringResource(R.string.settings_choose_app, model.pc?.name.orEmpty()),
            model.apps.map { it.name }, model.apps.indexOfFirst { it.key == model.app?.key },
            stringResource(R.string.settings_no_apps), close,
        ) {
            model.openApp(model.apps[it])
            close()
        }
        is SettingsDialog.PickValue -> {
            val values = stringArrayResource(dialog.spec.valuesRes)
            PickDialog(
                stringResource(dialog.spec.titleRes),
                stringArrayResource(dialog.spec.entriesRes).toList(),
                values.indexOf(model.settings.value(dialog.spec)?.toString()), "", close,
            ) {
                model.set(dialog.spec, values[it])
                close()
            }
        }
        SettingsDialog.ResetAll -> GlassScrim(close) {
            DialogFrame(stringResource(R.string.settings_reset_all_title, model.scopeName().orEmpty())) {
                GlassText(
                    stringResource(
                        if (model.scope == Scope.APP) R.string.settings_reset_all_app_message
                        else R.string.settings_reset_all_pc_message
                    ),
                    GlassType.Body,
                )
                DialogActions {
                    GlassPill(stringResource(R.string.cancel), close, large = true)
                    GlassPill(
                        stringResource(R.string.settings_reset_all), { model.resetAll(); close() },
                        tone = ButtonTone.Danger, large = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun PickDialog(
    title: String, names: List<String>, selected: Int, emptyText: String, onClose: () -> Unit, onPick: (Int) -> Unit,
) {
    GlassScrim(onClose) {
        DialogFrame(title) {
            if (names.isEmpty()) GlassText(emptyText, GlassType.Body)
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f, fill = false).heightIn(max = 380.dp).scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                names.forEachIndexed { i, name ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable({ onPick(i) }, role = Role.RadioButton)
                            .clip(GlassShapes.Row)
                            .background(if (i == selected) GlassColors.Fill2 else Color.Transparent)
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        GlassRadio(i == selected)
                        GlassText(name, GlassType.Row, Modifier.weight(1f))
                    }
                }
            }
            DialogActions { GlassPill(stringResource(R.string.cancel), onClose, large = true) }
        }
    }
}

/** A dialog card that keeps taps on itself: the scrim behind it closes on a tap. */
@Composable
private fun DialogFrame(title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassDialogCard(
        Modifier.padding(24.dp).widthIn(max = 480.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
    ) {
        GlassText(title, GlassType.H2)
        content()
    }
}
