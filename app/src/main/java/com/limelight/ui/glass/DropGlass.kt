// The way in is Kyant0/AndroidLiquidGlass, catalog SdfShader (Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass): glass of any
// shape from a shader given to runtimeShaderEffect. The bend is that of its lens (Shaders.kt), the rim that of GlassEdge.kt. The
// outline, with its neck and its broken ends, is the user's prototype ui-prototype/drop (index.html); the ends of the pill are continuous
// (Squircle.kt), the drop is a circle.
package com.limelight.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader as AndroidRuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.backdrop.effects.vibrancy
import com.limelight.ui.glass.liquid.GlassShadow
import com.limelight.ui.glass.liquid.InteractiveHighlight
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.PressMove
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.UISensor
import com.limelight.ui.glass.liquid.pressMove
import com.limelight.ui.glass.liquid.rememberGlassShadow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/** Where the colour of a pill comes from, if nothing else is said: its icon. In dp from its left end. */
private const val IconAt = 33f

/** What the glass of a pill and its drop is drawn from. All of it is read while drawing. */
internal class DropScene(
    val motion: DropMotion, val ink: Ink, val press: InteractiveHighlight, val dropPress: InteractiveHighlight,
    /** Reads what tells that the motion has gone on. */
    private val look: () -> Unit,
    /** The drop is on the left of the pill. The motion does not know: it always goes away from the end that parts. */
    val toLeft: Boolean = false,
) {
    /** The middle of the pill's icon, from its left end and in units of the motion. */
    var iconAt = IconAt
    /** The colour of the drop when it is on its own. */
    var own = Color.Unspecified

    /** Everything at this moment. [unit]: pixels to a unit of the motion, [wide]: the width of what it is drawn on, in pixels. */
    fun Density.now(unit: Float, wide: Float): Moment {
        look()
        return Moment(this@DropScene, this, unit, wide)
    }

    /** The glass around both buttons is this much larger on all sides: they swell, lean and swing. */
    companion object { val Bleed = 40.dp }
}

/**
 * Lengths along the pill are from [at] towards the drop, on whichever side that is: [way] is 1 when it is on the right and -1 on the
 * left. Only where the outline meets the screen it counts: what is behind the glass, the light and the fingers are not mirrored.
 */
internal class Moment(scene: DropScene, density: Density, val unit: Float, wide: Float) {
    val way = if (scene.toLeft) -1f else 1f
    val ink = scene.ink
    val shape = scene.motion.shape()
    val big = scene.motion.big.toFloat()
    val width = scene.motion.width.toFloat()
    /** The middle of the pill's round end, in pixels. */
    val at = with(density) { DropScene.Bleed.roundToPx() }.let {
        val x = it + (width - big) * unit
        Offset(if (scene.toLeft) wide - x else x, it + big * unit)
    }
    val press = density.pressMove(scene.press, Size(width * unit, big * 2 * unit))
    val dropPress = density.pressMove(scene.dropPress, Size(Round * unit, Round * unit))
    val finger = Finger(scene.press, Size(width * unit, big * 2 * unit), unit, big - width, -big, scene.toLeft)
    val dropFinger = Finger(scene.dropPress, Size(Round * unit, Round * unit), unit, shape.d.toFloat() - Round / 2, -Round / 2, scene.toLeft)
    val curve = SquircleCurve(width, big * 2, big)
    /** The place of the icon, from [at], and how far the farthest corner of the pill is from there. */
    val icon = minOf(scene.iconAt, width / 2).let { if (scene.toLeft) big - it else it - (width - big) }
    val reach = hypot(maxOf(big - icon, icon + width - big), big)
    val own = scene.own
    /** How far the drop's own colour has got; it comes from its far end. */
    val ownEdge = FastOutSlowInEasing.transform(scene.motion.tone.toFloat()) * (1f + Ink.Soft)
    /** How wide the two colours mix where the buttons are one. */
    val mixed = (shape.neck?.neck?.toFloat() ?: 0f).coerceIn(1f, 7f)

    /** Where [along] is on the screen, in pixels. */
    fun x(along: Float) = at.x + way * along * unit

    private companion object {
        const val Round = 2 * DropMotion.R.toFloat()
    }
}

