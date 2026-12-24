// No reference: see DalbitTopBar.kt. The panel measures what the user's design asks for (liquid-glass-plan.md, small task 3).
package com.limelight.ui.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.limelight.ui.status.DeviceStatus
import com.limelight.ui.status.StatusPc
import com.limelight.ui.status.StatusPcs
import com.limelight.utils.DebugStream
import com.limelight.utils.NetworkProfileDetector
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class Transport { Wifi, Ethernet, Cellular, None }

/** How the timing of the way to the PC stands. */
enum class Reach { Unknown, Measuring, Measured, None }

/**
 * What the status line and its panel show. Each value of the line changes only when the system says so (a minute
 * passes, the battery or the network changes), so a still screen draws no frames. The panel's values are read only
 * while it is open ([watch]).
 */
@Stable
class DalbitStatus internal constructor(private val context: Context) {
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set
    var battery by mutableIntStateOf(-1)
        private set
    var batteryStatus by mutableIntStateOf(BatteryManager.BATTERY_STATUS_UNKNOWN)
        private set
    // Asked for at once: a screen would begin with "no connection" otherwise
    var transport by mutableStateOf(currentTransport())
        private set
    /**
     * NetworkProfileDetector.PROFILE_*: towards the PC when the screen knows one. PROFILE_UNKNOWN until it is worked out.
     * A new screen goes on from what the last one found, as long as the device is still in the same network.
     */
    var network by mutableIntStateOf(last?.takeIf { it.first == activeNetwork() }?.second ?: NetworkProfileDetector.PROFILE_UNKNOWN)
        private set

    var device by mutableStateOf(DeviceStatus())
        private set
    /** Milliseconds to the PC, one for each half second the panel has been open, up to [SAMPLES]. */
    val latency = mutableStateListOf<Float>()
    var reach by mutableStateOf(Reach.Unknown)
        private set

    internal var pcOf: () -> StatusPc? = { null }
    /** The PC the panel speaks of. */
    val pc: StatusPc? get() = pcOf()

