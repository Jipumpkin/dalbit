package com.limelight.ui.apps

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassMenu
import com.limelight.ui.glass.GlassMenuItem
import com.limelight.ui.glass.GlassMenuSeparator
import com.limelight.ui.glass.GlassMenuTitle
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassRadio
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.LimitTextScale
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.DalbitTopBar
import com.limelight.ui.glass.clipInScaled
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.pressable
import com.limelight.ui.glass.rememberDalbitStatus
import com.limelight.ui.glass.GlassScrim
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.ProvideGlassBackdrop
import com.limelight.ui.glass.focusRing
import com.limelight.ui.glass.FocusScrollInsets
import com.limelight.ui.glass.glass
import com.limelight.ui.glass.inner

/*
 * The app list (prototype "앱 목록", "숨긴 앱 보기", "앱 세부정보"): the selected app's cover art as
 * a grey blurred wallpaper, one row of cards, a first tap to select and a second to start or
 * continue, a card menu on ⋮ or a long press, and the next connection's preset in the header.
 */

/** Shows the app list as the activity's content, drawn under the system bars. */
fun showAppScreen(activity: ComponentActivity, model: AppListModel, actions: AppScreenActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { AppScreen(model, actions) }
}

private val CardShape = RoundedRectangle(32.dp)
private val CardWidth = 208.dp
private val CardHeight = 296.dp
/** Space around a card inside its item: an item is cut to its own size while it fades in, and the selected card is 4% larger. */
private val CardRoom = 8.dp
private val RowHeight = 340.dp
/** A window that cannot hold the cards and the text of [SelectedInfo] under them (a phone): the cards get smaller and the text one line. */
private val LowWindow = 576.dp
private val InfoLine = 44.dp
private val MenuWidth = 350.dp
private val FadeStart = 32.dp
private val FadeEnd = 64.dp
/** Past the fade, with room for the selected card, which is drawn 4% larger. */
private val RowStart = FadeStart + 8.dp
private val RowEnd = FadeEnd + 8.dp

