// 참고: 한 요소 안에서 유리의 상자만 바꾸는 방식은 MenuGlass.kt, 앞의 내용을 그림으로 두는 방식은 Melt.kt.
package com.limelight.ui.glass

import android.graphics.ColorMatrixColorFilter
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy as LayerStrategy
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.colorFilter
import com.kyant.shapes.RoundedRectangle
import com.limelight.ui.glass.liquid.GlassMoves
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.rememberGlassShadow
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.RenderEffect as AndroidRenderEffect

/** Room for the dark line around the glass, and for what it swings over: half a hundredth of its size. */
private val Bleed = 8.dp

/**
 * The glass of the windows of one [GlassPopup], which pops up where it is. Another window takes the place of the last in the same glass.
 * What it looks like is read while drawing.
 */
@Stable
internal class WindowGrowth(private val scope: CoroutineScope, private val context: GraphicsContext) : Growth {
    private val motion = WindowMotion()
    /** Goes up with every step: the numbers of [motion] are not watched by themselves. */
    private var steps by mutableIntStateOf(0)
    private var job: Job? = null
    /** What there is to see now was made in this frame. */
    private var fresh = false
    private var over = false
    /** The content is another one than the last time it was placed. */
    private var other = false
    override var out by mutableStateOf(false)
        private set
    override var deaf = Long.MAX_VALUE
        private set
    override var wary = false
    /** It is drawn as it will be, where nobody sees it. */
    var poses by mutableStateOf(false)
        private set
    /** It has been drawn like that, and only its text still is: the system lets go of the picture of what is not drawn. */
    var kept by mutableStateOf(false)
        private set
    private val unseen: Boolean get() = !out || poses || motion.unseen

    /** Of the content, and what it was measured with. */
    private var size = IntSize.Zero
    private var limits = Constraints()
    private var corner = 0f
    /** How much larger the element of the glass is than the content. It stays as it is while the window changes its size. */
    private var room = IntSize.Zero
    private var rests by mutableIntStateOf(0)

    /** The text that was there before, and how large. */
    private var before: GraphicsLayer? = null

    fun now(density: Density): WindowShape {
        steps
        return motion.shape(density.density)
    }

    /** Where the window is, in an element with its content in the middle. [zoom]: 1 for where it is in its own size. */
    fun box(element: Size, now: WindowShape, zoom: Float = now.size): Rect {
        val half = Offset(size.width + now.more.width, size.height + now.more.height) * (zoom / 2f)
        val middle = Offset(element.width / 2f, element.height / 2f)
        return Rect(middle - half, middle + half)
    }

    /** The radius of its corners. [zoom]: 1 for its unscaled corner radius. */
    fun corner(now: WindowShape, zoom: Float = now.size): Float = (corner + now.rounder) * zoom

    /** The text that was there before, from the top left corner of what is there now. It stays in the middle and hangs at the top. */
    fun last(): Pair<GraphicsLayer, Float>? = before?.takeIf { !it.isReleased }?.let { it to (size.width - it.size.width) / 2f }

    /** To be called where the content is placed. Returns how much larger the element of the glass has to be. */
    fun fit(now: IntSize, limits: Constraints, corner: Float): IntSize {
        rests
        val was = size
        // The on-screen keyboard pushes it together: that has a motion of its own
        val pushed = limits != this.limits && now.width == was.width
        size = now
        this.limits = limits
        val rounder = this.corner - corner
        this.corner = corner
        val other = other
        this.other = false
        if (unseen || was == IntSize.Zero) {
            motion.fits()
            room = IntSize.Zero
        } else if (now != was && !pushed) {
            motion.resized(was.width - now.width, was.height - now.height, rounder, other)
            // In whole pixels on both sides
            fun even(more: Float) = ceil(more.coerceAtLeast(0f) / 2f).toInt() * 2
            room = IntSize(even(motion.more.width), even(motion.more.height))
            steps++
            go()
        }
        return room
    }

    fun slide() = motion.slide()

    fun forget(slide: WindowMotion.Calm) = motion.forget(slide)

    fun at(slide: WindowMotion.Calm): Float {
        steps
        return slide.x.roundToInt().toFloat()
    }

    /** What has this [slide] is lower than it was by [by], and goes there from where it was. */
    fun slid(slide: WindowMotion.Calm, by: Float) {
        if (unseen) return
        slide.x -= by
        steps++
        go()
    }

