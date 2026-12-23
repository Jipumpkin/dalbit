// 참고: 시안 ui-prototype/build/src/Settings.html, 화면 틀은 ui/pcs/PcScreen.kt.
package com.limelight.ui.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingSpec
import com.limelight.profiles.ProfilesManager
import com.kyant.shapes.RoundedRectangle
import com.limelight.ui.glass.*
import com.limelight.utils.NetworkPresetPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Streaming settings (prototype "설정 3단계 구조"): the scope (global, PC, app) at the top right,
 * the categories with the number of changed settings on the left, the settings on the right.
 *
 * The rows are in SettingRows.kt, their editors in SettingDialogs.kt, what else a row does in SettingActions.kt. Presets are in PresetDialogs.kt,
 * the search in SettingSearch.kt, taking over the settings of another app in ImportAppDialog.kt.
 */

fun showSettingsScreen(activity: ComponentActivity, model: SettingsModel) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { SettingsScreen(activity, model) }
}

@get:DrawableRes
internal val SettingGroup.icon: Int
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
private fun SettingsScreen(activity: ComponentActivity, model: SettingsModel) {
    val actions = rememberSettingActions(activity, model)
    val onClose = { leaveSettings(activity, model) }
    // The first of the back handlers: those below come before it
    BackHandler { onClose() }
    val dialog = model.dialog
    val focusReturn = remember { FocusReturn() }
    val input = LocalInputModeManager.current
    val show = { next: SettingsDialog? ->
        model.dialog = next
        // While the dialog still has the focus: once it is gone the window gives the focus to its first item
        if (next == null && input.inputMode == InputMode.Keyboard) focusReturn.back()
    }
    // Narrow windows show the categories first, then the settings of the one tapped
    var inGroup by rememberSaveable { mutableStateOf(false) }
    // The settings keep their place while the search has theirs
    val places = rememberSaveableStateHolder()
    val searchField = remember { FocusRequester() }
    val searchButton = remember { FocusRequester() }
    val searching = model.query != null
    var searched by remember { mutableStateOf(false) }
    LaunchedEffect(searching) {
        if (!searching && searched && input.inputMode == InputMode.Keyboard) searchButton.requestFocus(FocusDirection.Enter)
        searched = searching
    }
    val status = rememberDalbitStatus { model.pc?.let { pc -> pc.address?.let { it to pc.port } } }

    val pc = model.pc
    LaunchedEffect(Unit) { model.showPcs(withContext(Dispatchers.IO) { model.readPcs() }) }
    // Again on another screen, such as the inner one of a foldable
    val pixels = remember(LocalConfiguration.current) { displayPixels(activity) }
    LaunchedEffect(pixels) {
        if (model.modes?.pixels != pixels) model.modes = withContext(Dispatchers.IO) { readDeviceModes(activity) }
    }
    // Again when the device moves between Wi-fi and mobile data, or the home Wi-Fi changes: another preset applies then
    LaunchedEffect(pc?.uuid, status.transport, model.homeWifi) {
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
            val scopeBar: @Composable () -> Unit = { ScopeBar(model) { show(SettingsDialog.PickPc) } }
            val results = rememberSearchResults(model, model.query.orEmpty())
            BackHandler(enabled = compact && inGroup) { inGroup = false }
            BackHandler(enabled = searching) { model.query = null }
            CompositionLocalProvider(LocalFocusReturn provides focusReturn) { Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    // The keyboard stays in an open dialog and comes back to the row it was opened from
                    // Asks the model: a dialog that just closed is still in this composition's [dialog]
                    .focusProperties { onEnter = { if (model.dialog != null) cancelFocusChange() } }
                    .focusGroup()
                    // An on-screen keyboard would swallow Esc, as in the dialogs
                    .onInterceptKeyBeforeSoftKeyboard { key ->
                        (searching && key.key == Key.Escape).also { if (it && key.type == KeyEventType.KeyUp) model.query = null }
                    },
            ) {
                if (searching) SettingSearchResults(
                    model, actions, results,
                    if (compact) Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 112.dp, bottom = 12.dp)
                    else Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 116.dp, bottom = 24.dp),
                    compact, searchField,
                ) { show(it) }
                else places.SaveableStateProvider("settings") { if (compact) {
                    Column(
                        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 112.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        scopeBar()
                        if (inGroup) SettingList(model, actions, Modifier.fillMaxWidth().weight(1f), compact = true) { show(it) }
                        else Categories(model, Modifier.fillMaxWidth().weight(1f, fill = false), marked = false) { inGroup = true }
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 116.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Categories(model, Modifier.width(236.dp).fillMaxHeight(), marked = true) {}
                        SettingList(model, actions, Modifier.weight(1f).fillMaxHeight(), compact = false) { show(it) }
                    }
                } }
                DalbitTopBar(
                    status = status,
                    title = stringResource(if (compact && inGroup) model.shownGroup.titleRes else R.string.settings_title),
                    onBack = { if (compact && inGroup) inGroup = false else onClose() },
                    backLabel = stringResource(R.string.applist_back),
                    row = if (searching) ({ SettingSearchBar(model, results, compact, searchField) { model.query = null } }) else null,
                ) {
                    GlassIconButton(
                        R.drawable.gl_ic_search, stringResource(R.string.settings_search), { model.query = "" },
                        Modifier.focusRequester(searchButton),
                    )
                    if (!compact) scopeBar()
                }
            } }
            BackHandler(enabled = dialog != null) { show(dialog?.back()) }
            dialog?.let { SettingsDialogs(model, actions, it, compact, show) }
        }
    }
}

