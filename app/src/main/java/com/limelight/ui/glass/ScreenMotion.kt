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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Apple's two spring numbers, without bounce: [response] is about how long it takes, in seconds. */
internal fun calmSpring(response: Float): SpringSpec<Float> =
    spring(dampingRatio = 1f, stiffness = (2 * PI / response).let { (it * it).toFloat() }, visibilityThreshold = 0.0008f)

/** How far a part that begins at [from] and ends at [to] of the way [p] has got, with a soft start and end. */
internal fun part(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private val ScreenSpring = calmSpring(0.36f)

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
internal class ScreenMotion(private val scope: CoroutineScope, private val page: GraphicsLayer, private val line: GraphicsLayer) {
    /** 0 while it is still to come, 1 when it is here. */
    private var here by mutableStateOf(Animatable(1f))
    /** 1 when the next screen is here. */
    private val covered = Animatable(0f)
    /** How far a back swipe has come. It stays there when the screen goes. */
    private val pulled = Animatable(0f)
    private val moving by derivedStateOf { here.value < 1f || covered.value > 0f || pulled.value > 0f }

    /** Waits until it stands still. */
    suspend fun arrived() { snapshotFlow { moving }.first { !it } }

    /** It takes part in the changes between screens. */
    var joined by mutableStateOf(false)

    /** Another screen is on its way over it. */
    var left by mutableStateOf(false)
    /** Nobody sees it any more. */
    var stopped by mutableStateOf(false)
    /** Something that stands over it goes away with it: it stays as it is then, or that glass would be made anew on each frame. */
    var holds = false

    private var content: LayoutCoordinates? = null
    private var lineAt = Offset.Zero

    /** For a screen that comes after another: call it before the first frame. */
    fun prepare() { here = Animatable(0f); comes = true }
    private var comes = false

    /**
     * It comes with a window that is open already. The two do not move then, only the activity fades in with both: glass over
     * something that moves is made anew on each frame. False when the screen has been there before.
     */
    fun whole(): Boolean {
        if (comes) here = Animatable(1f)
        return comes
    }

    fun rise() { comes = false; scope.launch { here.animateTo(1f, ScreenSpring) } }
    fun sink() { scope.launch { here.animateTo(0f, ScreenSpring) } }
    fun cover() { if (!holds) scope.launch { covered.animateTo(1f, ScreenSpring) } }
    fun pull(by: Float) { scope.launch { if (by > 0f) pulled.snapTo(by) else pulled.animateTo(0f, ScreenSpring) } }
    fun uncover() {
        if (covered.targetValue != 0f) scope.launch { steadyFrames(); covered.animateTo(0f, ScreenSpring) }
    }

    /**
     * On the box that holds the wallpaper and the content. It moves the content as one picture: for Compose nothing moves,
     * so the glass does not look up anew what is behind it, and neither it nor the wallpaper is drawn again on the way.
     * Moving them with a graphicsLayer lost every other frame (bench on the emulator, 2026-12-24).
     */
    fun Modifier.around(): Modifier = drawWithContent {
        val c = covered.value
        val back = pulled.value
        page.alpha = (1f - part(c, 0f, 0.45f)) * lerp(1f, 0.8f, back)
        page.scaleX = lerp(1f, 0.985f, c) * lerp(1f, 0.94f, back)
        page.scaleY = page.scaleX
        page.translationY = 18.dp.toPx() * (1f - here.value)
        page.compositingStrategy = if (moving) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        drawContent()
        // The status line stands still while the content moves: then it is drawn here, from the picture [still] keeps
        if (moving) translate(lineAt.x, lineAt.y) { drawLayer(line) }
    }

    /** On the content. A layer of its own, or it would be drawn again with [around]; the wallpaper needs one too. */
    fun Modifier.content(): Modifier = graphicsLayer().onGloballyPositioned { content = it }.drawWithContent {
        page.record { this@drawWithContent.drawContent() }
        drawLayer(page)
    }

    /** The content as it is just now, for glass over it. */
    fun DrawScope.picture() = drawLayer(page)

    fun Modifier.still(): Modifier = onGloballyPositioned { at ->
        content?.takeIf { it.isAttached }?.let { lineAt = it.localPositionOf(at, Offset.Zero) }
    }.drawWithContent {
        line.record { this@drawWithContent.drawContent() }
        if (!moving) drawLayer(line)
    }
}

internal val LocalScreenMotion = staticCompositionLocalOf<ScreenMotion?> { null }

@Composable
internal fun rememberScreenMotion(): ScreenMotion {
    val scope = rememberCoroutineScope()
    val page = rememberGraphicsLayer()
    val line = rememberGraphicsLayer()
    return remember(scope, page, line) { ScreenMotion(scope, page, line) }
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
    val from = remember(motion) {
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
        screens += motion
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> { motion.left = false; motion.stopped = false }
                Lifecycle.Event.ON_STOP -> motion.stopped = true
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
    // From the first screen Android goes home, and shows that itself
    val enabled = motion.joined && (onBack != null || !activity.isTaskRoot)
    BackSwipe(enabled, motion::pull) {
        if (onBack != null) onBack() else activity.finish()
        if (!activity.isFinishing) motion.pull(0f)
    }
}
