package com.limelight.ui.glass

// No reference: the layout is the user's own pick from the prototype (canvas row "8. 상단 바 · G+H",
// status line variant 2), modelled on the iPad status bar and large titles and on the Mac's
// Control Center. Looked in the Kyant catalog, DELOS-STREAM and Artemis: none has an app-drawn
// status bar. See liquid-glass-plan.md §9.

import android.app.Activity
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.limelight.R
import com.limelight.ui.status.SessionControl
import com.limelight.utils.NetworkProfileDetector
import com.limelight.utils.ServerHelper
import java.util.Date
import java.util.Locale

/** Hides the system status bar (a swipe from the top shows it for a moment); the app draws its own. */
fun hideSystemStatusBar(activity: Activity) {
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars())
}

private val NetLocal = Color(0xFF30D158)
private val NetRemote = Color(0xFF5E5CE6)
private val NetMetered = Color(0xFFFF9F0A)
private val Danger = Color(0xFFFF453A)
private val LineShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 6f)
private val LineStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, shadow = LineShadow, fontFeatureSettings = "tnum")
/** The open panel's: the screen behind goes a little darker (prototype .16), so the pieces stand out. */
private const val PanelDim = 0.16f

internal fun DalbitStatus.netColor(): Color = when {
    transport == Transport.None -> GlassColors.T3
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

/**
 * The top of every screen but the stream: the status line, then the screen's large title row.
 * Put it in a full-size box inside the safe insets, above the content: when the status line's right end is
 * tapped, the pieces of the [StatusPanel] stand below it, over the darkened screen.
 *
 * @param row takes the place of the title row: back button, title and actions
 */
@Composable
fun BoxScope.DalbitTopBar(
    status: DalbitStatus,
    title: String,
    onBack: (() -> Unit)? = null,
    backLabel: String = "",
    home: Boolean = false,
    row: (@Composable RowScope.() -> Unit)? = null,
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
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 48.dp).height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (row != null) return@Row row()
            if (onBack != null) {
                GlassIconButton(R.drawable.gl_ic_back, backLabel, onBack, size = 52.dp, iconSize = 24.dp)
            }
            BasicText(
                title,
                // Takes the row's free width, so the actions sit at its right end (prototype: a flex-grow spacer).
                // Enlarged text may stand over the row's edge a little, there is room above and below
                Modifier.weight(1f).wrapContentHeight(unbounded = true).padding(start = if (onBack == null) 6.dp else 0.dp),
                style = TextStyle(
                    fontSize = if (home) 40.sp else 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                    color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 10f),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Its text would show between the panel's pieces
            if (actions != null) Row(
                Modifier.graphicsLayer { alpha = 1f - part(out.value, 0f, 0.7f) }.focusProperties { canFocus = !open },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = actions,
            )
        }
    }
    // Beyond the safe insets this box ends at: the whole window
    if (up) Box(Modifier.matchParentSize().drawBehind {
        val more = 400.dp.toPx()
        drawRect(Color.Black.copy(alpha = PanelDim * out.value), Offset(-more, -more), Size(size.width + more * 2, size.height + more * 2))
    })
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
        val source = remember { MutableInteractionSource() }
        // The pill is 28dp high; what takes the tap is 48dp, from the screen's edge to the title row
        Box(
            Modifier
                .requiredHeight(48.dp)
                .offset(y = 2.dp)
                .semantics { contentDescription = desc }
                .focusRequester(pill)
                .clickable(source, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) { Row(
            Modifier
                .offset(y = (-2).dp)
                .height(28.dp)
                .focusRing(GlassShapes.Pill, source)
                .clip(GlassShapes.Pill)
                .indication(source, LocalIndication.current)
                .drawBehind {
                    val p = lit()
                    if (p == 0f) return@drawBehind
                    val edge = 1.dp.toPx()
                    drawRoundRect(Color.White.copy(alpha = 0.30f * p), cornerRadius = CornerRadius(size.height / 2))
                    drawRoundRect(
                        Color.White.copy(alpha = 0.45f * p), Offset(edge / 2, edge / 2), Size(size.width - edge, size.height - edge),
                        CornerRadius((size.height - edge) / 2), Stroke(edge),
                    )
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlowIcon(status.transport.icon(), status.netColor(), 19.dp)
            if (status.battery >= 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText("${status.battery}%", style = LineStyle, maxLines = 1)
                    BatteryIcon(status.battery, status.batteryStatus)
                }
            }
        } }
    }
}

/** The connection icon in the network's colour, glowing (prototype: two drop shadows, 3 and 9 px). */
@Composable
private fun GlowIcon(@DrawableRes icon: Int, color: Color, size: androidx.compose.ui.unit.Dp) {
    Box(contentAlignment = Alignment.Center) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Static blurs of a 16dp glyph, cached in their layers: redrawn only when the colour changes
            GlassIcon(icon, size, color, Modifier.blur(9.dp, BlurredEdgeTreatment.Unbounded).alpha(0.6f))
            GlassIcon(icon, size, color, Modifier.blur(3.dp, BlurredEdgeTreatment.Unbounded).alpha(0.95f))
        }
        GlassIcon(icon, size, color)
    }
}

/**
 * 30×15 battery: an outline, the fill to the level, the nub; red when low, green while charging.
 * The fill's corners share the outline's centre (radius = outer radius − inset), so both curve
 * together; the level cuts it with a straight edge (rounded only where the cut meets the curve).
 */
@Composable
private fun BatteryIcon(level: Int, state: Int, modifier: Modifier = Modifier) {
    val charging = state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL
    val fill = when {
        charging -> NetLocal
        level <= 20 -> Danger
        else -> Color.White
    }
    Canvas(modifier.size(width = 34.dp, height = 15.dp)) {
        val w = 30.dp.toPx()
        val h = size.height
        val stroke = 1.5.dp.toPx()
        val outerR = 4.5.dp.toPx()
        val rim = Color.White.copy(alpha = 0.85f)
        // A stroke is centred on its path: the path's radius is the outer radius less half the stroke
        drawRoundRect(rim, Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(outerR - stroke / 2), style = Stroke(stroke))
        val inset = 2.5.dp.toPx()
        val innerW = w - inset * 2
        val innerH = h - inset * 2
        val filled = innerW * (level.coerceIn(0, 100) / 100f)
        // As Android's own battery (SettingsLib ThemedBatteryDrawable): the whole inner shape,
        // concentric with the outline, cut at the level by a straight edge
        clipRect(left = inset, top = 0f, right = inset + filled, bottom = h) {
            drawRoundRect(fill, Offset(inset, inset), Size(innerW, innerH), CornerRadius(outerR - inset))
        }
        val nubH = 6.dp.toPx()
        drawRoundRect(rim, Offset(w + 1.dp.toPx(), (h - nubH) / 2), Size(2.5.dp.toPx(), nubH), CornerRadius(1.dp.toPx()))
    }
}
