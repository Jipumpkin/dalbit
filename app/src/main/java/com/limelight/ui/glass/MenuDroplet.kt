// No reference: nothing in Kyant's catalog or DELOS-STREAM has glass that sticks together, and DropShader (DropGlass.kt) knows only a pill
// and a circle beside it. The shapes and the neck are those of ui-prototype/morph (make.py), the light is that of the BoxShader in
// MenuGlass.kt: when there is nothing left of the egg and of the drop, both draw the same.
package com.limelight.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.UISensor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** It is a rectangle with corners, and the only one: at rest, and for the last of its way there. */
internal val MenuShape.plain: Boolean get() = drop == null && egg == 0f

/** Where the glass is, for a shader that takes places from the middle of the menu. */
private fun MenuShape.put(set: (String, FloatArray) -> Unit) {
    val curve = SquircleCurve(box.width, box.height, r)
    // An egg is an ellipse with a little of the sides left
    set("curve", floatArrayOf(lerp(curve.reachX, box.width / 2f, egg), lerp(curve.reachY, box.height * 0.47f, egg), lerp(curve.power, 2.1f, egg)))
    set("around", floatArrayOf(box.width / 2f, box.height / 2f, egg, neck))
    set("corner", floatArrayOf(curve.r, minOf(curve.r * 1.5f, box.size.minDimension / 2f)))
    val from = drop?.center?.minus(box.center) ?: Offset.Zero
    set("drop", floatArrayOf(from.x, from.y, (drop?.width ?: 0f) / 2f, (drop?.height ?: 0f) / 2f))
}

/** [boxEffect] for a menu that is on its way. */
internal fun BackdropEffectScope.dropletEffect(now: MenuShape, corner: Offset, deep: Float, amount: Float, fill: Color, light: UISensor?, edge: Float) {
    val middle = now.box.center - corner
    val angle = (light?.gravityAngle ?: 45f) * (PI / 180f).toFloat()
    // No deeper than the glass is thick, where that is thickest
    val most = maxOf(now.box.size.minDimension, now.drop?.size?.minDimension ?: 0f) / 2f
    runtimeShaderEffect("Droplet", DropletShader, "content") {
        now.put { name, some -> setFloatUniform(name, some) }
        setFloatUniform("middle", middle.x, middle.y)
        setFloatUniform("lens", minOf(deep, most), amount)
        setColorUniform("fill", fill)
        setFloatUniform("glow", now.glow)
        setFloatUniform("light", cos(angle), sin(angle), GlassLook.bold)
        setFloatUniform("line", RimLook.lightWide(this@dropletEffect), RimLook.light * edge, RimLook.InnerWide.toPx(), RimLook.Inner * edge)
        setFloatUniform("dark", RimLook.DarkWide.toPx(), RimLook.Dark * edge)
    }
}

/** The shadow of the same glass, as dark as that of a [com.limelight.ui.glass.liquid.GlassShadow]. [corner]: where this begins in the root. */
@RequiresApi(33)
internal fun DrawScope.dropletShadow(now: MenuShape, corner: Offset, shade: Float) {
    val radius = 30.dp.toPx()
    val down = 10.dp.toPx()
    // Android blurs by 0.577 radii and half a pixel
    val wide = radius * 0.577f + 0.5f
    val half = maxOf(now.box.size.minDimension, now.drop?.size?.minDimension ?: 0f) / 2f
    val middle = now.box.center - corner
    now.put(shadowShader::setFloatUniform)
    shadowShader.setFloatUniform("middle", middle.x, middle.y)
    // Of something small not much is left once it is blurred
    shadowShader.setFloatUniform("part", down, wide, 0.30f * shade * (1f - exp(-half * half / (2f * wide * wide))))
    shadowPaint.shader = shadowShader
    val at = now.all.translate(-corner).inflate(radius * 2f)
    drawContext.canvas.drawRect(at.left, at.top, at.right, at.bottom + down, shadowPaint)
}

/** Blurs the text of a menu that is on its way, bends it at the edge of the glass and cuts it off there. [size]: of the text. */
@RequiresApi(33)
internal fun cut(now: MenuShape, size: Size, density: Density): RenderEffect = with(density) {
    now.put(cutShader::setFloatUniform)
    cutShader.setFloatUniform("middle", size.width / 2f, size.height / 2f)
    cutShader.setFloatUniform("bend", 26.dp.toPx(), minOf(22.dp.toPx(), now.haze * 4f), now.size * now.wide, now.size * now.high)
    val cut = AndroidRenderEffect.createRuntimeShaderEffect(cutShader, "content")
    val blur = blurOf(now.haze)?.asAndroidRenderEffect()
    (if (blur == null) cut else AndroidRenderEffect.createChainEffect(cut, blur)).asComposeRenderEffect()
}

