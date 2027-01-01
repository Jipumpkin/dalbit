package com.limelight.ui.pcs

import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import com.limelight.ui.status.Notice
import com.limelight.ui.glass.GlassDialogCard
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager.PairState
import com.limelight.ui.glass.Appear
import com.limelight.ui.glass.BadgeTone
import com.limelight.ui.glass.BarTextScale
import com.limelight.ui.glass.BusyPill
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.DalbitTopBar
import com.limelight.ui.glass.DotTone
import com.limelight.ui.glass.EdgeLook
import com.limelight.ui.glass.CardInk
import com.limelight.ui.glass.ChangingBadge
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassAsk
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassKind
import com.limelight.ui.glass.GlassMenu
import com.limelight.ui.glass.GlassMenuItem
import com.limelight.ui.glass.GlassMenuSeparator
import com.limelight.ui.glass.GlassMenuTitle
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassPopup
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassSpinner
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.JoinedGroup
import com.limelight.ui.glass.JoinedRow
import com.limelight.ui.glass.LimitTextScale
import com.limelight.ui.glass.ListEdges
import com.limelight.ui.glass.MorphPill
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.PopupButton
import com.limelight.ui.glass.PopupLook
import com.limelight.ui.glass.SideButton
import com.limelight.ui.glass.LocalEagerWarmup
import com.limelight.ui.glass.LocalGlassOverlay
import com.limelight.ui.glass.LocalScreenPlace
import com.limelight.ui.glass.StatusDot
import com.limelight.ui.glass.glass
import com.limelight.ui.glass.inner
import com.limelight.ui.glass.leaving
import com.limelight.ui.glass.melt
import com.limelight.ui.glass.Question
import com.limelight.ui.glass.dragsItem
import com.limelight.ui.glass.question
import com.limelight.ui.glass.rememberCalm
import com.limelight.ui.glass.rememberReorder
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.liquid.InCard
import com.limelight.ui.glass.liquid.LocalPressSwell
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.cardClickable
import com.limelight.ui.glass.liquid.rememberCardPress
import com.limelight.ui.glass.FocusScrollInsets
import com.limelight.ui.glass.quiet
import com.limelight.ui.glass.rememberDalbitStatus
import com.limelight.ui.glass.withoutKeyboard
import com.limelight.ui.intro.IntroOnboardingPopup
import com.limelight.ui.intro.IntroPrefs
import com.limelight.ui.intro.IntroStage
import com.limelight.ui.intro.LaunchSplashState
import com.limelight.ui.intro.decideIntro
import com.limelight.ui.intro.isExistingPairedPc
import com.limelight.ui.settings.ExpectPresets
import com.limelight.ui.settings.SettingsOver
import com.limelight.ui.settings.UnderSettings
import com.limelight.ui.settings.WithSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The PC list (prototype "PC 목록", "PC 검색 중·없음"): a full-width row per PC with its status,
 * the settings changed for it and the last connection, a primary button (continue, pair or wake),
 * a sleep button and a ⋮ menu; a big + for adding a PC, a searching pill and an empty state.
 */

/** Shows the PC list as the activity's content, drawn under the system bars. */
@JvmOverloads
fun showPcScreen(
    activity: ComponentActivity,
    model: PcListModel,
    actions: PcScreenActions,
    freshLaunch: Boolean = true,
    skipAutoOnboarding: Boolean = false,
    launchSplash: LaunchSplashState? = null,
    setupWindow: Boolean = false,
) {
    if (setupWindow) {
        activity.enableEdgeToEdge()
        hideSystemStatusBar(activity)
    }
    val settings = SettingsOver.on(activity).also { it.under = actions as? UnderSettings }
    activity.setContent {
        WithSettings(
            activity,
            settings,
            sharedWallpaper = true,
            waitBeforeWarm = { waitInitialPoll(model) },
            launchSplash = launchSplash,
        ) {
            PcScreen(model, actions, freshLaunch, skipAutoOnboarding, launchSplash)
        }
    }
}

/**
 * Gives saved PCs a brief capped window on cold start to finish their first LAN poll before hidden pre-warming
 * begins, so the Wake → Open/Sleep split animation can acquire its motion lease without being stalled. Capped so
 * an offline PC (which stays UNKNOWN for ~8-9s) never starves pre-warming.
 */
