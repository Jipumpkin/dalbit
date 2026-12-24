// After Kyant0/AndroidLiquidGlass, backdrop shadow/ShadowModifier, highlight/HighlightModifier and the shader of
// HighlightStyle.Default (Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass). Changes, for panels almost as
// large as a tablet's screen, where each of these was a picture larger than the panel and made anew on the way:
// - the shadow is kept as a small picture and drawn around the glass only, where Kyant cuts the glass out of it;
// - the rim of a squircle is drawn in its corners and along its sides, without a layer;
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
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.RoundedRectangularShape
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
internal fun rememberGlassShadow(shape: Shape, shade: () -> Float): GlassShadow {
    val picture = rememberGraphicsLayer()
    return remember(picture, shape, shade) { GlassShadow(picture, shape, shade) }
}

internal class GlassShadow(private val picture: GraphicsLayer, private val shape: Shape, private val shade: () -> Float) {
    private var made: Any? = null

    fun draw(scope: ContentDrawScope) = with(scope) {
        val radius = 30.dp.toPx()
        val down = 10.dp.toPx()
        // As in Kyant's layer: two radii of room, more than the blur reaches
        val out = ceil(radius * 2f / Small) * Small
        val state = Triple(size, density, layoutDirection)
        if (made != state) {
            made = state
            val r = shape.cornerRadius(size, layoutDirection, this) / Small
            // Android blurs by 0.577 radii and half a pixel
            val blur = ((radius * 0.577f + 0.5f) / Small - 0.5f) / 0.577f
            val paint = Paint().apply { if (blur > 0f) nativePaint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
            val area = IntSize(ceil((size.width + out * 2) / Small).toInt(), ceil((size.height + out * 2 + down) / Small).toInt())
            val w = size.width / Small
            val h = size.height / Small
            picture.compositingStrategy = CompositingStrategy.Offscreen
            picture.record(area) {
                drawContext.canvas.drawRoundRect(out / Small, (out + down) / Small, out / Small + w, (out + down) / Small + h, r, r, paint)
            }
        }
        picture.alpha = 0.30f * shade()

        val c = cornerSize(shape, size, layoutDirection, this)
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
        drawContent()
    }

    private companion object {
        const val Small = 8f
    }
}

private fun Shape.cornerRadius(size: Size, direction: LayoutDirection, density: Density): Float =
    (this as? RoundedRectangularShape)?.corners(size, direction, density)?.topLeft ?: (size.minDimension / 2f)

// ---- rim ----

/**
 * The light on the edge of a squircle, over its content. A [falloff] of 0 is Kyant's Highlight.Plain: no direction.
 * Kyant draws a blurred stroke and cuts its outer half off. Two bands, one wider than the other, look the same (0.98, 0.75, 0.26
 * in the first three pixels instead of 0.96, 0.72, 0.28) and are plain paths, whose masks are kept.
 */
internal class GlassRim(private val shape: RoundedRectangle, private val falloff: Float, private val strength: Float, private val angle: () -> Float) {
    private val paint = Paint().apply { blendMode = BlendMode.Plus }
    private var shader: RuntimeShader? = null
    private var made: Any? = null
    private var wide = emptyList<Path>()
    private var narrow = emptyList<Path>()

    fun draw(scope: ContentDrawScope) = with(scope) {
        drawContent()
        val width = ceil(0.5.dp.toPx())
        val sigma = 0.25.dp.toPx() * 0.577f + 0.5f
        val c = cornerSize(shape, size, layoutDirection, this)
        val state = Triple(size, density, layoutDirection)
        if (made != state) {
            made = state
            wide = corners(width + sigma, c)
            narrow = corners(width - sigma * 0.4f, c)
        }
        if (falloff != 0f && GlassSupport.shader) {
            val light = shader ?: RuntimeShader(RimShader).also { shader = it }
            light.setFloatUniform("size", size.width, size.height)
            light.setFloatUniform("angle", angle() * (PI / 180f).toFloat())
            light.setFloatUniform("falloff", falloff)
            paint.shader = light.asComposeShader()
        }
        val alpha = strength * if (falloff == 0f) 0.38f else 0.5f
        band(wide, width + sigma, c, alpha * 0.3f)
        band(narrow, width - sigma * 0.4f, c, alpha * 0.68f)
    }

