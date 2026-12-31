package com.limelight.ui.glass

// No reference: the layout is the user's own pick from the prototype (canvas row "8. 상단 바 · G+H",
// status line variant 2), modelled on the iPad status bar and large titles and on the Mac's
// Control Center. Looked in the Kyant catalog, DELOS-STREAM and Artemis: none has an app-drawn
// status bar. See docs/ui/상단-바.md.

import android.app.Activity
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.limelight.R
import com.limelight.ui.glass.liquid.EdgeLine
import com.limelight.ui.glass.liquid.SharedPill
import com.limelight.ui.glass.liquid.rememberCardPress
import com.limelight.ui.intro.LocalStartupRevealed
import com.limelight.ui.status.Battery
import com.limelight.ui.status.BatteryPicture
import com.limelight.ui.status.SessionControl
import com.limelight.utils.NetworkProfileDetector
import com.limelight.utils.ServerHelper
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/** Hides the system status bar (a swipe from the top shows it for a moment); the app draws its own. */
fun hideSystemStatusBar(activity: Activity) {
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars())
}

/** Up to Android 10 the keyboard brings the system's status bar back, and it stays when the keyboard has gone (seen on 7.0). */
@Composable
internal fun StatusBarStaysHidden() {
    if (Build.VERSION.SDK_INT >= 30) return
    val activity = LocalActivity.current ?: return
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    LaunchedEffect(activity, keyboard, density) {
        // Not at the start: the screen has hidden it itself
        snapshotFlow { keyboard.getBottom(density) > 0 }.drop(1).collect { hideSystemStatusBar(activity) }
    }
}

private val NetLocal = Color(0xFF30D158)
private val NetRemote = Color(0xFF5E5CE6)
private val NetMetered = Color(0xFFFF9F0A)
private val LineShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 6f)
private val LineStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, shadow = LineShadow, fontFeatureSettings = "tnum")
/** The open panel's: the screen behind goes a little darker (prototype .16), so the pieces stand out. */
private const val PanelDim = 0.16f

/** White as long as it is not known which network this is (user, 2026-12-24). */
internal fun DalbitStatus.netColor(): Color = when {
    transport == Transport.None -> GlassColors.T3
    network == NetworkProfileDetector.PROFILE_UNKNOWN -> Color.White
    network == NetworkProfileDetector.PROFILE_LOCAL -> NetLocal
    network == NetworkProfileDetector.PROFILE_METERED -> NetMetered
    else -> NetRemote
}

@DrawableRes
internal fun Transport.icon(): Int = when (this) {
    Transport.Wifi -> R.drawable.gl_ic_wifi
    Transport.Ethernet -> R.drawable.gl_ic_ethernet
    Transport.Cellular -> R.drawable.gl_ic_cellular
    Transport.None -> R.drawable.gl_ic_unlink
}

private val PanelSpring = calmSpring(0.3f)
private val SearchSpring = calmSpring(0.3f)

/**
 * The top of every screen but the stream: the status line, then the screen's large title row.
 * Put it in a full-size box inside the safe insets, above the content: when the status line's right end is
 * tapped, the pieces of the [StatusPanel] stand below it, over the darkened screen.
 * @param about what the screen is about just now, beside the title: it may change or go while that stays.
 * @param below where the down key goes from the title row, for content that goes on behind the bar: that is not below it.
 */
@Composable
internal fun BoxScope.DalbitTopBar(
    status: DalbitStatus,
    title: String,
    about: String? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "",
    home: Boolean = false,
    search: BarSearch? = null,
    below: FocusRequester? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    JoinScreens()
    var open by remember { mutableStateOf(false) }
    BackHandler(enabled = open) { open = false }
    // How far the panel is out: 1 when it stands. Drawn from, never composed from
    val out = remember { Animatable(0f) }
    val up by remember { derivedStateOf { open || out.value > 0f } }
    var layer by remember { mutableStateOf<GlassLayer?>(null) }
    val activity = LocalActivity.current
    val overlay = LocalGlassOverlay.current
    val pill = remember { FocusRequester() }
    val input = LocalInputModeManager.current
    if (up && overlay != null) DisposableEffect(overlay) {
        val session = activity?.let(::SessionControl)
        fun leave(then: () -> Unit) { if (open) { open = false; then() } }
        val panel = PanelActions(
            networkTest = { leave { activity?.let(ServerHelper::doNetworkTest) } },
            resume = { leave { status.pc?.let { session?.resume(it) } } },
            quit = { leave { status.pc?.let { session?.quit(it) } } },
        )
        layer = GlassLayer(modal = false) { StatusPanelLayer(status, panel, open, { out.value }) { open = false } }.also {
            it.live = open
            overlay.layers += it
        }
        onDispose {
            layer?.let { overlay.layers -= it }
            layer = null
        }
    }
    LaunchedEffect(open) {
        layer?.live = open
        if (!open && up && input.inputMode == InputMode.Keyboard) pill.requestFocus()
        // The first frames with the panel in them come late
        if (open && out.value == 0f) steadyFrames()
        out.animateTo(if (open) 1f else 0f, PanelSpring)
    }
    // The status line comes first for the keyboard, and is drawn over what darkens the rest
    LimitTextScale { Box(with(LocalScreenMotion.current) { if (this != null) Modifier.zIndex(1f).still() else Modifier.zIndex(1f) }) { StatusLine(status, pill, { out.value }) { open = !open } } }
    // The screens start at a fixed distance below the bar
    LimitTextScale {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 48.dp).height(52.dp)
                .then(if (below != null) Modifier.focusProperties { down = below } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                GlassIconButton(R.drawable.gl_ic_back, backLabel, onBack, size = 52.dp, iconSize = 24.dp)
            }
            TitleRow(title, about, home, inset = onBack == null, search, open, { out.value }, actions)
        }
    }
    // Beyond the safe insets this box ends at: the whole window
    if (up) Box(Modifier.matchParentSize().drawBehind {
        val more = 400.dp.toPx()
        drawRect(Color.Black.copy(alpha = PanelDim * out.value), Offset(-more, -more), Size(size.width + more * 2, size.height + more * 2))
    })
}

