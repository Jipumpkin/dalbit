// The look is ui-prototype/2차/dock ("한 판 유리"), its edge that of ui-prototype/squircle (its numbers are in DockValues.kt). The bend there is
// that of Kyant's lens (circleMap in its Shaders.kt). The shadow, and the rim where there is no picture, are those of the buttons (DeckGlass).
package com.limelight.ui.tint

import android.annotation.SuppressLint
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
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.limelight.Game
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
    PLAIN(Color(20, 20, 23, 138), 0.30f, 0.50f, 0.72f, Dock.FILL),
    DANGER(Color(214, 52, 44, 158), 0.60f, 0.60f, 0.2f, 0xCC781C18.toInt()),
    WARN(Color(190, 112, 8, 158), 0.60f, 0.60f, 0.2f, 0xCC6E4208.toInt()),
    /** A panel or a notice: fainter words can be read on it too, and on a card on it. */
    PANEL(Color(20, 20, 23, 138), 0.47f, 0.64f, 0.65f, TintDrawable.DEFAULT_FILL);

    /** Over the picture, of which there is [shown]. */
    fun paint(shown: Float): Color {
        // The plain one is what the button is on the stream, the panel what it is without glass; the others do not get clearer, as white words are on them
        val tint = if (this == PLAIN || this == PANEL) Color(GlassLook.tint(flat)) else GlassLook.paint(Color(flat), Color(flat).copy(alpha = 1f), 0f)
        if (shown <= 0f) return tint
        val glass = GlassLook.paint(fill, Color(flat).copy(alpha = 1f), thinner).compositeOver(Color.Black.copy(alpha = GlassLook.dim(dim, clearDim)))
        return mixed(tint, glass, shown.coerceAtMost(1f))
    }
}

/** What is behind a piece of glass, as shaders that are placed there, and where the stream is ([StreamBackdrop.film]). */
internal class DockPicture(val soft: Shader, val fine: Shader?, val film: RectF)

/**
 * Draws a piece of that glass in one go, all cut along the same curve whatever the shape is just now: the picture, bent near the edge as a
 * thick pane does, the paint over it, a line of light along the edge, and the shadow. How that looks is in [DockValues]. Where there is no
 * picture yet, it is the tint with the rim that [DeckGlass.edge] paints, and goes over into the other as the picture comes.
 */
@RequiresApi(33)
internal class DockShade(private val density: Float, text: String = TEXT) {
    private val shader = RuntimeShader(text)
    // The picture is blurred so far that a step of one in 255 is a band as wide as a finger. Dithering breaks it up: Skia adds a pattern of
    // 8x8 pixels, at most half a step up or down, which stays where it is on the screen however the glass moves
    private val paint = Paint(Paint.DITHER_FLAG).also { it.shader = shader }
    private val nothing = LinearGradient(0f, 0f, 1f, 0f, 0, 0, Shader.TileMode.CLAMP)

