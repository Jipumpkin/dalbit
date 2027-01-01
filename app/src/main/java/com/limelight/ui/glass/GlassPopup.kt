// 참고: 뒤의 화면까지 비추는 방식은 Kyant 예제 ControlCenterContent(rememberCombinedBackdrop), 움직임은 MenuGlass.kt와 WindowGlass.kt.
// 사라지는 동안 터치를 뒤로 넘기는 것은 참고 없음: Kyant catalog, DELOS-STREAM, vplus-ref를 찾아봄.
package com.limelight.ui.glass

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusEnterExitScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.limelight.ui.glass.liquid.GlassMoves
import com.limelight.ui.glass.liquid.InteractiveHighlight
import java.util.WeakHashMap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** One thing that stands over a screen: the status panel, or a [GlassPopup]. */
@Stable
internal class GlassLayer(
    /** Nothing behind it can be reached, with TalkBack neither. */
    val modal: Boolean,
    val content: @Composable BoxScope.() -> Unit,
) {
    /** False while it goes away: fingers and keys are for what is behind it by then. */
    var live by mutableStateOf(true)
    /** It is made ahead: nothing of it has been seen yet, and it may never be. */
    var waits by mutableStateOf(false)
    /** Its pre-warm pose has finished: freeze its waiting picture so other popups opening do not re-record it. */
    var warmed by mutableStateOf(false)
    /** True while fading out the frozen [picture] behind a newly opened modal layer instead of running droplet shaders. */
    var fading by mutableStateOf(false)
    /** Alpha applied to [picture] while [fading] is true. */
    var coverAlpha by mutableFloatStateOf(1f)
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
    /** The content that all this is over, and whether the keyboard is in it. */
    val content = FocusRequester()
    var inContent = false
    /** What the screen is busy with, at the top of its notices. */
    var busy: String? by mutableStateOf(null)
    /** What [NoticeLayer] looks like: over all layers for the eye, and beside its button not there for a finger. */
    var notice: GraphicsLayer? by mutableStateOf(null)

    /** The one that has the keyboard and the fingers. */
    val top: GlassLayer? get() = layers.lastOrNull { it.live }
    val leaving: Boolean get() = layers.any { !it.live }
    /** True once every currently attached waiting (pre-warmed) popup layer has completed its pose pass. */
    val allWaitingWarmed: Boolean get() = layers.none { it.waits && !it.warmed }

    /**
     * For what is there and not to be seen: a key that looks for a first place may well come upon that before it does upon the content.
     * From the content there is no way in.
     */
    fun FocusEnterExitScope.pass() {
        if (top != null || inContent || !content.requestFocus(requestedFocusDirection)) cancelFocusChange()
    }

    fun DrawScope.draw(coverAlpha: Float = 1f) {
        for (layer in layers) layer.picture?.let {
            if (layer.waits) {
                it.alpha = Unseen
                drawLayer(it)
            } else {
                val alpha = layer.coverAlpha * coverAlpha
                if (alpha > 0f) {
                    it.alpha = alpha
                    drawLayer(it)
                }
            }
        }
        notice?.let { drawLayer(it) }
    }
}

internal val LocalGlassOverlay = staticCompositionLocalOf<GlassOverlay?> { null }

/** Whether the pop-up this is in is open: it is made before that. For what may only be done then, and once. */
internal val LocalPopupOpen = staticCompositionLocalOf { { true } }

/**
 * Puts the focus on [field] when the pop-up opens, by touch too: the on-screen keyboard comes up with it. That takes the main thread
 * longer than a frame lasts, most of it to wait for the system's autofill. After the first frames of the window, which are the only
 * ones that have no room for it: the first time that is as soon as when the window was made only then, and 25 ms later after that.
 */
@Composable
internal fun FocusWithPopup(field: FocusRequester) {
    val open = LocalPopupOpen.current()
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        repeat(5) { withFrameNanos {} }
        field.requestFocus()
    }
}

private val NoLayerSemantics = Modifier.clearAndSetSemantics {}

