// The user's pick from the moving prototype (ui-prototype/transitions/index.html, "A. 스며들기" and "1. 살짝 내려오기"), with
// its springs and curves. No other reference: the Kyant catalog moves within one activity.
package com.limelight.ui.glass

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.limelight.ui.glass.liquid.GlassMoves
import kotlin.math.PI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Apple's two spring numbers, without bounce: [response] is about how long it takes, in seconds. */
internal fun calmSpring(response: Float): SpringSpec<Float> =
    spring(dampingRatio = 1f, stiffness = (2 * PI / response).let { (it * it).toFloat() }, visibilityThreshold = 0.0008f)

/** How far a part that begins at [from] and ends at [to] of the way [p] has got, with a soft start and end. */
internal fun part(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private val ScreenSpring = calmSpring(0.36f)

/**
 * For a picture that is to be there already when it is first seen. Of one with an alpha of 0 the system lets go, and makes and draws it
 * anew then. This is less than half a step of a color.
 */
internal const val Unseen = 0.0015f

/** False when the system's animations are off: then screens and panels are simply there. */
internal fun animationsOn(activity: Activity): Boolean =
    if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
    else Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

/**
 * Where a screen is in the change to the next one. Every screen is an activity of its own with the same wallpaper and
 * status line. The window of the new one fades in over the old (anim/screen_in), and this moves what is on them: the
 * old content fades and shrinks a hair, the new one rises. All of it runs from where it is, so it can turn round midway.
 */
@Stable
internal class ScreenMotion(
    private val scope: CoroutineScope, private val page: GraphicsLayer, private val line: GraphicsLayer,
    /** What it is, if it is not the screen of an activity but one over that. */
    val over: OverScreen? = null,
) {
    /** 0 while it is still to come, 1 when it is here. */
    private var here by mutableStateOf(Animatable(1f))
    /** 1 when the next screen is here. */
    private val covered = Animatable(0f)
    /** How far a back swipe has come. It stays there when the screen goes. */
    private val pulled = Animatable(0f)
    private val moving by derivedStateOf { here.value < 1f || covered.value > 0f || pulled.value > 0f }

    /** The one that may stand over it. */
    var under: OverScreen? = null
    /** Nobody sees it yet, or while another screen (in-window or another activity) completely covers it. */
    val unseen: Boolean get() = over?.waits == true || under?.stands == true || stopped
    /** Another screen is fading over this one. */
    val covering: Boolean get() = covered.targetValue == 1f || left
    /** Fade-out alpha of the page while another screen covers it; reaches 0f at covered >= 0.45f (~88ms). */
    val coverFade: Float get() = 1f - part(covered.value, 0f, 0.45f)
    /** True once the cover fade-out has completely hidden the page (derived so observers wake only on crossing). */
    val faded: Boolean by derivedStateOf { covered.value >= 0.45f }
    /** Where the keyboard or gamepad was in it. Set by [GlassScreen]. */
    var focus: FocusReturn? = null

    /** What stands over its content comes with it: then all of it fades as the window of an activity would. Set by [GlassScreen]. */
    var covers: () -> Boolean = { false }
    /** How much there is of an [OverScreen] on its way. The one below has the same wallpaper and status line, which it leaves to that. */
    private val share: Float get() = over?.there?.value ?: 1f
    // Derived: what asks this while it draws would be drawn anew on each frame of the way, and with the wallpaper all glass over it
    val asWindow by derivedStateOf { share < 1f && covers() }
    val alone by derivedStateOf { share == 1f || covers() }
    fun Modifier.window(): Modifier = if (over == null) this else graphicsLayer {
        if (asWindow) {
            alpha = share.coerceAtLeast(Unseen)
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        }
    }

    /** Waits until it stands still. */
    suspend fun arrived() { snapshotFlow { moving }.first { !it } }

    /** It takes part in the changes between screens. */
    var joined by mutableStateOf(false)

    /** Another screen is on its way over it. */
    var left by mutableStateOf(false)
    /** Nobody sees it any more. */
    var stopped by mutableStateOf(false)
    private var coverJob: Job? = null

    private var content: LayoutCoordinates? = null
    private var lineAt by mutableStateOf(Offset.Zero)

    /** For a screen that comes after another: call it before the first frame. */
    fun prepare() { here = Animatable(0f); comes = true }
    private var comes = false

    /**
     * It comes with a window that is open already. The two do not move then, only the activity fades in with both: glass over
     * something that moves is made anew on each frame. False when the screen has been there before.
     */
    fun whole(): Boolean {
        if (comes && here.value != 1f) here = Animatable(1f)
        return comes
    }

    fun rise() { comes = false; scope.launch { here.animateTo(1f, ScreenSpring) } }
    fun sink() { scope.launch { here.animateTo(0f, ScreenSpring) } }
    fun cover() {
        coverJob?.cancel()
        coverJob = scope.launch { covered.animateTo(1f, ScreenSpring) }
    }
    /** What came over it is all there: nobody would see the rest of its way. */
    suspend fun covered() { if (covered.targetValue == 1f) covered.snapTo(1f) }
    fun pull(by: Float) { scope.launch { if (by > 0f) pulled.snapTo(by) else pulled.animateTo(0f, ScreenSpring) } }
    fun uncover() {
        if (left || (covered.value == 0f && covered.targetValue == 0f)) return
        coverJob?.cancel()
        coverJob = scope.launch {
            steadyFrames()
            if (!left) covered.animateTo(0f, ScreenSpring)
        }
    }

    /**
     * On the box that holds the wallpaper and the content. It moves the content as one picture: for Compose nothing moves,
     * so the glass does not look up anew what is behind it, and neither it nor the wallpaper is drawn again on the way.
     * Moving them with a graphicsLayer lost every other frame (bench on the emulator, 2026-12-24).
     */
    fun Modifier.around(): Modifier = drawWithContent {
        if (moving) GlassMoves.step()
        val c = covered.value
        val back = pulled.value
        page.alpha = coverFade * lerp(1f, 0.8f, back) * if (alone) 1f else share.coerceAtLeast(Unseen)
        page.scaleX = lerp(1f, 0.985f, c) * lerp(1f, 0.94f, back)
        page.scaleY = page.scaleX
        page.translationY = 18.dp.toPx() * (1f - here.value)
        // Always, not only on the way: to make that picture took the first frame of the way three times as long as it has
        page.compositingStrategy = CompositingStrategy.Offscreen
        drawContent()
        // The status line stands still while the content moves. It is always drawn here, from the picture [still] keeps: to put it back
        // into that of the content at the end of the way was to draw all of that once more
        if (alone) {
            line.alpha = 1f
            drawLine()
        } else if (over?.waits == true) {
            // Warm the status line's blur layers while waiting unseen, so flipping alone=true does not allocate mid-transition
            line.alpha = Unseen
            drawLine()
        }
    }

    /** On the content. A layer of its own, or it would be drawn again with [around]; the wallpaper needs one too. */
    fun Modifier.content(): Modifier = graphicsLayer().onGloballyPositioned { content = it }.drawWithContent {
        // Keep recording while visible so receding button press animations play out; stop once faded out under another screen.
        if (!faded || page.size == IntSize.Zero) {
            page.record { this@drawWithContent.drawContent() }
        }
        drawLayer(page)
    }

    private fun DrawScope.drawLine() = translate(lineAt.x, lineAt.y) { drawLayer(line) }

    /** The content as it is just now, for glass over it. */
    fun DrawScope.picture() { drawLayer(page); drawLine() }

    fun Modifier.still(): Modifier = onGloballyPositioned { at ->
        content?.takeIf { it.isAttached }?.let { lineAt = it.localPositionOf(at, Offset.Zero) }
    }.drawWithContent { line.record { this@drawWithContent.drawContent() } }
}

internal val LocalScreenMotion = staticCompositionLocalOf<ScreenMotion?> { null }

@Composable
internal fun rememberScreenMotion(): ScreenMotion {
    val scope = rememberCoroutineScope()
    val page = rememberGraphicsLayer()
    val line = rememberGraphicsLayer()
    val over = LocalScreenPlace.current?.takeIf { it.above }?.over
    return remember(scope, page, line, over) { ScreenMotion(scope, page, line, over) }
}

/** The screens that are up, the front one last. Main thread only. */
private val screens = ArrayList<ScreenMotion>()

/** Another activity of the app has been made, which will cover the one in front. Before anything of it is there. */
fun screenComes() { screens.lastOrNull()?.left = true }

/**
 * A new screen's first frames come late. A spring that starts in them has half its way behind it when it is first seen.
 * Where every frame is late, waiting does not help: it goes on after a fifth of a second.
 */
internal suspend fun steadyFrames() {
    val start = withFrameNanos { it }
    var last = start
    while (last - start < 200_000_000) {
        val now = withFrameNanos { it }
        if (now - last < 40_000_000) return
        last = now
    }
}

/** Makes this screen take part in the changes between screens. [DalbitTopBar] does it: pop-ups and the stream have their own ways. */
@Composable
internal fun JoinScreens() {
    val motion = LocalScreenMotion.current ?: return
    val activity = LocalActivity.current ?: return
    // Not again when the system makes the activity anew
    var entered by rememberSaveable { mutableStateOf(false) }
    val over = motion.over
    val place = LocalScreenPlace.current
    val from = remember(motion) {
        if (over != null) {
            over.own = motion
            if (!over.stands) motion.prepare()
            return@remember null
        }
        place?.over?.below = motion
        motion.under = place?.over
        screens.lastOrNull()?.takeIf { !entered && animationsOn(activity) }?.also { motion.prepare() }
    }
    LaunchedEffect(motion) {
        entered = true
        if (from == null) return@LaunchedEffect
        steadyFrames()
        // Closed before it was up: the one below is back already and must not fade
        if (activity.isFinishing) return@LaunchedEffect
        from.cover()
        motion.rise()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(motion, lifecycle) {
        motion.joined = true
        if (over == null) screens += motion
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> { motion.left = false; motion.stopped = false }
                Lifecycle.Event.ON_STOP -> motion.stopped = true
                else -> {}
            }
            // Over another one it only counts while it is open
            if (over != null) when (event) {
                Lifecycle.Event.ON_START -> screens += motion
                Lifecycle.Event.ON_STOP -> screens -= motion
                else -> {}
            }
            when (event) {
                // Whatever was over it is gone or going: this comes first of all, so a screen can never stay faded
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> motion.uncover()
                Lifecycle.Event.ON_PAUSE -> if (activity.isFinishing && !activity.isTaskRoot) motion.sink()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            screens -= motion
        }
    }
}

/**
 * Back, with [pull] for how far the swipe from the edge has come, from 0 to 1, and 0 again when the finger goes back. A button, a
 * key and Android before 14 only do it.
 */
@Composable
internal fun BackSwipe(enabled: Boolean, pull: (Float) -> Unit, onBack: () -> Unit) {
    val activity = LocalActivity.current
    PredictiveBackHandler(enabled) { swipe ->
        try {
            val follows = activity != null && animationsOn(activity)
            swipe.collect { if (follows) pull(it.progress) }
        } catch (e: CancellationException) {
            pull(0f)
            throw e
        }
        onBack()
    }
}

/**
 * Leaving a screen follows the finger: the content gets a little smaller and fainter, and goes from there. While a screen has this,
 * Android does not show its own picture of what is behind. It has to come before the content, whose own ways back come first then.
 */
@Composable
internal fun LeavesWithBack(motion: ScreenMotion, onBack: (() -> Unit)?) {
    val activity = LocalActivity.current ?: return
    val frontFn = LocalScreenFront.current
    val front by remember(frontFn) { derivedStateOf(frontFn) }
    // From the first screen Android goes home, and shows that itself
    val enabled = front && motion.joined && (onBack != null || !activity.isTaskRoot)
    BackSwipe(enabled, motion::pull) {
        if (onBack != null) onBack() else activity.finish()
        if (!activity.isFinishing && motion.over?.open != false) motion.pull(0f)
    }
}