    /**
     * @param picture what is seen through it, and [seen] how much of that there is, up to 1
     * @param tint the paint where there is no picture, and [fill] the even one over the picture
     * @param pane it gets the paint that keeps the colours; else it is a pill, which has words closer to its edge
     * @param deep that paint is the darker one ([DockValues.Tone])
     * @param alpha how much there is of all of it, and [edge] how much there is of the shadow and the rim besides
     */
    fun draw(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, curve: SquircleCurve, picture: DockPicture?, seen: Float,
             tint: Color, fill: Color, pane: Boolean, alpha: Float, edge: Float, deep: Boolean = false) {
        val m = if (picture == null) 0f else seen.coerceIn(0f, 1f)
        // Each time: it keeps what the picture was as it was given
        shader.setInputShader("picture", picture?.soft ?: nothing)
        shader.setInputShader("fine", picture?.fine ?: nothing)
        shader.setFloatUniform("seen", m)
        // Fading it is as if the picture and the paint did so one over the other
        val much = tint.alpha + (fill.alpha - tint.alpha) * m
        fun cover(a: Float) = 1 - (1 - a * m) * (1 - a * much)
        shader.setFloatUniform("body", if (alpha >= 1f) 1f else cover(alpha) / cover(1f).coerceAtLeast(1e-3f))
        shader.setFloatUniform("tint", tint.red * tint.alpha, tint.green * tint.alpha, tint.blue * tint.alpha, tint.alpha)
        shader.setFloatUniform("fill", fill.red * fill.alpha, fill.green * fill.alpha, fill.blue * fill.alpha, fill.alpha)
        shader.setFloatUniform("box", (l + r) / 2, (t + b) / 2, (r - l) / 2, (b - t) / 2)
        shader.setFloatUniform("curve", curve.reachX, curve.reachY, curve.power)
        val film = picture?.film
        shader.setFloatUniform("film", film?.left ?: 0f, film?.top ?: 0f, film?.right ?: 0f, film?.bottom ?: 0f)
        shader.setFloatUniform("dp", density)
        // In a small piece less of both: it must not reach over the middle and show the other side
        val room = min(r - l, b - t) / 2
        val tone = DockValues.Tone(GlassLook.clear, deep)
        val few = (DockValues.bend / 8).coerceIn(0f, 1f)
        val depth = if (DockValues.bend > 0f) min(DockValues.depth * density, 0.65f * room) else 0f
        shader.setFloatUniform("lens", depth, min(DockValues.bend * density, room),
            if (picture?.fine == null) 0f else DockValues.clarity * few * few * (3 - 2 * few) * (1 - tone.painted))
        shader.setFloatUniform("tone", tone.slope, tone.slope / tone.top - 1, tone.top, tone.floor)
        shader.setFloatUniform("fresh", if (pane) DockValues.fill else 0f, tone.painted, DockValues.SOLID)
        // More contrast keeps the wide rim
        val bold = GlassLook.bold
        shader.setFloatUniform("shine", DockValues.shine * (1 - bold) * m, DockValues.rim * density * if (pane) 1f else 0.75f, DockValues.side, DockValues.tint)
        shader.setFloatUniform("band", DockValues.band)
        val rim = edge * (1 - m * (1 - DockValues.edge) * (1 - bold))
        shader.setFloatUniform("shadow", SHADOW * edge, SHADOW_WIDE * density)
        shader.setFloatUniform("dark", DeckGlass.DARK * edge, DeckGlass.DARK_WIDE * density)
        shader.setFloatUniform("soft", DeckGlass.SOFT * rim, DeckGlass.SOFT_WIDE * density)
        shader.setFloatUniform("line", DeckGlass.lineLight(false, bold) * rim, DeckGlass.lineWide(bold, density))
        shader.setFloatUniform("sun", DeckGlass.SUN_X, DeckGlass.SUN_Y, DeckGlass.leastLight(bold))
        val more = if (edge > 0f) SHADOW_WIDE * density + 1 else 1f
        canvas.drawRect(l - more, t - more, r + more, b + more, paint)
    }

