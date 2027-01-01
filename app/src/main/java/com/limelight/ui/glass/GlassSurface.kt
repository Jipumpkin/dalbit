package com.limelight.ui.glass

import android.graphics.BlendMode as AndroidBlendMode
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.RoundedRectangle
import com.limelight.ui.glass.liquid.GlassRim
import com.limelight.ui.glass.liquid.GlassShadow
import com.limelight.ui.glass.liquid.Moved
import com.limelight.ui.glass.liquid.UISensor
import com.limelight.ui.glass.liquid.Uncut
import com.limelight.ui.glass.liquid.rememberGlassShadow
import com.limelight.ui.glass.liquid.rememberUISensor
import com.limelight.ui.glass.liquid.squircle
import com.limelight.ui.glass.liquid.takeCorners

/**
 * The glass fills of the kit. Values follow the Kyant catalog: buttons as LiquidButton (little
 * blur, so the edge refraction reads), panels as the playground sheet, dialogs as DialogContent.
 * The lens height stays at or under the shape's corner radius (Kyant docs, backdrop effects).
 */
enum class GlassKind(
    val fill: Color,
    val blurDp: Float,
    /** How far in from the edge the glass bends what is behind it, and by how much. */
    val lensHeightDp: Float,
    val lensAmountDp: Float,
    /** Without blur (before Android 12). What stands over other things is opaque: text behind it would mix with its own. */
    val fallback: Color,
) {
    /** Buttons and chips. */
    Plain(GlassColors.GlassPlain, 3f, 18f, 36f, Color(0xE63A3A3C)),
    /** Large panels on a wallpaper (settings columns). */
    Panel(GlassColors.GlassPanel, 16f, 24f, 40f, Color(0xEB222224)),
    /**
     * A PC in the list: clearer than a panel (user, 2026-12-28), so that the lit edge of the moon is seen through it. That is the
     * brightest there is behind its text, and [CardInk] is as bright as it has to be there. Without blur it is a panel.
     */
    Card(Color(0xFF1C1C1E).copy(alpha = 0.24f), 12f, 24f, 40f, Color(0xEB222224)),
    /** What stands over other things and has much to read (the results of a search). */
    Strong(GlassColors.GlassStrong, 24f, 22f, 36f, Color(0xFF303033)),
    /** Menus, as Apple's in 2026 (user, 2026-12-24; prototype `rim`): what is behind stays in it, faint but sharp ([MenuMix]). */
    Menu(GlassColors.GlassStrong, 24f, 21f, 60f, Color(0xFF303033)),
    /** Dialogs: catalog DialogContent, dark theme (lens 24/48, depth). Its blur of 8 is for a picture: here text stands behind. */
    Dialog(Color(0xFF121212).copy(alpha = 0.4f), 24f, 24f, 48f, Color(0xFF2C2C2E)),
    /**
     * A piece of the status panel: catalog ControlCenter's lens and light. It stands over cards and covers of any
     * colour, so what is behind it is darkened too (saturation 1.5 and brightness .54;
     * the prototype's .62 left the red text at 2.8:1 over a bright cover), and nothing in it stays brighter than [PieceCap].
     */
    Piece(Color.White.copy(alpha = 0.10f), 14f, 24f, 48f, Color(0xFF2C2C2E));

    /** Painted: what it is when the user or Android wants nothing to be seen through it ([GlassLook]). A panel is lighter than the wallpaper then. */
    val solid: Color get() = when (this) {
        Panel, Card, Dialog, Piece -> Color(0xFF222225)
        Plain -> Color(0xFF2E2E31)
        Strong, Menu -> Color(0xFF262629)
    }

    /**
     * How much of [fill] goes at the clearest. Menus and windows darken what is behind them as well, panels and cards stay readable
     * over the moon edge in the wallpaper while still opening up a wider visual range between 0% and 100%.
     */
    val thinner: Float get() = when (this) {
        Plain -> 0.78f
        Panel -> 0.55f
        Card -> 0.58f
        Strong -> 0.60f
        Menu -> 0.78f
        Dialog -> 0.75f
        Piece -> 0.70f
    }

    /** [fill], [blurDp] and [fallback] as they are just now. For drawing: they change with [GlassLook]. */
    val paint: Color get() = GlassLook.paint(fill, solid, thinner)
    val haze: Float get() = GlassLook.haze(blurDp, if (this == Card) 0.72f else 0.78f)
    val flat: Color get() = GlassLook.flat(fallback, solid, thins = this == Plain)
}

