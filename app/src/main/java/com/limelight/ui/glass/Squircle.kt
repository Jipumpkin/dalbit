// The curve of all corners. It is that of Kyant0/shapes (Apache License 2.0, https://github.com/Kyant0/Shapes), which the Compose
// screens draw their shapes with: views get its outline as a path, and shaders a curve that is fitted to it.
package com.limelight.ui.glass

import android.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle

/** In which a dp is a pixel. */
private val OnePixel = Density(1f)

/** A rectangle with continuous corners, in pixels. [radius] < 0 makes a capsule, whose ends are continuous too; as wide as high it is a circle. */
internal fun squircle(path: Path, left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    path.reset()
    val w = right - left
    val h = bottom - top
    if (w <= 0f || h <= 0f) return
    val r = minOf(w, h) / 2f
    val shape = RoundedRectangle((if (radius < 0f) r else minOf(radius, r)).dp)
    when (val outline = shape.createOutline(Size(w, h), LayoutDirection.Ltr, OnePixel)) {
        is Outline.Generic -> path.addPath(outline.path.asAndroidPath(), left, top)
        // A circle: the GPU knows it without a mask
        is Outline.Rounded -> path.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW)
        is Outline.Rectangle -> path.addRect(left, top, right, bottom, Path.Direction.CW)
    }
}

/**
 * The same corner for [SquircleShader], as a curve (x / [reachX])^[power] + (y / [reachY])^[power] = 1 around the inner end of both
 * reaches. It is within .0052 radii of the library's: a third of a pixel on a tablet (SquircleTest).
 *
 * The library lets a corner reach .667 radii further along a side than a round one, or as far as there is room up to the middle of
 * that side. So the corners of a capsule are long on one side only, and those of a circle are round.
 *
 * @param smooth less than 1 for a shape on its way from round corners (0) to these
 */
internal class SquircleCurve(width: Float, height: Float, radius: Float, smooth: Float = 1f) {
    /** No more than there is room for. */
    val r = minOf(radius, width / 2f, height / 2f).coerceAtLeast(0.01f)
    val reachX: Float
    val reachY: Float
    val power: Float

    init {
        val x = ((width / 2f - r) / r).coerceIn(0f, 1f) * smooth
        val y = ((height / 2f - r) / r).coerceIn(0f, 1f) * smooth
        // Fitted to the library's points for all x and y from 0 to 1 in steps of .1 (ui-prototype/squircle/fit-all.js)
        reachX = r * (1f + 0.23f * x + 0.11f * y - 0.01f * x * y)
        reachY = r * (1f + 0.23f * y + 0.11f * x - 0.01f * x * y)
        power = 2f + 0.42f * (x + y) - 0.04f * x * y
    }
}

/**
 * To put before the `main` of a shader. `outsideSquircle` is how many pixels a place is outside the edge (inside is below 0): `far` is
 * how far it is beyond the sides, `abs(p) - half the size` from the middle, and `curve` the reaches and the power of a [SquircleCurve].
 * It is right near the edge, for lines and for cutting; further in it is only about as deep.
 */
internal const val SquircleShader = """
float outsideSquircle(float2 far, float3 curve) {
    float2 q = far / curve.xy + 1.0;
    if (q.x <= 0.0 || q.y <= 0.0) return max(far.x, far.y);
    float f = pow(pow(q.x, curve.z) + pow(q.y, curve.z), 1.0 / curve.z);
    return (f - 1.0) / length(pow(q / f, float2(curve.z - 1.0)) / curve.xy);
}
"""
