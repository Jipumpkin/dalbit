package com.limelight.ui.pcs

import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import com.limelight.ui.glass.GlassDialogCard
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.ui.apps.AnchoredMenu
import com.limelight.ui.glass.BadgeTone
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.DalbitTopBar
import com.limelight.ui.glass.DotTone
import com.limelight.ui.glass.GlassBadge
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassKind
import com.limelight.ui.glass.GlassMenu
import com.limelight.ui.glass.GlassMenuItem
import com.limelight.ui.glass.GlassMenuSeparator
import com.limelight.ui.glass.GlassMenuTitle
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.GlassScrim
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.LimitTextScale
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.StatusDot
import com.limelight.ui.glass.StatusTile
import com.limelight.ui.glass.glass
import com.limelight.ui.glass.inner
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.pressable
import com.limelight.ui.glass.FocusScrollInsets
import com.limelight.ui.glass.rememberDalbitStatus

/*
 * The PC list (prototype "PC 목록", "PC 검색 중·없음"): a full-width row per PC with its status,
 * the settings changed for it and the last connection, a primary button (continue, pair or wake),
 * a sleep button and a ⋮ menu; a big + for adding a PC, a searching pill and an empty state.
 */

/** Shows the PC list as the activity's content, drawn under the system bars. */
fun showPcScreen(activity: ComponentActivity, model: PcListModel, actions: PcScreenActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { PcScreen(model, actions) }
}

private val RowShape = GlassShapes.Menu
private val RowInsetCompact = 16.dp
/** Wide rows: the icon is 18dp from the start but 24dp from top and bottom; its corner follows the nearer edge. */
private val RowInsetWide = 18.dp
private val MenuWidth = 320.dp
/** What the top bar and the add button cover of the list. */
private val ListTop = 124.dp
private val ListBottom = 120.dp

@Composable
fun PcScreen(model: PcListModel, actions: PcScreenActions) {
    var menuFor by remember { mutableStateOf<PcCard?>(null) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var moreOpen by remember { mutableStateOf(false) }
    val rowBounds = remember { HashMap<String, Rect>() }
    BackHandler(enabled = menuFor != null || moreOpen) { menuFor = null; moreOpen = false }
    val density = LocalDensity.current
    // The list fills the screen behind the top bar and the add button, so the arrow keys do not see it as above or
    // below them and skip it. Those buttons name it instead; it hands the focus to its nearest row. The first and
    // last rows name the buttons, which a short window puts over the rows.
    val list = remember { FocusRequester() }
    val header = remember { FocusRequester() }
    val add = remember { FocusRequester() }
    val toList = if (model.pcs.isNotEmpty()) list else FocusRequester.Default

    fun openMenu(card: PcCard) {
        val b = rowBounds[card.uuid]
        menuAnchor = if (b != null) with(density) {
            IntOffset((b.right - MenuWidth.toPx() - 24.dp.toPx()).toInt(), (b.top + 100.dp.toPx()).toInt())
        } else IntOffset.Zero
        menuFor = card
    }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            // The name keeps one width so the columns line up; a portrait tablet has less to give it
            val nameWidth = if (maxWidth < 1000.dp) 180.dp else 300.dp
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val pcs = model.pcs
                if (pcs.isNotEmpty()) {
                    FocusScrollInsets(ListTop, ListBottom) {
                        LazyColumn(
                            Modifier.fillMaxSize().focusRequester(list),
                            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = ListTop, bottom = ListBottom),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(pcs, key = { it.uuid }) { card ->
                                PcRow(
                                    card, compact, nameWidth, actions,
                                    onTap = { if (actions.tapCard(card)) openMenu(card) },
                                    onMenu = { openMenu(card) },
                                    modifier = Modifier
                                        .onGloballyPositioned { rowBounds[card.uuid] = it.boundsInRoot() }
                                        .focusProperties {
                                            if (card === pcs.first()) up = header
                                            if (card === pcs.last()) down = add
                                        },
                                )
                            }
                        }
                    }
                } else {
                    EmptyState(actions, Modifier.align(Alignment.Center))
                }

                val status = rememberDalbitStatus { model.firstTarget }
                DalbitTopBar(
                    status = status,
                    title = stringResource(R.string.pcs_title),
                    home = true,
                    tiles = statusTiles(model),
                    onNetworkTest = actions::networkTest,
                ) {
                    HeaderActions(actions, onMore = { moreOpen = true }, Modifier.focusRequester(header).focusProperties { down = toList })
                }

                AnimatedVisibility(
                    pcs.isEmpty(),
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                    enter = fadeIn(), exit = fadeOut(),
                ) { SearchingPill() }

                GlassIconButton(
                    R.drawable.gl_ic_plus, stringResource(R.string.pcs_add), actions::addPc,
                    Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 28.dp)
                        .focusRequester(add).focusProperties { up = toList },
                    size = 60.dp, iconSize = 28.dp,
                )
            }

            model.pairing?.let { PairingCard(it, actions) }

            menuFor?.let { card ->
                GlassScrim({ menuFor = null })
                AnchoredMenu(menuAnchor) { CardMenu(card, actions) { menuFor = null } }
            }
            if (moreOpen) {
                GlassScrim({ moreOpen = false })
                Box(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 108.dp, end = 24.dp),
                    contentAlignment = Alignment.TopEnd,
                ) { MoreMenu(actions) { moreOpen = false } }
            }
        }
    }
}

