package com.limelight.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.limelight.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dalbit stream loading mark, drawn as pure resolution/refresh-rate-independent vectors on a Canvas.
 *
 * Twelve faint pixels fill in warm off-white as connection stages pass while the floating bit
 * gently breathes. When the stream is ready ([playFinale]), the pixels close their gaps cleanly
 * (with per-corner radii matching the handoff) and seamlessly morph via a single continuous
 * parametric vector path into the exact canonical Dalbit splash/launcher mark (`ic_splash_dalbit` /
 * `ic_launcher_dalbit_monochrome`), accompanied by a crisp elastic spring pop and luminance peak
 * on the floating bit, followed by a brief hold beat before [StreamLoadingOverlay] takes over.
 */
class DalbitLoaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val pixelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Pre-allocated paths & buffers (zero allocations in onDraw)
    private val bodyPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val bitPath = Path()
    private val pixelPath = Path()
    private val cornerRadii = FloatArray(8)

    private var inkColor = 0
    private var unlitColor = 0
    private var darkenAmount = 0f
    private var k = 1f              // px per icon unit (108-unit adaptive canvas)
    private var offsetX = 0f        // icon units to view px: x * k + offsetX
    private var offsetY = 0f
    private var litCount = 0
    private val litAt = LongArray(PIXELS.size) { NOT_LIT }
    private var finaleAt = NOT_LIT
    private var appearAt = HIDDEN     // when the D starts drawing itself in
    private var finaleDone: (() -> Unit)? = null
    private var ticker: ValueAnimator? = null

    init {
        refreshAccentColor()
    }

    fun refreshAccentColor() {
        inkColor = ContextCompat.getColor(context, R.color.loading_ink)
        // The unlit pixel: a faint trace of the ink, so the D reads before it fills
        unlitColor = Color.argb(46, Color.red(inkColor), Color.green(inkColor), Color.blue(inkColor))
        applyDarkenColor()
        invalidate()
    }

    private fun applyDarkenColor() {
        val cover = ContextCompat.getColor(context, R.color.loading_cover)
        val c = blend(inkColor, cover, darkenAmount)
        inkPaint.color = c
        bitPaint.color = c
    }

    fun resetForShow() {
        litCount = 0
        litAt.fill(NOT_LIT)
        finaleAt = NOT_LIT
        finaleDone = null
        appearAt = HIDDEN
        darkenAmount = 0f
        applyDarkenColor()
        inkPaint.alpha = 255
        bitPaint.alpha = 255
        startTicker()
        invalidate()
    }

    /** Takes the finished mark (D and bit) from its ink to black, [t] 0..1, as the panel blackens. */
    fun setDarken(t: Float) {
        darkenAmount = t.coerceIn(0f, 1f)
        applyDarkenColor()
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
     * Light every pixel and morph them seamlessly into the canonical Dalbit logo with an elastic
     * spring pop on the floating bit, then call [done]. With animations off, [done] runs at once.
     */
    fun playFinale(done: () -> Unit) {
        if (!animationsEnabled() || width == 0) {
            done()
            return
        }
        lightUpTo(PIXELS.size)
        val now = SystemClock.uptimeMillis()
        val lastLit = litAt.maxOrNull() ?: 0L
        // Wait smoothly for both the last pixel light-up and initial appear wave (prevents fast-LAN pop)
        val appearSettled = if (appearAt == HIDDEN) 0L else appearAt + PIXELS.size * APPEAR_STAGGER_MS + (APPEAR_MS * 0.65f).toLong()
        finaleAt = maxOf(now, lastLit + LIGHT_MS, appearSettled)
        finaleDone = done
        startTicker()
    }

    private fun lightUpTo(count: Int) {
        if (count <= litCount) return
        val now = SystemClock.uptimeMillis()
        val animate = animationsEnabled()
        var at = maxOf(now, (if (litCount > 0) litAt[litCount - 1] else 0L) + LIGHT_STAGGER_MS)
        for (i in litCount until count) {
            litAt[i] = if (animate) at else now - LIGHT_MS
            at += LIGHT_STAGGER_MS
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
                resources.getDimensionPixelSize(R.dimen.loading_mark_max),
            )
        }
        val w = (h * BOX_W / BOX_H).roundToInt()
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Left-aligned with clean margin for the elastic bit pop
        k = min(w / BOX_W, h / BOX_H)
        offsetX = -BOX_LEFT * k
        offsetY = -BOX_TOP * k + (h - BOX_H * k) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val f = if (finaleAt == NOT_LIT) -1L else now - finaleAt

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(k, k)

        if (f < 0L) {
            drawWaitingBit(canvas, now)
            drawWaitingPixels(canvas, now)
        } else {
            drawFinaleBody(canvas, f)
            drawFinaleBit(canvas, f)
            if (f >= HOLD_END_MS) {
                finaleDone?.let { done ->
                    finaleDone = null
                    stopTicker()
                    post { done() }
                }
            }
        }

        canvas.restore()
    }

    private fun drawWaitingBit(canvas: Canvas, now: Long) {
        val bitIn = appear(PIXELS.size, now)
        if (bitIn <= 0f) return
        val breathWave = 0.5f + 0.5f * cos((now % BREATHE_MS) / BREATHE_MS.toFloat() * TWO_PI)
        val breathAlpha = if (litCount >= PIXELS.size) 1f else 0.58f + 0.42f * breathWave
        val breathScale = if (litCount >= PIXELS.size) 1f else 0.96f + 0.04f * breathWave
        val popScale = if (bitIn < 1f) 0.45f + 0.55f * easeOutBack(bitIn) else 1f
        val s = breathScale * popScale

        bitPaint.color = inkPaint.color
        bitPaint.alpha = (255f * breathAlpha * bitIn).roundToInt().coerceIn(0, 255)
        traceParametricBit(bitPath, BIT_CX, BIT_CY, CELL * s, CELL_CORNER * s, BIT_K_ROUND)
        canvas.drawPath(bitPath, bitPaint)
        bitPaint.alpha = 255
    }

    private fun drawWaitingPixels(canvas: Canvas, now: Long) {
        for (i in PIXELS.indices) {
            val p = PIXELS[i]
            val a = appear(i, now)
            if (a <= 0f) continue
            val litT = if (litAt[i] == NOT_LIT) 0f else ((now - litAt[i]) / LIGHT_MS.toFloat()).coerceIn(0f, 1f)
            val easeLit = easeOutCubic(litT)
            pixelPaint.color = blend(unlitColor, inkPaint.color, easeLit)
            if (a < 1f) pixelPaint.alpha = (pixelPaint.alpha * a).roundToInt()

            var sc = 1f
            if (litT > 0f && litT < 1f) sc *= 0.84f + 0.16f * easeOutBack(litT)
            if (a < 1f) sc *= 0.4f + 0.6f * easeOutBack(a)

            val cx = D_X + (p.col + 0.5f) * STEP
            val cy = D_Y + (p.row + 0.5f) * STEP
            val sz = CELL * sc
            val cr = CELL_CORNER * sc
            drawPerCornerRect(canvas, cx - sz * 0.5f, cy - sz * 0.5f, sz, sz, cr, cr, cr, cr, pixelPaint)
        }
    }

    private fun drawFinaleBody(canvas: Canvas, f: Long) {
        if (f >= MORPH_START_MS + MORPH_DUR_MS) {
            // Settled canonical body (exact ic_splash_dalbit geometry)
            val settleT = ((f - GAP_MS) / 360f).coerceIn(0f, 1f)
            val bodyScale = 0.984f + 0.016f * dampedSpring(settleT, 0.56f, 15.0f)
            canvas.save()
            canvas.translate(BODY_CX, BODY_CY)
            canvas.scale(bodyScale, bodyScale)
            canvas.translate(-BODY_CX, -BODY_CY)
            traceParametricBody(bodyPath, R_OUT_TARGET, R_IN_TARGET, R_HOLE_TARGET)
            canvas.drawPath(bodyPath, inkPaint)
            canvas.restore()
            return
        }

        val bodyScale = if (f < GAP_MS) {
            val gt = f / GAP_MS.toFloat()
            1f - sin(gt * PI * 0.85).toFloat() * 0.036f
        } else {
            val st = ((f - GAP_MS) / 360f).coerceIn(0f, 1f)
            0.984f + 0.016f * dampedSpring(st, 0.56f, 15.0f)
        }

        canvas.save()
        canvas.translate(BODY_CX, BODY_CY)
        canvas.scale(bodyScale, bodyScale)
        canvas.translate(-BODY_CX, -BODY_CY)

        if (f < GAP_MS) {
            // Phase A: Gap closing with per-corner radii matching Phase B handoff exactly (0% crossfade)
            val gt = easeInOutCubic((f / GAP_MS.toFloat()).coerceIn(0f, 1f))
            val sz = lerp(CELL, STEP + 0.04f, gt)
            val rOuter = lerp(CELL_CORNER, HANDOFF_OUTER_R, gt)
            val rInner = lerp(CELL_CORNER, 0f, gt)
            for (p in PIXELS) {
                val cx = D_X + (p.col + 0.5f) * STEP
                val cy = D_Y + (p.row + 0.5f) * STEP
                drawPerCornerRect(
                    canvas,
                    cx - sz * 0.5f,
                    cy - sz * 0.5f,
                    sz,
                    sz,
                    if (p.outerTL) rOuter else rInner,
                    if (p.outerTR) rOuter else rInner,
                    if (p.outerBR) rOuter else rInner,
                    if (p.outerBL) rOuter else rInner,
                    inkPaint,
                )
            }
        } else {
            // Phase B: Single continuous parametric vector path (outer corners + concave fillets + hole)
            val mt = easeOutQuart(((f - MORPH_START_MS) / MORPH_DUR_MS.toFloat()).coerceIn(0f, 1f))
            val rOut = lerp(HANDOFF_OUTER_R, R_OUT_TARGET, mt)
            val rIn = lerp(0f, R_IN_TARGET, mt)
            val rHole = lerp(0f, R_HOLE_TARGET, mt)
            traceParametricBody(bodyPath, rOut, rIn, rHole)
            canvas.drawPath(bodyPath, inkPaint)
        }

        canvas.restore()
    }

    private fun drawFinaleBit(canvas: Canvas, f: Long) {
        // Continuous squircle interpolation from split pixel to canonical mA bit (zero hard switch)
        val growT = easeOutCubic(((f - 80L) / 240f).coerceIn(0f, 1f))
        val bSize = lerp(CELL, BIT_SIZE, growT)
        val bR = lerp(CELL_CORNER, BIT_R_TARGET, growT)
        val bK = lerp(BIT_K_ROUND, BIT_K_SQUIRCLE, growT)

        // Elastic spring pop (Style 2: anticipation dip -> crisp elastic expansion ~1.28x -> damped spring settle)
        val bitScale = when {
            f < BIT_ANTICIPATE_START_MS -> 1f
            f < BIT_POP_START_MS -> {
                val at = ((f - BIT_ANTICIPATE_START_MS) / (BIT_POP_START_MS - BIT_ANTICIPATE_START_MS).toFloat()).coerceIn(0f, 1f)
                1f - sin(at * PI * 0.5).toFloat() * 0.08f
            }
            else -> {
                val pt = ((f - BIT_POP_START_MS) / BIT_POP_DUR_MS.toFloat()).coerceIn(0f, 1f)
                if (pt >= 1f) {
                    1f
                } else {
                    // Underdamped spring impulse: crisp elastic pop peaking at ~1.28x then settling to 1.0x
                    val sp = dampedSpring(pt, zeta = 0.42f, omega = 18.0f)
                    val impulse = exp(-5.2f * pt) * sin(pt * PI * 2.2).toFloat() * 0.24f
                    0.92f + 0.08f * sp + impulse
                }
            }
        }

        // Pure minimal luminance peak (#ECE8E1 -> #FFFFFF -> #ECE8E1) synced to the elastic pop
        val bitColor = if (f >= BIT_POP_START_MS && darkenAmount < 0.99f) {
            val lt = ((f - BIT_POP_START_MS) / 300f).coerceIn(0f, 1f)
            val peak = sin(lt * PI).toFloat() * (1f - darkenAmount)
            blend(inkPaint.color, Color.WHITE, peak)
        } else {
            inkPaint.color
        }

        canvas.save()
        canvas.translate(BIT_CX, BIT_CY)
        canvas.scale(bitScale, bitScale)
        canvas.translate(-BIT_CX, -BIT_CY)
        bitPaint.color = bitColor
        traceParametricBit(bitPath, BIT_CX, BIT_CY, bSize, bR, bK)
        canvas.drawPath(bitPath, bitPaint)
        canvas.restore()
    }

    private fun drawPerCornerRect(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        rTL: Float,
        rTR: Float,
        rBR: Float,
        rBL: Float,
        paint: Paint,
    ) {
        val maxR = min(w, h) * 0.5f
        val tl = min(rTL, maxR)
        val tr = min(rTR, maxR)
        val br = min(rBR, maxR)
        val bl = min(rBL, maxR)
        cornerRadii[0] = tl
        cornerRadii[1] = tl
        cornerRadii[2] = tr
        cornerRadii[3] = tr
        cornerRadii[4] = br
        cornerRadii[5] = br
        cornerRadii[6] = bl
        cornerRadii[7] = bl
        pixelPath.rewind()
        pixelPath.addRoundRect(x, y, x + w, y + h, cornerRadii, Path.Direction.CW)
        canvas.drawPath(pixelPath, paint)
    }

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

    private data class PixelCell(
        val col: Int,
        val row: Int,
        val outerTL: Boolean = false,
        val outerTR: Boolean = false,
        val outerBR: Boolean = false,
        val outerBL: Boolean = false,
    )

    companion object {
        @JvmStatic
        fun animationsEnabled(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ValueAnimator.areAnimatorsEnabled()
            else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

        private const val NOT_LIT = Long.MIN_VALUE
        private const val HIDDEN = Long.MAX_VALUE
        private const val TWO_PI = (PI * 2.0).toFloat()

        // Canonical 108-unit Dalbit mark geometry (matches ic_splash_dalbit.xml & ic_launcher_dalbit_monochrome.xml)
        private const val STEP = 9.2f
        private const val D_X = 32.29f
        private const val D_Y = 33.39f
        private const val BODY_CX = D_X + 2f * STEP
        private const val BODY_CY = D_Y + 2.5f * STEP

        private const val CELL = 7.45f
        private const val CELL_CORNER = 1.85f
        private const val HANDOFF_OUTER_R = 2.65f

        private const val R_OUT_TARGET = 4.23f
        private const val R_IN_TARGET = 3.68f
        private const val R_HOLE_TARGET = 3.31f

        private const val BIT_CX = 72.40f
        private const val BIT_CY = 33.94f
        private const val BIT_SIZE = 9.80f
        private const val BIT_R_TARGET = 3.20f
        private const val BIT_K_ROUND = 0.448f
        private const val BIT_K_SQUIRCLE = 0.336f

        // Bounding box with clean breathing room for the elastic bit pop (~1.28x)
        private const val PAD = 3.2f
        private const val BOX_LEFT = D_X - PAD
        private const val BOX_TOP = 29.04f - PAD
        private const val BOX_W = (77.30f - D_X) + PAD * 2f
        private const val BOX_H = (79.39f - 29.04f) + PAD * 2f

        // Mark height: a share of the screen short side, clamped
        internal const val MARK_HEIGHT_RATIO = 0.14f

        // Timing (ms)
        private const val APPEAR_MS = 240L
        private const val APPEAR_STAGGER_MS = 26L
        private const val LIGHT_MS = 210L
        private const val LIGHT_STAGGER_MS = 42L
        private const val BREATHE_MS = 1600L

        private const val GAP_MS = 190L
        private const val MORPH_START_MS = 190L
        private const val MORPH_DUR_MS = 280L
        private const val BIT_ANTICIPATE_START_MS = 110L
        private const val BIT_POP_START_MS = 200L
        private const val BIT_POP_DUR_MS = 420L
        private const val HOLD_END_MS = 720L

        /** Pixels in stroke order with flags for the 6 outer convex corners of the D silhouette. */
        private val PIXELS = listOf(
            PixelCell(0, 0, outerTL = true),
            PixelCell(0, 1),
            PixelCell(0, 2),
            PixelCell(0, 3),
            PixelCell(0, 4, outerBL = true),
            PixelCell(1, 4),
            PixelCell(2, 4, outerBR = true),
            PixelCell(3, 3, outerBR = true),
            PixelCell(3, 2),
            PixelCell(3, 1, outerTR = true),
            PixelCell(2, 0, outerTR = true),
            PixelCell(1, 0),
        )

        /** Lit pixels per connection stage 0..4 (ready lights all twelve). */
        private val STAGE_PIXELS = intArrayOf(0, 3, 6, 8, 10)

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
        private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)
        private fun easeOutQuart(t: Float): Float = 1f - (1f - t).pow(4)
        private fun easeInOutCubic(t: Float): Float =
            if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f

        private fun easeOutBack(t: Float): Float {
            val c1 = 1.45f
            val c3 = c1 + 1f
            return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
        }

        private fun dampedSpring(t: Float, zeta: Float, omega: Float): Float {
            if (t <= 0f) return 0f
            if (t >= 1f) return 1f
            val root = sqrt(1f - zeta * zeta)
            val wd = omega * root
            val decay = exp(-zeta * omega * t)
            return 1f - decay * (cos(wd * t) + (zeta / root) * sin(wd * t))
        }

        private fun traceParametricBody(path: Path, rOut: Float, rIn: Float, rHole: Float) {
            val x0 = D_X
            val x1 = D_X + 3f * STEP
            val x2 = D_X + 4f * STEP
            val y0 = D_Y
            val y1 = D_Y + 1f * STEP
            val y2 = D_Y + 4f * STEP
            val y3 = D_Y + 5f * STEP

            path.rewind()
            path.fillType = Path.FillType.EVEN_ODD

            path.moveTo(x0, y0 + rOut)
            if (rOut > 0.01f) path.arcTo(x0, y0, x0 + rOut * 2f, y0 + rOut * 2f, 180f, 90f, false) else path.lineTo(x0, y0)
            path.lineTo(x1 - rOut, y0)
            if (rOut > 0.01f) path.arcTo(x1 - rOut * 2f, y0, x1, y0 + rOut * 2f, -90f, 90f, false) else path.lineTo(x1, y0)
            path.lineTo(x1, y1 - rIn)
            if (rIn > 0.01f) path.arcTo(x1, y1 - rIn * 2f, x1 + rIn * 2f, y1, 180f, -90f, false) else path.lineTo(x1, y1)
            path.lineTo(x2 - rOut, y1)
            if (rOut > 0.01f) path.arcTo(x2 - rOut * 2f, y1, x2, y1 + rOut * 2f, -90f, 90f, false) else path.lineTo(x2, y1)
            path.lineTo(x2, y2 - rOut)
            if (rOut > 0.01f) path.arcTo(x2 - rOut * 2f, y2 - rOut * 2f, x2, y2, 0f, 90f, false) else path.lineTo(x2, y2)
            path.lineTo(x1 + rIn, y2)
            if (rIn > 0.01f) path.arcTo(x1, y2, x1 + rIn * 2f, y2 + rIn * 2f, -90f, -90f, false) else path.lineTo(x1, y2)
            path.lineTo(x1, y3 - rOut)
            if (rOut > 0.01f) path.arcTo(x1 - rOut * 2f, y3 - rOut * 2f, x1, y3, 0f, 90f, false) else path.lineTo(x1, y3)
            path.lineTo(x0 + rOut, y3)
            if (rOut > 0.01f) path.arcTo(x0, y3 - rOut * 2f, x0 + rOut * 2f, y3, 90f, 90f, false) else path.lineTo(x0, y3)
            path.close()

            val hx0 = D_X + 1f * STEP
            val hx1 = D_X + 3f * STEP
            val hy0 = D_Y + 1f * STEP
            val hy1 = D_Y + 4f * STEP
            if (rHole > 0.01f) {
                path.addRoundRect(hx0, hy0, hx1, hy1, rHole, rHole, Path.Direction.CW)
            } else {
                path.addRect(hx0, hy0, hx1, hy1, Path.Direction.CW)
            }
        }

        private fun traceParametricBit(path: Path, cx: Float, cy: Float, size: Float, r: Float, kRatio: Float) {
            val h = size * 0.5f
            val k = r * kRatio
            path.rewind()
            path.moveTo(cx - h + r, cy - h)
            path.lineTo(cx + h - r, cy - h)
            path.cubicTo(cx + h - k, cy - h, cx + h, cy - h + k, cx + h, cy - h + r)
            path.lineTo(cx + h, cy + h - r)
            path.cubicTo(cx + h, cy + h - k, cx + h - k, cy + h, cx + h - r, cy + h)
            path.lineTo(cx - h + r, cy + h)
            path.cubicTo(cx - h + k, cy + h, cx - h, cy + h - k, cx - h, cy + h - r)
            path.lineTo(cx - h, cy - h + r)
            path.cubicTo(cx - h, cy - h + k, cx - h + k, cy - h, cx - h + r, cy - h)
            path.close()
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