@Composable
fun AppScreen(model: AppListModel, actions: AppScreenActions) {
    val visible = model.visible
    val selected = visible.firstOrNull { it.app.appId == model.selectedId } ?: visible.firstOrNull()
    var menuFor by remember { mutableStateOf<AppCard?>(null) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var chipOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var detailsFor by remember { mutableStateOf<AppCard?>(null) }
    // Card corners in the root, kept outside the state so scrolling recomposes nothing
    val cardBounds = remember { HashMap<Int, androidx.compose.ui.geometry.Rect>() }
    val anyOpen = menuFor != null || chipOpen || moreOpen || detailsFor != null
    BackHandler(enabled = anyOpen) { menuFor = null; chipOpen = false; moreOpen = false; detailsFor = null }

    LaunchedEffect(model.launchingId) {
        if (model.launchingId != -1) {
            kotlinx.coroutines.delay(4000)
            model.launchingId = -1
        }
    }

    val density = LocalDensity.current
    fun openMenu(card: AppCard) {
        model.selectedId = card.app.appId
        val b = cardBounds[card.app.appId]
        menuAnchor = if (b != null) with(density) {
            IntOffset((b.left + 120.dp.toPx()).toInt(), (b.bottom + 16.dp.toPx()).toInt())
        } else IntOffset.Zero
        menuFor = card
    }

    // The preset chooser is a view of its own, so opening it takes the focus out of this screen.
    // Closing it must put a keyboard or gamepad back on the card, not on the back button.
    val listState = rememberLazyListState()
    val launchedCard = remember { FocusRequester() }
    var launchedId by remember { mutableStateOf<Int?>(null) }
    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .focusProperties {
                    onEnter = {
                        if (listState.layoutInfo.visibleItemsInfo.any { it.key == launchedId }) launchedCard.requestFocus()
                        launchedId = null
                    }
                }
                .focusGroup(),
        ) {
            val portrait = maxHeight > maxWidth
            // Landscape: under the header. Portrait: a little above the middle (prototype 360 of 1280).
            val bars = WindowInsets.safeDrawing.asPaddingValues()
            val room = maxHeight - bars.calculateTopPadding() - bars.calculateBottomPadding()
            val low = !portrait && room < LowWindow
            val rowTop = if (portrait) maxHeight * 0.28f else if (low) 104.dp else 116.dp
            val shrink = if (low) ((room - rowTop - 16.dp - InfoLine) / CardHeight).coerceIn(0.6f, 1f) else 1f
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                FocusScrollInsets(RowStart, RowEnd) {
                    LazyRow(
                        state = listState,
                        modifier = Modifier
                            .offset(y = rowTop)
                            .fillMaxWidth()
                            .height(RowHeight - CardHeight * (1f - shrink))
                            .edgeFade(FadeStart, FadeEnd),
                        contentPadding = PaddingValues(start = RowStart - CardRoom, end = RowEnd - CardRoom, top = 16.dp - CardRoom, bottom = 16.dp - CardRoom),
                        horizontalArrangement = Arrangement.spacedBy(24.dp - CardRoom * 2),
                    ) {
                        items(visible, key = { it.app.appId }) { card ->
                            val isSel = card === selected
                            Box(Modifier.animateItem().padding(CardRoom)) {
                                // The text of a smaller card has no room to grow; the name is under the cards as well
                                LimitTextScale(if (low) 1f else Float.MAX_VALUE) {
                                    AppCardView(
                                        card = card,
                                        size = DpSize(CardWidth, CardHeight) * shrink,
                                        selected = isSel,
                                        showVerb = isSel && menuFor == null,
                                        running = model.runningId,
                                        onTap = {
                                            if (!isSel) model.selectedId = card.app.appId
                                            else if (model.runningId != 0 && model.runningId != card.app.appId) openMenu(card)
                                            else {
                                                model.launchingId = card.app.appId
                                                launchedId = card.app.appId
                                                actions.launch(card)
                                            }
                                        },
                                        onMenu = { openMenu(card) },
                                        modifier = Modifier
                                            .onGloballyPositioned { cardBounds[card.app.appId] = it.boundsInRoot() }
                                            .then(if (card.app.appId == launchedId) Modifier.focusRequester(launchedCard) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                }

                val status = rememberDalbitStatus(actions.pcUuid())
                DalbitTopBar(
                    status = status,
                    title = model.pcName,
                    onBack = actions::back,
                    backLabel = stringResource(R.string.applist_back),
                ) {
                    HeaderActions(model, actions, onChip = { chipOpen = true }, onMore = { moreOpen = true })
                }

                if (selected != null && !anyOpen && !model.showHidden) {
                    SelectedInfo(selected, model, actions, low, Modifier.align(Alignment.BottomStart).padding(start = 40.dp, end = 40.dp, bottom = if (low) 10.dp else 40.dp))
                }
                if (model.showHidden) {
                    HiddenBanner(model, Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 4.dp else 32.dp))
                }
                val launching = model.apps.firstOrNull { it.app.appId == model.launchingId }
                AnimatedVisibility(
                    launching != null,
                    Modifier.align(Alignment.TopCenter).offset(y = rowTop - 60.dp),
                    enter = fadeIn(), exit = fadeOut(),
                ) { if (launching != null) LaunchingPill(launching, model.runningId == launching.app.appId) }
            }

            if (menuFor != null) {
                GlassScrim({ menuFor = null }, Color.Black.copy(alpha = 0.18f)) {}
                AnchoredMenu(menuAnchor) {
                    CardMenu(menuFor!!, model, actions, onDetails = { detailsFor = it }) { menuFor = null }
                }
            }
            if (chipOpen) {
                GlassScrim({ chipOpen = false }, Color.Black.copy(alpha = 0.18f)) {}
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 108.dp, end = 132.dp), contentAlignment = Alignment.TopEnd) {
                    ChipMenu(model, actions) { chipOpen = false }
                }
            }
            if (moreOpen) {
                GlassScrim({ moreOpen = false }, Color.Black.copy(alpha = 0.18f)) {}
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 108.dp, end = 28.dp), contentAlignment = Alignment.TopEnd) {
                    MoreMenu(model, actions) { moreOpen = false }
                }
            }
            detailsFor?.let { card ->
                GlassScrim({ detailsFor = null }) {
                    DetailsDialog(card, model, actions) { detailsFor = null }
                }
            }
        }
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
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { pressed -> 0.97f; selected -> 1.04f; else -> 1f },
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
                scaleX = scale; scaleY = scale
                alpha = if (card.hidden) 0.55f else 1f
            }
            .shadow(if (selected) 24.dp else 10.dp, CardShape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.55f), clip = false)
            .clipInScaled(CardShape)
            .then(if (selected && !byKeys) Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), CardShape) else Modifier)
            .semantics { contentDescription = label }
            .focusRing(CardShape)
            .combinedClickable(source, indication = null, onLongClick = onMenu, onClick = onTap),
    ) {
        // The cover art is recorded once, so the glass on the card samples it.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            val art = card.art
            if (art != null) {
                Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Placeholder(card.name)
            }
        }
        ProvideGlassBackdrop(backdrop) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isRunning) Chip(stringResource(R.string.applist_badge_running), dot = GlassColors.Ok)
                if (!card.hidden && card.custom > 0) Chip(stringResource(R.string.applist_badge_custom, card.custom), icon = R.drawable.gl_ic_sliders)
                if (card.hidden) Chip(stringResource(R.string.applist_badge_hidden), icon = R.drawable.gl_ic_eye_off)
            }
            AnimatedVisibility(showVerb, Modifier.align(Alignment.BottomStart).padding(10.dp), enter = fadeIn(), exit = fadeOut()) {
                GlassPill(
                    stringResource(if (isRunning) R.string.applist_verb_resume else R.string.applist_verb_start),
                    onTap, icon = R.drawable.gl_ic_play, tone = ButtonTone.Glass, adaptive = true,
                )
            }
            GlassIconButton(
                R.drawable.gl_ic_more_v, stringResource(R.string.applist_card_menu, card.name), onMenu,
                Modifier.align(Alignment.BottomEnd).padding(10.dp), size = 44.dp, adaptive = true,
            )
        }
    }
}

