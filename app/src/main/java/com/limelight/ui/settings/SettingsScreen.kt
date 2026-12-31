// 참고: 시안 ui-prototype/build/src/Settings.html, 화면 틀은 ui/pcs/PcScreen.kt.
package com.limelight.ui.settings

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.profiles.ProfilesManager
import com.limelight.ui.glass.*
import com.limelight.ui.glass.withoutKeyboard
import com.limelight.utils.NetworkPresetPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    activity.setContent { SettingsScreen(activity, model, { true }) { activity.finish() } }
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

/** @param open not to be read while composing: the bar at the top would be drawn anew, and with it all glass over it, as they open */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(activity: ComponentActivity, model: SettingsModel, open: () -> Boolean, close: () -> Unit) {
    val actions = rememberSettingActions(activity, model)
    val onClose = { leaveSettings(activity, model, close) }
    val input = LocalInputModeManager.current
    val show = { next: SettingsDialog? -> model.dialog = next }
    // Narrow windows show the categories first, then the settings of the one tapped
    var inGroup by rememberSaveable { mutableStateOf(false) }
    // The settings keep their place while the search has theirs
    val places = rememberSaveableStateHolder()
    val searchField = remember { FocusRequester() }
    val searchButton = remember { FocusRequester() }
    val searching = model.query != null
    val searchFrom = remember { SearchButton(searching) }
    // While the search goes away it still shows what was typed
    val typed = remember { arrayOf("") }
    val query = model.query?.also { typed[0] = it } ?: typed[0]
    var searched by remember { mutableStateOf(false) }
    LaunchedEffect(searching) {
        if (!searching && searched && input.inputMode == InputMode.Keyboard) searchButton.requestFocus(FocusDirection.Enter)
        searched = searching
    }
    val status = rememberDalbitStatus()

    val pc = model.pc
    // Again when they are opened: a PC may have come since they were made
    LaunchedEffect(model) { snapshotFlow(open).collectLatest { model.showPcs(withContext(Dispatchers.IO) { model.readPcs() }) } }
    // Again on another screen, such as the inner one of a foldable
    val pixels = remember(LocalConfiguration.current) { displayPixels(activity) }
    LaunchedEffect(pixels) {
        if (model.modes?.pixels != pixels) model.modes = withContext(Dispatchers.IO) { readDeviceModes(activity) }
    }
    // Again when the device moves between Wi-fi and mobile data, or the home Wi-Fi changes: another preset applies then
    val homeWifi by remember(model) { derivedStateOf { model.homeWifi } }
    LaunchedEffect(pc?.uuid, status.transport, homeWifi) {
        if (pc != null) {
            val (found, network) = withContext(Dispatchers.IO) { model.locate(pc).let { it to model.detectNetwork(it) } }
            model.showLocated(found)
            model.showNetwork(found, network)
            // The home Wi-Fi decides the status line's colour too
            status.refreshNetwork()
        }
    }

    val over = LocalScreenPlace.current?.takeIf { it.above }?.over
    val hasDialog: () -> Boolean = remember(model) { { model.dialog != null } }
    val listRowsSettled = remember(over) { mutableStateOf(false) }
    val needsListState = remember(over) { mutableStateOf(true) }
    val needsList: () -> Boolean = remember(needsListState) { { needsListState.value } }
    val stage = settingsStage(over, hasDialog, listRowsSettled, needsList)
    val waits: () -> Boolean = remember(over) { { over?.waits == true } }

    GlassScreen(onBack = onClose, wallpaper = { NightWallpaper() }) {
        val keyboard = comingKeyboard(searching)
        var categoryDragging by remember { mutableStateOf(false) }
        var scopeDragging by remember { mutableStateOf(false) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            SideEffect { needsListState.value = !compact || inGroup }
            val scopeBar: @Composable () -> Unit = {
                ScopeBar(
                    model,
                    enabled = { !categoryDragging },
                    onActive = { scopeDragging = it },
                ) { show(SettingsDialog.PickPc) }
            }
            val results = rememberSearchResults(model, query)
            BackHandler(enabled = compact && inGroup) { inGroup = false }
            BackHandler(enabled = searching) { model.query = null }
            Box(
                Modifier
                    .fillMaxSize()
                    // Only the search has a keyboard of its own: under a dialog's the list stays where it is
                    .windowInsetsPadding(
                        when {
                            !searching || model.dialog != null -> withoutKeyboard()
                            // While it opens there is nothing to push away yet: one size at once, not a new one on each frame
                            query.isEmpty() -> WindowInsets.safeDrawing.union(keyboard)
                            else -> WindowInsets.safeDrawing
                        }
                    )
                    // An on-screen keyboard would swallow Esc, as in the dialogs
                    .onInterceptKeyBeforeSoftKeyboard { key ->
                        (searching && key.key == Key.Escape).also { if (it && key.type == KeyEventType.KeyUp) model.query = null }
                    },
            ) {
                Box(Modifier.fillMaxSize().melt(searching, back = !searching)) {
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
                            Box(Modifier.fillMaxWidth().weight(1f).melt(inGroup, back = !inGroup)) {
                                if (inGroup) {
                                    if (stage >= 1) SettingList(
                                        model, actions, Modifier.fillMaxSize(), compact = true,
                                        covered = hasDialog, waits = waits,
                                        onSettled = { listRowsSettled.value = true },
                                    ) { show(it) }
                                } else {
                                    if (stage >= 1) Categories(model, Modifier.fillMaxWidth(), marked = false) { inGroup = true }
                                }
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 116.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (stage >= 1) Categories(
                                model, Modifier.width(236.dp).fillMaxHeight(), marked = true,
                                enabled = { !scopeDragging }, onActive = { categoryDragging = it },
                            ) {}
                            else Spacer(Modifier.width(236.dp).fillMaxHeight())
                            if (stage >= 2) SettingList(
                                model, actions, Modifier.weight(1f).fillMaxHeight(), compact = false,
                                covered = hasDialog, waits = waits,
                                onSettled = { listRowsSettled.value = true },
                            ) { show(it) }
                            else Spacer(Modifier.weight(1f).fillMaxHeight())
                        }
                    } }
                }
                DalbitTopBar(
                    status = status,
                    title = stringResource(if (compact && inGroup) model.shownGroup.titleRes else R.string.settings_title),
                    about = model.scopeName(),
                    // Asks the model: a tap can come before the screen knows of the search
                    onBack = { if (model.query != null) model.query = null else if (compact && inGroup) inGroup = false else onClose() },
                    backLabel = stringResource(if (searching) R.string.settings_search_close else R.string.applist_back),
                    search = BarSearch(searching, searchFrom) { out -> SettingSearchBar(model, query, results, compact, searchField, out) },
                ) {
                    GlassIconButton(
                        R.drawable.gl_ic_search, stringResource(R.string.settings_search), { model.query = "" },
                        searchFrom.here.focusRequester(searchButton),
                    )
                    if (!compact) scopeBar()
                }
            }
            if (stage >= 3) SettingsDialogs(model, actions, compact, show)
        }
    }
}