// ---- scope -----------------------------------------------------------------------------------

/** Global and PC; the app joins them when the settings were opened from its menu. */
@Composable
private fun ScopeBar(model: SettingsModel, onPickPc: () -> Unit) {
    val choose = stringResource(R.string.settings_scope_choose)
    val label = stringResource(R.string.settings_scope)
    CapsuleBar(
        selected = model.scope.ordinal, modifier = Modifier.semantics { contentDescription = label },
        asking = model.dialog == SettingsDialog.PickPc,
    ) {
        CapsuleItem(
            stringResource(R.string.settings_scope_global_name), 0, model.scope == Scope.GLOBAL,
            onClick = model::openGlobal, caption = stringResource(R.string.settings_scope_global),
        )
        // Tapping the scope one is already in picks another PC
        CapsuleItem(
            (model.pc?.name ?: choose).short(), 1, model.scope == Scope.PC,
            onClick = {
                val pc = model.pc ?: model.pcs.singleOrNull()
                if (pc != null && model.scope != Scope.PC) model.openPc(pc) else onPickPc()
            },
            caption = stringResource(R.string.settings_scope_pc),
        )
        model.app?.let { app ->
            CapsuleItem(
                app.name.short(), 2, model.scope == Scope.APP,
                onClick = { if (model.scope != Scope.APP) model.openApp(app) },
                caption = stringResource(R.string.settings_scope_app),
            )
        }
    }
}

/** The bar gives its items the width they ask for, so a long name would push the title away. */
private fun String.short(max: Int = 14) = if (length <= max) this else take(max - 1).trimEnd() + "…"

// ---- corners inside the two panels ----

private val CategoryInset = 12.dp
private val CategoryShape = GlassShapes.Panel.inner(CategoryInset)
internal val ListInset = 20.dp
/** Cards and rows of the settings panel. */
internal val ListItemShape = GlassShapes.Panel.inner(ListInset)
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
                        .pressable({ model.group = group; onOpen() }, role = Role.Tab, shape = CategoryShape)
                        .clip(CategoryShape)
                        .background(if (on) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassIcon(group.icon, 18.dp)
                    GlassText(
                        stringResource(group.titleRes),
                        GlassType.Label.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium),
                        Modifier.weight(1f), maxLines = 2,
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
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .clip(GlassShapes.Pill)
            .background(GlassColors.Accent)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { GlassText(count.toString(), GlassType.Cap.copy(fontWeight = FontWeight.Bold), color = Color.White) }
}

// ---- settings --------------------------------------------------------------------------------

@Composable
private fun SettingList(model: SettingsModel, actions: SettingActions, modifier: Modifier, compact: Boolean, openDialog: (SettingsDialog) -> Unit) {
    val group = model.shownGroup
    val rows = model.rows(group)
    // Another category or scope starts at the top
    val list = rememberSaveable(group, model.scope, saver = LazyListState.Saver) { LazyListState() }
    GlassPanel(modifier) {
        LazyColumn(
            Modifier.fillMaxSize().clip(GlassShapes.Panel),
            state = list,
            contentPadding = PaddingValues(ListInset),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("summary") { Summary(model, compact, openDialog) }
            if (rows.any { it.presetControlled }) item("presets") { Presets(model) { openDialog(SettingsDialog.Presets(model.presetBook())) } }
            settingRows(model, actions, rows, compact, openDialog)
        }
    }
}

private fun LazyListScope.settingRows(
    model: SettingsModel, actions: SettingActions, rows: List<SettingSpec>, compact: Boolean, openDialog: (SettingsDialog) -> Unit,
) {
    for ((section, specs) in rows.groupBy { it.section }) {
        item("section ${section.name}") { SectionHeader(stringResource(section.titleRes)) }
        items(specs, key = { it.key }) { spec -> OpeningSettingItem(model, actions, spec, compact, openDialog) }
    }
}

