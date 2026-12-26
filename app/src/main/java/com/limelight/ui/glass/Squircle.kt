// The curve of all corners. It is that of Kyant0/shapes (Apache License 2.0, https://github.com/Kyant0/Shapes), which the Compose
// screens draw their shapes with: views get its outline as a path, and shaders a curve that is fitted to it.
package com.limelight.ui.glass

import android.graphics.Canvas
import android.graphics.Outline as ViewOutline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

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

/** The outline of [squircle] for what is drawn again and again: it is made anew only when it is to be another one. */
internal class SquirclePath {
    private val path = Path()
    private val at = RectF()
    private var radius = Float.NaN

    fun of(left: Float, top: Float, right: Float, bottom: Float, radius: Float): Path {
        if (this.radius != radius || at.left != left || at.top != top || at.right != right || at.bottom != bottom) {
            at.set(left, top, right, bottom)
            this.radius = radius
            squircle(path, left, top, right, bottom, radius)
        }
        return path
    }
}

/**
 * For the shadow of a view and, from Android 13 on, for cutting what is in it. Before that a view cuts along round corners at most: it
 * has to do that itself. [path] is the caller's, to be kept.
 */
internal fun ViewOutline.squircle(path: SquirclePath, at: Rect, radius: Float) {
    if (at.isEmpty) return setEmpty()
    val r = minOf(at.width(), at.height()) / 2f
    // The GPU knows a circle without a mask
    if (at.width() == at.height() && (radius < 0f || radius >= r)) return setOval(at)
    val line = path.of(at.left.toFloat(), at.top.toFloat(), at.right.toFloat(), at.bottom.toFloat(), radius)
    @Suppress("DEPRECATION")
    when {
        Build.VERSION.SDK_INT >= 30 -> setPath(line)
        // Whether it is one can be a matter of rounding
        line.isConvex -> setConvexPath(line)
        else -> setRoundRect(at, if (radius < 0f) r else minOf(radius, r))
    }
}

/**
 * The same corner for [SquircleShader], as a curve (x / [reachX])^[power] + (y / [reachY])^[power] = 1 around the inner end of both
 * reaches. It is within .0052 radii of the library's: a third of a pixel on a tablet (SquircleTest).
 *
 * The library lets a corner reach .667 radii further along a side than a round one, or as far as there is room up to the middle of
 * that side. So the corners of a capsule are long on one side only, and those of a circle are round.
 */
internal class SquircleCurve(width: Float, height: Float, radius: Float) {
    /** No more than there is room for. */
    val r = minOf(radius, width / 2f, height / 2f).coerceAtLeast(0.01f)
    /** How much of the way that a corner can reach further than a round one it does: along the top, and down the side. */
    val roomX = ((width / 2f - r) / r).coerceIn(0f, 1f)
    val roomY = ((height / 2f - r) / r).coerceIn(0f, 1f)
    val reachX: Float
    val reachY: Float
    val power: Float

    init {
        // Fitted to the library's points for all rooms from 0 to 1 in steps of .1 (ui-prototype/squircle/fit-all.js)
        reachX = r * (1f + 0.23f * roomX + 0.11f * roomY - 0.01f * roomX * roomY)
        reachY = r * (1f + 0.23f * roomY + 0.11f * roomX - 0.01f * roomX * roomY)
        power = 2f + 0.42f * (roomX + roomY) - 0.04f * roomX * roomY
    }

    /**
     * Adds the outline of a rectangle with these corners, as a line of short pieces. For a shape that changes on every frame; else there is
     * [squircle].
     */
    fun outline(path: Path, left: Float, top: Float, right: Float, bottom: Float) {
        points()
        // Clockwise from the left side
        path.moveTo(left, top + down[0])
        for (i in 1..STEPS) path.lineTo(left + along[i], top + down[i])
        for (i in STEPS downTo 0) path.lineTo(right - along[i], top + down[i])
        for (i in 0..STEPS) path.lineTo(right - along[i], bottom - down[i])
        for (i in STEPS downTo 0) path.lineTo(left + along[i], bottom - down[i])
        path.close()
    }

    /**
     * Goes on with a line that comes to the corner [x], [y] along [inX], [inY] and leaves it along [outX], [outY], each a step along one
     * of the sides. It may turn either way: for shapes that are not a rectangle.
     */
    fun corner(path: Path, x: Float, y: Float, inX: Float, inY: Float, outX: Float, outY: Float) {
        points()
        for (i in 0..STEPS) {
            // They go from the upright side to the level one
            val at = if (inX == 0f) i else STEPS - i
            val toX = x + (outX - inX) * along[at]
            val toY = y + (outY - inY) * down[at]
            if (path.isEmpty) path.moveTo(toX, toY) else path.lineTo(toX, toY)
        }
    }

    fun points() {
        for (i in 0..STEPS) {
            val at = Math.PI / 2 * i / STEPS
            along[i] = reachX * (1f - cos(at).coerceAtLeast(0.0).pow(2.0 / power).toFloat())
            down[i] = reachY * (1f - sin(at).pow(2.0 / power).toFloat())
        }
    }