@Composable
private fun statusTiles(model: PcListModel): List<StatusTile> {
    val online = model.pcs.count { it.details.state == ComputerDetails.State.ONLINE }
    return listOf(
        StatusTile(
            stringResource(R.string.pcs_tile_pcs),
            stringResource(R.string.pcs_tile_pcs_value, online, model.pcs.size),
        ),
    )
}

@Composable
private fun HeaderActions(actions: PcScreenActions, onMore: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(52.dp).glass(GlassShapes.Pill).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderButton(R.drawable.gl_ic_gear, stringResource(R.string.applist_settings), actions::openSettings)
        HeaderButton(R.drawable.gl_ic_more_h, stringResource(R.string.applist_more), onMore)
    }
}

@Composable
private fun HeaderButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).pressable(onClick, label = label, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(icon, 20.dp) }
}

@Composable
private fun PcRow(
    card: PcCard,
    compact: Boolean,
    nameWidth: androidx.compose.ui.unit.Dp,
    actions: PcScreenActions,
    onTap: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val d = card.details
    val online = d.state == ComputerDetails.State.ONLINE
    val dim = if (online) 1f else 0.6f
    val shell = modifier
        .fillMaxWidth()
        .pressable(onTap, shape = RowShape, pressedScale = 0.97f)
        .glass(RowShape, GlassKind.Panel)
    if (compact) {
        Column(shell.padding(RowInsetCompact), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PcIcon(64.dp, RowInsetCompact, dim)
                NameAndStatus(card, Modifier.weight(1f), dim)
            }
            SettingsAndLast(card, Modifier.fillMaxWidth(), dim)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(card, actions)
                SleepButton(card, actions)
                PcSettingsButton(card, actions)
                Box(Modifier.weight(1f))
                MenuButton(card, onMenu)
            }
        }
    } else {
        Row(
            shell.heightIn(min = 132.dp).padding(start = RowInsetWide, top = 14.dp, end = 16.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            PcIcon(84.dp, RowInsetWide, dim)
            NameAndStatus(card, Modifier.width(nameWidth), dim)
            SettingsAndLast(card, Modifier.weight(1f), dim)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(card, actions)
                SleepButton(card, actions)
                PcSettingsButton(card, actions)
                MenuButton(card, onMenu)
            }
        }
    }
}

@Composable
private fun PcIcon(size: androidx.compose.ui.unit.Dp, inset: androidx.compose.ui.unit.Dp, dim: Float) {
    Box(
        Modifier.size(size).alpha(dim).clip(RowShape.inner(inset)).background(GlassColors.Fill2),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(R.drawable.gl_ic_monitor, if (size > 70.dp) 46.dp else 34.dp) }
}

