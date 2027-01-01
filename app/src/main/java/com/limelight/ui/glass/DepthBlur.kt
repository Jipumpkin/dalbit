// No reference: nothing in Kyant's catalog or DELOS-STREAM has depth-dependent blur.
// Formula and values follow docs/ui/애플-자료.md 3.2 and ui-prototype/x1/depth-blur.html (method 1, preset C).
// Lens refraction runs BEFORE depth blur so the refraction displacement does not pull interior full-blur
// pixels into the 5dp sharp edge band.
package com.limelight.ui.glass

import android.graphics.BlendMode as AndroidBlendMode
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.shapes.RoundedRectangularShape
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.UISensor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Single place for depth-dependent glass blur tuning (sharp outer edge -> full blur interior). */
internal object DepthBlurValues {
    /** Width of the transition band from the outer edge inward (preset C: 5dp). */
    const val EDGE_DP = 5f

    /** Blur radius at the very edge as a ratio of the interior full blur (preset C: 35%). */
    const val EDGE_BLUR_RATIO = 0.35f

    /** Smoothstep exponent controlling how long the edge stays sharper before reaching full blur (preset C: 1.8). */
    const val CURVE = 1.8f

    /** Targets enabled for depth blur. Small buttons ([GlassKind.Plain]) are included; dialogs (2-pass GPU cost) and stream controls are excluded. */
    const val APPLY_TO_CARD = true
    const val APPLY_TO_MENU = true
    /** Excluded after X4/X7 tablet bench: 2-pass blur+SDF on large dialogs exceeded 20% in windows.py and 세부 open.py. */
    const val APPLY_TO_DIALOG = false
    const val APPLY_TO_PLAIN = true

    fun appliesTo(
        kind: GlassKind,
        card: Boolean = APPLY_TO_CARD,
        menu: Boolean = APPLY_TO_MENU,
        dialog: Boolean = APPLY_TO_DIALOG,
        plain: Boolean = APPLY_TO_PLAIN,
    ): Boolean = when (kind) {
        GlassKind.Card -> card
        GlassKind.Menu -> menu
        GlassKind.Dialog -> dialog
        GlassKind.Plain -> plain
        else -> false
    }

    fun edgeBlurPx(fullBlurPx: Float): Float = (fullBlurPx * EDGE_BLUR_RATIO).coerceAtLeast(0f)

    fun canUseDepthBlur(
        kind: GlassKind,
        fullBlurPx: Float,
        sdkInt: Int = Build.VERSION.SDK_INT,
        shaderSupported: Boolean = GlassSupport.shader,
    ): Boolean = appliesTo(kind) && shaderSupported && sdkInt >= 33 && fullBlurPx > 0.5f

    /** Exact Kotlin counterpart of [DepthMaskShader]'s alpha mask: 0 at outer edge, 1 at [edgePx] inside. */
    fun maskWeight(depthPx: Float, edgePx: Float, curve: Float = CURVE): Float {
        if (depthPx >= edgePx) return 1f
        if (depthPx <= 0f) return 0f
        val t = (depthPx / edgePx.coerceAtLeast(0.5f)).coerceIn(0f, 1f)
        val s = t * t * (3f - 2f * t)
        return if (s <= 0f) 0f else s.pow(curve)
    }
}

/** Corner radius in pixels for building the [SquircleCurve] used by [DepthMaskShader]. */
internal fun depthCornerRadiusPx(shape: Shape, size: Size, layoutDirection: LayoutDirection, density: Density): Float =
    when (shape) {
        is RoundedRectangularShape -> shape.corners(size, layoutDirection, density).topLeft
        is CornerBasedShape -> shape.topStart.toPx(size, density)
        else -> size.minDimension / 2f
    }

/**
 * Lens refraction pass separated from [BoxShader] so depth blur can run on the refracted image without
 * pulling interior full-blur pixels into the outer edge band. Keeps alpha opaque outside the box so the
 * following blur has valid pixels across the corner.
 */