/**
 * Stages the hidden pre-warmed [SettingsScreen] shell across frames while [over.waits] so composing it never
 * creates one long stall, pausing if [quietWhile] sees a touch or animation on the screen below. Never reads
 * [over.open] or [over.waits] in composition so opening an already-warmed screen triggers zero recomposition.
 */
@Composable
private fun settingsStage(
    over: OverScreen?,
    hasDialog: () -> Boolean,
    listRowsSettled: MutableState<Boolean>,
    needsList: () -> Boolean,
): Int {
    val eagerWarmup = LocalEagerWarmup.current
    val start = remember(over) { if (over == null || !over.waits || hasDialog()) Int.MAX_VALUE else 0 }
    var stage by remember(over) { mutableIntStateOf(start) }
    if (stage < Int.MAX_VALUE && hasDialog()) stage = Int.MAX_VALUE
    if (over != null && stage < Int.MAX_VALUE) {
        LaunchedEffect(over) {
            for (next in 1..3) {
                if (!eagerWarmup()) quietWhile { over.waits }
                if (!over.waits) {
                    stage = Int.MAX_VALUE
                    over.staged = true
                    return@LaunchedEffect
                }
                withFrameNanos { stage = next }
            }
            stage = Int.MAX_VALUE
            if (eagerWarmup() && over.waits && needsList()) {
                snapshotFlow { listRowsSettled.value || !over.waits || !eagerWarmup() || !needsList() }.first { it }
            }
            over.staged = true
        }
    } else if (over != null && !over.staged) {
        SideEffect { over.staged = true }
    }
    return stage
}

