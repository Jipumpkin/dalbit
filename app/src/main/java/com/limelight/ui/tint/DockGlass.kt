// The look is ui-prototype/2차/dock ("한 판 유리"), its rim and shadow are those of the buttons on the stream (DeckGlass).
package com.limelight.ui.tint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.limelight.binding.input.advance_setting.element.DeckGlass
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.SquircleCurve
import com.limelight.ui.glass.SquirclePieces
import com.limelight.ui.glass.SquircleShader
import com.limelight.ui.glass.mixed
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What a piece of the dock's glass is painted with. White words on it can be read over any picture: [dim] is how dark it makes that,
 * [clearDim] the same at the clearest ([GlassLook.dim]). [flat] is the tint that stands in for it while there is no picture.
 */
internal enum class DockLook(private val fill: Color, private val dim: Float, private val clearDim: Float, private val thinner: Float, private val flat: Int) {
    PLAIN(Color(20, 20, 23, 138), 0.30f, 0.45f, 0.5f, Dock.FILL),
    DANGER(Color(214, 52, 44, 158), 0.60f, 0.60f, 0.2f, 0xCC781C18.toInt()),
    WARN(Color(190, 112, 8, 158), 0.60f, 0.60f, 0.2f, 0xCC6E4208.toInt());

    /** Over the picture, of which there is [shown]. */
    fun paint(shown: Float): Color {
        // The plain one is what the button is on the stream; the others do not get clearer, as white words are on them
        val tint = if (this == PLAIN) Color(GlassLook.tint(flat)) else GlassLook.paint(Color(flat), Color(flat).copy(alpha = 1f), 0f)
        if (shown <= 0f) return tint
        val glass = GlassLook.paint(fill, Color(flat).copy(alpha = 1f), thinner).compositeOver(Color.Black.copy(alpha = GlassLook.dim(dim, clearDim)))
        return mixed(tint, glass, shown.coerceAtMost(1f))
    }
}

/**
 * Draws a piece of that glass in one go: the picture, the paint over it, the shadow and the rim, all cut along the same curve whatever the
 * shape is just now. The shadow and the rim are what [DeckGlass.edge] paints.
 */
@RequiresApi(33)
internal class DockShade(private val density: Float, text: String = TEXT) {
    private val shader = RuntimeShader(text)
    private val paint = Paint().also { it.shader = shader }
    private val nothing = LinearGradient(0f, 0f, 1f, 0f, 0, 0, Shader.TileMode.CLAMP)

    /** [picture]: what is seen through it and how much of that, [fill] the paint over it, [edge] how much there is of the shadow and the rim. */
    fun draw(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, curve: SquircleCurve, picture: Paint?, fill: Int, edge: Float) {
        // Each time: it keeps what the picture was as it was given
        shader.setInputShader("picture", picture?.shader ?: nothing)
        shader.setFloatUniform("seen", (picture?.alpha ?: 0) / 255f)
        val much = (fill ushr 24) / 255f
        shader.setFloatUniform("fill", (fill ushr 16 and 0xFF) / 255f * much, (fill ushr 8 and 0xFF) / 255f * much, (fill and 0xFF) / 255f * much, much)
        shader.setFloatUniform("box", (l + r) / 2, (t + b) / 2, (r - l) / 2, (b - t) / 2)
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        val bold = GlassLook.bold
        shader.setFloatUniform("shadow", SHADOW * edge, SHADOW_WIDE * density)
        shader.setFloatUniform("dark", DeckGlass.DARK * edge, DeckGlass.DARK_WIDE * density)
        shader.setFloatUniform("soft", DeckGlass.SOFT * edge, DeckGlass.SOFT_WIDE * density)
        shader.setFloatUniform("line", DeckGlass.lineLight(false, bold) * edge, DeckGlass.lineWide(bold, density))
        shader.setFloatUniform("sun", DeckGlass.SUN_X, DeckGlass.SUN_Y, DeckGlass.leastLight(bold))
        val m = if (edge > 0f) SHADOW_WIDE * density + 1 else 1f
        canvas.drawRect(l - m, t - m, r + m, b + m, paint)
    }

