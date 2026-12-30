package com.limelight.ui.apps

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.ui.glass.Appear
import com.limelight.ui.glass.BusyPill
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.GlassCapsule
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassMenu
import com.limelight.ui.glass.GlassAsk
import com.limelight.ui.glass.fade
import com.limelight.ui.glass.question
import com.limelight.ui.glass.GlassMenuItem
import com.limelight.ui.glass.GlassMenuSeparator
import com.limelight.ui.glass.GlassMenuTitle
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassPopup
import com.limelight.ui.glass.GlassRadio
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.LimitTextScale
import com.limelight.ui.glass.ListEdges
import com.limelight.ui.glass.LocalGlassOverlay
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.DalbitTopBar
import com.limelight.ui.glass.EdgeLook
import com.limelight.ui.glass.PopupButton
import com.limelight.ui.glass.PopupLook
import com.limelight.ui.glass.clipInScaled
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.hovers
import com.limelight.ui.glass.liquid.LocalPressSwell
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.rememberCardPress
import com.limelight.ui.glass.pressable
import com.limelight.ui.glass.rememberDalbitStatus
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.ProvideGlassBackdrop
import com.limelight.ui.glass.QuickSpring
import com.limelight.ui.glass.focusRing
import com.limelight.ui.glass.FocusScrollInsets
import com.limelight.ui.glass.glass
import com.limelight.ui.glass.inner
import com.limelight.ui.glass.melt
import com.limelight.ui.glass.scrollEdgeFade
import com.limelight.ui.glass.withoutKeyboard
import com.limelight.ui.settings.SettingsOver
import com.limelight.ui.settings.UnderSettings
import com.limelight.ui.settings.WithSettings

/*
 * The app list (prototype "앱 목록", "숨긴 앱 보기", "앱 세부정보"): the selected app's cover art as
 * a grey blurred wallpaper, one row of cards (several in an upright window), a first tap to select and a second to start or
 * continue, a card menu on ⋮ or a long press, and the next connection's preset in the header.
 */

/** Shows the app list as the activity's content, drawn under the system bars. */
fun showAppScreen(activity: ComponentActivity, model: AppListModel, actions: AppScreenActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    val settings = SettingsOver.on(activity).also { it.under = activity as? UnderSettings }
    activity.setContent { WithSettings(activity, settings, sharedWallpaper = true) { AppScreen(model, actions) } }
}

private val CardShape = RoundedRectangle(32.dp)
private val CardWidth = 208.dp
private val CardHeight = 296.dp
/** Width by height; a smaller card keeps it. */
internal val CardAspect = CardWidth / CardHeight
/** The buttons on a card: from its edges, and how high. [VerbWidth] is about as wide as "Start" is. */
private val ButtonGap = 10.dp
private val ButtonHeight = 44.dp
private val VerbWidth = 90.dp
/** Space around a card inside its item: an item is cut to its own size while it fades in, and the selected card is 4% larger. */
private val CardRoom = 8.dp
private val RowHeight = 340.dp
/** A window that cannot hold the cards and the text of [SelectedInfo] under them (a phone): the cards get smaller and the text one line. */
private val LowWindow = 576.dp
private val InfoLine = 44.dp
/** Of [SelectedInfo] with a name of two lines. */
private val InfoHeight = 168.dp
private val MenuWidth = 350.dp
private val FadeStart = 32.dp
private val FadeEnd = 64.dp
/** Past the fade, with room for the selected card, which is drawn 4% larger. */
private val RowStart = FadeStart + 8.dp
private val RowEnd = FadeEnd + 8.dp

/** An upright window: from its top to the first card, as over the one row, and between the cards (user's pick, 2026-12-28). */
private val GridTop = 132.dp
private val GridGapX = 32.dp
private val GridGapY = 28.dp
/** At least beside the cards. */
private val GridSide = 40.dp
/** What the text of the selected app takes of the window under the grid, beside its own height. */
private val InfoAround = 80.dp
/** How far below the top of that the last of the cards behind it is gone. */
private val InfoFade = 52.dp

/** One row of cards. [low]: they are [shrink] as large, and the text under them is one line. */
internal class AppRow(val top: Dp, val low: Boolean, val shrink: Float)

