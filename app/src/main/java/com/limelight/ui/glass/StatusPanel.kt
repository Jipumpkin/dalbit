// The separate glass pieces and their grid follow the Kyant catalog's ControlCenterContent (Apache-2.0). Changes: the
// pieces and their contents are the user's design (canvas row "8. 상단 바 · G+H 펼침", TopGHPcOpen/TopGHAppOpen), they
// blur what is right behind them, and they shrink together where a phone held sideways has too little height.
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.ui.glass.liquid.liquidClickable
import com.limelight.ui.glass.liquid.liquidPress
import com.limelight.ui.glass.liquid.rememberLiquidPress
import com.limelight.ui.status.DeviceStatus
import com.limelight.ui.status.Latency
import com.limelight.ui.status.StatusPcs
import com.limelight.utils.NetworkPresetPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What can be pressed in the status panel. */
internal class PanelActions(val networkTest: () -> Unit, val resume: () -> Unit, val quit: () -> Unit)

private val Cell = 92.dp
private val Gap = 16.dp
private val Side = Cell * 4 + Gap * 3
/** Below the status line, its right end in line with the status button's. */
private val PanelTop = 46.dp
private val PanelEnd = 16.dp

// Squircles: they look like arcs of 46 and 33 dp
private val SessionCorner = 77.dp
private val LatencyCorner = 41.dp

// As the status line's: a white cover behind a piece still leaves the text an edge
private val TextShadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 8f)
private val Name = GlassType.Label.copy(fontWeight = FontWeight.Bold, shadow = TextShadow)
private val Detail = GlassType.Small.copy(color = Color.White.copy(alpha = 0.9f), shadow = TextShadow)
private val Value = Name.copy(fontSize = 14.sp, lineHeight = 18.sp)
private val Caption = GlassType.Cap.copy(fontSize = 11.sp, lineHeight = 14.sp, color = Detail.color, shadow = TextShadow)
/** Paler than [GlassColors.DangerText], which is made for the darker menus: small text over covers of any colour. */
private val QuitText = Color(0xFFFFADA8)
private val Dim = Color.White.copy(alpha = 0.45f)
/** The prototype's light from the top left, over the darkened glass. */
private val Sheen = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.20f), 0.55f to Color.White.copy(alpha = 0.07f), 1f to Color.White.copy(alpha = 0.13f),
)
private val QuietSheen = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.10f)))

/**
 * How large the pieces are drawn: whole when they fit, else as large as fits, but never so small that the text at
 * [font] times its size leaves them; what is missing then is scrolled.
 */
internal fun panelScale(width: Dp, height: Dp, font: Float): Float {
    val least = (0.78f + (font - 1f) * 0.55f).coerceIn(0.78f, 1f)
    return minOf(1f, width / Side, maxOf(height / Side, least))
}

/**
 * The state of the device, the network and the session as separate pieces of glass, without a card around them. Nothing
 * here changes a setting. Fills its parent and stands at its top right.
 */
@Composable
internal fun StatusPanel(status: DalbitStatus, actions: PanelActions) {
    val pc = status.pc
    val context = LocalContext.current
    LaunchedEffect(pc?.uuid) { pc?.let { StatusPcs.refresh(context.applicationContext, it) } }
    LaunchedEffect(pc?.uuid, pc?.target) { status.watch(pc?.target) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(start = PanelEnd, top = PanelTop, end = PanelEnd), Alignment.TopEnd) {
        val font = LocalDensity.current.fontScale.coerceAtMost(BarTextScale)
        val room = maxHeight - PanelEnd
        val s = panelScale(maxWidth, room, font)
        val title = stringResource(R.string.topbar_panel)
        LimitTextScale {
            Column(
                Modifier
                    .width(Side * s)
                    // Only when it has to: a scroll area cuts the shadows above and below it
                    .then(if (Side * s > room) Modifier.verticalScroll(rememberScrollState()).padding(bottom = PanelEnd) else Modifier)
                    .semantics { paneTitle = title }
                    // Beside and between the pieces is still the panel: only a tap outside closes it
                    .pointerInput(Unit) { detectTapGestures { } },
                verticalArrangement = Arrangement.spacedBy(Gap * s),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(Gap * s)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap * s)) {
                        NetworkPiece(status, s)
                        TestPiece(actions.networkTest, s)
                    }
                    SessionPiece(status, actions, s, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Gap * s)) { Circles(status.device, s) }
                LatencyPiece(status, s)
            }
        }
    }
}

