// 참고 없음: Kyant 예제와 DELOS-STREAM에는 미리 만들어 두는 화면이 없다. 안드로이드 문서의 lazy list prefetch(보이기 전에 만들고 재는 것)와
// 게임의 미리 읽기에서 온 생각이다. 움직임은 ScreenMotion.kt의 것이다.
package com.limelight.ui.glass

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.limelight.ui.glass.liquid.GlassMoves
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** anim/screen_in and screen_out, for a screen that has no window of its own to fade. */
private val ComesIn = tween<Float>(168, 55, CubicBezierEasing(0.3f, 0.1f, 0.3f, 1f))
private val GoesOut = tween<Float>(124, 30, CubicBezierEasing(0.3f, 0f, 0.5f, 1f))
/** After this long with nothing else going on the next one is made. */
private const val Rest = 350L
/** And after this long without a finger: what was thrown still rolls. */
private const val HandsOff = 700L

/** The fingers on a [ScreenStack]. Main thread only. */
private object Fingers {
    var down = false
    var last = 0L
}

/** Whether nothing moves and no finger is down right now. */
internal fun isQuiet(soon: Boolean = false): Boolean =
    !(Fingers.down || GlassMoves.now || !soon && (SystemClock.uptimeMillis() - Fingers.last < HandsOff || GlassMoves.rest < Rest))

/**
 * Returns when nothing moves and no finger is there: only then is what may be asked for next made. That takes some frames, in which
 * a menu that is on its way would stand still for 40 ms (TB390FU, 2026-12-29).
 * @param soon something is up that leads to it: it is not to wait for what may still roll
 */
internal suspend fun quiet(soon: Boolean = false) {
    while (!isQuiet(soon)) delay(20)
}

/** Like [quiet], but stops waiting immediately if [active] turns false (e.g. a pre-warmed screen was just opened). */
internal suspend fun quietWhile(active: () -> Boolean) {
    while (active() && !isQuiet()) delay(16)
}

/**
 * A screen over the one of an activity, in the same window. It is made while nothing goes on, long before it is asked for, and waits
 * there as a finished picture that is not to be seen: then opening it only moves pictures. An activity of its own took 95 ms for its
 * first frame and 35 ms at best (TB390FU, 2026-12-29), for the window alone.
 *
 * Each time it is a new one, as an activity would be: when it has gone it is let go of, and the next one made.
 */
@Stable
internal class OverScreen(
    before: Int = 0,
    restored: Boolean = false,
    private val stages: Boolean = false,
    private val onMake: () -> Unit = {},
) {
    /** It has the fingers and the keyboard. */
    var open by mutableStateOf(false)
        private set
    /** It is in the composition, to be seen or not. */
    var made by mutableStateOf(false)
        private set
    /** Multi-frame pre-warm staging has finished (or staging is not used). */
    var staged by mutableStateOf(!stages)
    /** True once [settled] has completed after staging (ready to dismiss a launch splash). */
    var warmed by mutableStateOf(false)
        private set
    /** Counts them, on from what it was [before] the system ended the app: what a screen has saved is found by it. */
    var turn by mutableIntStateOf(before)
        private set
    /** How much of it is there: what its window would do. */
    val there = Animatable(if (restored) 1f else 0f)
    /** Nothing can be seen of the one below. */
    val stands: Boolean by derivedStateOf { there.value == 1f }
    /** Nobody sees it yet, or any more. */
    val waits: Boolean by derivedStateOf { !open && there.value == 0f }

    /** Of this one and of the one below. Set by [JoinScreens]. */
    var own: ScreenMotion? = null
    var below: ScreenMotion? = null
    /** It has been there for some frames: opening it needs to wait for nothing. */
    private var ready = false
    /** It has been opened, for something of its own: it is not to be opened again. */
    private var used = false

    fun make() {
        if (made) return
        turn++
        ready = false
        warmed = false
        used = false
        staged = !stages
        onMake()
        made = true
    }

    /** Lets go of one that waits. */
    fun drop() {
        if (open || there.value > 0f) return
        if (!made) return
        made = false
        staged = !stages
        warmed = false
        own = null
    }

    /** @param set what it is to show, unless it does already. Returns whether something stands over it from the start */
    fun open(set: () -> Boolean = { false }) {
        if (open) return
        // On its way out: the next one is another
        if (made && used) { made = false; own = null }
        make()
        used = true
        if (set()) own?.whole() else own?.prepare()
        below?.left = true
        open = true
    }

    /** Back after the system ended the app: it is there at once, without its way. */
    fun restore(set: () -> Boolean = { false }) {
        if (open) return
        make()
        used = true
        set()
        own?.whole()
        open = true
    }

    fun close() { open = false }

    suspend fun settled() {
        steadyFrames()
        ready = true
        warmed = true
    }

    suspend fun move(moves: Boolean) {
        if (open) {
            if (stands) return
            if (!ready) steadyFrames()
            if (moves) {
                below?.cover()
                own?.rise()
                there.animateTo(1f, ComesIn)
                below?.covered()
            } else {
                own?.whole()
                there.snapTo(1f)
            }
        } else if (made && used) {
            val mine = turn
            // Closed before any of it was seen it has no way to go
            if (moves && there.value > 0f) {
                own?.sink()
                there.animateTo(0f, GoesOut)
            } else there.snapTo(0f)
            // Opened again in the last frame of its way: what is there by now is the next one
            if (open || turn != mine) return
            made = false
            own = null
        }
    }
}