/** The light under a finger on a button of [size] pixels, which begins at [from], [top]. [back]: from its right end on. */
internal class Finger(press: InteractiveHighlight, size: Size, unit: Float, from: Float, top: Float, back: Boolean) {
    /** 0 when nothing touches it. */
    val lit = press.light
    val at = if (lit > 0f) press.finger(size).let { if (back) Offset(size.width - it.x, it.y) else it } / unit + Offset(from, top) else Offset.Zero
    val reach = PressFeel.Reach * size.minDimension / unit
    /** The light of a mouse pointer over it. */
    val hover = HoverFeel.Light * press.hover
}

/**
 * The glass of a pill and of the round button that parts from it, as one surface: the lens, the colours and the rim follow the
 * outline of both, with what is between them. At rest it looks as two buttons of [glass] do. This is on an element that is larger
 * than the two by [DropScene.Bleed].
 */
@Composable
internal fun Modifier.dropGlass(scene: DropScene, unit: Float, elsewhere: (() -> Boolean)? = null): Modifier {
    val backdrop = LocalGlassBackdrop.current
    val light = LocalGlassLight.current
    val outline = remember { DropOutline() }
    if (backdrop == null || !GlassSupport.blur) {
        val inner = remember { DropOutline() }
        return drawBehind {
            val now = with(scene) { now(unit, size.width) }
            outline.make(now)
            paint(now, outline)
            // As topSheen: a border is inside the edge, and whole pixels wide
            val wide = ceil(0.5.dp.toPx())
            inner.make(now, inset = wide / 2 / unit)
            inner.pieces { drawPath(it, Color.White.copy(alpha = 0.22f), style = Stroke(wide)) }
        }
    }
    val shadow = rememberGlassShadow(GlassShapes.Pill, { 1f }, lined = false)
    val dropShadow = rememberGlassShadow(GlassShapes.Pill, remember(scene) { { scene.motion.parted.toFloat() } }, lined = false)
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return then(
        remember(backdrop, light, scene, unit, shadow, dropShadow, elsewhere) {
            Modifier
                .drawBehind {
                    if (elsewhere?.invoke() == true) return@drawBehind
                    val now = with(scene) { now(unit, size.width) }
                    shadows(now, scene, shadow, dropShadow)
                    if (!GlassSupport.shader) {
                        outline.make(now)
                        drawPath(outline.all, Color.Black.copy(alpha = RimLook.Dark), style = Stroke(RimLook.DarkWide.toPx() * 2))
                    }
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = {
                        if (elsewhere?.invoke() == true) return@drawBackdrop
                        vibrancy()
                        val fullBlurPx = GlassKind.Plain.haze.dp.toPx()
                        // The edge of the picture is far outside the glass
                        padding = 0f
                        if (GlassSupport.shader && DepthBlurValues.canUseDepthBlur(GlassKind.Plain, fullBlurPx) && Build.VERSION.SDK_INT >= 33) {
                            dropDepthBlurEffect(with(scene) { now(unit, size.width) }, fullBlurPx, light)
                        } else {
                            blur(fullBlurPx)
                            if (GlassSupport.shader) dropEffect(with(scene) { now(unit, size.width) }, light)
                        }
                    },
                    highlight = null,
                    shadow = null,
                    onDrawBackdrop = { drawBackdrop -> if (elsewhere?.invoke() != true) drawBackdrop() },
                    onDrawSurface = surface@{
                        if (elsewhere?.invoke() == true) return@surface
                        val now = with(scene) { now(unit, size.width) }
                        // With shaders there is nothing left to draw, but an effect that only gets new numbers does not ask for a frame
                        if (GlassSupport.shader) {
                            light?.gravityAngle
                            watchLook()
                        } else cut(now, outline)
                    },
                )
        },
    )
}

private fun DrawScope.shadows(now: Moment, scene: DropScene, shadow: GlassShadow, dropShadow: GlassShadow) {
    val high = now.big * 2 * now.unit
    val top = now.at.y - high / 2
    val end = now.x(now.big)
    val far = end - now.way * now.width * now.unit
    val tall = now.shape.tall.toFloat()
    pressed(minOf(far, end), top, maxOf(far, end), top + high, now.press) { scale(1f, 1f + tall) { shadow.under(this) } }
    if (now.shape.r <= 0.0) return
    val half = DropMotion.R.toFloat() * now.unit
    val x = now.x(now.shape.d.toFloat())
    pressed(x - half, now.at.y - half, x + half, now.at.y + half, now.dropPress) {
        val s = scene.motion.dropSize.toFloat()
        scale(s, s * (1f + tall / 2)) { dropShadow.under(this) }
    }
}