/** A card without cover art: the app's name on a dark tile. */
@Composable
private fun Placeholder(name: String) {
    Column(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF3A3A40), Color(0xFF202024)), center = Offset(150f, 120f), radius = 700f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        GlassIcon(R.drawable.gl_ic_gamepad, 56.dp, Color.White.copy(alpha = 0.92f))
        GlassText(
            name.uppercase(), GlassType.H3.copy(fontSize = 17.sp, letterSpacing = 2.sp),
            Modifier.padding(horizontal = 16.dp), color = Color.White.copy(alpha = 0.92f), maxLines = 2,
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
private fun HeaderActions(model: AppListModel, actions: AppScreenActions, onChip: () -> Unit, onMore: () -> Unit) {
    run {
        // The kit's cap-bar: the chip as the lighter capsule, then plain icon buttons
        Row(
            Modifier.height(52.dp).glass(GlassShapes.Pill).padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val chip = model.chip
            if (chip != null) {
                val desc = stringResource(R.string.applist_chip_desc)
                Row(
                    Modifier
                        .padding(start = 2.dp)
                        .height(44.dp)
                        .pressable(onChip, label = desc)
                        .clip(GlassShapes.Pill)
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(start = 13.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(chip.dotColor)))
                    GlassText(chipLabel(chip), GlassType.Label, maxLines = 1)
                    GlassIcon(R.drawable.gl_ic_chev_down, 16.dp, GlassColors.T2)
                }
            }
            HeaderButton(R.drawable.gl_ic_gear, stringResource(R.string.applist_settings), actions::openSettings)
            HeaderButton(R.drawable.gl_ic_more_h, stringResource(R.string.applist_more), onMore)
        }
    }
}

private fun chipLabel(chip: NetworkChip): String {
    val preset = chip.presets.firstOrNull { it.uuid == chip.selected }
    return if (chip.presetsOff || preset == null) chip.networkName else "${chip.networkName} · ${preset.name}"
}

@Composable
private fun HeaderButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).pressable(onClick, label = label, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(icon, 20.dp) }
}