    private fun DrawScope.band(corners: List<Path>, deep: Float, c: Float, alpha: Float) {
        paint.color = Color.White.copy(alpha = alpha)
        val w = size.width
        val h = size.height
        with(drawContext.canvas) {
            for (corner in corners) drawPath(corner, paint)
            if (w > c * 2) {
                drawRect(c, 0f, w - c, deep, paint)
                drawRect(c, h - deep, w - c, h, paint)
            }
            if (h > c * 2) {
                drawRect(0f, c, deep, h - c, paint)
                drawRect(w - deep, c, w, h - c, paint)
            }
        }
    }

    /** The band [deep] pixels wide in the four corners, where it is not straight. */
    private fun DrawScope.corners(deep: Float, c: Float): List<Path> {
        val first = SharedOutlines.band(shape, deep, size, layoutDirection, this)
        return listOf(
            first,
            first.moved(-1f, 1f, size.width, 0f),
            first.moved(1f, -1f, 0f, size.height),
            first.moved(-1f, -1f, size.width, size.height),
        )
    }

    private fun Path.moved(x: Float, y: Float, right: Float, down: Float): Path = Path().also {
        it.addPath(this)
        it.transform(Matrix().apply { translate(right, down); scale(x, y) })
    }
}

/** DefaultHighlightShaderString. The library never sees the radius of a shape here and takes half the shorter side, so that is what this has. */
private const val RimShader = """
uniform float2 size;
uniform float angle;
uniform float falloff;

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centered = coord - halfSize;
    float radius = min(halfSize.x, halfSize.y);
    float2 corner = abs(centered) - (halfSize - float2(radius));
    float2 grad;
    if (corner.x >= 0.0 || corner.y >= 0.0) {
        grad = sign(centered) * normalize(max(corner, 0.0));
    } else {
        float gradX = step(corner.y, corner.x);
        grad = sign(centered) * float2(gradX, 1.0 - gradX);
    }
    return half4(1.0) * pow(abs(dot(grad, float2(cos(angle), sin(angle)))), falloff);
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
    min(ceil(shape.cornerRadius(size, direction, density) * 1.7f), ceil(size.minDimension / 2f))

/**
 * The outlines of the last shapes drawn. The mask of a path is made once and used again as long as it is the same path: so rows
 * of one size share one, and an element that is composed anew needs none. Main thread only.
 */
internal object SharedOutlines {
    private data class Key(val shape: Shape, val size: Size, val direction: LayoutDirection, val density: Float)

    private val outlines = LruCache<Key, Outline>(48)
    private val paths = LruCache<Key, Path>(24)
    private val corners = LruCache<Pair<Key, Float>, Path>(48)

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
        corner(shape, 0f, size, direction, density) { square ->
            Path.combine(PathOperation.Difference, square, path(shape, size, direction, density))
        }

    /** What is inside the top left corner and less than [deep] pixels from its edge. */
    fun band(shape: RoundedRectangle, deep: Float, size: Size, direction: LayoutDirection, density: Density): Path =
        corner(shape, deep, size, direction, density) { square ->
            val inner = with(density) { shape.copy(cornerRadius = (shape.cornerRadius - deep.toDp()).coerceAtLeast(0.dp)) }
            val hole = Path().apply {
                addOutline(inner.createOutline(Size(size.width - deep * 2, size.height - deep * 2), direction, density))
                translate(Offset(deep, deep))
            }
            Path.combine(
                PathOperation.Difference,
                Path.combine(PathOperation.Intersect, square, path(shape, size, direction, density)), hole,
            )
        }

    private inline fun corner(
        shape: Shape, deep: Float, size: Size, direction: LayoutDirection, density: Density, make: (square: Path) -> Path,
    ): Path {
        val c = cornerSize(shape, size, direction, density)
        // The same for every surface with room for its corners
        val key = Key(shape, if (c * 2 < size.minDimension - 1f) Size.Zero else size, direction, density.density) to deep
        return corners[key] ?: make(Path().apply { addRect(Rect(Offset.Zero, Size(c, c))) }).also { corners.put(key, it) }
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