/** For a window with [height] between the system's bars. An upright one that is too low for [appGrid] has it, too. */
internal fun appRow(height: Dp): AppRow {
    val low = height < LowWindow
    val top = if (low) 104.dp else 116.dp
    return AppRow(top, low, if (low) ((height - top - 16.dp - InfoLine) / CardHeight).coerceIn(0.6f, 1f) else 1f)
}

/**
 * Rows of [columns] cards that scroll up and down. [left] is where the first column begins, and the text of the selected app with it.
 * That is at [infoTop], right under the cards, or stays at the bottom of the window when that is null: then the cards go on behind it.
 */
internal class AppGrid(val columns: Int, val left: Dp, val infoTop: Dp?)

/** For a window with [width] by [height] between the system's bars, or null: that has one row. [infoRoom] is what the text needs at the bottom. */
internal fun appGrid(upright: Boolean, width: Dp, height: Dp, apps: Int, infoRoom: Dp): AppGrid? {
    if (!upright || height < GridTop + CardHeight + infoRoom) return null
    val columns = ((width - GridSide * 2 + GridGapX) / (CardWidth + GridGapX)).toInt().coerceAtLeast(1)
    val end = GridTop + (CardHeight + GridGapY) * ((apps + columns - 1) / columns) - GridGapY
    return AppGrid(columns, ((width - (CardWidth + GridGapX) * columns + GridGapX) / 2).coerceAtLeast(0.dp), (end + 34.dp).takeIf { end + infoRoom <= height })
}

/** What ⋮ of a card turns into: its menu, or an [ask] before [action]. */
private data class CardPage(
    val card: AppCard, val action: AppAction? = null, val ask: AppAsk? = null,
    /** What has been said yes to. */
    val yes: List<AppAsk> = emptyList(),
)