/** The keyboard's size of last time and the window it was in. */
private var lastKeyboard = IntSize.Zero to 0

/**
 * Where the keyboard will be. The system tells it some frames after the search has opened, so until then it is as large as
 * last time: the results are made once, not first for the whole screen and then for the half that is left.
 */
@Composable
private fun comingKeyboard(searching: Boolean): WindowInsets {
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val hard = LocalConfiguration.current.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    var waiting by remember(searching) { mutableStateOf(searching && !hard) }
    LaunchedEffect(searching, window) {
        if (!searching) return@LaunchedEffect
        val bottom = withTimeoutOrNull(700) { snapshotFlow { target.getBottom(density) }.first { it > 0 } }
        lastKeyboard = window to (bottom ?: 0)
        waiting = false
    }
    val (at, bottom) = lastKeyboard
    return if (waiting && at == window && bottom > 0) WindowInsets(bottom = bottom) else target
}

// ---- scope -----------------------------------------------------------------------------------

/** Global and PC; the app joins them when the settings were opened from its menu. Which PC or app it is, the title says. */
@Composable
private fun ScopeBar(
    model: SettingsModel,
    enabled: () -> Boolean = { true },
    onActive: (Boolean) -> Unit = {},
    onPickPc: () -> Unit,
) {
    val label = stringResource(R.string.settings_scope)
    CapsuleBar(
        selected = model.scope.ordinal, modifier = Modifier.semantics { contentDescription = label },
        asking = model.dialog == SettingsDialog.PickPc,
        enabled = enabled, onActive = onActive,
    ) {
        CapsuleItem(stringResource(R.string.settings_scope_global), 0, model.scope == Scope.GLOBAL, onClick = model::openGlobal)
        val pcs = stringResource(R.string.settings_scope_pc)
        // Tapping the scope one is already in picks another PC
        CapsuleItem(
            pcs, 1, model.scope == Scope.PC,
            onClick = {
                val pc = model.pc ?: model.pcs.singleOrNull()
                if (pc != null && model.scope != Scope.PC) model.openPc(pc) else onPickPc()
            },
            label = stringResource(R.string.settings_scope_named, pcs, model.pc?.name ?: stringResource(R.string.settings_scope_choose)),
        )
        model.app?.let { app ->
            val apps = stringResource(R.string.settings_scope_app)
            CapsuleItem(
                apps, 2, model.scope == Scope.APP,
                onClick = { if (model.scope != Scope.APP) model.openApp(app) },
                label = stringResource(R.string.settings_scope_named, apps, app.name),
            )
        }
    }
}

// ---- corners inside the two panels ----

private val CategoryInset = 12.dp
private val CategoryShape = GlassShapes.Panel.inner(CategoryInset)
internal val ListInset = 20.dp
/** A row that gets the focus comes out from under the soft edges of the list. */
internal val ListEdgeRoom = 48.dp
/** Cards and rows of the settings panel. */
internal val ListItemShape = GlassShapes.Panel.inner(ListInset)
/** Not concentric on purpose: the card's padding is wider than its corner, which would make these square. */
private val PresetTileShape = RoundedRectangle(8.dp)

// ---- categories ------------------------------------------------------------------------------

@Composable
private fun Categories(
    model: SettingsModel, modifier: Modifier, marked: Boolean,
    enabled: () -> Boolean = { true }, onActive: (Boolean) -> Unit = {}, onOpen: () -> Unit,
) {
    GlassPanel(modifier) {
        val allGroups = remember(model) { SettingGroup.entries.filter { SettingsRegistry.inGroup(it).any(model::available) } }
        val active = model.groups
        val shown = if (marked) allGroups.indexOf(model.shownGroup) else -1
        GlassMarkColumn(
            allGroups.size, shown, CategoryShape, CategoryInset, { model.group = allGroups[it]; onOpen() }, Modifier.fillMaxWidth(),
            visible = { allGroups[it] in active }, enabled = enabled, onActive = onActive,
        ) { i ->
            val group = allGroups[i]
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassIcon(group.icon, 18.dp)
                GlassText(
                    stringResource(group.titleRes),
                    GlassType.Label.copy(fontWeight = if (i == shown) FontWeight.Bold else FontWeight.Medium),
                    Modifier.weight(1f), maxLines = 2,
                )
                CountBadge(model.changed(group))
            }
        }
    }
}