@Composable
internal fun GlassLayers(overlay: GlassOverlay, screen: Backdrop) {
    var behind = screen
    // One that waits is no more there for what is over it than for the eye. It stands over the others itself: it will, when it comes
    overlay.layers.forEachIndexed { i, layer ->
        key(layer) {
            val picture = rememberGraphicsLayer()
            // What waits is drawn small, into a picture with nothing to be seen of it: what it is made of is as large as ever
            val small = rememberGraphicsLayer()
            layer.picture = if (layer.waits) small else picture
            val self = rememberLayerBackdrop()
            // Only record a backdrop for this layer when it is live AND another live (non-waiting) layer stands over it;
            // closing menus keep the newly opened dialog on its pre-warmed screen backdrop instead of triggering CombinedBackdrop rebuilds.
            val covered = layer.live && !layer.waits && (i + 1 until overlay.layers.size).any { !overlay.layers[it].waits }
            val recordMod = remember(layer, picture, small) {
                Modifier.drawWithContent {
                    if (layer.waits && layer.warmed && small.size.width > 0) return@drawWithContent
                    if (layer.fading && picture.size.width > 0) return@drawWithContent
                    picture.record { this@drawWithContent.drawContent() }
                    if (!layer.waits) return@drawWithContent
                    small.alpha = Unseen
                    small.compositingStrategy = CompositingStrategy.Offscreen
                    small.record(size = IntSize(size.width.toInt() / 16 + 1, size.height.toInt() / 16 + 1)) {
                        scale(1f / 16, pivot = Offset.Zero) { drawLayer(picture) }
                    }
                }
            }
            val focusMod = remember(overlay, layer) {
                Modifier.focusProperties {
                    onEnter = { if (overlay.top !== layer) with(overlay) { pass() } }
                    onExit = { if (overlay.top === layer) cancelFocusChange() }
                }
            }
            ProvideGlassBackdrop(if (layer.waits) screen else behind) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(if (layer.live) 1f + i else -1f)
                        .then(recordMod)
                        .then(if (covered && GlassSupport.blur) Modifier.layerBackdrop(self) else Modifier)
                        .graphicsLayer()
                        // TalkBack and the keyboard are only in the top one
                        .then(if (overlay.top !== layer) NoLayerSemantics else Modifier)
                        .then(focusMod)
                        .focusGroup(),
                    content = layer.content,
                )
            }
            if (covered) behind = rememberCombinedBackdrop(behind, self)
        }
    }
}

/**
 * How a pop-up comes. [dim]: how dark the screen gets. [glassDim]: the same for what its glass shows. That is more, so text can
 * be read over a cover of any colour. [clearDim]: that at the clearest ([GlassLook]).
 */
internal enum class PopupLook(val dim: Float, val glassDim: Float, val clearDim: Float) {
    /** Comes out of its button, which turns into it ([MenuGrowth]). */
    Menu(0.18f, 0.45f, 0.50f),
    /** A question ([GlassAsk]) in the same way, or in the glass of the menu that led to it. Without a button it is a [Window]. */
    Ask(0.28f, 0.56f, 0.51f),
    /** In the middle of the screen, where it pops up ([WindowGrowth]). */
    Window(0.45f, 0.56f, 0.51f),
    /** The same for what explains something that should stay in sight. */
    Note(0.30f, 0.56f, 0.51f),
}

/** The glass of a pop-up, on its way or there. */
internal interface Growth {
    /** There is something of it to be seen. */
    val out: Boolean

    /** Until then a finger does nothing here: it may be the second tap of a double one, which was meant for what was here before. */
    val deaf: Long

    /** That lasts longer: a red button of it may be where the finger was. */
    var wary: Boolean

    /** Goes there and is there when it returns. Another call goes on from where this one is. */
    suspend fun run(open: Boolean)

    /** A back swipe has come this far, from 0 to 1. With 0 it goes back to where it was. */
    fun pull(by: Float)

    /** Stays as it is, until the next [run]. */
    fun hold()

    /** It is gone for good. */
    fun leave()

    /** Pre-warms textures and shaders unseen before first open. */
    suspend fun pose() {}
}

