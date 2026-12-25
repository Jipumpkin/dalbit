// The look is the prototype ui-prototype/build/src/BatteryCharge.html; the glass is the status panel's, which stands over the same things.
// No reference: Kyant's catalog, DELOS-STREAM and vplus-ref have no notice of their own, only Android's toasts.
package com.limelight.ui.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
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
import kotlinx.coroutines.awaitCancellation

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

/**
 * The notices of a [GlassScreen], over everything else on it, windows too: [GlassOverlay] draws them last. [behind] is what their glass
 * samples. The box is always there, or all glass on the screen would be drawn anew when a notice comes.
 */
@Composable
internal fun NoticeLayer(overlay: GlassOverlay, behind: Backdrop) {
    val picture = rememberGraphicsLayer()
    remember(picture) { overlay.notice = picture }
    WatchBattery()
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
            ProvideGlassBackdrop(behind) {
                Appear(LowBattery.onScreens, rise = -NoticeLook.Drop.dp) { percent ->
                    val (title, text) = LowBattery.words(LocalContext.current, percent)
                    NoticePill(title, text, LowBattery::close) {
                        val battery = remember { BatteryPicture() }
                        Canvas(Modifier.size((BatteryPicture.WIDTH * NoticeLook.Battery).dp, (BatteryPicture.HEIGHT * NoticeLook.Battery).dp)) {
                            battery.draw(drawContext.canvas.nativeCanvas, NoticeLook.Battery.dp.toPx(), Battery(percent, false))
                        }
                    }
                }
            }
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

/** For the screen reader: the focus does not go to a notice. */
@Suppress("DEPRECATION")
internal fun android.view.View.read(words: Pair<String, String>) = announceForAccessibility("${words.first}. ${words.second}")
