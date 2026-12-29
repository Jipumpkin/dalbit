// After the lens of Kyant0/AndroidLiquidGlass, backdrop effects/Lens (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes: matched to iPhone iOS 26 Settings toggle and slider videos (2026-12-29):
// clean single-sample inward bevel refraction without outward rim inversion or rainbow chromatic dispersion, plus subtle curved side-wall shading.
package com.limelight.ui.glass.liquid

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.SquircleShader

/**
 * Clean inward bevel glass lens for a held switch or slider knob, [deep] wide and bending up to [amount] as far as the knob is [held].
 * Clamps sampling inside the knob bounds so no extra backdrop room/padding is needed.
 */
internal fun BackdropEffectScope.knobLens(held: Float, deep: Dp, amount: Dp) {
    if (held <= 0f || size.minDimension < 1f) return
    val curve = SquircleCurve(size.width, size.height, size.minDimension / 2f)
    padding = 0f
    runtimeShaderEffect("Knob", KnobShader, "content") {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        setFloatUniform("lens", deep.toPx() * held, amount.toPx() * held)
        setFloatUniform("shade", 1.8.dp.toPx(), held)
    }
}

/** lens: (bevel depth, refraction amount). shade: (side-wall decay px, held strength). */
internal const val KnobShader = SquircleShader + """
uniform shader content;
uniform float2 size;
uniform float3 curve;
uniform float2 lens;
uniform float2 shade;

half4 main(float2 coord) {
    float2 h = size * 0.5;
    float2 p = coord - h;
    float2 side = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float3 edge = edgeOfSquircle(abs(p) - h, curve);
    float depth = max(-edge.z, 0.0);
    float2 normal = edge.xy * side;

    float2 at = coord;
    if (depth < lens.x && lens.x > 0.0) {
        float k = 1.0 - depth / lens.x;
        float mag = lens.y * (1.0 - sqrt(max(1.0 - k * k, 0.0)));
        at = clamp(coord - mag * normal, float2(0.5), size - float2(0.5));
    }
    half4 col = content.eval(at);

    float wall = exp(-depth / max(shade.x, 1.0));
    float sideShade = 1.0 - 0.16 * shade.y * wall * (1.0 - normal.y * normal.y);
    return half4(col.rgb * sideShade, col.a);
}"""
