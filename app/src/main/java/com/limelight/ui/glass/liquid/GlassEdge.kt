// After Kyant0/AndroidLiquidGlass, backdrop shadow/ShadowModifier, highlight/HighlightModifier and the shader of
// HighlightStyle.Default (Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass). Changes, for panels almost as
// large as a tablet's screen, where each of these was a picture larger than the panel and made anew on the way:
// - the shadow is kept as a small picture and drawn around the glass only, where Kyant cuts the glass out of it;
// - the rim is drawn without a layer, for a squircle in its corners and along its sides. It looks as Apple's did in 2026
//   (user, 2026-12-24; prototype ui-prototype/rim): a thin line without a glow, as bright on the far side, and a dark one around it;
// - the layer of a squircle is cut as a rectangle and its corners are taken away: cutting it along the squircle needs a mask
//   of its whole size for every frame it is drawn in.
// Measured on a TB390FU, 2026-12-24.
package com.limelight.ui.glass.liquid

import android.graphics.BlurMaskFilter
import android.util.LruCache
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.RoundedRectangularShape
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min

/** This shape if its outline is a path, for which the GPU needs a mask. Capsules and plain round corners need none. */
internal val Shape.squircle: RoundedRectangle? get() = (this as? RoundedRectangle)?.takeIf { it.style == RoundedCornerStyle.Continuous }

// ---- shadow ----

/**
 * The shadow around a glass surface of [shape]. A picture of it is kept, an eighth of its size: it is all blur, and nobody
 * can tell. It is drawn beside the glass and under its corners only. Under all of it, it would show through while the surface
 * fades, and filling a panel with it takes a good part of a frame.
 */
@Composable
internal fun rememberGlassShadow(shape: Shape, shade: () -> Float, lined: Boolean = true): GlassShadow {
    val picture = rememberGraphicsLayer()
    return remember(picture, shape, shade) { GlassShadow(picture, shape, shade, lined) }
}

