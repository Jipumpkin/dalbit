// No reference: glass in Kyant's catalog keeps its shape. The way in is the same as DropGlass.kt's (its SdfShader), the bend is that
// of its lens (Shaders.kt), the rim that of GlassEdge.kt. How it moves is MenuMotion.kt, the look is the user's ui-prototype/menu.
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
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

/** The glass is on an element larger than the button and the menu together by this much: it swells, leans and goes a little too far. */
private val Bleed = 12.dp

/** The light of a pressed button as one even white. The button itself has two (PressFeel). */
private const val PressLight = 0.16f

/** A menu on its way out of [button], or back into it. What it looks like is read while drawing. */
@Stable
internal class MenuGrowth(val button: PopupButton, private val scope: CoroutineScope, private val context: GraphicsContext) : Growth {
    private val motion = MenuMotion()
    /** Goes up with every step: the numbers of [motion] are not watched by themselves. */
    private var steps by mutableIntStateOf(0)
    private var job: Job? = null
    /** What there is to see now was made in this frame. */
    private var fresh = false
    private var over = false

    /** The button is only the glass that is left of it. */
    override var out by mutableStateOf(false)
        private set
    var moving by mutableStateOf(false)
        private set
    /** How much there is of the empty button. */
    var under by mutableFloatStateOf(0f)
        private set
    /** See [MenuMotion.away]. */
    val away: Float get() { steps; return motion.away }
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
    var corner by mutableStateOf(Offset.Zero)
        private set
    private var limits = Constraints()
    /** Where it was to be before, while the glass is still on its way from there. */
    private var was: Rect? = null
    private var rests by mutableIntStateOf(0)

    /** The text that was there before. */
    private var before: GraphicsLayer? = null

    init { button.menu = this }

    /** Where the button is just now, or was last; [or] if it never was anywhere. */
    fun start(or: Rect): Rect {
        from = button.bounds ?: from.takeIf { it != Rect.Zero } ?: or
        return from
    }

    /** To be called where the menu is placed. Returns all that its glass passes over on its way there, its button aside. */
    fun put(place: Rect, limits: Constraints): Rect {
        rests
        Snapshot.withoutReadObservation {
            val last = this.place
            // In another window it is where it belongs at once
            if (!out || motion.unseen || limits != this.limits || last == Rect.Zero) {
                motion.fits()
                was = null
            } else if (place != last) {
                motion.moved(last, place)
                was = was?.around(last) ?: last
                steps++
                go()
            }
            this.limits = limits
            this.place = place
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
        val press = button.press
        val move = press?.let { pressMove(it, at.size) }
        val pressed = if (move == null) at else {
            val middle = at.center + Offset(move.x, move.y)
            val half = Offset(at.width * move.scaleX, at.height * move.scaleY) / 2f
            Rect(middle - half, middle + half)
        }
        motion.shape(at, pressed, place, GlassShapes.Menu.cornerRadius.toPx(), this.density, PressLight * (press?.pressProgress ?: 0f))
    }

    /** How much larger the button is drawn than it is laid out. */
    fun zoom(density: Density): Float = button.zoom * (button.press?.let { density.pressMove(it, from.size).scaleX } ?: 1f)

    override suspend fun run(open: Boolean) {
        if (open) {
            button.leaves = false
            if (!out) fresh = true
            if (!fresh) listen()
        }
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
        while (fresh || !motion.still) {
            if (fresh) {
                fresh = false
                // The first frames with it come late
                if (pace != 0f) steadyFrames()
                if (!fresh) listen()
                last = 0L
                if (motion.still) continue
            }
            out = true
            moving = true
            // What is watched changes within the frame, too: after it, the effects of the glass would hear of it one frame late
            withFrameNanos {
                if (pace == 0f) motion.settle()
                else if (last != 0L) motion.step(((it - last) / 1e9 / pace).coerceIn(0.0, 0.05))
                last = it
                under = motion.under
                steps++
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
        }
    }

    override fun leave() {
        over = true
        job?.cancel()
        forget()
        if (button.menu === this) button.menu = null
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
        if (growth.out) drawn = true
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
        // A tap on it is not a tap beside it
        Box(Modifier.deaf(growth).pointerInput(Unit) { detectTapGestures { } }.menuInk(growth)) {
            key(item) {
                val page = remember(growth) { growth.page() }
                DisposableEffect(page) { onDispose { growth.left(page) } }
                Box(page.kept) { CompositionLocalProvider(LocalOverButton provides true, LocalOnGlass provides true, content = menu) }
            }
        }
        Box(Modifier.graphicsLayer().drawBehind {
            before(growth)
            icon(growth)
        })
    },
    Modifier.fillMaxSize(),
) { (glass, ink, icon), limits ->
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
        val way = growth.put(Rect(at + here, size), limits).translate(-here)
        val left = floor(minOf(button.left, way.left) - more)
        val top = floor(minOf(button.top, way.top) - more)
        val right = ceil(maxOf(button.right, way.right) + more)
        val bottom = ceil(maxOf(button.bottom, way.bottom) + more)
        growth.hold(Offset(left, top) + here)
        glass.measure(Constraints.fixed((right - left).toInt(), (bottom - top).toInt())).place(left.toInt(), top.toInt())
        inside.place(at.x.toInt(), at.y.toInt())
        icon.measure(Constraints.fixed(0, 0)).place(-here.x.roundToInt(), -here.y.roundToInt())
    }
}

/** A round rectangle anywhere in an element. */
private data class Blob(private val at: Rect, private val r: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(at, CornerRadius(r)))
}