private inline fun DrawScope.pressed(left: Float, top: Float, right: Float, bottom: Float, press: PressMove, block: DrawScope.() -> Unit) =
    inset(left, top, size.width - right, size.height - bottom) {
        withTransform({
            translate(press.x, press.y)
            scale(press.scaleX, press.scaleY)
        }, block)
    }

// ---- with shaders ----

private fun BackdropEffectScope.dropEffect(now: Moment, light: UISensor?) =
    runtimeShaderEffect("Drop", DropShader, "content") { show(now, light?.gravityAngle ?: 45f, this@dropEffect) }

@RequiresApi(33)
private fun BackdropEffectScope.dropDepthBlurEffect(now: Moment, fullBlurPx: Float, light: UISensor?) {
    val bent = dropRefractEffect(renderEffect, now)
    DropDepthShaders.mask.setDropSdfUniforms(now)
    DropDepthShaders.mask.setFloatUniform("depth", DepthBlurValues.EDGE_DP.dp.toPx(), DepthBlurValues.CURVE)
    renderEffect = depthBlurWithMask(bent, fullBlurPx, DropDepthShaders.mask)
    runtimeShaderEffect("DropSurface", DropSurfaceShader, "content") { showSurface(now, light?.gravityAngle ?: 45f, this@dropDepthBlurEffect) }
}

@RequiresApi(33)
private fun dropRefractEffect(source: RenderEffect?, now: Moment): RenderEffect? {
    if (source == null) return null
    DropDepthShaders.refract.setDropSdfUniforms(now)
    DropDepthShaders.refract.setFloatUniform("lens", GlassKind.Plain.lensHeightDp, GlassKind.Plain.lensAmountDp)
    val warp = AndroidRenderEffect.createRuntimeShaderEffect(DropDepthShaders.refract, "content")
    return AndroidRenderEffect.createChainEffect(warp, source.asAndroidRenderEffect()).asComposeRenderEffect()
}

@RequiresApi(33)
private object DropDepthShaders {
    val refract by lazy(LazyThreadSafetyMode.NONE) { AndroidRuntimeShader(DropRefractShader) }
    val mask by lazy(LazyThreadSafetyMode.NONE) { AndroidRuntimeShader(DropDepthMaskShader) }
}

private inline fun writeDropSdf(
    now: Moment,
    f1: (String, Float) -> Unit,
    f2: (String, Float, Float) -> Unit,
    f3: (String, Float, Float, Float) -> Unit,
    f4: (String, Float, Float, Float, Float) -> Unit,
) {
    val shape = now.shape
    f1("unit", now.unit)
    f2("at", now.at.x, now.at.y)
    f1("way", now.way)
    f3("pill", now.width, now.big, shape.fat.toFloat())
    f3("curve", now.curve.reachX, now.curve.reachY, now.curve.power)
    f4("drop", shape.d.toFloat(), shape.r.toFloat(), shape.middle.toFloat(), shape.wob.toFloat())
    f1("tall", shape.tall.toFloat())
    shape.neck.let { if (it == null) f3("arc", 0f, 0f, 0f) else f3("arc", it.r.toFloat(), it.x.toFloat(), it.y.toFloat()) }
    shape.pill?.arc.let { if (it == null) f3("arcA", 0f, 0f, 0f) else f3("arcA", it.r.toFloat(), it.x.toFloat(), it.y.toFloat()) }
    shape.drop?.arc.let { if (it == null) f3("arcB", 0f, 0f, 0f) else f3("arcB", it.r.toFloat(), it.x.toFloat(), it.y.toFloat()) }
    f4(
        "tips",
        (shape.pill?.at ?: 0.0).toFloat(),
        (shape.pill?.tip ?: 0.0).toFloat(),
        (shape.drop?.at ?: 0.0).toFloat(),
        (shape.drop?.tip ?: 0.0).toFloat(),
    )
    now.press.let { f4("pressA", now.way * it.x / now.unit, it.y / now.unit, it.scaleX, it.scaleY) }
    now.dropPress.let { f4("pressB", now.way * it.x / now.unit, it.y / now.unit, it.scaleX, it.scaleY) }
}

@RequiresApi(33)
internal fun AndroidRuntimeShader.setDropSdfUniforms(now: Moment) =
    writeDropSdf(now, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform)

internal fun RuntimeShader.setDropSdfUniforms(now: Moment) =
    writeDropSdf(now, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform)

/** @param light where it comes from, in degrees */
internal fun RuntimeShader.show(now: Moment, light: Float, density: Density) {
    showSurface(now, light, density)
    setFloatUniform("lens", GlassKind.Plain.lensHeightDp, GlassKind.Plain.lensAmountDp)
}