// ---- settings --------------------------------------------------------------------------------

@Composable
private fun SettingList(
    model: SettingsModel, actions: SettingActions, modifier: Modifier, compact: Boolean,
    covered: () -> Boolean, waits: () -> Boolean = { false }, onSettled: () -> Unit = {}, openDialog: (SettingsDialog) -> Unit,
) {
    val group = model.shownGroup
    val rows = model.rows(group)
    // Another category or scope starts at the top
    val list = rememberSaveable(group, model.scope, saver = LazyListState.Saver) { LazyListState() }
    val shown = Triple(group, model.scope, if (model.scope == Scope.GLOBAL) null else model.pc?.uuid)
    val ready = rowsReady(shown, rows.size, list, covered = covered, waits = waits, onSettled = onSettled)
    GlassPanel(modifier) {
        // Not clipped to the panel's shape: the panel does that, and a clip of this size costs a mask on each frame
        Box(Modifier.fillMaxSize().melt(shown)) { key(shown) {
            FocusScrollInsets(ListEdgeRoom, ListEdgeRoom) { LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(ListInset),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("summary") { Summary(model, compact, openDialog) }
                if (ready > 0 && group == SettingGroup.DISPLAY && model.scope == Scope.GLOBAL) {
                    item("wallpaper") { WallpaperSectionCard(actions.activityForWallpaper(), compact) }
                }
                if (ready > 0 && rows.any { it.presetControlled }) item("presets") { Presets(model) { openDialog(SettingsDialog.Presets(model.presetBook())) } }
                settingRows(model, actions, rows.take(ready), compact, openDialog)
            } }
            ListEdges(list, EdgeLook.Panel, EdgeLook.Panel)
        } }
    }
}

private const val RowsPerFrame = 2

/**
 * How many of the [count] rows the [list] has. After a change to other ones ([shown]), and when the screen opens, they come a few a
 * frame, while [melt] or the window does not show them yet: all of them at once would be one long frame. Only until the list is full:
 * each time all glass that shows it is made anew. A list that is not at its top needs them all to stay there, and under a window that
 * is open already ([covered]) that glass would cost more than the one long frame.
 */
@Composable
private fun rowsReady(
    shown: Any,
    count: Int,
    list: LazyListState,
    covered: () -> Boolean,
    waits: () -> Boolean,
    onSettled: () -> Unit = {},
): Int {
    val eagerWarmup = LocalEagerWarmup.current
    val settled by rememberUpdatedState(onSettled)
    var ready by remember(shown) { mutableIntStateOf(if (list.firstVisibleItemIndex == 0 && !covered()) 0 else Int.MAX_VALUE) }
    LaunchedEffect(shown) {
        if (ready == Int.MAX_VALUE) {
            settled()
            return@LaunchedEffect
        }
        while (ready < count && !(ready > 0 && list.canScrollForward)) {
            if (waits() && !eagerWarmup()) quietWhile(waits)
            withFrameNanos { ready += RowsPerFrame }
        }
        ready = Int.MAX_VALUE
        settled()
    }
    return ready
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
    val reset = remember { PopupButton() }
    val buttons: @Composable () -> Unit = {
        if (model.scope == Scope.APP) {
            GlassPill(stringResource(R.string.settings_import), {
                scope.launch { openDialog(SettingsDialog.ImportApp(withContext(Dispatchers.IO) { model.readImportSources() })) }
            }, icon = R.drawable.gl_ic_copy)
        }
        Pop(Unit.takeIf { model.settings.hasOwnValues }) {
            GlassPill(stringResource(R.string.settings_reset_all), { openDialog(SettingsDialog.ResetAll(reset)) }, tone = ButtonTone.Danger, menu = reset)
        }
    }
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.08f), shape = ListItemShape, clip = false) {
        BoxWithConstraints {
            // An app has two buttons: beside them a portrait tablet has no room for the text
            val below = compact || (model.scope == Scope.APP && maxWidth < 640.dp)
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().melt(title, spring = QuickSpring)) { key(title) { GlassText(title, GlassType.H2) } }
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
    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.06f), shape = ListItemShape, clip = false) {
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
                    ChangingBadge(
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
            .background(if (now) GlassColors.Ok.copy(alpha = 0.16f) else GlassColors.Fill, PresetTileShape)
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