/** Which of the two a screen is in: the one [over], or the one below it. */
internal class ScreenPlace(val over: OverScreen, val above: Boolean) {
    val enter = FocusRequester()
    var focused = false
}

/** Null in an activity with one screen. */
internal val LocalScreenPlace = staticCompositionLocalOf<ScreenPlace?> { null }

/** Whether the screen this is in is the frontmost one in its window (lambda so toggling never recomposes the subtree). */
internal val LocalScreenFront = staticCompositionLocalOf<() -> Boolean> { { true } }

/** True while a launch splash is held and pre-warming should run immediately without idle waits. */
internal val LocalEagerWarmup = staticCompositionLocalOf<() -> Boolean> { { false } }

/** [below], and [above] over it when [over] says so. */
@Composable
internal fun ScreenStack(
    over: OverScreen,
    sharedWallpaper: Boolean = false,
    prepare: (suspend () -> Unit)? = null,
    waitBeforeWarm: (suspend () -> Unit)? = null,
    eagerWarmup: () -> Boolean = { false },
    above: @Composable () -> Unit,
    below: @Composable () -> Unit,
) {
    val low = rememberGraphicsLayer()
    val high = rememberGraphicsLayer()
    val shared = if (sharedWallpaper) rememberLayerBackdrop() else null
    val wallClock = if (shared != null) rememberWallpaperClock(animate = true) else null
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val activityLifecycle = (activity as? LifecycleOwner)?.lifecycle ?: lifecycle
    Box(
        Modifier.fillMaxSize().pointerInput(wallClock) {
            awaitPointerEventScope {
                while (true) {
                    Fingers.down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    Fingers.last = SystemClock.uptimeMillis()
                    wallClock?.markInteraction()
                }
            }
        }.onPreviewKeyEvent {
            wallClock?.markInteraction()
            false
        }.drawWithContent {
            // They only draw their pictures. One that is not to be seen stays in the drawing: so what it is made of is there already
            drawContent()
            low.alpha = if (over.stands) 0f else 1f
            drawLayer(low)
            if (over.made) {
                high.alpha = if (over.open || over.there.value > 0f) 1f else 0f
                drawLayer(high)
            }
        },
    ) {
        if (shared != null && wallClock != null) {
            // Split shared wallpaper: offscreen glass backdrop (~5 fps) clipped out, visible wallpaper (~15 fps) drawn directly.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .drawWithContent { clipRect(0f, 0f, 0f, 0f) { this@drawWithContent.drawContent() } }
                    .graphicsLayer()
                    .layerBackdrop(shared),
            ) {
                CompositionLocalProvider(
                    LocalWallpaperClock provides wallClock,
                    LocalWallpaperRole provides WallpaperRole.BACKDROP,
                ) { NightWallpaper() }
            }
            Box(Modifier.fillMaxSize().graphicsLayer()) {
                CompositionLocalProvider(
                    LocalWallpaperClock provides wallClock,
                    LocalWallpaperRole provides WallpaperRole.VISIBLE,
                ) { NightWallpaper() }
            }
        }
        CompositionLocalProvider(
            LocalSharedWallpaper provides shared,
            LocalEagerWarmup provides eagerWarmup,
        ) {
            val under = remember(over) { ScreenPlace(over, above = false) }
            Side(under, null, low, below)
            if (over.made) key(over.turn) { Side(remember(over) { ScreenPlace(over, above = true) }, under, high, above) }
        }
    }
    LaunchedEffect(over.open) { over.move(activity == null || animationsOn(activity)) }
    if (over.made) LaunchedEffect(over.turn) {
        snapshotFlow { over.staged || over.open }.first { it }
        over.settled()
    }
    // The next one, when there is time for it
    var up by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle, activityLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> up = true
                Lifecycle.Event.ON_PAUSE -> up = false
                else -> {}
            }
        }
        val stopObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) over.drop()
        }
        lifecycle.addObserver(observer)
        activityLifecycle.addObserver(stopObserver)
        onDispose {
            lifecycle.removeObserver(observer)
            activityLifecycle.removeObserver(stopObserver)
            // Nobody tells of a finger that is still there now
            Fingers.down = false
        }
    }
    if (up && !over.made) LaunchedEffect(Unit) {
        if (eagerWarmup()) {
            // During the launch splash, run CPU/GPU pre-warming immediately in parallel without artificial idle waits.
            val prep = prepare?.let { launch(Dispatchers.IO) { it() } }
            val room = activity?.let { act -> launch(Dispatchers.IO) { roomForGlass(act) } }
            prep?.join()
            room?.join()
            over.make()
        } else {
            // Offload CPU/IPC prep (e.g. SettingsModel/SettingsRegistry) while the screen settles: zero UI/RenderThread cost
            val prep = prepare?.let { launch(Dispatchers.IO) { it() } }
            delay(Rest)
            over.below?.arrived()
            waitBeforeWarm?.invoke()
            quiet()
            prep?.join()
            quiet()
            activity?.let { act -> withContext(Dispatchers.IO) { roomForGlass(act) } }
            quiet()
            over.make()
        }
    }
}