    private val main = Handler(Looper.getMainLooper())
    private var worker: ExecutorService? = null
    /** Set while the panel is open: asks for the device's values again. */
    private var again: Channel<Unit>? = null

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
        again?.trySend(Unit)
        val w = worker ?: return
        val host = pc?.target?.first
        w.execute {
            val on = activeNetwork()
            val t = currentTransport()
            val n = if (t == Transport.None) NetworkProfileDetector.PROFILE_UNKNOWN
            else NetworkProfileDetector.classify(context, host)
            main.post {
                transport = t
                network = n
                last = if (n == NetworkProfileDetector.PROFILE_UNKNOWN) null else on to n
            }
        }
    }

    /**
     * Keeps the panel's values current until cancelled, which is when the panel closes. The way to the PC is timed for
     * [SAMPLES] half seconds only; after that nothing moves unless the device itself reports a change.
     */
    internal suspend fun watch(target: Pair<String, Int>?): Unit = coroutineScope {
        val asked = Channel<Unit>(Channel.CONFLATED)
        again = asked
        val displays = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val inputs = context.getSystemService(Context.INPUT_SERVICE) as InputManager
        val onDisplay = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) { asked.trySend(Unit) }
        }
        val onInput = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) { asked.trySend(Unit) }
            override fun onInputDeviceRemoved(id: Int) { asked.trySend(Unit) }
            override fun onInputDeviceChanged(id: Int) { asked.trySend(Unit) }
        }
        displays.registerDisplayListener(onDisplay, main)
        inputs.registerInputDeviceListener(onInput, main)
        val unheat = watchHeat { asked.trySend(Unit) }
        asked.trySend(Unit)
        launch { for (x in asked) device = withContext(Dispatchers.IO) { DeviceStatus.read(context) } }
        launch { time(target, asked) }
        try {
            awaitCancellation()
        } finally {
            again = null
            displays.unregisterDisplayListener(onDisplay)
            inputs.unregisterInputDeviceListener(onInput)
            unheat()
        }
    }

    private fun watchHeat(changed: () -> Unit): () -> Unit {
        if (Build.VERSION.SDK_INT < 29) return {}
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val listener = PowerManager.OnThermalStatusChangedListener { changed() }
        power.addThermalStatusListener(listener)
        return { power.removeThermalStatusListener(listener) }
    }

    private suspend fun time(target: Pair<String, Int>?, asked: Channel<Unit>) {
        latency.clear()
        reach = if (target == null) Reach.Unknown else Reach.Measuring
        if (target == null) return
        val start = SystemClock.uptimeMillis()
        for (i in 0 until SAMPLES) {
            delay(start + i * SAMPLE_MS - SystemClock.uptimeMillis())
            if (SystemClock.uptimeMillis() - start > SAMPLES * SAMPLE_MS) break
            val ms = if (DebugStream.sample != null) DebugStream.latency(i) else connect(target)
            if (ms != null) {
                latency += ms
                reach = Reach.Measured
            } else if (latency.isEmpty() && i >= 2) break
            // The signal moves too, but slower
            if (i % 5 == 4) asked.trySend(Unit)
        }
        if (latency.isEmpty()) reach = Reach.None
    }

    /** Times a TCP connection to the PC's HTTP port. Cancelling closes the socket, so nothing goes on after the panel. */
    private suspend fun connect(target: Pair<String, Int>): Float? = suspendCancellableCoroutine { waiting ->
        val socket = Socket()
        waiting.invokeOnCancellation { runCatching { socket.close() } }
        Dispatchers.IO.asExecutor().execute {
            val ms = runCatching {
                socket.use {
                    val address = InetSocketAddress(target.first, target.second)
                    val from = System.nanoTime()
                    it.connect(address, 1500)
                    (System.nanoTime() - from) / 1_000_000f
                }
            }.getOrNull()
            waiting.resume(ms)
        }
    }

    private fun activeNetwork(): Network? = (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.activeNetwork

    private fun currentTransport(): Transport {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return Transport.None
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return Transport.None
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.Ethernet
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.Wifi
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.Cellular
            // A VPN alone: show the kind of link under it as Wi-Fi, the common case on a tablet
            else -> Transport.Wifi
        }
    }

    companion object {
        const val SAMPLES = 20
        private const val SAMPLE_MS = 500L
        /** The last network that could be told, and what it is. Main thread only. */
        private var last: Pair<Network?, Int>? = null
    }
}

/**
 * The status line's source. [pcUuid] is the PC a screen is about; the others show the one [StatusPcs.pick] names.
 * It decides home network or not, and the panel times a connection to it.
 */
@Composable
fun rememberDalbitStatus(pcUuid: String? = null): DalbitStatus {
    val context = LocalContext.current.applicationContext
    val status = remember {
        DalbitStatus(context).also {
            // Known for the first frame: the network's icon would jump aside when the battery comes
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(it::onIntent)
        }
    }
    val uuid by rememberUpdatedState(pcUuid)
    status.pcOf = { uuid.let { if (it != null) StatusPcs.find(it) else StatusPcs.pick(context) } }
    LaunchedEffect(status) {
        if (StatusPcs.isEmpty) {
            StatusPcs.fill(withContext(Dispatchers.IO) { StatusPcs.saved(context) })
        }
    }
    // The PC's address often arrives after the first composition (the list fills in as the PCs are
    // found): classify again when the address changes, or the line stays on the "no address" answer
    LaunchedEffect(status) {
        snapshotFlow { status.pc?.target?.first }.distinctUntilChanged().collect { status.refreshNetwork() }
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
        val main = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = changed()
            override fun onLost(network: Network) = changed()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = changed()
            private fun changed() { main.post { status.refreshNetwork() } }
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
