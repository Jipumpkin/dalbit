package com.limelight.ui.glass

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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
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
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.limelight.ui.glass.liquid.GlassRim
import com.limelight.ui.glass.liquid.GlassShadow
import com.limelight.ui.glass.liquid.Moved
import com.limelight.ui.glass.liquid.UISensor
import com.limelight.ui.glass.liquid.Uncut
import com.limelight.ui.glass.liquid.rememberGlassShadow
import com.limelight.ui.glass.liquid.rememberUISensor
import com.limelight.ui.glass.liquid.squircle
import com.limelight.ui.glass.liquid.takeCorners
import kotlin.math.sign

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
    /**
     * How the rim light falls: 1 is the catalog LiquidButton's light, 2 the softer light of its
     * ControlCenter panels, 0 Highlight.Plain (no direction; dialogs, as catalog DialogContent).
     */
    val lightFalloff: Float,
) {
    /** Buttons and chips. */
    Plain(GlassColors.GlassPlain, 3f, 18f, 36f, Color(0xE63A3A3C), 1f),
    /** Large panels on a wallpaper (settings columns, PC rows). */
    Panel(GlassColors.GlassPanel, 16f, 24f, 40f, Color(0xEB222224), 2f),
    /** Menus and popovers. */
    Strong(GlassColors.GlassStrong, 24f, 22f, 36f, Color(0xFF303033), 2f),
    /** Dialogs: catalog DialogContent, dark theme (lens 24/48, depth). Its blur of 8 is for a picture: here text stands behind. */
    Dialog(Color(0xFF121212).copy(alpha = 0.4f), 24f, 24f, 48f, Color(0xFF2C2C2E), 0f),
    /**
     * A piece of the status panel: catalog ControlCenter's lens and light. It stands over cards and covers of any
     * colour, so what is behind it is darkened too (saturation 1.5 and brightness .54;
     * the prototype's .62 left the red text at 2.8:1 over a bright cover), and nothing in it stays brighter than [PieceCap].
     */
    Piece(Color.White.copy(alpha = 0.10f), 14f, 24f, 48f, Color(0xFF2C2C2E), 2f),
}

/** White text on a [GlassKind.Piece] over a white cover: 4.5:1 with this, 3:1 without. */
private val PieceCap = Color(0xFF585858)

/** Text and icon colour inside an adaptive glass surface; Unspecified means the kit's white. */
val LocalGlassContentColor = staticCompositionLocalOf { Color.Unspecified }

/** The screen's tilt sensor; the rim light of every glass surface follows it (catalog ControlCenter). */
internal val LocalGlassLight = staticCompositionLocalOf<UISensor?> { null }

/**
 * A screen whose [wallpaper] the glass surfaces in [content] sample. The wallpaper is recorded once
 * into a layer; every [glass] surface draws a blurred, refracted copy of the part behind it.
 * What stands over [content] is in [GlassOverlay] ([GlassPopup]); its glass samples the content as well. Only then is the
 * content recorded, so it costs nothing otherwise. Without [tilt] the rim light stays where it is.
 * Without [keys] the keyboard never comes in, and nothing can stand over it.
 */
@Composable
fun GlassScreen(
    modifier: Modifier = Modifier,
    tilt: Boolean = true,
    keys: Boolean = true,
    wallpaper: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val overlay = remember { GlassOverlay() }
    val front = rememberLayerBackdrop()
    val motion = rememberScreenMotion()
    val light = if (tilt) rememberUISensor() else null
    StatusBarStaysHidden()
    Box(
        with(motion) {
            modifier.fillMaxSize().background(GlassColors.Ground)
                .drawWithContent {
                    drawContent()
                    with(overlay) { draw() }
                }
                .around()
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .layerBackdrop(backdrop),
            content = wallpaper,
        )
        CompositionLocalProvider(
            LocalGlassLight provides light, LocalOverscrollFactory provides ScrollBounceFactory,
            LocalGlassOverlay provides overlay, LocalScreenMotion provides motion,
        ) {
            ProvideGlassBackdrop(backdrop) {
                CompositionLocalProvider(LocalFocusReturn provides overlay.focus) {
                    Box(
                        with(motion) { Modifier.fillMaxSize().content() }
                            .then(if (overlay.layers.isNotEmpty() && GlassSupport.blur) Modifier.layerBackdrop(front) else Modifier)
                            .then(if (keys) Modifier.under(overlay) else Modifier),
                        content = content,
                    )
                }
                if (keys) GlassWindows(overlay)
            }
            // Beside the content, not in it: glass must not sample a layer it is drawn in
            GlassLayers(overlay, rememberCombinedBackdrop(backdrop, front))
        }
    }
}

/**
 * What the content of a screen keeps clear of, which is not the keyboard. Not `safeDrawing.exclude(ime)`: while the keyboard
 * is up that leaves nothing of the system bars either, and gives them back as it goes, so everything gets a new size on each frame.
 */