@Composable
fun AppScreen(model: AppListModel, actions: AppScreenActions) {
    val visible = model.visible
    val selected = visible.firstOrNull { it.app.appId == model.selectedId } ?: visible.firstOrNull()
    var page by remember { mutableStateOf<CardPage?>(null) }
    var chipOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var detailsFor by remember { mutableStateOf<AppCard?>(null) }
    val menus = remember { HashMap<Int, PopupButton>() }
    val chipButton = remember { PopupButton() }
    val moreButton = remember { PopupButton() }

    LaunchedEffect(model.launchingId) {
        if (model.launchingId != -1) {
            kotlinx.coroutines.delay(4000)
            model.launchingId = -1
        }
    }

    fun openMenu(card: AppCard) {
        model.selectedId = card.app.appId
        page = CardPage(card)
    }

    /** Does it, or asks the next thing there is to ask. Things may have changed since the last answer. */
    fun act(card: AppCard, action: AppAction, yes: List<AppAsk> = emptyList()) {
        val ask = actions.asks(card, action).firstOrNull { it !in yes }
        page = ask?.let { CardPage(card, action, it, yes) }
        if (ask != null) return
        if (action == AppAction.START || action == AppAction.RESUME) model.launchingId = card.app.appId
        actions.action(card, action)
    }

    fun launch(card: AppCard) = act(card, if (model.runningId == card.app.appId) AppAction.RESUME else AppAction.START)

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val bars = withoutKeyboard().asPaddingValues()
            val direction = LocalLayoutDirection.current
            val start = bars.calculateStartPadding(direction)
            val end = bars.calculateEndPadding(direction)
            val room = maxHeight - bars.calculateTopPadding() - bars.calculateBottomPadding()
            val infoRoom = InfoHeight * LocalDensity.current.fontScale + InfoAround
            val grid = appGrid(maxHeight > maxWidth, maxWidth - start - end, room, visible.size, infoRoom)
            val row = appRow(room)
            val low = grid == null && row.low

            @Composable
            fun Card(card: AppCard, modifier: Modifier = Modifier) {
                val isSel = card === selected
                // The text of a smaller card has no room to grow; the name is under the cards as well
                LimitTextScale(if (low) 1f else Float.MAX_VALUE) {
                    AppCardView(
                        card = card,
                        size = DpSize(CardWidth, CardHeight) * if (grid == null) row.shrink else 1f,
                        selected = isSel,
                        showVerb = isSel && page == null,
                        running = model.runningId,
                        onTap = {
                            if (!isSel) model.selectedId = card.app.appId
                            else if (model.runningId != 0 && model.runningId != card.app.appId) openMenu(card)
                            else launch(card)
                        },
                        onMenu = { openMenu(card) }, menu = menus.getOrPut(card.app.appId, ::PopupButton),
                        modifier = modifier,
                    )
                }
            }

            // The grid fills the window behind the top bar and the text: the arrow keys do not see them as above or below it (as in PcScreen.kt)
            val list = remember { FocusRequester() }
            val header = remember { FocusRequester() }
            val banner = remember { FocusRequester() }
            if (grid != null) {
                val scroll = rememberLazyGridState()
                FocusScrollInsets(GridTop + 8.dp + bars.calculateTopPadding(), infoRoom + bars.calculateBottomPadding()) {
                    LazyVerticalGrid(
                        AppColumns(grid.columns),
                        Modifier.fillMaxSize().focusRequester(list).notTouchedBelow(infoRoom - InfoFade + bars.calculateBottomPadding()),
                        state = scroll,
                        contentPadding = PaddingValues(
                            start = start, end = end,
                            top = GridTop - CardRoom + bars.calculateTopPadding(), bottom = infoRoom - CardRoom + bars.calculateBottomPadding(),
                        ),
                        horizontalArrangement = Arrangement.spacedBy(GridGapX - CardRoom * 2, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(GridGapY - CardRoom * 2),
                    ) {
                        itemsIndexed(visible, key = { _, it -> it.app.appId }) { i, card ->
                            Box(Modifier.animateItem().padding(CardRoom)) {
                                Card(card, Modifier.focusProperties {
                                    if (i < grid.columns) up = header
                                    if (model.showHidden && i / grid.columns == visible.lastIndex / grid.columns) down = banner
                                })
                            }
                        }
                    }
                }
                ListEdges(
                    scroll, EdgeLook.Bar.after(bars.calculateTopPadding()),
                    EdgeLook.text(infoRoom - InfoFade, infoRoom + 14.dp).after(bars.calculateBottomPadding()),
                )
            }
            Box(Modifier.fillMaxSize().windowInsetsPadding(withoutKeyboard())) {
                if (grid == null) FocusScrollInsets(RowStart, RowEnd) {
                    LazyRow(
                        modifier = Modifier
                            .offset(y = row.top)
                            .fillMaxWidth()
                            .height(RowHeight - CardHeight * (1f - row.shrink))
                            .edgeFade(FadeStart, FadeEnd),
                        contentPadding = PaddingValues(start = RowStart - CardRoom, end = RowEnd - CardRoom, top = 16.dp - CardRoom, bottom = 16.dp - CardRoom),
                        horizontalArrangement = Arrangement.spacedBy(24.dp - CardRoom * 2),
                    ) {
                        items(visible, key = { it.app.appId }) { card ->
                            Box(Modifier.animateItem().padding(CardRoom)) { Card(card) }
                        }
                    }
                }

                val status = rememberDalbitStatus(actions.pcUuid())
                DalbitTopBar(
                    status = status,
                    title = model.pcName,
                    onBack = actions::back,
                    backLabel = stringResource(R.string.applist_back),
                    below = list.takeIf { grid != null && visible.isNotEmpty() },
                ) {
                    HeaderActions(model, actions, chipButton, moreButton, onChip = { chipOpen = true }, onMore = { moreOpen = true }, Modifier.focusRequester(header))
                }

                // The menu of a card opens over it
                val told = selected.takeIf { page == null && !model.showHidden }
                // It goes away where it was: with the hidden apps there are more rows at once
                val place = remember { arrayOf(grid) }
                if (told != null) place[0] = grid
                val under = place[0]?.infoTop
                Appear(told, Modifier.align(if (under != null) Alignment.TopStart else Alignment.BottomStart)) {
                    SelectedInfo(
                        it, model, actions, low,
                        if (under != null) Modifier.padding(start = place[0]!!.left, end = GridSide, top = under)
                        else Modifier.padding(start = place[0]?.left ?: 40.dp, end = 40.dp, bottom = if (low) 10.dp else 40.dp),
                        hangs = under != null,
                    )
                }
                Appear(
                    model.hiddenCount.takeIf { model.showHidden },
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 4.dp else 32.dp), rise = 8.dp,
                ) {
                    HiddenBanner(it, if (grid != null) Modifier.focusRequester(banner).focusProperties { up = list } else Modifier) { model.showHidden = false }
                }
                // Which of the two it says is settled when it starts: the app is running before the mark is gone
                val launching = remember(model.launchingId) {
                    model.apps.firstOrNull { it.app.appId == model.launchingId }?.let { it to (it.app.appId == model.runningId) }
                }
                // One of the notices: it would be under them, or they under it
                val overlay = LocalGlassOverlay.current
                val busy = launching?.let { (card, resuming) -> stringResource(if (resuming) R.string.applist_resuming else R.string.applist_launching, card.name) }
                SideEffect { overlay?.busy = busy }
                Appear(Unit.takeIf { model.loading }, Modifier.align(Alignment.Center)) { BusyPill(stringResource(R.string.applist_refresh_msg)) }
            }

            val cancel = remember { FocusRequester() }
            GlassPopup(
                page, { page = null }, { if (it.ask == null) PopupLook.Menu else PopupLook.Ask }, { menus[it.card.app.appId] },
                first = { cancel.takeIf { _ -> it.ask != null } },
            ) { shown ->
                val card = shown.card
                if (shown.ask == null) CardMenu(card, model, actions, act = { act(card, it) }) { page = null; detailsFor = card }
                else CardAsk(shown.ask, cancel, { page = null }) { act(card, shown.action!!, shown.yes + shown.ask) }
            }
            GlassPopup(Unit.takeIf { chipOpen }, { chipOpen = false }, { PopupLook.Menu }, { chipButton }) {
                ChipMenu(model, actions) { chipOpen = false }
            }
            GlassPopup(Unit.takeIf { moreOpen }, { moreOpen = false }, { PopupLook.Menu }, { moreButton }) {
                MoreMenu(model, actions) { moreOpen = false }
            }
            GlassPopup(detailsFor, { detailsFor = null }) { card ->
                DetailsDialog(card, model, { launch(card) }, { act(card, AppAction.APP_SETTINGS) }) { detailsFor = null }
            }
        }
    }
}