/** Uniforms for [DropSurfaceShader] (refraction already ran in [DropRefractShader]). @param light where it comes from, in degrees */
internal fun RuntimeShader.showSurface(now: Moment, light: Float, density: Density) {
    setDropSdfUniforms(now)
    finger("fingerA", now.finger)
    finger("fingerB", now.dropFinger)
    setFloatUniform("glow", PressFeel.Glow, PressFeel.Finger)
    setFloatUniform("hover", now.finger.hover, now.dropFinger.hover)
    setFloatUniform("ink", now.icon, now.reach, now.ink.edge, now.ink.front)
    setColorUniform("over", now.ink.over)
    // Colours are mixed as the eye sees them; from the middle on it is close enough to mix them as they are
    setColorUniform("between", lerp(now.ink.over, now.ink.under, 0.5f))
    setColorUniform("under", now.ink.under)
    setColorUniform("own", now.own)
    setFloatUniform("ownEdge", now.ownEdge, now.mixed)
    val angle = light * (PI / 180f).toFloat()
    setFloatUniform("dye", GlassLook.dye(Color.White, 0.75f).alpha)
    setFloatUniform("light", now.way * cos(angle), sin(angle), GlassLook.bold)
    setFloatUniform("line", RimLook.lightWide(density), RimLook.light, with(density) { RimLook.InnerWide.toPx() }, RimLook.Inner)
    setFloatUniform("dark", with(density) { RimLook.DarkWide.toPx() }, RimLook.Dark)
}

private fun RuntimeShader.finger(name: String, finger: Finger) = setFloatUniform(name, finger.at.x, finger.at.y, finger.reach, finger.lit)

/** Luminance and [BlendMode.Hue] helpers shared by [DropShader] and [JoinShader]. */
internal const val HueShader = """
float lum(float3 c) { return dot(c, float3(0.3, 0.59, 0.11)); }

// BlendMode.Hue
float3 hue(float3 s, float3 b) {
    float sat = max(b.r, max(b.g, b.b)) - min(b.r, min(b.g, b.b));
    float low = min(s.r, min(s.g, s.b));
    float3 c = (s - low) / max(max(s.r, max(s.g, s.b)) - low, 1e-4) * sat;
    c += lum(b) - lum(c);
    float l = lum(c);
    float n = min(c.r, min(c.g, c.b));
    float x = max(c.r, max(c.g, c.b));
    if (n < 0.0) c = l + (c - l) * l / max(l - n, 1e-4);
    if (x > 1.0) c = l + (c - l) * (1.0 - l) / max(x - l, 1e-4);
    return c;
}
"""