@Composable
private fun NameAndStatus(card: PcCard, modifier: Modifier, dim: Float) {
    val d = card.details
    val tone = when (d.state) {
        ComputerDetails.State.ONLINE -> DotTone.Online
        ComputerDetails.State.OFFLINE -> DotTone.Offline
        else -> DotTone.Warn
    }
    val stateText = stringResource(
        when (d.state) {
            ComputerDetails.State.ONLINE -> R.string.pcview_menu_header_online
            ComputerDetails.State.OFFLINE -> R.string.pcview_menu_header_offline
            else -> R.string.pcview_menu_header_unknown
        }
    )
    val extra = when {
        d.state == ComputerDetails.State.ONLINE && d.pairState != PairState.PAIRED -> stringResource(R.string.pcs_status_unpaired)
        d.state == ComputerDetails.State.ONLINE && d.runningGameId != 0 -> stringResource(R.string.pcs_status_running)
        else -> null
    }
    Column(modifier.alpha(dim), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassText(d.name, GlassType.H1.copy(fontSize = 24.sp), maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusDot(tone)
            GlassText(
                if (extra != null) "$stateText · $extra" else stateText,
                GlassType.Small.copy(fontSize = 14.sp), maxLines = 1, color = Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun SettingsAndLast(card: PcCard, modifier: Modifier, dim: Float) {
    val context = LocalContext.current
    val last = when {
        card.lastConnect <= 0L -> stringResource(R.string.pcs_last_never)
        System.currentTimeMillis() - card.lastConnect < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.pcs_last_now)
        else -> DateUtils.getRelativeTimeSpanString(
            card.lastConnect, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        ).toString()
    }
    // One line at the usual text size; what does not fit goes below
    FlowRow(
        modifier.alpha(dim),
        horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassText(stringResource(R.string.pcs_settings_caption), GlassType.Cap, maxLines = 1)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                GlassText(
                    if (card.custom > 0) stringResource(R.string.pcs_settings_custom, card.custom) else stringResource(R.string.pcs_settings_default),
                    GlassType.Label, maxLines = 1,
                )
                GlassBadge(
                    stringResource(if (card.presetsOn) R.string.pcs_presets_on else R.string.pcs_presets_off),
                    if (card.presetsOn) BadgeTone.Teal else BadgeTone.Neutral,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassText(stringResource(R.string.pcs_last_caption), GlassType.Cap, maxLines = 1)
            GlassText(last, GlassType.Label, maxLines = 1)
        }
    }
}

@Composable
private fun PrimaryButton(card: PcCard, actions: PcScreenActions) {
    val d = card.details
    when (card.powerMode) {
        PowerMode.WAKE -> GlassPill(
            stringResource(R.string.pcs_btn_wake), { actions.primary(card) },
            icon = R.drawable.gl_ic_power, tone = ButtonTone.Ok, large = true,
        )
        PowerMode.PAIR -> GlassPill(
            stringResource(R.string.pcs_btn_pair), { actions.primary(card) },
            icon = R.drawable.gl_ic_link, tone = ButtonTone.Accent, large = true,
        )
        else -> GlassPill(
            stringResource(if (d.runningGameId != 0) R.string.pcs_btn_resume else R.string.pcs_btn_open),
            { actions.primary(card) }, icon = R.drawable.gl_ic_play, tone = ButtonTone.Accent, large = true,
        )
    }
}

@Composable
private fun SleepButton(card: PcCard, actions: PcScreenActions) {
    if (card.powerMode != PowerMode.SLEEP || actions.isDebug(card)) return
    GlassIconButton(
        R.drawable.gl_ic_moon, stringResource(R.string.pcview_menu_sleep_pc), { actions.power(card) },
        size = 52.dp, tone = ButtonTone.Warn,
    )
}

/** The settings of this PC only. */
@Composable
private fun PcSettingsButton(card: PcCard, actions: PcScreenActions) {
    if (actions.isDebug(card)) return
    GlassIconButton(
        R.drawable.gl_ic_sliders, stringResource(R.string.pcs_settings_caption), { actions.openPcSettings(card) }, size = 52.dp,
    )
}

@Composable
private fun MenuButton(card: PcCard, onMenu: () -> Unit) {
    GlassIconButton(
        R.drawable.gl_ic_more_v, stringResource(R.string.pcs_menu_more, card.details.name), onMenu, size = 52.dp,
    )
}

@Composable
private fun CardMenu(card: PcCard, actions: PcScreenActions, close: () -> Unit) {
    val d = card.details
    fun act(a: PcAction) { close(); actions.action(card, a) }
    val offline = d.state == ComputerDetails.State.OFFLINE || d.state == ComputerDetails.State.UNKNOWN
    GlassMenu(Modifier.width(MenuWidth)) {
        GlassMenuTitle(d.name + " · " + stringResource(
            when (d.state) {
                ComputerDetails.State.ONLINE -> R.string.pcview_menu_header_online
                ComputerDetails.State.OFFLINE -> R.string.pcview_menu_header_offline
                else -> R.string.pcview_menu_header_unknown
            }
        ))
        if (!offline) {
            if (d.pairState != PairState.PAIRED) {
                GlassMenuItem(stringResource(R.string.pcview_menu_pair_pc_otp), { act(PcAction.PAIR_OTP) }, R.drawable.gl_ic_key)
                GlassMenuItem(stringResource(R.string.pcview_menu_pair_pc), { act(PcAction.PAIR) }, R.drawable.gl_ic_link)
            } else if (d.runningGameId != 0) {
                GlassMenuItem(stringResource(R.string.applist_menu_resume), { act(PcAction.RESUME) }, R.drawable.gl_ic_play)
                GlassMenuItem(stringResource(R.string.pcs_menu_session_end), { act(PcAction.QUIT) }, R.drawable.gl_ic_power, danger = true)
            }
            if (d.nvidiaServer) {
                GlassMenuItem(stringResource(R.string.pcview_menu_eol), { act(PcAction.GAMESTREAM_EOL) }, R.drawable.gl_ic_help)
            } else {
                GlassMenuItem(stringResource(R.string.pcview_menu_open_management_page), { act(PcAction.MANAGEMENT_PAGE) }, R.drawable.gl_ic_globe)
            }
        }
        GlassMenuSeparator()
        // Wake-on-LAN is always offered: a sleeping PC can still look online or be under check
        if (d.macAddress != null) {
            GlassMenuItem(stringResource(R.string.pcview_menu_send_wol), { act(PcAction.WOL) }, R.drawable.gl_ic_power)
        }
        if (!actions.isDebug(card)) {
            GlassMenuItem(stringResource(R.string.pcs_settings_caption), { close(); actions.openPcSettings(card) }, R.drawable.gl_ic_sliders)
        }
        GlassMenuItem(stringResource(R.string.pcview_menu_test_network), { act(PcAction.TEST_NETWORK) }, R.drawable.gl_ic_wifi)
        GlassMenuItem(stringResource(R.string.pcview_menu_details), { act(PcAction.DETAILS) }, R.drawable.gl_ic_info)
        GlassMenuSeparator()
        GlassMenuItem(stringResource(R.string.pcview_menu_delete_pc), { act(PcAction.DELETE) }, R.drawable.gl_ic_trash, danger = true)
    }
}

@Composable
private fun MoreMenu(actions: PcScreenActions, close: () -> Unit) {
    GlassMenu(Modifier.width(300.dp)) {
        GlassMenuItem(stringResource(R.string.topbar_preset), { close(); actions.openPresets() }, R.drawable.gl_ic_sliders)
        GlassMenuItem(stringResource(R.string.update_check), { close(); actions.updateCheck() }, R.drawable.gl_ic_refresh)
        if (actions.hasHelp()) {
            GlassMenuItem(stringResource(R.string.help), { close(); actions.help() }, R.drawable.gl_ic_help)
        }
        GlassMenuSeparator()
        GlassMenuItem(stringResource(R.string.report_bug), { close(); actions.reportBug() }, R.drawable.gl_ic_bug)
    }
}

/** No PC yet: after a few seconds of searching, say how to get one. */
@Composable
private fun EmptyState(actions: PcScreenActions, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(6000); show = true }
    AnimatedVisibility(show, modifier, enter = fadeIn(), exit = fadeOut()) {
        Column(
            Modifier.widthIn(max = 700.dp).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(Modifier.size(120.dp).glass(GlassShapes.Dialog), contentAlignment = Alignment.Center) {
                GlassIcon(R.drawable.gl_ic_monitor, 46.dp)
            }
            GlassText(stringResource(R.string.pcs_empty_title), GlassType.H1, maxLines = 2)
            GlassText(stringResource(R.string.pcs_empty_body), GlassType.Body.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassPill(stringResource(R.string.pcs_empty_add), actions::addPc, icon = R.drawable.gl_ic_plus, tone = ButtonTone.Accent, large = true)
                if (actions.hasHelp()) {
                    GlassPill(stringResource(R.string.pcs_empty_help), actions::help, icon = R.drawable.gl_ic_help, tone = ButtonTone.Glass, large = true)
                }
            }
        }
    }
}

@Composable
private fun SearchingPill() {
    Row(
        Modifier.heightIn(min = 44.dp).glass(GlassShapes.Pill).padding(start = 16.dp, top = 4.dp, end = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spinner()
        GlassText(stringResource(R.string.pcs_searching), GlassType.Label.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal), maxLines = 2)
    }
}

/** Pairing PIN (prototype "페어링 PIN"): four digit tiles and a waiting line. Not dismissable: the pairing call blocks. */
@Composable
private fun PairingCard(info: PairingInfo, actions: PcScreenActions) {
    BackHandler { }
    val context = androidx.compose.ui.platform.LocalContext.current
    GlassScrim({}) {
        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), contentAlignment = Alignment.Center) {
            GlassDialogCard(Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(64.dp).clip(GlassShapes.Row).background(GlassColors.Fill2), contentAlignment = Alignment.Center) {
                        GlassIcon(R.drawable.gl_ic_link, 28.dp)
                    }
                    GlassText(stringResource(R.string.pcs_pair_title, info.name), GlassType.H2.copy(textAlign = TextAlign.Center))
                    GlassText(
                        stringResource(if (info.pin != null) R.string.pcs_pair_body else R.string.pcs_pair_body_otp),
                        GlassType.Body.copy(textAlign = TextAlign.Center),
                    )
                    if (info.pin != null) {
                        LimitTextScale {
                            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                info.pin.forEach { d ->
                                    Box(
                                        Modifier.size(width = 64.dp, height = 80.dp).glass(GlassShapes.Row),
                                        contentAlignment = Alignment.Center,
                                    ) { GlassText(d.toString(), GlassType.H1.copy(fontSize = 36.sp), maxLines = 1) }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Spinner()
                        GlassText(stringResource(R.string.pcs_pair_waiting), GlassType.Small)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (info.pin != null) {
                            GlassPill(stringResource(R.string.pcs_pair_copy_pin), {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = android.content.ClipData.newPlainText("PIN", info.pin)
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    clip.description.extras = android.os.PersistableBundle().apply {
                                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                                    }
                                }
                                cm.setPrimaryClip(clip)
                                android.widget.Toast.makeText(context, R.string.pcs_pair_pin_copied, android.widget.Toast.LENGTH_SHORT).show()
                            }, icon = R.drawable.gl_ic_copy)
                        }
                        GlassPill(stringResource(R.string.pcs_pair_open_web), { actions.openPairingWeb(info.uuid) }, icon = R.drawable.gl_ic_globe)
                    }
                }
            }
        }
    }
}

@Composable
private fun Spinner() {
    val turn by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    Canvas(Modifier.size(16.dp)) {
        val w = 2.dp.toPx()
        drawCircle(Color.White.copy(alpha = 0.25f), style = Stroke(w))
        drawArc(Color.White, turn, 90f, false, style = Stroke(w))
    }
}
