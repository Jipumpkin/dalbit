// No reference: glass in Kyant's catalog keeps its shape. The way in is the same as DropGlass.kt's (its SdfShader), the bend is that
// of its lens (Shaders.kt), the rim that of GlassEdge.kt. How it moves is MenuMotion.kt, the look is the user's ui-prototype/morph.
package com.limelight.ui.glass

import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.colorFilter
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.limelight.ui.glass.liquid.GlassMoves
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.UISensor
import com.limelight.ui.glass.liquid.pressMove
import com.limelight.ui.glass.liquid.rememberGlassShadow
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The glass is on an element larger than the button and the menu together by this much: it goes too far, a low one by 22 dp. */
private val Bleed = 28.dp

/** The light of a pressed button as one even white. The button itself has two (PressFeel). */
private const val PressLight = 0.16f

/** A menu on its way out of [button], or back into it. What it looks like is read while drawing. */
@Stable
internal class MenuGrowth(
    val button: PopupButton, private val scope: CoroutineScope, private val context: GraphicsContext, attached: Boolean = true,
) : Growth {
    private val motion = MenuMotion()
    /** Goes up with every step: the numbers of [motion] are not watched by themselves. */
    private var steps by mutableIntStateOf(0)
    private var job: Job? = null
    /** What there is to see now was made in this frame. */
    private var fresh = false
    private var over = false

    /** The button is not there itself. */
    override var out by mutableStateOf(false)
        private set
    /** It is drawn unseen to warm its shaders and text before the first open. */
    var poses by mutableStateOf(false)
        private set
    /** It has been pre-warmed, and keeps its text layer until opened. */
    var kept by mutableStateOf(false)
        private set
    /** Visible to the user (not pre-warming unseen). */
    val visible: Boolean get() = out && !poses
    /** Cross-fade alpha when fading out frozen behind a newly opened modal layer. */
    var coverAlpha by mutableFloatStateOf(1f)
    var moving by mutableStateOf(false)
        private set
    /** An item may be where the button was. Before it moves it is there too, but not seen. */
    override val deaf get() = if (out) listens else Long.MAX_VALUE
    private var listens = 0L
    override var wary = false
    /** It asks something: what is behind its text is darker. */
    var asks: Boolean
        get() = motion.asks
        set(value) { motion.asks = value }

    /** All of it in the root: where the menu is when it is out, where its button is, and where the element of the glass begins. */
    var place by mutableStateOf(Rect.Zero)
        private set
    private var from = Rect.Zero
    private var unit = 1f
    var corner by mutableStateOf(Offset.Zero)
        private set
    private var limits = Constraints()
    /** Where it was to be before, while the glass is still on its way from there. */
    private var was: Rect? = null
    private var rests by mutableIntStateOf(0)

    /** The text that was there before. */
    private var before: GraphicsLayer? = null

    /** The finger on it. */
    val hand get() = button.hand

    init {
        if (attached) {
            button.menu = this
            hand.wake = { if (visible) go() }
        }
    }

    /** Where the button is just now, or was last; [or] if it never was anywhere. */
    fun start(or: Rect): Rect {
        from = button.bounds ?: from.takeIf { it != Rect.Zero } ?: or
        return from
    }

    /** To be called where the menu is placed. Returns all that its glass passes over on its way there, its button aside. */
    fun put(place: Rect, limits: Constraints, density: Density): Rect {
        rests
        Snapshot.withoutReadObservation {
            val last = this.place
            unit = density.density
            motion.lay(start(place), place, unit)
            // In another window it is where it belongs at once
            if (!visible || motion.unseen || limits != this.limits || last == Rect.Zero) {
                motion.fits()
                was = null
            } else if (place != last) {
                motion.moved()
                was = was?.around(last) ?: last
                steps++
                go()
            }
            this.limits = limits
            this.place = place
            hand.lies(place, unit)
        }
        return was?.around(place) ?: place
    }

    /** Where the element of the glass is. */
    fun hold(corner: Offset) { this.corner = corner }

    /** The text that was there before. */
    fun last(): GraphicsLayer? = before?.takeIf { !it.isReleased }

    fun page() = MenuPage(this, context.createGraphicsLayer())

    /** [page] is out of the composition. When the glass stays, other content takes its place. */
    fun left(page: MenuPage) {
        val picture = page.picture
        if (over || !out || !page.drawn) {
            context.releaseGraphicsLayer(picture)
            return
        }
        forget()
        before = picture
        motion.swap()
        hand.swap()
        fresh = true
        listens = Long.MAX_VALUE
        steps++
        go()
    }

    private fun forget() {
        before?.let(context::releaseGraphicsLayer)
        before = null
    }

    /** What it looks like just now, in the root. */
    fun now(density: Density): MenuShape = with(density) {
        steps
        val at = start(place)
        motion.lay(at, place, unit)
        val press = button.press
        val move = press?.let { pressMove(it, at.size) }
        val pressed = if (move == null) at else {
            val middle = at.center + Offset(move.x, move.y)
            val half = Offset(at.width * move.scaleX, at.height * move.scaleY) / 2f
            Rect(middle - half, middle + half)
        }
        val shape = motion.shape(pressed, GlassShapes.Menu.cornerRadius.toPx(), PressLight * (press?.pressProgress ?: 0f))
        if (motion.unseen) return shape
        // It gives way to a finger, more the more it is a menu. The side its button is on stays
        shape.to(hand.flex.of(shape.box, at.center.x > place.center.x, HandFeel.Flex * (1.0 - shape.egg), unit))
    }

    /** The row a finger is on, under the text. */
    fun mark(scope: DrawScope) {
        steps
        if (out) hand.mark(scope)
    }

    /** The light of a finger. In the root, and not with the text: that is not as large as the glass until it has come to rest. */
    fun glow(scope: DrawScope) {
        if (!out) return
        val now = now(scope)
        hand.glow(scope, now.box, now.round(), (1f - now.egg) * now.there)
    }

    /** How much larger the button is drawn than it is laid out. */
    fun zoom(density: Density): Float = button.zoom * (button.press?.let { density.pressMove(it, from.size).scaleX } ?: 1f)

    override suspend fun pose() {
        if (out) return
        poses = true
        out = true
        // Frame 1: warm DropletShader, ShadowShader, CutShader
        motion.turn(true)
        motion.step(0.08)
        steps++
        try {
            withFrameNanos {}
            // Frames 2-3: warm BoxShader and resting menu text layer
            motion.settle()
            steps++
            repeat(2) { withFrameNanos {} }
        } finally {
            unpose()
        }
    }

    private fun unpose() {
        if (!poses) return
        motion.turn(false)
        motion.settle()
        poses = false
        kept = true
        out = false
        steps++
    }

    override suspend fun run(open: Boolean) {
        unpose()
        if (open) {
            coverAlpha = 1f
            button.menu = this
            hand.wake = { if (visible) go() }
            button.leaves = false
            if (!out) fresh = true
            if (!fresh) listen()
        }
        kept = false
        hand.turn(open)
        motion.turn(open, melts = button.leaves)
        go()
        job?.join()
    }

    override fun pull(by: Float) {
        // Not before it has been seen
        if (!out || motion.unseen) return
        motion.pull(by)
        go()
    }

    private fun listen() { listens = SystemClock.uptimeMillis() + if (wary) MenuFeel.WaryDeaf else MenuFeel.Deaf }

    private fun go() {
        if (over || job?.isActive == true) return
        job = scope.launch { move() }
    }

    private suspend fun move() {
        val pace = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        var last = 0L
        while (fresh || !motion.still || !hand.still) {
            if (fresh) {
                fresh = false
                // The first frames with it come late
                if (pace != 0f) steadyFrames()
                if (!fresh) listen()
                last = 0L
                if (motion.still && hand.still) continue
            }
            out = true
            moving = true
            // What is watched changes within the frame, too: after it, the effects of the glass would hear of it one frame late
            withFrameNanos {
                if (pace == 0f) {
                    motion.settle()
                    hand.settle()
                } else if (last != 0L) {
                    val time = (it - last) / 1e9
                    motion.step((time / pace).coerceIn(0.0, 0.05))
                    hand.step(time.coerceIn(0.0, 0.05))
                }
                last = it
                steps++
                GlassMoves.step()
            }
        }
        moving = false
        forget()
        if (was != null) {
            was = null
            rests++
        }
        if (!motion.open) {
            out = false
            motion.again()
            hand.rest()
        }
    }

    override fun hold() {
        job?.cancel()
        job = null
    }

    override fun leave() {
        over = true
        coverAlpha = 1f
        job?.cancel()
        forget()
        if (button.menu === this) {
            button.menu = null
            hand.wake = {}
            hand.turn(false)
            hand.rest()
        }
    }
}