/** [count] columns, each as wide as a card with the room around it. */
private class AppColumns(private val count: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int) =
        List(count) { CardWidth.roundToPx() + CardRoom.roundToPx() * 2 }

    override fun equals(other: Any?) = other is AppColumns && other.count == count
    override fun hashCode() = count
}

/** What lies in the lowest [height] cannot be tapped, only scrolled: a list goes on there without being seen. */
private fun Modifier.notTouchedBelow(height: Dp) = pointerInput(height) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.y > size.height - height.toPx()) down.consume()
    }
}

/** The selected app's cover art, grey and blurred, fading into the next one over 1.1 s. */
/** Fades the row out at its ends (prototype: a mask, 32 px at the start and 64 px at the end). */
private fun Modifier.edgeFade(start: Dp, end: Dp): Modifier =
    this.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val w = size.width
        if (w <= 0f) return@drawWithContent
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent, (start.toPx() / w) to Color.Black,
                (1f - end.toPx() / w) to Color.Black, 1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun AppCardView(
    card: AppCard,
    size: DpSize,
    selected: Boolean,
    showVerb: Boolean,
    running: Int,
    onTap: () -> Unit,
    onMenu: () -> Unit,
    menu: PopupButton,
    modifier: Modifier = Modifier,
) {
    val press = rememberCardPress()
    val scale by animateFloatAsState(
        if (selected) 1.04f else 1f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "card",
    )
    val isRunning = running == card.app.appId
    // With keys the white outline means focus only. The selected card still has its size, shadow and start button.
    val byKeys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val backdrop = rememberLayerBackdrop()
    val label = if (selected) stringResource(if (isRunning) R.string.applist_card_resume else R.string.applist_card_start, card.name)
    else stringResource(R.string.applist_card_select, card.name)
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                press.layer(this)
                scaleX *= scale; scaleY *= scale
            }
            // Not the alpha of the layer above: that would cut off the shadow
            .then(if (card.hidden) Modifier.fade { 0.55f } else Modifier)
            .shadow(if (selected) 24.dp else 10.dp, CardShape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.55f), clip = false)
            .clipInScaled(CardShape)
            .then(if (selected && !byKeys) Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), CardShape) else Modifier)
            .semantics { contentDescription = label }
            .focusRing(CardShape)
            .combinedClickable(press.source, indication = null, onLongClick = onMenu, onClick = onTap)
            .hovers(press.light::hover),
    ) {
        // The cover art is recorded once, so the glass on the card samples it. The light of a press is not in it: the buttons
        // would take the cover for a brighter one.
        Box(Modifier.fillMaxSize().then(press.light.over()).layerBackdrop(backdrop)) {
            val art = card.art
            if (art != null) {
                Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Placeholder(card.name)
            }
        }
        // The card ends beside them
        CompositionLocalProvider(LocalPressSwell provides PressFeel.beside(ButtonGap)) { ProvideGlassBackdrop(backdrop) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isRunning) Chip(stringResource(R.string.applist_badge_running), dot = GlassColors.Ok)
                if (!card.hidden && card.custom > 0) Chip(stringResource(R.string.applist_badge_custom, card.custom), icon = R.drawable.gl_ic_sliders)
                if (card.hidden) Chip(stringResource(R.string.applist_badge_hidden), icon = R.drawable.gl_ic_eye_off)
            }
            Appear(Unit.takeIf { showVerb }, Modifier.align(Alignment.BottomStart).padding(ButtonGap)) {
                GlassPill(
                    stringResource(if (isRunning) R.string.applist_verb_resume else R.string.applist_verb_start),
                    onTap, icon = R.drawable.gl_ic_play, tone = ButtonTone.Glass, adaptive = true,
                    light = card.lightAt(size, 0.dp, VerbWidth),
                )
            }
            GlassIconButton(
                R.drawable.gl_ic_more_v, stringResource(R.string.applist_card_menu, card.name), onMenu,
                Modifier.align(Alignment.BottomEnd).padding(ButtonGap), size = ButtonHeight, adaptive = true, menu = menu,
                light = card.lightAt(size, size.width - ButtonHeight - ButtonGap * 2, ButtonHeight),
            )
        } }
    }
}