    companion object {
        /**
         * How strong the shadow is, and how wide in dp. [DeckGlass] asks for .16 and 12, but its rings are rounded down where they lie on
         * each other: this is what is on the screen (measured on a tablet, 2026-12-26).
         */
        private const val SHADOW = 0.105f
        /** One for all: making it takes a moment, and a notice comes in the middle of a game. Main thread only. */
        private var made: DockShade? = null
        fun of(density: Float): DockShade = made?.takeIf { it.density == density } ?: DockShade(density).also { made = it }

        private const val SHADOW_WIDE = 11f

        /**
         * box: its middle and half its size. film: the sides of the stream. lens: how deep the picture is bent, how far, and the share of the
         * fine one. tone: see [DockValues.Tone]. fresh: how much there is of that paint, how much it is painted over, and with which grey.
         * shine: how strong the line of light is, how wide, how strong at the sides, and its share of the colour behind it. shadow, dark,
         * soft, line: how strong each is, and how wide. tint and fill have their colours as strong as they are.
         */
        const val TEXT = SquircleShader + """
uniform shader picture;
uniform shader fine;
uniform float seen;
uniform float body;
uniform float4 tint;
uniform float4 fill;
uniform float4 box;
uniform float3 curve;
uniform float4 film;
uniform float dp;
uniform float3 lens;
uniform float4 tone;
uniform float3 fresh;
uniform float4 shine;
uniform float band;
uniform float2 shadow;
uniform float2 dark;
uniform float2 soft;
uniform float2 line;
uniform float3 sun;

const float3 LIGHT = float3(0.2126, 0.7152, 0.0722);

// How far a place is inside of the stream, from the sides and from above and below
float2 within(float2 at) { return min(at - film.xy, film.zw - at); }

half4 main(float2 at) {
    float2 p = at - box.xy;
    float3 edge = edgeOfSquircle(abs(p) - box.zw, curve);
    float cover = clamp(0.5 - edge.z, 0.0, 1.0);
    float2 way = edge.xy * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    float4 c = float4(0.0);
    if (cover > 0.0) {
        c = tint;
        float d = max(-edge.z, 0.0);
        if (seen > 0.0) {
            float2 to = at;
            float share = 0.0;
            // Over the black beside the stream nothing is fetched from across its edge
            float2 on = smoothstep(-3.0 * dp, 5.0 * dp, within(at));
            if (d < lens.x) {
                float k = 1.0 - d / lens.x;
                to = at - way * (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y * on;
                // The fine picture ends sharply with the stream, the blurred one does not
                float2 near = within(to);
                share = lens.z * smoothstep(0.0, 0.45, k) * smoothstep(2.0 * dp, 16.0 * dp, min(near.x, near.y));
            }
            float3 b = picture.eval(to).rgb;
            if (share > 0.0) {
                float3 e = fine.eval(to).rgb;
                float grey = dot(e, LIGHT);
                // As strong as the colours of the blurred one are
                b = mix(b, clamp(grey + (e - grey) * 1.35, 0.0, 1.0), share);
            }
            float3 f = fill.rgb + b * (1.0 - fill.a);
            if (fresh.x > 0.0) {
                float y = sqrt(dot(b * b, LIGHT));
                float t = tone.x * y / (1.0 + tone.y * y);
                f = mix(f, mix(min(b * (t / max(y, 1e-4)) + tone.w * (1.0 - t / tone.z), 1.0), float3(fresh.z), fresh.y), fresh.x);
            }
            c = mix(tint, float4(f, 1.0), seen);
            if (shine.x > 0.0 && d < 2.2 * shine.y) {
                float3 here = picture.eval(at).rgb;
                float light = sqrt(dot(here * here, LIGHT));
                float t = d / shine.y;
                float lies = mix(1.0, on.y, abs(way.y)) * mix(1.0, on.x, abs(way.x));
                float white = shine.x * (shine.z + (1.0 - shine.z) * pow(abs(way.y), 1.5)) * exp(-0.693 * pow(t, 1.4)) * (1.0 - smoothstep(1.2, 2.2, t))
                    * mix(0.4, 1.0, smoothstep(0.0, 0.2, light)) * mix(band, 1.0, lies);
                float3 colour = mix(float3(1.0), b / max(max(b.r, max(b.g, b.b)), 0.02), shine.w * smoothstep(0.0, 0.08, light));
                c += (1.0 - c) * white * float4(colour, 1.0);
            }
        }
        c *= body * cover;
    }
    if (cover < 1.0) {
        float under = 1.0 - (1.0 - shadow.x * (1.0 - smoothstep(0.0, shadow.y, edge.z))) * (1.0 - dark.x * clamp(0.5 + dark.y - edge.z, 0.0, 1.0));
        under *= 1.0 - cover;
        c = float4(c.rgb * (1.0 - under), c.a + (1.0 - c.a) * under);
    }
    if (cover > 0.0 && soft.x + line.x > 0.0 && edge.z > -max(soft.y, line.y) - 0.5) {
        float lit = sun.z + (1.0 - sun.z) * pow(abs(dot(way, sun.xy)), 1.5);
        float white = 1.0 - (1.0 - soft.x * lit * clamp(edge.z + soft.y + 0.5, 0.0, 1.0)) * (1.0 - line.x * lit * clamp(edge.z + line.y + 0.5, 0.0, 1.0));
        c += (1.0 - c) * white * cover;
    }
    return half4(c);
}"""
    }
}

/**
 * The glass of what lies over a stream: in the quick menu one pane under all the tiles, and the pills over them; the panels of the
 * other menus and the notices ([DockPane]). The game shows through it blurred. It is not drawn into bitmaps, as the pane changes
 * its size on every frame while it grows out of a button. Each window or notice has its own, and all share the [backdrop].
 */