@RequiresApi(33)
internal fun refractEffect(
    source: RenderEffect?,
    box: Rect,
    cornerRadiusPx: Float,
    deep: Float,
    amount: Float,
): RenderEffect? {
    if (source == null || deep <= 0f || amount <= 0f || box.width <= 0f || box.height <= 0f) return source
    val curve = SquircleCurve(box.width, box.height, cornerRadiusPx)
    DepthBlurShaders.refract.setFloatUniform("box", box.center.x, box.center.y, box.width / 2f, box.height / 2f)
    DepthBlurShaders.refract.setFloatUniform("corner", curve.r, minOf(curve.r * 1.5f, box.size.minDimension / 2f))
    DepthBlurShaders.refract.setFloatUniform("lens", deep, amount)
    val warp = AndroidRenderEffect.createRuntimeShaderEffect(DepthBlurShaders.refract, "content")
    return AndroidRenderEffect.createChainEffect(warp, source.asAndroidRenderEffect()).asComposeRenderEffect()
}

/**
 * Fill, glow, grain, directional rim, dark hairline, and continuous-corner cut matching [BoxShader]
 * without re-running lens refraction (already applied by [refractEffect]).
 */
internal fun BackdropEffectScope.boxSurfaceEffect(
    box: Rect, r: Float, fill: Color, glow: Float, light: UISensor?, edge: Float = 1f,
) {
    val curve = SquircleCurve(box.width, box.height, r)
    val angle = (light?.gravityAngle ?: 45f) * (PI / 180f).toFloat()
    runtimeShaderEffect("BoxSurface", BoxSurfaceShader, "content") {
        setFloatUniform("box", box.center.x, box.center.y, box.width / 2f, box.height / 2f)
        setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        setFloatUniform("corner", curve.r, minOf(curve.r * 1.5f, box.size.minDimension / 2f))
        setColorUniform("fill", fill)
        setFloatUniform("glow", glow)
        setFloatUniform("light", cos(angle), sin(angle), GlassLook.bold)
        setFloatUniform("line", RimLook.lightWide(this@boxSurfaceEffect), RimLook.light * edge, RimLook.InnerWide.toPx(), RimLook.Inner * edge)
        setFloatUniform("dark", RimLook.DarkWide.toPx(), RimLook.Dark * edge)
    }
}

/**
 * 2-pass blur blended with an SDF alpha [maskShader] (with its uniforms already set): weak blur
 * ([DepthBlurValues.EDGE_BLUR_RATIO]) along the outer edge band smoothly transitioning to full blur
 * ([fullBlurPx]) in the interior. Callers must keep the element clipped so the AGSL shader stays bounded.
 */
@RequiresApi(33)
internal fun depthBlurWithMask(
    source: RenderEffect?,
    fullBlurPx: Float,
    maskShader: RuntimeShader,
): RenderEffect? {
    if (source == null || fullBlurPx <= 0.5f) return source
    val edgeBlurPx = DepthBlurValues.edgeBlurPx(fullBlurPx)
    val full = BlurEffect(source, fullBlurPx, fullBlurPx)
    if (edgeBlurPx >= fullBlurPx - 0.1f) return full
    val edge = if (edgeBlurPx > 0.5f) BlurEffect(source, edgeBlurPx, edgeBlurPx) else source
    val mask = AndroidRenderEffect.createRuntimeShaderEffect(maskShader, "content")
    val maskedFull = AndroidRenderEffect.createChainEffect(mask, full.asAndroidRenderEffect())
    return AndroidRenderEffect.createBlendModeEffect(
        edge.asAndroidRenderEffect(),
        maskedFull,
        AndroidBlendMode.SRC_OVER,
    ).asComposeRenderEffect()
}