private suspend fun waitInitialPoll(model: PcListModel) {
    if (model.pcs.isEmpty()) {
        withTimeoutOrNull(250L) { snapshotFlow { model.pcs.isNotEmpty() }.first { it } }
    }
    if (model.pcs.any { it.details.state == ComputerDetails.State.UNKNOWN }) {
        val resolved = withTimeoutOrNull(750L) {
            snapshotFlow { model.pcs.none { it.details.state == ComputerDetails.State.UNKNOWN } }.first { it }
        }
        // Let MorphPill / Ink / Melt commit their SideEffect motion leases before quiet() checks
        if (resolved == true) repeat(2) { withFrameNanos {} }
    }
}

private val RowShape = GlassShapes.Menu
private val RowInsetCompact = 16.dp
/** Wide rows: the icon is 18dp from the start but 24dp from top and bottom; its corner follows the nearer edge. */
private val RowInsetWide = 18.dp
private val MenuWidth = 320.dp
/** Two round buttons and what is between them: the button under them ends where they do. */
private val PairWidth = 52.dp + 8.dp + 52.dp
/** What the top bar and the add button cover of the list. */
private val ListTop = 124.dp
private val ListBottom = 120.dp
/** A row that gets the focus comes out from under the soft edges, not only from under the bar. */
private val EdgeRoom = 16.dp

/** How a card is laid out: all in one line, in two with the buttons in two lines at the end (user, 2026-12-28), or one thing under the other. */
internal enum class PcLayout { Line, Two, Stack }

/** For a window of this size. Only an upright one gets the two lines: on its side a tablet keeps the one line. [largeText] needs the wider columns sooner. */
internal fun pcLayout(width: Dp, height: Dp, largeText: Boolean): PcLayout = when {
    width < if (largeText) 1008.dp else 720.dp -> PcLayout.Stack
    height > width -> PcLayout.Two
    else -> PcLayout.Line
}

/** What a [button] of a card turns into: its menu, or the question before what is to be done to the PC. */
private data class CardPage(val card: PcCard, val button: PopupButton, val ask: PcAction? = null)

/** The buttons of a card that do. */
private class CardButtons {
    val menu = PopupButton()
    val power = PopupButton()
    val side = PopupButton()
}