/** The action a [BarSearch] grows out of: put [here] on it. While the field is out, it is the button. */
@Stable
internal class SearchButton(open: Boolean) {
    /** How far the field is out, 1 when it has the whole row. */
    val wide = Animatable(if (open) 1f else 0f)
    val out by derivedStateOf { wide.value > 0f }
    private val place = PopupButton()
    val here = place.here.graphicsLayer { alpha = if (out) 0f else 1f }
    val bounds: Rect? get() = place.bounds
}

/** A search in the place of the title and the actions. [field] is as large as it is just now; `out` is to be read while drawing. */
internal class BarSearch(val open: Boolean, val button: SearchButton, val field: @Composable (out: () -> Float) -> Unit)

/** What is beside the back button. [panel] is how far the status panel is out, which stands over it. */
@Composable
private fun RowScope.TitleRow(
    title: String, about: String?, home: Boolean, inset: Boolean, search: BarSearch?, panelOpen: Boolean, panel: () -> Float,
    actions: (@Composable RowScope.() -> Unit)?,
) {
    val searching = search?.open == true
    val button = search?.button
    if (button != null) LaunchedEffect(button, searching) {
        // The first frames with the field and the keyboard come late
        if (searching && button.wide.value == 0f) steadyFrames()
        button.wide.animateTo(if (searching) 1f else 0f, SearchSpring)
    }
    // Its text would show between the panel's pieces
    @Composable fun Modifier.aside() = fade { 1f - part(panel(), 0f, 0.7f) }.focusProperties { if (panelOpen) canFocus = false }
    val row = remember { PopupButton() }
    Box(Modifier.weight(1f).fillMaxHeight().then(row.here)) {
        Row(
            Modifier
                .fillMaxSize()
                .then(if (button != null) Modifier.fade { 1f - part(button.wide.value, 0f, 0.45f) } else Modifier)
                .then(if (searching) Modifier.clearAndSetSemantics {} else Modifier)
                .focusProperties { if (searching) canFocus = false },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val style = TextStyle(
                fontSize = if (home) 40.sp else 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 10f),
            )
            // Takes the row's free width, so the actions sit at its right end (prototype: a flex-grow spacer).
            // Enlarged text may stand over the row's edge a little, there is room above and below
            Row(Modifier.weight(1f).wrapContentHeight(unbounded = true)) {
                BasicText(
                    title, Modifier.alignByBaseline().melt(title).padding(start = if (inset) 6.dp else 0.dp),
                    style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    about?.let { "· $it" }.orEmpty(),
                    Modifier.weight(1f).alignByBaseline().melt(about, spring = QuickSpring, haze = 6.dp).padding(start = 12.dp),
                    style = style.copy(fontWeight = FontWeight.Medium, color = GlassColors.T2), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (actions != null) JoinedRow(Modifier.aside(), off = { search?.button?.out == true }, content = actions)
        }
        if (search != null && (searching || search.button.out)) Box(
            Modifier
                // On its way back it is under the actions, which can be pressed again
                .zIndex(if (searching) 1f else -1f)
                .then(if (searching) Modifier.pointerInput(Unit) {} else Modifier)
                .aside()
                .layout { measurable, constraints ->
                    val full = constraints.maxWidth
                    val p = search.button.wide.value
                    val from = search.button.bounds?.translate(-(row.bounds?.left ?: 0f), 0f)
                    // Over what is to its right only when that has faded
                    val left = lerp(from?.left ?: 0f, 0f, p).fastRoundToInt()
                    val right = lerp(from?.right ?: full.toFloat(), full.toFloat(), part(p, 0.4f, 1f)).fastRoundToInt()
                    val field = measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), constraints.maxHeight))
                    layout(full, constraints.maxHeight) { field.place(left, 0) }
                },
        ) { search.field { search.button.wide.value } }
    }
}