/** How bright the cover is under a button at the bottom of the card, [ButtonGap] beside [start]; null without a cover. */
private fun AppCard.lightAt(size: DpSize, start: Dp, width: Dp): Float? = light?.mean(
    (start + ButtonGap) / size.width, 1f - (ButtonHeight + ButtonGap) / size.height,
    (start + ButtonGap + width) / size.width, 1f - ButtonGap / size.height,
)

/** A card without cover art: the app's name on a dark tile. */
@Composable
private fun Placeholder(name: String) {
    // Large text would run under the buttons at the bottom: it has the room above them, and that of the icon
    val large = LocalDensity.current.fontScale > 1.3f
    Column(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF3A3A40), Color(0xFF202024)), center = Offset(150f, 120f), radius = 700f))
            .padding(bottom = if (large) ButtonHeight + ButtonGap else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        if (!large) GlassIcon(R.drawable.gl_ic_gamepad, 56.dp, Color.White.copy(alpha = 0.92f))
        GlassText(
            name.uppercase(), GlassType.H3.copy(fontSize = 17.sp, letterSpacing = 2.sp),
            Modifier.padding(horizontal = 16.dp), color = Color.White.copy(alpha = 0.92f), maxLines = if (large) 3 else 2,
        )
    }
}

/** A status chip on a card: running, settings changed, hidden. Dark glass, so it reads on any art. */
@Composable
private fun Chip(text: String, dot: Color? = null, icon: Int? = null) {
    Row(
        Modifier.heightIn(min = 28.dp).glass(GlassShapes.Pill, fill = Color.Black.copy(alpha = 0.30f)).padding(start = 10.dp, top = 2.dp, end = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        if (icon != null) GlassIcon(icon, 16.dp)
        GlassText(text, GlassType.Cap.copy(fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1)
    }
}

@Composable
private fun HeaderActions(
    model: AppListModel, actions: AppScreenActions, chipButton: PopupButton, moreButton: PopupButton, onChip: () -> Unit, onMore: () -> Unit,
    modifier: Modifier,
) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    // Each on its own: a capsule around them would look like tabs to switch between (user, 2026-12-24)
    val chip = model.chip
    if (chip != null) GlassCapsule(onChip, stringResource(R.string.applist_chip_desc), end = 14.dp, menu = chipButton) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(Color(chip.dotColor)))
        GlassText(chipLabel(chip), GlassType.Label, maxLines = 1)
        GlassIcon(R.drawable.gl_ic_chev_down, 16.dp, GlassColors.T2)
    }
    GlassIconButton(R.drawable.gl_ic_gear, stringResource(R.string.applist_settings), actions::openSettings)
    GlassIconButton(R.drawable.gl_ic_more_h, stringResource(R.string.applist_more), onMore, menu = moreButton)
}