@Composable
fun PcScreen(
    model: PcListModel,
    actions: PcScreenActions,
    freshLaunch: Boolean = true,
    skipAutoOnboarding: Boolean = false,
    launchSplash: LaunchSplashState? = null,
) {
    val context = LocalContext.current
    val settingsOver = LocalActivity.current?.let(SettingsOver::of)
    val pairedCheck = remember { CompletableDeferred<Boolean>() }
    var introStage by remember { mutableStateOf(IntroStage.NONE) }
    LaunchedEffect(Unit) {
        val done = IntroPrefs.isOnboardingDone(context)
        val dbPaired = if (!done && freshLaunch && !skipAutoOnboarding) {
            withContext(Dispatchers.IO) { IntroPrefs.hasPairedPc(context) }
        } else {
            done
        }
        if (!done && dbPaired) {
            IntroPrefs.markOnboardingDone(context)
        }
        pairedCheck.complete(dbPaired)
        if (launchSplash != null) {
            snapshotFlow { launchSplash.revealed }.first { it }
        }
        val memoryPaired = model.pcs.any { isExistingPairedPc(it.details, actions.isDebug(it)) }
        val hasPaired = dbPaired || memoryPaired
        if (!done && !dbPaired && memoryPaired) {
            IntroPrefs.markOnboardingDone(context)
        }
        val next = decideIntro(
            isFreshLaunch = freshLaunch,
            alreadyShownThisProcess = true,
            restoringSettings = settingsOver?.restored == true,
            onboardingDone = done,
            hasPairedPc = hasPaired,
            skipAutoOnboarding = skipAutoOnboarding,
        )
        if (next.showOnboarding && introStage == IntroStage.NONE) {
            introStage = IntroStage.ONBOARDING
        }
    }

    var page by remember { mutableStateOf<CardPage?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    val more = remember { PopupButton() }
    val buttons = remember { HashMap<String, CardButtons>() }
    // The list fills the screen behind the top bar and the add button, so the arrow keys do not see it as above or
    // below them and skip it. Those buttons name it instead; it hands the focus to its nearest row. The first and
    // last rows name the buttons, which a short window puts over the rows.
    val list = remember { FocusRequester() }
    val header = remember { FocusRequester() }
    val add = remember { FocusRequester() }
    val toList = if (model.pcs.isNotEmpty()) list else FocusRequester.Default

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val layout = pcLayout(maxWidth, maxHeight, LocalDensity.current.fontScale > BarTextScale)
            // The name keeps one width so the columns line up; a small window has less to give it
            val nameWidth = if (maxWidth < 1000.dp) 180.dp else 300.dp
            val pcs = model.pcs
            val scroll = rememberScrollState()
            val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
            // Without the keyboard of the window to add a PC: the list stays where it is behind it. It goes on under the
            // system's bars: cut off beside them, its rows would end in a line.
            val bars = withoutKeyboard().asPaddingValues()
            val side = LocalLayoutDirection.current
            val above = ListTop + bars.calculateTopPadding()
            val below = ListBottom + bars.calculateBottomPadding()
            val density = LocalDensity.current
            val edgeTopPx = with(density) { (above - 24.dp).coerceAtLeast(0.dp).toPx() }
            val edgeBottomPx = with(density) { (below - 24.dp).coerceAtLeast(0.dp).toPx() }
            val reorder = rememberReorder(
                count = pcs.size,
                scroll = scroll,
                viewport = { viewport[0] },
                edgeTopPx = edgeTopPx,
                edgeBottomPx = edgeBottomPx,
                onDraggingChange = model::setDragging,
            ) { from, to ->
                model.move(from, to)
            }
            DisposableEffect(model) { onDispose { model.setDragging(false) } }
            val anyPopup = page != null || moreOpen || model.adding != null || model.pairing != null || introStage != IntroStage.NONE
            LaunchedEffect(anyPopup) { if (anyPopup) reorder.cancelActive() }

            FocusScrollInsets(above + EdgeRoom, below + EdgeRoom) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .onPlaced { viewport[0] = it }
                        .focusRequester(list)
                        .verticalScroll(scroll)
                        .padding(
                            start = 24.dp + bars.calculateStartPadding(side),
                            end = 24.dp + bars.calculateEndPadding(side),
                            top = above,
                            bottom = below,
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    pcs.forEachIndexed { i, card ->
                        key(card.uuid) {
                            val own = buttons.getOrPut(card.uuid, ::CardButtons)
                            val drags = if (pcs.size > 1) Modifier.dragsItem(reorder, i, afterLongPress = true) else Modifier
                            PcRow(
                                card, layout, nameWidth, actions,
                                onTap = { if (!reorder.wasJustDropped() && actions.tapCard(card)) page = CardPage(card, own.menu) },
                                onMenu = { if (!reorder.isDragging) page = CardPage(card, own.menu) },
                                onPower = { button ->
                                    if (!reorder.isDragging) {
                                        // A tap that was meant for the button before this one asks nothing either
                                        val ask = if (card.powerArmed()) actions.asksPower(card) else null
                                        if (ask != null) page = CardPage(card, button, ask) else actions.power(card)
                                    }
                                },
                                own,
                                drags = drags,
                                modifier = reorder.item(i).focusProperties {
                                    if (i == 0) up = header
                                    if (i == pcs.lastIndex) down = add
                                },
                            )
                        }
                    }
                    if (pcs.size > 1) {
                        GlassText(
                            stringResource(R.string.pcs_reorder_hint),
                            GlassType.Small,
                            Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp),
                            color = GlassColors.T3,
                        )
                    }
                }
            }
            ListEdges(scroll, EdgeLook.Bar.after(bars.calculateTopPadding()), EdgeLook.Button.after(bars.calculateBottomPadding()))
            Box(Modifier.fillMaxSize().windowInsetsPadding(withoutKeyboard())) {
                EmptyState(pcs.isEmpty(), actions, Modifier.align(Alignment.Center))

                val status = rememberDalbitStatus()
                DalbitTopBar(
                    status = status,
                    title = stringResource(R.string.pcs_title),
                    home = true,
                ) {
                    HeaderActions(
                        onSettings = { if (!reorder.isDragging) actions.openSettings() },
                        more = more,
                        onMore = { if (!reorder.isDragging) moreOpen = true },
                        Modifier.focusRequester(header).focusProperties { down = toList },
                    )
                }

                Appear(Unit.takeIf { pcs.isEmpty() }, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp)) { BusyPill(stringResource(R.string.pcs_searching)) }

                GlassIconButton(
                    R.drawable.gl_ic_plus, stringResource(R.string.pcs_add), { if (!reorder.isDragging) actions.addPc() },
                    Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 28.dp)
                        .focusRequester(add).focusProperties { up = toList },
                    size = 60.dp, iconSize = 28.dp,
                )
            }

            AddPcHost(model)
            var moreMenuReady by remember { mutableStateOf(false) }
            var cardMenuReady by remember { mutableStateOf(false) }
            ExpectAhead(
                model, actions, pcs.firstOrNull(),
                moreMenuReady = moreMenuReady, cardMenuReady = cardMenuReady,
                onMoreMenuReady = { moreMenuReady = true },
                onCardMenuReady = { cardMenuReady = true },
                pairedCheck = pairedCheck,
                onEagerWarmupDone = { launchSplash?.markReady() },
            )
            // Nothing closes it: it goes when the PC has answered
            GlassPopup(model.pairing, {}) { PairingCard(it, actions) }

            val cancel = remember { FocusRequester() }
            val firstCard = pcs.firstOrNull()
            val cardSoon = remember(cardMenuReady, firstCard) {
                firstCard?.takeIf { cardMenuReady }?.let { CardPage(it, buttons.getOrPut(it.uuid, ::CardButtons).menu) }
            }
            GlassPopup(
                page, { page = null }, { if (it.ask == null) PopupLook.Menu else PopupLook.Ask }, { it.button },
                first = { cancel.takeIf { _ -> it.ask != null } },
                soon = cardSoon,
            ) { shown ->
                if (shown.ask == null) {
                    val idx = pcs.indexOfFirst { it.uuid == shown.card.uuid }
                    CardMenu(
                        shown.card, actions,
                        index = idx, total = pcs.size,
                        onMove = { delta -> model.moveBy(shown.card.uuid, delta) },
                        ask = { page = shown.copy(ask = it) },
                    ) { page = null }
                } else CardAsk(shown, cancel, { page = null }, actions)
            }
            val menu = page?.takeIf { it.ask == null }?.card
            LaunchedEffect(menu) {
                // Only switch pre-warmed details if the user opened a different PC's menu
                if (menu != null) {
                    delay(300)
                    quiet(soon = true)
                    actions.expectDetails(menu)
                }
            }
            DisposableEffect(Unit) { onDispose { actions.expectDetails(null) } }
            GlassPopup(
                Unit.takeIf { moreOpen }, { moreOpen = false }, { PopupLook.Menu }, { more },
                soon = Unit.takeIf { moreMenuReady },
            ) {
                MoreMenu(actions, onReplayIntro = { introStage = IntroStage.ONBOARDING }) { moreOpen = false }
            }
            ExpectPresets(moreOpen)

            IntroOnboardingPopup(
                open = introStage == IntroStage.ONBOARDING,
                onDismiss = {
                    IntroPrefs.markOnboardingDone(context)
                    introStage = IntroStage.NONE
                },
            )
        }
    }
}