/** Text on a [GlassKind.Card] that is not white: as elsewhere in the middle, and brighter the more is seen through the card. */
internal object CardInk {
    val Caption: Color get() = GlassLook.ink(GlassColors.T3, Color.White.copy(alpha = 0.90f))
    fun badge(tone: BadgeTone): Color = GlassLook.ink(if (tone == BadgeTone.Teal) Teal else tone.text, Color.White)
    /** A little lighter than its text elsewhere: that would be 4.1:1 on the edge of the moon. */
    private val Teal = lerp(GlassColors.TealText, Color.White, 0.25f)
}

/** How much of a [GlassKind.Menu] is what is behind it as it is, and how much is that with a [soft] blur. The rest has the menu's own. */
internal object MenuMix {
    val Sharp: Float get() = GlassLook.share(0.12f, 0.42f)
    val Soft: Float get() = GlassLook.share(0.23f, 0.34f)
    /** Standard deviation. */
    val soft = 2.2.dp
}

/** Painted glass under black text ([GlassLuminance]). */
internal val LightSolid = Color(0xFFDCDCDF)

/** White text on a [GlassKind.Piece] over a white cover: 4.5:1 with this, 3:1 without. */
private val PieceCap = Color(0xFF585858)

/** Text and icon colour inside an adaptive glass surface; Unspecified means the kit's white. */
val LocalGlassContentColor = staticCompositionLocalOf { Color.Unspecified }

/** The screen's tilt sensor; the rim light of every glass surface follows it (catalog ControlCenter). */
internal val LocalGlassLight = staticCompositionLocalOf<UISensor?> { null }

/** Shared static wallpaper backdrop provided by [ScreenStack] when both screens use [NightWallpaper]. */
internal val LocalSharedWallpaper = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * A screen whose [wallpaper] the glass surfaces in [content] sample. The wallpaper is recorded once
 * into a layer; every [glass] surface draws a blurred, refracted copy of the part behind it.
 * What stands over [content] is in [GlassOverlay] ([GlassPopup]); its glass samples the content as well. Without [tilt] the rim
 * light stays where it is.
 * Without [keys] the keyboard never comes in, and nothing can stand over it. [onBack]: how to leave it, if not only by finishing.
 */