private fun chipLabel(chip: NetworkChip): String {
    val preset = chip.presets.firstOrNull { it.uuid == chip.selected }
    return if (chip.presetsOff || preset == null) chip.networkName else "${chip.networkName} · ${preset.name}"
}

@Composable
private fun SelectedInfo(
    card: AppCard, model: AppListModel, actions: AppScreenActions, oneLine: Boolean, modifier: Modifier,
    /** It is under something, and not at the bottom of the window. */
    hangs: Boolean,
) {
    val isRunning = model.runningId == card.app.appId
    val other = model.runningId != 0 && !isRunning
    val virtual = remember(card.app.appId, model.runningId, model.epoch) { actions.usesVirtualDisplay(card) }
    val sub = stringResource(when {
        isRunning -> R.string.applist_sub_running
        virtual -> R.string.applist_sub_vdisplay
        else -> R.string.applist_sub_primary
    })
    val hint = stringResource(when {
        isRunning -> R.string.applist_hint_resume
        other -> R.string.applist_hint_other
        else -> R.string.applist_hint_start
    })
    val says = Triple(card.app.appId, sub, hint)
    if (oneLine) {
        LimitTextScale {
            Box(modifier.fillMaxWidth().melt(says, spring = QuickSpring)) { key(says) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassText(card.name, GlassType.Row.copy(fontWeight = FontWeight.Bold), Modifier.weight(1f, fill = false), maxLines = 1)
                    GlassText(sub, GlassType.Small, maxLines = 1)
                }
            } }
        }
        return
    }
    // One height for all names: it stands on its lower edge, and what goes away would jump with the upper one. Unless it [hangs]
    Box(
        modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(min = InfoHeight * LocalDensity.current.fontScale).melt(says, spring = QuickSpring),
        contentAlignment = if (hangs) Alignment.TopStart else Alignment.BottomStart,
    ) { key(says) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassText(card.name, GlassType.H1.copy(fontSize = 36.sp, letterSpacing = (-0.5).sp), maxLines = 2)
            GlassText(sub, GlassType.Body)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassIcon(R.drawable.gl_ic_play, 16.dp, GlassColors.T3)
                GlassText(hint, GlassType.Small)
            }
        }
    } }
}

@Composable
private fun HiddenBanner(count: Int, button: Modifier, onHide: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).glass(GlassShapes.Pill).padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassIcon(R.drawable.gl_ic_eye, 18.dp)
        GlassText(
            stringResource(R.string.applist_hidden_banner, count), GlassType.Label.copy(fontSize = 14.sp),
            Modifier.weight(1f, fill = false), maxLines = 2,
        )
        Box(
            button.heightIn(min = 32.dp).pressable(onHide).background(Color.White.copy(alpha = 0.14f), GlassShapes.Pill)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { GlassText(stringResource(R.string.applist_hidden_banner_hide), GlassType.Label.copy(fontSize = 13.sp)) }
    }
}

@Composable
private fun CardAsk(ask: AppAsk, cancel: FocusRequester, onNo: () -> Unit, onYes: () -> Unit) {
    val asked = when (ask) {
        AppAsk.NO_VIRTUAL_DISPLAY -> question(stringResource(R.string.vdisplay_not_supported))
        AppAsk.VIRTUAL_DISPLAY_NOT_READY -> question(stringResource(R.string.vdisplay_not_ready))
        AppAsk.QUIT -> question(stringResource(R.string.applist_quit_confirmation))
        AppAsk.EXPORT -> question(stringResource(R.string.message_export_sunshine_launcher_file), stringResource(R.string.title_export_sunshine_launcher_file))
    }
    val ends = ask == AppAsk.QUIT
    GlassAsk(
        asked, stringResource(if (ends) R.string.action_quit else R.string.proceed), onYes, onNo, cancel,
        if (ends) ButtonTone.Danger else ButtonTone.Accent,
    )
}