/** Isolates [PcListModel.adding] / [PcListModel.addingSoon] reads so opening or closing Add PC never recomposes [PcScreen]. */
@Composable
private fun AddPcHost(model: PcListModel) {
    AddPcPopup(model.adding, soon = model.addingSoon)
}

/**
 * Pre-warms windows, menus, and text-field classes.
 * - While [LocalEagerWarmup] is true (launch splash held), runs IO warmup in parallel and chains
 *   AddPc -> MoreMenu -> CardMenu -> PcDetails -> Presets with short frame spacing (no idle delays),
 *   then invokes [onEagerWarmupDone] once all layers and [OverScreen.warmed] are ready.
 * - Once the splash finishes, falls back to the original idle re-warm queue with delays and `quiet()`.
 */
@Composable
private fun ExpectAhead(
    model: PcListModel,
    actions: PcScreenActions,
    firstPc: PcCard?,
    moreMenuReady: Boolean,
    cardMenuReady: Boolean,
    onMoreMenuReady: () -> Unit,
    onCardMenuReady: () -> Unit,
    pairedCheck: CompletableDeferred<Boolean>,
    onEagerWarmupDone: () -> Unit,
) {
    val over = LocalScreenPlace.current?.over ?: return
    val overlay = LocalGlassOverlay.current
    val context = LocalContext.current
    val settingsOver = LocalActivity.current?.let(SettingsOver::of)
    val eagerFn = LocalEagerWarmup.current
    val eagerActive by remember(eagerFn) { derivedStateOf { eagerFn() } }
    val rests by remember(over) { derivedStateOf { over.made && over.waits && over.staged } }
    LaunchedEffect(over, eagerActive) {
        if (!eagerActive) return@LaunchedEffect
        val textWarmJob = launch(Dispatchers.IO) { warmTextFieldClasses(context) }
        val pcWaitJob = launch {
            if (model.pcs.isEmpty()) {
                withTimeoutOrNull(250L) { snapshotFlow { model.pcs.isNotEmpty() }.first { it } }
            }
        }
        snapshotFlow { (over.made && over.waits && over.staged) || over.open || !eagerFn() }.first { it }
        if (over.open) {
            onEagerWarmupDone()
            return@LaunchedEffect
        }
        if (!eagerFn()) return@LaunchedEffect
        textWarmJob.join()
        pairedCheck.await()
        pcWaitJob.join()
        if (over.open) {
            onEagerWarmupDone()
            return@LaunchedEffect
        }
        if (!eagerFn()) return@LaunchedEffect
        if (model.adding == null && model.addingSoon == null) {
            actions.expectAddPc()
            repeat(2) { withFrameNanos {} }
        }
        if (!moreMenuReady) {
            onMoreMenuReady()
            repeat(2) { withFrameNanos {} }
        }
        if (!cardMenuReady) {
            onCardMenuReady()
            repeat(2) { withFrameNanos {} }
        }
        val pc = model.pcs.firstOrNull()
        if (pc != null && !hasExpectedPcDetails()) {
            actions.expectDetails(pc)
            repeat(2) { withFrameNanos {} }
        }
        if (settingsOver?.needsSoonPresets() == true) {
            settingsOver.expectPresetsAhead()
            repeat(2) { withFrameNanos {} }
        }
        if (overlay != null) {
            snapshotFlow { overlay.allWaitingWarmed || over.open || !eagerFn() }.first { it }
        }
        snapshotFlow { over.warmed || over.open || !eagerFn() }.first { it }
        repeat(2) { withFrameNanos {} }
        if (eagerFn()) onEagerWarmupDone()
    }
    if (rests && !eagerActive) LaunchedEffect(over.turn) {
        if (model.adding == null && model.addingSoon == null) {
            delay(250)
            quiet()
            actions.expectAddPc()
            repeat(5) { withFrameNanos {} }
        }
        if (!moreMenuReady) {
            delay(200)
            quiet()
            withContext(Dispatchers.IO) { warmTextFieldClasses(context) }
            quiet()
            onMoreMenuReady()
            repeat(5) { withFrameNanos {} }
        }
        if (!cardMenuReady) {
            delay(200)
            quiet()
            onCardMenuReady()
            repeat(5) { withFrameNanos {} }
        }
    }
    // Re-warm Add PC whenever it was consumed by an open, keeping every subsequent open pre-warmed too.
    val needsAddPc = rests && !eagerActive && cardMenuReady && model.adding == null && model.addingSoon == null
    if (needsAddPc) LaunchedEffect(Unit) {
        delay(250)
        quiet()
        actions.expectAddPc()
    }
    // Re-warms PC details whenever it was consumed by an open, once earlier warmup steps and the screen settle
    val needsDetails = rests && !eagerActive && cardMenuReady && firstPc != null && !hasExpectedPcDetails()
    if (needsDetails) LaunchedEffect(firstPc?.uuid) {
        delay(250)
        quiet()
        actions.expectDetails(firstPc)
    }
    // Pre-warm the shared Presets dialog as a waiting GlassPopup layer after Add PC and PC details are ready.
    val detailsReady = firstPc == null || hasExpectedPcDetails()
    val addReady = model.adding != null || model.addingSoon != null
    val needsPresets = rests && !eagerActive && cardMenuReady && addReady && detailsReady && settingsOver?.needsSoonPresets() == true
    if (needsPresets) LaunchedEffect(over.turn) {
        delay(300)
        quiet()
        settingsOver?.expectPresetsAhead()
    }
}