    fun page() = WindowPage(this, context.createGraphicsLayer())

    /** [page] is out of the composition. When the window stays, other content takes its place. */
    fun left(page: WindowPage) {
        val picture = page.picture
        if (over || !out || !page.drawn) {
            context.releaseGraphicsLayer(picture)
            return
        }
        forget()
        before = picture
        motion.swap()
        fresh = true
        deaf = Long.MAX_VALUE
        other = true
        steps++
        go()
    }

    /** Is there at once, without its way. */
    fun appear() {
        unpose()
        kept = false
        motion.turn(true)
        motion.settle()
        out = true
        deaf = SystemClock.uptimeMillis() + if (wary) MenuFeel.WaryDeaf else MenuFeel.Deaf
        steps++
    }

    /**
     * Makes what the first frames of the way are made of, for a window that is not asked for yet: the pictures of its text and of its
     * glass, and the programs that draw them. They stay with the GPU for a while after it, and the way only takes them. The glass must
     * not stay longer: with what is behind it, all of it would be drawn again.
     */
    override suspend fun pose() {
        if (out) return
        motion.turn(true)
        motion.settle()
        poses = true
        out = true
        steps++
        try {
            repeat(3) { withFrameNanos {} }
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
        if (open && !out) fresh = true
        motion.turn(open)
        out = true
        kept = false
        go()
        job?.join()
    }

    override fun pull(by: Float) {
        // Not before it has been seen
        if (!out || motion.unseen) return
        motion.pull(by)
        go()
    }

    override fun hold() {
        job?.cancel()
        job = null
    }

    override fun leave() {
        over = true
        job?.cancel()
        forget()
    }

    private fun forget() {
        before?.let(context::releaseGraphicsLayer)
        before = null
    }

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
                if (!fresh) deaf = SystemClock.uptimeMillis() + if (wary) MenuFeel.WaryDeaf else MenuFeel.Deaf
                last = 0L
            }
            // What is watched changes within the frame, too: after it, the effects of the glass would hear of it one frame late
            withFrameNanos {
                if (pace == 0f) motion.settle()
                else if (last != 0L) motion.step(((it - last) / 1e9 / pace).coerceIn(0.0, 0.05))
                last = it
                steps++
                GlassMoves.step()
            }
        }
        forget()
        if (room != IntSize.Zero) {
            room = IntSize.Zero
            rests++
        }
        if (!motion.open) out = false
    }
}

/** One content of a window: a [GlassDialogCard]. */
@Stable
internal class WindowPage(val growth: WindowGrowth, val picture: GraphicsLayer) {
    /** It has been on the screen. */
    var drawn = false
}

/** For the [GlassDialogCard] in a [GlassPopup]. */
internal val LocalWindowGrowth = staticCompositionLocalOf<WindowGrowth?> { null }

private val LocalWindowPage = staticCompositionLocalOf<WindowPage?> { null }

/**
 * Backdrop for glass children of a [WindowCard]. Reads [layer] directly without a second offscreen copy, and is only recorded when the
 * window is resting or first drawn — never while scaling in/out and never while waiting unseen.
 */
@Stable
private class WindowBackdrop(val layer: GraphicsLayer, private val growth: WindowGrowth) : Backdrop {
    override val isCoordinatesDependent get() = true
    var coords: LayoutCoordinates? by mutableStateOf(null)
    private val probe = object : GraphicsLayerScope {
        override var size = Size.Unspecified
        override var density = 1f
        override var fontScale = 1f
        override var scaleX = 1f
        override var scaleY = 1f
        override var alpha = 1f
        override var translationX = 0f
        override var translationY = 0f
        override var shadowElevation = 0f
        override var ambientShadowColor = androidx.compose.ui.graphics.DefaultShadowColor
        override var spotShadowColor = androidx.compose.ui.graphics.DefaultShadowColor
        override var rotationX = 0f
        override var rotationY = 0f
        override var rotationZ = 0f
        override var cameraDistance = androidx.compose.ui.graphics.DefaultCameraDistance
        override var transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
        override var shape: Shape = RectangleShape
        override var clip = false
        override var renderEffect: RenderEffect? = null
        override var blendMode = BlendMode.SrcOver
        override var colorFilter: ColorFilter? = null
        override var compositingStrategy = LayerStrategy.Auto
    }