/** One content of the glass of a [MenuGrowth]. */
@Stable
internal class MenuPage(private val growth: MenuGrowth, val picture: GraphicsLayer) {
    /** It has been on the screen. */
    var drawn = false

    /** Keeps a picture of the content, for when other content comes in its place. */
    val kept = Modifier.drawWithContent {
        picture.record { this@drawWithContent.drawContent() }
        if (growth.visible) drawn = true
        drawLayer(picture)
    }
}

/** Both of them and what is between. */
private fun Rect.around(other: Rect) =
    Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

/** Whether a [GlassMenu] is in the glass of an [OverButton], and needs none of its own. */
internal val LocalOverButton = staticCompositionLocalOf { false }

/**
 * Holds a [GlassMenu], and the glass that turns from the button into it. When it is out it covers the button. With another [item] it
 * goes on as the glass of what is in it then.
 */
@Composable
internal fun OverButton(growth: MenuGrowth, item: Any, menu: @Composable () -> Unit) = Layout(
    {
        Box(Modifier.menuGlass(growth))
        Box(Modifier.graphicsLayer().drawBehind(growth::glow))
        // A tap on it is not a tap beside it
        Box(
            Modifier.deaf(growth).pointerInput(Unit) { detectTapGestures { } }.chooses(growth.hand) { growth.place.topLeft }
                .menuInk(growth).onPlaced { growth.hand.area = it }.drawBehind { growth.mark(this) },
        ) {
            key(item) {
                val page = remember(growth) { growth.page() }
                DisposableEffect(page) { onDispose { growth.left(page) } }
                Box(page.kept) { CompositionLocalProvider(LocalOverButton provides true, LocalOnGlass provides true, LocalMenuHand provides growth.hand, content = menu) }
            }
        }
        Box(Modifier.graphicsLayer().drawBehind {
            before(growth)
            icon(growth)
        })
    },
    Modifier.fillMaxSize(),
) { (glass, glow, ink, icon), limits ->
    val margin = MenuFeel.Margin.dp.roundToPx()
    val inside = ink.measure(
        Constraints(maxWidth = (limits.maxWidth - margin * 2).coerceAtLeast(0), maxHeight = (limits.maxHeight - margin * 2).coerceAtLeast(0)),
    )
    layout(limits.maxWidth, limits.maxHeight) {
        val here = coordinates?.positionInRoot() ?: Offset.Zero
        val room = Size(limits.maxWidth.toFloat(), limits.maxHeight.toFloat())
        val size = Size(inside.width.toFloat(), inside.height.toFloat())
        val button = growth.start(Rect(here + Offset(room.width, room.height) / 2f, 26.dp.toPx())).translate(-here)
        val at = overButton(button, size, room, margin.toFloat()).let { Offset(it.x.roundToInt().toFloat(), it.y.roundToInt().toFloat()) }
        // The element of the glass keeps its size all the way
        val more = Bleed.toPx()
        val way = growth.put(Rect(at + here, size), limits, this@Layout).translate(-here)
        val left = floor(minOf(button.left, way.left) - more)
        val top = floor(minOf(button.top, way.top) - more)
        val right = ceil(maxOf(button.right, way.right) + more)
        val bottom = ceil(maxOf(button.bottom, way.bottom) + more)
        growth.hold(Offset(left, top) + here)
        glass.measure(Constraints.fixed((right - left).toInt(), (bottom - top).toInt())).place(left.toInt(), top.toInt())
        // In an element of no size nothing would be left of its cuts
        glow.measure(Constraints.fixed(limits.maxWidth + here.x.roundToInt().coerceAtLeast(0), limits.maxHeight + here.y.roundToInt().coerceAtLeast(0)))
            .place(-here.x.roundToInt(), -here.y.roundToInt())
        inside.place(at.x.toInt(), at.y.toInt())
        icon.measure(Constraints.fixed(0, 0)).place(-here.x.roundToInt(), -here.y.roundToInt())
    }
}

