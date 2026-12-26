package com.limelight.binding.input.advance_setting.element

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.LruCache
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.SquircleCurve
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The clear glass of the Control Deck: a dark pane, a rim of light, and a soft shadow.
 *
 * All of it is laid over the game's picture, which stays sharp unless a blurred one is laid under the glass first
 * ([com.limelight.ui.StreamBackdrop]). Each look is painted once into a bitmap and then only copied, because every
 * press redraws the whole deck.
 */
internal class DeckGlass(val density: Float) {

    enum class Shape { BUTTON, STICK_BASE, KNOB, PAD }

    private data class Key(
        val shape: Shape, val w: Int, val h: Int, val radius: Int, val tint: Int, val lit: Boolean, val pressed: Boolean,
        /** How much contrast the device asks for, in tenths. */
        val bold: Int
    )

    private val cache = object : LruCache<Key, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }
    private val copyPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val quarter = Path()

    /**
     * Draws one piece of glass whose box starts at 0, 0.
     *
     * [tint] is the colour with its strength as alpha, 0 for none. [lit] is a switch that is on. [behind] paints what is
     * seen through it, null for the sharp picture that is there anyway.
     */
    fun draw(
        canvas: Canvas, shape: Shape, w: Float, h: Float, radius: Float, tint: Int, lit: Boolean, press: Float, opacity: Float,
        behind: Paint? = null
    ) {
        if (w < 2f || h < 2f || opacity <= 0f) return
        if (behind != null) {
            if (shape == Shape.PAD) canvas.drawPath(cross(w, h, radius), behind)
            else radius.coerceAtMost(min(w, h) / 2).let { canvas.drawRoundRect(0f, 0f, w, h, it, it, behind) }
        }
        copy(canvas, look(shape, w, h, radius, tint, lit, false), opacity)
        if (press > 0f && shape == Shape.BUTTON) {
            copy(canvas, look(shape, w, h, radius, 0, false, true), opacity * press.coerceIn(0f, 1f))
        }
    }

    private var crossFor: Triple<Float, Float, Float>? = null
    private val crossPath = Path()

    private fun cross(w: Float, h: Float, radius: Float): Path {
        val now = Triple(w, h, radius)
        if (crossFor != now) {
            crossFor = now
            Outline(Shape.PAD, w / 2, h / 2, radius, INNER * density).path(0f).offset(w / 2, h / 2, crossPath)
        }
        return crossPath
    }

    /** Whitens the held arms of the pad, over [draw]. [arms] is left, up, right, down, each 0..1. */
    fun drawArms(canvas: Canvas, w: Float, h: Float, radius: Float, arms: FloatArray, opacity: Float) {
        if (arms.none { it > 0f } || opacity <= 0f) return
        val held = look(Shape.PAD, w, h, radius, 0, false, true)
        for (i in 0 until 4) {
            if (arms[i] <= 0f) continue
            // A quarter of the box, cut along its diagonals, so that no other arm shows
            quarter.rewind()
            quarter.moveTo(w / 2, h / 2)
            when (i) {
                0 -> { quarter.lineTo(-w / 2, -h / 2); quarter.lineTo(-w / 2, h * 1.5f) }
                1 -> { quarter.lineTo(-w / 2, -h / 2); quarter.lineTo(w * 1.5f, -h / 2) }
                2 -> { quarter.lineTo(w * 1.5f, -h / 2); quarter.lineTo(w * 1.5f, h * 1.5f) }
                else -> { quarter.lineTo(-w / 2, h * 1.5f); quarter.lineTo(w * 1.5f, h * 1.5f) }
            }
            quarter.close()
            val saved = canvas.save()
            canvas.clipPath(quarter)
            copy(canvas, held, opacity * arms[i].coerceIn(0f, 1f))
            canvas.restoreToCount(saved)
        }
    }

    private fun copy(canvas: Canvas, bitmap: Bitmap, alpha: Float) {
        copyPaint.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        canvas.drawBitmap(bitmap, -margin(), -margin(), copyPaint)
    }

    /** How much room there is around the shape in each bitmap. */
    fun margin() = ceil(MARGIN * density)

    private fun look(shape: Shape, w: Float, h: Float, radius: Float, tint: Int, lit: Boolean, pressed: Boolean): Bitmap {
        val key = Key(shape, w.roundToInt(), h.roundToInt(), radius.roundToInt(), tint, lit, pressed, (GlassLook.bold * 10).roundToInt())
        cache.get(key)?.let { return it }
        val m = margin()
        val bitmap = Bitmap.createBitmap(key.w + 2 * m.toInt(), key.h + 2 * m.toInt(), Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        canvas.translate(m + key.w / 2f, m + key.h / 2f)
        val outline = Outline(shape, key.w / 2f, key.h / 2f, radius, INNER * density)
        when {
            pressed && shape == Shape.PAD -> paintHeldArms(canvas, outline)
            pressed -> paintHeld(canvas, outline)
            shape == Shape.KNOB -> paintKnob(canvas, outline)
            else -> paintGlass(canvas, outline, tint, lit, key.bold / 10f)
        }
        cache.put(key, bitmap)
        return bitmap
    }

    /**
     * Only the shadow and the rim, for glass of any size with continuous corners of [radius]: the corners of this with their shadow, and
     * at least [EDGE_MIDDLE] pixels between them to be stretched. [roomX] and [roomY] are those of its [SquircleCurve].
     */
    fun edge(radius: Float, roomX: Float, roomY: Float): Bitmap {
        val m = margin()
        val w = 2 * ((radius * (1 + roomX)).roundToInt() + m.toInt()) + EDGE_MIDDLE
        val h = 2 * ((radius * (1 + roomY)).roundToInt() + m.toInt()) + EDGE_MIDDLE
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        canvas.translate(w / 2f, h / 2f)
        val outline = Outline(Shape.BUTTON, w / 2f - m, h / 2f - m, radius, INNER * density, continuous = true)
        paintShadow(canvas, outline)
        paintRim(canvas, outline, false, GlassLook.bold)
        return bitmap
    }

    // ---- What each look is made of. All lengths in dp, distances from the edge outwards. ----

    private fun paintGlass(canvas: Canvas, o: Outline, tint: Int, lit: Boolean, bold: Float) {
        paintShadow(canvas, o)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val body = o.path(0f)
        fill.color = grey(0, if (o.shape == Shape.STICK_BASE) .25f else .35f)
        canvas.drawPath(body, fill)
        if (Color.alpha(tint) != 0) {
            fill.color = readable(tint)
            canvas.drawPath(body, fill)
        }
        if (lit) {
            fill.color = grey(255, .20f)
            canvas.drawPath(body, fill)
        }
        paintRim(canvas, o, lit, bold)
    }

    private fun paintShadow(canvas: Canvas, o: Outline) {
        rings(canvas, o, 12, Color.BLACK) { .16f * smooth(12f, 0f, it) }
        canvas.drawPath(o.path(DARK_WIDE / 2 * density), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = grey(0, DARK)
            strokeWidth = DARK_WIDE * density
        })
        hollow(canvas, o)
    }

    private fun paintRim(canvas: Canvas, o: Outline, lit: Boolean, bold: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
        stroke.shader = rimLight(o, lit, bold)
        stroke.alpha = (255 * SOFT).roundToInt()
        stroke.strokeWidth = SOFT_WIDE * density
        canvas.drawPath(o.path(-SOFT_WIDE / 2 * density), stroke)
        val line = lineWide(bold, density)
        stroke.alpha = (255 * lineLight(lit, bold)).roundToInt()
        stroke.strokeWidth = line
        canvas.drawPath(o.path(-line / 2), stroke)
    }

    private fun paintHeld(canvas: Canvas, o: Outline) {
        rings(canvas, o, 20, Color.BLACK) { .26f * smooth(20f, 13f, it) }
        rings(canvas, o, 17, Color.WHITE) { min(1f, .55f * smooth(13f, 6f, it) + .2f * smooth(17f, 9f, it)) }
        hollow(canvas, o)
        canvas.drawPath(o.path(0f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grey(255, .90f) })
    }

    private fun paintKnob(canvas: Canvas, o: Outline) {
        rings(canvas, o, 5, Color.BLACK) { .105f * smooth(5f, 0f, it) }
        hollow(canvas, o)
        canvas.drawPath(o.path(0f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grey(255, .34f) })
    }

    /** All four arms at once; [drawArms] shows the ones that are held. */
    private fun paintHeldArms(canvas: Canvas, o: Outline) {
        // Nothing in the middle and all of it at the tips. The glow begins further out than the arm
        fading(canvas, o, .55f, 1f) {
            rings(canvas, o, 13, Color.WHITE) { .5f * smooth(13f, 2f, it) }
            hollow(canvas, o)
        }
        fading(canvas, o, .36f, .52f) {
            canvas.drawPath(o.path(0f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grey(255, .90f) })
        }
    }

    /** Keeps what [paint] draws only towards the tips: 0 at [from] and 1 at [to] of the way out from the middle. */
    private inline fun fading(canvas: Canvas, o: Outline, from: Float, to: Float, paint: () -> Unit) {
        val layer = canvas.saveLayer(null, null)
        paint()
        val mask = canvas.saveLayer(null, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        val shade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
        val reach = 1f + MARGIN * density / min(o.hw, o.hh)
        for (i in 96 downTo 1) {
            val at = reach * i / 96
            shade.color = grey(255, smooth(from, to, at))
            canvas.drawRect(-o.hw * at, -o.hh * at, o.hw * at, o.hh * at, shade)
        }
        canvas.restoreToCount(mask)
        canvas.restoreToCount(layer)
    }

    /** A soft edge without a blur: strokes laid on top of each other so that each distance gets its own strength. */
    private inline fun rings(canvas: Canvas, o: Outline, from: Int, color: Int, strength: (Float) -> Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        val body = o.path(0f)
        var have = 0f
        // In steps of half a dp: with whole ones the wide glow of a press shows stripes
        for (i in from * 2 downTo 1) {
            val d = i / 2f
            val want = strength(d - .25f)
            if (want <= have) continue
            paint.color = grey(Color.red(color), 1f - (1f - want) / (1f - have))
            paint.strokeWidth = 2f * d * density
            canvas.drawPath(body, paint)
            have = want
        }
    }

    /** The shadow and the glow are only around the glass, never under it. */
    private fun hollow(canvas: Canvas, o: Outline) = canvas.drawPath(
        o.path(0f), Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    )

    /** Light from the upper left: brightest where the edge faces it or faces away, never below 35%, or all of it with [bold]. */
    private fun rimLight(o: Outline, lit: Boolean, bold: Float): SweepGradient {
        val colors = IntArray(RIM_STOPS + 1) { i ->
            val angle = 2 * PI * i / RIM_STOPS
            val least = leastLight(bold)
            grey(255, if (lit) 1f else least + (1f - least) * o.facing(cos(angle).toFloat(), sin(angle).toFloat()).pow(1.5f))
        }
        return SweepGradient(0f, 0f, colors, null)
    }

    private class Outline(
        val shape: Shape, val hw: Float, val hh: Float, radius: Float, private val inner: Float, continuous: Boolean = false
    ) {
        private val r = radius.coerceIn(0f, min(hw, hh) * if (shape == Shape.PAD) ARM else 1f)
        private val curve = if (continuous) SquircleCurve(2 * hw, 2 * hh, r) else null

        /** The outline, moved outwards by [out]. */
        fun path(out: Float) = Path().apply {
            if (curve != null) {
                SquircleCurve(2 * (hw + out), 2 * (hh + out), r + out).outline(this, -hw - out, -hh - out, hw + out, hh + out)
                return@apply
            }
            if (shape != Shape.PAD) {
                addRoundRect(RectF(-hw - out, -hh - out, hw + out, hh + out), max(0f, r + out), max(0f, r + out), Path.Direction.CW)
                return@apply
            }
            val w = hw + out
            val h = hh + out
            val aw = hw * ARM + out
            val ah = hh * ARM + out
            val xs = floatArrayOf(-aw, aw, aw, w, w, aw, aw, -aw, -aw, -w, -w, -aw)
            val ys = floatArrayOf(-h, -h, -ah, -ah, ah, ah, h, h, ah, ah, -ah, -ah)
            for (i in 0 until 12) {
                val before = (i + 11) % 12
                val after = (i + 1) % 12
                val inX = compareValues(xs[i], xs[before]).toFloat()
                val inY = compareValues(ys[i], ys[before]).toFloat()
                val outX = compareValues(xs[after], xs[i]).toFloat()
                val outY = compareValues(ys[after], ys[i]).toFloat()
                val turnsRight = inX * outY - inY * outX > 0
                val c = max(.5f, if (turnsRight) r + out else inner - out)
                val cx = xs[i] - inX * c + outX * c
                val cy = ys[i] - inY * c + outY * c
                // From the middle of the bend back to where it starts
                val start = Math.toDegrees(atan2(-outY.toDouble(), -outX.toDouble())).toFloat()
                arcTo(RectF(cx - c, cy - c, cx + c, cy + c), start, if (turnsRight) 90f else -90f, i == 0)
            }
            close()
        }

        private fun box(x: Float, y: Float, w: Float, h: Float): Float {
            val a = abs(x) - (w - r)
            val b = abs(y) - (h - r)
            return hypot(max(a, 0f), max(b, 0f)) - r + min(max(a, b), 0f)
        }

        private fun distance(x: Float, y: Float) =
            if (curve != null) curve.outside(abs(x) - hw, abs(y) - hh)
            else if (shape == Shape.PAD) min(box(x, y, hw * ARM, hh), box(x, y, hw, hh * ARM)) else box(x, y, hw, hh)

        /** How much the edge in the direction [dx], [dy] faces the light or its opposite, 0..1. */
        fun facing(dx: Float, dy: Float): Float {
            var near = 0f
            var far = 2 * hypot(hw, hh)
            repeat(24) { val mid = (near + far) / 2; if (distance(dx * mid, dy * mid) < 0) near = mid else far = mid }
            val x = dx * near
            val y = dy * near
            val e = .1f
            val nx = distance(x + e, y) - distance(x - e, y)
            val ny = distance(x, y + e) - distance(x, y - e)
            val length = hypot(nx, ny)
            return if (length == 0f) 0f else min(1f, abs(nx * SUN_X + ny * SUN_Y) / length)
        }
    }

    companion object {
        /** Enough for a few of the largest. If one deck doesn't fit, every press paints all of it anew. */
        private val CACHE_BYTES = min(48L shl 20, Runtime.getRuntime().maxMemory() / 8).toInt()
        private const val MARGIN = 21f
        const val EDGE_MIDDLE = 4
        private const val RIM_STOPS = 96
        private const val ARM = .34f
        private const val INNER = 7f
        const val SUN_X = -.6097f
        const val SUN_Y = -.7926f

        /** The dark line at the edge of glass: how strong it is, and how wide in dp. */
        const val DARK = .36f
        const val DARK_WIDE = .53f
        /** The soft light inside the edge. */
        const val SOFT = .05f
        const val SOFT_WIDE = 1.4f

        /** The line of light in it, in pixels. */
        fun lineWide(bold: Float, density: Float) = .8f + (.225f + 1.2f * bold) * density
        fun lineLight(lit: Boolean, bold: Float): Float = (if (lit) .80f else .50f).let { it + (1f - it) * bold }
        /** How much of the light there is where the edge does not face it. */
        fun leastLight(bold: Float) = .35f + .65f * bold

        private fun smooth(from: Float, to: Float, x: Float): Float {
            val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3 - 2 * t)
        }

        private fun grey(level: Int, alpha: Float) =
            ((255 * alpha.coerceIn(0f, 1f)).roundToInt() shl 24) or (level shl 16) or (level shl 8) or level

        /**
         * Darkens a bright colour until white text reads on it even over a white scene.
         * The text stays white: black text is how a held button looks.
         */
        fun readable(tint: Int): Int {
            val a = (tint ushr 24) / 255f
            if (a == 0f) return tint
            fun light(v: Float) = if (v <= .04045f) v / 12.92f else ((v + .055f) / 1.055f).pow(2.4f)
            fun part(shift: Int) = (tint ushr shift and 0xFF) / 255f
            var k = 1f
            while (k > .2f) {
                val over = floatArrayOf(part(16), part(8), part(0)).map { light(.65f * (1 - a) + it * k * a) }
                if (1.05f / (.2126f * over[0] + .7152f * over[1] + .0722f * over[2] + .05f) >= 3f) break
                k -= .02f
            }
            fun dim(shift: Int) = (part(shift) * k * 255).roundToInt() shl shift
            return (tint and 0xFF000000.toInt()) or dim(16) or dim(8) or dim(0)
        }

        /**
         * How visible an old button was at rest, 0..1, from its saved colours against the ones its theme started with.
         * Pass only what was seen: border, background, and the text if it has any. The pressed colours don't count,
         * or a button that was made invisible on purpose would show up.
         */
        fun opacityFrom(saved: IntArray, themeDefaults: IntArray): Float {
            var most = 0f
            for (i in saved.indices) {
                val full = themeDefaults[i] ushr 24
                if (full > 0) most = max(most, (saved[i] ushr 24).toFloat() / full)
            }
            return if (most < .04f) 0f else min(1f, most)
        }
    }
}

/** How far a press shows, 0..1: it comes at once and goes a little slower, and turns round wherever it is. */
internal class PressFade {
    var value = 0f
        private set
    private var held = false
    private var from = 0f
    private var since = 0L

    /** Goes on to [now], in milliseconds. True while it is still on its way. */
    fun step(held: Boolean, now: Long): Boolean {
        if (held != this.held) {
            this.held = held
            from = value
            since = now
        }
        val goal = if (held) 1f else 0f
        if (value == goal) return false
        val t = ((now - since) / if (held) IN_MS else OUT_MS).coerceIn(0f, 1f)
        value = if (t >= 1f) goal else from + (goal - from) * (1f - (1f - t) * (1f - t))
        return t < 1f
    }

    fun reset() {
        held = false
        value = 0f
    }

    private companion object {
        const val IN_MS = 45f
        const val OUT_MS = 110f
    }
}