/**
 * 2-pass blur blended with a continuous-corner SDF alpha mask: weak blur ([DepthBlurValues.EDGE_BLUR_RATIO])
 * along the outer [edgePx] band smoothly transitioning to full blur ([fullBlurPx]) in the interior.
 * Callers must keep the element clipped so the AGSL shader stays bounded.
 */
@RequiresApi(33)
internal fun depthBlurEffect(
    source: RenderEffect?,
    box: Rect,
    cornerRadiusPx: Float,
    fullBlurPx: Float,
    edgePx: Float,
    curvePower: Float = DepthBlurValues.CURVE,
): RenderEffect? {
    if (source == null || fullBlurPx <= 0.5f || edgePx <= 0f || box.width <= 0f || box.height <= 0f) return source
    val curve = SquircleCurve(box.width, box.height, cornerRadiusPx)
    DepthBlurShaders.depthMask.setFloatUniform("box", box.center.x, box.center.y, box.width / 2f, box.height / 2f)
    DepthBlurShaders.depthMask.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
    DepthBlurShaders.depthMask.setFloatUniform("depth", edgePx, curvePower)
    return depthBlurWithMask(source, fullBlurPx, DepthBlurShaders.depthMask)
}

// Compiled once on the main thread; createRuntimeShaderEffect snapshots uniform values at creation time.
@RequiresApi(33)
private object DepthBlurShaders {
    val depthMask by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(DepthMaskShader) }
    val refract by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(RefractShader) }
}

private const val BoxWayOut = """
float2 wayOut(float2 p, float2 q) {
    float2 side = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    if (q.x >= 0.0 || q.y >= 0.0) return side * max(q, 0.0) / max(length(max(q, 0.0)), 1e-4);
    return side * (q.x >= q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
}
"""

internal const val RefractShader = BoxWayOut + """
uniform shader content;
uniform float4 box;
uniform float2 corner;
uniform float2 lens;

half4 main(float2 coord) {
    float2 p = coord - box.xy;
    float2 far = abs(p) - box.zw;
    float2 arc = far + corner.x;
    float inside = min(length(max(arc, 0.0)) - corner.x + min(max(arc.x, arc.y), 0.0), 0.0);
    float2 at = coord;
    if (-inside < lens.x) {
        float k = clamp(1.0 + inside / lens.x, 0.0, 1.0);
        float2 way = wayOut(p, far + corner.y) + p / max(length(p), 1e-4);
        at -= (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * way / max(length(way), 1e-4);
    }
    return content.eval(at);
}"""

internal const val BoxSurfaceShader = SquircleShader + GrainShader + BoxWayOut + """
uniform shader content;
uniform float4 box;
uniform float3 curve;
uniform float2 corner;
layout(color) uniform half4 fill;
uniform float glow;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

half4 main(float2 coord) {
    float2 p = coord - box.xy;
    float2 far = abs(p) - box.zw;
    float outside = outsideSquircle(far, curve);
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float2 arc = far + corner.x;
    float3 c = content.eval(coord).rgb;
    c = mix(c, float3(fill.rgb), float(fill.a)) + glow + grain(coord);
    float lit = mix(0.05 + 0.95 * pow(abs(dot(wayOut(p, arc), light.xy)), 1.5), 0.6, light.z);
    c += lit * (line.y * clamp(outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}"""

internal const val DepthMaskShader = SquircleShader + """
uniform shader content;
uniform float4 box;
uniform float3 curve;
uniform float2 depth;

half4 main(float2 coord) {
    float2 far = abs(coord - box.xy) - box.zw;
    float inside = -outsideSquircle(far, curve);
    if (inside >= depth.x) return content.eval(coord);
    if (inside <= 0.0) return half4(0.0);
    float t = inside / max(depth.x, 0.5);
    float s = t * t * (3.0 - 2.0 * t);
    if (s <= 0.0) return half4(0.0);
    float m = pow(s, depth.y);
    return content.eval(coord) * half(m);
}"""