    companion object {
        /**
         * How strong the shadow is, and how wide in dp. [DeckGlass] asks for .16 and 12, but its rings are rounded down where they lie on
         * each other: this is what is on the screen (measured on a tablet, 2026-12-26).
         */
        private const val SHADOW = 0.105f
        private const val SHADOW_WIDE = 11f

        /** box: its middle and half its size. seen: how much of the picture there is. fill: with its colours as strong as it is. shadow, dark, soft, line: how strong each is, and how wide. */
        const val TEXT = SquircleShader + """
uniform shader picture;
uniform float seen;
uniform float4 fill;
uniform float4 box;
uniform float3 curve;
uniform float2 shadow;
uniform float2 dark;
uniform float2 soft;
uniform float2 line;
uniform float3 sun;

half4 main(float2 at) {
    float2 p = at - box.xy;
    float3 edge = edgeOfSquircle(abs(p) - box.zw, curve);
    float cover = clamp(0.5 - edge.z, 0.0, 1.0);
    half4 c = half4(0.0);
    if (cover > 0.0) {
        c = picture.eval(at) * half(seen);
        c = (half4(fill) + c * half(1.0 - fill.a)) * half(cover);
    }
    if (cover < 1.0) {
        float under = 1.0 - (1.0 - shadow.x * (1.0 - smoothstep(0.0, shadow.y, edge.z))) * (1.0 - dark.x * clamp(0.5 + dark.y - edge.z, 0.0, 1.0));
        under *= 1.0 - cover;
        c = half4(c.rgb * half(1.0 - under), c.a + (1.0 - c.a) * half(under));
    }
    if (cover > 0.0 && edge.z > -max(soft.y, line.y) - 0.5) {
        float2 way = edge.xy * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
        float lit = sun.z + (1.0 - sun.z) * pow(abs(dot(way, sun.xy)), 1.5);
        float white = 1.0 - (1.0 - soft.x * lit * clamp(edge.z + soft.y + 0.5, 0.0, 1.0)) * (1.0 - line.x * lit * clamp(edge.z + line.y + 0.5, 0.0, 1.0));
        c += (1.0 - c) * half(white * cover);
    }
    return c;
}"""
    }
}

/**
 * The glass of the quick menu over a stream: one pane under all the tiles, and the pills over them. The game shows through it
 * blurred. It is not drawn into bitmaps, as the pane changes its size on every frame while it grows out of a button.
 */
@RequiresApi(31)
internal class DockGlass(context: Context, private val backdrop: StreamBackdrop) {
    private val density = context.resources.displayMetrics.density
    private val deck = DeckGlass(density)
    /** For Android 12, which has no shader to draw it all at once. */
    private val edges = HashMap<Triple<Int, Int, Int>, Bitmap>()
    private val pieces = SquirclePieces()
    private val shaded by lazy(LazyThreadSafetyMode.NONE) { if (Build.VERSION.SDK_INT >= 33 && GlassSupport.shader) DockShade(density) else null }
    private var bold = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Its pieces meet: with soft edges there would be lines between them
    private val copy = Paint(Paint.FILTER_BITMAP_FLAG)
    private val from = Rect()
    private val to = RectF()

    /** [redraw] is to draw again all of the glass. */
    fun open(redraw: () -> Unit) {
        if (bold != GlassLook.bold) edges.clear()
        bold = GlassLook.bold
        backdrop.softness = GlassLook.haze(BLUR).coerceAtLeast(1f)
        backdrop.add(this, redraw)
    }

    /** It [moves] over the stream or changes its size. */
    fun moves(moves: Boolean) {
        backdrop.held = moves
    }

    fun close() {
        backdrop.held = false
        backdrop.softness = StreamBackdrop.BUTTON_BLUR
        backdrop.remove(this)
    }