/** The text of the menu: it hangs at the corner of the glass, grows with it and ends where it ends. */
private fun Modifier.menuInk(growth: MenuGrowth): Modifier = this
    .graphicsLayer {
        // In its full size before it comes, or the keyboard would find nothing in it to start on
        if (!growth.out) { alpha = 0f; return@graphicsLayer }
        val now = growth.now(this)
        shape = Blob(now.box.translate(-growth.place.topLeft), now.r)
        clip = true
    }
    .graphicsLayer {
        if (!growth.out) return@graphicsLayer
        val now = growth.now(this)
        val move = now.box.topLeft - growth.place.topLeft
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = move.x
        translationY = move.y
        scaleX = now.size
        scaleY = now.size
        alpha = now.ink * now.there
        renderEffect = if (now.ink > 0f) blurOf(now.haze) else null
        // As a picture while it changes its size: every letter would be drawn anew otherwise
        compositingStrategy = if (growth.moving) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }

/** The text that was there before, where the new one is. In the root. */
private fun DrawScope.before(growth: MenuGrowth) {
    if (!growth.out) return
    val now = growth.now(this)
    if (now.gone <= 0f) return
    val last = growth.last() ?: return
    last.alpha = now.gone * now.there
    last.renderEffect = blurOf(now.goneHaze)
    clipRect(now.box.left, now.box.top, now.box.right, now.box.bottom) {
        translate(now.box.left, now.box.top) { scale(now.size, Offset.Zero) { drawLayer(last) } }
    }
}

/** The icon of the button, or what else is on it, in the middle of the glass. In the root. */
private fun DrawScope.icon(growth: MenuGrowth) {
    if (!growth.out) return
    val face = growth.button.face?.takeIf { !it.isReleased } ?: return
    val now = growth.now(this)
    if (now.own <= 0f || face.size.width <= 0) return
    face.alpha = now.own
    face.renderEffect = blurOf(now.ownHaze)
    val zoom = growth.zoom(this)
    withTransform({
        translate(now.box.center.x - face.size.width / 2f, now.box.center.y - face.size.height / 2f)
        scale(zoom, zoom, Offset(face.size.width / 2f, face.size.height / 2f))
    }) { drawLayer(face) }
}