private const val DropSdfCommon = SquircleShader + """
uniform float unit;
uniform float2 at;
uniform float way;
uniform float3 pill;
uniform float3 curve;
uniform float4 drop;
uniform float tall;
uniform float3 arc;
uniform float3 arcA;
uniform float3 arcB;
uniform float4 tips;
uniform float4 pressA;
uniform float4 pressB;

struct DropHit {
    float4 edge;
    float side;
    float mine;
    float2 p;
    float2 pillAt;
    float2 dropAt;
};

float4 capsule(float2 p) {
    float2 v = p - float2(pill.y - pill.x * 0.5, 0.0);
    float3 e = edgeOfSquircle(abs(v) - float2(pill.x * 0.5, pill.y), curve);
    return float4(e.z, v.x < 0.0 ? -e.x : e.x, v.y < 0.0 ? -e.y : e.y, pill.y);
}

// Adds a circle at (x, 0) to a button around 0, and the two arcs c that lead there. They begin on a circle: the end of a pill is a little
// inside that, and so are they there, by less and less on their way
float4 limb(float2 p, float x, float r, float3 c, float4 edge) {
    float less = clamp(edge.x - length(p) + edge.w, 0.0, 0.03 * edge.w);
    float2 v = p - float2(x, 0.0);
    float l = length(v) + 1e-4;
    if (l - r < edge.x) edge = float4(l - r, v / l, r);
    float y = abs(p.y);
    float from = (c.z * p.x - c.y * y) / length(c.yz);
    float to = ((c.y - x) * y - c.z * (p.x - x)) / length(float2(c.y - x, c.z));
    if (from >= 0.0 && to >= 0.0 && y <= c.z) {
        less *= to / max(from + to, 1e-4);
        v = float2(p.x, y) - c.yz;
        l = length(v) + 1e-4;
        edge = float4(c.x - l + less, -v.x / l, p.y < 0.0 ? v.y / l : -v.y / l, max(c.z * l / max(c.z - y, 1e-3) - c.x, 0.3));
    }
    return edge;
}

float2 unpressed(float2 p, float2 middle, float4 press) { return (p - middle - press.xy) / press.zw + middle; }

float bulge(float x) { return 1.0 + pill.z * exp(-(x + 8.0) * (x + 8.0) / 968.0); }

// What was made h times higher after the edge was worked out: how far the edge is from there really
float higher(float4 edge, float h) { return edge.x / length(float2(edge.y, edge.z / h)); }

DropHit evalDrop(float2 coord, float mixWide) {
    float2 p = (coord - at) / unit;
    p.x *= way;
    float2 pillAt = float2(pill.y - pill.x * 0.5, 0.0);
    float2 dropAt = float2(drop.x, 0.0);
    float r = drop.y;
    float4 edge;
    // How much of this place is the drop's: of its shape and of its colour
    float side = 0.0;
    float mine = 0.0;
    if (r <= 0.0 || arc.x > 0.0) {
        float2 q = unpressed(p, pillAt, pressA);
        float pulled = 0.0;
        if (r > 0.0) {
            side = smoothstep(drop.z - 8.0, drop.z + 8.0, p.x);
            mine = smoothstep(drop.z - mixWide, drop.z + mixWide, p.x);
            q = mix(q, unpressed(p, dropAt, pressB), side);
            pulled = smoothstep(drop.z - 2.0, drop.z + 2.0, q.x);
        }
        q.x = mix(q.x, drop.x + (q.x - drop.x) / (1.0 + drop.w), pulled);
        float h = 1.0 + tall * (1.0 - 0.5 * pulled);
        q.y /= mix(bulge(q.x), 1.0 - drop.w, pulled) * h;
        edge = capsule(q);
        if (r > 0.0) edge = limb(q, drop.x, r, arc, edge);
        edge.x = higher(edge, h);
        edge.x *= mix(min(pressA.z, pressA.w), min(pressB.z, pressB.w), side);
    } else {
        float2 q = unpressed(p, pillAt, pressA);
        q.y /= bulge(q.x) * (1.0 + tall);
        edge = capsule(q);
        if (arcA.x > 0.0) edge = limb(q, tips.x, tips.y, arcA, edge);
        edge.x = higher(edge, 1.0 + tall);
        edge.x *= min(pressA.z, pressA.w);
        // The drop's own end looks the other way
        float2 m = unpressed(p, dropAt, pressB) - dropAt;
        m = float2(-m.x / (1.0 + drop.w), m.y / (1.0 - drop.w) / (1.0 + 0.5 * tall));
        float l = length(m) + 1e-4;
        float4 other = float4(l - r, m / l, r);
        if (arcB.x > 0.0) other = limb(m, tips.z, tips.w, arcB, other);
        other.x = higher(other, 1.0 + 0.5 * tall);
        other.x *= min(pressB.z, pressB.w);
        // Pressed, the pill may reach over the drop
        if (other.x < edge.x && edge.x > 0.0) {
            edge = float4(other.x, -other.y, other.zw);
            side = 1.0;
            mine = 1.0;
        }
    }
    DropHit hit;
    hit.edge = edge;
    hit.side = side;
    hit.mine = mine;
    hit.p = p;
    hit.pillAt = pillAt;
    hit.dropAt = dropAt;
    return hit;
}
"""