@Composable
fun GlassScreen(
    modifier: Modifier = Modifier,
    tilt: Boolean = true,
    keys: Boolean = true,
    animatedWallpaper: Boolean = keys,
    onBack: (() -> Unit)? = null,
    wallpaper: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val shared = LocalSharedWallpaper.current
    val backdrop = shared ?: rememberLayerBackdrop()
    val splitClock = if (shared == null && animatedWallpaper) rememberWallpaperClock(animate = true) else null
    val overlay = remember { GlassOverlay() }
    val motion = rememberScreenMotion()
    // The picture there is of the content already: to record it once more only for this would draw all of it again
    val front = rememberLayerBackdrop(onDraw = remember(motion) { { with(motion) { picture() } } })
    val light = if (tilt) rememberUISensor(remember(motion) { { motion.unseen } }) else null
    motion.covers = { overlay.layers.any { !it.waits } }
    motion.focus = overlay.focus
    StatusBarStaysHidden()
    GlassLook.Follow()
    if (keys) LeavesWithBack(motion, onBack)
    Box(
        // A new modifier would draw everything again, and this is composed anew whenever something comes to stand over it
        remember(modifier, motion, overlay, shared, splitClock) {
            with(motion) {
                modifier.fillMaxSize().window()
                    .then(
                        if (splitClock != null) {
                            Modifier
                                .pointerInput(splitClock) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial)
                                            splitClock.markInteraction()
                                        }
                                    }
                                }
                                .onPreviewKeyEvent {
                                    splitClock.markInteraction()
                                    false
                                }
                        } else Modifier
                    )
                    .drawBehind {
                        if (shared == null) {
                            if (alone) drawRect(GlassColors.Ground)
                        } else if (asWindow) {
                            // Fading in as a dialog-covered screen over the one below: paint the shared wallpaper so below does not bleed through
                            with(shared) { drawBackdrop(this@drawBehind, null, null) }
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        with(overlay) { draw(motion.coverFade) }
                    }
                    .around()
            }
        },
    ) {
        if (shared == null) {
            if (splitClock != null) {
                // Offscreen glass backdrop updates at ~5 fps; clipped offscreen on outer layer so only the ~15 fps visible layer paints.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer()
                        .drawWithContent { clipRect(0f, 0f, 0f, 0f) { this@drawWithContent.drawContent() } }
                        .graphicsLayer()
                        .layerBackdrop(backdrop),
                ) {
                    CompositionLocalProvider(
                        LocalWallpaperClock provides splitClock,
                        LocalWallpaperRole provides WallpaperRole.BACKDROP,
                    ) { wallpaper() }
                }
                Box(Modifier.fillMaxSize().graphicsLayer()) {
                    CompositionLocalProvider(
                        LocalWallpaperClock provides splitClock,
                        LocalWallpaperRole provides WallpaperRole.VISIBLE,
                    ) { wallpaper() }
                }
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer()
                        // The glass needs it also while it is not drawn
                        .drawWithContent { if (motion.alone) drawContent() else clipRect(0f, 0f, 0f, 0f) { this@drawWithContent.drawContent() } }
                        // In the layer of the line before, that would record the wallpaper anew as well, and with it goes all glass over it
                        .graphicsLayer()
                        .layerBackdrop(backdrop),
                ) {
                    CompositionLocalProvider(LocalWallpaperRole provides WallpaperRole.STATIC) { wallpaper() }
                }
            }
        }
        CompositionLocalProvider(
            LocalGlassLight provides light, LocalOverscrollFactory provides ScrollBounceFactory,
            LocalGlassOverlay provides overlay, LocalScreenMotion provides motion,
        ) {
            ProvideGlassBackdrop(backdrop) {
                CompositionLocalProvider(LocalFocusReturn provides overlay.focus) {
                    Box(
                        remember(motion) { with(motion) { Modifier.fillMaxSize().content() } }
                            .then(if (keys) Modifier.under(overlay) else Modifier),
                        content = content,
                    )
                    if (GlassSupport.blur) Box(Modifier.fillMaxSize().layerBackdrop(front))
                }
                if (keys) GlassWindows(overlay)
            }
            // Beside the content, not in it: glass must not sample a layer it is drawn in. In a box of its own, or the content would
            // be placed again when a layer comes or goes, and all glass in it is drawn anew when it is placed, where it was or not.
            // What goes away is under the content for a finger.
            val behind = rememberCombinedBackdrop(backdrop, front)
            Box(Modifier.fillMaxSize().zIndex(if (overlay.top != null) 1f else -1f)) { GlassLayers(overlay, behind) }
            if (keys) NoticeLayer(overlay, behind)
        }
    }
}

/**
 * What the content of a screen keeps clear of, which is not the keyboard. Not `safeDrawing.exclude(ime)`: while the keyboard
 * is up that leaves nothing of the system bars either, and gives them back as it goes, so everything gets a new size on each frame.
 */