private var textClassesWarm = false

/** Pre-loads BasicTextField focus/IME classes and InputMethodManager binder off the main thread so the first text-field focus does not stall a 120Hz frame. */
private fun warmTextFieldClasses(context: android.content.Context) {
    if (textClassesWarm) return
    textClassesWarm = true
    runCatching {
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.isActive
    }
    val names = arrayOf(
        "androidx.compose.foundation.text.input.internal.LegacyTextInputMethodRequest",
        "androidx.compose.foundation.text.input.internal.RecordingInputConnection",
        "androidx.compose.foundation.text.input.internal.AndroidLegacyPlatformTextInputServiceAdapter",
        "androidx.compose.foundation.text.input.internal.LegacyCursorAnchorInfoController",
        "androidx.compose.ui.text.input.NullableInputConnectionWrapperApi34",
        "androidx.compose.foundation.relocation.BringIntoViewResponderNode",
        "androidx.compose.ui.text.android.CharSequenceCharacterIterator",
        "androidx.core.view.SoftwareKeyboardControllerCompat",
    )
    for (name in names) runCatching { Class.forName(name) }
}

@Composable
private fun HeaderActions(onSettings: () -> Unit, more: PopupButton, onMore: () -> Unit, modifier: Modifier = Modifier) {
    // Each on its own: a capsule around them would look like tabs to switch between (user, 2026-12-24)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassIconButton(R.drawable.gl_ic_gear, stringResource(R.string.applist_settings), onSettings)
        GlassIconButton(R.drawable.gl_ic_more_h, stringResource(R.string.applist_more), onMore, menu = more)
    }
}

