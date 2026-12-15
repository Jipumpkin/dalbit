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
 * Dalbit stream loading mark, drawn as vectors on a Canvas.
 *
 * An off-white plate (the app icon, inverted) holds the pixel "D": twelve pixels that turn from
 * the plate's shade to black as the connection stages pass, traced like a pen stroke, and the
 * "bit" pixel that breathes while we wait. When the stream is ready ([playFinale]) the pixels
 * close their gaps into a blocky D, the outline morphs into a smooth letter D, the counter fills,
 * and the solid D is handed to [StreamLoadingOverlay], which zooms it to cover the screen.
 *
 * Geometry follows the launcher icon (ic_launcher_dalbit_foreground): on the 72-unit visible
 * icon, pixels are 7.5 units with a 9-unit step.
 */
class DalbitLoaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Where the solid D ended up, in this view's coordinates, for the zoom. */
    class SolidD(val origin: PointF, val unitPx: Float) {
        /** The letter D in units (4 wide, 5 tall), without a counter. */
        fun path(): Path = solidDPath()
        /** A point well inside the D: zoom around it. */
        val pivotUnits = PointF(1.6f, 2.5f)
        /** Distance from the pivot to the nearest edge of the D, in units. */
        val innerRadiusUnits = 1.6f
    }

    private val density = resources.displayMetrics.density
    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pixelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }
    private val plateRect = RectF()
    private val scratch = RectF()
    private val shape = Path().apply { fillType = Path.FillType.EVEN_ODD }

    private var plateColor = 0
    private var unlitColor = 0
    private var k = 1f              // px per icon unit
    private var litCount = 0
    private val litAt = LongArray(PIXELS.size) { NOT_LIT }
    private var finaleAt = NOT_LIT
    private var finaleDone: ((SolidD) -> Unit)? = null
    private var hideD = false
    private var ticker: ValueAnimator? = null

    private val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val pop = PathInterpolator(0.3f, 1.6f, 0.5f, 1f)

    init {
        refreshAccentColor()
    }

    fun refreshAccentColor() {
        plateColor = ContextCompat.getColor(context, R.color.ui_shell_accent)
        // The unlit pixel: the plate a step darker, so the D reads before it fills
        unlitColor = blend(plateColor, Color.BLACK, 0.17f)
        platePaint.color = plateColor
        invalidate()
    }

    fun resetForShow() {
        litCount = 0
        litAt.fill(NOT_LIT)
        finaleAt = NOT_LIT
        finaleDone = null
        hideD = false
        startTicker()
        invalidate()
    }

    /** Connection stage 1..4 reached: light the D up to that share. Never goes back. */
    fun markStage(stage: Int) {
        lightUpTo(STAGE_PIXELS[stage.coerceIn(0, STAGE_PIXELS.size - 1)])
    }

    fun markReady() = lightUpTo(PIXELS.size)

    /**
     * Light every pixel, merge them into the letter D, fill its counter, then call [done] with
     * the solid D's place. With animations off, [done] runs at once.
     */
    fun playFinale(done: (SolidD) -> Unit) {
        if (!animationsEnabled() || width == 0) {
            done(solidD())
            return
        }
        lightUpTo(PIXELS.size)
        // Start once the last pixel has finished turning black
        val lastLit = litAt.maxOrNull() ?: 0L
        finaleAt = maxOf(SystemClock.uptimeMillis(), lastLit + LIGHT_MS)
        finaleDone = done
        startTicker()
    }

    /** The cover view draws the D from here on. */
    fun hideSolidD() {
        hideD = true
        invalidate()
    }

    fun solidD(): SolidD = SolidD(PointF(unitOriginX(), unitOriginY()), STEP * k)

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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val screenHeightDp = resources.configuration.screenHeightDp.toFloat()
        val plateDp = (screenHeightDp * PLATE_HEIGHT_RATIO).coerceIn(MIN_PLATE_DP, MAX_PLATE_DP)
        val side = (plateDp * density).roundToInt()
        setMeasuredDimension(resolveSize(side, widthMeasureSpec), resolveSize(side, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = min(w, h).toFloat()
        plateRect.set((w - side) / 2f, (h - side) / 2f, (w + side) / 2f, (h + side) / 2f)
        k = side / ICON_UNITS
    }

    override fun onDraw(canvas: Canvas) {
        val radius = plateRect.width() * PLATE_CORNER
        canvas.drawRoundRect(plateRect, radius, radius, platePaint)

        val now = SystemClock.uptimeMillis()
        val f = if (finaleAt == NOT_LIT) -1L else now - finaleAt

        // The bit breathes until the finale, then holds
        val breathe = if (f >= 0 || litCount >= PIXELS.size) 1f
        else 0.55f + 0.45f * (0.5f + 0.5f * cos((now % BREATHE_MS) / BREATHE_MS.toFloat() * TWO_PI))
        inkPaint.alpha = (255 * breathe).roundToInt()
        drawBit(canvas)
        inkPaint.alpha = 255

        if (hideD) return
        if (f < 0 || f < MERGE_MS) {
            val merge = if (f < 0) 0f else ease.getInterpolation(f / MERGE_MS.toFloat())
            drawPixels(canvas, now, merge)
        } else {
            val morph = ease.getInterpolation(((f - MERGE_MS) / MORPH_MS.toFloat()).coerceIn(0f, 1f))
            val fill = ease.getInterpolation(((f - MERGE_MS - MORPH_MS) / FILL_MS.toFloat()).coerceIn(0f, 1f))
            buildShape(morph, fill)
            canvas.save()
            canvas.translate(unitOriginX(), unitOriginY())
            canvas.scale(STEP * k, STEP * k)
            canvas.drawPath(shape, inkPaint)
            canvas.restore()
            if (f >= MERGE_MS + MORPH_MS + FILL_MS) {
                finaleDone?.let { done ->
                    finaleDone = null
                    stopTicker()
                    post { done(solidD()) }
                }
            }
        }
    }

    private fun drawPixels(canvas: Canvas, now: Long, merge: Float) {
        val grow = merge * (STEP - CELL) / 2f
        val corner = CELL_CORNER * (1f - merge)
        for (i in PIXELS.indices) {
            val (col, row) = PIXELS[i]
            val p = if (litAt[i] == NOT_LIT) 0f else ((now - litAt[i]) / LIGHT_MS.toFloat()).coerceIn(0f, 1f)
            pixelPaint.color = blend(unlitColor, INK, ease.getInterpolation(p))
            // A small pop as the pixel turns
            val s = if (p <= 0f || p >= 1f) 1f else 0.78f + 0.22f * pop.getInterpolation(p)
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

    private fun drawBit(canvas: Canvas) {
        scratch.set(px(BIT_X), py(BIT_Y), px(BIT_X + CELL), py(BIT_Y + CELL))
        canvas.drawRoundRect(scratch, CELL_CORNER * k, CELL_CORNER * k, inkPaint)
    }

    /** Outline from blocky to smooth ([morph]); counter shrinks away with [fill]. In units. */
    private fun buildShape(morph: Float, fill: Float) {
        shape.rewind()
        addContour(OUTER_BLOCKY, OUTER_SMOOTH, morph, 1f)
        if (fill < 1f) addContour(HOLE_BLOCKY, HOLE_SMOOTH, morph, 1f - fill)
    }

    private fun addContour(a: List<Seg>, b: List<Seg>, t: Float, scale: Float) {
        var first = true
        for (s in a.indices) {
            for (j in 0..SAMPLES) {
                if (j == 0 && !first) continue
                val u = j / SAMPLES.toFloat()
                val pa = a[s].at(u)
                val pb = b[s].at(u)
                var x = pa.x + (pb.x - pa.x) * t
                var y = pa.y + (pb.y - pa.y) * t
                if (scale != 1f) {
                    x = HOLE_CENTER.x + (x - HOLE_CENTER.x) * scale
                    y = HOLE_CENTER.y + (y - HOLE_CENTER.y) * scale
                }
                if (first) shape.moveTo(x, y) else shape.lineTo(x, y)
                first = false
            }
        }
        shape.close()
    }

    private fun unitOriginX() = px(D_X - (STEP - CELL) / 2f)
    private fun unitOriginY() = py(D_Y - (STEP - CELL) / 2f)
    private fun px(units: Float) = plateRect.left + units * k
    private fun py(units: Float) = plateRect.top + units * k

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

    private fun animationsEnabled() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    /** A piece of a contour, sampled by u in 0..1. */
    private fun interface Seg {
        fun at(u: Float): PointF
    }

    companion object {
        private const val NOT_LIT = Long.MIN_VALUE
        private const val TWO_PI = (Math.PI * 2).toFloat()
        val INK = Color.BLACK

        // Icon geometry, in units of the 72-unit visible icon
        private const val ICON_UNITS = 72f
        private const val CELL = 7.5f
        private const val STEP = 9f
        private const val CELL_CORNER = 1.6f
        private const val D_X = 12.45f
        private const val D_Y = 16.5f
        private const val BIT_X = D_X + 4.4f * STEP
        private const val BIT_Y = D_Y - 0.5f * STEP
        private const val PLATE_CORNER = 0.22f

        // Plate size: a share of the screen height, clamped
        private const val PLATE_HEIGHT_RATIO = 0.27f
        private const val MIN_PLATE_DP = 96f
        private const val MAX_PLATE_DP = 168f

        private const val LIGHT_MS = 260L
        private const val STAGGER_MS = 70L
        private const val BREATHE_MS = 1400L
        private const val MERGE_MS = 150L
        private const val MORPH_MS = 280L
        private const val FILL_MS = 220L
        const val FINALE_MS = MERGE_MS + MORPH_MS + FILL_MS
        private const val SAMPLES = 20

        /** Pixels in the order they light: down the stem, along the bottom, up the bowl, back. */
        private val PIXELS = listOf(
            0 to 0, 0 to 1, 0 to 2, 0 to 3, 0 to 4,
            1 to 4, 2 to 4, 3 to 3, 3 to 2, 3 to 1, 2 to 0, 1 to 0,
        )
        /** Lit pixels per connection stage 0..4 (ready lights all twelve). */
        private val STAGE_PIXELS = intArrayOf(0, 3, 6, 8, 10)

        private val HOLE_CENTER = PointF(1.8f, 2.5f)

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

        /** The smooth solid D with true arcs, for drawing it large. */
        fun solidDPath(): Path = Path().apply {
            moveTo(0f, 0f)
            lineTo(2f, 0f)
            arcTo(RectF(0f, 0f, 4f, 4f), -90f, 90f)
            lineTo(4f, 3f)
            arcTo(RectF(0f, 1f, 4f, 5f), 0f, 90f)
            lineTo(0f, 5f)
            close()
        }

        private fun blend(from: Int, to: Int, t: Float): Int {
            val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).roundToInt()
            val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt()
            val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt()
            val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
            return Color.argb(a, r, g, b)
        }
    }
}