/** Where the text of a menu ends: never to be seen, as [GlassShapes.Cut]. */
private data class Blob(private val at: Rect, private val r: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(at, CornerRadius(r)))
}

/** The menu and the drop, without what is between them: for where no shader draws them. */
private data class Blobs(private val box: Rect, private val r: Float, private val drop: Rect?) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val menu = Placed(box, r)
        if (drop == null) return menu.createOutline(size, layoutDirection, density)
        val both = listOf(menu, Placed(drop, drop.minDimension / 2f)).map { one -> Path().apply { addOutline(one.createOutline(size, layoutDirection, density)) } }
        return Outline.Generic(Path().apply { op(both[0], both[1], PathOperation.Union) })
    }
}

/** The radius of the corners for what cannot draw an egg. */
private fun MenuShape.round(): Float = lerp(r, box.minDimension / 2f, egg)

private fun MenuShape.blobs(by: Offset): Shape = Blobs(box.translate(by), round(), drop?.translate(by))

/** The text of the menu: it is in the middle of the glass, grows with it, bends with its edge and ends where it ends. */
private fun Modifier.menuInk(growth: MenuGrowth): Modifier = this
    .graphicsLayer {
        // In its full size before it comes, or the keyboard would find nothing in it to start on
        if (!growth.out && !growth.kept) { alpha = 0f; return@graphicsLayer }
        if (growth.kept) { alpha = 1f; clip = false; return@graphicsLayer }
        val now = growth.now(this)
        // On its way the shader cuts it. It has no bounds of its own: where nothing else sets them the system works it out for the whole
        // screen, in two pictures of 40 MB, which the first frame with text in it had to wait for (TB390FU, 2026-12-29)
        shape = if (GlassSupport.shader && !now.plain) Blob(now.all.translate(-growth.place.topLeft).inflate(2f), 0f)
        else if (now.plain) Blob(now.box.translate(-growth.place.topLeft), now.r) else now.blobs(-growth.place.topLeft)
        clip = true
    }
    .graphicsLayer {
        if (!growth.out && !growth.kept) return@graphicsLayer
        if (growth.kept) {
            translationX = 0f
            translationY = 0f
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            renderEffect = null
            compositingStrategy = CompositingStrategy.Offscreen
            return@graphicsLayer
        }
        val now = growth.now(this)
        val move = now.box.center - growth.place.center
        translationX = move.x
        translationY = move.y
        scaleX = now.size * now.wide
        scaleY = now.size * now.high
        alpha = now.ink * now.there
        renderEffect = if (now.ink <= 0f) null
        else if (GlassSupport.shader && !now.plain && Build.VERSION.SDK_INT >= 33) cut(now, growth.place.size, this)
        else blurOf(now.haze)
        // As a picture while it changes its size: every letter would be drawn anew otherwise
        compositingStrategy = if (growth.moving || growth.poses) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }

/** The text that was there before, where the new one is. In the root. */
private fun DrawScope.before(growth: MenuGrowth) {
    if (!growth.out) return
    val now = growth.now(this)
    if (now.gone <= 0f) return
    val last = growth.last() ?: return
    last.alpha = now.gone * now.there
    last.renderEffect = blurOf(now.goneHaze)
    val half = Offset(last.size.width / 2f, last.size.height / 2f)
    clipRect(now.box.left, now.box.top, now.box.right, now.box.bottom) {
        translate(now.box.center.x - half.x, now.box.center.y - half.y) { scale(now.size, half) { drawLayer(last) } }
    }
}

/** The icon of the button, or what else is on it, on the glass in its place. In the root. */
private fun DrawScope.icon(growth: MenuGrowth) {
    if (!growth.out) return
    val face = growth.button.face?.takeIf { !it.isReleased } ?: return
    val now = growth.now(this)
    val at = now.drop ?: now.box
    if (now.own <= 0f || face.size.width <= 0) return
    face.alpha = now.own
    face.renderEffect = blurOf(now.ownHaze)
    // It grows with the drop: cut off at the edges of one that is still small, its blur would end in a straight line
    val zoom = growth.zoom(this).let { minOf(it, at.width / face.size.width, at.height / face.size.height) }
    withTransform({
        translate(at.center.x - face.size.width / 2f, at.center.y - face.size.height / 2f)
        scale(zoom, zoom, Offset(face.size.width / 2f, face.size.height / 2f))
    }) { drawLayer(face) }
}