/** A capsule of two cells: a round icon, a name and a line under it. */
@Composable
private fun Capsule(modifier: Modifier, s: Float, icon: @Composable () -> Unit, name: String, detail: String) {
    Row(
        modifier.fillMaxWidth().height(Cell * s).padding(start = 20.dp * s, end = 8.dp * s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp * s),
    ) {
        icon()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp * s)) {
            GlassText(name, Name, maxLines = 2)
            GlassText(detail, Detail, maxLines = 2)
        }
    }
}

@Composable
private fun NetworkPiece(status: DalbitStatus, s: Float) {
    val context = LocalContext.current
    val none = status.transport == Transport.None
    val link = when (status.transport) {
        Transport.Wifi -> DeviceStatus.band(status.device.wifiMhz) ?: stringResource(R.string.topbar_transport_wifi)
        Transport.Ethernet -> stringResource(R.string.topbar_transport_ethernet)
        Transport.Cellular -> stringResource(R.string.topbar_transport_cellular)
        Transport.None -> "–"
    }
    val mean = Latency.of(status.latency)?.mean
    Capsule(
        Modifier.glass(GlassShapes.Pill, GlassKind.Piece, sheen = Sheen).semantics(mergeDescendants = true) {}, s,
        icon = {
            Box(Modifier.size(52.dp * s).clip(GlassShapes.Pill).background(Color.White), contentAlignment = Alignment.Center) {
                GlassIcon(status.transport.icon(), 26.dp * s, status.netColor().onWhite())
            }
        },
        name = if (none) stringResource(R.string.topbar_transport_none) else NetworkPresetPicker.getNetworkName(context, status.network),
        detail = if (none || mean == null) link else stringResource(R.string.topbar_link_latency, link, mean),
    )
}

/** The network colours are made for dark ground; on the white disc they are taken a third darker (prototype #1E9E43). */
private fun Color.onWhite() = Color(red * 0.72f, green * 0.72f, blue * 0.82f, 1f)

@Composable
private fun TestPiece(onClick: () -> Unit, s: Float) {
    val press = rememberLiquidPress()
    Capsule(
        Modifier.glass(GlassShapes.Pill, GlassKind.Piece, sheen = Sheen, layerBlock = { liquidPress(press) }).liquidClickable(press, onClick), s,
        icon = {
            Box(Modifier.size(52.dp * s).clip(GlassShapes.Pill).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                GlassIcon(R.drawable.gl_ic_gauge, 26.dp * s)
            }
        },
        name = stringResource(R.string.topbar_test), detail = stringResource(R.string.topbar_test_start),
    )
}

