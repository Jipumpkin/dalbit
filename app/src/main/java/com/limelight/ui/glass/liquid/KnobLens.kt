// After the lens of Kyant0/AndroidLiquidGlass, backdrop effects/Lens and its shader with dispersion (Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass). Changes: only for a capsule, and the very edge of it bends the other way. The library's
// lens shows what is further in there; this one shows what is around the knob, as BubuOS does (user, 2026-12-27; prototype ui-prototype/t1).
package com.limelight.ui.glass.liquid

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.SquircleShader
import kotlin.math.ceil

/** The edge of a knob that is held, before the knob swells. */
internal object KnobRim {
    /**
     * How far in it reaches. The prototype had 2.4 dp and [Out] 6 dp, and turned within half of that: the groove of a slider came to a
     * point at both ends of the knob. Over a wider edge that turns all the way it narrows evenly.
     */
    val Switch = 3.6.dp
    /** Wider still: the lens of a slider widens the groove just inside of the edge, and that looked like the head of an arrow. */
    val Slider = 6.dp
    /** How far outside the knob the outermost line of it looks. */
    val Out = 2.dp

    /** How much more than the knob its picture has to show, in whole pixels. The colours part, and the furthest looks twice as far at most. */
    fun room(density: Density, held: Float): Int = if (held <= 0f) 0 else with(density) { ceil(Out.toPx() * 2f).toInt() }
}

/** The library's `lens` with colours that part, [deep] and [amount] as far as the knob is [held], and around it the edge, [rim] wide. */
internal fun BackdropEffectScope.knobLens(held: Float, deep: Dp, amount: Dp, rim: Dp) {
    if (held <= 0f || size.minDimension < 1f) return
    val room = KnobRim.room(this, held).toFloat()
    val curve = SquircleCurve(size.width, size.height, size.minDimension / 2f)
    padding = room
    runtimeShaderEffect("Knob", KnobShader, "content") {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("room", room)
        setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        setFloatUniform("lens", deep.toPx() * held, amount.toPx() * held)
        setFloatUniform("rim", rim.toPx(), KnobRim.Out.toPx() * held)
    }
}

/** lens: how far in from the edge it bends, and by how much. rim: the same for the edge that bends the other way. */
internal const val KnobShader = SquircleShader + """
uniform shader content;
uniform float2 size;
uniform float room;
uniform float3 curve;
uniform float2 lens;
uniform float2 rim;

half4 main(float2 coord) {
    float2 h = size * 0.5;
    float2 p = coord - room - h;
    float2 side = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float2 arc = max(abs(p) - h + h.y, 0.0);
    float inside = max(h.y - length(arc), 0.0);
    float3 edge = edgeOfSquircle(abs(p) - h, curve);
    float depth = max(-edge.z, 0.0);
    if (inside >= lens.x && depth >= rim.x) return content.eval(coord);

    float k = max(1.0 - inside / lens.x, 0.0);
    float2 bend = -lens.y * (1.0 - sqrt(max(1.0 - k * k, 0.0))) * side * arc / max(length(arc), 1e-4);
    float t = min(depth / rim.x, 1.0);
    bend = mix(rim.y * (1.0 - 0.5 * t) * side * edge.xy, bend, smoothstep(0.0, 1.0, t));

    float2 at = coord + bend;
    float2 part = bend * (p.x * p.y / (h.x * h.y));
    half4 red = content.eval(at + part);
    half4 orange = content.eval(at + part * (2.0 / 3.0));
    half4 yellow = content.eval(at + part * (1.0 / 3.0));
    half4 green = content.eval(at);
    half4 cyan = content.eval(at - part * (1.0 / 3.0));
    half4 blue = content.eval(at - part * (2.0 / 3.0));
    half4 purple = content.eval(at - part);
    return half4(
        (red.r + orange.r + yellow.r) / 3.5 + purple.r / 7.0,
        orange.g / 7.0 + (yellow.g + green.g + cyan.g) / 3.5,
        (cyan.b + blue.b + purple.b) / 3.0,
        (red.a + orange.a + yellow.a + green.a + cyan.a + blue.a + purple.a) / 7.0);
}"""