@Composable
private fun SelectedInfo(card: AppCard, model: AppListModel, actions: AppScreenActions, oneLine: Boolean, modifier: Modifier) {
    val isRunning = model.runningId == card.app.appId
    val other = model.runningId != 0 && !isRunning
    val virtual = remember(card.app.appId, model.runningId, model.epoch) { actions.usesVirtualDisplay(card) }
    val sub = stringResource(when {
        isRunning -> R.string.applist_sub_running
        virtual -> R.string.applist_sub_vdisplay
        else -> R.string.applist_sub_primary
    })
    if (oneLine) {
        LimitTextScale {
            Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassText(card.name, GlassType.Row.copy(fontWeight = FontWeight.Bold), Modifier.weight(1f, fill = false), maxLines = 1)
                GlassText(sub, GlassType.Small, maxLines = 1)
            }
        }
        return
    }
    Column(modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GlassText(card.name, GlassType.H1.copy(fontSize = 36.sp, letterSpacing = (-0.5).sp), maxLines = 2)
        GlassText(sub, GlassType.Body)
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassIcon(R.drawable.gl_ic_play, 16.dp, GlassColors.T3)
            GlassText(
                stringResource(when {
                    isRunning -> R.string.applist_hint_resume
                    other -> R.string.applist_hint_other
                    else -> R.string.applist_hint_start
                }),
                GlassType.Small,
            )
        }
    }
}

@Composable
private fun HiddenBanner(model: AppListModel, modifier: Modifier) {
    Row(
        modifier.heightIn(min = 44.dp).glass(GlassShapes.Pill).padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassIcon(R.drawable.gl_ic_eye, 18.dp)
        GlassText(
            stringResource(R.string.applist_hidden_banner, model.hiddenCount), GlassType.Label.copy(fontSize = 14.sp),
            Modifier.weight(1f, fill = false), maxLines = 2,
        )
        Box(
            Modifier.heightIn(min = 32.dp).clip(GlassShapes.Pill).background(Color.White.copy(alpha = 0.14f))
                .clickable { model.showHidden = false }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { GlassText(stringResource(R.string.applist_hidden_banner_hide), GlassType.Label.copy(fontSize = 13.sp)) }
    }
}

@Composable
private fun LaunchingPill(card: AppCard, resuming: Boolean) {
    Row(
        Modifier.heightIn(min = 44.dp).glass(GlassShapes.Pill).padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spinner()
        GlassText(
            stringResource(if (resuming) R.string.applist_resuming else R.string.applist_launching, card.name),
            GlassType.Label.copy(fontSize = 14.sp), maxLines = 2,
        )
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

/** Places a menu at [anchor] (root px), kept inside the screen. */
@Composable
internal fun AnchoredMenu(anchor: IntOffset, content: @Composable () -> Unit) {
    val margin = with(LocalDensity.current) { 24.dp.roundToPx() }
    Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, minHeight = 0, maxHeight = (constraints.maxHeight - margin * 2).coerceAtLeast(0)),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = anchor.x.coerceAtMost(constraints.maxWidth - margin - placeable.width).coerceAtLeast(margin)
            val y = anchor.y.coerceAtMost(constraints.maxHeight - margin - placeable.height).coerceAtLeast(margin)
            placeable.place(x, y)
        }
    }
}

@Composable
private fun CardMenu(card: AppCard, model: AppListModel, actions: AppScreenActions, onDetails: (AppCard) -> Unit, close: () -> Unit) {
    val running = model.runningId
    val id = card.app.appId
    val virtual = remember(id) { actions.usesVirtualDisplay(card) }
    fun act(a: AppAction) { close(); actions.action(card, a) }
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
            id -> {
                GlassMenuItem(stringResource(R.string.applist_menu_resume), { act(AppAction.RESUME) }, R.drawable.gl_ic_play)
                GlassMenuItem(stringResource(R.string.applist_menu_quit), { act(AppAction.QUIT) }, R.drawable.gl_ic_power, danger = true)
            }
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
        GlassMenuItem(stringResource(R.string.applist_menu_details), { close(); onDetails(card) }, R.drawable.gl_ic_info)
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
                        .clip(GlassShapes.MenuItem)
                        .background(if (on) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { close(); actions.chooseNextPreset(p.uuid) }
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
private fun DetailsDialog(card: AppCard, model: AppListModel, actions: AppScreenActions, close: () -> Unit) {
    val isRunning = model.runningId == card.app.appId
    GlassDialogCard(
        Modifier
            .widthIn(max = 700.dp)
            .padding(horizontal = 24.dp)
            .clickable(interactionSource = null, indication = null) {},
    ) {
        Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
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
                            { close(); model.launchingId = card.app.appId; actions.launch(card) },
                            icon = R.drawable.gl_ic_play, tone = ButtonTone.Accent,
                        )
                        GlassPill(
                            stringResource(R.string.applist_details_app_settings),
                            { close(); actions.action(card, AppAction.APP_SETTINGS) },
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
