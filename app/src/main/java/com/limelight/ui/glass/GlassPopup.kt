// 참고: 뒤의 화면까지 비추는 방식은 Kyant 예제 ControlCenterContent(rememberCombinedBackdrop), 움직임은 시안 base.css의 .pop과
// StatusPanel의 Drop. 사라지는 동안 터치를 뒤로 넘기는 것은 참고 없음: Kyant catalog, DELOS-STREAM, vplus-ref를 찾아봄.
package com.limelight.ui.glass

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.limelight.ui.glass.liquid.InteractiveHighlight
import java.util.WeakHashMap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** One thing that stands over a screen: the status panel, or a [GlassPopup]. */
@Stable
internal class GlassLayer(
    /** Nothing behind it can be reached, with TalkBack neither. */
    val modal: Boolean,
    val content: @Composable BoxScope.() -> Unit,
) {
    /** False while it goes away: fingers and keys are for what is behind it by then. */
    var live by mutableStateOf(true)
    /** What it looks like. The screen draws this, so what goes away can be under the screen for a finger and over it for the eye. */
    var picture: GraphicsLayer? by mutableStateOf(null)
}

/** What stands over the content of a [GlassScreen]; its glass samples the content too, and the layers below its own. */
@Stable
internal class GlassOverlay {
    /** The top one last. */
    val layers = mutableStateListOf<GlassLayer>()
    val windows = mutableStateListOf<GlassWindow>()
    /** Where the keyboard was on the screen, for when nothing is over it any more. */
    val focus = FocusReturn()

    /** The one that has the keyboard and the fingers. */
    val top: GlassLayer? get() = layers.lastOrNull { it.live }
    val leaving: Boolean get() = layers.any { !it.live }

    fun DrawScope.draw() {
        for (layer in layers) layer.picture?.let { drawLayer(it) }
    }
}

internal val LocalGlassOverlay = staticCompositionLocalOf<GlassOverlay?> { null }

@Composable
internal fun GlassLayers(overlay: GlassOverlay, screen: Backdrop) {
    var behind = screen
    overlay.layers.forEachIndexed { i, layer ->
        key(layer) {
            val picture = rememberGraphicsLayer()
            remember(picture) { layer.picture = picture }
            val self = rememberLayerBackdrop()
            val covered = i < overlay.layers.lastIndex
            ProvideGlassBackdrop(behind) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(if (layer.live) 1f + i else -1f)
                        .drawWithContent { picture.record { this@drawWithContent.drawContent() } }
                        .then(if (covered && GlassSupport.blur) Modifier.layerBackdrop(self) else Modifier)
                        .graphicsLayer()
                        // TalkBack and the keyboard are only in the top one
                        .then(if (overlay.top !== layer) Modifier.clearAndSetSemantics {} else Modifier)
                        .focusProperties {
                            onEnter = { if (overlay.top !== layer) cancelFocusChange() }
                            onExit = { if (overlay.top === layer) cancelFocusChange() }
                        }
                        .focusGroup(),
                    content = layer.content,
                )
            }
            if (covered) behind = rememberCombinedBackdrop(behind, self)
        }
    }
}

/**
 * How a pop-up comes. [scale]: how large it is when it starts. [dim]: how dark the screen gets. [glassDim]: the same for what
 * its glass shows. That is more, so text can be read over a cover of any colour.
 */
internal enum class PopupLook(val scale: Float, val dim: Float, val glassDim: Float) {
    /** Comes out of its button, which turns into it ([MenuGrowth]). */
    Menu(1f, 0.18f, 0.45f),
    /** In the middle of the screen. */
    Window(0.93f, 0.45f, 0.56f),
    /** Explains something that should stay in sight. */
    Note(0.93f, 0.30f, 0.56f),
}

private val PopupSpring = calmSpring(0.3f)

/** Moves the glass of a window. Glass has to move in its own layer (Kyant docs), so [GlassDialogCard] asks for this. */
internal class PopupMotion(private val out: () -> Float, private val scale: Float) {
    val shade = { part(out(), 0.7f, 1f) }

    val layer: GraphicsLayerScope.() -> Unit = {
        val p = out()
        if (p < 1f) {
            alpha = part(p, 0f, 0.5f)
            scaleX = lerp(scale, 1f, p)
            scaleY = scaleX
        }
    }
}

internal val LocalPopupMotion = staticCompositionLocalOf<PopupMotion?> { null }