@Composable
private fun PcRow(
    card: PcCard,
    layout: PcLayout,
    nameWidth: Dp,
    actions: PcScreenActions,
    onTap: () -> Unit,
    onMenu: () -> Unit,
    onPower: (PopupButton) -> Unit,
    buttons: CardButtons,
    drags: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val d = card.details
    val online = d.state == ComputerDetails.State.ONLINE
    val light = rememberCalm(if (online) 1f else 0.6f)
    val dim = { light.value }
    val press = rememberCardPress()
    val shell = modifier
        .fillMaxWidth()
        .glass(RowShape, GlassKind.Card, layerBlock = press.layer)
        .cardClickable(press, onTap, RowShape)
    // They are 8dp apart in a card
    CompositionLocalProvider(LocalPressSwell provides PressFeel.beside(8.dp)) { InCard(press) {
        when (layout) {
            PcLayout.Stack -> Column(shell.padding(RowInsetCompact), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.fillMaxWidth().then(drags), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PcIcon(64.dp, RowInsetCompact, dim)
                        NameAndStatus(card, Modifier.weight(1f), dim)
                    }
                    SettingsAndLast(card, Modifier.fillMaxWidth(), dim)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JoinedRow(gap = 8.dp) {
                        PowerButtons(card, actions, buttons, onPower)
                        PcSettingsButton(card, actions)
                    }
                    Box(Modifier.weight(1f))
                    MenuButton(card, onMenu, buttons.menu)
                }
            }
            PcLayout.Two -> Row(
                shell.heightIn(min = 152.dp).padding(start = RowInsetWide, top = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                val spare = remember { mutableIntStateOf(0) }
                Row(
                    Modifier.weight(1f).then(drags),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    PcIcon(84.dp, RowInsetWide, dim)
                    Column(Modifier.weight(1f).leaving(spare), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        NameAndStatus(card, Modifier.fillMaxWidth(), dim)
                        SettingsAndLast(card, Modifier.fillMaxWidth(), dim)
                    }
                }
                // The large button is as wide as the two above it, and the sleep button parts from its other end: so both lines end together
                JoinedGroup(gap = 8.dp) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PcSettingsButton(card, actions)
                            MenuButton(card, onMenu, buttons.menu)
                        }
                        PowerButtons(card, actions, buttons, onPower, spare, PairWidth, sleepFirst = true, reserveSide = true)
                    }
                }
            }
            PcLayout.Line -> Row(
                shell.heightIn(min = 132.dp).padding(start = RowInsetWide, top = 14.dp, end = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                val spare = remember { mutableIntStateOf(0) }
                Row(
                    Modifier.weight(1f).then(drags),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    PcIcon(84.dp, RowInsetWide, dim)
                    NameAndStatus(card, Modifier.width(nameWidth), dim)
                    SettingsAndLast(card, Modifier.weight(1f).leaving(spare), dim)
                }
                JoinedRow(gap = 8.dp) {
                    PowerButtons(card, actions, buttons, onPower, spare, reserveSide = true)
                    PcSettingsButton(card, actions)
                    MenuButton(card, onMenu, buttons.menu)
                }
            }
        }
    } }
}

@Composable
private fun PcIcon(size: Dp, inset: Dp, dim: () -> Float) {
    Box(
        Modifier.size(size).graphicsLayer { alpha = dim() }.clip(RowShape.inner(inset)).background(GlassColors.Fill2),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(R.drawable.gl_ic_monitor, if (size > 70.dp) 46.dp else 34.dp) }
}