@RequiresApi(31)
internal class DockGlass(context: Context, private val backdrop: StreamBackdrop) {
    private val density = context.resources.displayMetrics.density
    private val deck = DeckGlass(density)
    /** For Android 12, which has no shader to draw it all at once. */
    private val edges = HashMap<Triple<Int, Int, Int>, Bitmap>()
    private val pieces = SquirclePieces()
    private val shaded by lazy(LazyThreadSafetyMode.NONE) { if (Build.VERSION.SDK_INT >= 33 && GlassSupport.shader) DockShade.of(density) else null }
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
        backdrop.add(this, GlassLook.haze(BLUR).coerceAtLeast(1f), shaded != null && DockValues.fine && GlassLook.haze(BLUR) > 0f, redraw)
    }

    /** It [moves] over the stream or changes its size. */
    fun moves(moves: Boolean) = backdrop.hold(this, moves)

    fun close() = backdrop.remove(this)

    /**
     * Draws a piece with the corners [corner] on [view], which [canvas] is of. [radius]: the corners it has
     * at rest. [far]: how far it is from being the tint of a button. [pane]: it is not a pill.
     */
    fun draw(canvas: Canvas, view: View, l: Float, t: Float, r: Float, b: Float, corner: Float, radius: Float, look: DockLook,
             alpha: Float = 1f, far: Float = 1f, pane: Boolean = true) {
        val round = min(corner, min(r - l, b - t) / 2)
        if (round <= 0f || alpha <= 0f) return
        // Painted over there is nothing to be seen through it
        val hidden = GlassLook.haze(BLUR) <= 0f
        val shaded = shaded
        if (Build.VERSION.SDK_INT >= 33 && shaded != null && canvas.isHardwareAccelerated) {
            val behind = if (hidden || far <= 0f) null else backdrop.behind(view, canvas, far)
            val picture = behind?.shader?.let { DockPicture(it, backdrop.fine, backdrop.film) }
            shaded.draw(canvas, l, t, r, b, SquircleCurve(r - l, b - t, round), picture, (behind?.alpha ?: 0) / 255f,
                look.paint(if (hidden) far else 0f), look.paint(1f), pane, alpha, alpha * far, look == DockLook.PANEL)
            return
        }
        val picture = if (hidden || far <= 0f) null else backdrop.behind(view, canvas, alpha * far)
        val paint = look.paint(if (hidden) far else if (picture == null) 0f else backdrop.shown * far)
        fill.color = paint.copy(alpha = paint.alpha * alpha).toArgb()
        pieces.shape(l, t, r, b, round)
        if (picture != null) pieces.draw(canvas, picture)
        pieces.draw(canvas, fill)
        if (far > 0f) edge(canvas, l, t, r, b, SquircleCurve(r - l, b - t, round), radius, alpha * far)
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
            draw(canvas, view, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, look, pane = false)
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

        /** For what lies over [stream]. Null where that can't be copied (Android 11 and older), and where the user chose the tint. */
        fun over(stream: Game): DockGlass? =
            if (Build.VERSION.SDK_INT < 31 || !GlassSupport.blur || !stream.prefConfig.menuGlass) null
            else stream.streamBackdrop?.let { DockGlass(stream, it) }
    }
}

/**
 * What is under [words], in the same parent and before them. Something of its own: with every picture of the game it alone is
 * recorded again, and no more of the screen is drawn than it covers with the [room] around it, in dp.
 */
@SuppressLint("ViewConstructor")
internal abstract class PanelGround(private val words: View, room: Float) : View(words.context) {
    private val out = (room * resources.displayMetrics.density).roundToInt()
    /** How much wider and higher than the words it is just now. Its parent must not cut it off then. */
    private var wider = 0f
    private var higher = 0f

    /** How much there is of it. */
    var level = 1f
        set(value) {
            field = value
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // It takes no room, and what it lies under is placed after it
        layoutParams = FrameLayout.LayoutParams(0, 0)
        words.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
    }

    private fun fit() = layout(0, 0, 0, 0)

    /** Wherever its parent wants it, it is around the words. */
    override fun layout(l: Int, t: Int, r: Int, b: Int) =
        super.layout(words.left - out, words.top - out, words.right + out, words.bottom + out)

    open fun show(level: Float, wider: Float, higher: Float) {
        this.wider = wider
        this.higher = higher
        this.level = level
    }

    override fun onDraw(canvas: Canvas) {
        if (words.width == 0 || words.height == 0 || level <= 0f) return
        paint(canvas, out - wider / 2, out - higher / 2, width - out + wider / 2, height - out + higher / 2)
    }

    protected abstract fun paint(canvas: Canvas, l: Float, t: Float, r: Float, b: Float)
}

/** The [glass] under [words]. [radius] is in pixels, below 0 for a capsule. */
@RequiresApi(31)
@SuppressLint("ViewConstructor")
internal class DockPane(private val glass: DockGlass, words: View, private val radius: Float) : PanelGround(words, 24f) {
    override fun paint(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        val round = if (radius < 0f) (b - t) / 2 else radius
        glass.draw(canvas, this, l, t, r, b, round, round, DockLook.PANEL, level)
    }
}

/** The tint under [words], where there is no glass. */
@SuppressLint("ViewConstructor")
internal class TintPane(words: View, radiusDp: Float) : PanelGround(words, 1f) {
    private val tint = TintDrawable.create(words.context, radiusDp)

    override fun show(level: Float, wider: Float, higher: Float) {
        super.show(level, wider, higher)
        alpha = level
    }

    override fun paint(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        tint.setBounds(l.roundToInt(), t.roundToInt(), r.roundToInt(), b.roundToInt())
        tint.draw(canvas)
    }

    /** Faded piece by piece: a picture of it would end where the view does. */
    override fun hasOverlappingRendering() = false
}