/** What is behind the button turns into what is behind the menu: a button on a card looks through the card, a menu does not. */
private class Passing(private val menu: Backdrop, private val growth: MenuGrowth) : Backdrop {
    override val isCoordinatesDependent get() = true

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        with(menu) { drawBackdrop(density, coordinates, layerBlock) }
        val button = growth.button.behind ?: return
        val now = growth.now(this)
        val share = now.tone
        if (share <= 0f) return
        val around = now.all.translate(-growth.corner).inflate(Bleed.toPx())
        drawContext.canvas.saveLayer(around, Paint().apply { alpha = share })
        // In a card that is larger than it was laid out, its picture is as well
        scale(growth.button.zoom, Offset.Zero) { with(button) { drawBackdrop(density, coordinates, layerBlock) } }
        drawContext.canvas.restore()
    }
}

/** The glass from the button to the menu, as one surface: at rest it looks as a [GlassKind.Menu] in [GlassShapes.Menu] does. */
@Composable
private fun Modifier.menuGlass(growth: MenuGrowth): Modifier {
    val backdrop = LocalGlassBackdrop.current
    val light = LocalGlassLight.current
    fun Density.now() = growth.now(this)
    fun MenuShape.here() = box.translate(-growth.corner)
    fun MenuShape.blobs() = blobs(-growth.corner)
    if (backdrop == null || !GlassSupport.blur) return this
        .graphicsLayer {
            val now = now()
            alpha = if (growth.out) now.there else 0f
            shape = if (now.plain) Placed(now.here(), now.r) else now.blobs()
            clip = true
            shadowElevation = 14.dp.toPx()
            ambientShadowColor = Color.Black.copy(alpha = 0.3f)
            spotShadowColor = ambientShadowColor
        }
        .drawBehind {
            val now = now()
            drawRect(lerp(lerp(GlassKind.Plain.flat, growth.button.paint?.invoke() ?: GlassKind.Plain.flat, now.tone), GlassKind.Menu.flat, now.body))
            if (now.glow > 0f) drawRect(Color.White.copy(alpha = now.glow))
            // As hairline: a border is inside the edge, and whole pixels wide
            line(now.here(), now.round(), 0f, ceil(GlassLook.lineWide(0.5f).dp.toPx()), GlassLook.line(GlassColors.Line))
        }
    val density = LocalDensity.current
    // A button of paint has no edge and no shadow of its own
    val lined = remember(growth, density) { { if (growth.button.paint != null) 1f - growth.now(density).tone else 1f } }
    val shadow = rememberGlassShadow(GlassShapes.Menu, lined, lined = false)
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return then(
        remember(backdrop, light, growth, density, shadow) {
            Modifier
                .graphicsLayer {
                    alpha = growth.now(this).there
                    // Not as one picture, which would cut the shadow off
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawWithContent { if (growth.out) drawContent() }
                .drawBehind {
                    val now = now()
                    val at = now.here()
                    if (!now.plain && GlassSupport.shader && Build.VERSION.SDK_INT >= 33) dropletShadow(now, growth.corner, lined())
                    else {
                        // Scale the cached resting shadow so sub-pixel settling never re-blurs or re-allocates its texture
                        val rest = growth.place.translate(-growth.corner)
                        val sx = if (rest.width > 0f) at.width / rest.width else 1f
                        val sy = if (rest.height > 0f) at.height / rest.height else 1f
                        withTransform({
                            translate(at.center.x - rest.center.x, at.center.y - rest.center.y)
                            scale(sx, sy, pivot = rest.center)
                        }) {
                            inset(rest.left, rest.top, size.width - rest.right, size.height - rest.bottom) {
                                shadow.under(this, GlassShapes.Menu.cornerRadius.toPx())
                            }
                        }
                    }
                    if (!GlassSupport.shader) line(at, now.round(), -RimLook.DarkWide.toPx(), 0f, Color.Black.copy(alpha = RimLook.Dark))
                }
                .drawBackdrop(
                    backdrop = Passing(backdrop, growth),
                    shape = { if (GlassSupport.shader) RectangleShape else density.now().let { if (it.plain) Placed(it.here(), it.r) else it.blobs() } },
                    effects = {
                        if (Build.VERSION.SDK_INT >= 31) menuEffect(now(), growth.corner, growth.button, light, lined())
                        // The edge of the picture is far outside the glass
                        padding = 0f
                    },
                    highlight = null,
                    shadow = null,
                    // Fixed clip per phase: avoids per-frame Skia Vulkan blur reallocations while keeping plain settling tight (-35% blur pixels)
                    onDrawBehind = {
                        val s = now()
                        val clip = when {
                            !GlassSupport.shader -> s.all.translate(-growth.corner).inflate(2f)
                            s.plain && growth.place != Rect.Zero -> growth.place.translate(-growth.corner).inflate(14.dp.toPx())
                            else -> null
                        }
                        drawContext.canvas.save()
                        if (clip != null) drawContext.canvas.clipRect(
                            clip.left.coerceAtLeast(0f), clip.top.coerceAtLeast(0f),
                            clip.right.coerceAtMost(size.width), clip.bottom.coerceAtMost(size.height),
                        )
                    },
                    onDrawSurface = {
                        drawContext.canvas.restore()
                        if (GlassSupport.shader) watchLook() else {
                            val now = now()
                            drawRect(now.fill(growth.button))
                            if (now.glow > 0f) drawRect(Color.White.copy(alpha = now.glow), blendMode = BlendMode.Plus)
                            val at = now.here()
                            line(at, now.round(), 0f, RimLook.InnerWide.toPx(), Color.White.copy(alpha = RimLook.Inner), BlendMode.Plus)
                            line(at, now.round(), 0f, RimLook.lightWide(this), Color.White.copy(alpha = RimLook.flatLight), BlendMode.Plus)
                        }
                    },
                )
        },
    )
}

/** For glass that a shader draws all of: new numbers for an effect do not ask for a frame, what is read while drawing does. */
internal fun watchLook() {
    GlassLook.clear
    GlassLook.bold
}

/** A line from [from] to [to] pixels inside the edge, of glass that no shader draws. It is another one on every frame of the way. */
internal fun DrawScope.line(at: Rect, r: Float, from: Float, to: Float, color: Color, mode: BlendMode = BlendMode.SrcOver) {
    val middle = (from + to) / 2f
    val inside = at.deflate(middle)
    linePaint.color = color
    linePaint.blendMode = mode
    linePaint.strokeWidth = to - from
    linePieces.shape(inside.left, inside.top, inside.right, inside.bottom, (r - middle).coerceAtLeast(0f))
        .draw(drawContext.canvas.nativeCanvas, linePaint.nativePaint)
}

/** Drawing is for the main thread only. */
private val linePieces by lazy(LazyThreadSafetyMode.NONE) { SquirclePieces() }
private val linePaint by lazy(LazyThreadSafetyMode.NONE) { Paint().apply { style = PaintingStyle.Stroke } }

/** From the light or coloured glass of a button to the dark one of a menu, mixed as they are seen. */
private fun MenuShape.fill(button: PopupButton): Color {
    val glass = button.glass
    val solid = GlassKind.Plain.solid.let { if (glass != null) lerp(LightSolid, it, glass.contentColor.red) else it }
    val clear = GlassLook.paint(GlassKind.Plain.fill, GlassKind.Plain.solid)
    val own = button.paint?.invoke() ?: GlassLook.paint(GlassKind.Plain.fill, solid)
    return mixed(if (own == clear) own else mixed(clear, own, tone), GlassKind.Menu.paint, body)
}

/** @param edge how much there is of the lines around it */
@RequiresApi(31)
private fun BackdropEffectScope.menuEffect(now: MenuShape, corner: Offset, button: PopupButton, light: UISensor?, edge: Float) {
    val t = now.body
    // What the glass of the button minds of the picture behind it: -1 for black and 1 for white
    val bright = button.glass?.look?.times(now.tone)
    // As a button on a cover, or as the kit's vibrancy. A menu has the screen behind it darker, so that text can be read on any colour
    val lit = bright?.let { if (it > 0f) lerp(0.1f, 0.5f, it) else lerp(0.1f, -0.2f, -it) } ?: 0f
    val flat = bright?.let { if (it > 0f) lerp(1f, 0f, it) else 1f } ?: 1f
    fun dark(look: PopupLook) = GlassLook.dim(look.glassDim, look.clearDim)
    val dark = lerp(dark(PopupLook.Menu), dark(PopupLook.Ask), now.ask) * t
    colorFilter(ColorFilter.colorMatrix(colors(1f - dark, lerp(lit, 0f, t), lerp(flat, 1f, t))))
    val plain = renderEffect
    val thin = GlassKind.Plain.haze.dp.toPx().let { if (bright == null) it else if (bright > 0f) lerp(it, it * 2f, bright) else lerp(it, it / 4f, -bright) }
    val radius = lerp(thin, blurRadius(MenuMix.soft.toPx()), t)
    val deep = lerp(GlassKind.Plain.lensHeightDp, GlassKind.Menu.lensHeightDp, t).dp.toPx()
    val amount = lerp(GlassKind.Plain.lensAmountDp, GlassKind.Menu.lensAmountDp, t).dp.toPx() * edge
    val wide = GlassKind.Menu.haze.dp.toPx()
    if (now.plain && GlassLook.clear > -1f && DepthBlurValues.canUseDepthBlur(GlassKind.Menu, wide) && Build.VERSION.SDK_INT >= 33) {
        val at = now.box.translate(-corner)
        // Refract first so depth blur keeps the 5dp outer edge crisp instead of sampling deep full-blur pixels.
        val bent = refractEffect(plain, at, now.r, minOf(deep, at.size.minDimension / 2f), amount)
        var all: RenderEffect? = BlurEffect(bent, radius, radius)
        if (t > 0f) {
            val sharp = MenuMix.Sharp * t
            val base = depthBlurEffect(bent, at, now.r, wide, DepthBlurValues.EDGE_DP.dp.toPx())
            all = all.under(base, (1f - MenuMix.Sharp - MenuMix.Soft) * t / (1f - sharp)).under(bent, sharp)
        }
        renderEffect = all
        boxSurfaceEffect(at, now.r, now.fill(button), now.glow, light, edge)
        return
    }
    var all: RenderEffect? = BlurEffect(plain, radius, radius)
    // Under paint nothing of it is seen
    if (GlassLook.clear <= -1f) all = plain
    else if (t > 0f) {
        val sharp = MenuMix.Sharp * t
        // Laid over each other: what is on top takes its share of all that is below
        all = all.under(BlurEffect(plain, wide, wide), (1f - MenuMix.Sharp - MenuMix.Soft) * t / (1f - sharp)).under(plain, sharp)
    }
    renderEffect = all
    if (!GlassSupport.shader) return
    if (now.plain) {
        val at = now.box.translate(-corner)
        boxEffect(at, now.r, minOf(deep, at.size.minDimension / 2f), amount, now.fill(button), now.glow, light, edge)
    } else dropletEffect(now, corner, deep, amount, now.fill(button), light, edge)
}

/**
 * The lens, the [fill] and the edge of glass that is only in [box] of its element, over the effects so far.
 *
 * @param deep how far in from the edge it bends what is behind, and by how much ([amount])
 * @param edge how much there is of the lines around it
 */
internal fun BackdropEffectScope.boxEffect(
    box: Rect, r: Float, deep: Float, amount: Float, fill: Color, glow: Float, light: UISensor?, edge: Float = 1f,
) {
    val curve = SquircleCurve(box.width, box.height, r)
    val angle = (light?.gravityAngle ?: 45f) * (PI / 180f).toFloat()
    runtimeShaderEffect("Box", BoxShader, "content") {
        setFloatUniform("box", box.center.x, box.center.y, box.width / 2f, box.height / 2f)
        setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        setFloatUniform("corner", curve.r, minOf(curve.r * 1.5f, box.size.minDimension / 2f))
        setFloatUniform("lens", deep, amount)
        setColorUniform("fill", fill)
        setFloatUniform("glow", glow)
        setFloatUniform("light", cos(angle), sin(angle), GlassLook.bold)
        setFloatUniform("line", RimLook.lightWide(this@boxEffect), RimLook.light * edge, RimLook.InnerWide.toPx(), RimLook.Inner * edge)
        setFloatUniform("dark", RimLook.DarkWide.toPx(), RimLook.Dark * edge)
    }
}

/** Darker by [dark], then the kit's colorControls. */
internal fun colors(dark: Float, brightness: Float = 0f, contrast: Float = 1f, saturation: Float = 1.5f): ColorMatrix {
    val c = contrast * dark
    val r = c * 0.213f * (1f - saturation)
    val g = c * 0.715f * (1f - saturation)
    val b = c * 0.072f * (1f - saturation)
    val s = c * saturation
    val t = (0.5f - contrast * 0.5f + brightness) * 255f
    return ColorMatrix(
        floatArrayOf(
            r + s, g, b, 0f, t,
            r, g + s, b, 0f, t,
            r, g, b + s, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/** box: its middle and half its size. curve: its [SquircleCurve]. corner: the radius, and the one the lens takes for the way out. */
private const val BoxShader = SquircleShader + GrainShader + """
uniform shader content;
uniform float4 box;
uniform float3 curve;
uniform float2 corner;
uniform float2 lens;
layout(color) uniform half4 fill;
uniform float glow;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

float2 wayOut(float2 p, float2 q) {
    float2 side = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    if (q.x >= 0.0 || q.y >= 0.0) return side * max(q, 0.0) / max(length(max(q, 0.0)), 1e-4);
    return side * (q.x >= q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
}

half4 main(float2 coord) {
    float2 p = coord - box.xy;
    float2 far = abs(p) - box.zw;
    float outside = outsideSquircle(far, curve);
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float2 arc = far + corner.x;
    float inside = min(length(max(arc, 0.0)) - corner.x + min(max(arc.x, arc.y), 0.0), 0.0);
    float2 at = coord;
    if (-inside < lens.x) {
        float k = 1.0 + inside / lens.x;
        float2 way = wayOut(p, far + corner.y) + p / max(length(p), 1e-4);
        at -= (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * way / max(length(way), 1e-4);
    }
    float3 c = content.eval(at).rgb;
    c = mix(c, float3(fill.rgb), float(fill.a)) + glow + grain(coord);
    float lit = mix(0.05 + 0.95 * pow(abs(dot(wayOut(p, arc), light.xy)), 1.5), 0.6, light.z);
    c += lit * (line.y * clamp(outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}"""

/** What Android calls the radius of a blur, for one of [deviation] pixels: it blurs by 0.577 radii and half a pixel. */
internal fun blurRadius(deviation: Float): Float = ((deviation - 0.5f) / 0.57735f).coerceAtLeast(0f)

private val BlurCache = arrayOfNulls<BlurEffect>(128)

/** Null where nothing would be blurred. Cached in 0.5px buckets so text/icon crossfades do not allocate per frame. */
internal fun blurOf(deviation: Float): BlurEffect? {
    if (!GlassSupport.blur) return null
    val r = blurRadius(deviation)
    if (r <= 0f) return null
    val bucket = kotlin.math.round(r * 2f).toInt()
    if (bucket <= 0) return null
    if (bucket < BlurCache.size) {
        return BlurCache[bucket] ?: BlurEffect(bucket * 0.5f, bucket * 0.5f, TileMode.Decal).also { BlurCache[bucket] = it }
    }
    return BlurEffect(r, r, TileMode.Decal)
}