/** For what does not listen while [Growth.deaf]. */
internal fun Modifier.deaf(growth: Growth): Modifier = pointerInput(growth) {
    awaitPointerEventScope {
        while (true) for (change in awaitPointerEvent(PointerEventPass.Initial).changes) {
            if (change.changedToDownIgnoreConsumed() && change.uptimeMillis < growth.deaf) change.consume()
        }
    }
}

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
    /** The finger that holds it, and goes on in the menu. */
    val hand = MenuHand()
    /** It will be gone with what it belongs to: what it has turned into goes where it is. Until the next time that one comes. */
    var leaves = false
    /** Its colour, where it is not plain glass. */
    var paint: (() -> Color)? = null
        private set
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
        val m = menu
        alpha = if (m?.visible == true) 1f - m.coverAlpha else 1f
    }

    /** On the outside of the glass: while the menu is out, there is nothing here. */
    @Composable
    fun place(press: InteractiveHighlight, glass: GlassLuminance?, paint: (() -> Color)? = null): Modifier {
        this.press = press
        this.glass = glass
        this.paint = paint
        behind = LocalGlassBackdrop.current
        DisposableEffect(this, press) {
            press.hidden = { menu?.visible == true }
            onDispose { press.hidden = { false } }
        }
        return rest
    }

    /** For a button that is not glass of its own but part of a larger one: its place and its colour only. It stays where it is. */
    fun over(press: InteractiveHighlight, paint: (() -> Color)?): Modifier {
        this.press = press
        this.paint = paint
        return here
    }

    /** On what is on the glass: the menu takes it along. */
    @Composable
    fun face(): Modifier {
        val picture = rememberGraphicsLayer()
        return remember(this, picture) {
            face = picture
            Modifier.drawWithContent {
                picture.record { this@drawWithContent.drawContent() }
                if (menu?.visible == true) return@drawWithContent
                picture.alpha = 1f
                picture.renderEffect = null
                drawLayer(picture)
            }
        }
    }
}

/** One [GlassPopup] can hold two for a moment: a menu that goes and the window it has opened. */
@Stable
private class Shown<T>(item: T, val growth: Growth) {
    var item by mutableStateOf(item)
    var live by mutableStateOf(true)
}

/**
 * Shows [content] over the whole screen while there is an [item]: a [GlassMenu], a [GlassAsk] or a [GlassDialogCard], which move by
 * themselves. It is there until it has gone away, also when [item] is null long before. Another item takes the place of the
 * last one, a window in the same glass, and one that comes back while it goes turns round where it is. Has to be in a [GlassScreen].
 *
 * It holds the keyboard's focus. Back, Esc and a tap beside it call [onDismiss].
 *
 * @param from the button that turns into it, for [PopupLook.Menu] and [PopupLook.Ask]
 * @param wary it has a button that deletes or ends something: no finger gets to it for longer. An [PopupLook.Ask] always is
 * @param first where the keyboard starts; without it, on the first item
 * @param soon what [item] may be next, a window: it is made now, while there is time, and not seen. To make it only when it is asked for
 *   took the first frame of its way 10 to 45 ms (TB390FU, 2026-12-29)
 */