@Composable
private fun SessionPiece(status: DalbitStatus, actions: PanelActions, s: Float, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val pc = status.pc
    val running = pc != null && pc.runningId != 0
    val app by produceState<String?>(null, pc?.uuid, pc?.runningId) {
        value = if (pc == null || !running) null else withContext(Dispatchers.IO) { StatusPcs.app(context, pc.uuid, pc.runningId)?.appName }
    }
    val shown = if (running) 1f else 0.4f
    Column(
        modifier.height((Cell * 2 + Gap) * s).glass(RoundedRectangle(SessionCorner * s), GlassKind.Piece, sheen = Sheen)
            .padding(start = 22.dp * s, top = 22.dp * s, bottom = 14.dp * s),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            Modifier.size(54.dp * s).alpha(shown).clip(RoundedRectangle(16.dp * s)).background(Color.White.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { GlassIcon(R.drawable.gl_ic_monitor, 28.dp * s) }
        // The edge is straight at this height, so a long name may come closer to it than the rest
        Column(Modifier.padding(end = 10.dp * s).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp * s)) {
            GlassText(
                when {
                    !running -> stringResource(R.string.topbar_session_none)
                    app == null -> stringResource(R.string.pcs_status_running)
                    else -> stringResource(R.string.topbar_session_running, app!!)
                },
                Name, maxLines = 1,
            )
            GlassText(pc?.name ?: stringResource(R.string.topbar_no_pc), Detail, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().padding(end = 22.dp * s).alpha(shown), horizontalArrangement = Arrangement.SpaceEvenly) {
            SessionButton(R.drawable.gl_ic_play, stringResource(R.string.applist_verb_resume), stringResource(R.string.pcs_btn_resume), Color.White, running, s, actions.resume)
            SessionButton(R.drawable.gl_ic_power, stringResource(R.string.action_quit), stringResource(R.string.applist_menu_quit), QuitText, running, s, actions.quit)
        }
    }
}

@Composable
private fun SessionButton(@DrawableRes icon: Int, text: String, label: String, color: Color, enabled: Boolean, s: Float, onClick: () -> Unit) {
    Column(
        Modifier.size((52.dp * s).coerceAtLeast(48.dp)).pressable(onClick, enabled, label = label, shape = RoundedRectangle(16.dp)),
        verticalArrangement = Arrangement.spacedBy(5.dp * s, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassIcon(icon, 22.dp * s, color)
        GlassText(text, Caption.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Circles(device: DeviceStatus, s: Float) {
    @Composable
    fun circle(@DrawableRes icon: Int, value: String?, name: Int, bad: Boolean) =
        Circle(icon, value, stringResource(name), bad, s, Modifier.weight(1f))

    circle(
        R.drawable.gl_ic_gamepad,
        if (device.controllers == 0) stringResource(R.string.topbar_pad_none) else device.controllerBattery?.let { "$it%" },
        R.string.topbar_pad, device.batteryLow,
    )
    circle(
        R.drawable.gl_ic_signal,
        device.wifiDbm?.let {
            stringResource(
                when {
                    device.signalWeak -> R.string.topbar_signal_weak
                    it >= DeviceStatus.GOOD_DBM -> R.string.topbar_signal_good
                    else -> R.string.topbar_signal_fair
                },
            )
        },
        R.string.topbar_signal, device.signalWeak,
    )
    circle(R.drawable.gl_ic_monitor, device.refreshHz?.let { "${it}Hz" }, R.string.topbar_display, device.displaySlow)
    circle(
        R.drawable.gl_ic_thermo,
        device.thermal?.let { stringResource(if (device.hot) R.string.topbar_temp_hot else R.string.topbar_temp_normal) },
        R.string.topbar_temp, device.hot,
    )
}

/** One value of the device. It cannot be pressed, so its rim is weaker. Without a [value] a faint dash stands in. */
@Composable
private fun Circle(@DrawableRes icon: Int, value: String?, name: String, bad: Boolean, s: Float, modifier: Modifier) {
    val color = if (bad) GlassColors.WarnText else Color.White
    Column(
        modifier.height(Cell * s).glass(GlassShapes.Pill, GlassKind.Piece, sheen = QuietSheen, quiet = true).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp * s, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassIcon(icon, 24.dp * s, color)
        GlassText(
            value ?: "–", Value, color = if (value == null) Dim else color, maxLines = 1,
        )
        GlassText(name, Caption, maxLines = 1)
    }
}

/** The way to the PC, timed for ten seconds from when the panel opened. */
@Composable
private fun LatencyPiece(status: DalbitStatus, s: Float) {
    val sum = Latency.of(status.latency)
    val poor = sum?.poor == true
    val desc = stringResource(R.string.topbar_graph_desc)
    Row(
        Modifier.fillMaxWidth().height(Cell * s).glass(RoundedRectangle(LatencyCorner * s), GlassKind.Piece, sheen = Sheen)
            .semantics(mergeDescendants = true) {}.padding(horizontal = 26.dp * s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp * s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp * s)) {
            GlassText(stringResource(R.string.topbar_latency), Name, maxLines = 1)
            GlassText(
                when {
                    sum != null -> stringResource(R.string.topbar_latency_value, sum.mean, sum.jitter)
                    status.reach == Reach.Measuring -> stringResource(R.string.topbar_latency_measuring)
                    status.reach == Reach.None -> stringResource(R.string.topbar_latency_none)
                    else -> "–"
                },
                Detail, color = if (poor) GlassColors.WarnText else Detail.color, maxLines = 2,
            )
        }
        val line = if (poor) GlassColors.WarnText else Color(0xFF5BE584)
        val lineWidth = 2.dp
        Canvas(Modifier.size(196.dp * s, 52.dp * s).semantics { contentDescription = desc }) {
            val ground = size.height - 0.5.dp.toPx()
            drawLine(Color.White.copy(alpha = 0.28f), Offset(0f, ground), Offset(size.width, ground), 1.dp.toPx())
            // Read here only: a new time redraws the graph
            val times = status.latency
            if (times.isEmpty()) return@Canvas
            // The prototype's 12 ms from bottom to top; higher when the times need it
            val top = maxOf(12f, times.max() * 1.15f)
            fun at(i: Int) = Offset(size.width * i / (DalbitStatus.SAMPLES - 1), ground - times[i] / top * (size.height * 46f / 52f))
            val path = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (i in 1 until times.size) lineTo(at(i).x, at(i).y)
            }
            val end = at(times.size - 1)
            val area = Path().apply {
                addPath(path)
                lineTo(end.x, ground)
                lineTo(0f, ground)
                close()
            }
            drawPath(area, line.copy(alpha = 0.16f))
            drawPath(path, line, style = Stroke(lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(line, 3.5.dp.toPx(), end)
        }
    }
}