@Composable
private fun NameAndStatus(card: PcCard, modifier: Modifier, dim: () -> Float) {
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
    val state = if (extra != null) "$stateText · $extra" else stateText
    Column(modifier.graphicsLayer { alpha = dim() }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassText(d.name.orEmpty(), GlassType.H1.copy(fontSize = 24.sp), maxLines = 1)
        Box(Modifier.fillMaxWidth().melt(state, bleed = 0.dp)) {
            key(state) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDot(tone)
                    GlassText(state, GlassType.Small.copy(fontSize = 14.sp), maxLines = 1, color = Color.White.copy(alpha = 0.82f))
                }
            }
        }
    }
}

@Composable
private fun SettingsAndLast(card: PcCard, modifier: Modifier, dim: () -> Float) {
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
        modifier.graphicsLayer { alpha = dim() },
        horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassText(stringResource(R.string.pcs_settings_caption), GlassType.Cap, maxLines = 1, color = CardInk.Caption)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                GlassText(
                    if (card.custom > 0) stringResource(R.string.pcs_settings_custom, card.custom) else stringResource(R.string.pcs_settings_default),
                    GlassType.Label, maxLines = 1,
                )
                ChangingBadge(
                    stringResource(if (card.presetsOn) R.string.pcs_presets_on else R.string.pcs_presets_off),
                    if (card.presetsOn) BadgeTone.Teal else BadgeTone.Neutral,
                    CardInk::badge,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassText(stringResource(R.string.pcs_last_caption), GlassType.Cap, maxLines = 1, color = CardInk.Caption)
            GlassText(last, GlassType.Label, maxLines = 1)
        }
    }
}