@Composable
internal fun <T : Any> GlassPopup(
    item: T?, onDismiss: () -> Unit,
    look: (T) -> PopupLook = { PopupLook.Window },
    from: (T) -> PopupButton? = { null },
    first: (T) -> FocusRequester? = { null },
    wary: (T) -> Boolean = { false },
    onGone: () -> Unit = {},
    soon: T? = null,
    content: @Composable (T) -> Unit,
) {
    val overlay = checkNotNull(LocalGlassOverlay.current) { "A pop-up needs a GlassScreen around it" }
    val input = LocalInputModeManager.current
    val dismiss by rememberUpdatedState(onDismiss)
    val gone by rememberUpdatedState(onGone)
    val looks by rememberUpdatedState(look)
    val starts by rememberUpdatedState(from)
    val firsts by rememberUpdatedState(first)
    val warns by rememberUpdatedState(wary)
    val body by rememberUpdatedState(content)
    val shown = remember { mutableStateListOf<Shown<T>>() }
    val dim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val graphics = LocalGraphicsContext.current
    val screen = LocalScreenMotion.current
    val eagerWarmup = LocalEagerWarmup.current
    // Only for what is open when the screen is made (or restored from process death)
    val whole = remember { booleanArrayOf(item != null && (screen?.whole() == true || screen?.over?.stands == true)) }
    val layer = remember(overlay) {
        lateinit var self: GlassLayer
        GlassLayer(modal = true) {
            // Not black in a layer with an alpha: that is a picture as large as the screen, 31 MB to make while the first frames come
            Box(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawRect(Color.Black, alpha = dim.value) })
            for (one in shown) key(one) {
                // Takes the taps beside this one, and all that would reach one that is going away under it
                // A menu covers its button. A window does not, nor does a question all of the menu it was in: the second tap of a
                // double one would close it again
                val beside = if (one.growth is WindowGrowth || looks(one.item) == PopupLook.Ask) Modifier.deaf(one.growth) else Modifier
                if (one.live) Box(Modifier.fillMaxSize().then(beside).pointerInput(Unit) { detectTapGestures { dismiss() } })
                val held = @Composable { content: @Composable () -> Unit ->
                    val focus = remember { FocusReturn() }
                    CompositionLocalProvider(LocalFocusReturn provides focus, LocalPopupOpen provides remember { { one.live } }) {
                        DialogFocus(
                            { dismiss() }, firsts(one.item), active = one.live && overlay.top === self, returns = focus, page = one.item,
                            waits = self.waits,
                            content = content,
                        )
                    }
                }
                Box(
                    Modifier.fillMaxSize()
                        .focusProperties { onEnter = { if (!one.live) with(overlay) { pass() } } }
                        .focusGroup(),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val growth = one.growth) {
                        // The next menu of a button that has not come back yet is in the same glass
                        is MenuGrowth -> held { OverButton(growth, one.item) { body(one.item) } }
                        is WindowGrowth -> CompositionLocalProvider(LocalWindowGrowth provides growth) {
                            key(one.item) { held { body(one.item) } }
                        }
                    }
                }
            }
        }.also { self = it }
    }
    // Here and not in the layer, which comes some frames later: a quick back must not leave the screen
    val still by rememberUpdatedState(item)
    BackSwipe(enabled = item != null, pull = { by -> for (one in shown) if (one.live) one.growth.pull(by) }) {
        val last = still
        dismiss()
        // One that cannot be closed like this comes back
        scope.launch {
            repeat(2) { withFrameNanos {} }
            if (still == last) for (one in shown) if (one.live) one.growth.pull(0f)
        }
    }
    LaunchedEffect(item) {
        if (item != null) {
            val button = when (looks(item)) {
                PopupLook.Menu -> starts(item) ?: PopupButton()
                PopupLook.Ask -> starts(item)
                else -> null
            }
            // The top one is the one that counts
            val again = shown.firstOrNull { it.item == item }
                ?: shown.firstOrNull { it.growth.let { old -> if (old is MenuGrowth) old.button === button else button == null } }
            again?.item = item
            if (again == null) shown += Shown(item, if (button != null) MenuGrowth(button, scope, graphics) else WindowGrowth(scope, graphics))
            else if (again !== shown.last()) { shown -= again; shown += again }
            shown.last().growth.let {
                it.wary = looks(item) == PopupLook.Ask || warns(item)
                if (it is MenuGrowth) it.asks = looks(item) == PopupLook.Ask
            }
        }
        for (one in shown) one.live = one.item == item
        layer.live = item != null
        if (item != null) {
            layer.waits = false
            layer.warmed = false
            layer.fading = false
            layer.coverAlpha = 1f
            for (one in shown) (one.growth as? MenuGrowth)?.coverAlpha = 1f
            if (layer !in overlay.layers) overlay.layers += layer
            else if (overlay.layers.last() !== layer) { overlay.layers -= layer; overlay.layers += layer }
        } else {
            if (layer !in overlay.layers || layer.waits) return@LaunchedEffect
            if (overlay.top == null && input.inputMode == InputMode.Keyboard) overlay.focus.back()
        }
        val calm = if (shown.last().growth is MenuGrowth) MenuFeel.spring(item != null) else WindowFeel.dims(item != null)
        // What comes in the place of what goes is made in the next frame, and that one is late. By then the other pop-ups are here, too
        fun follows() = shown.size > 1 || item == null && overlay.top != null
        fun coveredByOther() = item == null && shown.isNotEmpty() && shown.all { it.growth is MenuGrowth } &&
            (overlay.layers.any { it !== layer && it.live } || overlay.windows.any { it.open })
        suspend fun fadeOutCovered() {
            for (one in shown) one.growth.hold()
            layer.fading = true
            val fade = Animatable(layer.coverAlpha)
            fade.animateTo(0f, tween((MenuFeel.Melts * 1000).toInt())) {
                layer.coverAlpha = value
                for (one in shown) (one.growth as? MenuGrowth)?.coverAlpha = value
                GlassMoves.step()
            }
            for (one in shown) one.growth.leave()
            shown.clear()
            dim.snapTo(0f)
            layer.fading = false
            layer.coverAlpha = 1f
            overlay.layers -= layer
            gone()
        }
        if (coveredByOther()) {
            fadeOutCovered()
            return@LaunchedEffect
        }
        suspend fun move() = coroutineScope {
            for (one in shown.toList()) launch {
                if (!one.live && follows()) steadyFrames()
                one.growth.run(one.live)
                if (!one.live) { shown -= one; one.growth.leave() }
            }
            launch {
                if (item != null && dim.value == 0f || follows()) steadyFrames()
                // A question without a button is a window
                val look = item?.let { if (shown.last().growth is WindowGrowth && looks(it) == PopupLook.Ask) PopupLook.Window else looks(it) }
                dim.animateTo(look?.dim ?: 0f, calm)
            }
        }
        val growth = shown.lastOrNull()?.growth
        // Nor does one that is opened while nobody sees the screen (or on the first frame as it comes in)
        val instant = whole[0] || screen?.over?.let { it.waits || it.open && it.there.value == 0f } == true
        if (instant && item != null && growth is WindowGrowth) {
            whole[0] = false
            growth.appear()
            dim.snapTo(looks(item).dim)
            return@LaunchedEffect
        }
        whole[0] = false
        when (if (item != null || screen == null) Leaving.Here else goesWith(screen, layer, ::move) { for (one in shown) one.growth.hold() }) {
            Leaving.Here -> move()
            // Nobody sees it: when the screen is back there is nothing of it
            Leaving.Covered -> {
                for (one in shown) one.growth.leave()
                shown.clear()
                dim.snapTo(0f)
            }
            Leaving.Closed -> {}
        }
        if (item == null) {
            overlay.layers -= layer
            gone()
        }
    }
    LaunchedEffect(soon, item == null) {
        if (item != null || layer.waits && shown.singleOrNull()?.item == soon) return@LaunchedEffect
        if (layer.waits) {
            layer.waits = false
            overlay.layers -= layer
            for (one in shown) one.growth.leave()
            shown.clear()
        }
        if (soon == null) return@LaunchedEffect
        // The last one may still be on its way out, or another window/screen may be opening
        snapshotFlow { shown.isEmpty() && layer !in overlay.layers }.first { it }
        if (!eagerWarmup()) quiet()
        val button = when (looks(soon)) {
            PopupLook.Menu -> starts(soon) ?: PopupButton()
            PopupLook.Ask -> starts(soon)
            else -> null
        }
        val pre = Shown(soon, if (button != null) MenuGrowth(button, scope, graphics, attached = false) else WindowGrowth(scope, graphics)).apply { live = false }
        shown += pre
        layer.live = false
        layer.waits = true
        layer.warmed = false
        overlay.layers += layer
        // In the next frames, not in the one it is made in
        if (!eagerWarmup()) steadyFrames() else repeat(2) { withFrameNanos {} }
        pre.growth.pose()
        withFrameNanos {}
        layer.warmed = true
    }
    DisposableEffect(layer) {
        onDispose {
            layer.fading = false
            layer.coverAlpha = 1f
            overlay.layers -= layer
            for (one in shown) one.growth.leave()
        }
    }
}