@Composable
internal fun withoutKeyboard(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/**
 * While [on], nothing beside this element and under it is hit where it is. Not a pointerInput that comes and goes with that: a finger
 * that is on something in here loses its press when a node around it is taken away, and the button only swells.
 */
private class Shields(private val on: () -> Boolean) : ModifierNodeElement<Shields.Node>() {
    class Node(var on: () -> Boolean) : Modifier.Node(), PointerInputModifierNode {
        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {}
        override fun onCancelPointerInput() {}
        override fun sharePointerInputWithSiblings() = !on()
    }

    override fun create() = Node(on)
    override fun update(node: Node) { node.on = on }
    override fun equals(other: Any?) = other is Shields
    override fun hashCode() = 0
}

/** What the content of a screen leaves to what is over it. */
private fun Modifier.under(overlay: GlassOverlay): Modifier = this
    // What goes away is under the content for a finger, but must not be hit where the content has nothing to press
    .then(Shields { overlay.leaving })
    .then(if (overlay.top?.modal == true) Modifier.clearAndSetSemantics {} else Modifier)
    .focusRequester(overlay.content)
    .onFocusChanged { overlay.inContent = it.hasFocus }
    .focusProperties { onEnter = { if (overlay.top != null) cancelFocusChange() } }
    .focusGroup()

/**
 * Draws this element as glass of [kind] in [shape]. Below Android 12 (no RenderEffect) or outside a
 * [GlassScreen] it falls back to an opaque grey of the same shape, so layouts stay the same.
 *
 * - [tint]: coloured glass, as the catalog's tinted LiquidButton (hue blend, then the colour at
 *   [tintAlpha]). Without glass the fallback is the solid colour.
 * - [exported]: records this surface (not its content) so glass inside it samples it; see [GlassPanel].
 * - [luminance]: samples what is behind and adapts the glass and its content colour to it.
 * - [sheen]: light over the glass in place of the even [fill].
 * - [quiet]: a weaker rim, for a surface that cannot be pressed.
 * - [shade]: how much of the shadow there is, read while drawing. A layer that is not opaque cuts the shadow off square, so a
 *   surface that fades in gets it last.
 * - [layerBlock]: scale and move the glass with its backdrop (Kyant docs: not graphicsLayer).
 */
@Composable
internal fun Modifier.glass(
    shape: Shape,
    kind: GlassKind = GlassKind.Plain,
    fill: Color? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    tint: Color? = null,
    tintAlpha: Float = 0.75f,
    exported: LayerBackdrop? = null,
    luminance: GlassLuminance? = null,
    sheen: Brush? = null,
    quiet: Boolean = false,
    /** True while a larger glass draws this one ([JoinedRow]). Read while drawing. Give the same one every time. */
    elsewhere: (() -> Boolean)? = null,
    shade: () -> Float = { 1f },
): Modifier {
    val backdrop = LocalGlassBackdrop.current
    val light = LocalGlassLight.current
    val surface = fill ?: kind.fill
    if (backdrop == null || !GlassSupport.blur) {
        return this
            .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
            .graphicsLayer {
                shadowElevation = 14.dp.toPx() * shade()
                this.shape = shape
                clip = true
                if (layerBlock != null) compositingStrategy = ClipInScaled
                ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                spotShadowColor = ambientShadowColor
            }
            .background(if (tint != null) tint else kind.flat)
            .background(if (fill != null) fill else Color.Transparent)
            .then(if (sheen != null) Modifier.background(sheen) else Modifier)
            .hairline(shape)
    }
    val shadow = rememberGlassShadow(shape, shade)
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return this.then(
        remember(backdrop, light, shape, kind, surface, layerBlock, tint, tintAlpha, exported, luminance, sheen, quiet, elsewhere, shadow) {
            glassOf(backdrop, light, shape, kind, surface, layerBlock, tint, tintAlpha, exported, luminance, sheen, quiet, elsewhere, shadow)
        }
    )
}

private fun alone(elsewhere: (() -> Boolean)?, draw: ContentDrawScope.() -> Unit): Modifier =
    if (elsewhere == null) Modifier.drawWithContent(draw) else Modifier.drawWithContent { if (elsewhere()) drawContent() else draw() }

private fun glassOf(
    backdrop: Backdrop, light: UISensor?, shape: Shape, kind: GlassKind, surface: Color, layerBlock: (GraphicsLayerScope.() -> Unit)?,
    tint: Color?, tintAlpha: Float, exported: LayerBackdrop?, luminance: GlassLuminance?, sheen: Brush?, quiet: Boolean,
    elsewhere: (() -> Boolean)?, shadow: GlassShadow,
): Modifier {
    val squircle = shape.squircle
    val cut = if (squircle != null) Uncut(if (squircle is RoundedRectangle) CornerSize(squircle.cornerRadius) else CornerSize(50)) else shape
    val strength = if (quiet) 0.5f else 1f
    // Over a light picture the text is black, and the glass that is painted there light
    fun solid() = if (luminance != null) lerp(LightSolid, kind.solid, luminance.contentColor.red) else kind.solid
    // A fill of its own is there for the text on it, over whatever picture
    val thinner = if (surface == kind.fill) kind.thinner else 0f
    // Read while drawing, so a tilt redraws the rims without recomposing anything.
    val angle = { light?.gravityAngle ?: 45f }
    return Modifier
        .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
        .then(alone(elsewhere, shadow::draw))
        .then(alone(elsewhere, GlassRim(shape, strength, angle)::draw))
        .drawBackdrop(
            backdrop = if (layerBlock != null) Moved(backdrop, layerBlock) else backdrop,
            shape = { cut },
            effects = {
                // Nothing of it would be seen
                if (GlassLook.clear <= -1f) return@drawBackdrop
                var appliedLens = false
                if (luminance != null) {
                    // Catalog AdaptiveLuminanceGlassContent: brighter and flatter over light pictures,
                    // a little darker and sharper over dark ones.
                    val l = luminance.look
                    colorControls(
                        brightness = if (l > 0f) lerp(0.1f, 0.5f, l) else lerp(0.1f, -0.2f, -l),
                        contrast = if (l > 0f) lerp(1f, 0f, l) else 1f,
                        saturation = 1.5f,
                    )
                    val b = kind.haze.dp.toPx()
                    val fullBlurPx = if (l > 0f) lerp(b, b * 2f, l) else lerp(b, b / 4f, -l)
                    if (DepthBlurValues.canUseDepthBlur(kind, fullBlurPx) && Build.VERSION.SDK_INT >= 33) {
                        // Refract first so the lens does not pull interior full-blur pixels into the 5dp sharp edge band.
                        if (GlassSupport.shader) lens(
                            refractionHeight = kind.lensHeightDp.dp.toPx(),
                            refractionAmount = kind.lensAmountDp.dp.toPx(),
                            depthEffect = true,
                        )
                        val box = Rect(0f, 0f, size.width, size.height)
                        val r = depthCornerRadiusPx(shape, size, layoutDirection, this)
                        renderEffect = depthBlurEffect(renderEffect, box, r, fullBlurPx, DepthBlurValues.EDGE_DP.dp.toPx())
                        appliedLens = true
                    } else {
                        blur(fullBlurPx)
                    }
                } else if (kind == GlassKind.Piece) {
                    // CSS brightness(.54) multiplies; contrast around the middle and this shift do the same
                    colorControls(brightness = -0.23f, contrast = 0.54f, saturation = 1.5f)
                    blur(kind.haze.dp.toPx())
                } else {
                    vibrancy()
                    val plain = renderEffect
                    val fullBlurPx = kind.haze.dp.toPx()
                    if (DepthBlurValues.canUseDepthBlur(kind, fullBlurPx) && Build.VERSION.SDK_INT >= 33) {
                        // Refract first so the lens does not pull interior full-blur pixels into the 5dp sharp edge band.
                        if (GlassSupport.shader) lens(
                            refractionHeight = kind.lensHeightDp.dp.toPx(),
                            refractionAmount = kind.lensAmountDp.dp.toPx(),
                            depthEffect = true,
                        )
                        val bent = renderEffect
                        val box = Rect(0f, 0f, size.width, size.height)
                        val r = depthCornerRadiusPx(shape, size, layoutDirection, this)
                        var out = depthBlurEffect(bent, box, r, fullBlurPx, DepthBlurValues.EDGE_DP.dp.toPx())
                        if (kind == GlassKind.Menu) {
                            val soft = blurRadius(MenuMix.soft.toPx())
                            out = out
                                .under(BlurEffect(bent, soft, soft), MenuMix.Soft / (1f - MenuMix.Sharp))
                                .under(bent, MenuMix.Sharp)
                        }
                        renderEffect = out
                        appliedLens = true
                    } else {
                        blur(fullBlurPx)
                        if (kind == GlassKind.Menu && Build.VERSION.SDK_INT >= 31) {
                            val soft = blurRadius(MenuMix.soft.toPx())
                            // Laid over each other: what is on top takes its share of all that is below
                            renderEffect = renderEffect
                                .under(BlurEffect(plain, soft, soft), MenuMix.Soft / (1f - MenuMix.Sharp))
                                .under(plain, MenuMix.Sharp)
                        }
                    }
                }
                if (!appliedLens && GlassSupport.shader) lens(
                    refractionHeight = kind.lensHeightDp.dp.toPx(),
                    refractionAmount = kind.lensAmountDp.dp.toPx(),
                    depthEffect = true,
                )
            },
            highlight = null,
            shadow = null,
            exportedBackdrop = exported,
            onDrawBackdrop = if (luminance != null) {
                { drawBackdrop ->
                    drawBackdrop()
                    luminance.layer.record { drawBackdrop() }
                    luminance.changed()
                }
            } else {
                { drawBackdrop -> if (elsewhere?.invoke() != true) drawBackdrop() }
            },
            onDrawSurface = surface@{
                if (elsewhere?.invoke() == true) return@surface
                if (tint != null) {
                    drawRect(tint, blendMode = BlendMode.Hue)
                    drawRect(GlassLook.dye(tint, tintAlpha))
                } else if (sheen != null) {
                    if (kind == GlassKind.Piece) drawRect(PieceCap, blendMode = BlendMode.Darken)
                    if (GlassLook.clear < 0f) drawRect(GlassLook.paint(Color.Transparent, kind.solid))
                    drawRect(sheen)
                } else {
                    val paint = GlassLook.paint(surface, solid(), thinner)
                    // A button is too small to have bands
                    if (kind == GlassKind.Plain) drawRect(paint) else drawGrained(paint)
                }
            },
        )
        .then(if (squircle != null) Modifier.drawWithContent { drawContent(); takeCorners(squircle) } else Modifier)
}

/** This with [share] of [over] on it. */
@RequiresApi(31)
internal fun RenderEffect?.under(over: RenderEffect?, share: Float): RenderEffect? {
    if (this == null || over == null) return this
    val thin = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1f, 1f, 1f, share) })
    return AndroidRenderEffect.createBlendModeEffect(
        asAndroidRenderEffect(), AndroidRenderEffect.createColorFilterEffect(thin, over.asAndroidRenderEffect()), AndroidBlendMode.SRC_OVER,
    ).asComposeRenderEffect()
}

