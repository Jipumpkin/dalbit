package com.limelight.ui.apps

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.limelight.grid.assets.CachedAppAssetLoader
import com.limelight.grid.assets.DiskAssetLoader
import com.limelight.grid.assets.NetworkAssetLoader
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvApp
import com.limelight.ui.glass.PictureLight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One app of the list. The screen reads the state fields; AppView writes them. */
@Stable
class AppCard(val app: NvApp) {
    var running by mutableStateOf(false)
    var hidden by mutableStateOf(false)
    /** Settings changed for this app only (its settings layer). */
    var custom by mutableIntStateOf(0)
    var art by mutableStateOf<ImageBitmap?>(null)
        internal set
    /** How bright [art] is, for the buttons on it. */
    internal var light: PictureLight? = null
        private set
    /** For a launcher shortcut. */
    var artBitmap: Bitmap? = null
        internal set
    var name by mutableStateOf(app.appName)

    internal fun show(cover: Bitmap, light: PictureLight) {
        artBitmap = cover
        // Before the cover: the card is made anew for that, and reads this
        this.light = light
        art = cover.asImageBitmap()
    }
}

/** What the card menu, the chip and the ⋯ menu ask AppView to do. */
enum class AppAction {
    /** Start with the display mode its settings choose. */
    START,
    /** Start on the other display (virtual instead of primary, or the reverse). */
    START_OTHER_DISPLAY,
    RESUME, QUIT,
    QUIT_AND_START, QUIT_AND_START_OTHER_DISPLAY,
    APP_SETTINGS, SHORTCUT, EXPORT_LAUNCHER, TOGGLE_HIDDEN,
}

/** What is asked before an [AppAction]. */
enum class AppAsk {
    /** The PC has no virtual display. */
    NO_VIRTUAL_DISPLAY,
    /** It has one, but not just now. */
    VIRTUAL_DISPLAY_NOT_READY,
    /** Something that runs will be ended. */
    QUIT,
    /** The file for a launcher will only do with one kind of server. */
    EXPORT,
}

/** A display preset offered by the network chip. */
class ChipPreset(val uuid: String, val name: String, val summary: String, val isDefault: Boolean)

/** The header's network chip: the network towards this PC and the preset the next connection uses. */
class NetworkChip(
    val networkName: String,
    /** Colour of the network dot (ARGB). */
    val dotColor: Long,
    val presets: List<ChipPreset>,
    /** The preset the next connection uses, or null (main settings). */
    val selected: String?,
    /** Display presets are off (all PCs, or this one). */
    val presetsOff: Boolean,
)

interface AppScreenActions {
    fun back()
    fun openSettings()
    fun editPresets()
    fun refresh()
    fun pcDetails()
    fun chooseNextPreset(uuid: String)
    /** What to ask before [action], one after the other. */
    fun asks(card: AppCard, action: AppAction): List<AppAsk>
    /** Does it, whatever [asks] says. */
    fun action(card: AppCard, action: AppAction)
    /** Whether the app starts on a virtual display (from its settings). */
    fun usesVirtualDisplay(card: AppCard): Boolean
    fun virtualDisplayReady(): Boolean
    /** The PC this list is of, for the status line and its panel. */
    fun pcUuid(): String
}

/**
 * The app list as Compose state, and the cover art loading (as CachedAppAssetLoader: disk cache
 * first, then the PC, three loads at a time).
 */
@Stable
class AppListModel(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(3)
    private val disk = DiskAssetLoader(appContext)
    private var network: NetworkAssetLoader? = null
    private var computer: ComputerDetails? = null

    /** All apps, hidden ones included, in the PC's order. */
    val apps = mutableStateListOf<AppCard>()
    var pcName by mutableStateOf("")
    var showHidden by mutableStateOf(false)
    var selectedId by mutableIntStateOf(-1)
    /** The app a stream is starting for (status pill), or -1. */
    var launchingId by mutableIntStateOf(-1)
    var runningId by mutableIntStateOf(0)
    /** There is no list yet: it comes from the PC. */
    var loading by mutableStateOf(false)
    var chip by mutableStateOf<NetworkChip?>(null)
    /** Bumped when the screen comes back (settings may have changed meanwhile). */
    var epoch by mutableIntStateOf(0)

    val visible: List<AppCard> get() = apps.filter { showHidden || !it.hidden }
    val hiddenCount: Int get() = apps.count { it.hidden }

    fun attach(computer: ComputerDetails, uniqueId: String) {
        this.computer = computer
        network = NetworkAssetLoader(appContext, uniqueId)
    }

    fun find(appId: Int): AppCard? = apps.firstOrNull { it.app.appId == appId }

    /** Adds an app in the PC's order (as AppGridAdapter.sortList) and loads its cover art. */
    fun add(card: AppCard) {
        val i = apps.indexOfFirst { order(it.app, card.app) > 0 }
        if (i < 0) apps.add(card) else apps.add(i, card)
        load(card)
    }

    fun remove(card: AppCard) {
        apps.remove(card)
    }

    private fun order(a: NvApp, b: NvApp): Int =
        if (a.appIndex != b.appIndex) a.appIndex - b.appIndex
        else a.appName.lowercase().compareTo(b.appName.lowercase())

    private fun load(card: AppCard) {
        val pc = computer ?: return
        scope.launch {
            val (cover, light) = withContext(io) {
                val tuple = CachedAppAssetLoader.LoaderTuple(pc, card.app)
                (disk.loadBitmapFromCache(tuple, 1)?.bitmap ?: fetch(tuple))?.let { it to PictureLight.of(it, CardAspect) }
            } ?: return@launch
            card.show(cover, light)
        }
    }

    /** From the PC into the disk cache, three tries (as CachedAppAssetLoader). */
    private suspend fun fetch(tuple: CachedAppAssetLoader.LoaderTuple): Bitmap? {
        val loader = network ?: return null
        repeat(3) {
            val stream = loader.getBitmapStream(tuple)
            if (stream != null) {
                disk.populateCacheWithStream(tuple, stream)
                runCatching { stream.close() }
                disk.loadBitmapFromCache(tuple, 1)?.bitmap?.let { return it }
            }
            delay(1000L + (Math.random() * 500).toLong())
        }
        return null
    }

    fun dispose() {
        scope.cancel()
    }
}
