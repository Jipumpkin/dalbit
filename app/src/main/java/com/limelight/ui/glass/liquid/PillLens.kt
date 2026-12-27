// After Kyant0/AndroidLiquidGlass, backdrop drawBackdrop with shadow/ShadowModifier, shadow/InnerShadowModifier,
// highlight/HighlightModifier and the shaders of HighlightStyle (Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass).
// Changes: only for a capsule whose ends are continuous. Its outline is a path, and the library blurs that anew for its light, its
// shadow and its inner shadow on every frame on which the capsule has another width: the longest gap between two frames of a
// CapsuleBar was half as long again (TB390FU, 2026-12-27). Here a shader knows the outline, and there is no path at all.
package com.limelight.ui.glass.liquid

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.drawBackdrop
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.SquircleShader
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/** The light on a [pillLens] that is held, and its shadows. [ambient]: the library's Highlight.Ambient, else its Default. */
internal class PillLight(
    private val ambient: Boolean, private val wide: Dp, private val shadow: Dp, private val shade: Float, private val fades: Boolean, private val inner: Dp,
) {
    private val paint = Paint()

    /**
     * The library's shadow, but worked out in the shader. Android draws the blur of a rectangle with round corners from nine pieces, and
     * goes wrong where no straight side is left between two of them: the shadow of one end ran down in a strip.
     */
    fun under(scope: DrawScope, held: Float) = with(scope) {
        if (size.minDimension < 1f || fades && held <= 0f) return@with
        val curve = SquircleCurve(size.width, size.height, size.minDimension / 2f)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        val radius = shadow.toPx()
        val down = radius / 6f
        // Android blurs by 0.577 radii and half a pixel
        shader.setFloatUniform("part", SHADOW, down, radius * 0.577f + 0.5f, shade * if (fades) held else 1f)
        paint.shader = shader.asComposeShader()
        paint.blendMode = BlendMode.SrcOver
        val canvas = drawContext.canvas
        val w = size.width
        val h = size.height
        val out = ceil(radius * 2f)
        val end = min(ceil(curve.reachX), w / 2f)
        // Not under the middle of the lens, where there is none of it
        val edge = min(4f, h / 2f)
        canvas.drawRect(-out, -out, w + out, 0f, paint)
        canvas.drawRect(-out, h, w + out, h + out + down, paint)
        canvas.drawRect(-out, 0f, end, h, paint)
        canvas.drawRect(w - end, 0f, w + out, h, paint)
        canvas.drawRect(end, 0f, w - end, edge, paint)
        canvas.drawRect(end, h - edge, w - end, h, paint)
    }

    /** In the layer of the lens, over all that is in it: the light on its edge, the shadow inside, and nothing left outside its outline. */
    fun over(scope: DrawScope, held: Float) = with(scope) {
        if (size.minDimension < 1f) return@with
        val curve = SquircleCurve(size.width, size.height, size.minDimension / 2f)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        /** Only there: this shader is a good part of what the lens costs. [above], [below]: how far in from the long sides there is something to do. */
        fun part(what: Float, a: Float, b: Float, c: Float, blend: BlendMode, above: Float, below: Float) {
            shader.setFloatUniform("part", what, a, b, c)
            paint.shader = shader.asComposeShader()
            paint.blendMode = blend
            val canvas = drawContext.canvas
            val w = size.width
            val h = size.height
            val end = min(ceil(curve.reachX), w / 2f)
            canvas.drawRect(0f, 0f, end, h, paint)
            canvas.drawRect(w - end, 0f, w, h, paint)
            if (above > 0f) canvas.drawRect(end, 0f, w - end, min(ceil(above), h), paint)
            if (below > 0f) canvas.drawRect(end, floor(h - below), w - end, h, paint)
        }
        if (held > 0f) {
            // Android blurs by 0.577 radii and half a pixel
            fun blur(radius: Float) = radius * 0.577f + 0.5f
            val line = wide.toPx()
            val soft = blur(line / 2f)
            val deep = ceil(line) + 3f * soft
            part(if (ambient) AMBIENT else LIGHT, ceil(line), soft, held, if (ambient) BlendMode.SrcOver else BlendMode.Plus, deep, deep)
            val radius = (inner * held).toPx()
            part(INNER, radius, blur(radius), held, BlendMode.SrcOver, radius + 3f * blur(radius), 0f)
        }
        part(CUT, 0f, 1f, 0f, BlendMode.DstOut, 0f, 0f)
    }

    companion object {
        private const val CUT = 0f
        private const val LIGHT = 1f
        private const val AMBIENT = 2f
        private const val INNER = 3f
        internal const val SHADOW = 4f

        /** On a thing of a [com.limelight.ui.glass.CapsuleBar]: `Highlight.Default`, `Shadow()` and `InnerShadow(8.dp)`, all as far as it is held. */
        fun mark() = PillLight(ambient = false, wide = 0.5.dp, shadow = 24.dp, shade = 0.1f, fades = true, inner = 8.dp)

        /** On the knob of a switch or a slider: a finer `Highlight.Ambient`, `Shadow(4.dp)` at all times, and `InnerShadow(4.dp)`. */
        fun knob() = PillLight(ambient = true, wide = (0.5f / 1.5f).dp, shadow = 4.dp, shade = 0.05f, fades = false, inner = 4.dp)
    }
}