/** True in a [GlassPanel]. There are no coloured glass buttons there: glass does not stand on glass (user, 2026-12-25). */
internal val LocalOnGlass = staticCompositionLocalOf { false }

/**
 * A glass surface whose children sample it rather than the wallpaper behind it: a toggle or
 * button inside a panel refracts the panel (Kyant docs, "Glass Bottom Sheet": exportedBackdrop;
 * never layerBackdrop on the surface itself, which crashes the render thread).
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = GlassShapes.Panel,
    kind: GlassKind = GlassKind.Panel,
    fill: Color? = null,
    luminance: GlassLuminance? = null,
    surfaceModifier: Modifier = Modifier,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    shade: () -> Float = { 1f },
    content: @Composable ColumnScope.() -> Unit,
) {
    val panelBackdrop = rememberLayerBackdrop()
    Column(modifier.glass(shape, kind, fill, layerBlock, exported = panelBackdrop, luminance = luminance, shade = shade).then(surfaceModifier)) {
        ProvideGlassBackdrop(panelBackdrop) {
            CompositionLocalProvider(
                LocalOnGlass provides true,
                LocalGlassContentColor provides (luminance?.contentColor ?: LocalGlassContentColor.current),
            ) { content() }
        }
    }
}

/** In-stream tint: translucent dark fill with a hairline rim, no blur (`.tint`). */
fun Modifier.tint(shape: Shape, fill: Color = GlassColors.Tint): Modifier =
    this
        .shadow(30.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
        .clip(shape)
        .background(Color(GlassLook.tint(fill.toArgb())))
        .hairline(shape, Color.White.copy(alpha = 0.12f))

/** A 0.5dp inner rim, as the kit's `inset 0 0 0 .5px`. */
fun Modifier.hairline(shape: Shape, color: Color = GlassColors.Line): Modifier =
    this.border(GlassLook.lineWide(0.5f).dp, GlassLook.line(color), shape)
