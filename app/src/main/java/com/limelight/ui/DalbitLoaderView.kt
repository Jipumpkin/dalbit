package com.limelight.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import com.limelight.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dalbit stream loading mark, drawn as vectors on a Canvas, on the loading panel's dark ground.
 *
 * The pixel "D": twelve faint pixels that fill in off-white as the connection stages pass,
 * traced like a pen stroke, and the "bit" pixel that breathes while we wait. When the stream is
 * ready ([playFinale]) the pixels close their gaps into a blocky D and the outline morphs into a
 * smooth letter D, the bit staying where it is. Then [StreamLoadingOverlay] takes over.
 *
 * Geometry follows the launcher icon (ic_launcher_dalbit_foreground): on the 72-unit visible
 * icon, pixels are 7.5 units with a 9-unit step.
 */
class DalbitLoaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val pixelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scratch = RectF()
    private val shape = Path().apply { fillType = Path.FillType.EVEN_ODD }

    private var inkColor = 0
    private var unlitColor = 0
    private var k = 1f              // px per icon unit
    private var offsetX = 0f        // icon units to view px: x * k + offsetX
    private var offsetY = 0f
    private var litCount = 0
    private val litAt = LongArray(PIXELS.size) { NOT_LIT }
    private var finaleAt = NOT_LIT
    private var appearAt = HIDDEN     // when the D starts drawing itself in
    private var finaleDone: (() -> Unit)? = null
    private var ticker: ValueAnimator? = null

    private val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val pop = PathInterpolator(0.3f, 1.6f, 0.5f, 1f)

    init {
        refreshAccentColor()
    }

    fun refreshAccentColor() {
        inkColor = ContextCompat.getColor(context, R.color.loading_ink)
        // The unlit pixel: a faint trace of the ink, so the D reads before it fills
        unlitColor = Color.argb(46, Color.red(inkColor), Color.green(inkColor), Color.blue(inkColor))
        inkPaint.color = inkColor
        invalidate()
    }

    fun resetForShow() {
        litCount = 0
        litAt.fill(NOT_LIT)
        finaleAt = NOT_LIT
        finaleDone = null
        appearAt = HIDDEN
        startTicker()
        invalidate()
    }

    /** Takes the finished D (and the bit) from its ink to black, [t] 0..1, as the panel blackens. */
    fun setDarken(t: Float) {
        inkPaint.color = blend(inkColor, ContextCompat.getColor(context, R.color.loading_cover), t.coerceIn(0f, 1f))
        invalidate()
    }

    /** Draws the D in, pixel by pixel along its stroke, then the bit. */
    fun playAppear(delayMs: Long) {
        appearAt = SystemClock.uptimeMillis() + if (animationsEnabled()) delayMs else -10_000L
        startTicker()
        invalidate()
    }

    /** 0..1: how far pixel [i] (the bit is PIXELS.size) has drawn in. */
    private fun appear(i: Int, now: Long): Float {
        if (appearAt == HIDDEN) return 0f
        return ((now - appearAt - i * APPEAR_STAGGER_MS) / APPEAR_MS.toFloat()).coerceIn(0f, 1f)
    }

    /** Connection stage 1..4 reached: light the D up to that share. Never goes back. */
    fun markStage(stage: Int) {
        lightUpTo(STAGE_PIXELS[stage.coerceIn(0, STAGE_PIXELS.size - 1)])
    }

    fun markReady() = lightUpTo(PIXELS.size)

    /**
     * Light every pixel and merge them into the letter D, then call [done].
     * With animations off, [done] runs at once.
     */
    fun playFinale(done: () -> Unit) {
        if (!animationsEnabled() || width == 0) {
            done()
            return
        }
        lightUpTo(PIXELS.size)
        // Start once the last pixel has finished turning black
        val lastLit = litAt.maxOrNull() ?: 0L
        finaleAt = maxOf(SystemClock.uptimeMillis(), lastLit + LIGHT_MS)
        finaleDone = done
        startTicker()
    }

    private fun lightUpTo(count: Int) {
        if (count <= litCount) return
        val now = SystemClock.uptimeMillis()
        val animate = animationsEnabled()
        var at = maxOf(now, (if (litCount > 0) litAt[litCount - 1] else 0L) + STAGGER_MS)
        for (i in litCount until count) {
            litAt[i] = if (animate) at else now - LIGHT_MS
            at += STAGGER_MS
        }
        litCount = count
        startTicker()
        invalidate()
    }

    /** Optional explicit height in pixels set by [StreamLoadingOverlay] for live layout/rotation. */
    var targetHeightPx: Int = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = if (targetHeightPx > 0) {
            targetHeightPx
        } else {
            val shortSideDp = min(
                com.limelight.ui.UiScale.widthDp(context),
                com.limelight.ui.UiScale.heightDp(context),
            ).toFloat()
            (shortSideDp * MARK_HEIGHT_RATIO * density).roundToInt().coerceIn(
                resources.getDimensionPixelSize(R.dimen.loading_mark_min),
                resources.getDimensionPixelSize(R.dimen.loading_mark_max))
        }
        val w = (h * CONTENT_W / CONTENT_H).roundToInt()
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The mark (D and bit) fills the view, left-aligned
        k = min(w / CONTENT_W, h / CONTENT_H)
        offsetX = -CONTENT_LEFT * k
        offsetY = -CONTENT_TOP * k + (h - CONTENT_H * k) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val f = if (finaleAt == NOT_LIT) -1L else now - finaleAt

        // The bit breathes until the finale, then holds
        val breathe = if (f >= 0 || litCount >= PIXELS.size) 1f
        else 0.55f + 0.45f * (0.5f + 0.5f * cos((now % BREATHE_MS) / BREATHE_MS.toFloat() * TWO_PI))
        val bitIn = appear(PIXELS.size, now)
        if (bitIn > 0f) {
            inkPaint.alpha = (255 * breathe * bitIn).roundToInt()
            drawBit(canvas, 0.4f + 0.6f * pop.getInterpolation(bitIn))
            inkPaint.alpha = 255
        }

        if (f < 0 || f < MERGE_MS) {
            val merge = if (f < 0) 0f else ease.getInterpolation(f / MERGE_MS.toFloat())
            drawPixels(canvas, now, merge)
        } else {
            val morph = ease.getInterpolation(((f - MERGE_MS) / MORPH_MS.toFloat()).coerceIn(0f, 1f))
            buildShape(morph)
            canvas.save()
            canvas.translate(unitOriginX(), unitOriginY())
            canvas.scale(STEP * k, STEP * k)
            canvas.drawPath(shape, inkPaint)
            canvas.restore()
            if (f >= MERGE_MS + MORPH_MS) {
                finaleDone?.let { done ->
                    finaleDone = null
                    stopTicker()
                    post { done() }
                }
            }
        }
    }

    private fun drawPixels(canvas: Canvas, now: Long, merge: Float) {
        val grow = merge * (STEP - CELL) / 2f
        val corner = CELL_CORNER * (1f - merge)
        for (i in PIXELS.indices) {
            val (col, row) = PIXELS[i]
            val a = appear(i, now)
            if (a <= 0f) continue
            val p = if (litAt[i] == NOT_LIT) 0f else ((now - litAt[i]) / LIGHT_MS.toFloat()).coerceIn(0f, 1f)
            pixelPaint.color = blend(unlitColor, inkColor, ease.getInterpolation(p))
            // Drawing in: grows from a dot and fades up; a small pop as the pixel turns
            if (a < 1f) pixelPaint.alpha = (pixelPaint.alpha * a).roundToInt()
            var s = if (p <= 0f || p >= 1f) 1f else 0.78f + 0.22f * pop.getInterpolation(p)
            if (a < 1f) s *= 0.3f + 0.7f * pop.getInterpolation(a)
            val x = D_X + col * STEP
            val y = D_Y + row * STEP
            val half = CELL / 2f
            val cx = x + half
            val cy = y + half
            val h = (half + grow) * s
            scratch.set(px(cx - h), py(cy - h), px(cx + h), py(cy + h))
            canvas.drawRoundRect(scratch, corner * k, corner * k, pixelPaint)
        }
    }

    private fun drawBit(canvas: Canvas, s: Float) {
        val h = CELL / 2f * s
        val cx = BIT_X + CELL / 2f
        val cy = BIT_Y + CELL / 2f
        scratch.set(px(cx - h), py(cy - h), px(cx + h), py(cy + h))
        canvas.drawRoundRect(scratch, CELL_CORNER * k, CELL_CORNER * k, inkPaint)
    }

    /** Outline and counter from blocky to smooth ([morph]). In units. */
    private fun buildShape(morph: Float) {
        shape.rewind()
        addContour(OUTER_BLOCKY, OUTER_SMOOTH, morph)
        addContour(HOLE_BLOCKY, HOLE_SMOOTH, morph)
    }

    private fun addContour(a: List<Seg>, b: List<Seg>, t: Float) {
        var first = true
        for (s in a.indices) {
            for (j in 0..SAMPLES) {
                if (j == 0 && !first) continue
                val u = j / SAMPLES.toFloat()
                val pa = a[s].at(u)
                val pb = b[s].at(u)
                val x = pa.x + (pb.x - pa.x) * t
                val y = pa.y + (pb.y - pa.y) * t
                if (first) shape.moveTo(x, y) else shape.lineTo(x, y)
                first = false
            }
        }
        shape.close()
    }

    private fun unitOriginX() = px(D_X - (STEP - CELL) / 2f)
    private fun unitOriginY() = py(D_Y - (STEP - CELL) / 2f)
    private fun px(units: Float) = offsetX + units * k
    private fun py(units: Float) = offsetY + units * k

    private fun startTicker() {
        if (ticker?.isStarted == true || !animationsEnabled()) return
        ticker = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { invalidate() }
            start()
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isShown) startTicker()
    }

    override fun onDetachedFromWindow() {
        stopTicker()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) startTicker() else stopTicker()
    }

    private fun animationsEnabled() = animationsEnabled(context)

    /** A piece of a contour, sampled by u in 0..1. */
    private fun interface Seg {
        fun at(u: Float): PointF
    }

    companion object {
        @JvmStatic
        fun animationsEnabled(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ValueAnimator.areAnimatorsEnabled()
            else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

        private const val NOT_LIT = Long.MIN_VALUE
        private const val HIDDEN = Long.MAX_VALUE
        private const val APPEAR_MS = 260L
        private const val APPEAR_STAGGER_MS = 32L
        private const val TWO_PI = (Math.PI * 2).toFloat()
        // Icon geometry, in units of the 72-unit visible icon
        private const val CELL = 7.5f
        private const val STEP = 9f
        private const val CELL_CORNER = 1.6f
        private const val D_X = 12.45f
        private const val D_Y = 16.5f
        private const val BIT_X = D_X + 4.4f * STEP
        private const val BIT_Y = D_Y - 0.5f * STEP
        // The mark's box: from the D's left edge to the bit's right, the bit's top to the D's bottom
        private const val CONTENT_LEFT = D_X
        private const val CONTENT_TOP = BIT_Y
        private const val CONTENT_W = BIT_X + CELL - D_X
        private const val CONTENT_H = D_Y + 4f * STEP + CELL - BIT_Y

        // Mark height: a share of the screen short side, clamped
        internal const val MARK_HEIGHT_RATIO = 0.14f

        private const val LIGHT_MS = 220L
        private const val STAGGER_MS = 50L
        private const val BREATHE_MS = 1400L
        private const val MERGE_MS = 150L
        private const val MORPH_MS = 280L
        private const val SAMPLES = 20

        /** Pixels in the order they light: down the stem, along the bottom, up the bowl, back. */
        private val PIXELS = listOf(
            0 to 0, 0 to 1, 0 to 2, 0 to 3, 0 to 4,
            1 to 4, 2 to 4, 3 to 3, 3 to 2, 3 to 1, 2 to 0, 1 to 0,
        )
        /** Lit pixels per connection stage 0..4 (ready lights all twelve). */
        private val STAGE_PIXELS = intArrayOf(0, 3, 6, 8, 10)

        private fun line(x0: Float, y0: Float, x1: Float, y1: Float) =
            Seg { u -> PointF(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u) }

        private fun step(x0: Float, y0: Float, xm: Float, ym: Float, x1: Float, y1: Float) = Seg { u ->
            if (u < 0.5f) PointF(x0 + (xm - x0) * u * 2f, y0 + (ym - y0) * u * 2f)
            else PointF(xm + (x1 - xm) * (u - 0.5f) * 2f, ym + (y1 - ym) * (u - 0.5f) * 2f)
        }

        private fun point(x: Float, y: Float) = Seg { PointF(x, y) }

        private fun arc(cx: Float, cy: Float, r: Float, fromDeg: Float, toDeg: Float) = Seg { u ->
            val a = Math.toRadians((fromDeg + (toDeg - fromDeg) * u).toDouble())
            PointF(cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat())
        }

        // The D in units: 4 wide, 5 tall, stroke 1. Blocky and smooth contours have matching
        // pieces (top, upper corner, right, lower corner, bottom, left) so they morph cleanly.
        private val OUTER_BLOCKY = listOf(
            line(0f, 0f, 3f, 0f), step(3f, 0f, 3f, 1f, 4f, 1f), line(4f, 1f, 4f, 4f),
            step(4f, 4f, 3f, 4f, 3f, 5f), line(3f, 5f, 0f, 5f), line(0f, 5f, 0f, 0f),
        )
        private val OUTER_SMOOTH = listOf(
            line(0f, 0f, 2f, 0f), arc(2f, 2f, 2f, -90f, 0f), line(4f, 2f, 4f, 3f),
            arc(2f, 3f, 2f, 0f, 90f), line(2f, 5f, 0f, 5f), line(0f, 5f, 0f, 0f),
        )
        private val HOLE_BLOCKY = listOf(
            line(1f, 1f, 3f, 1f), point(3f, 1f), line(3f, 1f, 3f, 4f),
            point(3f, 4f), line(3f, 4f, 1f, 4f), line(1f, 4f, 1f, 1f),
        )
        private val HOLE_SMOOTH = listOf(
            line(1f, 1f, 2f, 1f), arc(2f, 2f, 1f, -90f, 0f), line(3f, 2f, 3f, 3f),
            arc(2f, 3f, 1f, 0f, 90f), line(2f, 4f, 1f, 4f), line(1f, 4f, 1f, 1f),
        )


        private fun blend(from: Int, to: Int, t: Float): Int {
            val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).roundToInt()
            val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt()
            val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt()
            val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
            return Color.argb(a, r, g, b)
        }
    }
}