@Composable
private fun StatusLine(status: DalbitStatus, pill: FocusRequester, lit: () -> Float, onToggle: () -> Unit) {
    val context = LocalContext.current
    val locale = remember { Locale.getDefault() }
    val datePattern = remember(locale) { DateFormat.getBestDateTimePattern(locale, "MMMdEEE") }
    val time = remember(status.now) { DateFormat.getTimeFormat(context).format(Date(status.now)) }
    val date = remember(status.now, datePattern) { DateFormat.format(datePattern, status.now).toString() }
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).height(32.dp).padding(start = 28.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(time, style = LineStyle, maxLines = 1)
        BasicText(date, style = LineStyle.copy(fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f)), maxLines = 1)
        Spacer(Modifier.weight(1f))
        val desc = stringResource(R.string.topbar_status_desc)
        val press = rememberCardPress(alone = false)
        val line = remember { EdgeLine(GlassShapes.Pill) }
        val paint = remember { Paint() }
        // The pill is 28dp high; what takes the tap is 48dp, from the screen's edge to the title row
        Box(
            Modifier
                .requiredHeight(48.dp)
                .offset(y = 2.dp)
                .semantics { contentDescription = desc }
                .focusRequester(pill)
                .clickable(press.source, indication = null, onClick = onToggle)
                .hovers(press.light::hover),
            contentAlignment = Alignment.Center,
        ) { Row(
            Modifier
                .offset(y = (-2).dp)
                .height(28.dp)
                .focusRing(GlassShapes.Pill, press.source)
                .clip(GlassShapes.Pill)
                .then(press.light.over(GlassShapes.Pill))
                .drawBehind {
                    val p = lit()
                    if (p == 0f) return@drawBehind
                    drawOutline(SharedPill.createOutline(size, layoutDirection, this), Color.White, alpha = 0.30f * p)
                    paint.color = Color.White.copy(alpha = 0.45f * p)
                    with(line) { draw(0f, 1.dp.toPx(), paint) }
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlowIcon(status.transport.icon(), status.netColor(), 19.dp)
            status.battery?.let { battery ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText("${battery.percent}%", style = LineStyle, maxLines = 1)
                    BatteryIcon(battery)
                }
            }
        } }
    }
}

/** The connection icon in the network's colour, glowing (prototype: two drop shadows, 3 and 9 px). */
@Composable
private fun GlowIcon(@DrawableRes icon: Int, color: Color, size: androidx.compose.ui.unit.Dp) {
    val activity = LocalActivity.current
    val startupRevealed = LocalStartupRevealed.current
    val waitForReveal = activity == null || animationsOn(activity)
    val revealed by remember(startupRevealed) { derivedStateOf { startupRevealed() } }
    val shownColor = if (waitForReveal && !revealed) Color.White else color
    Box(Modifier.inked(shownColor, bleed = 24.dp) { netOrigin() }, contentAlignment = Alignment.Center) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Static blurs of a 16dp glyph, cached in their layers: they stay white, the colour comes over them
            GlassIcon(icon, size, Color.White, Modifier.blur(9.dp, BlurredEdgeTreatment.Unbounded).alpha(0.6f))
            GlassIcon(icon, size, Color.White, Modifier.blur(3.dp, BlurredEdgeTreatment.Unbounded).alpha(0.95f))
        }
        GlassIcon(icon, size, Color.White)
    }
}

/** The dot of the Wi-Fi icon: a new colour spreads from it along the waves. */
internal fun DrawScope.netOrigin() = Offset(size.width / 2, size.height * 0.8f)

/**
 * The bolt pops out when the charger comes, and once when a screen opens on one: after the screen is there, not on its way.
 * The battery is drawn alone for it, but glass over it is made anew on each frame: under a window that came with the screen it is just there.
 */
@Composable
private fun BatteryIcon(battery: Battery) {
    val activity = LocalActivity.current
    val startupRevealed = LocalStartupRevealed.current
    val picture = remember { BatteryPicture() }
    val time = remember(battery.charging) {
        Animatable(if (battery.charging && (activity == null || animationsOn(activity))) 0f else BatteryPicture.REST)
    }
    val screen = LocalScreenMotion.current
    val overlay = LocalGlassOverlay.current
    val opening = remember { booleanArrayOf(true) }
    LaunchedEffect(time) {
        val opens = opening[0]
        opening[0] = false
        if (time.value == BatteryPicture.REST) return@LaunchedEffect
        // Wait until the launch splash clears so the charging bolt pop-out plays visibly.
        snapshotFlow { startupRevealed() }.first { it }
        // Not in the first frames of a screen, which come late
        steadyFrames()
        if (opens) {
            screen?.arrived()
            if (overlay?.layers?.isNotEmpty() == true) {
                time.snapTo(BatteryPicture.REST)
                return@LaunchedEffect
            }
        }
        time.animateTo(BatteryPicture.REST, tween(BatteryPicture.REST.toInt(), easing = LinearEasing))
    }
    Canvas(Modifier.size(BatteryPicture.WIDTH.dp, BatteryPicture.HEIGHT.dp).graphicsLayer()) {
        picture.draw(drawContext.canvas.nativeCanvas, 1.dp.toPx(), battery, time.value)
    }
}