// Drawing is for the main thread only
@get:RequiresApi(33)
private val shadowShader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(ShadowShader) }
@get:RequiresApi(33)
private val cutShader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(CutShader) }
private val shadowPaint by lazy(LazyThreadSafetyMode.NONE) { Paint() }

/**
 * around: half the size of the menu, how much of it is an egg, and how far the drop sticks to it. curve: a [SquircleCurve]. corner: the
 * radius, and the one the lens takes for the way out. drop: its middle, from that of the menu, and half its size.
 */
internal const val DropletShape = SquircleShader + """
uniform float2 middle;
uniform float4 around;
uniform float3 curve;
uniform float2 corner;
uniform float4 drop;

struct Glass { float2 rim; float2 lens; float outside; float inside; };

float2 wayOut(float2 side, float2 q) {
    if (q.x >= 0.0 || q.y >= 0.0) return side * max(q, 0.0) / max(length(max(q, 0.0)), 1e-4);
    return side * (q.x >= q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
}

float2 unit(float2 v) { return v / max(length(v), 1e-4); }

float2 sideOf(float2 p) { return float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0); }

float roundBox(float2 q, float r) { return length(max(q, 0.0)) - r + min(max(q.x, q.y), 0.0); }

/** How two become one: x how far outside the two of them this is, y how much of the way out is that of the further one. */
float2 stick(float a, float b) {
    float t = around.w > 0.0 ? max(around.w - abs(a - b), 0.0) / around.w : 0.0;
    return float2(min(a, b) - t * t * t * around.w / 6.0, 0.5 * t * t);
}

Glass glassAt(float2 p) {
    float2 side = sideOf(p);
    float2 far = abs(p) - around.xy;
    float3 edge = edgeOfSquircle(far, curve);
    float2 arc = far + corner.x;
    Glass g;
    g.outside = edge.z;
    g.inside = mix(roundBox(arc, corner.x), edge.z, around.z);
    g.rim = unit(mix(wayOut(side, arc), side * edge.xy, around.z));
    g.lens = unit(mix(wayOut(side, far + corner.y), side * edge.xy, around.z) + unit(p));
    if (drop.z <= 0.0) return g;

    float2 q = p - drop.xy;
    float r = min(drop.z, drop.w);
    float2 core = abs(q) - drop.zw + r;
    float b = roundBox(core, r);
    float2 rim = wayOut(sideOf(q), core);
    float2 lens = unit(rim + unit(q));
    float2 out2 = stick(g.outside, b);
    float2 in2 = stick(g.inside, b);
    float w = g.outside < b ? out2.y : 1.0 - out2.y;
    float v = g.inside < b ? in2.y : 1.0 - in2.y;
    g.rim = unit(mix(g.rim, rim, w));
    g.lens = unit(mix(g.lens, lens, v));
    g.outside = out2.x;
    g.inside = in2.x;
    return g;
}
"""

internal const val DropletShader = DropletShape + """
uniform shader content;
uniform float2 lens;
layout(color) uniform half4 fill;
uniform float glow;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

half4 main(float2 coord) {
    Glass g = glassAt(coord - middle);
    float ring = dark.y * clamp(0.5 + dark.x - g.outside, 0.0, 1.0);
    float cover = clamp(0.5 - g.outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float inside = min(g.inside, 0.0);
    float2 at = coord;
    if (-inside < lens.x) {
        float k = 1.0 + inside / lens.x;
        at -= (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * g.lens;
    }
    float3 c = content.eval(at).rgb;
    c = mix(c, float3(fill.rgb), float(fill.a)) + glow;
    float lit = mix(0.05 + 0.95 * pow(abs(dot(g.rim, light.xy)), 1.5), 0.6, light.z);
    c += lit * (line.y * clamp(g.outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(g.outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}"""

/** part: how far down, how blurred and how dark it is. */
internal const val ShadowShader = DropletShape + """
uniform float3 part;

half4 main(float2 coord) {
    float2 p = coord - middle;
    float there = part.z / (1.0 + exp(1.7 * glassAt(p - float2(0.0, part.x)).outside / part.y));
    // Up to two pixels under the glass: nothing may shine through between the two
    return half4(0.0, 0.0, 0.0, there * clamp(glassAt(p).outside + 2.5, 0.0, 1.0));
}"""

/** bend: how deep in from the edge, by how much, and how much larger the text is drawn than it is. */
internal const val CutShader = DropletShape + """
uniform shader content;
uniform float4 bend;

half4 main(float2 coord) {
    Glass g = glassAt((coord - middle) * bend.zw);
    float cover = clamp(0.5 - g.outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float k = clamp(1.0 + g.inside / bend.x, 0.0, 1.0);
    float2 at = coord - (1.0 - sqrt(max(1.0 - k * k, 0.0))) * bend.y * g.lens / bend.zw;
    return content.eval(at) * half(cover);
}"""