@Composable
internal fun withoutKeyboard(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** What the content of a screen leaves to what is over it. */
private fun Modifier.under(overlay: GlassOverlay): Modifier = this
    // What goes away is under the content for a finger, but must not be hit where the content has nothing to press
    .then(if (overlay.leaving) Modifier.pointerInput(Unit) {} else Modifier)
    .then(if (overlay.top?.modal == true) Modifier.clearAndSetSemantics {} else Modifier)
    .focusProperties { onEnter = { if (overlay.top != null) cancelFocusChange() } }
    .focusGroup()

/**
 * Draws this element as glass of [kind] in [shape]. Below Android 12 (no RenderEffect) or outside a
 * [GlassScreen] it falls back to an opaque grey of the same shape, so layouts stay the same.
 *
 * - [tint]: coloured glass, as the catalog's tinted LiquidButton (hue blend, then the colour at
 *   [tintAlpha]). Without glass the fallback is the solid colour.
 * - [ink]: the same with a colour that soaks in when it changes, in place of [tint].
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
    shade: () -> Float = { 1f },
    ink: Ink? = null,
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
            .background(if (tint != null) tint else kind.fallback)
            .background(if (fill != null) fill else Color.Transparent)
            .then(if (sheen != null) Modifier.background(sheen) else Modifier)
            .hairline(shape)
    }
    val shadow = rememberGlassShadow(shape, shade)
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return this.then(
        remember(backdrop, light, shape, kind, surface, layerBlock, tint, tintAlpha, exported, luminance, sheen, quiet, shadow, ink) {
            glassOf(backdrop, light, shape, kind, surface, layerBlock, tint, tintAlpha, exported, luminance, sheen, quiet, shadow, ink)
        }
    )
}

private fun glassOf(
    backdrop: Backdrop, light: UISensor?, shape: Shape, kind: GlassKind, surface: Color, layerBlock: (GraphicsLayerScope.() -> Unit)?,
    tint: Color?, tintAlpha: Float, exported: LayerBackdrop?, luminance: GlassLuminance?, sheen: Brush?, quiet: Boolean,
    shadow: GlassShadow, ink: Ink?,
): Modifier {
    val squircle = shape.squircle
    val cut = if (squircle != null) Uncut(CornerSize(squircle.cornerRadius)) else shape
    val strength = if (quiet) 0.5f else 1f
    // Read while drawing, so a tilt redraws the rims without recomposing anything.
    val angle = { light?.gravityAngle ?: 45f }
    return Modifier
        .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
        .drawWithContent(shadow::draw)
        .then(if (squircle != null) Modifier.drawWithContent(GlassRim(squircle, kind.lightFalloff, strength, angle)::draw) else Modifier)
        .drawBackdrop(
            backdrop = if (layerBlock != null) Moved(backdrop, layerBlock) else backdrop,
            shape = { cut },
            effects = {
                if (luminance != null) {
                    // Catalog AdaptiveLuminanceGlassContent: brighter and flatter over light pictures,
                    // a little darker and sharper over dark ones.
                    val l = (luminance.luminance.value * 2f - 1f).let { sign(it) * it * it }
                    colorControls(
                        brightness = if (l > 0f) lerp(0.1f, 0.5f, l) else lerp(0.1f, -0.2f, -l),
                        contrast = if (l > 0f) lerp(1f, 0f, l) else 1f,
                        saturation = 1.5f,
                    )
                    val b = kind.blurDp.dp.toPx()
                    blur(if (l > 0f) lerp(b, b * 2f, l) else lerp(b, b / 4f, -l))
                } else if (kind == GlassKind.Piece) {
                    // CSS brightness(.54) multiplies; contrast around the middle and this shift do the same
                    colorControls(brightness = -0.23f, contrast = 0.54f, saturation = 1.5f)
                    blur(kind.blurDp.dp.toPx())
                } else {
                    vibrancy()
                    blur(kind.blurDp.dp.toPx())
                }
                if (GlassSupport.shader) lens(
                    refractionHeight = kind.lensHeightDp.dp.toPx(),
                    refractionAmount = kind.lensAmountDp.dp.toPx(),
                    depthEffect = true,
                )
            },
            highlight = if (squircle != null) null else {
                {
                    if (kind.lightFalloff == 0f) Highlight.Plain
                    else Highlight(alpha = strength, style = HighlightStyle.Default(angle = angle(), falloff = kind.lightFalloff))
                }
            },
            shadow = null,
            exportedBackdrop = exported,
            onDrawBackdrop = if (luminance != null) {
                { drawBackdrop ->
                    drawBackdrop()
                    luminance.layer.record { drawBackdrop() }
                    luminance.changed()
                }
            } else {
                { drawBackdrop -> drawBackdrop() }
            },
            onDrawSurface = {
                if (ink != null) with(ink) {
                    val brush = brush()
                    drawRect(brush, blendMode = BlendMode.Hue)
                    drawRect(brush, alpha = tintAlpha)
                    drawFront()
                } else if (tint != null) {
                    drawRect(tint, blendMode = BlendMode.Hue)
                    drawRect(tint.copy(alpha = tintAlpha))
                } else if (sheen != null) {
                    if (kind == GlassKind.Piece) drawRect(PieceCap, blendMode = BlendMode.Darken)
                    drawRect(sheen)
                } else {
                    drawRect(surface)
                }
            },
        )
        .then(if (squircle != null) Modifier.drawWithContent { drawContent(); takeCorners(squircle) } else Modifier)
}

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
            if (luminance != null) {
                CompositionLocalProvider(LocalGlassContentColor provides luminance.contentColor) { content() }
            } else {
                content()
            }
        }
    }
}

/** In-stream tint: translucent dark fill with a hairline rim, no blur (`.tint`). */
fun Modifier.tint(shape: Shape, fill: Color = GlassColors.Tint): Modifier =
    this
        .shadow(30.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
        .clip(shape)
        .background(fill)
        .hairline(shape, Color.White.copy(alpha = 0.12f))

/** A 0.5dp inner rim, as the kit's `inset 0 0 0 .5px`. */
fun Modifier.hairline(shape: Shape, color: Color = GlassColors.Line): Modifier =
    this.border(0.5.dp, color, shape)
