// 참고: SettingsActivity.kt (화면 준비 순서), ui/glass/ScreenOver.kt (한 창 안의 다음 화면).
package com.limelight.ui.settings

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import com.limelight.preferences.SettingsRegistry
import com.limelight.ui.glass.OverScreen
import com.limelight.ui.glass.ScreenStack
import com.limelight.ui.glass.quiet
import com.limelight.ui.intro.LaunchSplashOverlay
import com.limelight.ui.intro.LaunchSplashShield
import com.limelight.ui.intro.LaunchSplashState
import com.limelight.ui.intro.LocalStartupRevealed
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlinx.coroutines.delay

/** What an activity stops while the settings are over it, as it would under another activity. */
interface UnderSettings {
    fun onSettingsOpen()
    /** Something may have been changed in them. */
    fun onSettingsClosed()
}

/** The settings in the window of the activity that opens them. It keeps them when that is made anew. */
internal class SettingsOver(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    /** Pre-built off the main thread so [OverScreen.make] does not stall on first SettingsModel/SettingsRegistry init. */
    @Volatile
    private var prepared: SettingsModel? = null
    /** Of the screen that is up or waits. There is none before the first is made: the start of the app has no time for it. */
    lateinit var model: SettingsModel
        private set
    /** True when this ViewModel was restored from saved state after process death. */
    val restored: Boolean = saved.get<Intent>(OPEN) != null

    /** A new one for each time they are opened. */
    val screen = OverScreen(
        before = saved.get<Int>(TURN) ?: 0,
        restored = restored,
        stages = true,
    ) { model = prepared?.also { prepared = null } ?: SettingsModel(app) }
    var under: UnderSettings? = null

    /** Pre-builds [SettingsRegistry] and [SettingsModel] off the main thread before [OverScreen.make]. */
    fun prepare() {
        if (prepared != null) return
        SettingsRegistry.all
        prepared = SettingsModel(getApplication())
    }

    init {
        // The system had ended the app: there is nothing to keep but what they were opened for. Not only that they were open, or they
        // would silently become those for everything
        saved.get<Intent>(OPEN)?.let { from ->
            screen.restore {
                SettingsEntry.apply(from, model)
                model.dialog != null
            }
        }
    }

    /** @param from says the same for [SettingsEntry.apply] */
    fun open(pc: PcChoice?, app: AppChoice?, presets: Boolean, from: Intent) {
        if (screen.open) return
        // Made for the presets, which were not chosen
        if (screen.made && model.dialog != null && !presets) screen.drop()
        screen.open {
            pc?.let(model::openPc)
            // After the PC: the book is that of the scope
            if (presets && (model.dialog == null || pc != null)) {
                val ready = if (pc == null) model.soonPresets else null
                model.soonPresets = null
                model.dialog = ready ?: SettingsDialog.Presets(model.presetBook())
            } else if (!presets) {
                model.soonPresets = null
            }
            if (pc != null) app?.let(model::openApp)
            presets
        }
        saved[OPEN] = from
        saved[TURN] = screen.turn - 1
        under?.onSettingsOpen()
    }

    fun close() {
        if (!screen.open) return
        screen.close()
        saved.remove<Intent>(OPEN)
        saved.remove<Int>(TURN)
        under?.onSettingsClosed()
    }

    /** True when the shared Presets dialog can be pre-warmed as a waiting GlassPopup layer on the hidden SettingsScreen. */
    fun needsSoonPresets(): Boolean =
        screen.waits && screen.made && model.dialog == null && model.soonPresets == null && model.pc == null

    /** Pre-warms the shared Presets dialog without setting [SettingsModel.dialog], so plain Settings still opens without dropping. */
    fun expectPresetsAhead() {
        if (!needsSoonPresets()) return
        model.soonPresets = SettingsDialog.Presets(model.presetBook())
    }

    /** They may be opened with the presets next: makes that window ahead, too. */
    fun expectPresets(yes: Boolean) {
        if (!screen.waits || !screen.made) return
        if (yes) {
            if (model.dialog == null && model.soonPresets == null) {
                model.dialog = SettingsDialog.Presets(model.presetBook())
                screen.own?.whole()
            }
        } else if (model.dialog != null) {
            model.dialog = null
            screen.own?.prepare()
        }
    }

    companion object {
        const val OPEN = "settings"
        const val TURN = "settings turn"
        // Weak on both sides: each knows the activity it is of, which would never go
        private val overs = WeakHashMap<Activity, WeakReference<SettingsOver>>()

        fun of(activity: Activity): SettingsOver? = overs[activity]?.get()

        @JvmStatic
        fun isOpen(activity: Activity): Boolean = of(activity)?.screen?.open == true

        @JvmStatic
        fun isRestoring(activity: ComponentActivity): Boolean = on(activity).restored

        fun on(activity: ComponentActivity): SettingsOver =
            ViewModelProvider(activity)[SettingsOver::class.java].also { overs[activity] = WeakReference(it) }
    }
}

/** [content] with the settings over it, when they are opened from [activity]. */
@Composable
internal fun WithSettings(
    activity: ComponentActivity,
    over: SettingsOver,
    sharedWallpaper: Boolean = false,
    waitBeforeWarm: (suspend () -> Unit)? = null,
    launchSplash: LaunchSplashState? = null,
    showComposeSplash: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
    content: @Composable () -> Unit,
) {
    // A screen opened from here (Control Deck profiles) or a stream may have changed something
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (over.screen.made) over.model.refresh() }
    val eagerWarmup: () -> Boolean = remember(launchSplash) {
        { launchSplash != null && launchSplash.active && !launchSplash.ready }
    }
    val startupRevealed: () -> Boolean = remember(launchSplash) {
        { launchSplash == null || launchSplash.revealed }
    }
    val stack: @Composable () -> Unit = {
        CompositionLocalProvider(LocalStartupRevealed provides startupRevealed) {
            ScreenStack(
                over.screen,
                sharedWallpaper = sharedWallpaper,
                prepare = over::prepare,
                waitBeforeWarm = waitBeforeWarm,
                eagerWarmup = eagerWarmup,
                above = {
                    val model = remember { over.model }
                    SettingsScreen(activity, model, remember { { over.screen.open } }, remember { over::close })
                },
                below = content,
            )
        }
    }
    if (launchSplash != null) {
        Box(Modifier.fillMaxSize()) {
            stack()
            if (showComposeSplash) {
                LaunchSplashOverlay(launchSplash)
            } else {
                LaunchSplashShield(launchSplash)
            }
        }
    } else {
        stack()
    }
}

/** While [yes], a menu is open that leads to the presets. */
@Composable
internal fun ExpectPresets(yes: Boolean) {
    val over = LocalActivity.current?.let(SettingsOver::of) ?: return
    LaunchedEffect(yes) {
        // After the menu, whose way must not wait for this
        if (yes) {
            delay(MenuTime)
            quiet(soon = true)
        }
        over.expectPresets(yes)
    }
}

private const val MenuTime = 300L