private const val DropPaintCommon = HueShader + """
uniform float4 fingerA;
uniform float4 fingerB;
uniform float2 glow;
uniform float2 hover;
uniform float4 ink;
layout(color) uniform half4 over;
layout(color) uniform half4 between;
layout(color) uniform half4 under;
layout(color) uniform half4 own;
uniform float2 ownEdge;
uniform float dye;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

// The light under a finger on a button, as InteractiveHighlight.kt draws it
float shine(float2 q, float4 finger) {
    return finger.w <= 0.0 ? 0.0 : finger.w * (glow.x + glow.y * (1.0 - smoothstep(0.0, finger.z, distance(q, finger.xy))));
}

// 0 where the new colour is, 1 where it has not come yet
float soak(float2 p, float from, float far, float edge) {
    float x = clamp((min(length(p - float2(from, 0.0)) / far, 1.0) - edge) / 0.7 + 1.0, 0.0, 1.0);
    return x * x * (3.0 - 2.0 * x);
}

half4 shadeDrop(float3 c, DropHit hit, float outside, float cover, float ring) {
    float old = soak(hit.p, ink.x, ink.y, ink.z);
    float3 tint = old < 0.5 ? mix(over.rgb, between.rgb, old * 2.0) : mix(between.rgb, under.rgb, old * 2.0 - 1.0);
    if (hit.mine > 0.0) tint = mix(tint, own.rgb, hit.mine * (1.0 - soak(hit.p, drop.x + drop.y, 2.0 * drop.y + 6.0, ownEdge.x)));
    c = mix(hue(tint, c), tint, dye) + ink.w * 4.0 * old * (1.0 - old);
    c += mix(hover.x + shine(unpressed(hit.p, hit.pillAt, pressA), fingerA), hover.y + shine(unpressed(hit.p, hit.dropAt, pressB), fingerB), hit.side);

    float lit = mix(0.05 + 0.95 * pow(abs(dot(hit.edge.yz, light.xy)), 1.5), 0.6, light.z);
    c += lit * (line.y * clamp(outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}
"""

/**
 * Lengths are in units from the middle of the pill's round end, along `way` as [Moment] has them. An edge is (how far outside it, which way is out, how deep the
 * glass is there): the lens is as deep as the neck is thick, or it would leave a crease along the middle of it.
 */
internal const val DropShader = DropSdfCommon + DropPaintCommon + """
uniform shader content;
uniform float2 lens;

half4 main(float2 coord) {
    DropHit hit = evalDrop(coord, ownEdge.y);
    float outside = hit.edge.x * unit;
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float deep = min(lens.x, hit.edge.w);
    float k = clamp(1.0 + hit.edge.x / deep, 0.0, 1.0);
    float bend = (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * deep / lens.x;
    float2 a = hit.p - hit.pillAt;
    float2 b = hit.p - hit.dropAt;
    float2 to = hit.edge.yz + mix(a / (length(a) + 1e-4), b / (length(b) + 1e-4), hit.side);
    to.x *= way;
    float3 c = content.eval(coord - bend * unit * to / max(length(to), 1e-3)).rgb;
    return shadeDrop(c, hit, outside, cover, ring);
}"""

/** Lens refraction pass separated from [DropShader] so depth blur runs on refracted pixels while keeping alpha opaque outside. */
internal const val DropRefractShader = DropSdfCommon + """
uniform shader content;
uniform float2 lens;

half4 main(float2 coord) {
    DropHit hit = evalDrop(coord, 1.0);
    float deep = min(lens.x, hit.edge.w);
    float inside = min(hit.edge.x, 0.0);
    float2 at = coord;
    if (deep > 0.0 && lens.x > 0.0 && -inside < deep) {
        float k = clamp(1.0 + inside / deep, 0.0, 1.0);
        float bend = (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * deep / lens.x;
        float2 a = hit.p - hit.pillAt;
        float2 b = hit.p - hit.dropAt;
        float2 to = hit.edge.yz + mix(a / (length(a) + 1e-4), b / (length(b) + 1e-4), hit.side);
        to.x *= way;
        at -= bend * unit * to / max(length(to), 1e-3);
    }
    return content.eval(at);
}"""

/** Alpha mask for [depthBlurWithMask] matching [DepthMaskShader] on the merged pill + drop SDF. */
internal const val DropDepthMaskShader = DropSdfCommon + """
uniform shader content;
uniform float2 depth;

half4 main(float2 coord) {
    DropHit hit = evalDrop(coord, 1.0);
    float inside = -hit.edge.x * unit;
    if (inside >= depth.x) return content.eval(coord);
    if (inside <= 0.0) return half4(0.0);
    float t = inside / max(depth.x, 0.5);
    float s = t * t * (3.0 - 2.0 * t);
    if (s <= 0.0) return half4(0.0);
    float m = pow(s, depth.y);
    return content.eval(coord) * half(m);
}"""

/** Surface pass matching [DropShader] without re-running lens refraction (already applied by [DropRefractShader]). */
internal const val DropSurfaceShader = DropSdfCommon + DropPaintCommon + """
uniform shader content;

half4 main(float2 coord) {
    DropHit hit = evalDrop(coord, ownEdge.y);
    float outside = hit.edge.x * unit;
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    return shadeDrop(content.eval(coord).rgb, hit, outside, cover, ring);
}"""

// ---- without shaders ----

