// The look is the prototype ui-prototype/build/src/BatteryCharge.html; the glass is the status panel's, which stands over the same things.
// No reference: Kyant's catalog, DELOS-STREAM and vplus-ref have no notice of their own, only Android's toasts.
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import com.limelight.R
import com.limelight.ui.status.Battery
import com.limelight.ui.status.BatteryPicture
import com.limelight.ui.status.LowBattery
import com.limelight.ui.status.Notice
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/**
 * Where a short notice stands and how large it is, in dp: in the middle at the top of the app's screens ([NoticePill]) and of the
 * stream (`TintNotice`). One place for all notices, now and to come.
 */
internal object NoticeLook {
    /** Below the safe edge of a screen, level with its title. The stream has none. */
    const val Top = 44
    const val StreamTop = 24
    const val Width = 400
    const val High = 64
    /** Room beside it on a narrow screen. */
    const val Side = 16
    /** What the buttons of the top bar take at each end: with the preset of the next connection, and without. */
    private val Buttons = intArrayOf(273, 148)
    /** Its words have one line each in this. */
    private const val Least = 290

    /** How wide it is on a screen of [room] with a top bar: it stands between the buttons where that is enough. */
    fun width(room: Int): Int =
        minOf(Width, Buttons.map { room - 2 * it }.firstOrNull { it >= Least } ?: (room - 2 * Side))
    const val Start = 22
    const val End = 8
    const val Gap = 16
    /** A [ShortNotice], and the same over the stream, where it is to cover as little as can be. */
    const val ShortHigh = 52
    const val StreamShortHigh = 42
    /** Between two of them. */
    const val Apart = 8
    /** It comes down by this. */
    const val Drop = 16
    const val Close = 48
    /** The battery in it, times the one of the status line. */
    const val Battery = 44f / 37f
}

/** What a screen has to tell for a moment. Without a finger on its × all of it is for the eye: touches go on to what is behind it. */
@Composable
internal fun NoticePill(title: String, text: String, onClose: () -> Unit, modifier: Modifier = Modifier, lead: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = NoticeLook.High.dp)
            .glass(GlassShapes.Pill, GlassKind.Piece, sheen = PieceSheen)
            .padding(start = NoticeLook.Start.dp, end = NoticeLook.End.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NoticeLook.Gap.dp),
    ) {
        lead()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GlassText(title, PieceName)
            GlassText(text, PieceDetail)
        }
        // It goes by itself: the keyboard and a controller stay where they are
        CompositionLocalProvider(LocalOnGlass provides true) {
            GlassIconButton(
                R.drawable.gl_ic_x, stringResource(R.string.game_menu_close), onClose, Modifier.focusProperties { canFocus = false },
                size = NoticeLook.Close.dp, tone = ButtonTone.Fill2, iconSize = 18.dp,
            )
        }
    }
}

internal val Notice.Kind.icon: Int?
    @DrawableRes get() = when (this) {
        Notice.Kind.PLAIN -> null
        Notice.Kind.DONE -> R.drawable.gl_ic_check
        Notice.Kind.FAILED -> R.drawable.gl_ic_warn
    }

/** A few words that go by themselves. The next ones take their place in the same glass, which gets as wide as they need. */
@Composable
internal fun ShortNotice(said: Notice.Said) = Box(
    Modifier.heightIn(min = NoticeLook.ShortHigh.dp).glass(GlassShapes.Card, GlassKind.Piece, sheen = PieceSheen).padding(horizontal = 22.dp, vertical = 12.dp),
    contentAlignment = Alignment.Center,
) {
    AnimatedContent(
        said,
        transitionSpec = {
            // As in a busy GlassPill: the new words come when there is room for them
            fadeIn(tween(160, delayMillis = 90)) togetherWith fadeOut(tween(80)) using SizeTransform(clip = false) { _, _ ->
                spring(1f, 440f, IntSize.VisibilityThreshold)
            }
        },
        contentAlignment = Alignment.Center, label = "notice",
    ) { now ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            now.kind.icon?.let { GlassIcon(it, 20.dp, if (now.kind == Notice.Kind.DONE) GlassColors.OkText else GlassColors.WarnText) }
            Column(Modifier.weight(1f, fill = false)) {
                Words(now.text, PieceName, 5)
                now.detail?.let { Words(it, GlassType.Small.copy(color = GlassColors.T2), 2) }
            }
        }
    }
}