/** @param lined with the dark line around the glass */
internal class GlassShadow(
    private val picture: GraphicsLayer, private val shape: Shape, private val shade: () -> Float, private val lined: Boolean,
) {
    private var made: Any? = null
    private val line = EdgeLine(shape)
    private val dark = Paint()

    fun draw(scope: ContentDrawScope) = with(scope) {
        under(this)
        drawContent()
    }

    /** @param r of the corners, for a surface that changes them on its way */
    fun under(scope: DrawScope, r: Float = shape.cornerRadius(scope.size, scope.layoutDirection, scope)) = with(scope) {
        val radius = 30.dp.toPx()
        val down = 10.dp.toPx()
        // As in Kyant's layer: two radii of room, more than the blur reaches
        val out = ceil(radius * 2f / Small) * Small
        val state = Triple(size, density, r)
        if (made != state) {
            made = state
            val round = r / Small
            // Android blurs by 0.577 radii and half a pixel
            val blur = ((radius * 0.577f + 0.5f) / Small - 0.5f) / 0.577f
            val paint = Paint().apply { if (blur > 0f) nativePaint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
            val area = IntSize(ceil((size.width + out * 2) / Small).toInt(), ceil((size.height + out * 2 + down) / Small).toInt())
            val w = size.width / Small
            val h = size.height / Small
            picture.compositingStrategy = CompositingStrategy.Offscreen
            picture.record(area) {
                drawContext.canvas.drawRoundRect(out / Small, (out + down) / Small, out / Small + w, (out + down) / Small + h, round, round, paint)
            }
        }
        picture.alpha = 0.30f * shade()

        val c = cornerSize(r, size)
        val w = size.width
        val h = size.height
        fun piece(left: Float, top: Float, right: Float, bottom: Float) {
            if (right > left && bottom > top) clipRect(left, top, right, bottom) {
                translate(-out, -out) { scale(Small, Small, Offset.Zero) { drawLayer(picture) } }
            }
        }
        val right = maxOf(c, w - c)
        val low = maxOf(c, h - c)
        piece(-out, -out, w + out, 0f)
        piece(-out, h, w + out, h + out + down)
        piece(-out, 0f, 0f, h)
        piece(w, 0f, w + out, h)
        piece(0f, 0f, c, c)
        piece(right, 0f, w, c)
        piece(0f, low, c, h)
        piece(right, low, w, h)
        // Under the glass by a pixel: nothing of what is behind may shine through between the two
        if (lined) {
            dark.color = Color.Black.copy(alpha = RimLook.Dark * shade())
            with(line) { draw(-RimLook.DarkWide.toPx(), 1f, dark) }
        }
    }

    private companion object {
        const val Small = 8f
    }
}

private fun Shape.cornerRadius(size: Size, direction: LayoutDirection, density: Density): Float =
    (this as? RoundedRectangularShape)?.corners(size, direction, density)?.topLeft ?: (size.minDimension / 2f)

// ---- rim ----

/** The edge of all glass (prototype `rim`, "애플 2026"). [com.limelight.ui.glass.dropGlass] draws it too, in a shader of its own. */
internal object RimLook {
    /** The light line, and what is left of it further in. Added to what is under them. */
    private const val Light = 0.45f
    /** Where a shader makes it as bright as it should be at each place, .6 of it all around for more contrast ([GlassLook.bold]). */
    val light: Float get() = lerp(Light, 1.5f, GlassLook.bold)
    /** Without one. */
    val flatLight: Float get() = lerp(Light, 0.9f, GlassLook.bold)
    const val Inner = 0.025f
    val InnerWide = 1.4.dp
    /** The line around the glass. The shadow is there as well, and makes 42% of it. */
    const val Dark = 0.32f
    val DarkWide = 0.525.dp

    /** At least a pixel, and a little more the finer the screen is. */
    fun lightWide(density: Density) = with(density) { 0.8f + 0.225.dp.toPx() + 1.2.dp.toPx() * GlassLook.bold }
}

/** The light on the edge of glass, over its content. It is brightest towards [angle] and on the far side. [strength]: 1 is all of it. */
internal class GlassRim(private val shape: Shape, private val strength: Float, private val angle: () -> Float) {
    private val paint = Paint().apply { blendMode = BlendMode.Plus }
    private val line = EdgeLine(shape)
    private val inner = EdgeLine(shape)
    private var shader: RuntimeShader? = null

    fun draw(scope: ContentDrawScope) = with(scope) {
        drawContent()
        if (GlassSupport.shader) {
            val light = shader ?: RuntimeShader(RimShader).also { shader = it }
            light.setFloatUniform("size", size.width, size.height)
            light.setFloatUniform("radius", min(shape.cornerRadius(size, layoutDirection, this), size.minDimension / 2f))
            light.setFloatUniform("angle", angle() * (PI / 180f).toFloat())
            light.setFloatUniform("even", GlassLook.bold)
            paint.shader = light.asComposeShader()
        }
        val strength = lerp(strength, 1f, GlassLook.bold)
        paint.color = Color.White.copy(alpha = strength * RimLook.Inner)
        with(inner) { draw(0f, RimLook.InnerWide.toPx(), paint) }
        // With a shader its colour is multiplied with this, which can be no more than 1: at .6 that is not enough
        paint.color = Color.White.copy(alpha = strength * RimLook.flatLight)
        with(line) { draw(0f, RimLook.lightWide(scope), paint) }
    }
}

/**
 * A line along the edge of [shape], without a layer. Round corners are a stroke, which the GPU knows; the corners of a squircle
 * are paths, whose masks are kept, and its sides are rectangles.
 */
private class EdgeLine(private val shape: Shape) {
    private var made: Any? = null
    private var corners = emptyList<Path>()

    /** From [from] to [to] pixels inside the edge. Below 0 is outside. */
    fun DrawScope.draw(from: Float, to: Float, paint: Paint) {
        val w = size.width
        val h = size.height
        val squircle = shape.squircle
        val canvas = drawContext.canvas
        if (squircle == null) {
            val middle = (from + to) / 2f
            val r = (shape.cornerRadius(size, layoutDirection, this) - middle).coerceAtLeast(0f)
            paint.style = PaintingStyle.Stroke
            paint.strokeWidth = to - from
            canvas.drawRoundRect(middle, middle, w - middle, h - middle, r, r, paint)
            return
        }
        val state = listOf(size, density, layoutDirection, to)
        if (made != state) {
            made = state
            val first = SharedOutlines.band(squircle, from, to, size, layoutDirection, this)
            corners = listOf(first, first.moved(-1f, 1f, w, 0f), first.moved(1f, -1f, 0f, h), first.moved(-1f, -1f, w, h))
        }
        for (corner in corners) canvas.drawPath(corner, paint)
        val c = cornerSize(shape, size, layoutDirection, this)
        if (w > c * 2) {
            canvas.drawRect(c, from, w - c, to, paint)
            canvas.drawRect(c, h - to, w - c, h - from, paint)
        }
        if (h > c * 2) {
            canvas.drawRect(from, c, to, h - c, paint)
            canvas.drawRect(w - to, c, w - from, h - c, paint)
        }
    }

    private fun Path.moved(x: Float, y: Float, right: Float, down: Float): Path = Path().also {
        it.addPath(this)
        it.transform(Matrix().apply { translate(right, down); scale(x, y) })
    }
}

/** After DefaultHighlightShaderString, with the shape's own radius and some light left where the edge runs along with it. */
private const val RimShader = """
uniform float2 size;
uniform float radius;
uniform float angle;
uniform float even;

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centered = coord - halfSize;
    float2 corner = abs(centered) - (halfSize - float2(radius));
    float2 grad;
    if (corner.x >= 0.0 || corner.y >= 0.0) {
        grad = sign(centered) * normalize(max(corner, 0.0));
    } else {
        float gradX = step(corner.y, corner.x);
        grad = sign(centered) * float2(gradX, 1.0 - gradX);
    }
    return half4(mix(0.05 + 0.95 * pow(abs(dot(grad, float2(cos(angle), sin(angle)))), 1.5), 1.0, even));
}"""

// ---- corners ----

/** For the layer of a squircle: it is cut as a rectangle, and the lens still knows the corners. [takeCorners] does the rest. */
internal class Uncut(radius: CornerSize) : CornerBasedShape(radius, radius, radius, radius) {
    override fun createOutline(
        size: Size, topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float, layoutDirection: LayoutDirection,
    ): Outline = Outline.Rectangle(size.toRect())

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize) = Uncut(topStart)
}