/** The colours of both, and the light of a finger on them. */
private fun DrawScope.paint(now: Moment, outline: DropOutline, mode: BlendMode = BlendMode.SrcOver, alpha: Float = 1f) {
    val unit = now.unit
    val from = Offset(now.x(now.icon), now.at.y)
    val far = now.reach * unit
    val own = outline.drop
    fun pill() = drawPath(outline.pill, now.ink.brush(from, far), alpha, blendMode = mode)
    val r = now.shape.r.toFloat()
    val middle = now.shape.middle.toFloat()
    if (r <= 0f) pill()
    else {
        // Along the way only: the drop is too small to see that its colour comes in straight and not round
        val end = now.shape.d.toFloat() + r
        val start = minOf(middle - now.mixed, end - 1f)
        val stops = Array(9) {
            val x = lerp(start, end, it / 8f)
            val mine = if (own != null) 1f else part(x, middle - now.mixed, middle + now.mixed)
            val color = mine * (1f - part((end - x) / (2 * r + 6), now.ownEdge - Ink.Soft, now.ownEdge))
            it / 8f to lerp(now.ink.at(((x - now.icon) / now.reach).coerceAtMost(1f)), now.own, color)
        }
        val brush = Brush.horizontalGradient(*stops, startX = now.x(start), endX = now.x(end))
        if (own != null) {
            drawPath(own, brush, alpha, blendMode = mode)
            pill()
        } else {
            // To a pixel, or the background would show through between the two
            val split = round(now.x(start))
            fun mixed() = drawPath(outline.pill, brush, alpha, blendMode = mode)
            clipRect(right = split) { if (now.way > 0) pill() else mixed() }
            clipRect(left = split) { if (now.way > 0) mixed() else pill() }
        }
    }
    if (mode != BlendMode.SrcOver) return
    now.ink.light(from, far)?.let { drawPath(outline.pill, it, blendMode = BlendMode.Plus) }
    val lit = Color.White.copy(alpha = now.finger.hover + PressFeel.Flat * now.finger.lit)
    val dropLit = Color.White.copy(alpha = now.dropFinger.hover + PressFeel.Flat * now.dropFinger.lit)
    if (lit.alpha + dropLit.alpha <= 0f) return
    if (own != null) drawPath(own, dropLit, blendMode = BlendMode.Plus)
    drawPath(
        outline.pill,
        if (own != null || r <= 0f) SolidColor(lit)
        else Brush.horizontalGradient(listOf(lit, dropLit), startX = now.x(middle - 8), endX = now.x(middle + 8)),
        blendMode = BlendMode.Plus,
    )
}

/** Android 12: blurred glass that ends at the outline. There is no lens. */
private fun DrawScope.cut(now: Moment, outline: DropOutline) {
    paint(now, outline, BlendMode.Hue)
    paint(now, outline, alpha = GlassLook.dye(Color.White, 0.75f).alpha)
    outline.pieces {
        drawPath(it, Color.White.copy(alpha = RimLook.Inner), style = Stroke(RimLook.InnerWide.toPx() * 2), blendMode = BlendMode.Plus)
        drawPath(it, Color.White.copy(alpha = RimLook.flatLight), style = Stroke(RimLook.lightWide(this) * 2), blendMode = BlendMode.Plus)
    }
    val outside = Path.combine(PathOperation.Difference, Path().apply { addRect(Rect(Offset.Zero, size)) }, outline.all)
    drawPath(outside, Color.Black, blendMode = BlendMode.Clear)
}

/** The outline the shader draws, as a path. */
internal class DropOutline {
    val all = Path()
    /** The pill, with the drop while the two are one. */
    val pill = Path()
    /** The drop when it is on its own. */
    var drop: Path? = null
        private set
    private val alone = Path()

    inline fun pieces(draw: (Path) -> Unit) {
        draw(pill)
        drop?.let(draw)
    }

    private val half = FloatArray(1024)
    private var n = 0