/** How a pop-up goes: [Closed] it is gone already, [Covered] another screen came over it, [Here] it still has to go its way. */
private enum class Leaving { Closed, Covered, Here }

/**
 * What was chosen in a menu may lead to another screen. That fades in as this one fades out, so the menu stops closing back into its
 * button and freezes its picture instead: both this screen and the frozen menu fade out together without re-rendering the menu's blur.
 * @param close the way back into the button, which goes on until the other screen is on its way
 */
private suspend fun goesWith(screen: ScreenMotion, layer: GlassLayer, close: suspend () -> Unit, hold: () -> Unit): Leaving {
    var closed = false
    coroutineScope {
        val way = launch {
            if (!screen.left) {
                close()
                closed = true
            }
        }
        val leaves = launch { snapshotFlow { screen.left }.first { it } }
        select { leaves.onJoin {}; way.onJoin {} }
        way.cancel()
        leaves.cancel()
    }
    if (closed) return Leaving.Closed
    hold()
    layer.fading = true
    try {
        // The other one may not cover it, or be gone again before it does
        withTimeoutOrNull(2000) { snapshotFlow { screen.stopped || !screen.left }.first { it } }
        return if (screen.stopped) Leaving.Covered else Leaving.Here
    } finally {
        layer.fading = false
    }
}

