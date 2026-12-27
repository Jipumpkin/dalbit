// No reference: Kyant's glass has none. The pattern is the ordered dithering that Skia's GPU code has (DitherUtils.cpp): 8x8 pixels, at most
// half a step up or down. The glass of the quick menu gets it from Skia (DockShade).
package com.limelight.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader

/**
 * Blur is so even that a step of one in 255 is a band as wide as a finger, and it blurs away the grain of what is behind it. Glass that is a
 * [com.kyant.backdrop.effects.runtimeShaderEffect] adds this to its colour. It stands still, and stays with the glass as that moves.
 */
internal const val GrainShader = """
float grainOf(float2 a) { a = floor(a); return fract(a.x * 0.5 + a.y * a.y * 0.75); }
float grain(float2 at) { return (grainOf(at) + grainOf(at * 0.5) * 0.25 + grainOf(at * 0.25) * 0.0625 - 0.4921875) / 255.0; }
"""

/** Paints [color] over all of it, with grain. Skia leaves that out for a paint that is one colour, but not for a shader. */
internal fun DrawScope.drawGrained(color: Color) {
    if (!GlassSupport.shader || color.alpha <= 0f || color.alpha >= 1f) return drawRect(color)
    even.setFloatUniform("ink", color.red * color.alpha, color.green * color.alpha, color.blue * color.alpha, color.alpha)
    paint.shader = even.asComposeShader()
    drawContext.canvas.drawRect(0f, 0f, size.width, size.height, paint)
}

/** Drawing is for the main thread only. Compose's paints ask for dithering. */
private val paint by lazy(LazyThreadSafetyMode.NONE) { Paint() }
private val even by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader("uniform float4 ink; half4 main(float2 at) { return half4(ink); }") }