/** Text no wider than its lines: one that breaks would take all the room there is. */
@Composable
private fun Words(text: String, style: TextStyle, maxLines: Int) {
    val lines = remember { arrayOfNulls<TextLayoutResult>(1) }
    BasicText(
        text, Modifier.layout { it, room ->
            val words = it.measure(room)
            val wide = lines[0]?.let { l -> ceil((0 until l.lineCount).maxOf { n -> l.getLineRight(n) - l.getLineLeft(n) }).toInt() } ?: words.width
            layout(wide.coerceIn(room.minWidth, words.width), words.height) { words.place(0, 0) }
        },
        style = style.copy(lineBreak = LineBreak.Heading), maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { lines[0] = it },
    )
}

/** Where it stands in its column can change: it goes there. */
@Composable
private fun Modifier.glides(): Modifier {
    val scope = rememberCoroutineScope()
    var to by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val at = remember { arrayOfNulls<Animatable<Int, AnimationVector1D>>(1) }
    return onPlaced { to = it.positionInParent().y.roundToInt() }.offset {
        val y = to
        if (y == Int.MIN_VALUE) return@offset IntOffset.Zero
        val now = at[0] ?: Animatable(y, Int.VectorConverter).also { at[0] = it }
        if (now.targetValue != y) scope.launch { now.animateTo(y, spring(1f, 440f)) }
        IntOffset(0, now.value - y)
    }
}

/**
 * The notices of a [GlassScreen], over everything else on it, windows too: [GlassOverlay] draws them last. [behind] is what their glass
 * samples. The box is always there, or all glass on the screen would be drawn anew when a notice comes.
 */
@Composable
internal fun NoticeLayer(overlay: GlassOverlay, behind: Backdrop) {
    val picture = rememberGraphicsLayer()
    remember(picture) { overlay.notice = picture }
    WatchBattery()
    WatchNotices()
    Box(
        Modifier.fillMaxSize().zIndex(2f)
            .drawWithContent { picture.record { this@drawWithContent.drawContent() } }
            .graphicsLayer(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier.windowInsetsPadding(withoutKeyboard()).padding(top = NoticeLook.Top.dp).layout { it, room ->
                val wide = NoticeLook.width(room.maxWidth.toDp().value.toInt()).dp.roundToPx()
                val pill = it.measure(room.copy(minWidth = 0, maxWidth = wide.coerceAtLeast(0)))
                layout(pill.width, pill.height) { pill.place(0, 0) }
            },
        ) {
            // From the top: what the screen is busy with, the battery, and what is only a few words
            ProvideGlassBackdrop(behind) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(NoticeLook.Apart.dp)) {
                Appear(overlay.busy, rise = -NoticeLook.Drop.dp) { BusyPill(it) }
                Appear(LowBattery.onScreens, Modifier.glides(), rise = -NoticeLook.Drop.dp) { percent ->
                    val (title, text) = LowBattery.words(LocalContext.current, percent)
                    NoticePill(title, text, LowBattery::close) {
                        val battery = remember { BatteryPicture() }
                        Canvas(Modifier.size((BatteryPicture.WIDTH * NoticeLook.Battery).dp, (BatteryPicture.HEIGHT * NoticeLook.Battery).dp)) {
                            battery.draw(drawContext.canvas.nativeCanvas, NoticeLook.Battery.dp.toPx(), Battery(percent, false))
                        }
                    }
                }
                Appear(Notice.onScreens, Modifier.glides(), rise = -NoticeLook.Drop.dp) { ShortNotice(it) }
            } }
        }
    }
}

/** While this screen is up, the warning that the battery is low comes on it. */
@Composable
private fun WatchBattery() {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Its time would run while the app is still starting
        steadyFrames()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val watch = LowBattery.Watch(context.applicationContext, LowBattery.screens) { percent -> view.read(LowBattery.words(context, percent)) }
            watch.start()
            try { awaitCancellation() } finally { watch.stop() }
        }
    }
}

/** This screen is there for what is said ([Notice]), and reads it out. */
@Composable
private fun WatchNotices() {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Notice.screenCame()
            try {
                snapshotFlow { Notice.onScreens }.collect { said ->
                    if (said != null && !said.read) { said.read = true; view.read(said.text) }
                }
            } finally { Notice.screenWent() }
        }
    }
}

/** For the screen reader: the focus does not go to a notice. */
@Suppress("DEPRECATION")
internal fun android.view.View.read(words: String) = announceForAccessibility(words)

internal fun android.view.View.read(words: Pair<String, String>) = read("${words.first}. ${words.second}")