/** The screens that are up, for what is asked of an activity from outside its screen. Main thread only. */
private val overlays = WeakHashMap<Activity, GlassOverlay>()

/** Lets a [GlassWindow] of this activity stand in this screen. */
@Composable
internal fun GlassWindows(overlay: GlassOverlay) {
    val activity = LocalActivity.current ?: return
    // One of two screens in a window: the one in front. In the other nobody would see it, and the next back would leave the activity
    val frontFn = LocalScreenFront.current
    val front by remember(frontFn) { derivedStateOf(frontFn) }
    DisposableEffect(activity, overlay, front) {
        if (front) overlays[activity] = overlay
        onDispose { if (overlays[activity] === overlay) overlays -= activity }
    }
    for (window in overlay.windows) key(window) {
        GlassPopup(
            if (window.open) Page(window, window.step) else null, window::dismiss,
            first = { window.first(it.step) }, wary = { window.wary }, onGone = { overlay.windows -= window },
            soon = if (window.expected && !window.open) Page(window, window.step) else null,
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
    /** It is made and waits for [show]. */
    internal var expected by mutableStateOf(false)
        private set

    /** Which of its cards it shows. Another one takes the place of the last. */
    internal open val step: Any? get() = null

    /** Where the keyboard starts. */
    internal open fun first(step: Any?): FocusRequester? = null

    /** It has a button that deletes or ends something. */
    internal open val wary: Boolean get() = false

    /** Back, Esc and a tap beside it. */
    internal open fun dismiss() = close()

    /** A [GlassDialogCard]. [step] is the one it was made for: a card that goes away keeps its own. */
    @Composable
    internal abstract fun Content(step: Any?)

    /** False when there is no screen to show it on. */
    protected fun show(): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val overlay = overlays[activity] ?: return false
        if (!expected || overlay !== over) {
            drop()
            over = overlay
            overlay.windows += this
        }
        expected = false
        open = true
        return true
    }

    /** It may be asked for next. [drop] takes that back. */
    protected fun expect() {
        val overlay = overlays[activity] ?: return
        if (open || expected) return
        over = overlay
        overlay.windows += this
        expected = true
    }

    /** Goes the way it came. */
    protected fun close() {
        open = false
    }

    /** Is gone at once, for when nobody can see it. */
    protected fun drop() {
        open = false
        expected = false
        over?.windows?.remove(this)
    }

    internal companion object {
        inline fun <reified W : GlassWindow> isOpen(activity: Activity) = over(activity).any { it is W && it.open }

        fun over(activity: Activity): List<GlassWindow> = overlays[activity]?.windows.orEmpty().toList()

        fun everywhere(): List<GlassWindow> = overlays.values.flatMap { it.windows }
    }
}