/** Takes away what is outside the corners of [shape]. Only in a layer of its own: it leaves nothing there. */
internal fun DrawScope.takeCorners(shape: Shape) {
    if (size.minDimension < 1f) return
    val path = SharedOutlines.corner(shape, size, layoutDirection, this)
    for (x in floatArrayOf(1f, -1f)) for (y in floatArrayOf(1f, -1f)) {
        scale(x, y) { drawPath(path, Color.Black, blendMode = BlendMode.Clear) }
    }
}

/** How far along the sides the curve of a corner reaches, with some to spare (it is 1.53 radii for a squircle). In whole pixels. */
private fun cornerSize(shape: Shape, size: Size, direction: LayoutDirection, density: Density): Float =
    cornerSize(shape.cornerRadius(size, direction, density), size)

private fun cornerSize(radius: Float, size: Size): Float = min(ceil(radius * 1.7f), ceil(size.minDimension / 2f))

/**
 * The outlines of the last shapes drawn. The mask of a path is made once and used again as long as it is the same path: so rows
 * of one size share one, and an element that is composed anew needs none. Main thread only.
 */
internal object SharedOutlines {
    private data class Key(val shape: Shape, val size: Size, val direction: LayoutDirection, val density: Float)

    private val outlines = LruCache<Key, Outline>(48)
    private val paths = LruCache<Key, Path>(24)
    private val corners = LruCache<Pair<Key, Pair<Float, Float>>, Path>(64)

    fun of(shape: Shape, size: Size, direction: LayoutDirection, density: Density): Outline {
        val key = Key(shape, size, direction, density.density)
        return outlines[key] ?: shape.createOutline(size, direction, density).also { outlines.put(key, it) }
    }

    fun path(shape: Shape, size: Size, direction: LayoutDirection, density: Density): Path {
        val outline = of(shape, size, direction, density)
        if (outline is Outline.Generic) return outline.path
        val key = Key(shape, size, direction, density.density)
        return paths[key] ?: Path().apply { addOutline(outline) }.also { paths.put(key, it) }
    }

    /** What is outside the top left corner. */
    fun corner(shape: Shape, size: Size, direction: LayoutDirection, density: Density): Path =
        corner(shape, 0f to 0f, size, direction, density) { square ->
            Path.combine(PathOperation.Difference, square, path(shape, size, direction, density))
        }

    /** What is between [from] and [to] pixels inside the edge, in the top left corner. */
    fun band(shape: RoundedRectangle, from: Float, to: Float, size: Size, direction: LayoutDirection, density: Density): Path =
        corner(shape, from to to, size, direction, density) { square ->
            val outer = if (from == 0f) path(shape, size, direction, density) else inside(shape, from, size, direction, density)
            Path.combine(
                PathOperation.Difference, Path.combine(PathOperation.Intersect, square, outer), inside(shape, to, size, direction, density),
            )
        }

    private fun inside(shape: RoundedRectangle, deep: Float, size: Size, direction: LayoutDirection, density: Density): Path {
        val smaller = with(density) { shape.copy(cornerRadius = (shape.cornerRadius - deep.toDp()).coerceAtLeast(0.dp)) }
        return Path().apply {
            addOutline(smaller.createOutline(Size(size.width - deep * 2, size.height - deep * 2), direction, density))
            translate(Offset(deep, deep))
        }
    }

    private inline fun corner(
        shape: Shape, band: Pair<Float, Float>, size: Size, direction: LayoutDirection, density: Density, make: (square: Path) -> Path,
    ): Path {
        val c = cornerSize(shape, size, direction, density)
        // The same for every surface with room for its corners
        val key = Key(shape, if (c * 2 < size.minDimension - 1f) Size.Zero else size, direction, density.density) to band
        val start = min(band.first, 0f)
        return corners[key] ?: make(Path().apply { addRect(Rect(Offset(start, start), Offset(c, c))) }).also { corners.put(key, it) }
    }
}

/** [shape] with its outlines from [SharedOutlines]: for the rows and cards of a list. */
internal data class Shared(private val shape: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        SharedOutlines.of(shape, size, layoutDirection, density)
}

/** [behind] for a surface that is moved by a [block] of its own rather than by the library's, which would put the shadow outside it. */
internal class Moved(private val behind: Backdrop, private val block: GraphicsLayerScope.() -> Unit) : Backdrop {
    override val isCoordinatesDependent get() = behind.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) =
        with(behind) { drawBackdrop(density, coordinates, block) }
}