/**
 * [Modifier.drawBackdrop] for a capsule of clear glass that swells and may get another width while it is [held] (0 to 1).
 * [move] scales and moves it with what it shows.
 */
@Composable
internal fun Modifier.pillLens(
    backdrop: Backdrop, light: PillLight, held: () -> Float, effects: BackdropEffectScope.() -> Unit, move: GraphicsLayerScope.() -> Unit,
    surface: DrawScope.() -> Unit,
): Modifier {
    return this
        .graphicsLayer(move)
        .drawWithContent { light.under(this, held()); drawContent() }
        .drawBackdrop(
            backdrop = remember(backdrop, move) { Moved(backdrop, move) },
            shape = { Ends },
            effects = effects,
            highlight = null,
            shadow = null,
            onDrawSurface = surface,
            onDrawFront = { light.over(this, held()) },
        )
}

private val Ends = Uncut(CornerSize(50))

/** One for all lenses: a list has many switches. A drawing keeps the values it was recorded with. */
private val shader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(PillShader) }

/** What [PillLight] draws. `part`: which of it; then how wide or how far down, how soft, and how much. */
internal const val PillShader = SquircleShader + """
uniform float2 size;
uniform float3 curve;
uniform float4 part;

/** How much of a blurred edge there is this deep inside it. */
float soft(float deep) { return 1.0 / (1.0 + exp(-1.7 * deep / part.z)); }

/** The normal distribution summed up to here, 0 in its middle and 0.5 at its end. */
float upTo(float x) {
    float a = abs(x) * 0.70711;
    float q = 1.0 + (0.278393 + (0.230389 + 0.078108 * a * a) * a) * a;
    q *= q;
    return sign(x) * (0.5 - 0.5 / (q * q));
}

/** How dark a capsule with round ends is at p once it is blurred by `wide`: row by row, and each row exactly. */
float blurred(float2 p, float wide) {
    float r = size.y * 0.5;
    float from = max(-r, p.y - 3.0 * wide);
    float step = (min(r, p.y + 3.0 * wide) - from) / 6.0;
    if (step <= 0.0) return 0.0;
    float sum = 0.0;
    for (int i = 0; i < 6; i++) {
        float y = from + step * (float(i) + 0.5);
        float x = size.x * 0.5 - r + sqrt(max(r * r - y * y, 0.0));
        float d = (y - p.y) / wide;
        sum += (upTo((p.x + x) / wide) - upTo((p.x - x) / wide)) * exp(-0.5 * d * d);
    }
    return sum * step * 0.39894 / wide;
}

half4 main(float2 at) {
    float2 p = at - size * 0.5;
    float3 edge = edgeOfSquircle(abs(p) - size * 0.5, curve);
    // Up to two pixels under the lens: nothing may shine through between the two
    if (part.x > 3.5) return half4(0.0, 0.0, 0.0, blurred(p - float2(0.0, part.y), part.z) * part.w * clamp(edge.z + 2.5, 0.0, 1.0));
    if (part.x < 0.5) return half4(0.0, 0.0, 0.0, clamp(edge.z + 0.5, 0.0, 1.0));
    if (part.x < 2.5) {
        // Brightest towards 45 degrees and away from there
        float d = dot(edge.xy * sign(p), float2(0.70711));
        float line = soft(part.y + min(edge.z, 0.0)) * part.w * abs(d);
        if (part.x < 1.5) return half4(half3(0.5 * line), 0.5 * line);
        return half4(half3(step(0.0, d)), 1.0) * (0.38 * line);
    }
    float shifted = outsideSquircle(abs(p - float2(0.0, part.y)) - size * 0.5, curve);
    return half4(0.0, 0.0, 0.0, 0.15 * part.w * max(soft(-edge.z) - soft(-shifted), 0.0));
}"""