/** What is behind the button turns into what is behind the menu: a button on a card looks through the card, a menu does not. */
private class Passing(private val menu: Backdrop, private val growth: MenuGrowth) : Backdrop {
    override val isCoordinatesDependent get() = true

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        with(menu) { drawBackdrop(density, coordinates, layerBlock) }
        val button = growth.button.behind ?: return
        val share = 1f - growth.away
        if (share <= 0f) return
        val around = growth.now(this).box.translate(-growth.corner).inflate(Bleed.toPx())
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
    if (backdrop == null || !GlassSupport.blur) return this
        .graphicsLayer {
            val now = now()
            alpha = if (growth.out) now.there else 0f
            shape = Blob(now.here(), now.r)
            clip = true
            shadowElevation = 14.dp.toPx()
            ambientShadowColor = Color.Black.copy(alpha = 0.3f)
            spotShadowColor = ambientShadowColor
        }
        .drawBehind {
            val now = now()
            drawRect(lerp(growth.button.paint?.invoke() ?: GlassKind.Plain.flat, GlassKind.Menu.flat, now.body))
            if (now.glow > 0f) drawRect(Color.White.copy(alpha = now.glow))
            // As hairline: a border is inside the edge, and whole pixels wide
            line(now.here(), now.r, 0f, ceil(GlassLook.lineWide(0.5f).dp.toPx()), GlassLook.line(GlassColors.Line))
        }
    val density = LocalDensity.current
    // A button of paint has no edge and no shadow of its own
    val lined = remember(growth) { { if (growth.button.paint != null) growth.away else 1f } }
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
                    inset(at.left, at.top, size.width - at.right, size.height - at.bottom) { shadow.under(this, now.r) }
                    if (!GlassSupport.shader) line(at, now.r, -RimLook.DarkWide.toPx(), 0f, Color.Black.copy(alpha = RimLook.Dark))
                }
                .drawBackdrop(
                    backdrop = Passing(backdrop, growth),
                    shape = { if (GlassSupport.shader) RectangleShape else density.now().let { Blob(it.here(), it.r) } },
                    effects = {
                        if (Build.VERSION.SDK_INT >= 31) menuEffect(now(), growth.corner, growth.button, light, lined())
                        // The edge of the picture is far outside the glass
                        padding = 0f
                    },
                    highlight = null,
                    shadow = null,
                    // Only the part with glass on it is worked out: until the library has drawn what is behind, the clip stays
                    onDrawBehind = {
                        val at = now().here().inflate(2f)
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(at.left, at.top, at.right, at.bottom)
                    },
                    onDrawSurface = {
                        drawContext.canvas.restore()
                        if (GlassSupport.shader) watchLook() else {
                            val now = now()
                            drawRect(now.fill(growth.button))
                            if (now.glow > 0f) drawRect(Color.White.copy(alpha = now.glow), blendMode = BlendMode.Plus)
                            val at = now.here()
                            line(at, now.r, 0f, RimLook.InnerWide.toPx(), Color.White.copy(alpha = RimLook.Inner), BlendMode.Plus)
                            line(at, now.r, 0f, RimLook.lightWide(this), Color.White.copy(alpha = RimLook.flatLight), BlendMode.Plus)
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

/** A line from [from] to [to] pixels inside the edge. */
internal fun DrawScope.line(at: Rect, r: Float, from: Float, to: Float, color: Color, mode: BlendMode = BlendMode.SrcOver) {
    val middle = (from + to) / 2f
    val inside = at.deflate(middle)
    drawRoundRect(color, inside.topLeft, inside.size, CornerRadius((r - middle).coerceAtLeast(0f)), Stroke(to - from), blendMode = mode)
}

/** From the light or coloured glass of a button to the dark one of a menu, mixed as they are seen. */
private fun MenuShape.fill(button: PopupButton): Color {
    val glass = button.glass
    val solid = GlassKind.Plain.solid.let { if (glass != null) lerp(LightSolid, it, glass.contentColor.red) else it }
    return mixed(button.paint?.invoke() ?: GlassLook.paint(GlassKind.Plain.fill, solid), GlassKind.Menu.paint, body)
}

/** @param edge how much there is of the lines around it */
@RequiresApi(31)
private fun BackdropEffectScope.menuEffect(now: MenuShape, corner: Offset, button: PopupButton, light: UISensor?, edge: Float) {
    val t = now.body
    // What the glass of the button minds of the picture behind it: -1 for black and 1 for white
    val bright = button.glass?.look
    // As a button on a cover, or as the kit's vibrancy. A menu has the screen behind it darker, so that text can be read on any colour
    val lit = bright?.let { if (it > 0f) lerp(0.1f, 0.5f, it) else lerp(0.1f, -0.2f, -it) } ?: 0f
    val flat = bright?.let { if (it > 0f) lerp(1f, 0f, it) else 1f } ?: 1f
    fun dark(look: PopupLook) = GlassLook.dim(look.glassDim, look.clearDim)
    val dark = lerp(dark(PopupLook.Menu), dark(PopupLook.Ask), now.ask) * t
    colorFilter(ColorFilter.colorMatrix(colors(1f - dark, lerp(lit, 0f, t), lerp(flat, 1f, t))))
    val plain = renderEffect
    val thin = GlassKind.Plain.haze.dp.toPx().let { if (bright == null) it else if (bright > 0f) lerp(it, it * 2f, bright) else lerp(it, it / 4f, -bright) }
    val radius = lerp(thin, blurRadius(MenuMix.soft.toPx()), t)
    var all: RenderEffect? = BlurEffect(plain, radius, radius)
    // Under paint nothing of it is seen
    if (GlassLook.clear <= -1f) all = plain
    else if (t > 0f) {
        val wide = GlassKind.Menu.haze.dp.toPx()
        val sharp = MenuMix.Sharp * t
        // Laid over each other: what is on top takes its share of all that is below
        all = all.under(BlurEffect(plain, wide, wide), (1f - MenuMix.Sharp - MenuMix.Soft) * t / (1f - sharp)).under(plain, sharp)
    }
    renderEffect = all
    if (!GlassSupport.shader) return
    val at = now.box.translate(-corner)
    val deep = minOf(lerp(GlassKind.Plain.lensHeightDp, GlassKind.Menu.lensHeightDp, t).dp.toPx(), at.size.minDimension / 2f)
    boxEffect(at, now.r, now.smooth, deep, lerp(GlassKind.Plain.lensAmountDp, GlassKind.Menu.lensAmountDp, t).dp.toPx() * edge, now.fill(button), now.glow, light, edge)
}

/**
 * The lens, the [fill] and the edge of glass that is only in [box] of its element, over the effects so far.
 *
 * @param smooth how much of a squircle its corners are
 * @param deep how far in from the edge it bends what is behind, and by how much ([amount])
 * @param edge how much there is of the lines around it
 * @param even 1 for a light that is as bright all around, 0 for one that comes from where [light] says
 */
internal fun BackdropEffectScope.boxEffect(
    box: Rect, r: Float, smooth: Float, deep: Float, amount: Float, fill: Color, glow: Float, light: UISensor?, edge: Float = 1f,
    even: Float = 0f,
) {
    val round = lerp(1f, SquircleReach, smooth)
    val short = box.size.minDimension / 2f
    // On a small one there is no room for the long corners
    val reach = minOf(r * round, maxOf(short, r))
    val angle = (light?.gravityAngle ?: 45f) * (PI / 180f).toFloat()
    runtimeShaderEffect("Box", BoxShader, "content") {
        setFloatUniform("box", box.center.x, box.center.y, box.width / 2f, box.height / 2f)
        setFloatUniform("corner", r, reach, 2f + (SquirclePower - 2f) * (reach / r - 1f) / (SquircleReach - 1f), minOf(r * 1.5f, short))
        setFloatUniform("lens", deep, amount)
        setColorUniform("fill", fill)
        setFloatUniform("glow", glow)
        setFloatUniform("light", cos(angle), sin(angle), maxOf(even, GlassLook.bold))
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

/**
 * The continuous corner of Kyant's RoundedRectangle as a curve x^n + y^n = 1: how many radii it reaches along the sides, and n.
 * It is within .003 radii of the path, a third of a pixel on a tablet.
 */
private const val SquircleReach = 1.33f
private const val SquirclePower = 2.8f

/** box: its middle and half its size. corner: the radius, the reach and the power of its curve, and the radius the lens takes for the way out. */
private const val BoxShader = """
uniform shader content;
uniform float4 box;
uniform float4 corner;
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
    float outside = max(far.x, far.y);
    float2 q = far / corner.y + 1.0;
    if (q.x > 0.0 && q.y > 0.0) {
        float f = pow(pow(q.x, corner.z) + pow(q.y, corner.z), 1.0 / corner.z);
        outside = (f - 1.0) * corner.y / length(pow(q / f, float2(corner.z - 1.0)));
    }
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float2 arc = far + corner.x;
    float inside = min(length(max(arc, 0.0)) - corner.x + min(max(arc.x, arc.y), 0.0), 0.0);
    float2 at = coord;
    if (-inside < lens.x) {
        float k = 1.0 + inside / lens.x;
        float2 way = wayOut(p, far + corner.w) + p / max(length(p), 1e-4);
        at -= (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * way / max(length(way), 1e-4);
    }
    float3 c = content.eval(at).rgb;
    c = mix(c, float3(fill.rgb), float(fill.a)) + glow;
    float lit = mix(0.05 + 0.95 * pow(abs(dot(wayOut(p, arc), light.xy)), 1.5), 0.6, light.z);
    c += lit * (line.y * clamp(outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}"""

/** What Android calls the radius of a blur, for one of [deviation] pixels: it blurs by 0.577 radii and half a pixel. */
internal fun blurRadius(deviation: Float): Float = ((deviation - 0.5f) / 0.57735f).coerceAtLeast(0f)

/** Null where nothing would be blurred. */
internal fun blurOf(deviation: Float): BlurEffect? =
    blurRadius(deviation).takeIf { GlassSupport.blur && it > 0f }?.let { BlurEffect(it, it, TileMode.Decal) }
