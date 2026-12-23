package com.limelight.ui.glass

// No reference: the layout is the user's own pick from the prototype (canvas row "8. 상단 바 · G+H",
// status line variant 2), modelled on the iPad status bar and large titles and on the Mac's
// Control Center. Looked in the Kyant catalog, DELOS-STREAM and Artemis: none has an app-drawn
// status bar. See liquid-glass-plan.md §9.

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.utils.NetworkProfileDetector
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Hides the system status bar (a swipe from the top shows it for a moment); the app draws its own. */
fun hideSystemStatusBar(activity: Activity) {
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars())
}

enum class Transport { Wifi, Ethernet, Cellular, None }

/** A tile the screen adds to the status panel. */
@Immutable
data class StatusTile(val caption: String, val title: String, val sub: String? = null)

/**
 * What the status line shows. Each value changes only when the system says so (a minute passes,
 * the battery or the network changes), so a still screen draws no frames.
 */
@Stable
class DalbitStatus internal constructor(private val context: Context) {
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set
    var battery by mutableIntStateOf(-1)
        private set
    var batteryStatus by mutableIntStateOf(BatteryManager.BATTERY_STATUS_UNKNOWN)
        private set
    var transport by mutableStateOf(Transport.None)
        private set
    /** NetworkProfileDetector.PROFILE_*: towards the PC when the screen knows one. */
    var network by mutableIntStateOf(NetworkProfileDetector.PROFILE_REMOTE)
        private set
    /** Milliseconds to the PC: -1 not measured, -2 measuring, -3 not reachable. */
    var latency by mutableIntStateOf(-1)
        private set

    internal var target: () -> Pair<String, Int>? = { null }
    private val main = Handler(Looper.getMainLooper())
    private var worker: ExecutorService? = null

    internal fun start() {
        worker = Executors.newSingleThreadExecutor()
        refreshNetwork()
    }

    internal fun stop() {
        worker?.shutdownNow()
        worker = null
    }

    internal fun onIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                battery = if (level >= 0 && scale > 0) level * 100 / scale else -1
                batteryStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            }
            else -> now = System.currentTimeMillis()
        }
    }

    /** Works out the connection kind and the network class off the main thread. */
    fun refreshNetwork() {
        val w = worker ?: return
        w.execute {
            val t = currentTransport()
            val n = if (t == Transport.None) NetworkProfileDetector.PROFILE_REMOTE
            else NetworkProfileDetector.detect(context, target()?.first)
            main.post { transport = t; network = n }
        }
    }

    /** Times a TCP connection to the PC's HTTP port, off the main thread. */
    fun measureLatency() {
        val w = worker ?: return
        val t = target() ?: run { latency = -1; return }
        latency = -2
        w.execute {
            val ms = try {
                Socket().use { s ->
                    val start = System.nanoTime()
                    s.connect(InetSocketAddress(t.first, t.second), 1500)
                    ((System.nanoTime() - start) / 1_000_000).toInt().coerceAtLeast(1)
                }
            } catch (e: Exception) {
                -3
            }
            main.post { latency = ms }
        }
    }

    private fun currentTransport(): Transport {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return Transport.None
        val caps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        } else null
        if (caps == null) {
            @Suppress("DEPRECATION")
            val info = cm.activeNetworkInfo ?: return Transport.None
            @Suppress("DEPRECATION")
            return when (info.type) {
                ConnectivityManager.TYPE_WIFI -> Transport.Wifi
                ConnectivityManager.TYPE_ETHERNET -> Transport.Ethernet
                ConnectivityManager.TYPE_MOBILE -> Transport.Cellular
                else -> Transport.Wifi
            }
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.Ethernet
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.Cellular
            // A VPN alone: show the kind of link under it as Wi-Fi, the common case on a tablet
            else -> Transport.Wifi
        }
    }
}

/**
 * The status line's source. [target] is the PC's address and HTTP port when the screen has one:
 * it decides home network or not, and the panel times a connection to it.
 */
@Composable
fun rememberDalbitStatus(target: () -> Pair<String, Int>? = { null }): DalbitStatus {
    val context = LocalContext.current.applicationContext
    val status = remember { DalbitStatus(context) }
    val currentTarget by rememberUpdatedState(target)
    status.target = { currentTarget() }
    // The PC's address often arrives after the first composition (the list fills in as the PCs are
    // found): classify again when the address changes, or the line stays on the "no address" answer
    LaunchedEffect(status) {
        snapshotFlow { currentTarget()?.first }.distinctUntilChanged().collect { status.refreshNetwork() }
    }
    DisposableEffect(status) {
        status.start()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = status.onIntent(intent)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        // Battery is sticky: registering returns the current level at once
        context.registerReceiver(receiver, filter)?.let(status::onIntent)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = status.refreshNetwork()
            override fun onLost(network: Network) = status.refreshNetwork()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = status.refreshNetwork()
        }
        val registered = runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose {
            context.unregisterReceiver(receiver)
            if (registered) runCatching { cm.unregisterNetworkCallback(callback) }
            status.stop()
        }
    }
    return status
}

private val NetLocal = Color(0xFF30D158)
private val NetRemote = Color(0xFF5E5CE6)
private val NetMetered = Color(0xFFFF9F0A)
private val Danger = Color(0xFFFF453A)
private val LineShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), 6f)
private val LineStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, shadow = LineShadow, fontFeatureSettings = "tnum")
private val PanelShape = RoundedRectangle(34.dp)
private val PanelInset = 14.dp
private val TileShape = PanelShape.inner(PanelInset)