/** Remembers where a button is, for what grows out of it. A button that turns into a menu is given this itself. */
@Stable
internal class PopupButton {
    private var at: LayoutCoordinates? = null
    /** On the button. */
    val here = Modifier.onPlaced { at = it }
    /** In the root, all of it where it is beyond the edge of a list too. */
    val bounds: Rect? get() = at?.takeIf { it.isAttached }?.let { it.findRootCoordinates().localBoundingBoxOf(it, clipBounds = false) }
    /** How much larger it is than it was laid out: a card with a button on it may be. */
    val zoom: Float get() = at?.takeIf { it.size.width > 0 }?.let { (bounds?.width ?: return@let null) / it.size.width } ?: 1f

    /** The menu it has turned into, also while that is on its way back. */
    var menu: MenuGrowth? by mutableStateOf(null)
    var press: InteractiveHighlight? = null
        private set
    var glass: GlassLuminance? = null
        private set
    /** What its glass samples. */
    var behind: Backdrop? = null
        private set
    /** What is on it. */
    var face: GraphicsLayer? = null
        private set

    private val rest = here.graphicsLayer {
        menu?.takeIf { it.out }?.let {
            alpha = it.under
            // Not as one picture, which would cut its shadow off
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }

    /** On the outside of the glass: while the menu is out, only an empty button is left here, or nothing. */
    @Composable
    fun place(press: InteractiveHighlight, glass: GlassLuminance?): Modifier {
        this.press = press
        this.glass = glass
        behind = LocalGlassBackdrop.current
        return rest
    }

    /** On what is on the glass: the menu takes it along. */
    @Composable
    fun face(): Modifier {
        val picture = rememberGraphicsLayer()
        return remember(this, picture) {
            face = picture
            Modifier.drawWithContent {
                picture.record { this@drawWithContent.drawContent() }
                if (menu?.out == true) return@drawWithContent
                picture.alpha = 1f
                picture.renderEffect = null
                drawLayer(picture)
            }
        }
    }
}

/** One [GlassPopup] can hold two for a moment: the one that goes and the one that takes its place. */
@Stable
private class Shown<T>(item: T, val growth: MenuGrowth?) {
    var item by mutableStateOf(item)
    val out = Animatable(0f)
    var live by mutableStateOf(true)
    val focus = FocusReturn()
}

/**
 * Shows [content] over the whole screen while there is an [item]: a [GlassMenu] or a [GlassDialogCard], which move by
 * themselves. It is there until it has gone away, also when [item] is null long before. Another item takes the place of the
 * last one, and one that comes back while it goes turns round where it is. Has to be in a [GlassScreen].
 *
 * It holds the keyboard's focus. Back, Esc and a tap beside it call [onDismiss].
 *
 * @param from the button that turns into it, for [PopupLook.Menu]
 * @param first where the keyboard starts; without it, on the first item
 */
@Composable
internal fun <T : Any> GlassPopup(
    item: T?, onDismiss: () -> Unit,
    look: (T) -> PopupLook = { PopupLook.Window },
    from: (T) -> PopupButton? = { null },
    first: (T) -> FocusRequester? = { null },
    onGone: () -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val overlay = checkNotNull(LocalGlassOverlay.current) { "A pop-up needs a GlassScreen around it" }
    val input = LocalInputModeManager.current
    val dismiss by rememberUpdatedState(onDismiss)
    val gone by rememberUpdatedState(onGone)
    val looks by rememberUpdatedState(look)
    val starts by rememberUpdatedState(from)
    val firsts by rememberUpdatedState(first)
    val body by rememberUpdatedState(content)
    val shown = remember { mutableStateListOf<Shown<T>>() }
    val dim = remember { Animatable(0f) }
    val layer = remember(overlay) {
        lateinit var self: GlassLayer
        GlassLayer(modal = true) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim.value }.background(Color.Black))
            for (one in shown) key(one) {
                // Takes the taps beside this one, and all that would reach one that is going away under it
                if (one.live) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
                Pop(one, looks(one.item)) {
                    DialogFocus(
                        { dismiss() }, firsts(one.item), active = one.live && overlay.top === self, returns = one.focus,
                    ) {
                        // The next menu of a button that has not come back yet is in the same glass
                        val menu = @Composable { key(one.item) { body(one.item) } }
                        if (one.growth != null) OverButton(one.growth, menu) else menu()
                    }
                }
            }
        }.also { self = it }
    }
    // Here and not in the layer, which comes some frames later: a quick back must not leave the screen
    BackHandler(enabled = item != null) { dismiss() }
    LaunchedEffect(item) {
        if (item != null) {
            val button = if (looks(item) == PopupLook.Menu) starts(item) ?: PopupButton() else null
            // The top one is the one that counts
            val again = shown.firstOrNull { it.item == item } ?: shown.firstOrNull { it.growth != null && it.growth.button === button }
            again?.item = item
            if (again == null) shown += Shown(item, button?.let(::MenuGrowth)) else if (again !== shown.last()) { shown -= again; shown += again }
        }
        for (one in shown) one.live = one.item == item
        layer.live = item != null
        if (item != null) {
            if (layer !in overlay.layers) overlay.layers += layer
        } else {
            if (layer !in overlay.layers) return@LaunchedEffect
            if (overlay.top == null && input.inputMode == InputMode.Keyboard) overlay.focus.back()
        }
        val calm = if (shown.last().growth == null) PopupSpring else MenuFeel.spring(item != null)
        coroutineScope {
            for (one in shown.toList()) launch {
                // The first frames with it come late
                if (one.live && one.out.value == 0f && one.growth?.out != true) steadyFrames()
                if (one.growth != null) one.growth.run(one.live) else one.out.animateTo(if (one.live) 1f else 0f, PopupSpring)
                if (!one.live) { shown -= one; one.growth?.leave() }
            }
            launch {
                if (item != null && dim.value == 0f) steadyFrames()
                dim.animateTo(if (item != null) looks(item).dim else 0f, calm)
            }
        }
        if (item == null) {
            overlay.layers -= layer
            gone()
        }
    }
    DisposableEffect(layer) {
        onDispose {
            overlay.layers -= layer
            for (one in shown) one.growth?.leave()
        }
    }
}