    /** [inset]: how far inside the edge. Around the same middles, so the arcs still lead from one circle to the next. */
    fun make(now: Moment, inset: Float = 0f) {
        all.reset()
        pill.reset()
        drop = null
        val shape = now.shape
        val big = now.big - inset
        val pillAt = now.big - now.width / 2
        val d = shape.d.toFloat()
        val r = shape.r.toFloat() - inset
        val wob = shape.wob.toFloat()
        val tall = shape.tall.toFloat()
        fun bulge(x: Float) = 1f + shape.fat.toFloat() * exp(-(x + 8f) * (x + 8f) / 968f)
        // In pixels, where the presses have it. [side]: 0 is the pill's place, 1 the drop's
        fun put(x: Float, y: Float, side: Float) {
            val a = now.press
            val b = now.dropPress
            half[n++] = lerp(now.x((x - pillAt) * a.scaleX + pillAt) + a.x, now.x((x - d) * b.scaleX + d) + b.x, side)
            half[n++] = now.at.y + lerp(y * a.scaleY * now.unit + a.y, y * b.scaleY * now.unit + b.y, side)
        }

        val neck = shape.neck
        val joined = neck != null
        n = 0
        for (sign in floatArrayOf(1f, -1f)) {
            val first = n
            val arc = neck ?: shape.pill?.arc
            walk(now.width - 2 * now.big, big, inset, arc, if (joined) d else shape.pill?.at?.toFloat() ?: 0f, if (joined) r else (shape.pill?.tip?.toFloat() ?: 0f) - inset) { x, y ->
                val middle = shape.middle.toFloat()
                val pulled = if (joined) part(x, middle - 2, middle + 2) else 0f
                put(lerp(x, d + (x - d) * (1f + wob), pulled), sign * y * lerp(bulge(x), 1f - wob, pulled) * (1f + tall * (1f - pulled / 2)), if (joined) part(x, middle - 8, middle + 8) else 0f)
            }
            if (sign < 0f) turnRound(first)
        }
        pill.close(n)
        all.addPath(pill)
        if (joined || r <= 0f || d + r <= big) return
        alone.reset()
        n = 0
        for (sign in floatArrayOf(1f, -1f)) {
            val first = n
            walk(0f, r, inset, shape.drop?.arc, shape.drop?.at?.toFloat() ?: 0f, (shape.drop?.tip?.toFloat() ?: 0f) - inset) { x, y ->
                put(d - x * (1f + wob), sign * y * (1f - wob) * (1f + tall / 2), 1f)
            }
            if (sign < 0f) turnRound(first)
        }
        alone.close(n)
        drop = alone
        // Pressed, the pill may reach over the drop
        if (now.press.scaleX > 1f || now.dropPress.scaleX > 1f) {
            alone.op(alone, pill, PathOperation.Difference)
            all.op(pill, alone, PathOperation.Union)
        } else all.addPath(alone)
    }

    /**
     * Half of the outline of a button [long] longer than round, from its far end to the tip of the circle [tip] at [at], if [arc] leads
     * to one. As `limb` in the shader has it: the arc begins on the end of the button, which is a little inside a round one.
     */
    private inline fun walk(long: Float, r: Float, inset: Float, arc: Arc?, at: Float, tip: Float, put: (x: Float, y: Float) -> Unit) {
        val curve = SquircleCurve(long + 2 * r, 2 * r, r)
        curve.over(long, put) { x, y -> arc != null && y * arc.x < x * arc.y }
        if (arc == null) return
        val a1 = atan2(arc.y, arc.x).toFloat()
        val a2 = atan2(arc.y, arc.x - at).toFloat()
        val out = arc.r.toFloat() + inset
        val less = curve.inside(cos(a1), sin(a1))
        val arcs = turn(a1, a2)
        arcs.forEachIndexed { i, a ->
            val far = out + less * (1 - i / (arcs.size - 1f))
            put(arc.x.toFloat() - far * cos(a), arc.y.toFloat() - far * sin(a))
        }
        for (a in turn(a2, 0f)) put(at + tip * cos(a), tip * sin(a))
    }

    /** The angles from [from] to [to], close enough to look round. */
    private fun turn(from: Float, to: Float): FloatArray {
        val n = ceil(abs(to - from) / Step).toInt().coerceAtLeast(1)
        return FloatArray(n + 1) { lerp(from, to, it / n.toFloat()) }
    }

    /** The points from [first] on the other way round: the lower half goes back to where the upper one began. */
    private fun turnRound(first: Int) {
        var a = first
        var b = n - 2
        while (a < b) {
            for (i in 0..1) { val v = half[a + i]; half[a + i] = half[b + i]; half[b + i] = v }
            a += 2
            b -= 2
        }
    }

    private fun Path.close(n: Int) {
        moveTo(half[0], half[1])
        for (i in 2 until n step 2) lineTo(half[i], half[i + 1])
        close()
    }

    private companion object {
        /** Four degrees: a twentieth of a pixel off on a button. */
        const val Step = 0.07f
    }
}