private fun DalbitStatus.netColor(): Color = when {
    transport == Transport.None -> GlassColors.T3
    network == NetworkProfileDetector.PROFILE_LOCAL -> NetLocal
    network == NetworkProfileDetector.PROFILE_METERED -> NetMetered
    else -> NetRemote
}

@DrawableRes
private fun Transport.icon(): Int = when (this) {
    Transport.Wifi -> R.drawable.gl_ic_wifi
    Transport.Ethernet -> R.drawable.gl_ic_ethernet
    Transport.Cellular -> R.drawable.gl_ic_cellular
    Transport.None -> R.drawable.gl_ic_unlink
}

/**
 * The top of every screen but the stream: the status line, then the screen's large title row.
 * Put it in a full-size box above the content: when the status line's right end is tapped, the
 * status panel drops from the top right over a scrim.
 *
 * @param tiles the screen's own tiles for the panel, after network and battery
 * @param row takes the place of the title row: back button, title and actions
 * @param onNetworkTest shows the panel's "network connection test" button
 */
@Composable
fun BoxScope.DalbitTopBar(
    status: DalbitStatus,
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "",
    home: Boolean = false,
    tiles: List<StatusTile> = emptyList(),
    onNetworkTest: (() -> Unit)? = null,
    row: (@Composable RowScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    BackHandler(enabled = open) { open = false }
    // The screens start at a fixed distance below the bar
    LimitTextScale { Column(modifier.fillMaxWidth()) {
        StatusLine(status, open) {
            open = !open
            if (open) status.measureLatency()
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 10.dp).height(52.dp),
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
            actions()
        }
    } }
    if (open) {
        GlassScrim({ open = false }, Color.Black.copy(alpha = 0.22f)) {}
        Box(Modifier.align(Alignment.TopEnd).padding(top = 38.dp, end = 16.dp)) {
            StatusPanel(status, tiles, onNetworkTest?.let { test -> { open = false; test() } })
        }
    }
}

@Composable
private fun StatusLine(status: DalbitStatus, open: Boolean, onToggle: () -> Unit) {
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
                .clickable(source, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) { Row(
            Modifier
                .offset(y = (-2).dp)
                .height(28.dp)
                .focusRing(GlassShapes.Pill, source)
                .clip(GlassShapes.Pill)
                .indication(source, LocalIndication.current)
                .then(if (open) Modifier.background(Color.White.copy(alpha = 0.18f)) else Modifier)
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

@Composable
private fun StatusPanel(status: DalbitStatus, tiles: List<StatusTile>, onNetworkTest: (() -> Unit)?) {
    val context = LocalContext.current
    GlassPanel(
        Modifier.width(380.dp),
        shape = PanelShape,
        kind = GlassKind.Strong,
        surfaceModifier = Modifier.padding(PanelInset),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlowIcon(status.transport.icon(), status.netColor(), 18.dp)
                        GlassText(
                            if (status.transport == Transport.None) stringResource(R.string.topbar_transport_none)
                            else com.limelight.utils.NetworkPresetPicker.getNetworkName(context, status.network),
                            GlassType.H3, maxLines = 2,
                        )
                    }
                    GlassText(
                        stringResource(
                            when (status.transport) {
                                Transport.Wifi -> R.string.topbar_transport_wifi
                                Transport.Ethernet -> R.string.topbar_transport_ethernet
                                Transport.Cellular -> R.string.topbar_transport_cellular
                                Transport.None -> R.string.topbar_transport_none
                            }
                        ),
                        GlassType.Small, maxLines = 2,
                    )
                    when (val ms = status.latency) {
                        -1 -> {}
                        -2 -> GlassText(stringResource(R.string.topbar_latency_measuring), GlassType.Small, maxLines = 2)
                        -3 -> GlassText(stringResource(R.string.topbar_latency_none), GlassType.Small, maxLines = 2)
                        else -> GlassText(stringResource(R.string.topbar_latency, ms), GlassType.Small, maxLines = 2)
                    }
                }
                Tile {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BatteryIcon(status.battery.coerceAtLeast(0), status.batteryStatus)
                        GlassText(if (status.battery >= 0) "${status.battery}%" else "–", GlassType.H3, maxLines = 2)
                    }
                    GlassText(
                        stringResource(
                            when (status.batteryStatus) {
                                BatteryManager.BATTERY_STATUS_CHARGING -> R.string.topbar_battery_charging
                                BatteryManager.BATTERY_STATUS_FULL -> R.string.topbar_battery_full
                                else -> R.string.topbar_battery_not_charging
                            }
                        ),
                        GlassType.Small, maxLines = 2,
                    )
                }
            }
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { t ->
                        Tile {
                            GlassText(t.caption, GlassType.Cap, maxLines = 2)
                            GlassText(t.title, GlassType.H3, maxLines = 2)
                            t.sub?.let { GlassText(it, GlassType.Small, maxLines = 2) }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (onNetworkTest != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(GlassShapes.Pill)
                        .background(Color.White.copy(alpha = 0.10f))
                        .focusRing(GlassShapes.Pill)
                        .clickable(onClick = onNetworkTest)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    GlassIcon(R.drawable.gl_ic_wifi, 18.dp)
                    GlassText(stringResource(R.string.topbar_network_test), GlassType.Label, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun RowScope.Tile(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 92.dp)
            .clip(TileShape)
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}