@Composable
private fun <T> Pop(one: Shown<T>, look: PopupLook, content: @Composable () -> Unit) {
    val motion = remember(one) { PopupMotion({ one.out.value }, look.scale) }
    val darker = remember(look) {
        val draw: DrawScope.(DrawScope.() -> Unit) -> Unit = { drawBehind ->
            drawBehind()
            // Beyond the edges, where the blur looks too
            drawRect(Color.Black, Offset(-size.width, -size.height), size * 3f, alpha = look.glassDim)
        }
        draw
    }
    val behind = LocalGlassBackdrop.current
    Box(
        Modifier.fillMaxSize()
            .focusProperties { onEnter = { if (!one.live) cancelFocusChange() } }
            .focusGroup(),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalPopupMotion provides motion, LocalFocusReturn provides one.focus,
            LocalGlassBackdrop provides behind?.let { if (one.growth == null) rememberBackdrop(it, darker) else it }, content = content,
        )
    }
}

/** The screens that are up, for what is asked of an activity from outside its screen. Main thread only. */
private val overlays = WeakHashMap<Activity, GlassOverlay>()

/** Lets a [GlassWindow] of this activity stand in this screen. */
@Composable
internal fun GlassWindows(overlay: GlassOverlay) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, overlay) {
        overlays[activity] = overlay
        onDispose { if (overlays[activity] === overlay) overlays -= activity }
    }
    for (window in overlay.windows) key(window) {
        GlassPopup(
            if (window.open) Page(window, window.step) else null, window::dismiss,
            first = { window.first(it.step) }, onGone = { overlay.windows -= window },
        ) { window.Content(it.step) }
    }
}

private data class Page(val window: GlassWindow, val step: Any?)

/** A window that something outside the screen puts over it: what an activity asks before a stream, the network test. Main thread only. */
@Stable
abstract class GlassWindow(protected val activity: Activity) {
    internal var open by mutableStateOf(false)
        private set
    private var over: GlassOverlay? = null

    /** Which of its cards it shows. Another one takes the place of the last. */
    internal open val step: Any? get() = null

    /** Where the keyboard starts. */
    internal open fun first(step: Any?): FocusRequester? = null

    /** Back, Esc and a tap beside it. */
    internal open fun dismiss() = close()

    /** A [GlassDialogCard]. [step] is the one it was made for: a card that goes away keeps its own. */
    @Composable
    internal abstract fun Content(step: Any?)

    /** False when there is no screen to show it on. */
    protected fun show(): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val overlay = overlays[activity] ?: return false
        over = overlay
        overlay.windows += this
        open = true
        return true
    }

    /** Goes the way it came. */
    protected fun close() {
        open = false
    }

    /** Is gone at once, for when nobody can see it. */
    protected fun drop() {
        open = false
        over?.windows?.remove(this)
    }

    internal companion object {
        inline fun <reified W : GlassWindow> isOpen(activity: Activity) = over(activity).any { it is W && it.open }

        fun over(activity: Activity): List<GlassWindow> = overlays[activity]?.windows.orEmpty()
    }
}