    override fun DrawScope.drawBackdrop(
        density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        if (!growth.out || layer.size.width <= 1) return
        val at = coordinates ?: return
        val here = coords ?: return
        withTransform({
            if (layerBlock != null) {
                probe.size = size
                probe.density = density.density
                probe.fontScale = density.fontScale
                probe.scaleX = 1f
                probe.scaleY = 1f
                probe.layerBlock()
                if (probe.scaleX != 0f && probe.scaleY != 0f && (probe.scaleX != 1f || probe.scaleY != 1f)) {
                    scale(1f / probe.scaleX, 1f / probe.scaleY, Offset.Zero)
                }
            }
            val offset = try {
                here.localPositionOf(at)
            } catch (_: Exception) {
                at.positionInWindow() - here.positionInWindow()
            }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(layer)
        }
    }
}

/** The content is as large as it will be at once, for fingers and TalkBack: only the glass goes after it, and shows as much of it as there is glass. */
@Composable
internal fun WindowCard(growth: WindowGrowth, modifier: Modifier, shape: RoundedRectangle, content: @Composable ColumnScope.() -> Unit) {
    val glassLayer = rememberGraphicsLayer()
    val panel = remember(glassLayer, growth) { WindowBackdrop(glassLayer, growth) }
    val page = remember(growth) { growth.page() }
    DisposableEffect(page) { onDispose { growth.left(page) } }
    Layout(
        {
            Box(Modifier.windowGlass(growth, panel))
            Column(Modifier.windowInk(page)) {
                ProvideGlassBackdrop(panel) {
                    CompositionLocalProvider(LocalOnGlass provides true, LocalWindowPage provides page) { content() }
                }
            }
        },
        // A tap on it is not a tap beside it
        modifier.deaf(growth).pointerInput(Unit) { detectTapGestures { } },
    ) { (glass, ink), limits ->
        val inside = ink.measure(limits)
        layout(inside.width, inside.height) {
            val room = growth.fit(IntSize(inside.width, inside.height), limits, shape.cornerRadius.toPx())
            val more = Bleed.roundToPx()
            glass.measure(Constraints.fixed(inside.width + room.width + more * 2, inside.height + room.height + more * 2))
                .place(-room.width / 2 - more, -room.height / 2 - more)
            inside.place(0, 0)
        }
    }
}

/** For the last row of a window: it stays at the lower edge while the window changes its size. */
@Composable
internal fun Modifier.atWindowEnd(): Modifier {
    val growth = LocalWindowPage.current?.growth ?: return this
    return graphicsLayer { translationY = growth.now(this).low.roundToInt().toFloat() }
}

/** Where something in a window was last, in what holds it. */
private class WindowPlace(val slide: WindowMotion.Calm) {
    var top = Float.NaN
}

/** For what is below something that [comesLater], other than the last row: it goes to its new place as the window goes to its new size. */
@Composable
internal fun Modifier.makesWay(): Modifier {
    val page = LocalWindowPage.current ?: return this
    val place = remember(page) { WindowPlace(page.growth.slide()) }
    DisposableEffect(page) { onDispose { page.growth.forget(place.slide) } }
    return layout { measurable, limits ->
        val inside = measurable.measure(limits)
        layout(inside.width, inside.height) {
            coordinates?.let {
                val now = it.positionInParent().y
                if (page.drawn && !place.top.isNaN() && now != place.top) page.growth.slid(place.slide, now - place.top)
                place.top = now
            }
            inside.placeWithLayer(0, 0) { translationY = page.growth.at(place.slide) }
        }
    }
}

/** For what comes into a window that is there already, a line about an error for one: it does not stand in a place that is not there yet. */
@Composable
internal fun Modifier.comesLater(): Modifier {
    val page = LocalWindowPage.current ?: return this
    val here = remember { Animatable(if (page.drawn) 0f else 1f) }
    LaunchedEffect(here) { here.animateTo(1f, calmSpring(WindowFeel.ResizeResponse.toFloat())) }
    return graphicsLayer { alpha = part(here.value, 0.55f, 1f) }
}

/** The text: it comes and goes with the glass, but blurred in a window that is there already. It hangs at the top of the window and ends where that ends. */
private fun Modifier.windowInk(page: WindowPage): Modifier = this
    .drawWithContent {
        val growth = page.growth
        if (!growth.out && !growth.kept) return@drawWithContent
        val now = growth.now(this)
        val alone = now.moves || now.haze > 0f || growth.poses
        page.picture.alpha = if (growth.kept) 1f else now.ink * now.there
        page.picture.renderEffect = if (alone) veil(now.haze) else null
        // As a picture while it changes its size: every letter would be drawn anew otherwise
        page.picture.compositingStrategy = if (now.moves || growth.poses || growth.kept) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        val top = (-now.more.height / 2f).roundToInt().toFloat()
        fun draw() {
            if (now.gone > 0f) growth.last()?.let { (last, left) ->
                last.alpha = now.gone * now.there
                last.renderEffect = veil(now.goneHaze)
                translate(left, top) { drawLayer(last) }
            }
            translate(0f, top) { this@drawWithContent.drawContent() }
        }
        scale(now.size) {
            if (now.more == Size.Zero) draw() else growth.box(size, now, 1f).let { clipRect(it.left, it.top, it.right, it.bottom) { draw() } }
        }
    }
    // The content in a layer of its own, or each step of the way would draw it again
    .graphicsLayer()
    .drawWithContent {
        if (!page.growth.kept || page.picture.size == IntSize.Zero) {
            page.picture.record { this@drawWithContent.drawContent() }
        }
        if (!page.growth.poses && !page.growth.kept) page.drawn = true
        drawLayer(page.picture)
    }

/**
 * Blurs text that is not there yet or not any more, if at all. As a picture of its own it is laid over the glass, where secondary text is
 * otherwise added to it ([LocalGlassPlusText]): that much more keeps it as bright, or it would jump when that is over.
 */
private fun veil(haze: Float): RenderEffect? {
    if (!GlassSupport.blur || Build.VERSION.SDK_INT < 31) return null
    val blur = blurOf(haze)?.asAndroidRenderEffect() ?: return BrighterEffect
    return AndroidRenderEffect.createColorFilterEffect(Brighter, blur).asComposeRenderEffect()
}

private val Brighter by lazy { ColorMatrixColorFilter(AndroidColorMatrix().apply { setScale(1f, 1f, 1f, 1.12f) }) }
private val BrighterEffect by lazy {
    if (Build.VERSION.SDK_INT >= 31) AndroidRenderEffect.createColorFilterEffect(Brighter).asComposeRenderEffect() else null
}

/** A shape of the kit anywhere in an element. */
internal data class Placed(private val at: Rect, private val r: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        when (val outline = RoundedRectangle(with(density) { r.toDp() }).createOutline(at.size, layoutDirection, density)) {
            is Outline.Generic -> Outline.Generic(Path().apply { addPath(outline.path, at.topLeft) })
            is Outline.Rounded -> Outline.Rounded(outline.roundRect.translate(at.topLeft))
            is Outline.Rectangle -> Outline.Rectangle(outline.rect.translate(at.topLeft))
        }
}

/** At rest it looks as [GlassKind.Dialog] in [GlassShapes.Dialog] over a screen as dark as [PopupLook.glassDim]. */
@Composable
private fun Modifier.windowGlass(growth: WindowGrowth, panel: WindowBackdrop): Modifier {
    val backdrop = LocalGlassBackdrop.current
    val light = LocalGlassLight.current
    val kind = GlassKind.Dialog
    val density = LocalDensity.current
    if (backdrop == null || !GlassSupport.blur) return this
        .graphicsLayer {
            val now = growth.now(this)
            alpha = if (growth.out) now.there else 0f
            shape = Placed(growth.box(size, now), growth.corner(now))
            clip = true
            shadowElevation = 14.dp.toPx()
            ambientShadowColor = Color.Black.copy(alpha = 0.3f)
            spotShadowColor = ambientShadowColor
        }
        .background(kind.flat)
        // As hairline: a border is inside the edge, and whole pixels wide
        .drawBehind {
            val now = growth.now(this)
            line(growth.box(size, now), growth.corner(now), 0f, ceil(GlassLook.lineWide(0.5f).dp.toPx()), GlassLook.line(GlassColors.Line))
        }
    val shade = remember { { 1f } }
    val shadow = rememberGlassShadow(GlassShapes.Dialog, shade, lined = false)
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return then(
        remember(backdrop, light, growth, panel, shadow) {
            var element = Size.Zero
            Modifier
                .onGloballyPositioned { if (it.isAttached) panel.coords = it }
                .graphicsLayer {
                    alpha = growth.now(this).there
                    // Not as one picture, which would cut the shadow off
                    compositingStrategy = LayerStrategy.ModulateAlpha
                }
                .drawWithContent {
                    element = size
                    if (growth.out) drawContent()
                }
                .drawBehind {
                    val now = growth.now(this)
                    // Scale the cached full-size shadow instead of re-blurring and re-allocating its texture on every pop-in frame
                    val full = growth.box(size, now, zoom = 1f)
                    val fullR = growth.corner(now, zoom = 1f)
                    scale(now.size, now.size, pivot = full.center) {
                        inset(full.left, full.top, size.width - full.right, size.height - full.bottom) { shadow.under(this, fullR) }
                    }
                    if (!GlassSupport.shader) {
                        val at = growth.box(size, now)
                        line(at, growth.corner(now), -RimLook.DarkWide.toPx(), 0f, Color.Black.copy(alpha = RimLook.Dark))
                    }
                }
                .drawWithContent {
                    // Record once for child glass when resting or first drawn; avoid double-blur and keep children/windowInk cached while scaling
                    val now = growth.now(this)
                    if (!now.moves || panel.layer.size.width <= 1) {
                        panel.layer.record { this@drawWithContent.drawContent() }
                        drawLayer(panel.layer)
                    } else {
                        drawContent()
                    }
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { if (GlassSupport.shader) RectangleShape else growth.now(density).let { Placed(growth.box(element, it), growth.corner(it)) } },
                    effects = {
                        if (Build.VERSION.SDK_INT >= 31) {
                            val now = growth.now(this)
                            val dark = GlassLook.dim(PopupLook.Window.glassDim, PopupLook.Window.clearDim)
                            colorFilter(ColorFilter.colorMatrix(colors(1f - dark)))
                            val wide = kind.haze.dp.toPx()
                            val box = growth.box(size, now)
                            val r = growth.corner(now)
                            if (DepthBlurValues.canUseDepthBlur(kind, wide) && Build.VERSION.SDK_INT >= 33) {
                                // Refract first so depth blur keeps the 5dp outer edge crisp instead of sampling deep full-blur pixels.
                                val bent = refractEffect(renderEffect, box, r, kind.lensHeightDp.dp.toPx(), kind.lensAmountDp.dp.toPx())
                                renderEffect = depthBlurEffect(bent, box, r, wide, DepthBlurValues.EDGE_DP.dp.toPx() * now.size)
                                boxSurfaceEffect(box, r, kind.paint, 0f, light)
                            } else {
                                renderEffect = BlurEffect(renderEffect, wide, wide)
                                if (GlassSupport.shader) boxEffect(
                                    box, r, kind.lensHeightDp.dp.toPx(), kind.lensAmountDp.dp.toPx(), kind.paint, 0f, light,
                                )
                            }
                        }
                        // What is beyond the edges of the element does not show
                        padding = 0f
                    },
                    highlight = null,
                    shadow = null,
                    exportedBackdrop = null,
                    // Clip to the fixed full-size box (+overshoot) so Skia reuses one Vulkan blur texture size across every pop-in frame
                    onDrawBehind = {
                        val at = growth.box(size, growth.now(this), zoom = 1.04f).inflate(2f)
                        drawContext.canvas.save()
                        drawContext.canvas.clipRect(
                            at.left.coerceAtLeast(0f), at.top.coerceAtLeast(0f),
                            at.right.coerceAtMost(size.width), at.bottom.coerceAtMost(size.height),
                        )
                    },
                    onDrawSurface = {
                        drawContext.canvas.restore()
                        if (GlassSupport.shader) watchLook() else {
                            val now = growth.now(this)
                            val at = growth.box(size, now)
                            val r = growth.corner(now)
                            drawRect(kind.paint)
                            line(at, r, 0f, RimLook.InnerWide.toPx(), Color.White.copy(alpha = RimLook.Inner), BlendMode.Plus)
                            line(at, r, 0f, RimLook.lightWide(this), Color.White.copy(alpha = RimLook.flatLight), BlendMode.Plus)
                        }
                    },
                )
        },
    )
}