    /**
     * Draws a piece with the corners [corner] on [view], which [canvas] is of. [smooth]: how much of a squircle they are. [radius]: the
     * corners it has at rest. [far]: how far it is from being the tint of a button.
     */
    fun draw(canvas: Canvas, view: View, l: Float, t: Float, r: Float, b: Float, corner: Float, smooth: Float, radius: Float, look: DockLook,
             alpha: Float = 1f, far: Float = 1f) {
        val round = min(corner, min(r - l, b - t) / 2)
        if (round <= 0f || alpha <= 0f) return
        // Painted over there is nothing to be seen through it
        val hidden = GlassLook.haze(BLUR) <= 0f
        val picture = if (hidden || far <= 0f) null else backdrop.behind(view, canvas, alpha * far)
        val paint = look.paint(if (hidden) far else if (picture == null) 0f else backdrop.shown * far)
        fill.color = paint.copy(alpha = paint.alpha * alpha).toArgb()
        val shaded = shaded
        if (Build.VERSION.SDK_INT >= 33 && shaded != null && canvas.isHardwareAccelerated) {
            shaded.draw(canvas, l, t, r, b, SquircleCurve(r - l, b - t, round, smooth), picture, fill.color, alpha * far)
            return
        }
        pieces.shape(l, t, r, b, round, smooth)
        if (picture != null) pieces.draw(canvas, picture)
        pieces.draw(canvas, fill)
        if (far > 0f) edge(canvas, l, t, r, b, SquircleCurve(r - l, b - t, round, smooth), radius, alpha * far)
    }

    /** The rim and the shadow: the corners as they are, and what is between them stretched. */
    private fun edge(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, curve: SquircleCurve, radius: Float, alpha: Float) {
        // Of the curves on the way only a few, each a little off: a new bitmap on every frame would be late
        val key = Triple(radius.roundToInt(), (curve.roomX * ROOMS).roundToInt(), (curve.roomY * ROOMS).roundToInt())
        val bitmap = edges.getOrPut(key) { deck.edge(key.first.toFloat(), key.second.toFloat() / ROOMS, key.third.toFloat() / ROOMS) }
        copy.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        // One corner with the shadow around it, and as large as it is to be
        val partX = (bitmap.width - DeckGlass.EDGE_MIDDLE) / 2
        val partY = (bitmap.height - DeckGlass.EDGE_MIDDLE) / 2
        val scale = curve.r / key.first
        val out = deck.margin() * scale
        val x = floatArrayOf(l - out, min(l - out + partX * scale, (l + r) / 2), max(r + out - partX * scale, (l + r) / 2), r + out)
        val y = floatArrayOf(t - out, min(t - out + partY * scale, (t + b) / 2), max(b + out - partY * scale, (t + b) / 2), b + out)
        val cutX = ((x[1] - x[0]) / scale).roundToInt()
        val cutY = ((y[1] - y[0]) / scale).roundToInt()
        val atX = intArrayOf(0, cutX, bitmap.width - cutX, bitmap.width)
        val atY = intArrayOf(0, cutY, bitmap.height - cutY, bitmap.height)
        for (i in 0..2) for (j in 0..2) {
            if (i == 1 && j == 1 || x[i + 1] <= x[i] || y[j + 1] <= y[j]) continue
            from.set(atX[i], atY[j], atX[i + 1], atY[j + 1])
            to.set(x[i], y[j], x[i + 1], y[j + 1])
            canvas.drawBitmap(bitmap, from, to, copy)
        }
    }

    /** The ground of a pill, which draws itself on [view]. One of several lines has the corners of the pane: words reach into rounder ones. */
    fun pill(view: View, look: DockLook): Drawable = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            val r = min(min(b.width(), b.height()) / 2f, CORNER * density)
            draw(canvas, view, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, 1f, r, look)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        /** In dp. More than the buttons have, as there are words on it. */
        const val BLUR = 14f
        /** The corners of the pane, in dp, and how far it reaches beyond the tiles. */
        const val CORNER = 32
        const val ROOM = 6
        private const val ROOMS = 4
    }
}