@Composable
private fun CardMenu(card: AppCard, model: AppListModel, actions: AppScreenActions, act: (AppAction) -> Unit, onDetails: () -> Unit) {
    val running = model.runningId
    val id = card.app.appId
    val virtual = remember(id) { actions.usesVirtualDisplay(card) }
    GlassMenu(Modifier.width(MenuWidth)) {
        GlassMenuTitle(card.name)
        when (running) {
            0 -> {
                GlassMenuItem(stringResource(R.string.applist_menu_start), { act(AppAction.START) }, R.drawable.gl_ic_play)
                GlassMenuItem(
                    stringResource(if (virtual) R.string.applist_menu_start_primarydisplay else R.string.applist_menu_start_vdisplay),
                    { act(AppAction.START_OTHER_DISPLAY) }, R.drawable.gl_ic_display2,
                )
            }
            id -> GlassMenuItem(stringResource(R.string.applist_menu_resume), { act(AppAction.RESUME) }, R.drawable.gl_ic_play)
            else -> {
                GlassMenuItem(stringResource(R.string.applist_menu_quit_and_start), { act(AppAction.QUIT_AND_START) }, R.drawable.gl_ic_play)
                GlassMenuItem(
                    stringResource(if (virtual) R.string.applist_menu_quit_and_start_primarydisplay else R.string.applist_menu_quit_and_start_vdisplay),
                    { act(AppAction.QUIT_AND_START_OTHER_DISPLAY) }, R.drawable.gl_ic_display2,
                )
            }
        }
        GlassMenuSeparator()
        GlassMenuItem(
            stringResource(R.string.applist_menu_app_settings), { act(AppAction.APP_SETTINGS) }, R.drawable.gl_ic_sliders,
            end = customLabel(card),
        )
        GlassMenuItem(stringResource(R.string.applist_menu_details), onDetails, R.drawable.gl_ic_info)
        if (card.artBitmap != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            GlassMenuItem(stringResource(R.string.applist_menu_scut), { act(AppAction.SHORTCUT) }, R.drawable.gl_ic_pin)
        }
        GlassMenuItem(stringResource(R.string.applist_menu_export_launcher), { act(AppAction.EXPORT_LAUNCHER) }, R.drawable.gl_ic_download)
        if (running != id || card.hidden) {
            GlassMenuItem(
                stringResource(if (card.hidden) R.string.applist_menu_unhide else R.string.applist_menu_hide),
                { act(AppAction.TOGGLE_HIDDEN) }, if (card.hidden) R.drawable.gl_ic_eye else R.drawable.gl_ic_eye_off,
            )
        }
        // What cannot be undone comes last, away from what goes on with the session
        if (running == id) {
            GlassMenuSeparator()
            GlassMenuItem(stringResource(R.string.applist_menu_quit), { act(AppAction.QUIT) }, R.drawable.gl_ic_power, danger = true)
        }
    }
}

@Composable
private fun customLabel(card: AppCard): String =
    if (card.custom > 0) stringResource(R.string.applist_custom_count, card.custom) else stringResource(R.string.applist_custom_none)

@Composable
private fun ChipMenu(model: AppListModel, actions: AppScreenActions, close: () -> Unit) {
    val chip = model.chip ?: return
    GlassMenu(Modifier.width(340.dp)) {
        Row(
            Modifier.padding(start = 18.dp, top = 10.dp, end = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(chip.dotColor)))
            GlassText(
                stringResource(R.string.applist_chip_title, chip.networkName),
                GlassType.Small.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.7f),
            )
        }
        when {
            chip.presetsOff -> MenuNote(stringResource(R.string.applist_chip_off))
            chip.presets.isEmpty() -> MenuNote(stringResource(R.string.applist_chip_none))
            else -> chip.presets.forEach { p ->
                val on = p.uuid == chip.selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .pressable({ close(); actions.chooseNextPreset(p.uuid) }, role = Role.RadioButton, shape = GlassShapes.MenuItem)
                        .semantics { this.selected = on }
                        .clip(GlassShapes.MenuItem)
                        .background(if (on) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    GlassRadio(on)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        GlassText(if (p.isDefault) "${p.name} ★" else p.name, GlassType.Row.copy(fontWeight = FontWeight.Normal), maxLines = 2)
                        GlassText(p.summary, GlassType.Cap, maxLines = 2)
                    }
                }
            }
        }
        GlassMenuSeparator()
        GlassMenuItem(stringResource(R.string.applist_chip_edit), { close(); actions.editPresets() }, R.drawable.gl_ic_sliders)
    }
}