/** A [SettingItem] that opens what it is for. */
@Composable
internal fun OpeningSettingItem(
    model: SettingsModel, actions: SettingActions, spec: SettingSpec, compact: Boolean, openDialog: (SettingsDialog) -> Unit,
    mark: IntRange? = null, note: String? = null,
) = SettingItem(
    model, actions, spec, compact,
    onOpen = {
        when {
            spec.hasEditor -> openDialog(SettingsDialog.Edit(spec))
            spec.assignedNetwork != null -> openDialog(SettingsDialog.Presets(model.presetBook()))
            else -> actions.open(spec)
        }
    },
    onInfo = { openDialog(SettingsDialog.Info(spec)) },
    onPreset = { preset -> model.presetBook().let { openDialog(SettingsDialog.PresetEdit(it, it.edit(preset), null)) } },
    mark = mark, note = note,
)

/** The PC or app the scope is about; null for the global scope. */
internal fun SettingsModel.scopeName(): String? = when (scope) {
    Scope.GLOBAL -> null
    Scope.PC -> pc?.name
    Scope.APP -> app?.name
}

@Composable
private fun Summary(model: SettingsModel, compact: Boolean, openDialog: (SettingsDialog) -> Unit) {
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
    val scope = rememberCoroutineScope()
    val buttons: @Composable () -> Unit = {
        if (model.scope == Scope.APP) {
            GlassPill(stringResource(R.string.settings_import), {
                scope.launch { openDialog(SettingsDialog.ImportApp(withContext(Dispatchers.IO) { model.readImportSources() })) }
            }, icon = R.drawable.gl_ic_copy)
        }
        if (model.settings.hasOwnValues) {
            GlassPill(stringResource(R.string.settings_reset_all), { openDialog(SettingsDialog.ResetAll) }, tone = ButtonTone.Danger)
        }
    }
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.08f), shape = ListItemShape) {
        BoxWithConstraints {
            // An app has two buttons: beside them a portrait tablet has no room for the text
            val below = compact || (model.scope == Scope.APP && maxWidth < 640.dp)
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GlassText(title, GlassType.H2)
                    GlassText(sub, GlassType.Small.copy(fontSize = 14.sp), color = GlassColors.T2)
                    if (model.scope == Scope.PC) {
                        GlassText(stringResource(R.string.settings_sum_pc_apps), GlassType.Small.copy(fontSize = 14.sp), color = GlassColors.T2)
                    }
                    if (below) {
                        FlowRow(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) { buttons() }
                    }
                }
                if (!below) buttons()
            }
        }
    }
}

// ---- display presets -------------------------------------------------------------------------

@Composable
private fun Presets(model: SettingsModel, onManage: () -> Unit) {
    val settings = model.settings
    val pc = model.pc
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.06f), shape = ListItemShape) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (model.scope == Scope.GLOBAL || pc == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassIcon(R.drawable.gl_ic_wifi, 18.dp, tint = GlassColors.T3)
                    GlassText(stringResource(R.string.settings_presets_global), GlassType.Small, Modifier.weight(1f), color = GlassColors.T2)
                    GlassPill(stringResource(R.string.presets_shared), onManage)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassIcon(R.drawable.gl_ic_wifi, 20.dp)
                    GlassText(stringResource(R.string.settings_presets), GlassType.H3, maxLines = 1)
                    GlassBadge(
                        stringResource(if (settings.presetsOn) R.string.settings_on else R.string.settings_off),
                        if (settings.presetsOn) BadgeTone.Ok else BadgeTone.Neutral,
                    )
                    Spacer(Modifier.weight(1f))
                    GlassPill(stringResource(R.string.presets_manage), onManage)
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
                        for (network in Networks) PresetTile(pc.uuid, network, now = network == settings.network, onManage)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.PresetTile(pcUuid: String, network: Int, now: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val manager = ProfilesManager.getInstance()
    val preset = manager.getDefaultPresetForNetwork(pcUuid, network)
    val name = NetworkPresetPicker.getNetworkName(context, network)
    Column(
        Modifier
            .weight(1f)
            .pressable(onClick, shape = PresetTileShape)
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
            GlassText("${preset.name} ★", GlassType.H3.copy(fontSize = 15.sp), maxLines = 2)
            GlassText(
                pluralStringResource(
                    R.plurals.settings_presets_detail, count, NetworkPresetPicker.describe(context, preset), count,
                ),
                GlassType.Cap,
            )
        }
    }
}