/** What to do with the PC, and the sleep button beside it. One element whatever the state is, so that one look turns into the next. */
@Composable
private fun PowerButtons(
    card: PcCard, actions: PcScreenActions, buttons: CardButtons, onPower: (PopupButton) -> Unit, spare: MutableIntState? = null,
    width: Dp = Dp.Unspecified, sleepFirst: Boolean = false, reserveSide: Boolean = false,
) {
    val mode = card.powerMode
    val canHaveSide = !card.details.nvidiaServer && !actions.isDebug(card)
    MorphPill(
        text = stringResource(
            when {
                mode == PowerMode.WAKE -> R.string.pcs_btn_wake
                mode == PowerMode.PAIR -> R.string.pcs_btn_pair
                card.details.runningGameId != 0 -> R.string.pcs_btn_resume
                else -> R.string.pcs_btn_open
            },
        ),
        icon = when (mode) {
            PowerMode.WAKE -> R.drawable.gl_ic_power
            PowerMode.PAIR -> R.drawable.gl_ic_link
            else -> R.drawable.gl_ic_play
        },
        tone = if (mode == PowerMode.WAKE) ButtonTone.Ok else ButtonTone.Accent,
        onClick = { if (card.powerMode == PowerMode.WAKE) onPower(buttons.power) else actions.primary(card) },
        side = if (mode != PowerMode.SLEEP || actions.isDebug(card)) null
        else SideButton(R.drawable.gl_ic_moon, stringResource(R.string.pcview_menu_sleep_pc), ButtonTone.Warn, buttons.side) { onPower(buttons.side) },
        spare = spare, menu = buttons.power, width = width, sideFirst = sleepFirst,
        reserveSide = reserveSide && canHaveSide,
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
private fun MenuButton(card: PcCard, onMenu: () -> Unit, menu: PopupButton) {
    GlassIconButton(
        R.drawable.gl_ic_more_v, stringResource(R.string.pcs_menu_more, card.details.name.orEmpty()), onMenu, menu = menu,
    )
}

@Composable
private fun CardMenu(
    card: PcCard,
    actions: PcScreenActions,
    index: Int,
    total: Int,
    onMove: (Int) -> Unit,
    ask: (PcAction) -> Unit,
    close: () -> Unit,
) {
    val d = card.details
    fun act(a: PcAction) { close(); actions.action(card, a) }
    val offline = d.state != ComputerDetails.State.ONLINE
    GlassMenu(Modifier.width(MenuWidth)) {
        GlassMenuTitle(d.name.orEmpty() + " · " + stringResource(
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
        if (total > 1) {
            if (index > 0) {
                GlassMenuItem(stringResource(R.string.pcs_move_up), { close(); onMove(-1) }, R.drawable.gl_ic_chev_up)
            }
            if (index in 0 until total - 1) {
                GlassMenuItem(stringResource(R.string.pcs_move_down), { close(); onMove(1) }, R.drawable.gl_ic_chev_down)
            }
        }
        // What cannot be undone comes last
        GlassMenuSeparator()
        if (!offline && d.pairState == PairState.PAIRED && d.runningGameId != 0) {
            GlassMenuItem(stringResource(R.string.pcs_menu_session_end), { ask(PcAction.QUIT) }, R.drawable.gl_ic_power, danger = true)
        }
        GlassMenuItem(stringResource(R.string.pcview_menu_delete_pc), { ask(PcAction.DELETE) }, R.drawable.gl_ic_trash, danger = true)
    }
}

@Composable
private fun CardAsk(page: CardPage, cancel: FocusRequester, close: () -> Unit, actions: PcScreenActions) {
    val name = page.card.details.name.orEmpty()
    val (question, yes) = when (page.ask) {
        PcAction.DELETE -> Question(stringResource(R.string.delete_pc_msg), AnnotatedString(name)) to R.string.action_delete
        PcAction.QUIT -> question(stringResource(R.string.applist_quit_confirmation)) to R.string.action_quit
        PcAction.WOL -> question(stringResource(R.string.pc_wake_confirm_message), stringResource(R.string.pc_wake_confirm_title)) to R.string.pc_wake_confirm_button
        PcAction.QUIT_AND_SLEEP -> question(stringResource(R.string.pc_sleep_confirm_message_quit), stringResource(R.string.pc_sleep_confirm_title)) to R.string.pc_sleep_confirm_button
        else -> question(stringResource(R.string.pc_sleep_confirm_message)) to R.string.pc_sleep_confirm_button
    }
    GlassAsk(
        question, stringResource(yes), {
            // The card goes, and its button with it
            if (page.ask == PcAction.DELETE) page.button.leaves = true
            close()
            actions.action(page.card, page.ask!!)
        }, close, cancel,
        tone = when (page.ask) {
            PcAction.DELETE, PcAction.QUIT -> ButtonTone.Danger
            PcAction.WOL -> ButtonTone.Ok
            else -> ButtonTone.Warn
        },
    )
}

@Composable
private fun MoreMenu(actions: PcScreenActions, onReplayIntro: () -> Unit, close: () -> Unit) {
    GlassMenu(Modifier.width(300.dp)) {
        GlassMenuItem(stringResource(R.string.topbar_preset), { close(); actions.openPresets() }, R.drawable.gl_ic_sliders)
        GlassMenuItem(stringResource(R.string.update_check), { close(); actions.updateCheck() }, R.drawable.gl_ic_refresh)
        if (actions.hasHelp()) {
            GlassMenuItem(stringResource(R.string.help), { close(); actions.help() }, R.drawable.gl_ic_help)
        }
        GlassMenuItem(stringResource(R.string.intro_replay), { close(); onReplayIntro() }, R.drawable.gl_ic_info)
        GlassMenuSeparator()
        GlassMenuItem(stringResource(R.string.report_bug), { close(); actions.reportBug() }, R.drawable.gl_ic_bug)
    }
}

/** No PC yet: after a few seconds of searching, say how to get one. */
@Composable
private fun EmptyState(empty: Boolean, actions: PcScreenActions, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(empty) {
        if (empty) kotlinx.coroutines.delay(6000)
        show = empty
    }
    Appear(Unit.takeIf { show && empty }, modifier) {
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
            JoinedRow(Modifier.padding(top = 6.dp), gap = 10.dp) {
                GlassPill(stringResource(R.string.pcs_empty_add), actions::addPc, icon = R.drawable.gl_ic_plus, tone = ButtonTone.Accent, large = true)
                if (actions.hasHelp()) {
                    GlassPill(stringResource(R.string.pcs_empty_help), actions::help, icon = R.drawable.gl_ic_help, tone = ButtonTone.Glass, large = true)
                }
            }
        }
    }
}

/** Pairing PIN (prototype "페어링 PIN"): four digit tiles and a waiting line. Not dismissable: the pairing call blocks. */
@Composable
private fun PairingCard(info: PairingInfo, actions: PcScreenActions) {
    val context = androidx.compose.ui.platform.LocalContext.current
    GlassDialogCard(Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth()) {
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
                GlassSpinner()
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
                        Notice.done(context, R.string.pcs_pair_pin_copied)
                    }, icon = R.drawable.gl_ic_copy)
                }
                GlassPill(stringResource(R.string.pcs_pair_open_web), { actions.openPairingWeb(info.uuid) }, icon = R.drawable.gl_ic_globe)
            }
        }
    }
}