    /** What `outsideSquircle` of [SquircleShader] is. */
    fun outside(farX: Float, farY: Float): Float {
        val x = farX / reachX + 1f
        val y = farY / reachY + 1f
        if (x <= 0f || y <= 0f) return maxOf(farX, farY)
        val f = (x.pow(power) + y.pow(power)).pow(1f / power)
        return (f - 1f) / hypot((x / f).pow(power - 1f) / reachX, (y / f).pow(power - 1f) / reachY)
    }

    /**
     * Half of the outline of a capsule with this curve, from the middle of its left end over the top to where [until] says that it is
     * enough. In pixels from the middle of its right round end, up is above 0. [long]: how much longer than round it is.
     */
    inline fun over(long: Float, put: (x: Float, y: Float) -> Unit, until: (x: Float, y: Float) -> Boolean) {
        points()
        // The corners reach a little past the middle of the ends
        for (i in 0..STEPS) put(along[i] - r - long, (r - down[i]).coerceAtLeast(0f))
        // Points along the straight piece, too: it may be bent afterwards
        val from = reachX - r - long
        for (i in 1 until 12) put(from + (r - reachX - from) * i / 12, r)
        for (i in STEPS downTo 0) {
            val x = r - along[i]
            val y = (r - down[i]).coerceAtLeast(0f)
            if (until(x, y)) return
            put(x, y)
        }
    }

    /** How far inside a round end the outline of a capsule is, in the direction [x], [y] (together 1) from the middle of that end. */
    fun inside(x: Float, y: Float): Float {
        var at = r
        repeat(3) { at -= outside(x * at - r, y * at - r) }
        return r - at
    }

    companion object {
        const val STEPS = 24
        /** Drawing is for the main thread only. */
        val along = FloatArray(STEPS + 1)
        val down = FloatArray(STEPS + 1)
    }
}

/**
 * Draws a rectangle with continuous corners that may be another one on every frame. As one path that would be a mask of its whole size
 * each time; so only its corners are paths, and the rest is rectangles.
 */
internal class SquirclePieces {
    private val one = Path()
    private val corners = Array(4) { Path() }
    private val at = RectF()
    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    /** What [draw] is to draw. */
    fun shape(left: Float, top: Float, right: Float, bottom: Float, radius: Float): SquirclePieces {
        at.set(left, top, right, bottom)
        val curve = SquircleCurve(right - left, bottom - top, radius)
        // Four corners with little between them, in the place of each. The canvas is not moved, as what a paint shows would be too
        val w = minOf(right - left, 2 * curve.reachX + 2 * MORE)
        val h = minOf(bottom - top, 2 * curve.reachY + 2 * MORE)
        one.rewind()
        curve.outline(one, 0f, 0f, w, h)
        for (i in 0..3) one.offset(if (i % 2 == 0) left else right - w, if (i < 2) top else bottom - h, corners[i])
        x1 = left + w / 2
        x2 = right - w / 2
        y1 = top + h / 2
        y2 = bottom - h / 2
        return this
    }

    fun draw(canvas: Canvas, paint: Paint) {
        val m = 1f + if (paint.style == Paint.Style.FILL) 0f else paint.strokeWidth / 2
        val l = at.left - m
        val t = at.top - m
        val r = at.right + m
        val b = at.bottom + m
        // Cuts without soft edges: every pixel is in one of them
        for (i in 0..3) cut(canvas, if (i % 2 == 0) l else x2, if (i < 2) t else y2, if (i % 2 == 0) x1 else r, if (i < 2) y1 else b) {
            canvas.drawPath(corners[i], paint)
        }
        cut(canvas, x1, t, x2, b) { canvas.drawRect(at, paint) }
        cut(canvas, l, y1, x1, y2) { canvas.drawRect(at, paint) }
        cut(canvas, x2, y1, r, y2) { canvas.drawRect(at, paint) }
    }

    private inline fun cut(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, draw: () -> Unit) {
        if (r <= l || b <= t) return
        val saved = canvas.save()
        if (canvas.clipRect(l, t, r, b)) draw()
        canvas.restoreToCount(saved)
    }

    private companion object {
        const val MORE = 2f
    }
}

/**
 * To put before the `main` of a shader. `edgeOfSquircle` is the way out of the shape (x and y) and how many pixels a place is outside the
 * edge (z, inside is below 0): `far` is how far it is beyond the sides, `abs(p) - half the size` from the middle, and `curve` the reaches
 * and the power of a [SquircleCurve]. The way out is for the lower right quarter, as `far` is. It is right near the edge, for lines and for
 * cutting; further in it is only about as deep. `outsideSquircle` is only the pixels.
 */
internal const val SquircleShader = """
float3 edgeOfSquircle(float2 far, float3 curve) {
    float2 q = far / curve.xy + 1.0;
    if (q.x <= 0.0 || q.y <= 0.0) return far.x > far.y ? float3(1.0, 0.0, far.x) : float3(0.0, 1.0, far.y);
    float f = pow(pow(q.x, curve.z) + pow(q.y, curve.z), 1.0 / curve.z);
    float2 way = pow(q / f, float2(curve.z - 1.0)) / curve.xy;
    float l = length(way);
    return float3(way / l, (f - 1.0) / l);
}

float outsideSquircle(float2 far, float3 curve) { return edgeOfSquircle(far, curve).z; }
"""