private object Nowhere : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect.Zero)
}

private object Everywhere : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(size.toRect())
}

private val NoSemantics = Modifier.clearAndSetSemantics {}

/** @param under the other one, for the one above */
@Composable
private fun Side(place: ScreenPlace, under: ScreenPlace?, picture: GraphicsLayer, content: @Composable () -> Unit) {
    val over = place.over
    val above = place.above
    val parentFront = LocalScreenFront.current
    val frontFn = remember(over, above, parentFront) { { parentFront() && over.open == above } }
    val front by remember(frontFn) { derivedStateOf(frontFn) }
    val focus = LocalFocusManager.current
    val input = LocalInputModeManager.current
    val inside = place.enter
    if (above) LaunchedEffect(front) {
        if (!front) return@LaunchedEffect
        focus.clearFocus(force = true)
        if (input.inputMode == InputMode.Keyboard) inside.requestFocus(FocusDirection.Enter)
    } else {
        var left by remember { mutableStateOf(false) }
        LaunchedEffect(front) {
            // Back to where the keyboard or gamepad was, as the window of an activity would
            if (front && left && input.inputMode == InputMode.Keyboard && over.below?.focus?.back() != true) inside.requestFocus(FocusDirection.Enter)
            left = !front
        }
    }
    CompositionLocalProvider(
        LocalScreenPlace provides place,
        LocalScreenFront provides frontFn,
        LocalLifecycleOwner provides rememberSideLifecycle(if (front) Lifecycle.State.RESUMED else if (above || over.stands) Lifecycle.State.CREATED else Lifecycle.State.STARTED),
    ) {
        Box(
            Modifier.fillMaxSize()
                // Beyond this no finger gets to it. Not by its place under the other one: all glass is drawn anew when it is placed
                .then(if (above) Modifier.graphicsLayer { clip = true; shape = if (over.open) Everywhere else Nowhere } else Modifier)
                .drawWithContent {
                    if (above || !over.stands) picture.record { this@drawWithContent.drawContent() }
                }
                .graphicsLayer()
                .then(if (above) Modifier.pointerInput(Unit) {} else Modifier)
                .then(if (front) Modifier else NoSemantics)
                .focusRequester(inside)
                .onFocusChanged { place.focused = it.hasFocus }
                .focusProperties {
                    // A key that looks for a first place comes upon this one first, seen or not
                    onEnter = {
                        if (over.open != above && (under == null || under.focused || !under.enter.requestFocus(requestedFocusDirection))) cancelFocusChange()
                    }
                }
                .focusGroup(),
        ) { content() }
    }
}

/** A screen that is not in front is paused or stopped, as an activity would be. */
@Composable
private fun rememberSideLifecycle(most: Lifecycle.State): LifecycleOwner {
    val parent = LocalLifecycleOwner.current.lifecycle
    val side = remember(parent) { SideLifecycle(parent) }
    DisposableEffect(side) {
        parent.addObserver(side.follow)
        onDispose {
            parent.removeObserver(side.follow)
            side.end()
        }
    }
    DisposableEffect(side, most) {
        side.most = most
        onDispose {}
    }
    return side
}

private class SideLifecycle(private val parent: Lifecycle) : LifecycleOwner {
    private val own = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = own
    var most = Lifecycle.State.CREATED
        set(value) { field = value; set() }
    val follow = LifecycleEventObserver { _, _ -> set() }

    init { set() }

    private fun set() {
        val now = minOf(parent.currentState, most)
        if (own.currentState != Lifecycle.State.DESTROYED && (now != Lifecycle.State.DESTROYED || own.currentState != Lifecycle.State.INITIALIZED)) own.currentState = now
    }

    fun end() { if (own.currentState.isAtLeast(Lifecycle.State.CREATED)) own.currentState = Lifecycle.State.DESTROYED }
}