@Composable
private fun MenuNote(text: String) {
    GlassText(text, GlassType.Small, Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
}

@Composable
private fun MoreMenu(model: AppListModel, actions: AppScreenActions, close: () -> Unit) {
    GlassMenu(Modifier.width(300.dp)) {
        if (model.hiddenCount > 0 || model.showHidden) {
            GlassMenuItem(
                stringResource(if (model.showHidden) R.string.applist_hide_hidden else R.string.applist_show_hidden),
                { close(); model.showHidden = !model.showHidden },
                if (model.showHidden) R.drawable.gl_ic_eye_off else R.drawable.gl_ic_eye,
                end = stringResource(R.string.applist_hidden_count, model.hiddenCount),
            )
        }
        GlassMenuItem(stringResource(R.string.applist_more_refresh), { close(); actions.refresh() }, R.drawable.gl_ic_refresh)
        GlassMenuItem(stringResource(R.string.pcview_menu_details), { close(); actions.pcDetails() }, R.drawable.gl_ic_info)
    }
}

@Composable
private fun DetailsDialog(card: AppCard, model: AppListModel, onLaunch: () -> Unit, onSettings: () -> Unit, close: () -> Unit) {
    val isRunning = model.runningId == card.app.appId
    GlassDialogCard(
        Modifier
            .widthIn(max = 700.dp)
            .padding(horizontal = 24.dp),
    ) {
        val scroll = rememberScrollState()
        Row(Modifier.scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(Modifier.width(168.dp).height(240.dp).clip(GlassShapes.Dialog.inner(GlassShapes.DialogInset))) {
                val art = card.art
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Placeholder(card.name)
            }
            // The buttons sit at the picture's lower edge, or below the text when that is longer
            Column(Modifier.weight(1f).heightIn(min = 240.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassText(card.name, GlassType.H2, Modifier.weight(1f), maxLines = 2)
                        if (isRunning) Chip(stringResource(R.string.applist_badge_running), dot = GlassColors.Ok)
                    }
                    Column(
                        Modifier.fillMaxWidth().clip(GlassShapes.Card).background(GlassColors.Fill).padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        DetailLine(stringResource(R.string.applist_details_hdr),
                            stringResource(if (card.app.isHdrSupported) R.string.applist_details_hdr_yes else R.string.applist_details_hdr_no), true)
                        DetailLine(stringResource(R.string.applist_details_app_id), card.app.appUUID?.takeIf { it.isNotEmpty() } ?: card.app.appId.toString(), true)
                        DetailLine(stringResource(R.string.applist_details_settings), customLabel(card), false)
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassPill(
                            stringResource(if (isRunning) R.string.applist_menu_resume else R.string.applist_menu_start),
                            { close(); onLaunch() },
                            icon = R.drawable.gl_ic_play, tone = ButtonTone.Accent,
                        )
                        GlassPill(
                            stringResource(R.string.applist_details_app_settings),
                            { close(); onSettings() },
                            icon = R.drawable.gl_ic_sliders,
                        )
                    }
                    GlassPill(stringResource(R.string.applist_details_close), close, tone = ButtonTone.Ghost)
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String, line: Boolean) {
    Row(
        Modifier.fillMaxWidth().then(if (line) Modifier.drawWithContent {
            drawContent()
            drawRect(GlassColors.Line, topLeft = Offset(0f, size.height - 1f), size = androidx.compose.ui.geometry.Size(size.width, 1f))
        } else Modifier).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassText(label, GlassType.Small, Modifier.width(120.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)))
        GlassText(value, GlassType.Label.copy(fontWeight = FontWeight.Normal), maxLines = 2)
    }
}
